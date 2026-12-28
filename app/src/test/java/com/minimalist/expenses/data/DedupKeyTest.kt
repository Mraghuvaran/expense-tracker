package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

/**
 * Pins dedup-key behavior in [SmsBackfill] (data/SmsBackfill.kt).
 *
 * keyOf / legacyKeyOf / dayBucket / senderHash / extractUpiRef are private, so these
 * tests invoke the real implementations via reflection — no logic is duplicated here.
 *
 * Fixed behavior:
 * - scan() dedups on amount + FULL normalized merchant + UPI ref + sender hash + UTC-day.
 * - resync() matches on amount + FULL merchant + UTC-day (ref/sender wildcard since DB
 *   rows lack body/sender); one re-parse updates only its own merchant bucket.
 *   Genuine duplicates sharing the same richer key are ALL updated (loop preserved).
 */
class DedupKeyTest {

    private val backfill = SmsBackfill

    private fun dayBucket(ts: Long): Long {
        val m = SmsBackfill::class.java.getDeclaredMethod("dayBucket", java.lang.Long.TYPE)
        m.isAccessible = true
        return m.invoke(backfill, ts) as Long
    }

    private fun legacyKeyOf(amountMinor: Long, merchant: String, ts: Long): String {
        val m = SmsBackfill::class.java.getDeclaredMethod(
            "legacyKeyOf", java.lang.Long.TYPE, String::class.java, java.lang.Long.TYPE
        )
        m.isAccessible = true
        return m.invoke(backfill, amountMinor, merchant, ts) as String
    }

    private fun legacyKeyOf(
        amountMinor: Long,
        merchant: String,
        ts: Long,
        body: String?,
        sender: String?
    ): String {
        val m = SmsBackfill::class.java.getDeclaredMethod(
            "legacyKeyOf",
            java.lang.Long.TYPE, String::class.java, java.lang.Long.TYPE,
            String::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(backfill, amountMinor, merchant, ts, body, sender) as String
    }

    private fun keyOf(amountMinor: Long, merchant: String, ts: Long): String {
        val m = SmsBackfill::class.java.getDeclaredMethod(
            "keyOf", java.lang.Long.TYPE, String::class.java, java.lang.Long.TYPE
        )
        m.isAccessible = true
        return m.invoke(backfill, amountMinor, merchant, ts) as String
    }

    private fun keyOf(
        amountMinor: Long,
        merchant: String,
        ts: Long,
        body: String?,
        sender: String?
    ): String {
        val m = SmsBackfill::class.java.getDeclaredMethod(
            "keyOf",
            java.lang.Long.TYPE, String::class.java, java.lang.Long.TYPE,
            String::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(backfill, amountMinor, merchant, ts, body, sender) as String
    }

    private fun senderHash(sender: String?): String {
        val m = SmsBackfill::class.java.getDeclaredMethod("senderHash", String::class.java)
        m.isAccessible = true
        return m.invoke(backfill, sender) as String
    }

    private fun extractUpiRef(body: String?): String {
        val m = SmsBackfill::class.java.getDeclaredMethod("extractUpiRef", String::class.java)
        m.isAccessible = true
        return m.invoke(backfill, body) as String
    }

    private fun millis(y: Int, mon: Int, d: Int, h: Int, min: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, y); set(Calendar.MONTH, mon); set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, min)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    // ---- dayBucket ----

    @Test
    fun dayBucket_sameUtcDay_sameBucket() {
        // 00:00:00.000Z vs 23:59:59.999Z on the same UTC date.
        val start = 1_788_998_400_000L // 2026-09-10T00:00:00Z
        assertEquals(dayBucket(start), dayBucket(start + 86_399_999L))
    }

    @Test
    fun dayBucket_midnightBoundary_flips() {
        val start = 1_788_998_400_000L
        assertNotEquals(dayBucket(start - 1L), dayBucket(start))
    }

    // ---- legacyKeyOf (scan dedup) ----

    @Test
    fun legacyKey_identicalSms_sameKey() {
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertEquals(
            legacyKeyOf(25000L, "SWIGGY · HDFC", ts),
            legacyKeyOf(25000L, "SWIGGY · HDFC", ts)
        )
    }

    @Test
    fun legacyKey_merchantIsCaseInsensitive() {
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertEquals(
            legacyKeyOf(25000L, "Swiggy · HDFC", ts),
            legacyKeyOf(25000L, "SWIGGY · HDFC", ts)
        )
    }

    @Test
    fun legacyKey_differentAmounts_differ() {
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertNotEquals(
            legacyKeyOf(25000L, "SWIGGY", ts),
            legacyKeyOf(25100L, "SWIGGY", ts)
        )
    }

    @Test
    fun legacyKey_differentDays_differ() {
        assertNotEquals(
            legacyKeyOf(25000L, "SWIGGY", millis(2026, Calendar.SEPTEMBER, 12, 10, 30)),
            legacyKeyOf(25000L, "SWIGGY", millis(2026, Calendar.SEPTEMBER, 13, 10, 30))
        )
    }

    @Test
    fun legacyKey_sameAmountSameDayDifferentMerchant_doesNotCollide() {
        // The full merchant disambiguates two same-day, same-amount debits.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertNotEquals(
            legacyKeyOf(25000L, "SWIGGY", ts),
            legacyKeyOf(25000L, "ZOMATO", ts)
        )
    }

    @Test
    fun legacyKey_merchantsSharing12CharPrefix_areDistinct() {
        // FIXED (was documentedCollision): the full normalized merchant participates,
        // so these two distinct merchants map to distinct keys and scan() imports both.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertNotEquals(
            legacyKeyOf(25000L, "Swiggy Foods", ts),
            legacyKeyOf(25000L, "Swiggy Foods Pvt Ltd", ts)
        )
    }

    @Test
    fun legacyKey_regression_old12CharCollisionInput_nowDistinct() {
        // Regression for the exact old-collision input: first-12-chars equal
        // ("swiggy foods" prefix shared) must no longer collide.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        val a = legacyKeyOf(25000L, "Swiggy Foods", ts)
        val b = legacyKeyOf(25000L, "Swiggy Foods Pvt Ltd", ts)
        assertNotEquals("old 12-char truncation collision must be gone: $a vs $b", a, b)
        // Sanity: identical inputs still collide (dedup preserved).
        assertEquals(a, legacyKeyOf(25000L, "Swiggy Foods", ts))
    }

    @Test
    fun legacyKey_differentUpiRefs_differ() {
        // Same merchant/amount/day but different UPI refs are distinct transactions.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        val a = legacyKeyOf(
            25000L, "SWIGGY", ts,
            "Rs 250 debited towards SWIGGY. UPI Ref 111111111111", "VM-HDFCBK"
        )
        val b = legacyKeyOf(
            25000L, "SWIGGY", ts,
            "Rs 250 debited towards SWIGGY. UPI Ref 222222222222", "VM-HDFCBK"
        )
        assertNotEquals(a, b)
        // Same ref => same key (genuine duplicate still dedups).
        val a2 = legacyKeyOf(
            25000L, "SWIGGY", ts,
            "Rs 250 debited towards SWIGGY. UPI Ref 111111111111", "VM-HDFCBK"
        )
        assertEquals(a, a2)
    }

    @Test
    fun legacyKey_nullBodyAndSender_isEmptySafe() {
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        val withNulls = legacyKeyOf(25000L, "SWIGGY", ts, null, null)
        val withBlanks = legacyKeyOf(25000L, "SWIGGY", ts, "", "   ")
        assertEquals(withNulls, withBlanks)
    }

    // ---- senderHash stability ----

    @Test
    fun senderHash_sameSender_sameComponent_nullSafe() {
        assertEquals(senderHash("VM-HDFCBK"), senderHash("VM-HDFCBK"))
        // Normalized: case/whitespace-insensitive.
        assertEquals(senderHash("VM-HDFCBK"), senderHash("  vm-hdfcbk  "))
        // Null-safe: null/blank yield "" and never throw.
        assertEquals("", senderHash(null))
        assertEquals("", senderHash(""))
        assertEquals("", senderHash("   "))
        // Different senders differ.
        assertNotEquals(senderHash("VM-HDFCBK"), senderHash("AD-ICICIB"))
    }

    @Test
    fun legacyKey_differentSenders_differ_sameSender_sameKey() {
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        val body = "Rs 250 debited towards SWIGGY on 12-Sep-26."
        assertEquals(
            legacyKeyOf(25000L, "SWIGGY", ts, body, "VM-HDFCBK"),
            legacyKeyOf(25000L, "SWIGGY", ts, body, "VM-HDFCBK")
        )
        assertNotEquals(
            legacyKeyOf(25000L, "SWIGGY", ts, body, "VM-HDFCBK"),
            legacyKeyOf(25000L, "SWIGGY", ts, body, "AD-ICICIB")
        )
    }

    // ---- keyOf (resync matching, now merchant-aware) ----

    @Test
    fun keyOf_sameAmountSameDayDifferentMerchant_areDistinct() {
        // FIXED (was ignoresMerchantByDesign): resync() groups by amount|fullMerchant|day,
        // so ₹250 Swiggy and ₹250 Zomato no longer cross-contaminate; a re-parse updates
        // only its own merchant bucket. Genuine duplicates (same richer key twice) are ALL
        // updated by the preserved loop — documented in SmsBackfill.keyOf.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertNotEquals(
            keyOf(25000L, "SWIGGY", ts),
            keyOf(25000L, "ZOMATO", ts)
        )
        assertEquals(
            keyOf(25000L, "SWIGGY", ts),
            keyOf(25000L, "swiggy", ts)
        )
        assertNotEquals(
            keyOf(25000L, "SWIGGY", ts),
            keyOf(25000L, "SWIGGY", ts + 86_400_000L)
        )
    }

    @Test
    fun keyOf_matchesLegacyKeyBase_whenExtrasEmpty() {
        // With empty body/sender (DB-side wildcard), resync key equals the scan base key.
        val ts = millis(2026, Calendar.SEPTEMBER, 12, 10, 30)
        assertEquals(
            legacyKeyOf(25000L, "SWIGGY · HDFC", ts, null, null),
            keyOf(25000L, "SWIGGY · HDFC", ts, null, null)
        )
    }
}
