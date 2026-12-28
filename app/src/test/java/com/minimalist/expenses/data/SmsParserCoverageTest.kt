package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Regression coverage for the parser-hardening pass (synthetic eval 11/30 ->
 * 30/30). One method per newly covered shape family; every SMS string below
 * SKIPPED or mis-filed before the fix (see SyntheticEvalTest baseline).
 *
 * Invariants pinned elsewhere still hold: AI verdict stays decision-only
 * (amount/merchant always from [SmsParser.buildParsed]), Transfers stays out
 * of every spend sum (DAO `category != 'Transfers'`), canonical 9+4 taxonomy,
 * backup v1 and the JNI `LlamaBridge` name untouched.
 */
class SmsParserCoverageTest {

    // ---- A: transfer-verb debits (NEFT/IMPS/UPI verbs) ----

    @Test
    fun transferVerbs_impsNeftSentDeductedDebitOf_parse() {
        val imps = SmsParser.parse(
            "Rs 5,000 transferred to RAHUL SHARMA via IMPS on 12-Sep-26. Ref 123456789012.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped (no debit verb): $imps", imps)
        assertEquals(500000L, imps!!.amountMinor)

        val neft = SmsParser.parse(
            "INR 10,000 transferred via NEFT to JOHN DOE on 12-Sep-26. Txn 987654321098.",
            "AD-ICICIB"
        )
        assertNotNull("previously skipped: $neft", neft)
        assertEquals(1000000L, neft!!.amountMinor)

        val sent = SmsParser.parse(
            "Rs 2,500 sent to 9810012345 via UPI on 12-Sep-26.",
            "VM-PAYTM"
        )
        assertNotNull("previously skipped: $sent", sent)
        assertEquals(250000L, sent!!.amountMinor)
        assertEquals("Transfers", sent.category)

        val deducted = SmsParser.parse(
            "Rs 1,200 deducted from your HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped: $deducted", deducted)
        assertEquals(120000L, deducted!!.amountMinor)
        assertEquals("Food & Drink", deducted.category)

        val debitOf = SmsParser.parse(
            "Debit of Rs 750 from A/c XX5678 at DMART on 12-Sep-26.",
            "JD-SBIBNK"
        )
        assertNotNull("previously skipped: $debitOf", debitOf)
        assertEquals(75000L, debitOf!!.amountMinor)
        assertEquals("Groceries", debitOf.category)
    }

    @Test
    fun autoDebited_subscription_isBillsNotTransport() {
        // Previously parsed but mis-filed as Transport: bare "auto" matched
        // "auto-debited".
        val p = SmsParser.parse(
            "Rs 999 auto-debited towards NETFLIX subscription on 12-Sep-26.",
            "AD-HDFCBK"
        )
        assertNotNull(p)
        assertEquals(99900L, p!!.amountMinor)
        assertEquals("Bills & Utilities", p.category)
    }

    // ---- B: amount punctuation (Rs: / Rs- / INR.) ----

    @Test
    fun amountSeparators_colonDashAndInrDot_parse() {
        val colon = SmsParser.parse(
            "Rs:5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped: $colon", colon)
        assertEquals(500000L, colon!!.amountMinor)

        val dash = SmsParser.parse(
            "Rs-5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped: $dash", dash)
        assertEquals(500000L, dash!!.amountMinor)

        val inrDot = SmsParser.parse(
            "INR.5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped: $inrDot", inrDot)
        assertEquals(500000L, inrDot!!.amountMinor)
    }

    // ---- C: masked account digits (multi-star + "ending") ----

    @Test
    fun maskedAccountDigits_multiStarAndEnding_capturedInBankTag() {
        val stars = SmsParser.parse(
            "Rs 500.00 debited from HDFC A/c *****1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(stars)
        assertEquals("HDFC · 1234", stars!!.bank)
        assertTrue(stars.merchant.contains("1234"))

        val ending = SmsParser.parse(
            "Rs 500.00 debited from HDFC Card ending 1234 towards SWIGGY on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(ending)
        assertEquals("HDFC · 1234", ending!!.bank)
    }

    // ---- D: dotted-VPA with digits + masked mobile -> Transfers ----

    @Test
    fun dottedVpaWithDigits_isTransfer() {
        // Previously parsed as Other: the legacy dotted rule only covered
        // letters-dot-letters.
        val p = SmsParser.parse(
            "Rs 300.00 paid to rahul.123@upi via UPI on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals("Transfers", p!!.category)
    }

    @Test
    fun maskedMobileMerchant_isTransfer() {
        // Previously parsed as Other.
        val p = SmsParser.parse(
            "Rs 500.00 paid to 98XXXXXX10 via UPI on 12-Sep-26.",
            "VM-PAYTM"
        )
        assertNotNull(p)
        assertEquals("Transfers", p!!.category)
    }

    @Test
    fun bareTenDigitUpiNumber_isTransferNotSenderFallback() {
        // Previously skipped, then fell back to the sender name once verbs
        // were widened; the dispute-gated 6b step keeps the number.
        val p = SmsParser.parse(
            "Rs 2,500 sent to 9810012345 via UPI on 12-Sep-26.",
            "VM-PAYTM"
        )
        assertNotNull(p)
        assertTrue("was: ${p!!.merchant}", p.merchant.contains("9810012345"))
        assertEquals("Transfers", p.category)
    }

    // ---- E: credit-card payment without the word "bill" ----

    @Test
    fun creditCardEndingWithoutBillWord_isTransfer() {
        // Previously parsed as Other.
        val p = SmsParser.parse(
            "Rs 8,500 paid for HDFC credit card ending 1234 on 12-Sep-26.",
            "VM-HDFCBK"
        )
        assertNotNull(p)
        assertEquals(850000L, p!!.amountMinor)
        assertEquals("Transfers", p.category)
    }

    // ---- F: balance-line debits must import ----

    @Test
    fun balanceLineDebits_parseOnFirstAmount() {
        // Previously skipped outright ("balance" was a parse-time skip word).
        val avail = SmsParser.parse(
            "Rs 500 debited from HDFC A/c XX1234. Available balance Rs 10,000.",
            "VM-HDFCBK"
        )
        assertNotNull("previously skipped: $avail", avail)
        assertEquals(50000L, avail!!.amountMinor)

        val total = SmsParser.parse(
            "Rs 500 debited from SBI A/c XX5678. Total balance Rs 8,000.",
            "JD-SBIBNK"
        )
        assertNotNull("previously skipped: $total", total)
        assertEquals(50000L, total!!.amountMinor)
    }

    // ---- G: wallet + IMPS merchant shapes ----

    @Test
    fun impsTransferToStore_parsesWithMerchant() {
        // Previously skipped (verb).
        val p = SmsParser.parse(
            "INR 7,500 transferred via IMPS to KIRANA STORE on 12-Sep-26. RRN 123456789012.",
            "AD-KOTAKB"
        )
        assertNotNull("previously skipped: $p", p)
        assertEquals(750000L, p!!.amountMinor)
        assertTrue("was: ${p.merchant}", p.merchant.contains("KIRANA STORE", ignoreCase = true))
    }

    // ---- H: bank-source coverage ----

    @Test
    fun additionalBankSources_tagged() {
        val canara = SmsParser.parse(
            "Rs 500 debited from Canara Bank A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "AD-CANBNK"
        )
        assertNotNull(canara)
        assertEquals("Canara · 1234", canara!!.bank)

        val federal = SmsParser.parse(
            "Rs 500 debited from Federal Bank A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "AD-FEDBNK"
        )
        assertNotNull(federal)
        assertEquals("Federal · 1234", federal!!.bank)

        val union = SmsParser.parse(
            "Rs 500 debited from Union Bank A/c XX1234 towards SWIGGY on 12-Sep-26.",
            "AD-UNIONB"
        )
        assertNotNull(union)
        assertEquals("Union · 1234", union!!.bank)

        val gpay = SmsParser.parse(
            "Rs 150 paid via GooglePay UPI to SWIGGY on 12-Sep-26.",
            "VM-GPAY"
        )
        assertNotNull(gpay)
        assertEquals("GPay", gpay!!.bank)
    }

    // ---- Guard: no over-correction ----

    @Test
    fun balanceEnquiryAndDisputeNumbers_stillNeverImport() {
        // Pure balance enquiry: still null and still NOT AI-eligible.
        val enquiry = "Your balance is Rs 10,000 as on 12-Sep-26."
        assertNull(SmsParser.parse(enquiry, "VM-HDFCBK"))
        assertFalse(SmsParser.abstains(enquiry))

        // 10-digit helpline after a dispute marker never becomes the merchant.
        val p = SmsParser.parse(
            "Rs 1,999.00 spent using ICICI Bank Card XX1000 on 16-Sep-26 on WAKEFITCO. Call 9215676766 for dispute.",
            "AD-ICICIB"
        )
        assertNotNull(p)
        assertFalse("helpline leaked: ${p!!.merchant}", p.merchant.contains("9215676766"))
        assertTrue("was: ${p.merchant}", p.merchant.contains("WAKEFITCO", ignoreCase = true))
    }
}
