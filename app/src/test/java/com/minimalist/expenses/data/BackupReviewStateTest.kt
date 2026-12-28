package com.minimalist.expenses.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Restore fidelity for the review queue (`exportJson` / `parseBackup`,
 * data/Repository.kt).
 *
 * Contract: an auto-imported expense the user already confirmed must come back
 * from a backup still confirmed, otherwise a restore re-queues every historical
 * SMS row for review. The `reviewed` key is additive to the v1 wire schema, so
 * a file written before it existed must keep the old behavior (unreviewed).
 *
 * `parseBackup` is exercised directly — same approach as RestoreHardeningTest,
 * and the only path that can be run without Room.
 */
class BackupReviewStateTest {

    private fun backupWith(txJson: JSONObject): String = JSONObject()
        .put("v", 1)
        .put("transactions", JSONArray().put(txJson))
        .put("budgets", JSONArray())
        .put("bills", JSONArray())
        .toString()

    private fun autoTaggedTx(): JSONObject = JSONObject()
        .put("id", 1)
        .put("amountMinor", 25000)
        .put("isIncome", false)
        .put("category", "Food & Drink")
        .put("note", "SWIGGY · Auto-imported via SMS")
        .put("timestamp", 1_788_998_400_000L)

    private fun parse(txJson: JSONObject): Transaction =
        requireNotNull(parseBackup(backupWith(txJson))) { "backup rejected" }.txs.single()

    @Test
    fun confirmedImport_restoresStillReviewed() {
        val tx = parse(autoTaggedTx().put("reviewed", true))
        assertTrue(tx.reviewed)
        assertTrue(tx.autoTagged)
    }

    @Test
    fun unreviewedImport_restoresUnreviewed() {
        val tx = parse(autoTaggedTx().put("reviewed", false))
        assertFalse(tx.reviewed)
        assertTrue(tx.autoTagged)
    }

    @Test
    fun legacyFileWithoutReviewedKey_staysUnreviewed() {
        val tx = parse(autoTaggedTx())
        assertFalse(tx.reviewed)
        // Note-marker sniffing still marks it as machine-imported.
        assertTrue(tx.autoTagged)
    }

    @Test
    fun handTypedMarkerWithoutSeparatorIsNotAutoTagged() {
        // The canonical writer always emits " · Auto-imported via SMS" (see
        // SmsBackfill.smsTransaction). A hand-typed note containing the bare
        // phrase must not restore into the review queue.
        val tx = parse(
            autoTaggedTx().put("note", "lunch Auto-imported via SMS vibes")
        )
        assertFalse(tx.autoTagged)
    }

    @Test
    fun manualRowIsNotAutoTagged() {
        val tx = parse(
            JSONObject()
                .put("amountMinor", 5000)
                .put("isIncome", false)
                .put("category", "Other")
                .put("note", "chai")
                .put("timestamp", 1_788_998_400_000L)
                .put("reviewed", true)
        )
        assertFalse(tx.autoTagged)
        assertTrue(tx.reviewed)
    }

    @Test
    fun referencesAreNotPartOfTheWireSchema() {
        // smsRef/smsSender are intentionally not exported: restored rows are
        // unprovenanced, which keeps scan dedup on its conservative rule.
        val tx = parse(autoTaggedTx().put("smsRef", "999").put("smsSender", "VM-HDFCBK"))
        assertEquals("", tx.smsRef)
        assertEquals("", tx.smsSender)
    }
}
