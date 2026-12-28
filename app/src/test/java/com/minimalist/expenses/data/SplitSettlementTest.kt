package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Split-settlement rounding for [ExpenseRepository.createSplitBill]
 * (data/Repository.kt:65-86).
 *
 * The production method is DAO-backed (needs Room/Context) so it cannot run on
 * plain JVM unit tests. [computeShares] below is a line-for-line mirror of the
 * pure arithmetic in production (the clean step at :66 and base/remainder
 * distribution at :78-83); these tests pin its contract:
 * shares sum == total, and every 1-paise remainder goes to the earliest shares.
 */
class SplitSettlementTest {

    /** Mirror of Repository.createSplitBill share math (Repository.kt:66-83). */
    private fun computeShares(totalMinor: Long, people: List<String>): List<Pair<String, Long>> {
        val clean = people.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        require(clean.isNotEmpty())
        val n = clean.size
        val base = totalMinor / n
        var remainder = (totalMinor % n).toInt()
        return clean.map { person ->
            val extra = if (remainder > 0) { remainder--; 1L } else 0L
            person.take(24) to (base + extra)
        }
    }

    private fun assertSumsToTotal(total: Long, people: List<String>) {
        val shares = computeShares(total, people)
        assertEquals(people.map { it.trim() }.filter { it.isNotBlank() }.distinct().size, shares.size)
        assertEquals(total, shares.sumOf { it.second })
    }

    @Test
    fun evenSplit_sumsToTotal() {
        assertSumsToTotal(10_000L, listOf("A", "B", "C", "D"))
        assertEquals(listOf(2500L, 2500L, 2500L, 2500L),
            computeShares(10_000L, listOf("A", "B", "C", "D")).map { it.second })
    }

    @Test
    fun onePaiseRemainder_goesToFirstShare() {
        // 1000 / 3 = 333 r 1 -> [334, 333, 333].
        assertEquals(listOf(334L, 333L, 333L),
            computeShares(1000L, listOf("A", "B", "C")).map { it.second })
        assertSumsToTotal(1000L, listOf("A", "B", "C"))
    }

    @Test
    fun twoPaiseRemainder_goesToFirstTwoShares() {
        assertEquals(listOf(34L, 33L, 33L),
            computeShares(100L, listOf("A", "B", "C")).map { it.second })
    }

    @Test
    fun totalSmallerThanParty_firstPeopleGetOnePaise() {
        // 1 paise across 3 people -> [1, 0, 0]; sum still exact.
        assertEquals(listOf(1L, 0L, 0L),
            computeShares(1L, listOf("A", "B", "C")).map { it.second })
        assertEquals(listOf(1L, 1L, 0L),
            computeShares(2L, listOf("A", "B", "C")).map { it.second })
    }

    @Test
    fun singlePerson_takesWholeTotal() {
        assertEquals(listOf(9999L), computeShares(9999L, listOf("Me")).map { it.second })
    }

    @Test
    fun largeTotalWithRemainder_sumsExactly() {
        assertSumsToTotal(123_456_789L, listOf("A", "B", "C", "D", "E", "F", "G"))
        val shares = computeShares(123_456_789L, listOf("A", "B", "C", "D", "E", "F", "G"))
        val base = 123_456_789L / 7
        assertTrue(shares.all { it.second == base || it.second == base + 1 })
    }

    @Test
    fun blankAndDuplicateNames_cleanedBeforeSplit() {
        val shares = computeShares(300L, listOf(" Alice ", "", "   ", "Alice", "Bob"))
        assertEquals(listOf("Alice" to 150L, "Bob" to 150L), shares)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyParty_rejected() {
        computeShares(300L, listOf("  ", ""))
    }

    @Test
    fun maxSpread_betweenSharesIsAtMostOnePaise() {
        // No participant ever over/under-pays by more than 1 paise vs another.
        for (total in listOf(1L, 2L, 7L, 99L, 100L, 101L, 999L, 10_000L, 999_999L)) {
            val amounts = computeShares(total, listOf("A", "B", "C", "D", "E")).map { it.second }
            assertEquals(total, amounts.sum())
            assertTrue("total=$total -> $amounts", amounts.max() - amounts.min() <= 1L)
        }
    }
}
