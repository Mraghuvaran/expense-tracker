package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * QA matrix for [SmsParser] (data/SmsParser.kt) — pure JVM, no Android needed.
 *
 * Covers: bank-sender debit formats, OTP exclusion (must return null / abstain=false),
 * UPI-ref formats, amount + merchant extraction, Unicode (₹) amounts.
 */
class SmsParserTest {

    // ---- standard bank debit formats ----

    @Test
    fun hdfcDebit_towardsMerchant_extractsAmountMerchantBank() {
        val body = "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. Avl Bal Rs 5000.00"
        val p = SmsParser.parse(body, "VM-HDFCBK")
        assertNotNull(p)
        assertEquals(25000L, p!!.amountMinor)
        assertTrue("merchant should name SWIGGY, was: ${p.merchant}", p.merchant.contains("SWIGGY", ignoreCase = true))
        assertEquals("Food & Drink", p.category)
        assertNotNull(p.bank)
        assertTrue(p.bank!!.contains("HDFC"))
    }

    @Test
    fun iciciSpentOn_merchantAfterOn_isPreferred() {
        val body = "Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 18002662 for dispute."
        val p = SmsParser.parse(body, "AD-ICICIB")
        assertNotNull(p)
        assertEquals(199900L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("WAKEFITCO", ignoreCase = true))
        // Card digits surface in the bank tag.
        assertTrue("was: ${p.merchant}", p.merchant.contains("1000"))
    }

    @Test
    fun sbiAtMerchant_extractsAtForm() {
        val body = "Dear customer, Rs.750 debited from your SBI account for purchase at DMART on 10-Sep-26."
        val p = SmsParser.parse(body, "JD-SBIBNK")
        assertNotNull(p)
        assertEquals(75000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("DMART", ignoreCase = true))
        assertEquals("Groceries", p.category)
    }

    @Test
    fun atmWithdrawal_extractsLocation() {
        val body = "Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26. Avl Bal Rs 42,000."
        val p = SmsParser.parse(body, "VM-AXISBK")
        assertNotNull(p)
        assertEquals(1_000_000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("MG ROAD", ignoreCase = true))
    }

    @Test
    fun inrPrefix_parsed() {
        val body = "INR 2,500.75 debited from your Kotak account towards AMAZON on 01-Sep-26."
        val p = SmsParser.parse(body, "AD-KOTAKB")
        assertNotNull(p)
        assertEquals(250075L, p!!.amountMinor)
    }

    // ---- Unicode amounts ----

    @Test
    fun rupeeSymbolAmount_parsed() {
        val body = "₹1,250.50 debited at DMART on 10-Sep-26."
        val p = SmsParser.parse(body, "VM-HDFCBK")
        assertNotNull(p)
        assertEquals(125050L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("DMART", ignoreCase = true))
    }

    @Test
    fun rupeeSymbolNoDecimal_parsed() {
        val body = "₹500 spent at ZOMATO via UPI on 11-Sep-26."
        val p = SmsParser.parse(body, "JD-PAYTM")
        assertNotNull(p)
        assertEquals(50000L, p!!.amountMinor)
        assertEquals("Food & Drink", p.category)
    }

    @Test
    fun singlePaisePrecision_kept() {
        val body = "Rs 100.5 debited towards UBER on 12-Sep-26."
        val p = SmsParser.parse(body, "VM-AXISBK")
        assertNotNull(p)
        // ".5" pads to 50 paise.
        assertEquals(10050L, p!!.amountMinor)
    }

    // ---- OTP exclusion: must return null / abstain ----

    @Test
    fun otpMessage_returnsNull() {
        val body = "Your HDFC Bank OTP is 482913. Do not share with anyone."
        assertNull(SmsParser.parse(body, "VM-HDFCBK"))
    }

    @Test
    fun otpWithAmountAndPurchaseWord_stillExcluded() {
        // Skip-words take precedence over debit words ("purchase").
        val body = "Your OTP is 482913 for Rs 2,500.00 purchase at FLIPKART. Never share it."
        assertNull(SmsParser.parse(body, "AD-ICICIB"))
    }

    @Test
    fun otpMessage_doesNotAbstain() {
        // Abstention gates the on-device AI path; OTP must never be handed to it.
        assertFalse(SmsParser.abstains("Your OTP is 482913 for Rs 2,500.00"))
        assertFalse(SmsParser.abstains("Verification code 112233. Do not share."))
    }

    @Test
    fun creditedMessage_excluded() {
        assertNull(SmsParser.parse("Rs 5,000 credited to your HDFC A/c XX1234.", "VM-HDFCBK"))
    }

    @Test
    fun refundOfferMessages_excluded() {
        assertNull(SmsParser.parse("Rs 200 cashback received on your PhonePe wallet.", "AD-PHONEP"))
        assertNull(SmsParser.parse("50% offer on Swiggy this weekend. Flat Rs 100 off.", "DM-SWIGGY"))
    }

    // ---- UPI-ref formats ----

    @Test
    fun vpaMerchant_usesPrefixBeforeAt() {
        val body = "Rs 499.00 spent to swiggy@hdfcbank via UPI Ref 123456789012 on 12-Sep-26."
        val p = SmsParser.parse(body, "VM-HDFCBK")
        assertNotNull(p)
        assertEquals(49900L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("swiggy", ignoreCase = true))
    }

    @Test
    fun bareUpiRef_fallsBackToLast4Digits() {
        val body = "Rs 75 paid successfully. UPI Ref 987654321098."
        val p = SmsParser.parse(body, "VM-UPI")
        assertNotNull(p)
        assertEquals(7500L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("1098"))
    }

    @Test
    fun rrnRef_recognised() {
        val body = "Rs 1,100.00 paid. RRN 328471902155 dated 12-Sep-26."
        val p = SmsParser.parse(body, "AD-HDFCBK")
        assertNotNull(p)
        assertEquals(110000L, p!!.amountMinor)
    }

    @Test
    fun txnRef_recognised() {
        val body = "Payment of Rs 320.00 to blinkit@paytm successful. Txn ID T987654321."
        val p = SmsParser.parse(body, "VM-PAYTM")
        assertNotNull(p)
        assertEquals(32000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("blinkit", ignoreCase = true))
    }

    // ---- sender fallback / bank tagging ----

    @Test
    fun noMerchantFound_fallsBackToStrippedSender() {
        val body = "Rs 200.00 has been debited from your account."
        val p = SmsParser.parse(body, "VM-HDFCBK")
        assertNotNull(p)
        // VM- promo prefix stripped; HDFC tag not duplicated.
        assertEquals("HDFCBK", p!!.merchant)
    }

    @Test
    fun numericSender_fallsBackToBankDebit() {
        val body = "Rs 200.00 has been debited from your account."
        val p = SmsParser.parse(body, "567671")
        assertNotNull(p)
        assertEquals("Bank Debit", p!!.merchant)
    }

    @Test
    fun disputeHelplineNumber_neverBecomesMerchant() {
        val body = "Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 18002662 for dispute."
        val p = SmsParser.parse(body, "AD-ICICIB")
        assertNotNull(p)
        assertFalse("helpline leaked into merchant: ${p!!.merchant}", p.merchant.contains("18002662"))
    }

    @Test
    fun merchantNeverEmptyOrBlank() {
        val bodies = listOf(
            "Rs 200.00 has been debited from your account." to "VM-HDFCBK",
            "Rs 99.00 paid. Ref 123456." to "AD-AXISBK",
            "INR 10 debited. Avl Bal INR 5." to "JD-SBIBNK"
        )
        for ((body, sender) in bodies) {
            val p = SmsParser.parse(body, sender)
            assertNotNull("null for: $body", p)
            assertTrue("blank merchant for: $body", p!!.merchant.isNotBlank())
        }
    }

    // ---- abstention / AI-handoff gate ----

    @Test
    fun amountWithoutDebitWord_abstainsForAi() {
        val body = "Rs 1,200.00 at AMAZON. Avl Bal Rs 5,000.00."
        assertNull(SmsParser.parse(body, "VM-HDFCBK"))
        assertTrue(SmsParser.abstains(body))
    }

    @Test
    fun plainDebitWord_doesNotAbstain() {
        assertFalse(SmsParser.abstains("Rs 250.00 debited towards SWIGGY."))
    }

    @Test
    fun noAmount_doesNotAbstain() {
        assertFalse(SmsParser.abstains("Your account was debited. Call support."))
    }

    // ---- bank source extraction ----

    @Test
    fun extractBankSource_matrix() {
        assertEquals("HDFC · 1234", SmsParser.extractBankSource("Spent Rs 100 on HDFC Bank Card XX1234", "VM-HDFCBK"))
        assertEquals("ICICI", SmsParser.extractBankSource("Rs 100 spent", "AD-ICICIB"))
        assertEquals("SBI", SmsParser.extractBankSource("Rs 100 debited", "JD-SBIBNK"))
        assertEquals("Paytm", SmsParser.extractBankSource("Rs 50 paid via Paytm UPI", "VM-PAYTM"))
        assertNull(SmsParser.extractBankSource("Rs 50 paid at store", "DM-SWIGGY"))
    }

    // ---- category sanity ----

    @Test
    fun creditCardBillSettlement_isTransferNotSpend() {
        val body = "Rs 12,000 paid towards HDFC Bank credit card bill. Statement generated."
        // Contains "statement" -> skipped entirely (never counted as spend).
        assertNull(SmsParser.parse(body, "VM-HDFCBK"))
    }

    @Test
    fun transportAndHealth_categories() {
        val uber = SmsParser.parse("Rs 320.00 paid towards UBER on 12-Sep-26.", "VM-AXISBK")
        assertEquals("Transport", uber!!.category)
        val med = SmsParser.parse("Rs 450.00 spent at APOLLO PHARMACY on 12-Sep-26.", "AD-HDFCBK")
        assertEquals("Health", med!!.category)
    }
}
