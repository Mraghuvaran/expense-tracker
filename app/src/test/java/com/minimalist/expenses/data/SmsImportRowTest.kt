package com.minimalist.expenses.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one row shape every SMS ingress path writes
 * ([SmsBackfill.applyRules] + [SmsBackfill.smsTransaction]).
 *
 * This is the contract the review queue depends on: a machine-imported expense
 * carries the `· Auto-imported via SMS` marker (which is also how `autoTagged`
 * is re-derived on restore), lands in the queue (`reviewed = false`) unless a
 * merchant rule matched, and never claims SMS provenance on the live paths.
 */
class SmsImportRowTest {

    private val parsed = ParsedSms(
        amountMinor = 25_000,
        merchant = "Swiggy · HDFC",
        category = "Food & Drink",
        bank = "HDFC"
    )

    private val body = "Rs 250.00 debited from HDFC A/c XX1234 towards SWIGGY via UPI Ref 123456789012"

    @Test
    fun withoutRule_rowIsUntaggedAndAwaitingReview() {
        val tag = SmsBackfill.applyRules(parsed, body, emptyList())
        assertFalse(tag.reviewed)
        assertEquals(parsed.merchant, tag.merchant)
        assertEquals(parsed.category, tag.category)

        val tx = SmsBackfill.smsTransaction(
            amountMinor = parsed.amountMinor,
            finalMerchant = tag.merchant,
            finalCategory = tag.category,
            timestamp = 1_788_998_400_000L,
            reviewed = tag.reviewed
        )
        assertTrue(tx.autoTagged)
        assertFalse(tx.reviewed)
        assertFalse(tx.isIncome)
        assertEquals("Swiggy · HDFC · Auto-imported via SMS", tx.note)
        // Live ingress stays unprovenanced; only the paged scan stores refs.
        assertEquals("", tx.smsRef)
        assertEquals("", tx.smsSender)
    }

    @Test
    fun matchingRule_appliesAliasCategoryAndMarksReviewed() {
        val rule = MerchantRule(pattern = "swiggy", alias = "Work lunches", category = "Other")
        val tag = SmsBackfill.applyRules(parsed, body, listOf(rule))
        assertTrue(tag.reviewed)
        assertEquals("Work lunches", tag.merchant)
        assertEquals("Other", tag.category)

        val tx = SmsBackfill.smsTransaction(
            amountMinor = parsed.amountMinor,
            finalMerchant = tag.merchant,
            finalCategory = tag.category,
            timestamp = 1_788_998_400_000L,
            reviewed = tag.reviewed
        )
        // A rule-matched import is pre-confirmed, so it never queues.
        assertTrue(tx.reviewed)
        assertEquals("Work lunches · Auto-imported via SMS", tx.note)
    }

    @Test
    fun ruleCanMatchTheBodyWhenTheMerchantDidNot() {
        val rule = MerchantRule(pattern = "upi ref", alias = "", category = "Transfers")
        val tag = SmsBackfill.applyRules(parsed, body, listOf(rule))
        // Blank alias keeps the parsed merchant; the category still applies.
        assertEquals(parsed.merchant, tag.merchant)
        assertEquals("Transfers", tag.category)
        assertTrue(tag.reviewed)
    }

    @Test
    fun blankRuleCategoryKeepsParsedCategory() {
        val rule = MerchantRule(pattern = "swiggy", alias = "Swiggy", category = "")
        val tag = SmsBackfill.applyRules(parsed, body, listOf(rule))
        assertEquals(parsed.category, tag.category)
    }
}
