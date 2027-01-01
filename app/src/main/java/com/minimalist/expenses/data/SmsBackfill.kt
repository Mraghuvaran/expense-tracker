package com.minimalist.expenses.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import com.minimalist.expenses.ai.ModelSmsParser.AiDecision
import com.minimalist.expenses.ai.ModelManager
import com.minimalist.expenses.ai.ModelSmsParser
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import java.util.Calendar
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.cancellation.CancellationException

data class SmsScanResult(
    val scanned: Int,
    val imported: Int,
    val skippedDup: Int,
    val updated: Int = 0,
    /**
     * AI-PARSER: SMS consumed with a successful on-device-model verdict
     * (`Extract` or clean `Skip`) during an LLM-primary resync. Additive:
     * defaults keep every existing construction compiling.
     */
    val llmUsed: Int = 0,
    /**
     * AI-PARSER: SMS where the model errored and the deterministic regex path
     * was used as the per-SMS fallback. Additive, see [llmUsed].
     */
    val llmFallback: Int = 0,
    /**
     * AI-PARSER: `useAi` was requested but no model file is present. The resync
     * still completes on the regex path (frozen behavior) but reports this
     * flag so the UI wave can prompt a model download instead of silently
     * degrading. Additive, see [llmUsed].
     */
    val aiUnavailable: Boolean = false,
    /**
     * QA defect #1: the DB holds zero SMS-imported rows, so resync has nothing
     * to re-tag. Reported distinctly because "scan 0 SMS" (empty inbox) and
     * "nothing imported yet" need different user guidance — the inbox may be
     * full of bank SMS while there is simply nothing to re-analyze. Additive.
     */
    val noImportedRows: Boolean = false
)

/** One SMS inbox row, in provider `date DESC` order. */
internal data class SmsRow(val sender: String, val body: String, val date: Long)

/**
 * Item-7 paging seam over `content://sms/inbox`.
 *
 * Production queries use `date DESC LIMIT … OFFSET …`; the engine additionally
 * tolerates providers that ignore LIMIT/OFFSET by re-paging an oversized first
 * page in memory (see `scanPaged`), so neither mode can loop forever: every
 * path is bounded by MAX_SCAN total pulled rows.
 *
 * Null return = inbox unreadable; the engines translate that to
 * `IllegalStateException("SMS inbox not readable")`, matching the old contract.
 */
internal fun interface SmsPageSource {
    /** Up to [limit] rows starting at [offset] (date DESC), or null when unreadable. */
    fun queryPage(limit: Int, offset: Int): List<SmsRow>?
}

/**
 * Item-7 narrow storage seam: windowed key reads plus chunked writes.
 * Production wraps [ExpenseRepository]; JVM tests inject fakes, so the paging,
 * batching, dedup and AI-branch logic is fully testable without Room.
 */
internal interface ScanStore {
    suspend fun smsKeysInRange(from: Long, to: Long): List<SmsKeyRow>
    suspend fun smsTransactionsInRange(from: Long, to: Long): List<Transaction>
    suspend fun smsImportCount(): Long
    suspend fun insertTransactions(txs: List<Transaction>)
    suspend fun updateTransaction(tx: Transaction)
}

/**
 * AI-PARSER seam for the on-device verdict (data-side copy of
 * `ModelSmsParser.AiDecision`, kept here so JVM unit tests exercise the
 * LLM-branch logic without loading Android/native-backed `ai/` classes).
 *
 * - [Extract]: model said extract_transaction; carries the deterministic parse.
 * - [Skip]: clean model skip verdict. Final — no regex fallback (LLM-primary).
 * - [Error]: model/infra failure. Regex is the per-SMS fallback.
 */
internal sealed interface LlmDecision {
    data class Extract(
        val parsed: ParsedSms,
        val signal: LlmValidationSignal? = null
    ) : LlmDecision
    data object Skip : LlmDecision
    data object Error : LlmDecision
}

/**
 * AI-PARSER configuration for [SmsBackfill.resyncPaged].
 *
 * @param requested caller passed `useAi = true`.
 * @param available a model file is present (`ModelManager.modelReady`).
 * @param decide model verdict function; non-null exactly when
 *   `requested && available`. Null means pure-regex path.
 */
internal data class ResyncAi(
    val requested: Boolean,
    val available: Boolean,
    val decide: (suspend (body: String, sender: String) -> LlmDecision)?
)

/**
 * Item-7 paging options. Defaults preserve the old fire-and-forget behavior,
 * so existing callers (`ExpenseViewModel`) compile and behave unchanged.
 *
 * @param pageSize inbox rows per chunk (clamped to 1..MAX_SCAN).
 * @param onProgress invoked after every processed page with cumulative
 *   `(scanned, imported)` counts.
 * @param isCancelled cooperative cancellation, checked at every page start
 *   and before every chunk insert; cancels by throwing
 *   [CancellationException]. Committed chunks stay committed (documented
 *   partial-commit semantics); nothing half-written ever persists because each
 *   chunk insert is a single Room transaction.
 *
 * Public (rather than internal) because the [scan]/[resync] overloads expose
 * it; all members are plain Kotlin/JVM types.
 */
data class ScanOptions(
    val pageSize: Int = DEFAULT_PAGE_SIZE,
    val onProgress: ((scanned: Int, imported: Int) -> Unit)? = null,
    val isCancelled: (() -> Boolean)? = null
)

/** Item 7: inbox rows per chunk. 500 keeps each window query + batch insert small. */
internal const val DEFAULT_PAGE_SIZE = 500

/** Item 7/8: ±1 day window padding around a chunk so day-bucketed keys at chunk edges never miss DB rows. */
private const val WINDOW_PAD_MS = 86_400_000L

/**
 * Backfill & Re-sync: scans the SMS inbox for bank debit alerts and imports
 * or refreshes them with clean merchant + bank tags (e.g. Swiggy · HDFC, Wakefit · ICICI).
 */
object SmsBackfill {

    private val bankHints = listOf(
        "BANK", "HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "PNB", "BOB",
        "CANARA", "UNION", "YESBK", "YESBANK", "IDFC", "INDUS", "FEDERAL",
        "PAYTM", "PHONEPE", "GPAY", "GOOGLEPAY", "AMAZONPAY", "MOBIKWIK",
        "RUPAY", "UPI", "CREDITCARD", "DEBITCARD"
    )
    private val promoPrefix = Regex("^[A-Z]{2}-")
    private const val MAX_SCAN = 5000

    /**
     * Item-10 promo lean-out markers. The sender allowlist ([isBankSender],
     * unchanged) accepts any `XX-` regulatory prefix — including bulk-promo
     * senders like `DM-SWIGGY` — so bodies must additionally prove they are
     * not marketing: any of these markers (matched case-insensitively as
     * substrings) rejects the SMS before parse/AI ever see it.
     *
     * Choice notes: single generic words only where the existing debit corpus
     * contains no counter-example (verified by PromoGateTest's corpus-green
     * controls). Notably NOT included: "avl"/"bal" (balance lines appear in
     * genuine debits, e.g. "Avl Bal Rs 5,000.00"). "flat"/"discount" are
     * included per spec even though a rare genuine "flat maintenance paid"
     * message would lean out — spec explicitly accepts that trade-off.
     */
    private val promoMarkers = listOf(
        "offer", "cashback", "flat", "discount", "coupon", "voucher", "promo",
        "congrat", "winner", "lucky draw", "t&c", "tnc", "use code",
        "promo code", "apply code", "claim now", "limited period", "redeem"
    )

    fun isBankSender(sender: String): Boolean {
        val s = sender.trim().uppercase()
        if (s.isEmpty()) return false
        if (promoPrefix.containsMatchIn(s)) return true
        if (s.all { it.isDigit() } && s.length in 5..7) return true
        return bankHints.any { s.contains(it) }
    }

    /**
     * Item 10: true when [body] reads like a marketing/offer SMS.
     * Case-insensitive substring match against [promoMarkers].
     */
    internal fun isPromoBody(body: String): Boolean {
        val lower = body.lowercase()
        return promoMarkers.any { lower.contains(it) }
    }

    /**
     * Item-10 full pre-parse import gate, combining three layers:
     * 1. Sender allowlist ([isBankSender] — frozen, still accepts `XX-`
     *    promo-format senders, so bulk senders are filtered by layer 2, not 1).
     * 2. Promo lean-out ([isPromoBody] — new; bank promos carrying amounts
     *    must NOT import).
     * 3. Debit-intent requirement: the parser must find amount + debit
     *    semantics (`SmsParser.parse` commits) OR be AI-eligible
     *    (`SmsParser.abstains`: amount present, no debit word yet, nothing
     *    saying skip — the resync LLM-primary path may still take these).
     *
     * The engines apply layers 1–2 before parsing and layer 3 via the
     * parse/AI step; this function composes the same primitives for tests and
     * future callers. Total (never throws): parser exceptions deny.
     */
    internal fun shouldImportSms(sender: String, body: String): Boolean {
        if (!isBankSender(sender)) return false
        if (isPromoBody(body)) return false
        return try {
            SmsParser.parse(body, sender) != null || SmsParser.abstains(body, sender)
        } catch (_: Exception) {
            false
        }
    }

    private fun dayBucket(timestamp: Long): Long = timestamp / 86_400_000L

    // Same pattern as SmsParser.upiRefRegex (private there): stable UPI/txn ref signal.
    private val upiRefRegex = Regex("""(?:upi|ref|txn|rrn)[^\d]{0,12}(\d{6,})""", RegexOption.IGNORE_CASE)

    /** Exposed for live-receiver and AI-worker provenance columns. */
    internal fun extractRefForProvenance(body: String?): String = extractUpiRef(body)

    /** Full digits of the UPI/txn ref in [body], or "" when absent. Null/blank-safe. */
    private fun extractUpiRef(body: String?): String {
        if (body.isNullOrBlank()) return ""
        return try {
            upiRefRegex.find(body)?.groupValues?.getOrNull(1) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Stable sender component: normalized uppercase sender, or "" when null/blank.
     * Null-safe by contract; same sender (modulo case/whitespace) always yields the same component.
     */
    private fun senderHash(sender: String?): String {
        if (sender.isNullOrBlank()) return ""
        return sender.trim().uppercase()
    }

    /**
     * Canonical 5-part key; the single construction site behind [legacyKeyOf],
     * [keyOf] and [dbFullKeyOf] so inbox-side and DB-side keys can never drift.
     */
    private fun fullKeyOf(
        amountMinor: Long,
        merchant: String,
        timestamp: Long,
        upiRef: String,
        senderNorm: String
    ): String =
        "$amountMinor|${merchant.trim().lowercase()}|$upiRef|$senderNorm|${dayBucket(timestamp)}"

    /**
     * Richer dedup key: amount | full normalized merchant | UPI ref | sender hash | UTC-day.
     * Full merchant (no 12-char truncation) fixes Swiggy Foods vs Swiggy Foods Pvt Ltd collisions.
     * UPI ref / sender hash disambiguate same-merchant/same-day/same-amount inbox duplicates;
     * callers pass null/"" where the signal is unavailable (DB rows lack body/sender) — empty-safe.
     */
    private fun legacyKeyOf(amountMinor: Long, merchant: String, timestamp: Long): String =
        legacyKeyOf(amountMinor, merchant, timestamp, null, null)

    private fun legacyKeyOf(
        amountMinor: Long,
        merchant: String,
        timestamp: Long,
        body: String?,
        sender: String?
    ): String =
        fullKeyOf(amountMinor, merchant, timestamp, extractUpiRef(body), senderHash(sender))

    /**
     * Resync matching key: same richer key as [legacyKeyOf] (amount|fullMerchant|ref|sender|day).
     * DB rows lack body/sender so both sides use "" extras for grouping/lookup (wildcard);
     * merchant is always compared — one re-parse updates only its own merchant bucket.
     * Genuine duplicates sharing the full base key are ALL updated (existing loop preserved).
     */
    /**
     * Merchant-INDEPENDENT identity: amount | normalized sender | UTC-day.
     *
     * Used only by the resync repair pass. The canonical [keyOf] includes the
     * merchant, which makes it a sound dedup key but a useless *repair* key: a
     * corrected merchant changes the key, so the rows that most need fixing can
     * never match. Repair matches on this instead, and only on an unambiguous
     * single hit.
     */
    private fun repairKeyOf(amountMinor: Long, sender: String?, timestamp: Long): String =
        "$amountMinor|${senderHash(sender)}|${dayBucket(timestamp)}"

    private fun keyOf(amountMinor: Long, merchant: String, timestamp: Long): String =
        keyOf(amountMinor, merchant, timestamp, null, null)

    private fun keyOf(
        amountMinor: Long,
        merchant: String,
        timestamp: Long,
        body: String?,
        sender: String?
    ): String =
        legacyKeyOf(amountMinor, merchant, timestamp, body, sender)

    /**
     * Item-8 DB-side full key built from the STORED `smsRef`/`smsSender`
     * columns (populated on scan insert) instead of re-extracting from a body
     * the database no longer has. Normalizes defensively (idempotent for rows
     * written by [PendingInsert.toTransaction]).
     */
    internal fun dbFullKeyOf(
        amountMinor: Long,
        merchant: String,
        timestamp: Long,
        smsRef: String,
        smsSender: String
    ): String =
        fullKeyOf(amountMinor, merchant, timestamp, smsRef.trim(), smsSender.trim().uppercase())

    /**
     * Item-8 provable-distinct rule for same-merchant/same-day/same-amount repeats.
     *
     * Returns true only when the incoming SMS carries a ref AND every DB row
     * in the same base bucket carries a *different* non-empty ref — i.e. the
     * repeat is proven distinct by reference digits, not conservatively
     * dropped. Any unprovenanced participant (empty incoming ref, empty bucket,
     * or any legacy "" ref in the bucket from pre-v4 / live-receiver rows)
     * keeps the legacy conservative answer: duplicate.
     */
    internal fun isProvablyDistinct(incomingRef: String, dbRefs: Set<String>): Boolean {
        if (incomingRef.isEmpty() || dbRefs.isEmpty()) return false
        if (dbRefs.any { it.isEmpty() }) return false
        return incomingRef !in dbRefs
    }

    /**
     * Full merchant tag before the " · Auto-imported" marker (preserves "Merchant · Bank",
     * e.g. "Swiggy · HDFC"), so DB-side keys match incoming parsed.merchant which already
     * carries the bank tag from SmsParser.extractBankSource. Falls back to the old
     * substringBefore(" ·") for notes without the marker.
     */
    private fun merchantOf(note: String): String {
        val marker = " · Auto-imported"
        return if (note.contains(marker)) note.substringBefore(marker).trim()
        else note.substringBefore(" ·").trim()
    }

    /** Suffix every auto-imported row's note carries; marks a row as machine-derived. */
    private const val AUTO_IMPORT_MARKER = " · Auto-imported via SMS"

    /** Inbox page size for the one-time body backfill sweep. */
    private const val BACKFILL_PAGE = 500

    /**
     * ONE-TIME BODY BACKFILL -- attach the original message to pre-v5 rows.
     *
     * Rows imported before v5 kept the parser's conclusion but not the message,
     * so they can never be re-derived. This sweep re-reads the inbox once,
     * harvests every parseable message, and writes each message's body INTO the
     * body-less row it came from. After that the row is permanently
     * re-derivable and the guessing below is never needed again.
     *
     * Pairing is by the merchant-INDEPENDENT identity (amount | sender |
     * UTC-day) -- the same identity [repairKeyOf] uses -- because the whole
     * point is to recover rows whose recorded merchant was WRONG. Both sides are
     * ordered by time so the pairing is deterministic. When the two sides differ
     * in count, only `min(n)` pairs are made: the leftover rows stay
     * unprovenanced rather than being handed a message that may not be theirs.
     * A blank body is never written, so a failed pairing cannot mark a row as
     * re-derivable when it is not.
     *
     * Idempotent: rows that already carry a body are skipped, so a second run
     * finds nothing to do.
     */
    private suspend fun backfillSmsBodies(
        pages: SmsPageSource,
        store: ScanStore
    ): Int {
        val orphans = store.smsTransactionsInRange(0L, Long.MAX_VALUE).filter {
            it.smsBody.isBlank() && it.autoTagged && it.note.endsWith(AUTO_IMPORT_MARKER)
        }
        if (orphans.isEmpty()) return 0

        // Harvest the inbox, bucketed by merchant-independent identity.
        val harvested = HashMap<String, MutableList<Pair<Long, String>>>()
        var offset = 0
        while (offset < MAX_SCAN) {
            val page = pages.queryPage(BACKFILL_PAGE, offset) ?: break
            if (page.isEmpty()) break
            for (r in page) {
                val parsed = SmsParser.parse(r.body, r.sender) ?: continue
                harvested
                    .getOrPut(repairKeyOf(parsed.amountMinor, r.sender, r.date)) { mutableListOf() }
                    .add(r.date to r.body)
            }
            if (page.size < BACKFILL_PAGE) break
            offset += BACKFILL_PAGE
        }
        if (harvested.isEmpty()) return 0

        var filled = 0
        for ((key, rows) in orphans.groupBy {
            repairKeyOf(it.amountMinor, it.smsSender, it.timestamp)
        }) {
            val msgs = harvested[key] ?: continue
            val byTime = msgs.sortedBy { it.first }
            val rowsByTime = rows.sortedBy { it.timestamp }
            for (i in 0 until minOf(byTime.size, rowsByTime.size)) {
                val body = byTime[i].second
                if (body.isBlank()) continue
                store.updateTransaction(rowsByTime[i].copy(smsBody = body))
                filled++
            }
        }
        return filled
    }


    /** One gate-passed, regex-parsed inbox row awaiting the dedup fold. */
    internal data class ParsedRow(
        val sender: String,
        val body: String,
        val date: Long,
        val parsed: ParsedSms
    )

    /** One dedup-surviving row plus its provenance for storage. */
    internal data class PendingInsert(
        val parsed: ParsedSms,
        val sender: String,
        val body: String,
        val date: Long
    )

    /** Pure per-chunk fold outcome: rows to insert now, and counters. */
    internal data class BatchPlan(
        val inserts: List<PendingInsert>,
        val scanned: Int,
        val dup: Int
    )

    /**
     * Item 7+8: pure per-chunk dedup fold (no I/O — fully JVM-testable).
     *
     * For each parsed row, in order: exact full-key match within this run
     * ([seenFull], carried across chunks) or within the DB window ([dbFull])
     * is a duplicate; else a base-key hit against the DB window ([dbBaseToRefs])
     * is a duplicate UNLESS [isProvablyDistinct] proves a genuine repeat
     * purchase. [seenFull] accumulates every row's full key (mutated in place).
     *
     * Chunked folding with a carried [seenFull] and per-chunk windows padded
     * by ±1 day (see [scanPaged]) yields identical counts to a one-shot fold:
     * any DB row sharing a base key with a chunk row sits on the same UTC day
     * and is therefore inside the padded window; rows committed by earlier
     * chunks are re-read by later windows, and exact cross-chunk duplicates
     * additionally hit either [seenFull] or the window's [dbFull].
     */
    internal fun planScanBatch(
        rows: List<ParsedRow>,
        dbBaseToRefs: Map<String, Set<String>>,
        dbFull: Set<String>,
        seenFull: MutableSet<String>
    ): BatchPlan {
        val inserts = ArrayList<PendingInsert>(rows.size)
        var dup = 0
        for (r in rows) {
            val base = legacyKeyOf(r.parsed.amountMinor, r.parsed.merchant, r.date)
            val full = legacyKeyOf(r.parsed.amountMinor, r.parsed.merchant, r.date, r.body, r.sender)
            if (!seenFull.add(full)) {
                dup++
                continue
            }
            if (full in dbFull) {
                dup++
                continue
            }
            val refs = dbBaseToRefs[base]
            if (refs != null && !isProvablyDistinct(extractUpiRef(r.body), refs)) {
                dup++
                continue
            }
            inserts.add(PendingInsert(r.parsed, r.sender, r.body, r.date))
        }
        return BatchPlan(inserts, rows.size, dup)
    }

    /** Merchant-rule application shared by scan and resync (pure). */
    internal data class TaggedMerchant(
        val merchant: String,
        val category: String,
        val reviewed: Boolean
    )

    internal fun applyRules(parsed: ParsedSms, body: String, rules: List<MerchantRule>): TaggedMerchant {
        val matchedRule = rules.firstOrNull { r ->
            parsed.merchant.contains(r.pattern, ignoreCase = true) ||
                body.contains(r.pattern, ignoreCase = true)
        }
        return TaggedMerchant(
            merchant = matchedRule?.alias?.ifBlank { parsed.merchant } ?: parsed.merchant,
            category = matchedRule?.category?.ifBlank { parsed.category } ?: parsed.category,
            reviewed = matchedRule != null
        )
    }

    /**
     * Single construction site for every SMS-imported row (paged scan, resync,
     * live receiver, AI worker): identical note marker, Auto badge flag and
     * provenance columns across ingress paths. Owned by the data layer because
     * the AI worker used to assemble its own row and silently diverged from the
     * receiver (no merchant-rule application, no `reviewed`).
     *
     * [smsRef]/[smsSender] default to "" (unprovenanced) for the live-ingress
     * paths, matching [Transaction.smsRef]'s documented contract.
     */
    internal fun smsTransaction(
        amountMinor: Long,
        finalMerchant: String,
        finalCategory: String,
        timestamp: Long,
        reviewed: Boolean,
        smsRef: String = "",
        smsSender: String = "",
        smsBody: String = "",
        classificationSource: String = "",
        classificationConfidence: Float = 0f,
        predictedCategory: String = "",
        predictedTxnType: String = "",
        validationFlags: String = "",
        validationScore: Float = 1f
    ): Transaction =
        Transaction(
            amountMinor = amountMinor,
            isIncome = false,
            category = finalCategory,
            note = finalMerchant + " · Auto-imported via SMS",
            timestamp = timestamp,
            autoTagged = true,
            reviewed = reviewed,
            smsRef = smsRef,
            smsSender = smsSender,
            smsBody = smsBody,
            classificationSource = classificationSource,
            classificationConfidence = classificationConfidence,
            predictedCategory = predictedCategory.ifBlank { finalCategory },
            predictedTxnType = predictedTxnType,
            validationFlags = validationFlags,
            validationScore = validationScore
        )

    /**
     * Item 8: builds the stored row, persisting the ref/sender provenance
     * signals ([Transaction.smsRef]/[Transaction.smsSender]) that later scans
     * use for provable-distinct repeats, plus the raw [Transaction.smsBody]
     * (v5) and DB v6 validation/provenance columns.
     */
    internal fun PendingInsert.toTransaction(
        finalMerchant: String,
        finalCategory: String,
        reviewed: Boolean,
        classificationSource: String = "",
        classificationConfidence: Float = 0f,
        predictedCategory: String = "",
        predictedTxnType: String = "",
        validationFlags: String = "",
        validationScore: Float = 1f
    ): Transaction =
        smsTransaction(
            amountMinor = parsed.amountMinor,
            finalMerchant = finalMerchant,
            finalCategory = finalCategory,
            timestamp = date,
            reviewed = reviewed,
            smsRef = extractUpiRef(body),
            smsSender = senderHash(sender),
            smsBody = body,
            classificationSource = classificationSource,
            classificationConfidence = classificationConfidence,
            predictedCategory = predictedCategory.ifBlank { finalCategory },
            predictedTxnType = predictedTxnType,
            validationFlags = validationFlags,
            validationScore = validationScore
        )

    /** Production [ScanStore] over [ExpenseRepository] (single DAO gateway). */
    private class RepoScanStore(private val repo: ExpenseRepository) : ScanStore {
        override suspend fun smsKeysInRange(from: Long, to: Long): List<SmsKeyRow> =
            repo.smsKeysInRange(from, to)

        override suspend fun smsTransactionsInRange(from: Long, to: Long): List<Transaction> =
            repo.smsTransactionsInRange(from, to)

        override suspend fun smsImportCount(): Long = repo.smsImportCount()
        override suspend fun insertTransactions(txs: List<Transaction>) =
            repo.insertTransactions(txs)

        override suspend fun updateTransaction(tx: Transaction) = repo.updateTransaction(tx)
    }

    private suspend fun merchantRulesOf(context: Context): List<MerchantRule> {
        return try {
            ExpensePrefs(context).merchantRules.first()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Production [SmsPageSource] over the SMS provider. [cutoff] <= 0 disables
     * the date selection (resync scans everything, as before).
     */
    private fun contentSource(context: Context, cutoff: Long): SmsPageSource =
        SmsPageSource { limit, offset ->
            val uri = Uri.parse("content://sms/inbox")
            val projection = arrayOf("address", "body", "date")
            val selection = if (cutoff > 0) "date >= ?" else null
            val args = if (cutoff > 0) arrayOf(cutoff.toString()) else null
            val cursor = context.contentResolver.query(
                uri, projection, selection, args, "date DESC LIMIT $limit OFFSET $offset"
            ) ?: return@SmsPageSource null
            cursor.use { c ->
                val ai = c.getColumnIndexOrThrow("address")
                val bi = c.getColumnIndexOrThrow("body")
                val di = c.getColumnIndexOrThrow("date")
                val out = ArrayList<SmsRow>()
                while (c.moveToNext()) {
                    val sender = c.getString(ai) ?: continue
                    val body = c.getString(bi) ?: continue
                    val date = try {
                        c.getLong(di)
                    } catch (_: Exception) {
                        continue
                    }
                    out.add(SmsRow(sender, body, date))
                }
                out
            }
        }

    private fun checkCancelled(options: ScanOptions) {
        if (options.isCancelled?.invoke() == true) throw CancellationException("sms scan cancelled")
    }

    /**
     * Item 7: chunked scan engine. Pages the inbox date-DESC ([SmsPageSource]),
     * gates each row (sender allowlist + promo lean-out, item 10), parses with
     * the regex parser (scan stays regex-only; AI participates in resync
     * only), dedups each chunk against a ±1-day DB key window plus the
     * run-carried exact-key set, and batch-inserts each chunk's survivors in a
     * single Room transaction.
     *
     * Counter parity with the pre-paging implementation: `scanned` counts
     * parsed rows only, every pulled cursor row counts toward MAX_SCAN, and
     * date-DESC chunk order is preserved end to end.
     */
    internal suspend fun scanPaged(
        pages: SmsPageSource,
        store: ScanStore,
        rules: List<MerchantRule>,
        options: ScanOptions = ScanOptions()
    ): SmsScanResult {
        val pageSize = options.pageSize.coerceIn(1, MAX_SCAN)
        val seenFull = HashSet<String>()
        var scanned = 0
        var imported = 0
        var dup = 0
        var offset = 0
        var pulled = 0
        var snapshot: List<SmsRow>? = null
        while (pulled < MAX_SCAN) {
            coroutineContext.ensureActive()
            checkCancelled(options)
            val snap = snapshot
            val page: List<SmsRow> = if (snap != null) {
                snap.drop(offset).take(pageSize)
            } else {
                val fresh = pages.queryPage(pageSize, offset)
                    ?: throw IllegalStateException("SMS inbox not readable")
                if (fresh.size > pageSize) {
                    // Provider ignored LIMIT/OFFSET (returned more than asked):
                    // page the oversized first page in memory instead of
                    // re-querying forever. Bounded by MAX_SCAN like every path.
                    snapshot = fresh
                    fresh.take(pageSize)
                } else {
                    fresh
                }
            }
            if (page.isEmpty()) {
                options.onProgress?.invoke(scanned, imported)
                break
            }
            pulled += page.size

            val parsed = ArrayList<ParsedRow>(page.size)
            for (r in page) {
                if (!isBankSender(r.sender) || isPromoBody(r.body)) continue
                val p = try {
                    SmsParser.parse(r.body, r.sender)
                } catch (_: Exception) {
                    null
                } ?: continue
                parsed.add(ParsedRow(r.sender, r.body, r.date, p))
            }

            if (parsed.isNotEmpty()) {
                val lo = parsed.minOf { it.date } - WINDOW_PAD_MS
                val hi = parsed.maxOf { it.date } + WINDOW_PAD_MS
                val keys = store.smsKeysInRange(lo, hi)
                val dbFull = HashSet<String>(keys.size)
                val baseToRefs = HashMap<String, MutableSet<String>>()
                for (k in keys) {
                    val m = merchantOf(k.note)
                    dbFull.add(dbFullKeyOf(k.amountMinor, m, k.timestamp, k.smsRef, k.smsSender))
                    baseToRefs.getOrPut(legacyKeyOf(k.amountMinor, m, k.timestamp)) { HashSet() }
                        .add(k.smsRef)
                }
                val plan = planScanBatch(parsed, baseToRefs, dbFull, seenFull)
                scanned += plan.scanned
                dup += plan.dup
                if (plan.inserts.isNotEmpty()) {
                    checkCancelled(options)
                    val recentWindow = try {
                        store.smsTransactionsInRange(lo, hi)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    val txs = plan.inserts.map { ins ->
                        val t = applyRules(ins.parsed, ins.body, rules)
                        val detailed = try {
                            SmsParser.parseDetailed(ins.body, ins.sender)
                        } catch (_: Exception) {
                            null
                        }
                        val v = ClassificationValidator.validate(
                            parsed = ins.parsed.copy(category = t.category),
                            body = ins.body,
                            sender = ins.sender,
                            timestamp = ins.date,
                            matchSource = detailed?.matchSource ?: "keyword",
                            txnType = detailed?.txnType ?: SmsParser.txnType(ins.body),
                            isUserRule = t.reviewed,
                            recentTransactions = recentWindow
                        )
                        ins.toTransaction(
                            finalMerchant = t.merchant,
                            finalCategory = v.finalCategory,
                            reviewed = !v.needsReview,
                            classificationSource = v.source,
                            classificationConfidence = v.confidence,
                            predictedCategory = v.finalCategory,
                            predictedTxnType = v.txnType,
                            validationFlags = v.encodedFlags,
                            validationScore = v.validationScore
                        )
                    }
                    store.insertTransactions(txs)
                    imported += txs.size
                }
            }

            options.onProgress?.invoke(scanned, imported)
            val done = snapshot != null && offset + pageSize >= (snapshot?.size ?: 0)
            if (page.size < pageSize && snapshot == null) break
            if (done) break
            offset += pageSize
        }
        return SmsScanResult(scanned, imported, dup)
    }

    suspend fun scan(
        context: Context,
        repo: ExpenseRepository,
        monthsBack: Int?
    ): SmsScanResult = scan(context, repo, monthsBack, ScanOptions())

    /**
     * Item-7 chunked scan entry point. Overload defaults preserve the old
     * call shape (`ExpenseViewModel.importOldSms` compiles unchanged).
     */
    suspend fun scan(
        context: Context,
        repo: ExpenseRepository,
        monthsBack: Int?,
        options: ScanOptions
    ): SmsScanResult {
        val cutoff = if (monthsBack != null) {
            Calendar.getInstance().apply { add(Calendar.MONTH, -monthsBack) }.timeInMillis
        } else 0L
        val app = context.applicationContext
        return scanPaged(contentSource(app, cutoff), RepoScanStore(repo), merchantRulesOf(app), options)
    }

    /**
     * Re-syncs and re-analyzes SMS transactions in the database:
     * Reads the SMS inbox to find corresponding messages and re-parses with
     * the enhanced bank source detector or optional on-device AI model.
     * Updates notes to clean "Merchant · Bank" tags without creating duplicates.
     *
     * AI-PARSER (LLM-primary): when `useAi` is set AND a model file is present,
     * every candidate SMS goes through the on-device verdict model FIRST
     * ([ModelSmsParser.decideWithAi], GBNF-grammar-constrained), with the
     * deterministic regex path as validator/fallback:
     * - `Extract` → accepted ([SmsScanResult.llmUsed]++). The payload is
     *   deterministic by construction (the model contributes only the verdict;
     *   amount/merchant come from the same regex builder), but as a validator,
     *   when the regex ALSO parses with a different amount the deterministic
     *   regex amount wins (audited corpus beats model-adjacent extraction).
     * - `Skip` (clean model verdict) → SMS skipped ([SmsScanResult.llmUsed]++),
     *   even when the regex would have parsed: LLM-primary means the model is
     *   the import-worthiness decider, not a last resort. (`useAi = false`
     *   preserves the old pure-regex behavior exactly.)
     * - `Error` (or an exception from the seam) → per-SMS regex fallback
     *   ([SmsScanResult.llmFallback]++).
     * When `useAi` is set but NO model file exists, the resync still completes
     * on the regex path (frozen behavior) and reports
     * [SmsScanResult.aiUnavailable] = true so the UI wave can prompt download
     * instead of silently degrading.
     */
    suspend fun resync(
        context: Context,
        repo: ExpenseRepository,
        useAi: Boolean
    ): SmsScanResult = resync(context, repo, useAi, ScanOptions())

    /**
     * AI-PARSER + item-7 chunked resync entry point. Overload defaults preserve
     * the old call shape (`ExpenseViewModel.resyncSmsTransactions` unchanged).
     */
    suspend fun resync(
        context: Context,
        repo: ExpenseRepository,
        useAi: Boolean,
        options: ScanOptions
    ): SmsScanResult {
        val app = context.applicationContext
        val hasThx = ModelManager.hasThxModel(app)
        val available = hasThx || ModelManager.modelReady(app)
        val decide: (suspend (String, String) -> LlmDecision)? =
            if (useAi && available) {
                if (hasThx) {
                    { body, sender -> adaptThxDecision(app, body, sender) }
                } else {
                    { body, sender -> adaptAiDecision(body, sender, ModelManager.activeModelFile(app).absolutePath) }
                }
            } else null
        val r = try {
            resyncPaged(
                contentSource(app, 0L),
                RepoScanStore(repo),
                merchantRulesOf(app),
                ResyncAi(requested = useAi, available = available, decide = decide),
                options
            )
        } finally {
            // Release cached llama.cpp session after the resync batch finishes.
            if (useAi && available) {
                ModelSmsParser.endSession()
            }
        }
        // DEBUG-ONLY aggregate quality audit (see AccuracyAudit). Sweeps the
        // inbox and writes COUNTS -- never message text, merchant names, senders
        // or amounts -- to the app's external files dir, so it can be read with
        // a plain `adb pull` and no root.
        //
        // Gated on the application's runtime debuggable flag rather than
        // BuildConfig.DEBUG: AGP 8 does not generate BuildConfig unless the
        // module opts in via buildFeatures, and this must never require a build
        // change. A release build is not debuggable, so the audit cannot run --
        // and therefore cannot write, in production.
        val debuggable =
            (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            AccuracyAudit.write(app.getExternalFilesDir(null), contentSource(app, 0L), "debug")
        }
        return r.copy(aiUnavailable = useAi && !available)
    }

    /** Production adapter: THX-01 v2 ONNX decision engine to [LlmDecision]. Total, never throws. */
    private suspend fun adaptThxDecision(context: Context, body: String, sender: String): LlmDecision {
        return try {
            when (val d = ModelSmsParser.decideWithThx(context, body, sender)) {
                is AiDecision.Extract -> LlmDecision.Extract(d.parsed, d.signal)
                AiDecision.Skip -> LlmDecision.Skip
                is AiDecision.Error -> LlmDecision.Error
            }
        } catch (_: Exception) {
            LlmDecision.Error
        }
    }

    /** Production adapter: `ai/` verdicts to the data-side [LlmDecision] seam. Total, never throws. */
    private suspend fun adaptAiDecision(body: String, sender: String, modelPath: String): LlmDecision {
        return try {
            when (val d = ModelSmsParser.decideWithAi(body, sender, modelPath)) {
                is AiDecision.Extract -> LlmDecision.Extract(d.parsed, d.signal)
                AiDecision.Skip -> LlmDecision.Skip
                is AiDecision.Error -> LlmDecision.Error
            }
        } catch (_: Exception) {
            LlmDecision.Error
        }
    }

    /**
     * Item 7 + AI-PARSER: chunked resync engine. Pages the inbox date-DESC,
     * gates each row (sender allowlist + promo lean-out), parses per the
     * LLM-primary policy (see [resync]), then matches each parsed SMS against
     * the DB rows in a ±1-day window by the merchant-aware base key and
     * updates differing notes/categories. Genuine duplicates sharing a key are
     * ALL updated (loop preserved from the pre-paging implementation).
     */
    internal suspend fun resyncPaged(
        pages: SmsPageSource,
        store: ScanStore,
        rules: List<MerchantRule>,
        ai: ResyncAi,
        options: ScanOptions = ScanOptions()
    ): SmsScanResult {
        if (store.smsImportCount() == 0L) {
            // QA defect #1: distinguish "nothing imported yet" from "empty
            // inbox" — the inbox may be full while there is nothing to re-tag.
            return SmsScanResult(
                0, 0, 0, 0,
                aiUnavailable = ai.requested && !ai.available,
                noImportedRows = true
            )
        }
        // LLM-primary exactly when requested AND a model is present AND a
        // verdict function was supplied (tests may pass available=true with a
        // fake; production always supplies both together).
        val useLlm = ai.requested && ai.available && ai.decide != null
        val pageSize = options.pageSize.coerceIn(1, MAX_SCAN)
        var scanned = 0
        var updated = 0
        var llmUsed = 0
        var llmFallback = 0
        var offset = 0
        var pulled = 0
        var snapshot: List<SmsRow>? = null

        // One parsed candidate plus the original row fields needed downstream.
        data class Candidate(
            val sender: String,
            val body: String,
            val date: Long,
            val parsed: ParsedSms,
            val llmSignal: LlmValidationSignal? = null
        )

        while (pulled < MAX_SCAN) {
            coroutineContext.ensureActive()
            checkCancelled(options)
            val snap = snapshot
            val page: List<SmsRow> = if (snap != null) {
                snap.drop(offset).take(pageSize)
            } else {
                val fresh = pages.queryPage(pageSize, offset)
                    ?: throw IllegalStateException("SMS inbox not readable")
                if (fresh.size > pageSize) {
                    snapshot = fresh
                    fresh.take(pageSize)
                } else {
                    fresh
                }
            }
            if (page.isEmpty()) {
                options.onProgress?.invoke(scanned, 0)
                break
            }
            pulled += page.size

            val candidates = ArrayList<Candidate>()
            for (r in page) {
                if (!isBankSender(r.sender) || isPromoBody(r.body)) continue
                val regexParsed = try {
                    SmsParser.parse(r.body, r.sender)
                } catch (_: Exception) {
                    null
                }
                var llmSig: LlmValidationSignal? = null
                val parsed: ParsedSms? = if (useLlm) {
                    val verdict = try {
                        ai.decide!!.invoke(r.body, r.sender)
                    } catch (_: Exception) {
                        LlmDecision.Error
                    }
                    when (verdict) {
                        is LlmDecision.Extract -> {
                            llmUsed++
                            llmSig = verdict.signal
                            val v = verdict.parsed
                            if (regexParsed != null && regexParsed.amountMinor != v.amountMinor) {
                                v.copy(amountMinor = regexParsed.amountMinor)
                            } else {
                                v
                            }
                        }

                        LlmDecision.Skip -> {
                            llmUsed++
                            continue
                        }

                        LlmDecision.Error -> {
                            llmFallback++
                            regexParsed
                        }
                    }
                } else {
                    regexParsed
                }
                if (parsed == null) continue
                scanned++
                candidates.add(Candidate(r.sender, r.body, r.date, parsed, llmSig))
            }

            // Phase 0 RE-DERIVE -- rows that carry their original message (v5+).
            //
            // This is the deterministic path and the reason smsBody exists: the
            // row owns its own SMS, so re-parsing it cannot collide with any
            // other row and needs no matching heuristic at all. Everything below
            // exists only for rows imported before v5, which kept the parser's
            // CONCLUSION but discarded the message -- those cannot be re-derived
            // and must be guessed at by matching the inbox back onto them.
            //
            // Guard: only rows still carrying the auto-import marker are
            // rewritten, so a user-renamed or user-recategorised row is never
            // clobbered by a re-parse.
            val reDerived = HashSet<Long>()
            // First page only: both passes below are full-table sweeps, not
            // per-page work.
            if (offset == 0) {
                // Attach messages to pre-v5 rows first, so the re-derive pass has
                // something to work from. Without this, the rows already imported
                // before v5 stay permanently un-derivable.
                backfillSmsBodies(pages, store)
            }
            if (offset == 0) run {
                val all = store.smsTransactionsInRange(0L, Long.MAX_VALUE)
                for (existingTx in all) {
                    if (existingTx.smsBody.isBlank()) continue
                    if (!existingTx.autoTagged) continue
                    if (!existingTx.note.endsWith(AUTO_IMPORT_MARKER)) continue
                    val parsed = SmsParser.parse(existingTx.smsBody, existingTx.smsSender)
                        ?: continue
                    val t = applyRules(parsed, existingTx.smsBody, rules)
                    val newNote = t.merchant + AUTO_IMPORT_MARKER
                    if (existingTx.note != newNote || existingTx.category != t.category) {
                        store.updateTransaction(
                            existingTx.copy(
                                note = newNote,
                                category = t.category
                            )
                        )
                        updated++
                    }
                    reDerived.add(existingTx.id)
                }
            }

            if (candidates.isNotEmpty()) {
                val lo = candidates.minOf { it.date } - WINDOW_PAD_MS
                val hi = candidates.maxOf { it.date } + WINDOW_PAD_MS
                // Rows already re-derived above are correct; keep them out of the
                // guessing below so a heuristic match cannot undo a deterministic one.
                val inRange = store.smsTransactionsInRange(lo, hi).filter { it.id !in reDerived }
                val txMap = inRange.groupBy { keyOf(it.amountMinor, merchantOf(it.note), it.timestamp) }
                val matchedIds = HashSet<Long>()
                val matchedCandidates = HashSet<Int>()

                // Phase 1 -- identity match, merchant included.
                for ((ci, c) in candidates.withIndex()) {
                    val matchingTxs = txMap[keyOf(c.parsed.amountMinor, c.parsed.merchant, c.date)] ?: continue
                    for (existingTx in matchingTxs) {
                        val t = applyRules(c.parsed, c.body, rules)
                        val detailed = try {
                            SmsParser.parseDetailed(c.body, c.sender)
                        } catch (_: Exception) {
                            null
                        }
                        val v = ClassificationValidator.validate(
                            parsed = c.parsed.copy(category = t.category),
                            body = c.body,
                            sender = c.sender,
                            timestamp = existingTx.timestamp,
                            matchSource = detailed?.matchSource ?: "keyword",
                            txnType = detailed?.txnType ?: SmsParser.txnType(c.body),
                            isUserRule = t.reviewed,
                            llmSignal = c.llmSignal
                        )
                        val newNote = t.merchant + " · Auto-imported via SMS"
                        matchedIds.add(existingTx.id)
                        matchedCandidates.add(ci)
                        if (existingTx.note != newNote ||
                            existingTx.category != v.finalCategory ||
                            existingTx.classificationSource != v.source ||
                            existingTx.validationFlags != v.encodedFlags
                        ) {
                            store.updateTransaction(
                                existingTx.copy(
                                    note = newNote,
                                    category = v.finalCategory,
                                    classificationSource = v.source,
                                    classificationConfidence = v.confidence,
                                    predictedCategory = existingTx.predictedCategory.ifBlank { v.finalCategory },
                                    predictedTxnType = v.txnType,
                                    validationFlags = v.encodedFlags,
                                    validationScore = v.validationScore
                                )
                            )
                            updated++
                        }
                    }
                }

                // Phase 2 REPAIR -- rows whose merchant was recorded WRONG at
                // import time. A corrected merchant changes keyOf(..), so phase 1
                // can never match those rows: it only ever re-confirms rows that
                // were already right. That inversion is why a resync could report
                // success while leaving every bad merchant name in place.
                //
                // Repair therefore matches on the MERCHANT-INDEPENDENT identity
                // (amount | sender | UTC-day) instead, and only repairs an
                // unambiguous hit: if two or more unmatched rows share that
                // identity we cannot tell which one this message produced, so we
                // leave both alone rather than write a name onto the wrong row.
                val repairMap = inRange
                    .filter { it.id !in matchedIds }
                    .groupBy { repairKeyOf(it.amountMinor, it.smsSender, it.timestamp) }
                val claimed = HashSet<Long>()
                for ((ci, c) in candidates.withIndex()) {
                    if (ci in matchedCandidates) continue
                    val pool = repairMap[repairKeyOf(c.parsed.amountMinor, c.sender, c.date)]
                        ?.filter { it.id !in claimed }
                    if (pool == null || pool.size != 1) continue
                    val existingTx = pool[0]
                    val t = applyRules(c.parsed, c.body, rules)
                    val detailed = try {
                        SmsParser.parseDetailed(c.body, c.sender)
                    } catch (_: Exception) {
                        null
                    }
                    val v = ClassificationValidator.validate(
                        parsed = c.parsed.copy(category = t.category),
                        body = c.body,
                        sender = c.sender,
                        timestamp = existingTx.timestamp,
                        matchSource = detailed?.matchSource ?: "keyword",
                        txnType = detailed?.txnType ?: SmsParser.txnType(c.body),
                        isUserRule = t.reviewed,
                        llmSignal = c.llmSignal
                    )
                    val newNote = t.merchant + " · Auto-imported via SMS"
                    if (existingTx.note != newNote ||
                        existingTx.category != v.finalCategory ||
                        existingTx.classificationSource != v.source ||
                        existingTx.validationFlags != v.encodedFlags
                    ) {
                        store.updateTransaction(
                            existingTx.copy(
                                note = newNote,
                                category = v.finalCategory,
                                classificationSource = v.source,
                                classificationConfidence = v.confidence,
                                predictedCategory = existingTx.predictedCategory.ifBlank { v.finalCategory },
                                predictedTxnType = v.txnType,
                                validationFlags = v.encodedFlags,
                                validationScore = v.validationScore
                            )
                        )
                        updated++
                    }
                    claimed.add(existingTx.id)
                }
            }

            options.onProgress?.invoke(scanned, 0)
            val done = snapshot != null && offset + pageSize >= (snapshot?.size ?: 0)
            if (page.size < pageSize && snapshot == null) break
            if (done) break
            offset += pageSize
        }
        return SmsScanResult(
            scanned, 0, 0, updated,
            llmUsed = llmUsed,
            llmFallback = llmFallback,
            aiUnavailable = ai.requested && !ai.available
        )
    }
}
