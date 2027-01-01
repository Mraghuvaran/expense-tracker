package com.minimalist.expenses.data

import kotlin.math.abs

/**
 * Deterministic validation flags emitted for every auto-imported transaction.
 * Stored comma-separated in `Transaction.validationFlags` (DB v6).
 */
enum class ValidationFlag(val label: String, val severity: Int) {
    GENERIC_MERCHANT("Generic merchant", 2),
    CATEGORY_OTHER("Uncategorised", 1),
    AMOUNT_HIGH("Unusually high", 3),
    AMOUNT_MICRO("Tiny test ping", 1),
    DUPLICATE_SUSPECT("Possible duplicate", 3),
    TXN_TYPE_CONFLICT("Type conflict", 3),
    CATEGORY_CONFLICT("Category conflict", 2),
    LLM_DISAGREES_SPEND("AI doubts spend", 3),
    AMOUNT_INVALID("AI flagged amount", 3),
    MISSING_BODY("No source SMS", 1);

    companion object {
        fun parseAll(raw: String): List<ValidationFlag> {
            if (raw.isBlank()) return emptyList()
            return raw.split(",")
                .mapNotNull { token -> entries.firstOrNull { it.name == token.trim() } }
                .distinct()
        }

        fun encode(flags: List<ValidationFlag>): String =
            flags.distinct().joinToString(",") { it.name }
    }
}

/** Priority tier used to sort ReviewScreen and gate bulk confirmation. */
enum class ConfidenceTier(val label: String) {
    HIGH("HIGH"),
    CHECK("CHECK"),
    FLAGGED("FLAGGED")
}

/**
 * Structured verdict from the on-device small LLM (Phase 3 GBNF schema).
 * Never carries an amount or merchant name — strictly enum/boolean signals.
 */
data class LlmValidationSignal(
    val txnType: String,
    val isSpend: Boolean,
    val category: String,
    val amountValid: Boolean,
    val merchantCleanOk: Boolean,
    val confidence: String // HIGH | MEDIUM | LOW
) {
    fun confidenceScore(): Float = when (confidence.uppercase()) {
        "HIGH" -> 0.88f
        "MEDIUM" -> 0.68f
        else -> 0.45f
    }
}

/** Result of validating a parsed transaction before persistence. */
data class ValidationResult(
    val finalCategory: String,
    val source: String,
    val confidence: Float,
    val validationScore: Float,
    val txnType: String,
    val flags: List<ValidationFlag>,
    val tier: ConfidenceTier,
    val needsReview: Boolean
) {
    val encodedFlags: String get() = ValidationFlag.encode(flags)
}

/**
 * Pure JVM classification & validation engine.
 *
 * Scores every parsed SMS from deterministic provenance signals, checks
 * amount/merchant/type/duplicate anomalies, optionally reconciles a structured
 * LLM signal (never letting the LLM supply amounts or merchant names), and
 * computes a calibrated review priority tier.
 */
object ClassificationValidator {

    private val BARE_SENDER_CODE = Regex("^[A-Z]{4,10}$")
    private val UPI_REF_FALLBACK = Regex("^UPI \\d{4}$")
    private val BARE_MOBILE = Regex("^\\d{10}$")
    private const val HARD_HIGH_MINOR = 10_000_000L // ₹1,00,000
    private const val MICRO_AMOUNT_MINOR = 1_000L   // ₹10
    private const val DUP_WINDOW_MS = 2L * 3600_000L // 2 hours

    private val VALID_EXPENSE_CATS: Set<String> = Categories.EXPENSE.toSet()

    fun isGenericMerchant(merchant: String): Boolean {
        val m = merchant.substringBefore(" ·").trim()
        return m.isEmpty() ||
            m.equals("Bank Debit", ignoreCase = true) ||
            BARE_SENDER_CODE.matches(m) ||
            UPI_REF_FALLBACK.matches(m) ||
            BARE_MOBILE.matches(m)
    }

    /** Computes median spend in paise from non-transfer expenses; 0 if insufficient data. */
    fun medianAmountMinor(history: List<Transaction>): Long {
        val vals = history
            .asSequence()
            .filter { !it.isIncome && it.category != Categories.TRANSFER && it.amountMinor > 0L }
            .map { it.amountMinor }
            .sorted()
            .toList()
        if (vals.size < 5) return 0L
        val mid = vals.size / 2
        return if (vals.size % 2 == 0) (vals[mid - 1] + vals[mid]) / 2L else vals[mid]
    }

    fun sourceDisplayLabel(source: String): String = when (source.lowercase()) {
        "user_rule" -> "RULE"
        "template" -> "TEMPLATE"
        "fingerprint" -> "APP"
        "kb" -> "KB"
        "keyword" -> "KEYWORD"
        "llm" -> "AI"
        "manual" -> "MANUAL"
        else -> "AUTO"
    }

    fun tierFor(confidence: Float, flags: List<ValidationFlag>): ConfidenceTier {
        val hasSevere = flags.any { it.severity >= 3 }
        return when {
            hasSevere || confidence < 0.55f -> ConfidenceTier.FLAGGED
            flags.isNotEmpty() || confidence < 0.80f -> ConfidenceTier.CHECK
            else -> ConfidenceTier.HIGH
        }
    }

    fun validate(
        parsed: ParsedSms,
        body: String,
        sender: String,
        timestamp: Long,
        matchSource: String,
        txnType: SmsParser.TxnType = SmsParser.txnType(body),
        isUserRule: Boolean = false,
        llmSignal: LlmValidationSignal? = null,
        recentTransactions: List<Transaction> = emptyList(),
        historicalMedianMinor: Long = 0L
    ): ValidationResult {
        val flags = mutableListOf<ValidationFlag>()

        var finalCategory = parsed.category.takeIf { it in VALID_EXPENSE_CATS } ?: "Other"
        var source = if (isUserRule) "user_rule" else matchSource.ifBlank { "keyword" }

        // Base confidence by provenance strength.
        var confidence = when (source) {
            "user_rule" -> 0.98f
            "template" -> 0.92f
            "fingerprint" -> 0.88f
            "kb" -> 0.84f
            "keyword" -> 0.72f
            "llm" -> llmSignal?.confidenceScore() ?: 0.62f
            "other" -> 0.40f
            else -> 0.55f
        }

        // Source SMS presence.
        if (body.isBlank()) {
            flags.add(ValidationFlag.MISSING_BODY)
            confidence -= 0.08f
        }

        // Generic / failed merchant extraction.
        if (!isUserRule && isGenericMerchant(parsed.merchant)) {
            flags.add(ValidationFlag.GENERIC_MERCHANT)
            confidence -= 0.18f
        }

        // Uncategorised bucket.
        if (finalCategory == "Other") {
            flags.add(ValidationFlag.CATEGORY_OTHER)
            confidence -= 0.16f
        }

        // Amount anomaly checks (never alter the deterministic amount!).
        val isTransfer = finalCategory == Categories.TRANSFER
        if (!isTransfer) {
            val medianHigh = historicalMedianMinor > 0L && parsed.amountMinor > historicalMedianMinor * 4L &&
                parsed.amountMinor > 500_000L // > ₹5,000 AND > 4x median
            if (parsed.amountMinor > HARD_HIGH_MINOR || medianHigh) {
                flags.add(ValidationFlag.AMOUNT_HIGH)
                confidence -= 0.12f
            } else if (parsed.amountMinor in 1L until MICRO_AMOUNT_MINOR) {
                flags.add(ValidationFlag.AMOUNT_MICRO)
                confidence -= 0.10f
            }
        }

        // Transaction-type contradiction checks.
        if (txnType == SmsParser.TxnType.CREDIT ||
            txnType == SmsParser.TxnType.REFUND ||
            txnType == SmsParser.TxnType.PROMO
        ) {
            flags.add(ValidationFlag.TXN_TYPE_CONFLICT)
            confidence -= 0.25f
        }

        // Duplicate proximity check (same amount + sender within 2 hours).
        val normSender = sender.trim().uppercase()
        if (recentTransactions.isNotEmpty() && timestamp > 0L) {
            val nearDup = recentTransactions.any { other ->
                !other.isIncome &&
                    other.amountMinor == parsed.amountMinor &&
                    (normSender.isEmpty() || other.smsSender.isEmpty() ||
                        other.smsSender.trim().uppercase() == normSender) &&
                    abs(other.timestamp - timestamp) <= DUP_WINDOW_MS
            }
            if (nearDup) {
                flags.add(ValidationFlag.DUPLICATE_SUSPECT)
                confidence -= 0.20f
            }
        }

        // Reconcile optional structured LLM verdict (validation + ambiguity resolver).
        var resolvedTxnType = txnType.name
        if (llmSignal != null) {
            if (llmSignal.txnType.isNotBlank() && llmSignal.txnType != "UNKNOWN") {
                resolvedTxnType = llmSignal.txnType
            }
            if (!llmSignal.isSpend && !isUserRule) {
                flags.add(ValidationFlag.LLM_DISAGREES_SPEND)
                confidence -= 0.28f
            }
            if (!llmSignal.amountValid) {
                flags.add(ValidationFlag.AMOUNT_INVALID)
                confidence -= 0.30f
            }
            if (!llmSignal.merchantCleanOk && !isUserRule && ValidationFlag.GENERIC_MERCHANT !in flags) {
                flags.add(ValidationFlag.GENERIC_MERCHANT)
                confidence -= 0.10f
            }
            val llmCatValid = llmSignal.category in VALID_EXPENSE_CATS
            if (llmCatValid && !isUserRule) {
                if (finalCategory == "Other" && llmSignal.category != "Other" && llmSignal.isSpend) {
                    // Upgrade uncategorised hits when the tuned small LLM is confident.
                    if (llmSignal.confidence.uppercase() in setOf("HIGH", "MEDIUM")) {
                        finalCategory = llmSignal.category
                        source = "llm"
                        flags.remove(ValidationFlag.CATEGORY_OTHER)
                        confidence = maxOf(confidence, llmSignal.confidenceScore())
                    }
                } else if (finalCategory != llmSignal.category && llmSignal.confidence.uppercase() == "HIGH") {
                    flags.add(ValidationFlag.CATEGORY_CONFLICT)
                    confidence -= 0.16f
                } else if (finalCategory == llmSignal.category && llmSignal.isSpend) {
                    // Agreement boosts confidence!
                    confidence += 0.08f
                }
            }
        }

        val clampedConf = confidence.coerceIn(0.05f, 0.99f)
        val penalty = flags.sumOf { it.severity } * 0.12f
        val validationScore = (1.0f - penalty).coerceIn(0.05f, 1.0f)
        val distinctFlags = flags.distinct()
        val tier = tierFor(clampedConf, distinctFlags)
        // User rules stay auto-reviewed unless a severe conflict/duplicate triggers.
        val needsReview = if (isUserRule) {
            distinctFlags.any { it == ValidationFlag.DUPLICATE_SUSPECT || it == ValidationFlag.AMOUNT_INVALID }
        } else {
            true
        }

        return ValidationResult(
            finalCategory = finalCategory,
            source = source,
            confidence = clampedConf,
            validationScore = validationScore,
            txnType = resolvedTxnType,
            flags = distinctFlags,
            tier = tier,
            needsReview = needsReview
        )
    }

    private val longDigitsRegex = Regex("""\b\d{6,}\b""")
    private val maskedAcctRegex = Regex("""[Xx*]{2,}\s*\d{2,6}""")
    private val vpaMaskRegex = Regex("""([A-Za-z0-9._\-]{2})[A-Za-z0-9._\-]*@([A-Za-z]{2,32})""")
    private val otpValueRegex = Regex("""(?i)\b(otp|code|pin)\s*(?:is|:|-)?\s*\d{4,8}\b""")

    /**
     * Redacts sensitive digits/handles before showing an SMS snippet in Review
     * or exporting local-only training JSONL.
     */
    fun redactSmsForDisplay(body: String): String {
        if (body.isBlank()) return ""
        return body
            .replace(otpValueRegex) { "${it.groupValues[1]} [REDACTED]" }
            .replace(maskedAcctRegex, "XX••••")
            .replace(vpaMaskRegex) { "${it.groupValues[1]}***@${it.groupValues[2]}" }
            .replace(longDigitsRegex) { match ->
                val v = match.value
                if (v.length >= 10) "••••${v.takeLast(2)}" else "••••"
            }
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
