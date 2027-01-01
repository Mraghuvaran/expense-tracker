package com.minimalist.expenses.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Item-12 restore hardening: backups larger than ~10MB are rejected BEFORE
 * parsing (DoS/accidental-giant-file guard). Compared against the UTF-8 byte
 * size of the input, not its char count.
 */
internal const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

/**
 * Item 12: fully-parsed backup snapshot. [parseBackup] builds this in memory
 * ("parse-to-temp") and only a complete, valid snapshot ever reaches the
 * database, so corrupt/oversize inputs leave the DB untouched — unlike the old
 * implementation, which cleared all tables first and could wipe user data on a
 * mid-file parse failure.
 *
 * Field mapping mirrors the historical `importJson` exactly (same keys,
 * defaults, and filters: `autoTagged` derived from the note marker, blank
 * categories → "Other", zero-cap budgets skipped). The JSON wire schema stays
 * v1 and gains one additive key, `reviewed` (see `exportJson`); files without
 * it restore exactly as before. No `smsRef`/`smsSender` keys: restored rows
 * get "" provenance and are treated as legacy-unprovenanced by scan dedup
 * (documented in `Transaction.smsRef`).
 */
internal data class ParsedBackup(
    val txs: List<Transaction>,
    val budgets: List<Budget>,
    val bills: List<BillWithShares>
)

/**
 * Item 12: pure validation + parse of a backup document. Returns null (caller
 * maps to -1, keeping the existing `importJson`/confirm-dialog contract) when
 * the input is oversize, malformed, truncated, or the wrong schema version.
 * Touches no DAO/DB state — safe to call speculatively.
 */
internal fun parseBackup(json: String, nowMillis: Long = System.currentTimeMillis()): ParsedBackup? {
    return try {
        if (json.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) return null
        val o = JSONObject(json)
        if (o.optInt("v", 0) != 1) return null
        val txArr = o.optJSONArray("transactions") ?: JSONArray()
        val txs = ArrayList<Transaction>(txArr.length())
        for (i in 0 until txArr.length()) {
            val t = txArr.getJSONObject(i)
            val note = t.optString("note", "")
            txs.add(
                Transaction(
                    amountMinor = t.optLong("amountMinor", 0),
                    isIncome = t.optBoolean("isIncome", false),
                    category = t.optString("category", "Other").ifBlank { "Other" },
                    note = note,
                    timestamp = t.optLong("timestamp", nowMillis),
                    autoTagged = note.contains(" · Auto-imported via SMS"),
                    // Additive v1 key written by current exports; absent in
                    // older files, where the prior behavior (unreviewed) stands.
                    reviewed = t.optBoolean("reviewed", false),
                    classificationSource = t.optString("classificationSource", ""),
                    classificationConfidence = t.optDouble("classificationConfidence", 0.0).toFloat(),
                    predictedCategory = t.optString("predictedCategory", ""),
                    predictedTxnType = t.optString("predictedTxnType", ""),
                    validationFlags = t.optString("validationFlags", ""),
                    validationScore = t.optDouble("validationScore", 1.0).toFloat()
                )
            )
        }
        val bArr = o.optJSONArray("budgets") ?: JSONArray()
        val budgets = ArrayList<Budget>(bArr.length())
        for (i in 0 until bArr.length()) {
            val b = bArr.getJSONObject(i)
            val cap = b.optLong("monthlyCapMinor", 0)
            if (cap > 0) {
                budgets.add(
                    Budget(
                        category = b.optString("category", "Other"),
                        monthlyCapMinor = cap
                    )
                )
            }
        }
        val billsArr = o.optJSONArray("bills") ?: JSONArray()
        val bills = ArrayList<BillWithShares>(billsArr.length())
        for (i in 0 until billsArr.length()) {
            val bl = billsArr.getJSONObject(i)
            val sharesArr = bl.optJSONArray("shares") ?: JSONArray()
            val shares = ArrayList<SplitShare>(sharesArr.length())
            for (j in 0 until sharesArr.length()) {
                val s = sharesArr.getJSONObject(j)
                shares.add(
                    SplitShare(
                        billId = 0L,
                        person = s.optString("person", "?"),
                        shareMinor = s.optLong("shareMinor", 0),
                        settled = s.optBoolean("settled", false)
                    )
                )
            }
            bills.add(
                BillWithShares(
                    SplitBill(
                        title = bl.optString("title", "Split bill"),
                        totalMinor = bl.optLong("totalMinor", 0),
                        payer = bl.optString("payer", "Me"),
                        paidByMe = bl.optBoolean("paidByMe", true),
                        timestamp = bl.optLong("timestamp", nowMillis)
                    ),
                    shares
                )
            )
        }
        ParsedBackup(txs, budgets, bills)
    } catch (_: Exception) {
        null
    }
}

/**
 * Item-12 narrow restore seam: one atomic whole-database swap. Production uses
 * [RoomBackupStore]; JVM tests inject fakes to prove corrupt/oversize inputs
 * never reach the store.
 */
internal interface BackupStore {
    /** Atomically replaces all user tables with [backup]; must be transactional. */
    suspend fun swap(backup: ParsedBackup)
}

/**
 * Item 12: applies a validated snapshot. Null (invalid) input → -1 without
 * touching [store]; store exceptions (e.g. constraint violations mid-swap,
 * rolled back by the transaction) → -1.
 */
internal suspend fun importParsed(backup: ParsedBackup?, store: BackupStore): Int {
    if (backup == null) return -1
    return try {
        store.swap(backup)
        backup.txs.size
    } catch (_: Exception) {
        -1
    }
}

/**
 * Item-12 production store: clears and re-inserts every user table inside ONE
 * `withTransaction` block (room-ktx), so the swap is atomic — no window where
 * the database is half-restored. Bill ids are re-keyed to the freshly
 * generated row ids (split shares follow), exactly as the old implementation
 * did, minus the wipe-before-validate hazard.
 */
private class RoomBackupStore(
    private val db: AppDatabase,
    private val dao: ExpenseDao
) : BackupStore {
    override suspend fun swap(backup: ParsedBackup) {
        db.withTransaction {
            dao.clearTransactions()
            dao.clearBudgets()
            dao.clearSplitBills()
            dao.clearSplitShares()
            if (backup.txs.isNotEmpty()) dao.insertTransactions(backup.txs)
            for (b in backup.budgets) dao.upsertBudget(b)
            for ((bill, shares) in backup.bills) {
                val billId = dao.insertSplitBill(bill.copy(id = 0L))
                if (shares.isNotEmpty()) {
                    dao.insertSplitShares(shares.map { it.copy(id = 0L, billId = billId) })
                }
            }
        }
    }
}

object Categories {
    val EXPENSE = listOf(
        "Food & Drink", "Groceries", "Transport", "Shopping",
        "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other"
    )
    const val TRANSFER = "Transfers"
    val INCOME = listOf("Salary", "Freelance", "Interest", "Other")
}

class ExpenseRepository(context: Context) {
    private val db = AppDatabase.get(context)
    private val dao = db.expenseDao()

    fun transactionsInRange(from: Long, to: Long): Flow<List<Transaction>> =
        dao.transactionsInRange(from, to)

    /** Full activity list, newest first (History screen: list, count, total). */
    fun allTransactions(): Flow<List<Transaction>> = dao.allTransactions()

    fun spentInRange(from: Long, to: Long): Flow<Long> = dao.spentInRange(from, to)
    fun earnedInRange(from: Long, to: Long): Flow<Long> = dao.earnedInRange(from, to)
    fun spendByCategory(from: Long, to: Long): Flow<List<CategoryTotal>> =
        dao.spendByCategory(from, to)

    fun allBudgets(): Flow<List<Budget>> = dao.allBudgets()

    suspend fun addTransaction(tx: Transaction): Long = dao.insertTransaction(tx)
    fun reviewQueue(limit: Int): Flow<List<Transaction>> = dao.reviewQueue(limit)
    suspend fun allTransactionsOnce(): List<Transaction> = dao.allTransactionsOnce()
    suspend fun deleteTransaction(id: Long) = dao.deleteTransaction(id)
    suspend fun updateTransaction(tx: Transaction) = dao.updateTransaction(tx)

    /**
     * Item 7: windowed key read for chunked scan dedup — only the needed
     * columns, never full entities.
     */
    suspend fun smsKeysInRange(from: Long, to: Long): List<SmsKeyRow> =
        dao.smsKeysInRange(from, to)

    /**
     * Item 7: windowed full-row read for chunked resync matching
     * (updates need whole entities).
     */
    suspend fun smsTransactionsInRange(from: Long, to: Long): List<Transaction> =
        dao.smsTransactionsInRange(from, to)

    /** Item 7: cheap non-empty check so resync never pulls rows just to count. */
    suspend fun smsImportCount(): Long = dao.smsImportCount()

    /** First-run gate: true when the user already has transactions. */
    suspend fun hasAnyTransaction(): Boolean = dao.transactionCount() > 0

    /**
     * Item 7: one chunk's batch insert, committed atomically in a single Room
     * transaction (`withTransaction` from room-ktx).
     */
    suspend fun insertTransactions(txs: List<Transaction>) {
        if (txs.isEmpty()) return
        db.withTransaction { dao.insertTransactions(txs) }
    }

    /** One-time v3 taxonomy heal: remaps legacy category names to canonical 9. */
    suspend fun migrateTaxonomyV3() {
        dao.renameCategory("Food", "Food & Drink")
        dao.renameCategory("Travel", "Transport")
        dao.renameCategory("Bills", "Bills & Utilities")
        dao.renameCategory("Grocery", "Groceries")
        dao.renameCategory("Fun", "Shopping")
    }
    suspend fun upsertBudget(budget: Budget) = dao.upsertBudget(budget)
    suspend fun deleteBudget(category: String) = dao.deleteBudget(category)
    suspend fun allBudgetsOnce(): List<Budget> = dao.allBudgetsOnce()
    suspend fun spentForCategory(category: String, from: Long, to: Long): Long =
        dao.spentForCategory(category, from, to)

    fun allBills(): Flow<List<SplitBill>> = dao.allSplitBills()
    suspend fun allBillsOnce(): List<SplitBill> = dao.allSplitBillsOnce()
    suspend fun sharesForBill(billId: Long): List<SplitShare> = dao.sharesForBill(billId).first()
    suspend fun insertBill(bill: SplitBill): Long = dao.insertSplitBill(bill)
    suspend fun insertShares(shares: List<SplitShare>) = dao.insertSplitShares(shares)
    suspend fun updateShare(share: SplitShare) = dao.setShareSettled(share.id, share.settled)
    suspend fun deleteBill(bill: SplitBill) = dao.deleteSplitBill(bill.id)
    suspend fun deleteSharesForBill(billId: Long) = dao.deleteSplitShares(billId)

    // ---- DB v6: classification feedback & local dataset export ----
    fun allFeedback(): Flow<List<ClassificationFeedback>> = dao.allFeedback()
    suspend fun allFeedbackOnce(): List<ClassificationFeedback> = dao.allFeedbackOnce()
    suspend fun recordFeedback(entry: ClassificationFeedback): Long = dao.insertFeedback(entry)
    suspend fun recordFeedbackAll(entries: List<ClassificationFeedback>) {
        if (entries.isEmpty()) return
        db.withTransaction { dao.insertFeedbackAll(entries) }
    }
    suspend fun exportScrubbedTrainingJsonl(): String =
        ValidationMetrics.exportScrubbedJsonl(dao.allTransactionsOnce(), dao.allFeedbackOnce())

    /** Evenly splits [totalMinor] across [people]; payer's own share included. Remainder paise go to the first shares. */
    suspend fun createSplitBill(title: String, totalMinor: Long, people: List<String>, payer: String, paidByMe: Boolean): Long {
        val clean = people.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        require(clean.isNotEmpty())
        val billId = dao.insertSplitBill(
            SplitBill(
                title = title.trim().ifBlank { "Split bill" }.take(40),
                totalMinor = totalMinor,
                payer = payer.trim().ifBlank { "Me" }.take(24),
                paidByMe = paidByMe,
                timestamp = System.currentTimeMillis()
            )
        )
        val n = clean.size
        val base = totalMinor / n
        var remainder = (totalMinor % n).toInt()
        val shares = clean.map { person ->
            val extra = if (remainder > 0) { remainder--; 1L } else 0L
            SplitShare(billId = billId, person = person.take(24), shareMinor = base + extra, settled = false)
        }
        dao.insertSplitShares(shares)
        return billId
    }

    suspend fun exportJson(): String {
        val txs = dao.allTransactionsOnce()
        val budgets = dao.allBudgetsOnce()
        val txArr = JSONArray()
        for (t in txs) {
            txArr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("amountMinor", t.amountMinor)
                    .put("isIncome", t.isIncome)
                    .put("category", t.category)
                    .put("note", t.note)
                    .put("timestamp", t.timestamp)
                    // v1 wire schema, additive keys (restore fidelity + DB v6 provenance).
                    .put("reviewed", t.reviewed)
                    .put("classificationSource", t.classificationSource)
                    .put("classificationConfidence", t.classificationConfidence.toDouble())
                    .put("predictedCategory", t.predictedCategory)
                    .put("predictedTxnType", t.predictedTxnType)
                    .put("validationFlags", t.validationFlags)
                    .put("validationScore", t.validationScore.toDouble())
            )
        }
        val bArr = JSONArray()
        for (b in budgets) {
            bArr.put(
                JSONObject()
                    .put("category", b.category)
                    .put("monthlyCapMinor", b.monthlyCapMinor)
            )
        }
        val billsArr = JSONArray()
        for (bill in dao.allSplitBillsOnce()) {
            val sharesArr = JSONArray()
            for (s in dao.allSharesOnce().filter { it.billId == bill.id }) {
                sharesArr.put(
                    JSONObject()
                        .put("person", s.person)
                        .put("shareMinor", s.shareMinor)
                        .put("settled", s.settled)
                )
            }
            billsArr.put(
                JSONObject()
                    .put("title", bill.title)
                    .put("totalMinor", bill.totalMinor)
                    .put("payer", bill.payer)
                    .put("paidByMe", bill.paidByMe)
                    .put("timestamp", bill.timestamp)
                    .put("shares", sharesArr)
            )
        }
        return JSONObject()
            .put("v", 1)
            .put("transactions", txArr)
            .put("budgets", bArr)
            .put("bills", billsArr)
            .toString()
    }

    /** Returns number of transactions imported, or -1 on invalid file. */
    suspend fun importJson(json: String): Int =
        importParsed(parseBackup(json), RoomBackupStore(db, dao))

    fun exportCsv(transactions: List<Transaction>): String {
        val sb = java.lang.StringBuilder()
        sb.append("ID,Date,Type,Category,Amount (INR),Note,AutoTagged,Reviewed\n")
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        for (t in transactions) {
            val dateStr = sdf.format(java.util.Date(t.timestamp))
            val type = if (t.isIncome) "Income" else "Expense"
            val rupees = java.math.BigDecimal.valueOf(t.amountMinor, 2).toPlainString()
            val note = "\"" + t.note.replace("\"", "\"\"") + "\""
            val cat = "\"" + t.category.replace("\"", "\"\"") + "\""
            sb.append("${t.id},\"$dateStr\",$type,$cat,$rupees,$note,${t.autoTagged},${t.reviewed}\n")
        }
        return sb.toString()
    }

    suspend fun exportAllCsv(): String = exportCsv(dao.allTransactionsOnce())

    suspend fun applyMerchantRuleToExisting(pattern: String, alias: String, category: String): Int {
        val cleanPat = pattern.trim().lowercase()
        if (cleanPat.isBlank()) return 0
        val all = dao.allTransactionsOnce()
        var updated = 0
        for (tx in all) {
            if (tx.note.lowercase().contains(cleanPat)) {
                val newNote = if (alias.isNotBlank()) {
                    if (tx.note.contains(" · Auto-imported via SMS")) {
                        alias + " · Auto-imported via SMS"
                    } else {
                        alias
                    }
                } else tx.note
                dao.updateTransaction(
                    tx.copy(
                        note = newNote,
                        category = category.ifBlank { tx.category },
                        reviewed = true
                    )
                )
                updated++
            }
        }
        return updated
    }
}

/** Month range [start, end) in millis for a [monthOffset] relative to the current month. */
fun monthRange(monthOffset: Int): Pair<Long, Long> {
    val start = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.MONTH, monthOffset)
    }
    val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
    return start.timeInMillis to end.timeInMillis
}

fun monthLabel(monthOffset: Int): String {
    val c = Calendar.getInstance().apply { add(Calendar.MONTH, monthOffset) }
    val months = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    return months[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR)
}

/** Formats minor units (paise) as ₹ with Indian digit grouping, no decimals. */
fun formatRs(minor: Long): String {
    val negative = minor < 0
    var rupees = kotlin.math.abs(minor) / 100
    if (rupees < 1000) {
        return (if (negative) "-₹" else "₹") + rupees.toString()
    }
    val sb = StringBuilder()
    val last3 = (rupees % 1000).toString().padStart(3, '0')
    rupees /= 1000
    val parts = mutableListOf(last3)
    while (rupees > 0) {
        parts.add(0, (rupees % 100).toString().padStart(2, '0'))
        rupees /= 100
    }
    // Strip leading zero of the first group ("05" -> "5")
    parts[0] = parts[0].trimStart('0').ifEmpty { "0" }
    sb.append(parts.joinToString(","))
    return (if (negative) "-₹" else "₹") + sb.toString()
}

/**
 * QA defect #4: exact variant of [formatRs] that keeps paise when they are
 * non-zero. Split shares can be paise-uneven (₹333.34 + ₹333.33 + ₹333.33 =
 * ₹1,000.00), and the integer formatting made the visible shares sum short of
 * the total. Used where the arithmetic is the user's job to verify (split
 * shares, settlement balances); general chrome keeps the clean integer form.
 */
fun formatRsExact(minor: Long): String {
    if (minor % 100 == 0L) return formatRs(minor)
    val sign = if (minor < 0) "-" else ""
    val abs = kotlin.math.abs(minor)
    val rupees = abs / 100
    val paise = (abs % 100).toString().padStart(2, '0')
    return "$sign${formatRs(rupees * 100)}.$paise"
}

/** Parses user input like "250" or "250.50" rupees into paise. Null if invalid. */
fun parseRupees(input: String): Long? {
    val clean = input.trim().replace(",", "").replace("₹", "").trim()
    if (clean.isEmpty()) return null
    return try {
        val parts = clean.split(".")
        if (parts.size > 2) return null
        val rupees = parts[0].ifEmpty { "0" }.toLong()
        val paise = if (parts.size == 2) {
            parts[1].padEnd(2, '0').take(2).toLong()
        } else 0
        if (rupees < 0 || paise < 0 || rupees > 999_999_999) return null
        rupees * 100 + paise
    } catch (_: Exception) {
        null
    }
}
