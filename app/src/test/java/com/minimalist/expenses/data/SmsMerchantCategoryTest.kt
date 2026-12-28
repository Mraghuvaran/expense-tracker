package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * The merchant -> category knowledge base ([SmsMerchantCategories]) and its
 * wiring into [SmsParser.guessCategory].
 *
 * The table is consulted LAST, only for bodies that would otherwise land in
 * "Other". These tests pin both halves of that contract: it must resolve the
 * merchants the keyword lists never covered (state electricity boards, DTH and
 * cable operators, fitness subscriptions), and it must never override a pinned
 * keyword match or a Transfers rule.
 */
class SmsMerchantCategoryTest {

    private fun cat(body: String, sender: String = "VM-HDFCBK"): String? =
        SmsParser.parse(body, sender)?.category

    // ---- new coverage: terms the keyword lists never had ----

    @Test
    fun stateElectricityBoard_resolvesToBillsNotOther() {
        assertEquals("Bills & Utilities", cat("Rs 500 debited towards DHBVN electricity"))
    }

    @Test
    fun multiWordBiller_matchesOnAWordWindow() {
        // Table key is "BSESDELHI" -- only a 2-word window can match it.
        assertEquals("Bills & Utilities", cat("Rs 700 debited towards BSES Delhi"))
    }

    @Test
    fun dthAndCableOperators_resolve() {
        assertEquals("Bills & Utilities", cat("Rs 300 debited towards TATASKY"))
        assertEquals("Bills & Utilities", cat("Rs 450 debited towards HATHWAY"))
    }

    @Test
    fun fitnessSubscription_resolves() {
        assertEquals("Bills & Utilities", cat("Rs 1,200 debited towards CULTFIT MEMBERSHIP"))
    }

    @Test
    fun jewellery_resolvesToShopping() {
        assertEquals("Shopping", cat("Rs 4,000 debited towards JEWELLERY"))
    }

    // ---- the guard: table must not override existing behaviour ----

    @Test
    fun pinnedKeyword_stillWins() {
        // "swiggy" is a keyword match; the table must not be consulted at all.
        assertEquals("Food & Drink", cat("Rs 500 debited from HDFC A/c XX1234 towards SWIGGY"))
    }

    @Test
    fun transfersRule_stillWinsOverTable() {
        // Credit-card wording short-circuits to Transfers before the table.
        assertEquals("Transfers", cat("Rs 8,500 paid for HDFC credit card ending 1234"))
    }

    @Test
    fun unknownMerchant_stillOther() {
        assertEquals("Other", cat("Rs 100 debited at ZYQWV RANDOM STORE"))
    }

    // ---- the table itself ----

    @Test
    fun lookup_isNullForUnmatchedText() {
        assertNull(SmsMerchantCategories.lookup("nothing here matches at all"))
    }

    @Test
    fun lookup_triesLongerWindowsFirst() {
        // "BSES" alone is too short to be a key (4 chars < 5), so only the
        // two-word form resolves -- proof the window logic, not a single token.
        assertNull(SmsMerchantCategories.lookup("BSES"))
        assertEquals("Bills & Utilities", SmsMerchantCategories.lookup("BSES Delhi"))
    }

    @Test
    fun table_hasNoJunkKeys() {
        val digits = Regex("\\d{4,}")
        for (k in SmsMerchantCategories.table.keys) {
            assertTrue("key shorter than 5: $k", k.length >= 5)
            assertFalse("key carries a number run: $k", digits.containsMatchIn(k))
            assertTrue("key has no word: $k", Regex("[A-Z]{4,}").containsMatchIn(k))
        }
    }

    @Test
    fun table_onlyEmitsCanonicalCategories() {
        val allowed = setOf(
            "Food & Drink", "Groceries", "Transport", "Shopping",
            "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other"
        )
        for ((k, v) in SmsMerchantCategories.table) {
            assertTrue("off-taxonomy value for $k: $v", v in allowed)
        }
    }
}
