package com.minimalist.expenses.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassificationValidatorTest {

    @Test
    fun templateWithKnownMerchantScoresHigh() {
        val parsed = ParsedSms(45000L, "Swiggy · HDFC · 1234", "Food & Drink", "HDFC · 1234")
        val res = ClassificationValidator.validate(
            parsed = parsed,
            body = "Rs 450 debited from HDFC A/c XX1234 towards SWIGGY on 12-Jan-26.",
            sender = "VM-HDFCBK",
            timestamp = 1_700_000_000_000L,
            matchSource = "template"
        )
        assertEquals(ConfidenceTier.HIGH, res.tier)
        assertTrue(res.confidence >= 0.85f)
        assertTrue(res.flags.isEmpty())
        assertTrue(res.needsReview)
    }

    @Test
    fun userRuleStaysAutoReviewedUnlessSevereAnomaly() {
        val parsed = ParsedSms(15000L, "Morning Chai", "Food & Drink", "HDFC")
        val res = ClassificationValidator.validate(
            parsed = parsed,
            body = "Rs 150 paid to chaiwala",
            sender = "HDFCBK",
            timestamp = 1_700_000_000_000L,
            matchSource = "keyword",
            isUserRule = true
        )
        assertEquals("user_rule", res.source)
        assertFalse(res.needsReview)
        assertEquals(ConfidenceTier.HIGH, res.tier)
    }

    @Test
    fun detectsHighAmountGenericMerchantAndDuplicate() {
        val now = 1_700_000_000_000L
        val prior = Transaction(
            id = 1,
            amountMinor = 15_000_000L,
            isIncome = false,
            category = "Other",
            note = "UPI 1234 · Auto-imported via SMS",
            timestamp = now - 30 * 60_000L,
            smsSender = "HDFCBK"
        )
        val parsed = ParsedSms(15_000_000L, "UPI 1234", "Other", null)
        val res = ClassificationValidator.validate(
            parsed = parsed,
            body = "Rs 1,50,000 debited ref 123456789012",
            sender = "HDFCBK",
            timestamp = now,
            matchSource = "other",
            recentTransactions = listOf(prior)
        )
        assertTrue(ValidationFlag.GENERIC_MERCHANT in res.flags)
        assertTrue(ValidationFlag.CATEGORY_OTHER in res.flags)
        assertTrue(ValidationFlag.AMOUNT_HIGH in res.flags)
        assertTrue(ValidationFlag.DUPLICATE_SUSPECT in res.flags)
        assertEquals(ConfidenceTier.FLAGGED, res.tier)
    }

    @Test
    fun llmSignalUpgradesOtherAndFlagsDisagreement() {
        val otherParsed = ParsedSms(32000L, "ZOMATO BLR", "Other", "HDFC")
        val upgraded = ClassificationValidator.validate(
            parsed = otherParsed,
            body = "Rs 320 paid to ZOMATO BLR",
            sender = "HDFCBK",
            timestamp = 1_700_000_000_000L,
            matchSource = "other",
            llmSignal = LlmValidationSignal("DEBIT", true, "Food & Drink", true, true, "HIGH")
        )
        assertEquals("Food & Drink", upgraded.finalCategory)
        assertEquals("llm", upgraded.source)
        assertFalse(ValidationFlag.CATEGORY_OTHER in upgraded.flags)

        val badAmt = ClassificationValidator.validate(
            parsed = ParsedSms(900000L, "Swiggy", "Food & Drink", "HDFC"),
            body = "Avl Bal Rs 9,000. Rs 300 debited at Swiggy.",
            sender = "HDFCBK",
            timestamp = 1_700_000_000_000L,
            matchSource = "keyword",
            llmSignal = LlmValidationSignal("DEBIT", true, "Food & Drink", false, true, "HIGH")
        )
        assertTrue(ValidationFlag.AMOUNT_INVALID in badAmt.flags)
        assertEquals(ConfidenceTier.FLAGGED, badAmt.tier)
    }

    @Test
    fun redactSmsMasksSensitiveDigitsAndVpa() {
        val raw = "Your OTP is 482910. Rs 1,250 debited from A/c XX4521 to rahul.sharma@okhdfc Ref 123456789012."
        val safe = ClassificationValidator.redactSmsForDisplay(raw)
        assertFalse(safe.contains("482910"))
        assertFalse(safe.contains("4521"))
        assertFalse(safe.contains("1234567890"))
        assertFalse(safe.contains("rahul.sharma@okhdfc"))
    }

    @Test
    fun validationMetricsComputesPrecisionRecallF1AndConfusions() {
        val fb = listOf(
            ClassificationFeedback(1, 1, "Food & Drink", "Food & Drink", "template", 0.92f, false, "HDFCBK", 1L),
            ClassificationFeedback(2, 2, "Other", "Food & Drink", "other", 0.40f, true, "HDFCBK", 2L),
            ClassificationFeedback(3, 3, "Transport", "Transport", "kb", 0.84f, false, "ICICIB", 3L),
            ClassificationFeedback(4, 4, "Other", "Groceries", "other", 0.40f, true, "SBIBNK", 4L)
        )
        val txs = listOf(
            Transaction(id = 1, amountMinor = 25000, isIncome = false, category = "Food & Drink", note = "Swiggy · Auto-imported via SMS", timestamp = 1L, autoTagged = true, reviewed = true, smsBody = "Rs 250 debited ref 987654321012", smsSender = "HDFCBK"),
            Transaction(id = 5, amountMinor = 90000, isIncome = false, category = "Other", note = "UPI 1111 · Auto-imported via SMS", timestamp = 5L, autoTagged = true, reviewed = false, classificationConfidence = 0.35f, validationFlags = "GENERIC_MERCHANT,AMOUNT_INVALID")
        )
        val report = ValidationMetrics.compute(fb, txs)
        assertEquals(4, report.totalFeedback)
        assertEquals(2, report.confirmedCount)
        assertEquals(2, report.correctedCount)
        assertEquals(50, report.accuracyPct)
        assertEquals(1, report.pendingReviewCount)
        assertEquals(1, report.flaggedCount)
        assertEquals(2, report.confusionPairs.size)

        val jsonl = ValidationMetrics.exportScrubbedJsonl(txs, fb)
        assertTrue(jsonl.contains("Food & Drink"))
        assertFalse(jsonl.contains("987654321012"))
    }
}
