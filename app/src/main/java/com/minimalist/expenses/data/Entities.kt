package com.minimalist.expenses.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Amounts are stored in minor units (paise) to avoid float rounding. */
@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val isIncome: Boolean,
    val category: String,
    val note: String,
    val timestamp: Long,
    /** v4: true when the auto-tag was confirmed by the user or the row was human-made. */
    @ColumnInfo(defaultValue = "0") val reviewed: Boolean = false,
    /** v4: true when the row came from SMS/AI import (shows auto-tag badge in feed). */
    @ColumnInfo(defaultValue = "0") val autoTagged: Boolean = false,
    /**
     * DB v4 (item 8): full UPI/txn reference digits from the source SMS
     * (see `SmsBackfill.extractUpiRef`), stored so same-merchant/same-day
     * repeats are provable-distinct. "" when the SMS carried no ref and for
     * all pre-v4 / live-receiver rows (treated as unprovenanced: the legacy
     * conservative-dedup rule still applies to them).
     *
     * The `''` default mirrors MIGRATION_3_4's `DEFAULT ''` so Room schema
     * validation agrees on fresh installs and upgraded databases.
     */
    @ColumnInfo(defaultValue = "''") val smsRef: String = "",
    /**
     * DB v4 (item 8): normalized (trimmed, uppercased) SMS sender, same
     * provenance semantics as [smsRef]. Populated on scan insert only.
     */
    @ColumnInfo(defaultValue = "''") val smsSender: String = "",
    /**
     * DB v5: the ORIGINAL SMS body this row was derived from.
     *
     * Kept so the transaction can be re-derived in place -- re-run the parser
     * over [smsBody] and write the result to this same row -- instead of
     * re-reading the inbox and fuzzy-matching a message back onto a row by
     * amount/day/merchant. That fallback fails precisely when it is needed: a
     * CORRECTED merchant changes the match key, so the row that most needs
     * fixing is the one that can never be found.
     *
     * "" means unprovenanced (all pre-v5 rows, and live-receiver rows until the
     * receiver stores the body): such rows cannot be re-derived, only repaired
     * through the inbox-matching fallback.
     *
     * The `''` default mirrors MIGRATION_4_5's `DEFAULT ''` so Room schema
     * validation agrees on fresh installs and upgraded databases.
     */
    @ColumnInfo(defaultValue = "''") val smsBody: String = "",
    /**
     * DB v6: provenance of the tag (`template`, `user_rule`, `fingerprint`,
     * `kb`, `keyword`, `llm`, `manual`, or `""` for legacy/unprovenanced rows).
     */
    @ColumnInfo(defaultValue = "''") val classificationSource: String = "",
    /** DB v6: calibrated confidence score in [0.0, 1.0]. */
    @ColumnInfo(defaultValue = "0.0") val classificationConfidence: Float = 0f,
    /**
     * DB v6: immutable original machine prediction, kept even after the user
     * corrects [category] so on-device P/R/F1 and confusion matrices measure
     * real accuracy instead of overwriting ground truth.
     */
    @ColumnInfo(defaultValue = "''") val predictedCategory: String = "",
    /** DB v6: detected event type (`DEBIT`, `CREDIT`, `REFUND`, `TRANSFER`, etc.). */
    @ColumnInfo(defaultValue = "''") val predictedTxnType: String = "",
    /** DB v6: comma-separated `ValidationFlag` names explaining why a row needs attention. */
    @ColumnInfo(defaultValue = "''") val validationFlags: String = "",
    /** DB v6: composite validation health score in [0.0, 1.0]. */
    @ColumnInfo(defaultValue = "1.0") val validationScore: Float = 1f
)

/**
 * DB v6: append-only on-device audit log of user review confirmations and
 * category corrections. Powers real Precision/Recall/F1 metrics, confusion
 * matrices, source reliability stats, and optional scrubbed local retraining.
 */
@Entity(tableName = "classification_feedback")
data class ClassificationFeedback(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val txId: Long,
    val predictedCategory: String,
    val finalCategory: String,
    val predictedSource: String,
    val predictedConfidence: Float,
    val corrected: Boolean,
    val smsSender: String,
    val timestamp: Long
)

@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey val category: String,
    val monthlyCapMinor: Long
)

@Entity(tableName = "split_bills")
data class SplitBill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val totalMinor: Long,
    val paidByMe: Boolean,
    val payer: String,
    val timestamp: Long
)

@Entity(tableName = "split_shares")
data class SplitShare(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billId: Long,
    val person: String,
    val shareMinor: Long,
    val settled: Boolean
)

@Dao
interface ExpenseDao {
    @Insert
    suspend fun insertTransaction(tx: Transaction): Long

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Update
    suspend fun updateTransaction(tx: Transaction)

    @Query("SELECT * FROM transactions WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC")
    fun transactionsInRange(from: Long, to: Long): Flow<List<Transaction>>

    /**
     * v4 review queue: unreviewed spend that was machine-imported.
     *
     * `autoTagged = 1` is load-bearing — without it every hand-entered
     * expense (which is born `reviewed = 0`) would queue up for "confirmation"
     * of a tag the user typed themselves. Manual rows are `autoTagged = 0` and
     * therefore never enter the queue.
     */
    @Query("SELECT * FROM transactions WHERE isIncome = 0 AND reviewed = 0 AND autoTagged = 1 ORDER BY timestamp DESC LIMIT :limit")
    fun reviewQueue(limit: Int): Flow<List<Transaction>>

    /**
     * Full activity list, newest first.
     *
     * Deliberately unbounded: the History screen's count/total and its search
     * run over this list, and a silent row cap made both under-report for users
     * past the cap (a transaction older than the window was unfindable and
     * uncounted). A personal tracker's table is small (a few thousand rows), and
     * Room only re-emits on a transactions-table write.
     */
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun allTransactions(): Flow<List<Transaction>>

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM transactions WHERE isIncome = 0 AND category != 'Transfers' AND timestamp >= :from AND timestamp < :to")
    fun spentInRange(from: Long, to: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM transactions WHERE isIncome = 1 AND timestamp >= :from AND timestamp < :to")
    fun earnedInRange(from: Long, to: Long): Flow<Long>

    @Query("SELECT category AS category, SUM(amountMinor) AS total FROM transactions WHERE isIncome = 0 AND category != 'Transfers' AND timestamp >= :from AND timestamp < :to GROUP BY category ORDER BY total DESC")
    fun spendByCategory(from: Long, to: Long): Flow<List<CategoryTotal>>

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM transactions WHERE isIncome = 0 AND category = :category AND category != 'Transfers' AND timestamp >= :from AND timestamp < :to")
    suspend fun spentForCategory(category: String, from: Long, to: Long): Long

    @Query("UPDATE transactions SET category = :to WHERE category = :from")
    suspend fun renameCategory(from: String, to: String)

    @Query("SELECT * FROM transactions")
    suspend fun allTransactionsOnce(): List<Transaction>

    /**
     * Item-7 windowed dedup read: only the key columns of auto-imported spend
     * in `[from, to)`. No schema change — plain projection query.
     */
    @Query("SELECT amountMinor, note, timestamp, smsRef, smsSender FROM transactions WHERE isIncome = 0 AND note LIKE '%Auto-imported via SMS%' AND timestamp >= :from AND timestamp < :to")
    suspend fun smsKeysInRange(from: Long, to: Long): List<SmsKeyRow>

    /**
     * Item-7 windowed resync read: full auto-imported spend rows in
     * `[from, to)` (updates need whole entities).
     */
    @Query("SELECT * FROM transactions WHERE isIncome = 0 AND note LIKE '%Auto-imported via SMS%' AND timestamp >= :from AND timestamp < :to")
    suspend fun smsTransactionsInRange(from: Long, to: Long): List<Transaction>

    /** Item-7 cheap non-empty check so resync never pulls rows just to count. */
    @Query("SELECT COUNT(*) FROM transactions WHERE isIncome = 0 AND note LIKE '%Auto-imported via SMS%'")
    suspend fun smsImportCount(): Long

    /** First-run gate: cheap emptiness probe (never pulls rows to count). */
    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun transactionCount(): Long

    /**
     * Item-7 chunked batch insert: one DAO call per SMS page. Callers wrap
     * this in a Room transaction (`RoomDatabase.withTransaction`) so each
     * chunk commits atomically.
     */
    @Insert
    suspend fun insertTransactions(txs: List<Transaction>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: Budget)

    @Query("DELETE FROM budgets WHERE category = :category")
    suspend fun deleteBudget(category: String)

    @Query("SELECT * FROM budgets")
    fun allBudgets(): Flow<List<Budget>>

    @Query("SELECT * FROM budgets")
    suspend fun allBudgetsOnce(): List<Budget>

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    @Query("DELETE FROM budgets")
    suspend fun clearBudgets()

    @Insert
    suspend fun insertSplitBill(bill: SplitBill): Long

    @Insert
    suspend fun insertSplitShares(shares: List<SplitShare>)

    @Query("UPDATE split_shares SET settled = :settled WHERE id = :id")
    suspend fun setShareSettled(id: Long, settled: Boolean)

    @Query("DELETE FROM split_bills WHERE id = :billId")
    suspend fun deleteSplitBill(billId: Long)

    @Query("DELETE FROM split_shares WHERE billId = :billId")
    suspend fun deleteSplitShares(billId: Long)

    @Query("DELETE FROM split_bills")
    suspend fun clearSplitBills()

    @Query("DELETE FROM split_shares")
    suspend fun clearSplitShares()

    @Query("SELECT * FROM split_bills ORDER BY timestamp DESC")
    fun allSplitBills(): Flow<List<SplitBill>>

    @Query("SELECT * FROM split_shares WHERE billId = :billId")
    fun sharesForBill(billId: Long): Flow<List<SplitShare>>

    @Query("SELECT * FROM split_shares")
    suspend fun allSharesOnce(): List<SplitShare>

    @Query("SELECT * FROM split_bills")
    suspend fun allSplitBillsOnce(): List<SplitBill>

    @Insert
    suspend fun insertFeedback(entry: ClassificationFeedback): Long

    @Insert
    suspend fun insertFeedbackAll(entries: List<ClassificationFeedback>)

    @Query("SELECT * FROM classification_feedback ORDER BY timestamp DESC")
    fun allFeedback(): Flow<List<ClassificationFeedback>>

    @Query("SELECT * FROM classification_feedback ORDER BY timestamp DESC")
    suspend fun allFeedbackOnce(): List<ClassificationFeedback>

    @Query("DELETE FROM classification_feedback")
    suspend fun clearFeedback()
}

data class CategoryTotal(
    val category: String,
    val total: Long
)

/**
 * Lightweight dedup projection (item 7): only the columns the scan/resync
 * windows need, so paging never pulls full entities into memory.
 * Constructor parameter names must match the queried column names.
 */
data class SmsKeyRow(
    val amountMinor: Long,
    val note: String,
    val timestamp: Long,
    val smsRef: String,
    val smsSender: String
)

/**
 * Backup/restore pair (item 12): one bill with its shares, so the atomic swap
 * can re-key shares to the freshly generated bill ids (see `restoreAll` use
 * in Repository.kt).
 */
data class BillWithShares(
    val bill: SplitBill,
    val shares: List<SplitShare>
)
