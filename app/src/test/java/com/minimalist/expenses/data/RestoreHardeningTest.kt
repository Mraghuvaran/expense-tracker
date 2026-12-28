package com.minimalist.expenses.data

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/**
 * Item-12 restore-hardening tests: size cap, parse-to-temp validation, and the
 * atomic-swap seam ([parseBackup]/[importParsed]/[BackupStore],
 * data/Repository.kt).
 *
 * The core guarantee — corrupt/oversize inputs leave the DB untouched — is
 * proven by asserting the [BackupStore] fake receives ZERO swaps for every
 * invalid input class. The production store (`RoomBackupStore`) performs the
 * clear+insert inside one `withTransaction` block (Room-dependent, so not
 * executed on JVM); its atomicity is structural and documented at the call
 * site. The pre-existing `importBackup`/`importJson` Int contract (count or
 * -1, consumed by the UI confirm dialog) is preserved by [importParsed].
 */
class RestoreHardeningTest {

    private class FakeBackupStore(var fail: Boolean = false) : BackupStore {
        val swaps = mutableListOf<ParsedBackup>()
        override suspend fun swap(backup: ParsedBackup) {
            if (fail) throw IllegalStateException("simulated store failure")
            swaps.add(backup)
        }
    }

    private fun validBackup(): String = JSONObject()
        .put("v", 1)
        .put(
            "transactions", JSONArray()
                .put(
                    JSONObject()
                        .put("id", 1)
                        .put("amountMinor", 25000)
                        .put("isIncome", false)
                        .put("category", "Food & Drink")
                        .put("note", "SWIGGY · Auto-imported via SMS")
                        .put("timestamp", 1_788_998_400_000L)
                )
                .put(
                    JSONObject()
                        .put("amountMinor", 500000)
                        .put("isIncome", true)
                        .put("category", "")
                        .put("note", "Acme pay")
                        .put("timestamp", 1_788_998_400_000L)
                )
        )
        .put(
            "budgets", JSONArray()
                .put(JSONObject().put("category", "Food & Drink").put("monthlyCapMinor", 5_000_00L))
                .put(JSONObject().put("category", "Other").put("monthlyCapMinor", 0))
        )
        .put(
            "bills", JSONArray()
                .put(
                    JSONObject()
                        .put("title", "Dinner")
                        .put("totalMinor", 1000)
                        .put("payer", "Me")
                        .put("paidByMe", true)
                        .put("timestamp", 1_788_998_400_000L)
                        .put(
                            "shares", JSONArray()
                                .put(JSONObject().put("person", "Bob").put("shareMinor", 500).put("settled", false))
                                .put(JSONObject().put("person", "Ana").put("shareMinor", 500).put("settled", true))
                        )
                )
        )
        .toString()

    private fun import(json: String, store: FakeBackupStore): Int =
        runBlocking { importParsed(parseBackup(json, 1_700_000_000_000L), store) }

    @Test
    fun sizeCap_isTenMegabytes() {
        assertEquals(10 * 1024 * 1024, MAX_BACKUP_BYTES)
    }

    @Test
    fun validBackup_parsesAndSwapsOnce() {
        val store = FakeBackupStore()
        assertEquals(2, import(validBackup(), store))
        assertEquals(1, store.swaps.size)
        val snap = store.swaps.single()
        assertEquals(2, snap.txs.size)
        // Field mapping mirrors historical importJson: autoTagged derived from
        // the note marker; blank category defaults to "Other".
        assertTrue(snap.txs[0].autoTagged)
        assertFalse(snap.txs[1].autoTagged)
        assertEquals("Other", snap.txs[1].category)
        // Zero-cap budgets are skipped, as before.
        assertEquals(1, snap.budgets.size)
        assertEquals("Food & Drink", snap.budgets.single().category)
        // Bills carry their shares (re-keying to fresh ids is the production
        // store's job inside the transaction).
        assertEquals(1, snap.bills.size)
        assertEquals(listOf("Bob", "Ana"), snap.bills.single().shares.map { it.person })
    }

    @Test
    fun corruptJson_leavesStoreUntouched() {
        val store = FakeBackupStore()
        assertEquals(-1, import("{not json at all", store))
        assertTrue(store.swaps.isEmpty())
    }

    @Test
    fun truncatedMidArray_leavesStoreUntouched() {
        // The historical wipe-before-validate hazard: tables were cleared
        // before this failure could surface. Now nothing reaches the store.
        val valid = validBackup()
        val store = FakeBackupStore()
        assertEquals(-1, import(valid.take(valid.length / 2), store))
        assertTrue(store.swaps.isEmpty())
    }

    @Test
    fun wrongVersion_leavesStoreUntouched() {
        val bad = JSONObject(validBackup()).put("v", 2).toString()
        val store = FakeBackupStore()
        assertEquals(-1, import(bad, store))
        assertTrue(store.swaps.isEmpty())
    }

    @Test
    fun oversizeButOtherwiseValid_leavesStoreUntouched() {
        // Trailing whitespace is legal JSON: without the cap this would parse
        // and swap. The cap must reject it first.
        val padded = validBackup() + " ".repeat(MAX_BACKUP_BYTES)
        assertTrue(padded.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES)
        val store = FakeBackupStore()
        assertEquals(-1, import(padded, store))
        assertTrue(store.swaps.isEmpty())
    }

    @Test
    fun missingArrays_defaultToEmpty() {
        val minimal = JSONObject().put("v", 1).toString()
        val snap = parseBackup(minimal, 1_700_000_000_000L)
        assertNotNull(snap)
        assertTrue(snap!!.txs.isEmpty())
        assertTrue(snap.budgets.isEmpty())
        assertTrue(snap.bills.isEmpty())
    }

    @Test
    fun nullBackup_neverTouchesStore() {
        val store = FakeBackupStore(fail = true)
        assertEquals(-1, runBlocking { importParsed(null, store) })
        assertTrue(store.swaps.isEmpty())
    }

    @Test
    fun storeFailure_mapsToMinusOne() {
        val store = FakeBackupStore(fail = true)
        assertEquals(-1, import(validBackup(), store))
    }
}
