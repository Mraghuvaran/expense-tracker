package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * Layer-1 tests for the additive known-app fingerprint table
 * ([SmsParser.detectApp] / [SmsParser.detectAppFingerprint]) and its surgical
 * merchant-fallback wiring inside `buildParsed`.
 *
 * The frozen merchant corpus (SmsParserTest / ResyncAiTest / PromoGateTest) is
 * re-pinned here from the new layer's perspective: real `extractMerchant`
 * results must never be overridden, weak fallbacks may upgrade, and unknown
 * bodies must behave exactly as before.
 */
class AppFingerprintTest {

    // ---- detectApp: canonical names ----

    @Test
    fun foodAndGroceryApps_returnCanonicalNames() {
        assertEquals("Swiggy", SmsParser.detectApp("Rs 250 debited towards SWIGGY on 12-Sep-26"))
        assertEquals("Zomato", SmsParser.detectApp("Order from Zomato"))
        assertEquals("Blinkit", SmsParser.detectApp("Rs 99 paid to BLINKIT"))
        assertEquals("Zepto", SmsParser.detectApp("Zepto order prepaid"))
        assertEquals("Instamart", SmsParser.detectApp("Swiggy Instamart order"))
    }

    @Test
    fun transportApps_returnCanonicalNames() {
        assertEquals("Uber", SmsParser.detectApp("Rs 320 debited towards UBER"))
        assertEquals("Ola", SmsParser.detectApp("Rs 180 paid to OLA"))
        assertEquals("Rapido", SmsParser.detectApp("Rapido ride fare"))
        assertEquals("IRCTC", SmsParser.detectApp("IRCTC ticket booking"))
        assertEquals("FASTag", SmsParser.detectApp("FASTag toll debit"))
        assertEquals("BluSmart", SmsParser.detectApp("BluSmart cab"))
    }

    @Test
    fun shoppingAndBillApps_returnCanonicalNames() {
        assertEquals("Amazon", SmsParser.detectApp("Amazon order"))
        assertEquals("Flipkart", SmsParser.detectApp("Flipkart Big Billion purchase"))
        assertEquals("Myntra", SmsParser.detectApp("Myntra order"))
        assertEquals("Ajio", SmsParser.detectApp("Ajio sale purchase"))
        assertEquals("Jio", SmsParser.detectApp("Jio postpaid bill"))
        assertEquals("Airtel", SmsParser.detectApp("Airtel prepaid recharge"))
        assertEquals("Vi", SmsParser.detectApp("Vi postpaid bill"))
        assertEquals("DTH", SmsParser.detectApp("DTH recharge"))
        assertEquals("Netflix", SmsParser.detectApp("Netflix subscription"))
        assertEquals("Spotify", SmsParser.detectApp("Spotify premium"))
        assertEquals("Hotstar", SmsParser.detectApp("Hotstar subscription"))
    }

    @Test
    fun instamartBeatsSwiggy_andPrimeBeatsAmazon() {
        // Table order = precedence: the more specific brand wins.
        assertEquals("Instamart", SmsParser.detectApp("Swiggy Instamart"))
        assertEquals("Prime Video", SmsParser.detectApp("AMAZON PRIME subscription"))
        assertEquals("Prime Video", SmsParser.detectApp("Prime Video monthly"))
        assertEquals("Amazon", SmsParser.detectApp("Amazon marketplace order"))
    }

    @Test
    fun noFingerprintBodies_returnNull() {
        assertNull(SmsParser.detectApp("Rs 200.00 debited from your account."))
        // Whole-token matching: "vi" inside VILAS and "ola" inside OLANDIA must
        // not fire the Vi / Ola fingerprints.
        assertNull(SmsParser.detectApp("Rs 100 debited at VILAS STORES"))
        assertNull(SmsParser.detectApp("Rs 100 debited at OLANDIA CAFE"))
        // PhonePe/Paytm/GPay are named by the existing VPA/extractBankSource
        // path; the app layer must not second-guess them.
        assertNull(SmsParser.detectApp("Rs 200 debited via PhonePe UPI"))
        assertNull(SmsParser.detectApp("Rs 50 paid using Paytm"))
        assertNull(SmsParser.detectApp("Rs 50 paid using GPay"))
    }

    @Test
    fun categoryHints_areExposedForFutureCategoryPass() {
        assertEquals("Groceries", SmsParser.detectAppFingerprint("Instamart")!!.categoryHint)
        assertEquals("Food & Drink", SmsParser.detectAppFingerprint("Swiggy")!!.categoryHint)
        assertEquals("Transport", SmsParser.detectAppFingerprint("FASTag")!!.categoryHint)
        assertEquals("Shopping", SmsParser.detectAppFingerprint("Myntra")!!.categoryHint)
        assertEquals("Bills & Utilities", SmsParser.detectAppFingerprint("Netflix")!!.categoryHint)
    }

    // ---- wiring: weak fallbacks upgrade, real names never move ----

    @Test
    fun weakFallbacks_upgradeToCanonicalAppName() {
        // Numeric sender: pre-layer output was "Bank Debit".
        val senderFallback = SmsParser.parse(
            "Rs 200.00 debited from your account for Swiggy order.", "567671"
        )
        assertNotNull(senderFallback)
        assertEquals("Swiggy", senderFallback!!.merchant)
        assertEquals("Food & Drink", senderFallback.category)

        // UPI-ref fallback: pre-layer output was "UPI 9098".
        val upiFallback = SmsParser.parse(
            "Rs 99.00 paid successfully for Blinkit order. UPI Ref 123456789098.", "VM-UPI"
        )
        assertNotNull(upiFallback)
        assertEquals("Blinkit", upiFallback!!.merchant)
        assertEquals("Groceries", upiFallback.category)
    }

    @Test
    fun realMerchant_neverOverriddenByAppLayer() {
        val body = "Rs 500.00 debited from HDFC Bank A/c XX1234 towards SHARMA STORES " +
            "on 12-Sep-26. Swiggy order."
        val p = SmsParser.parse(body, "VM-HDFCBK")
        assertNotNull(p)
        assertTrue("was: ${p!!.merchant}", p.merchant.contains("SHARMA STORES"))
        assertFalse("app layer leaked over a real merchant: ${p.merchant}", p.merchant.contains("Swiggy"))
    }

    @Test
    fun frozenCorpus_merchantContractsStillHold() {
        // The exact bodies/contracts from SmsParserTest, ResyncAiTest and
        // PromoGateTest that the app layer could have shifted.
        assertEquals(
            "SWIGGY · HDFC · 1234",
            SmsParser.parse(
                "Rs 250.00 debited from HDFC Bank A/c XX1234 towards SWIGGY on 12-Sep-26. " +
                    "UPI Ref 123456789012. Avl Bal Rs 5000.00",
                "VM-HDFCBK"
            )!!.merchant
        )
        assertEquals(
            "HDFCBK",
            SmsParser.parse("Rs 200.00 has been debited from your account.", "VM-HDFCBK")!!.merchant
        )
        assertEquals(
            "Bank Debit",
            SmsParser.parse("Rs 200.00 has been debited from your account.", "567671")!!.merchant
        )
        // Real VPA prefix stays lowercase, un-canonicalized: "blinkit · Paytm".
        assertEquals(
            "blinkit · Paytm",
            SmsParser.parse(
                "Payment of Rs 320.00 to blinkit@paytm successful. Txn ID T987654321.", "VM-PAYTM"
            )!!.merchant
        )
        // Weak UPI-ref fallback with no app fingerprint behaves as before.
        assertEquals(
            "UPI 1098",
            SmsParser.parse("Rs 75 paid successfully. UPI Ref 987654321098.", "VM-UPI")!!.merchant
        )
    }
}
