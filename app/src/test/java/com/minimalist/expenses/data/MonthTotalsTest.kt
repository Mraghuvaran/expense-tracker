package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

/**
 * Month / overview totals (data/Repository.kt monthRange/monthLabel/formatRs/
 * parseRupees, data/Util.kt startOfDay). All pure JVM.
 */
class MonthTotalsTest {

    private fun cal(ts: Long): Calendar = Calendar.getInstance().apply { timeInMillis = ts }

    // ---- monthRange boundaries ----

    @Test
    fun monthRange_startsFirstOfMonthAtMidnight() {
        val (from, _) = monthRange(0)
        val c = cal(from)
        assertEquals(1, c.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, c.get(Calendar.MINUTE))
        assertEquals(0, c.get(Calendar.SECOND))
        assertEquals(0, c.get(Calendar.MILLISECOND))
    }

    @Test
    fun monthRange_spansExactlyOneCalendarMonth() {
        val (from, to) = monthRange(0)
        val a = cal(from)
        val b = cal(to)
        assertTrue(to > from)
        // End is the 1st of next month at midnight.
        assertEquals(1, b.get(Calendar.DAY_OF_MONTH))
        val expectedMonth = (a.get(Calendar.MONTH) + 1) % 12
        assertEquals(expectedMonth, b.get(Calendar.MONTH))
    }

    @Test
    fun monthRange_adjacentRangesTileWithoutGaps() {
        val (from0, to0) = monthRange(0)
        val (from1, _) = monthRange(1)
        val (_, toNeg1) = monthRange(-1)
        assertEquals(to0, from1)      // next starts where current ends
        assertEquals(toNeg1, from0)   // previous ends where current starts
    }

    @Test
    fun monthRange_halfOpenInterval_coversEveryInstantOnce() {
        val (from, to) = monthRange(0)
        val mid = from + (to - from) / 2
        assertTrue(mid in from until to)
        assertFalse((to) in from until to)
    }

    @Test
    fun monthLabel_namesCurrentMonth() {
        val months = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
        val now = Calendar.getInstance()
        assertEquals(
            months[now.get(Calendar.MONTH)] + " " + now.get(Calendar.YEAR),
            monthLabel(0)
        )
    }

    // ---- startOfDay ----

    @Test
    fun startOfDay_midnightAndIdempotent() {
        val ts = cal(System.currentTimeMillis()).apply {
            set(Calendar.HOUR_OF_DAY, 15); set(Calendar.MINUTE, 30)
        }.timeInMillis
        val sod = startOfDay(ts)
        val c = cal(sod)
        assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, c.get(Calendar.MINUTE))
        assertEquals(0, c.get(Calendar.SECOND))
        assertEquals(0, c.get(Calendar.MILLISECOND))
        assertEquals(sod, startOfDay(sod))
        assertEquals(sod, startOfDay(ts + 3_600_000L)) // same calendar day buckets together
    }

    @Test
    fun startOfDay_preservesOrdering() {
        val (from, to) = monthRange(0)
        assertTrue(startOfDay(from) <= from)
        assertTrue(startOfDay(to - 1) < to)
    }

    // ---- target − spent math (overview/budget semantics) ----

    @Test
    fun remainingTarget_isCapMinusSpent() {
        val capMinor = 50_000_00L   // ₹50,000 budget
        val spentMinor = 12_345_67L // ₹12,345.67 spent
        val remaining = capMinor - spentMinor
        assertEquals(37_654_33L, remaining)
        assertEquals("₹37,654", formatRs(remaining))
    }

    @Test
    fun overspend_goesNegative() {
        val remaining = 10_000_00L - 12_500_00L
        assertTrue(remaining < 0)
        assertEquals("-₹2,500", formatRs(remaining))
    }

    // ---- formatRs (Indian grouping) ----

    @Test
    fun formatRs_matrix() {
        assertEquals("₹0", formatRs(0L))
        assertEquals("₹999", formatRs(99900L))
        assertEquals("₹1,000", formatRs(100000L))
        assertEquals("₹12,345", formatRs(1234500L))
        assertEquals("₹12,34,567", formatRs(123456789L)) // lakh grouping, paise dropped
        assertEquals("-₹500", formatRs(-50000L))
    }

    // ---- formatRsExact (QA defect #4: paise survive where arithmetic matters) ----

    @Test
    fun formatRsExact_matrix() {
        // Whole rupees delegate to formatRs verbatim.
        assertEquals("₹0", formatRsExact(0L))
        assertEquals("₹1,000", formatRsExact(100000L))
        // …but paise are kept when present, grouping intact.
        assertEquals("₹12,34,567.89", formatRsExact(123456789L))
        // Paise survive with two digits, Indian grouping preserved.
        assertEquals("₹333.34", formatRsExact(33334L))
        assertEquals("₹333.33", formatRsExact(33333L))
        assertEquals("₹1,234.05", formatRsExact(123405L))
        assertEquals("-₹0.01", formatRsExact(-1L))
    }

    @Test
    fun formatRsExact_threeWaySplit_visiblySumsToTotal() {
        // The QA repro: ₹1,000 split three ways must *display* as summing
        // to ₹1,000, not ₹999.
        val shares = listOf(33334L, 33333L, 33333L)
        assertEquals(
            "₹333.34 + ₹333.33 + ₹333.33",
            shares.joinToString(" + ") { formatRsExact(it) }
        )
        assertEquals(100000L, shares.sum())
        assertEquals("₹1,000", formatRsExact(shares.sum()))
    }

    // ---- parseRupees ----

    @Test
    fun parseRupees_matrix() {
        assertEquals(25000L, parseRupees("250"))
        assertEquals(25050L, parseRupees("250.50"))
        assertEquals(25050L, parseRupees("250.5")) // single decimal pads
        assertEquals(125075L, parseRupees("₹1,250.75"))
        assertEquals(0L, parseRupees("0"))
    }

    @Test
    fun parseRupees_invalid_returnsNull() {
        assertNull(parseRupees(""))
        assertNull(parseRupees("   "))
        assertNull(parseRupees("abc"))
        assertNull(parseRupees("1.2.3"))
        assertNull(parseRupees("-5"))
    }

    @Test
    fun parseFormat_roundtrip_rupeePrecision() {
        // formatRs drops paise by design; whole-rupee values survive parse(format()).
        val v = parseRupees("12345")!!
        assertEquals(v, parseRupees(formatRs(v).replace("₹", "").replace(",", "")))
    }
}
