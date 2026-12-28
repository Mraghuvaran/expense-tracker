package com.minimalist.expenses.ui

import com.minimalist.expenses.data.Categories
import com.minimalist.expenses.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryFilterTotalTest {

    private fun tx(
        id: Long,
        amountMinor: Long,
        isIncome: Boolean = false,
        category: String = "Food & Drink",
        note: String = "Swiggy",
        reviewed: Boolean = true,
        autoTagged: Boolean = false
    ) = Transaction(
        id = id,
        amountMinor = amountMinor,
        isIncome = isIncome,
        category = category,
        note = note,
        timestamp = 1773000000000L,
        reviewed = reviewed,
        autoTagged = autoTagged
    )

    private val sampleTransactions = listOf(
        tx(1, 450_00L, isIncome = false, category = "Food & Drink", note = "Swiggy order"),
        tx(2, 120_00L, isIncome = false, category = "Transport", note = "Uber ride"),
        tx(3, 50_000_00L, isIncome = true, category = "Salary", note = "Monthly salary"),
        tx(4, 5_000_00L, isIncome = false, category = Categories.TRANSFER, note = "Transfer to savings"),
        tx(5, 300_00L, isIncome = false, category = "Shopping", note = "Amazon book", reviewed = false, autoTagged = true)
    )

    @Test
    fun filterHistory_allReturnsEverything() {
        val filtered = filterHistory(sampleTransactions, "", "All")
        assertEquals(5, filtered.size)
    }

    @Test
    fun filterHistory_incomeFilterMatchesOnlyIncome() {
        val filtered = filterHistory(sampleTransactions, "", "Income")
        assertEquals(1, filtered.size)
        assertEquals("Salary", filtered.first().category)
    }

    @Test
    fun filterHistory_needsReviewMatchesUnreviewedAutoTagged() {
        val filtered = filterHistory(sampleTransactions, "", "Needs Review")
        assertEquals(1, filtered.size)
        assertEquals(5L, filtered.first().id)
    }

    @Test
    fun filterHistory_categoryAndQueryCombined() {
        val filtered = filterHistory(sampleTransactions, "uber", "Transport")
        assertEquals(1, filtered.size)
        assertEquals(2L, filtered.first().id)

        val nonMatching = filterHistory(sampleTransactions, "uber", "Food & Drink")
        assertEquals(0, nonMatching.size)
    }

    @Test
    fun computeHistoryTotal_calculatesTotalSpendExcludingTransfersAndIncome() {
        val totalAll = computeHistoryTotal(sampleTransactions, "All")
        // 450 + 120 + 300 = 870_00L (excludes Salary 50,000 and Transfer 5,000)
        assertEquals(870_00L, totalAll)
    }

    @Test
    fun computeHistoryTotal_calculatesTotalIncomeWhenIncomeFilterActive() {
        val incomeList = filterHistory(sampleTransactions, "", "Income")
        val totalIncome = computeHistoryTotal(incomeList, "Income")
        assertEquals(50_000_00L, totalIncome)
    }

    @Test
    fun computeHistoryTotal_calculatesTotalTransfersWhenTransferFilterActive() {
        val transferList = filterHistory(sampleTransactions, "", Categories.TRANSFER)
        val totalTransfers = computeHistoryTotal(transferList, Categories.TRANSFER)
        assertEquals(5_000_00L, totalTransfers)
    }
}
