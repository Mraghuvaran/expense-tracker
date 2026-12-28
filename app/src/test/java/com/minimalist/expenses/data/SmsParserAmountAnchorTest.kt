package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Positional anchoring for amount selection ([SmsParser.extractAmountMinor]).
 *
 * Before this pass the parser took `amountRegex.find(body)` — the FIRST amount in
 * the body. That is only correct when the transaction amount happens to come
 * first. Indian bank SMS very often lead with an account figure, in which case
 * the balance / limit / amount-due was imported as the spend. A wrong amount is
 * worse than a missed one: it imports silently and corrupts every total, budget
 * and pace figure instead of showing up as an empty month.
 *
 * The rule under test: an account-figure marker claims ONLY the amount that
 * immediately follows it (the text between the previous amount and this one), so
 * "Avl Bal Rs 10,000.00. Rs 500.00 debited …" marks 10,000 and keeps 500, while
 * the historical trailing-balance shape is unchanged.
 *
 * Every case below is synthetic (hand-written to the documented bank shapes) —
 * no real SMS corpus is used.
 */
class SmsParserAmountAnchorTest {

    private fun amount(body: String, sender: String = "VM-HDFCBK"): Long? =
        SmsParser.parse(body, sender)?.amountMinor

    // ---- the bug: account figure leads the body ----

    @Test
    fun leadingAvailableBalance_isNotTheSpend() {
        val p = SmsParser.parse(
            "Avl Bal Rs 10,000.00. Rs 500.00 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals("balance leaked into amount", 50000L, p!!.amountMinor)
        assertEquals("Food & Drink", p.category)
    }

    @Test
    fun minDueAndTotalDue_doNotBeatThePayment() {
        val p = SmsParser.parse(
            "Min Due Rs 5,000. Total Due Rs 12,000. Rs 2,000 paid towards HDFC credit card bill.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals("min/total due leaked into amount", 200000L, p!!.amountMinor)
        assertEquals("Transfers", p.category)
    }

    @Test
    fun monthlyLimit_doesNotBeatTheSpend() {
        val p = SmsParser.parse(
            "Your monthly limit is Rs 50,000. Rs 750 debited at DMART on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals("limit leaked into amount", 75000L, p!!.amountMinor)
        assertEquals("Groceries", p.category)
    }

    @Test
    fun leadingBalanceThenAvlLmt_bothExcluded() {
        val p = SmsParser.parse(
            "Total balance Rs 8,000.00. Rs 1,200.00 debited at AMAZON. Avl Lmt Rs 48,000.00.",
            "AD-ICICIB"
        )
        assertNotNull(p)
        assertEquals(120000L, p!!.amountMinor)
    }

    // ---- regressions: the shapes that already worked must not move ----

    @Test
    fun trailingBalance_stillPicksTheSpend() {
        // The pre-existing shape (pinned by SmsParserTest.hdfcDebit_*).
        val p = SmsParser.parse(
            "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals(25000L, p!!.amountMinor)
    }

    @Test
    fun atmWithdrawal_trailingBalanceUnchanged() {
        val p = SmsParser.parse(
            "Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26. Avl Bal Rs 42,000.",
            "VM-AXISBK"
        )
        assertNotNull(p)
        assertEquals(1_000_000L, p!!.amountMinor)
    }

    @Test
    fun inrTrailingBalanceUnchanged() {
        val p = SmsParser.parse("INR 10 debited. Avl Bal INR 5.", "JD-SBIBNK")
        assertNotNull(p)
        assertEquals(1000L, p!!.amountMinor)
    }

    // ---- guard: the markers must not over-fire ----

    @Test
    fun bareDueDate_isNotAMarker() {
        // "due" without a min/total/amount qualifier is a date, not a figure —
        // it must not disqualify the following transaction amount.
        val p = SmsParser.parse(
            "Card due date is 5th. Rs 500 debited at DMART. Avl Bal Rs 10,000.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals("bare 'due' poisoned the amount", 50000L, p!!.amountMinor)
    }

    @Test
    fun allAmountsMarked_fallsBackToFirst() {
        // Only a balance is present: keep the historical first-match result
        // rather than returning null and losing the row entirely.
        val p = SmsParser.parse("Avl Bal Rs 500 is debited from your A/c.", "VM-HDFCBK")
        assertNotNull(p)
        assertEquals(50000L, p!!.amountMinor)
    }

    @Test
    fun equalAmounts_firstWins() {
        val p = SmsParser.parse("Rs 300 debited towards UBER. Avl Bal Rs 300.", "VM-AXISBK")
        assertNotNull(p)
        assertEquals(30000L, p!!.amountMinor)
    }

    @Test
    fun lakhGrouping_parsedCorrectly() {
        val p = SmsParser.parse(
            "Avl Bal Rs 1,00,000.00. Rs 12,345.67 debited towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals(1234567L, p!!.amountMinor)
    }
}
