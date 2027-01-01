package com.minimalist.expenses.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v4: review flags for the AI review queue. Defaults keep old rows unreviewed/human. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN reviewed INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE transactions ADD COLUMN autoTagged INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * DB v4 (item 8): persists the SMS ref/sender dedup signals as `smsRef` /
 * `smsSender` columns so same-merchant/same-day repeats become
 * provable-distinct instead of conservatively dropped.
 *
 * Both columns are `TEXT NOT NULL` with an explicit `DEFAULT ''`: pre-v4 rows
 * backfill to "" (unprovenanced, keeping the legacy conservative rule), and
 * the `''` literal matches `@ColumnInfo(defaultValue = "''")` on [Transaction]
 * so Room's schema validation agrees on fresh installs (CREATE TABLE) and
 * upgraded databases (ALTER TABLE).
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN smsRef TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN smsSender TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * DB v5: persists the ORIGINAL SMS BODY on every imported transaction.
 *
 * This is the single most important structural difference from a parser that
 * only stores its conclusion. With the body kept, a transaction can be
 * re-derived in place at any time -- re-run the parser over `smsBody` and write
 * the result back to its own row. Without it, "re-parse my history" can only be
 * approximated by re-reading the SMS inbox and fuzzy-matching messages back onto
 * rows by amount/day/merchant, which silently fails for exactly the rows that
 * need fixing (a corrected merchant changes the match key).
 *
 * Pre-v5 rows backfill to "" and are marked unprovenanced: they can never be
 * re-derived, only repaired via the inbox-matching fallback.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN smsBody TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * DB v6: adds classification provenance, confidence, immutable prediction,
 * transaction-type, validation flags/score columns on `transactions` plus the
 * append-only `classification_feedback` table for real on-device P/R/F1
 * evaluation and local active learning.
 *
 * Every column has an explicit NOT NULL + DEFAULT literal matching the
 * `@ColumnInfo(defaultValue = ...)` annotations on [Transaction].
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN classificationSource TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN classificationConfidence REAL NOT NULL DEFAULT 0.0")
        db.execSQL("ALTER TABLE transactions ADD COLUMN predictedCategory TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN predictedTxnType TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN validationFlags TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE transactions ADD COLUMN validationScore REAL NOT NULL DEFAULT 1.0")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS classification_feedback (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                txId INTEGER NOT NULL,
                predictedCategory TEXT NOT NULL,
                finalCategory TEXT NOT NULL,
                predictedSource TEXT NOT NULL,
                predictedConfidence REAL NOT NULL,
                corrected INTEGER NOT NULL,
                smsSender TEXT NOT NULL,
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
}

@Database(
    entities = [
        Transaction::class,
        Budget::class,
        SplitBill::class,
        SplitShare::class,
        ClassificationFeedback::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "expenses.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    // Deliberately NO fallbackToDestructiveMigration (item 8/12):
                    // a missing migration path must fail loudly, never silently
                    // wipe user transactions. Downgrades likewise recreate nothing.
                    .build().also { instance = it }
            }
        }
    }
}
