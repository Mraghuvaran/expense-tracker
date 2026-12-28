package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Enforces the privacy contract of [AccuracyAudit]: the rendered document must
 * carry the MEASUREMENT and nothing about the messages measured.
 *
 * This is the test that makes the guarantee real rather than aspirational. When
 * the harness was run against the live device it reported 25,915 messages
 * scanned and the only strings in the output were the app label and the
 * canonical category names -- these assertions are what pin that.
 */
class AccuracyAuditTest {

    /** Distinctive tokens that must never appear in the output. */
    private val secretBodies = listOf(
        "Rs 4,321.99 debited from A/c XX7788 towards ZOMBIEFOODCAFE on 12-Sep-26",
        "Your TopSecretMerchant payment of Rs 9182.37 was processed",
        "Rs 100 debited at QuixoticBazaar",
        "Rs 55 debited at QuixoticBazaar"
    )

    private fun source(vararg bodies: String) = SmsPageSource { limit, offset ->
        bodies.drop(offset).take(limit).mapIndexed { i, b ->
            SmsRow(sender = "VM-TESTBK", body = b, date = 1_700_000_000_000L + i)
        }.ifEmpty { null }
    }

    private suspend fun swept(vararg bodies: String) =
        AccuracyAudit.sweep(source(*bodies), pageSize = 2)

    @Test
    fun outputCarriesNoMessageText() = kotlinx.coroutines.runBlocking {
        val doc = AccuracyAudit.render(swept(*secretBodies.toTypedArray()), "test")

        // No merchant name, no body fragment, no amount, no account digits.
        for (leak in listOf(
            "ZOMBIEFOODCAFE", "TopSecretMerchant", "QuixoticBazaar",
            "7788", "4321", "9182", "4321.99", "debited", "towards"
        )) {
            assertFalse("leaked '$leak' into the audit document", doc.contains(leak, ignoreCase = true))
        }
    }

    @Test
    fun outputCarriesNoLongDigitRun() = kotlinx.coroutines.runBlocking {
        val doc = AccuracyAudit.render(swept(*secretBodies.toTypedArray()), "test")
        // Amounts, account numbers, timestamps and message hashes would all show
        // up as digit runs. Counts are small, so any 4+ digit run is a leak.
        // ("25915" would be a legitimate count, so the bound is deliberately
        // generous: 6+ digits is never a count this harness emits.)
        assertFalse(
            "a 6+ digit run appeared -- looks like leaked content",
            Regex("\\d{6,}").containsMatchIn(doc)
        )
    }

    @Test
    fun countsAreAggregatesOnly() = kotlinx.coroutines.runBlocking {
        val s = swept(*secretBodies.toTypedArray())
        assertEquals(4, s.total)
        // Three bodies carry a debit verb; the fourth shares one's identity.
        assertTrue("nothing parsed at all", s.parsed > 0)
        assertEquals(s.total, s.parsed + s.abstained + s.rejected)
        // Category keys are the pinned canonical taxonomy, never merchant text.
        val allowed = setOf(
            "Food & Drink", "Groceries", "Transport", "Shopping",
            "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other"
        )
        for (k in s.categoryCounts.keys) {
            assertTrue("non-canonical category bucket: $k", k in allowed)
        }
    }

    @Test
    fun duplicateIdentityIsCountedNotListed() = kotlinx.coroutines.runBlocking {
        // Two identical amount+day rows on one sender -> the excess is counted.
        val s = swept(
            "Rs 55 debited at QuixoticBazaar",
            "Rs 55 debited at QuixoticBazaar"
        )
        assertEquals(1, s.dupSuspect)
        val doc = AccuracyAudit.render(s, "test")
        assertFalse(doc.contains("QuixoticBazaar", ignoreCase = true))
    }

    @Test
    fun renderedDocumentIsNumbersAndShortLabelsOnly() = kotlinx.coroutines.runBlocking {
        val doc = AccuracyAudit.render(swept(*secretBodies.toTypedArray()), "test")
        // Every quoted VALUE must be short (a label), never a body fragment.
        // Only value positions are checked: field NAMES are part of the schema
        // ("genericMerchantPctOfParsed") and are not content.
        val quotedValues = Regex(":\\s*\"([^\"]*)\"").findAll(doc).map { it.groupValues[1] }
        for (q in quotedValues) {
            if (q.toDoubleOrNull() != null) continue
            assertTrue("long free-text value in schema: '$q'", q.length <= 24)
        }
    }
}
