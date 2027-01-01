package com.minimalist.expenses.ui

import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AnalyticsEngineTest {

    private fun tsOf(year: Int, monthZeroBased: Int, day: Int): Long =
        Calendar.getInstance().apply {
            set(year, monthZeroBased, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun monthlyCashflowExcludesTransfersFromSpend() {
        val now = tsOf(2026, Calendar.DECEMBER, 20)
        val txs = listOf(
            Transaction(amountMinor = 5_000_000, isIncome = true, category = "Salary", note = "Salary", timestamp = tsOf(2026, Calendar.DECEMBER, 1)),
            Transaction(amountMinor = 1_000_000, isIncome = false, category = "Food & Drink", note = "Swiggy", timestamp = tsOf(2026, Calendar.DECEMBER, 5)),
            Transaction(amountMinor = 2_000_000, isIncome = false, category = Categories.TRANSFER, note = "HDFC Card Bill", timestamp = tsOf(2026, Calendar.DECEMBER, 10))
        )
        val cf = AnalyticsEngine.computeMonthlyCashflow(txs, monthsCount = 2, endMonthOffset = 0, nowMillis = now)
        val dec = cf.last()
        assertEquals(5_000_000L, dec.incomeMinor)
        assertEquals(1_000_000L, dec.spendMinor)
        assertEquals(4_000_000L, dec.netMinor)
        assertEquals(80, dec.savingsRatePct)
    }

    @Test
    fun categoryBreakdownComputesMomDeltaAndAvgTicket() {
        val now = tsOf(2026, Calendar.DECEMBER, 20)
        val txs = listOf(
            Transaction(amountMinor = 100_000, isIncome = false, category = "Food & Drink", note = "Swiggy", timestamp = tsOf(2026, Calendar.NOVEMBER, 5)),
            Transaction(amountMinor = 75_000, isIncome = false, category = "Food & Drink", note = "Zomato", timestamp = tsOf(2026, Calendar.DECEMBER, 4)),
            Transaction(amountMinor = 75_000, isIncome = false, category = "Food & Drink", note = "Swiggy", timestamp = tsOf(2026, Calendar.DECEMBER, 9))
        )
        val cats = AnalyticsEngine.computeCategoryBreakdown(txs, monthOffset = 0, nowMillis = now)
        assertEquals(1, cats.size)
        val food = cats.first()
        assertEquals(150_000L, food.amountMinor)
        assertEquals(75_000L, food.avgTicketMinor)
        assertEquals(50, food.momDeltaPct)
    }

    @Test
    fun heatmapAndMerchantsAggregateCorrectly() {
        val now = tsOf(2026, Calendar.DECEMBER, 20)
        val txs = listOf(
            Transaction(amountMinor = 20_000, isIncome = false, category = "Food & Drink", note = "Swiggy · HDFC", timestamp = tsOf(2026, Calendar.DECEMBER, 3)),
            Transaction(amountMinor = 80_000, isIncome = false, category = "Food & Drink", note = "Swiggy · HDFC", timestamp = tsOf(2026, Calendar.DECEMBER, 10))
        )
        val cells = AnalyticsEngine.computeDailyHeatmap(txs, monthOffset = 0, nowMillis = now)
        assertEquals(31, cells.size)
        assertEquals(2, cells[2].level) // day 3 = 20k/80k = 0.25 -> tier 2 (>=0.25, <0.50)
        assertEquals(4, cells[9].level) // day 10 = max day

        val merchants = AnalyticsEngine.computeTopMerchants(txs, monthOffset = 0, nowMillis = now)
        assertEquals("Swiggy", merchants.first().merchant)
        assertEquals(2, merchants.first().count)
        assertEquals(100_000L, merchants.first().totalMinor)
    }

    @Test
    fun projectionDetectsUpcomingOverrunDay() {
        val cum = listOf(100_000L, 200_000L, 300_000L, 400_000L, 500_000L) // 1k/day
        val proj = AnalyticsEngine.computeProjectedMonthEnd(cum, targetMinor = 1_000_000L, daysInMonth = 30)
        assertEquals(3_000_000L, proj.linearEndMinor)
        assertEquals(3_000_000L, proj.weighted7DayEndMinor)
        assertNotNull(proj.projectedOverrunDay)
        assertTrue(proj.projectedOverrunDay!! in 6..15)
    }
}
