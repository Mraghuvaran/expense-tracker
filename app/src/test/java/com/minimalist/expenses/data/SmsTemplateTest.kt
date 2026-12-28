package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * The sender-keyed template layer ([SmsTemplates]).
 *
 * Pins the three properties that make the layer worth having over the
 * heuristics alone:
 *  - **sender keying** — the same body from a different sender does not pick up
 *    another bank's template;
 *  - **full-match discipline** — a body carrying any clause the template does
 *    not account for does NOT half-match; it falls back to the heuristics;
 *  - **explicit veto** — a matched non-transaction (OTP) stops the body being
 *    handed to the on-device model.
 *
 * Bodies are synthetic, written to the documented bank shapes.
 */
class SmsTemplateTest {

    private fun spendId(body: String, sender: String): String? =
        (SmsTemplates.match(body, sender) as? TemplateResult.Spend)?.templateId

    private val hdfcBody =
        "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00"
    private val iciciBody =
        "Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 18002662 for dispute."
    private val atmBody =
        "Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26. Avl Bal Rs 42,000."

    // ---- sender normalisation ----

    @Test
    fun senderNormalisation_collapsesOperatorPrefix() {
        assertEquals("HDFCBK", SmsTemplates.normalizeSender("VM-HDFCBK"))
        assertEquals("ICICIB", SmsTemplates.normalizeSender("AD-ICICIB"))
        assertEquals("SBIBNK", SmsTemplates.normalizeSender("JD-SBIBNK"))
        // A trailing single-letter service suffix is dropped too.
        assertEquals("APSRTC", SmsTemplates.normalizeSender("JK-APSRTC-S"))
        // Bare/numeric senders pass through.
        assertEquals("567671", SmsTemplates.normalizeSender("567671"))
    }

    // ---- each template engages for its documented shape ----

    @Test
    fun hdfcShape_usesHdfcTemplate() {
        assertEquals("hdfc-debit-towards-avlbal", spendId(hdfcBody, "VM-HDFCBK"))
        val p = SmsParser.parse(hdfcBody, "VM-HDFCBK")
        assertNotNull(p)
        assertEquals(25000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("SWIGGY", ignoreCase = true))
        assertEquals("Food & Drink", p.category)
        assertTrue("was: ${p.bank}", p.bank!!.contains("HDFC"))
    }

    @Test
    fun iciciShape_usesIciciTemplate() {
        assertEquals("icici-spent-card-on", spendId(iciciBody, "AD-ICICIB"))
        val p = SmsParser.parse(iciciBody, "AD-ICICIB")
        assertNotNull(p)
        assertEquals(199900L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("WAKEFITCO", ignoreCase = true))
        // Card digits still surface in the bank tag via the shared tagging path.
        assertTrue("was: ${p.merchant}", p.merchant.contains("1000"))
    }

    @Test
    fun atmShape_usesAtmTemplate() {
        assertEquals("atm-withdrawal-avlbal", spendId(atmBody, "VM-AXISBK"))
        val p = SmsParser.parse(atmBody, "VM-AXISBK")
        assertNotNull(p)
        assertEquals(1_000_000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("MG ROAD", ignoreCase = true))
    }

    // ---- sender keying is real ----

    @Test
    fun sameBodyFromAnotherSender_doesNotUseThatBanksTemplate() {
        // An HDFC-shaped body arriving from an ICICI sender must NOT be claimed
        // by the HDFC template.
        assertNull(spendId(hdfcBody, "AD-ICICIB"))
        assertNotEquals("hdfc-debit-towards-avlbal", spendId(hdfcBody, "AD-ICICIB"))
    }

    @Test
    fun unknownSender_neverMatchesSenderScopedTemplates() {
        assertNull(spendId(hdfcBody, "DM-SWIGGY"))
        assertNull(spendId(iciciBody, "567671"))
    }

    // ---- full-match discipline ----

    @Test
    fun extraTrailingClause_breaksTheTemplateAndFallsBack() {
        // The keyword "and" plus an extra sentence is not accounted for by the
        // template, so it must not half-match...
        val extra = hdfcBody + " Thank you for banking with us."
        assertNull("template half-matched a longer body", spendId(extra, "VM-HDFCBK"))
        // ...and the body must still import through the heuristic fallback.
        val p = SmsParser.parse(extra, "VM-HDFCBK")
        assertNotNull("fallback lost the row", p)
        assertEquals(25000L, p!!.amountMinor)
    }

    // ---- explicit veto ----

    @Test
    fun otpTemplate_vetoesAndStopsAiHandoff() {
        val otp = "Your HDFC Bank OTP is 482913. Do not share with anyone."
        assertEquals(TemplateResult.NotATransaction, SmsTemplates.match(otp, "VM-HDFCBK"))
        assertNull(SmsParser.parse(otp, "VM-HDFCBK"))
        // The veto must survive a body that would otherwise look AI-eligible:
        // an amount is present and there is no debit verb.
        val otpWithAmount = "Your OTP is 482913 for Rs 2,500.00 purchase at FLIPKART. Never share it."
        assertFalse(
            "OTP body was handed to the on-device model",
            SmsParser.abstains(otpWithAmount, "VM-HDFCBK")
        )
    }

    @Test
    fun vetoDoesNotFireForUnrelatedBodies() {
        assertEquals(TemplateResult.NoMatch, SmsTemplates.match("Rs 500 debited at DMART.", "VM-HDFCBK"))
    }

    // ---- weight precedence ----

    @Test
    fun vetoOutranksSpendTemplates() {
        // The OTP veto (weight 100) must win even for a sender that also has a
        // spend template, i.e. wildcard vetoes are evaluated first.
        val otp = "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00 OTP"
        assertEquals(TemplateResult.NotATransaction, SmsTemplates.match(otp, "VM-HDFCBK"))
    }

    // ---- template results stay product-shaped ----

    @Test
    fun templateResultCarriesCanonicalTaxonomyOnly() {
        val allowed = setOf(
            "Food & Drink", "Groceries", "Transport", "Shopping",
            "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other"
        )
        for ((body, sender) in listOf(
            hdfcBody to "VM-HDFCBK",
            iciciBody to "AD-ICICIB",
            atmBody to "VM-AXISBK"
        )) {
            val p = SmsParser.parse(body, sender)
            assertNotNull(p)
            assertTrue("off-taxonomy category: ${p!!.category}", p.category in allowed)
            assertTrue("blank merchant", p.merchant.isNotBlank())
            assertTrue("merchant over 45 chars: ${p.merchant}", p.merchant.length <= 45)
        }
    }
}
