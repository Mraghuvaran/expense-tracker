package com.minimalist.expenses.data

import android.util.Log
import java.io.File

/**
 * Debug-only, AGGREGATE-ONLY parser quality audit.
 *
 * ## Why this exists
 *
 * Every parser change so far was made blind: there was no labelled corpus and no
 * number to move, so "is this better?" could only be answered by argument. This
 * produces that number from real messages, on the device, without any message
 * ever leaving it.
 *
 * ## Privacy contract (enforced by the schema, not by convention)
 *
 * The emitted document contains ONLY:
 *  - counters (`Int`/`Long`),
 *  - fixed enum labels (the 9+4 canonical category names, which are product
 *    constants, not user data), and
 *  - ratios derived from those counters.
 *
 * It never contains a message body, a merchant name, a sender ID, an amount, a
 * timestamp, a message hash, or any substring of any of those. There is no free
 * text field in the schema, so there is no field a body could leak into. See
 * `AccuracyAuditTest`, which asserts the rendered document contains no digits
 * from the input bodies and no alphabetic token longer than a category name.
 *
 * The only value derived from message content is a set of *counts*; a count is
 * not invertible into the message it counted.
 *
 * ## How to read the numbers
 *
 *  - `genericMerchantPct` -- parsed rows whose merchant fell back to a
 *    placeholder. This is the headline defect: it means extraction failed and
 *    the row is useless to the user even though it imported.
 *  - `otherPct` -- parsed rows categorised `Other`. A high value means the
 *    merchant vocabulary has no coverage, not that the message was unclear.
 *  - `rejectedPct` -- bodies refused by the gates (promo/OTP/notice/no intent).
 *    A HEALTHY parser wants this high; it is not an error count.
 *  - `dupSuspect` -- same (amount|sender|UTC-day) appearing more than once.
 *    Feeds the "did we import the same message twice" question.
 *
 * Deliberately NOT computed: precision/recall against ground truth, which needs
 * labels this app does not yet collect. Adding a user-correction comparison is
 * the next step, and is the only way to reach a real accuracy figure.
 */
internal object AccuracyAudit {

    const val FILE_NAME = "accuracy.json"

    /** Local-only companion: real merchant strings, for the device owner to read. */
    const val LOCAL_FILE_NAME = "uncategorised_merchants.txt"

    /** Merchant shapes that mean "extraction failed", mirrored from SmsParser. */
    private val BARE_SENDER_CODE = Regex("^[A-Z]{4,10}$")
    private val UPI_REF_FALLBACK = Regex("^UPI \\d{4}$")
    private val BARE_MOBILE = Regex("^\\d{10}$")

    /** Rs 1,00,000 in paise -- a spend this large is far more likely a balance. */
    private const val IMPLAUSIBLE_SPEND_MINOR = 10_000_000L

    data class Stats(
        val total: Int = 0,
        val parsed: Int = 0,
        val abstained: Int = 0,
        val rejected: Int = 0,
        val genericMerchant: Int = 0,
        val otherCategory: Int = 0,
        val implausibleAmount: Int = 0,
        val dupSuspect: Int = 0,
        val categoryCounts: Map<String, Int> = emptyMap(),
        // --- uncategorised-merchant SHAPE statistics (privacy-preserving) ---
        val otherDistinctTokens: Int = 0,
        val otherTokenLenBuckets: Map<String, Int> = emptyMap(),
        val otherDigitOnlyTokens: Int = 0,
        val otherContainsDigitTokens: Int = 0,
        val otherMultiWordTokens: Int = 0,
        val otherTopShapes: Map<String, Int> = emptyMap(),
        /** Top uncategorised merchant strings -- written to the LOCAL file only. */
        val otherTopMerchants: List<Pair<String, Int>> = emptyList()
    )

    /**
     * Sweep the inbox once and aggregate. Never throws: a failure here must not
     * break the user's re-sync, so every step degrades to a zero count.
     */
    suspend fun sweep(pages: SmsPageSource, pageSize: Int = 500): Stats {
        var total = 0
        var parsed = 0
        var abstained = 0
        var rejected = 0
        var generic = 0
        var other = 0
        var implausible = 0
        val cats = LinkedHashMap<String, Int>()
        val identities = HashMap<String, Int>()
        val otherMerchantCounts = HashMap<String, Int>()

        var offset = 0
        while (offset < 1_000_000) {
            val page = try {
                pages.queryPage(pageSize, offset)
            } catch (_: Exception) {
                null
            } ?: break
            if (page.isEmpty()) break

            for (row in page) {
                total++
                val body = row.body
                val p = try {
                    SmsParser.parse(body, row.sender)
                } catch (_: Exception) {
                    null
                }
                if (p != null) {
                    parsed++
                    val m = p.merchant.trim()
                    if (m.isEmpty() || m == "Bank Debit" ||
                        BARE_SENDER_CODE.matches(m) || UPI_REF_FALLBACK.matches(m) ||
                        BARE_MOBILE.matches(m)
                    ) {
                        generic++
                    }
                    cats[p.category] = (cats[p.category] ?: 0) + 1
                    if (p.category == "Other") {
                        other++
                        val merchant = merchantOf(p.merchant)
                        if (merchant.isNotEmpty()) {
                            otherMerchantCounts[merchant] = (otherMerchantCounts[merchant] ?: 0) + 1
                        }
                    }
                    if (p.amountMinor > IMPLAUSIBLE_SPEND_MINOR) implausible++
                    // Merchant-independent identity, same basis as the resync
                    // repair key, so the duplicate signal is comparable to it.
                    val id = "${p.amountMinor}|${row.sender.trim().uppercase()}|${row.date / 86_400_000L}"
                    identities[id] = (identities[id] ?: 0) + 1
                } else if (try {
                        SmsParser.abstains(body, row.sender)
                    } catch (_: Exception) {
                        false
                    }
                ) {
                    abstained++
                } else {
                    rejected++
                }
            }
            if (page.size < pageSize) break
            offset += pageSize
        }

        // --- uncategorised-merchant SHAPES (safe to share) ---
        // A shape is the character-class run-length of a merchant string, so
        // "SWIGGY" and "ZOMATO" both reduce to "a6". It is deliberately lossy:
        // it reveals how merchant names are STRUCTURED (single word? digits?
        // two-word person name?) without revealing which merchants they are.
        val lenBuckets = HashMap<String, Int>()
        val shapes = HashMap<String, Int>()
        var digitOnly = 0
        var hasDigit = 0
        var multiWord = 0
        for ((m, n) in otherMerchantCounts) {
            val len = m.length
            val bucket = when {
                len <= 3 -> "1-3"
                len <= 6 -> "4-6"
                len <= 10 -> "7-10"
                else -> "11+"
            }
            lenBuckets[bucket] = (lenBuckets[bucket] ?: 0) + n
            if (m.all { it.isDigit() }) digitOnly += n
            if (m.any { it.isDigit() }) hasDigit += n
            if (m.contains(' ')) multiWord += n
            val sh = shapeOf(m)
            shapes[sh] = (shapes[sh] ?: 0) + n
        }

        return Stats(
            total = total,
            parsed = parsed,
            abstained = abstained,
            rejected = rejected,
            genericMerchant = generic,
            otherCategory = other,
            implausibleAmount = implausible,
            dupSuspect = identities.values.sumOf { if (it > 1) it - 1 else 0 },
            categoryCounts = cats,
            otherDistinctTokens = otherMerchantCounts.size,
            otherTokenLenBuckets = lenBuckets,
            otherDigitOnlyTokens = digitOnly,
            otherContainsDigitTokens = hasDigit,
            otherMultiWordTokens = multiWord,
            otherTopShapes = shapes.entries.sortedByDescending { it.value }.take(20)
                .associate { it.key to it.value },
            otherTopMerchants = otherMerchantCounts.entries.sortedByDescending { it.value }
                .take(200).map { it.key to it.value }
        )
    }

    /** Merchant portion of a stored note ("NAME · BANK · digits · Auto-imported…"). */
    private fun merchantOf(note: String): String =
        note.substringBefore(" · Auto-imported").substringBefore(" ·").trim()

    /**
     * Character-class run-length signature: letters -> 'a', digits -> '9',
     * spaces -> '_', anything else -> '#', with runs collapsed.
     * "SWIGGY" -> "a6";  "9810012345" -> "910";  "rahul.sharma" -> "a5#a6".
     */
    private fun shapeOf(s: String): String {
        val sb = StringBuilder(12)
        var prev = ' '
        var run = 0
        fun flush() {
            if (run > 0) sb.append(prev).append(run)
            run = 0
        }
        for (c in s) {
            val cls = when {
                c.isDigit() -> '9'
                c.isLetter() -> 'a'
                c == ' ' -> '_'
                else -> '#'
            }
            if (cls == prev) run++ else { flush(); prev = cls; run = 1 }
        }
        flush()
        return sb.toString()
    }

    /** Renders [Stats] as a numbers-and-enum-labels-only JSON document. */
    fun render(s: Stats, version: String, parserVersion: Int = 1): String {
        fun pct(n: Int) =
            if (s.total == 0) 0.0 else Math.round(n * 10000.0 / s.total) / 100.0
        fun pctOfParsed(n: Int) =
            if (s.parsed == 0) 0.0 else Math.round(n * 10000.0 / s.parsed) / 100.0

        val sb = StringBuilder(1024)
        sb.append("{\n")
        sb.append("  \"appVersion\": \"").append(version.replace("\"", "")).append("\",\n")
        sb.append("  \"parserVersion\": ").append(parserVersion).append(",\n")
        sb.append("  \"total\": ").append(s.total).append(",\n")
        sb.append("  \"parsed\": ").append(s.parsed).append(",\n")
        sb.append("  \"abstained\": ").append(s.abstained).append(",\n")
        sb.append("  \"rejected\": ").append(s.rejected).append(",\n")
        sb.append("  \"parsedPct\": ").append(pct(s.parsed)).append(",\n")
        sb.append("  \"rejectedPct\": ").append(pct(s.rejected)).append(",\n")
        sb.append("  \"genericMerchant\": ").append(s.genericMerchant).append(",\n")
        sb.append("  \"genericMerchantPctOfParsed\": ").append(pctOfParsed(s.genericMerchant)).append(",\n")
        sb.append("  \"otherCategory\": ").append(s.otherCategory).append(",\n")
        sb.append("  \"otherPctOfParsed\": ").append(pctOfParsed(s.otherCategory)).append(",\n")
        sb.append("  \"implausibleAmount\": ").append(s.implausibleAmount).append(",\n")
        sb.append("  \"dupSuspect\": ").append(s.dupSuspect).append(",\n")
        sb.append("  \"categoryCounts\": {")
        sb.append(
            s.categoryCounts.entries
                .sortedByDescending { it.value }
                .joinToString(", ") { "\"${it.key}\": ${it.value}" }
        )
        sb.append("},\n")
        sb.append("  \"otherDistinctMerchants\": ").append(s.otherDistinctTokens).append(",\n")
        sb.append("  \"otherTokenLenBuckets\": {")
        sb.append(
            s.otherTokenLenBuckets.entries.joinToString(", ") { "\"${it.key}\": ${it.value}" }
        )
        sb.append("},\n")
        sb.append("  \"otherDigitOnly\": ").append(s.otherDigitOnlyTokens).append(",\n")
        sb.append("  \"otherContainsDigit\": ").append(s.otherContainsDigitTokens).append(",\n")
        sb.append("  \"otherMultiWord\": ").append(s.otherMultiWordTokens).append(",\n")
        sb.append("  \"otherTopShapes\": {")
        sb.append(
            s.otherTopShapes.entries.joinToString(", ") { "\"${it.key}\": ${it.value}" }
        )
        sb.append("}\n}\n")
        return sb.toString()
    }

    /**
     * LOCAL-ONLY companion file: the top uncategorised merchant strings
     * themselves, so the owner can review what the parser failed to categorise
     * and decide what to do about it.
     *
     * Deliberately a SEPARATE file from [render]'s output. The aggregate document
     * is safe to share; this one contains real merchant names and is intended to
     * be read by the device owner, not pulled off the device.
     */
    fun renderLocalCandidates(s: Stats): String {
        val sb = StringBuilder(4096)
        sb.append("Top uncategorised merchants (LOCAL REVIEW ONLY)\n")
        sb.append("distinct=").append(s.otherDistinctTokens)
            .append("  rows=").append(s.otherCategory).append("\n\n")
        for ((m, n) in s.otherTopMerchants) {
            sb.append(String.format("%6d  %s%n", n, m))
        }
        return sb.toString()
    }

    /**
     * Sweep, render, and write to the app's EXTERNAL files dir so it can be
     * pulled with plain `adb pull` (no root, no `run-as`, no shell on the app's
     * private storage). Returns the file, or null when storage is unavailable.
     */
    suspend fun write(
        outDir: File?,
        pages: SmsPageSource,
        version: String
    ): File? {
        if (outDir == null) return null
        return try {
            val s = sweep(pages)
            val f = File(outDir, FILE_NAME)
            f.writeText(render(s, version))
            // Separate, clearly-labelled local file: real merchant strings for
            // the owner. Not part of the shareable aggregate document.
            File(outDir, LOCAL_FILE_NAME).writeText(renderLocalCandidates(s))
            Log.i("Expenses", "accuracy audit written: ${s.total} scanned")
            f
        } catch (e: Exception) {
            Log.e("Expenses", "accuracy audit failed: ${e.message}")
            null
        }
    }
}
