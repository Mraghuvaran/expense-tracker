package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Bank-source identification ([SmsBankSource]), replacing the ordered
 * `contains()` chain in `extractBankSource`.
 *
 * The chain had two defects this pins:
 *  - **unanchored substring matching** — `contains("YES")` matched "YESTERDAY";
 *  - **order dependence** — a new bank inserted above an existing one stole its
 *    matches, so the table could not be extended safely.
 */
class SmsBankSourceTest {

    private fun src(body: String, sender: String) = SmsParser.extractBankSource(body, sender)

    // ---- sender code is the primary signal ----

    @Test
    fun senderCode_resolvesWithoutTouchingBody() {
        assertEquals("HDFC", src("Rs 100 debited", "VM-HDFCBK"))
        assertEquals("ICICI", src("Rs 100 debited", "AD-ICICIB"))
        assertEquals("SBI", src("Rs 100 debited", "JD-SBIBNK"))
        assertEquals("Paytm", src("Rs 50 paid", "VM-PAYTM"))
    }

    @Test
    fun suffixedSenderCode_resolvesViaPrefix() {
        // Real senders carry a service suffix: "AX-ICICIT-S".
        assertEquals("ICICI", src("Rs 100 debited", "AX-ICICIT-S"))
        assertEquals("SBI", src("Rs 100 debited", "VM-SBIBNK-S"))
    }

    @Test
    fun unknownSender_doesNotInventABank() {
        assertNull(src("Rs 50 paid at store", "DM-SWIGGY"))
        assertNull(src("Rs 50 paid", "567671"))
        // "VM-UPI" is a generic UPI sender, not a bank.
        assertNull(src("Rs 75 paid successfully. UPI Ref 987654321098.", "VM-UPI"))
    }

    // ---- the anchoring fix ----

    @Test
    fun yesBankAlias_doesNotMatchYesterday() {
        // The old chain's contains("YES") matched this and tagged it Yes Bank.
        assertNull(
            "unanchored 'YES' matched a word containing it",
            src("Rs 100 debited for yesterday's order", "DM-STORE")
        )
    }

    @Test
    fun yesBankAlias_doesMatchYesBank() {
        assertEquals("Yes Bank", src("Rs 100 debited from YES BANK A/c XX1", "DM-STORE"))
    }

    @Test
    fun bodyAlias_requiresWordBoundary() {
        // "HDFC" must not match inside a longer token.
        assertNull(src("Rs 100 debited at XHDFCX store", "DM-STORE"))
        assertEquals("HDFC", src("Rs 100 debited at HDFC store", "DM-STORE"))
    }

    // ---- coverage added beyond the old 20-bank chain ----

    @Test
    fun newlyCoveredBanks_resolve() {
        assertEquals("Karnataka Bank", src("Rs 100 debited", "AD-KARB-S"))
        assertEquals("Bandhan", src("Rs 100 debited", "VM-BDBL"))
        assertEquals("AU Bank", src("Rs 100 debited", "VM-AUBL"))
        assertEquals("Karur Vysya", src("Rs 100 debited", "VM-KVBL"))
        assertEquals("J&K Bank", src("Rs 100 debited", "VM-JKB"))
        assertEquals("Bank of Maharashtra", src("Rs 100 debited", "VM-MAHB"))
        assertEquals("StanChart", src("Rs 100 debited", "VM-SCBL"))
        assertEquals("Airtel", src("Rs 100 debited", "VM-AIRTEL"))
    }

    // ---- existing behaviour preserved ----

    @Test
    fun cardDigitsStillAppended() {
        assertEquals("HDFC · 1234", src("Spent Rs 100 on HDFC Bank Card XX1234", "VM-HDFCBK"))
        assertEquals("Canara · 1234", src("Rs 500 debited from Canara Bank A/c XX1234", "AD-CANBNK"))
        assertEquals("Federal · 1234", src("Rs 500 debited from Federal Bank A/c XX1234", "AD-FEDBNK"))
        assertEquals("Union · 1234", src("Rs 500 debited from Union Bank A/c XX1234", "AD-UNIONB"))
    }

    @Test
    fun googlePay_resolvesFromSender() {
        assertEquals("GPay", src("Rs 150 paid via GooglePay UPI to SWIGGY", "VM-GPAY"))
    }

    @Test
    fun noBankFound_returnsNull() {
        assertNull(src("Rs 50 paid at store", "DM-SWIGGY"))
    }
}
