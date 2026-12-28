package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * TEMPORARY synthetic eval (broad Indian bank SMS coverage).
 * Loops per family, reports X/Y. Asserts post-fix expectations so the
 * baseline run fails with the skip/fail counts and the fixed run passes.
 */
class SyntheticEvalTest {

    data class Case(
        val family: String,
        val body: String,
        val sender: String,
        val expectParse: Boolean,
        val expectCategory: String? = null,
        val expectBankContains: String? = null,
    )

    private fun corpus(): List<Case> = listOf(
        // A: transfer-verb debits (NEFT/IMPS/UPI verbs beyond debited/spent/paid)
        Case("A-transfer-verbs", "Rs 5,000 transferred to RAHUL SHARMA via IMPS on 12-Sep-26. Ref 123456789012.", "VM-HDFCBK", true),
        Case("A-transfer-verbs", "INR 10,000 transferred via NEFT to JOHN DOE on 12-Sep-26. Txn 987654321098.", "AD-ICICIB", true),
        Case("A-transfer-verbs", "Rs 2,500 sent to 9810012345 via UPI on 12-Sep-26.", "VM-PAYTM", true, "Transfers"),
        Case("A-transfer-verbs", "Rs 1,200 deducted from your HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true, "Food & Drink"),
        Case("A-transfer-verbs", "Debit of Rs 750 from A/c XX5678 at DMART on 12-Sep-26.", "JD-SBIBNK", true, "Groceries"),
        Case("A-transfer-verbs", "Rs 999 auto-debited towards NETFLIX subscription on 12-Sep-26.", "AD-HDFCBK", true, "Bills & Utilities"),

        // B: amount punctuation variants
        Case("B-amount-style", "Rs:5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true, "Food & Drink"),
        Case("B-amount-style", "Rs-5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true),
        Case("B-amount-style", "INR.5,000 debited from HDFC A/c XX1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true),
        Case("B-amount-style", "Rs 1,00,000.00 debited towards AMAZON on 12-Sep-26.", "VM-HDFCBK", true),

        // C: masked account / ending-phrase bank tags
        Case("C-acct-mask", "Rs 500.00 debited from HDFC A/c *****1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true, "Food & Drink", "HDFC"),
        Case("C-acct-mask", "Rs 500.00 debited from HDFC Card ending 1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true, null, "HDFC"),
        Case("C-acct-mask", "Rs 500.00 debited from HDFC A/c ***1234 towards SWIGGY on 12-Sep-26.", "VM-HDFCBK", true, null, "HDFC"),

        // D: dotted-VPA + masked-mobile categorization (parse + Transfers)
        Case("D-vpa-transfer", "Rs 300.00 paid to rahul.sharma@okhdfc via UPI on 12-Sep-26.", "VM-HDFCBK", true, "Transfers"),
        Case("D-vpa-transfer", "Rs 300.00 paid to rahul.123@upi via UPI on 12-Sep-26.", "VM-HDFCBK", true, "Transfers"),
        Case("D-vpa-transfer", "Rs 500.00 paid to 98XXXXXX10 via UPI on 12-Sep-26.", "VM-PAYTM", true, "Transfers"),

        // E: credit-card bill without the word bill
        Case("E-cc-bill", "Rs 8,500 paid for HDFC credit card ending 1234 on 12-Sep-26.", "VM-HDFCBK", true, "Transfers"),
        Case("E-cc-bill", "Rs 12,000 paid towards HDFC Bank credit card bill on 12-Sep-26.", "VM-HDFCBK", true, "Transfers"),

        // F: balance-word debits (must not skip genuine debits)
        Case("F-balance-word", "Rs 500 debited from HDFC A/c XX1234. Available balance Rs 10,000.", "VM-HDFCBK", true),
        Case("F-balance-word", "Rs 500 debited from SBI A/c XX5678. Total balance Rs 8,000.", "JD-SBIBNK", true),

        // G: wallet + IMPS/NEFT merchant shapes
        Case("G-wallet-neft", "Rs 200 spent from Paytm wallet at DMART on 12-Sep-26.", "VM-PAYTM", true, "Groceries"),
        Case("G-wallet-neft", "INR 7,500 transferred via IMPS to KIRANA STORE on 12-Sep-26. RRN 123456789012.", "AD-KOTAKB", true),

        // H: bank-source coverage (parse + bank tag)
        Case("H-bank-source", "Rs 500 debited from Canara Bank A/c XX1234 towards SWIGGY on 12-Sep-26.", "AD-CANBNK", true, null, "Canara"),
        Case("H-bank-source", "Rs 500 debited from Federal Bank A/c XX1234 towards SWIGGY on 12-Sep-26.", "AD-FEDBNK", true, null, "Federal"),
        Case("H-bank-source", "Rs 500 debited from Union Bank A/c XX1234 towards SWIGGY on 12-Sep-26.", "AD-UNIONB", true, null, "Union"),
        Case("H-bank-source", "Rs 150 paid via GooglePay UPI to SWIGGY on 12-Sep-26.", "VM-GPAY", true, null, "GPay"),

        // I: should-skip controls (credits/OTP/promos stay null)
        Case("I-should-skip", "Rs 5,000 credited to your HDFC A/c XX1234.", "VM-HDFCBK", false),
        Case("I-should-skip", "Your HDFC Bank OTP is 482913. Do not share.", "VM-HDFCBK", false),
        Case("I-should-skip", "Flat Rs 500 off on HDFC Bank credit cards at AMAZON. Use code HDFC500. T&C apply.", "VM-HDFCBK", false),
        Case("I-should-skip", "Rs 200 cashback received on your PhonePe wallet.", "AD-PHONEP", false),
    )

    @Test
    fun syntheticEval_reportsPerFamily() {
        val byFamily = corpus().groupBy { it.family }
        val lines = ArrayList<String>()
        var totalPass = 0
        var total = 0
        for ((fam, cases) in byFamily.entries.sortedBy { it.key }) {
            var pass = 0
            for (c in cases) {
                total++
                val p = try { SmsParser.parse(c.body, c.sender) } catch (_: Exception) { null }
                val okParse = (p != null) == c.expectParse
                val okCat = c.expectCategory == null || p?.category == c.expectCategory
                val okBank = c.expectBankContains == null || (p?.bank?.contains(c.expectBankContains, ignoreCase = true) == true)
                if (okParse && okCat && okBank) { pass++; totalPass++ }
                else {
                    lines.add("FAIL $fam | sender=${c.sender} | body=${c.body} | parsed=$p | expectParse=${c.expectParse} expectCat=${c.expectCategory} expectBank=${c.expectBankContains}")
                }
            }
            lines.add("$fam: $pass/${cases.size}")
        }
        // Per-family summary first, then individual failures.
        val summary = byFamily.entries.sortedBy { it.key }.map { (fam, cases) ->
            var pass = 0
            for (c in cases) {
                val p = try { SmsParser.parse(c.body, c.sender) } catch (_: Exception) { null }
                val okParse = (p != null) == c.expectParse
                val okCat = c.expectCategory == null || p?.category == c.expectCategory
                val okBank = c.expectBankContains == null || (p?.bank?.contains(c.expectBankContains, ignoreCase = true) == true)
                if (okParse && okCat && okBank) pass++
            }
            "$fam $pass/${cases.size}"
        }.joinToString(" | ")
        val detail = lines.filter { it.startsWith("FAIL") }.joinToString("\n")
        assertEquals("EVAL $totalPass/$total | $summary\n$detail", total, totalPass)
    }
}
