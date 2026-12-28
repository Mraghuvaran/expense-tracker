package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Layer-2 tests for the additive, NOT-wired [SmsParser.txnType] keyword
 * classifier (blueprint-ported rule sets, re-verified against our corpus).
 *
 * `SmsParser.parse` behavior is frozen: [notWired_creditStillExcludedFromImport]
 * proves the type layer does not change debit-only import semantics.
 */
class TxnTypeTest {

    // ---- one representative SMS per type ----

    @Test
    fun debit_cases() {
        assertEquals(
            SmsParser.TxnType.DEBIT,
            SmsParser.txnType("Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26.")
        )
        assertEquals(
            SmsParser.TxnType.DEBIT,
            SmsParser.txnType("Rs 10,000 withdrawn from ATM MG ROAD on 05-Sep-26.")
        )
        assertEquals(
            SmsParser.TxnType.DEBIT,
            SmsParser.txnType("Payment of Rs 320.00 to blinkit@paytm successful. Txn ID T987654321.")
        )
    }

    @Test
    fun credit_cases() {
        assertEquals(
            SmsParser.TxnType.CREDIT,
            SmsParser.txnType("Rs 5,000 credited to your HDFC A/c XX1234.")
        )
        assertEquals(
            SmsParser.TxnType.CREDIT,
            SmsParser.txnType("Salary of Rs 50,000 credited to your account.")
        )
        assertEquals(
            SmsParser.TxnType.CREDIT,
            SmsParser.txnType("Rs 2,000 received from RAHUL.")
        )
    }

    @Test
    fun recharge_case() {
        assertEquals(
            SmsParser.TxnType.RECHARGE,
            SmsParser.txnType("Mobile recharged with Rs 239.00 on 12-Sep-26.")
        )
    }

    // ---- precedence edge cases ----

    @Test
    fun refund_cases_reversalBeatsCredit() {
        assertEquals(
            SmsParser.TxnType.REFUND,
            SmsParser.txnType("Rs 500 refund credited to your account on 12-Sep-26.")
        )
        // Edge 1: reversal language wins over "credited" — a refund is not income.
        assertEquals(
            SmsParser.TxnType.REFUND,
            SmsParser.txnType("Refund of Rs 500 credited to your HDFC A/c.")
        )
    }

    @Test
    fun promo_beatsDebit_onDiscountPurchase() {
        // Edge 2 (from the brief): body contains "purchase" but intent is promo.
        assertEquals(
            SmsParser.TxnType.PROMO,
            SmsParser.txnType("Rs 150 discount applied successfully on your purchase at DMART. Avl Bal Rs 9,000.")
        )
    }

    @Test
    fun cashbackReceived_isPromo_notCredit() {
        // Edge 3: "received" says CREDIT, "cashback" says PROMO. Decided: PROMO —
        // the import path already skips cashback bodies, and REFUND is reserved
        // for actual reversal language. Documented in txnType KDoc.
        assertEquals(
            SmsParser.TxnType.PROMO,
            SmsParser.txnType("Rs 200 cashback received on your PhonePe wallet.")
        )
    }

    @Test
    fun promo_congratulationsAndClaim_andRechargeNoun() {
        assertEquals(
            SmsParser.TxnType.PROMO,
            SmsParser.txnType(
                "Congratulations! You have won Rs 10,000 cashback on your ICICI Bank card. " +
                    "Claim now, limited period offer."
            )
        )
        // "recharge" (noun) is intentionally not a RECHARGE trigger: only the
        // past tense "recharged" is, so promo copy stays PROMO.
        assertEquals(
            SmsParser.TxnType.PROMO,
            SmsParser.txnType("Get 10% cashback on recharge of Rs 199 this weekend.")
        )
    }

    @Test
    fun unknown_cases() {
        assertEquals(
            SmsParser.TxnType.UNKNOWN,
            SmsParser.txnType("Your OTP is 482913. Do not share with anyone.")
        )
        assertEquals(
            SmsParser.TxnType.UNKNOWN,
            SmsParser.txnType("Rs 1,200.00 at AMAZON. Avl Bal Rs 5,000.00.")
        )
        assertEquals(
            SmsParser.TxnType.UNKNOWN,
            SmsParser.txnType("Dear customer, your statement is ready.")
        )
    }

    @Test
    fun notWired_creditStillExcludedFromImport() {
        // Product design: parse() is debit-only and this layer must not change it.
        val credit = "Rs 5,000 credited to your HDFC A/c XX1234."
        assertNull(SmsParser.parse(credit, "VM-HDFCBK"))
        assertEquals(SmsParser.TxnType.CREDIT, SmsParser.txnType(credit))
    }
}
