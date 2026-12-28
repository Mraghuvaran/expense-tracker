package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Item-10 promo-sender gate tests for [SmsBackfill.shouldImportSms] /
 * [SmsBackfill.isPromoBody] (data/SmsBackfill.kt).
 *
 * [SmsBackfill.isBankSender] is frozen (see BankSenderTest): it still accepts
 * any `XX-` prefix, so these tests pin the NEW layers — promo lean-out and
 * the debit-intent requirement — with zero false-import tolerance for bank
 * promos carrying amounts, and corpus-green controls proving genuine debits
 * still pass the gate.
 */
class PromoGateTest {

    // ---- bank promos with amounts: must NOT import ----

    @Test
    fun flatOffPromoWithAmount_rejected() {
        assertTrue(SmsBackfill.isPromoBody("Flat Rs 500 off on HDFC Bank credit cards at AMAZON."))
        assertFalse(
            SmsBackfill.shouldImportSms(
                "VM-HDFCBK",
                "Flat Rs 500 off on HDFC Bank credit cards at AMAZON this weekend. Use code HDFC500. T&C apply."
            )
        )
    }

    @Test
    fun cashbackWinnerPromoWithAmount_rejected() {
        assertFalse(
            SmsBackfill.shouldImportSms(
                "AD-ICICIB",
                "Congratulations! You have won Rs 10,000 cashback on your ICICI Bank card. " +
                    "Claim now, limited period offer."
            )
        )
    }

    @Test
    fun discountOfferWithAmount_rejected() {
        assertFalse(
            SmsBackfill.shouldImportSms(
                "AX-AXISBK",
                "Get 50% discount up to Rs 200 on SWIGGY with AXIS Bank cards. Offer valid till Sunday."
            )
        )
    }

    @Test
    fun discountBodyThatRegexWouldParse_rejected() {
        // The sharp edge: this body HAS amount + debit semantics ("purchase"),
        // so SmsParser alone commits (false import). The promo gate must win.
        val body = "Rs 150 discount applied successfully on your purchase at DMART. Avl Bal Rs 9,000."
        assertNotNull(
            "test premise: regex parses this promo body: $body",
            SmsParser.parse(body, "JD-SBIBNK")
        )
        assertTrue(SmsBackfill.isPromoBody(body))
        assertFalse(SmsBackfill.shouldImportSms("JD-SBIBNK", body))
    }

    @Test
    fun promoSenderStaysSenderAccepted_butGateRejects() {
        // Two-layer design, pinned: layer 1 (sender) unchanged, layer 2 (body) rejects.
        assertTrue(SmsBackfill.isBankSender("DM-SWIGGY"))
        assertFalse(
            SmsBackfill.shouldImportSms(
                "DM-SWIGGY",
                "Flat Rs 100 off on SWIGGY with HDFC cards. Use code EAT100. Limited period."
            )
        )
    }

    // ---- genuine debits: corpus stays green through the gate ----

    @Test
    fun genuineDebits_passGate() {
        val genuine = listOf(
            "VM-HDFCBK" to "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00",
            "AD-ICICIB" to "Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 18002662 for dispute.",
            "JD-SBIBNK" to "Dear customer, Rs.750 debited from your SBI account for purchase at DMART on 10-Sep-26.",
            "VM-AXISBK" to "Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26. Avl Bal Rs 42,000.",
            "AD-KOTAKB" to "INR 2,500.75 debited from your Kotak account towards AMAZON on 01-Sep-26.",
            "VM-UPI" to "Rs 75 paid successfully. UPI Ref 987654321098.",
            "VM-PAYTM" to "Payment of Rs 320.00 to blinkit@paytm successful. Txn ID T987654321."
        )
        for ((sender, body) in genuine) {
            assertFalse("promo false-positive on genuine debit: $body", SmsBackfill.isPromoBody(body))
            assertTrue("gate regression on genuine debit: $body", SmsBackfill.shouldImportSms(sender, body))
        }
    }

    @Test
    fun aiEligibleAbstention_stillPassesGate() {
        // Amount present, no debit word yet, nothing saying skip: the resync
        // LLM-primary path must still receive these.
        val body = "Rs 1,200.00 at AMAZON. Avl Bal Rs 5,000.00."
        assertTrue(SmsParser.abstains(body))
        assertTrue(SmsBackfill.shouldImportSms("VM-HDFCBK", body))
    }

    @Test
    fun nonDebitBodies_failDebitIntent() {
        // No amount, or skip-worded: denied even from a bank sender.
        assertFalse(SmsBackfill.shouldImportSms("VM-HDFCBK", "Your OTP is 482913. Do not share."))
        assertFalse(SmsBackfill.shouldImportSms("VM-HDFCBK", "Your account was debited. Call support."))
        assertFalse(SmsBackfill.shouldImportSms("9876543210", "Rs 250.00 debited towards SWIGGY."))
    }
}
