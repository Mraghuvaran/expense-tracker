package com.minimalist.expenses.data

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy

/**
 * Item-8 tests: the `MIGRATION_3_4` schema migration and provable-distinct
 * repeat-purchase dedup through the real [SmsBackfill.scanPaged] engine.
 *
 * Migration assertions run the real `Migration.migrate` against a dynamic
 * proxy (Room itself is unavailable on JVM unit tests) and pin the exact DDL
 * plus the contiguous 2→3→4 upgrade chain. Distinctness tests preload a fake
 * store with stored-provenance rows and drive same-merchant/same-day/
 * same-amount repeats with varying refs through the engine.
 */
class StoredRefDedupTest {

    private fun proxyDb(recorded: MutableList<String>): SupportSQLiteDatabase {
        val handler = InvocationHandler { _, method, args ->
            if (method.name == "execSQL") {
                recorded.add(args?.get(0) as String)
                null
            } else {
                when (method.returnType) {
                    Void.TYPE -> null
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }
        }
        return Proxy.newProxyInstance(
            javaClass.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
            handler
        ) as SupportSQLiteDatabase
    }

    @Test
    fun migration3to4_addsSmsColumnsWithEmptyDefault() {
        val stmts = mutableListOf<String>()
        MIGRATION_3_4.migrate(proxyDb(stmts))
        assertEquals(
            listOf(
                "ALTER TABLE transactions ADD COLUMN smsRef TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE transactions ADD COLUMN smsSender TEXT NOT NULL DEFAULT ''"
            ),
            stmts
        )
        assertEquals(3, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
    }

    @Test
    fun migrationChain_isContiguousToV4() {
        // 2→3 (review flags) then 3→4 (sms ref/sender): no gap in the upgrade path.
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(MIGRATION_2_3.endVersion, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
    }

    @Test
    fun isProvablyDistinct_matrix() {
        // Proven distinct: incoming ref vs an all-non-empty, non-containing bucket.
        assertTrue(SmsBackfill.isProvablyDistinct("B", setOf("A")))
        assertTrue(SmsBackfill.isProvablyDistinct("C", setOf("A", "B")))
        // Same ref already stored: duplicate.
        assertFalse(SmsBackfill.isProvablyDistinct("A", setOf("A")))
        assertFalse(SmsBackfill.isProvablyDistinct("A", setOf("A", "B")))
        // Any unprovenanced participant: conservative duplicate.
        assertFalse(SmsBackfill.isProvablyDistinct("", setOf("A")))
        assertFalse(SmsBackfill.isProvablyDistinct("B", emptySet()))
        assertFalse(SmsBackfill.isProvablyDistinct("", emptySet()))
        assertFalse(SmsBackfill.isProvablyDistinct("B", setOf("")))
        assertFalse(SmsBackfill.isProvablyDistinct("B", setOf("A", "")))
    }

    private fun storedTx(ref: String, sender: String, date: Long): Transaction =
        Transaction(
            amountMinor = 25000L,
            isIncome = false,
            category = "Food & Drink",
            // Merchant tag mirrors the deterministic parser output for the
            // fixture bodies (bank tag includes card digits: "HDFC · 1234").
            note = "SWIGGY · HDFC · 1234 · Auto-imported via SMS",
            timestamp = date,
            autoTagged = true,
            smsRef = ref,
            smsSender = sender
        )

    private fun runScan(rows: List<SmsRow>, store: FakeScanStore): SmsScanResult =
        runBlocking {
            SmsBackfill.scanPaged(pagedSource(rows), store, emptyList(), ScanOptions())
        }

    @Test
    fun sameDayRepeat_differentRef_isImported() {
        val date = FIXTURE_DAY + 3600_000L
        val store = FakeScanStore(listOf(storedTx("111111111111", "VM-HDFCBK", date)))
        val incoming = debitRow("SWIGGY", "222222222222", date + 60_000L)
        val r = runScan(listOf(incoming), store)
        assertEquals(1, r.scanned)
        assertEquals("provable-distinct repeat must import, got $r", 1, r.imported)
        assertEquals(0, r.skippedDup)
    }

    @Test
    fun sameDayRepeat_sameRef_isDuplicate() {
        val date = FIXTURE_DAY + 3600_000L
        val store = FakeScanStore(listOf(storedTx("111111111111", "VM-HDFCBK", date)))
        val incoming = debitRow("SWIGGY", "111111111111", date + 60_000L)
        val r = runScan(listOf(incoming), store)
        assertEquals(1, r.scanned)
        assertEquals(0, r.imported)
        assertEquals(1, r.skippedDup)
    }

    @Test
    fun sameRef_differentSender_isStillDuplicate() {
        // Same UPI ref arriving under a different sender string is the same
        // money movement, not a repeat purchase.
        val date = FIXTURE_DAY + 3600_000L
        val store = FakeScanStore(listOf(storedTx("111111111111", "VM-HDFCBK", date)))
        val row = SmsRow("AD-HDFCBK", debitBody("SWIGGY", "111111111111"), date + 60_000L)
        val r = runScan(listOf(row), store)
        assertEquals(0, r.imported)
        assertEquals(1, r.skippedDup)
    }

    @Test
    fun legacyRowWithoutRef_staysConservative() {
        // Pre-v4 / live-receiver rows carry smsRef="": an incoming ref cannot
        // prove distinctness against them, so the legacy drop is preserved.
        val date = FIXTURE_DAY + 3600_000L
        val store = FakeScanStore(listOf(storedTx("", "", date)))
        val incoming = debitRow("SWIGGY", "999999999999", date + 60_000L)
        val r = runScan(listOf(incoming), store)
        assertEquals(0, r.imported)
        assertEquals(1, r.skippedDup)
    }

    @Test
    fun scanInsert_populatesStoredRefAndSender() {
        val store = FakeScanStore()
        val incoming = debitRow("SWIGGY", "123456789012", FIXTURE_DAY + 60_000L)
        val r = runScan(listOf(incoming.copy(sender = "  vm-hdfcbk ")), store)
        assertEquals(1, r.imported)
        val inserted = store.rows.single()
        assertEquals("123456789012", inserted.smsRef)
        assertEquals("VM-HDFCBK", inserted.smsSender)
    }

    @Test
    fun dbFullKeyOf_normalizesLikeInboxKeys() {
        // Stored values written by toTransaction already normalized; defensive
        // re-normalization must be idempotent and case/whitespace-insensitive.
        val a = SmsBackfill.dbFullKeyOf(25000L, "SWIGGY · HDFC", FIXTURE_DAY, "123456", "VM-HDFCBK")
        val b = SmsBackfill.dbFullKeyOf(25000L, "  swiggy · hdfc  ", FIXTURE_DAY, "  123456 ", "  vm-hdfcbk ")
        assertEquals(a, b)
    }
}
