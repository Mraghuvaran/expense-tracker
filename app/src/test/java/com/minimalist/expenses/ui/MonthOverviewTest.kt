package com.minimalist.expenses.ui

import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * `computeMonthOverview` (ui/ExpenseViewModel.kt) — the pure month math behind
 * the Home hero and the Budget progress card.
 *
 * The regression this pins: `spentMinor` always followed the browsed month while
 * `dayOfMonth`/`daysInMonth`/`daysLeft`/`overPace` came from *today's* calendar,
 * so a finished month was graded against the current day-of-month. Every case
 * here fixes `nowMillis`, so the expected day counters are exact rather than
 * "whatever today is".
 *
 * `txs` is the already month-scoped range flow the ViewModel feeds in, so the
 * transaction timestamps are irrelevant to this function.
 */
class MonthOverviewTest {

    /** 10 March 2026, 12:00 local — March 2026 has 31 days. */
    private val now = Calendar.getInstance().apply {
        set(2026, Calendar.MARCH, 10, 12, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun tx(
        amountMinor: Long,
        isIncome: Boolean = false,
        category: String = "Food & Drink"
    ) = Transaction(
        amountMinor = amountMinor,
        isIncome = isIncome,
        category = category,
        note = "test",
        timestamp = now
    )

    @Test
    fun currentMonth_paceFollowsElapsedDays() {
        val ov = computeMonthOverview(
            txs = listOf(tx(1_200_00)),
            targetMinor = 3_100_00,
            monthOffset = 0,
            nowMillis = now
        )
        assertEquals(31, ov.daysInMonth)
        assertEquals(10, ov.dayOfMonth)
        assertEquals(22, ov.daysLeft)
        // ₹3,100 * 10/31 = ₹1,000 expected by day 10.
        assertEquals(1_000_00L, ov.paceExpectedMinor)
        // ₹1,200 spent vs ₹1,000 pace → over.
        assertTrue(ov.overPace)
        // (₹3,100 − ₹1,200) / 22 days left.
        assertEquals((3_100_00L - 1_200_00L) / 22, ov.safePerDayMinor)
    }

    @Test
    fun currentMonth_underPaceIsNotOver() {
        val ov = computeMonthOverview(
            txs = listOf(tx(500_00)),
            targetMinor = 3_100_00,
            monthOffset = 0,
            nowMillis = now
        )
        assertFalse(ov.overPace)
    }

    @Test
    fun pastMonth_isGradedAgainstTheWholeTarget() {
        // offset -1 from 10 Mar 2026 = February 2026 (28 days, complete).
        val ov = computeMonthOverview(
            txs = listOf(tx(2_500_00)),
            targetMinor = 3_000_00,
            monthOffset = -1,
            nowMillis = now
        )
        assertEquals(28, ov.daysInMonth)
        assertEquals(28, ov.dayOfMonth)
        assertEquals(0, ov.daysLeft)
        assertEquals(0L, ov.safePerDayMinor)
        // Full target, not a partial-month pace: a closed month can only be
        // "over" by beating the whole budget.
        assertEquals(3_000_00L, ov.paceExpectedMinor)
        assertFalse(ov.overPace)
    }

    @Test
    fun pastMonth_overTargetIsOver() {
        val ov = computeMonthOverview(
            txs = listOf(tx(3_500_00)),
            targetMinor = 3_000_00,
            monthOffset = -1,
            nowMillis = now
        )
        assertTrue(ov.overPace)
    }

    @Test
    fun futureMonth_hasNoElapsedDaysAndNoPace() {
        val ov = computeMonthOverview(
            txs = emptyList(),
            targetMinor = 3_000_00,
            monthOffset = 1,
            nowMillis = now
        )
        assertEquals(30, ov.daysInMonth) // April
        assertEquals(0, ov.dayOfMonth)
        assertEquals(0, ov.daysLeft)
        assertEquals(0L, ov.paceExpectedMinor)
        assertFalse(ov.overPace)
    }

    @Test
    fun transfersAndIncomeAreExcludedFromSpend() {
        val ov = computeMonthOverview(
            txs = listOf(
                tx(1_000_00),
                tx(9_999_00, category = Categories.TRANSFER),
                tx(5_000_00, isIncome = true, category = "Salary")
            ),
            targetMinor = 3_000_00,
            monthOffset = 0,
            nowMillis = now
        )
        assertEquals(1_000_00L, ov.spentMinor)
    }

    @Test
    fun noTargetMeansNoPaceAndNeverOver() {
        val ov = computeMonthOverview(
            txs = listOf(tx(9_999_00)),
            targetMinor = 0L,
            monthOffset = 0,
            nowMillis = now
        )
        assertEquals(0L, ov.paceExpectedMinor)
        assertEquals(0L, ov.safePerDayMinor)
        assertFalse(ov.overPace)
    }
}
