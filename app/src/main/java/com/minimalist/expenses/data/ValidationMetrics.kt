package com.minimalist.expenses.data

import org.json.JSONObject
import kotlin.math.roundToInt

/** Per-category Precision / Recall / F1 stats derived from user feedback. */
data class CategoryMetric(
    val category: String,
    val tp: Int,
    val fp: Int,
    val fn: Int,
    val support: Int,
    val precision: Float,
    val recall: Float,
    val f1: Float
)

/** Per-source accuracy breakdown (`template`, `user_rule`, `fingerprint`, `kb`, `keyword`, `llm`). */
data class SourceMetric(
    val source: String,
    val total: Int,
    val confirmed: Int,
    val accuracy: Float
)

/** One common prediction mistake (`predicted -> actual`). */
data class ConfusionPair(
    val predicted: String,
    val actual: String,
    val count: Int
)

/** Aggregate on-device AI validation & quality report. */
data class ValidationReport(
    val totalFeedback: Int = 0,
    val confirmedCount: Int = 0,
    val correctedCount: Int = 0,
    val overallAccuracy: Float = 0f,
    val overrideRate: Float = 0f,
    val macroF1: Float = 0f,
    val pendingReviewCount: Int = 0,
    val flaggedCount: Int = 0,
    val highConfidencePendingCount: Int = 0,
    val perCategory: List<CategoryMetric> = emptyList(),
    val bySource: List<SourceMetric> = emptyList(),
    val confusionPairs: List<ConfusionPair> = emptyList(),
    val flagCounts: Map<ValidationFlag, Int> = emptyMap()
) {
    val accuracyPct: Int get() = (overallAccuracy * 100f).roundToInt()
    val overridePct: Int get() = (overrideRate * 100f).roundToInt()
    val macroF1Pct: Int get() = (macroF1 * 100f).roundToInt()
}

/**
 * Pure JVM metrics engine over [ClassificationFeedback] + [Transaction].
 * Computes true on-device accuracy, macro-F1, source reliability, confusion
 * hotspots, and privacy-scrubbed JSONL examples for optional local fine-tuning.
 */
object ValidationMetrics {

    fun compute(
        feedback: List<ClassificationFeedback>,
        transactions: List<Transaction>
    ): ValidationReport {
        val pending = transactions.filter { !it.isIncome && it.autoTagged && !it.reviewed }
        val flaggedCount = pending.count { tx ->
            val flags = ValidationFlag.parseAll(tx.validationFlags)
            ClassificationValidator.tierFor(tx.classificationConfidence, flags) == ConfidenceTier.FLAGGED
        }
        val highPending = pending.count { tx ->
            val flags = ValidationFlag.parseAll(tx.validationFlags)
            ClassificationValidator.tierFor(tx.classificationConfidence, flags) == ConfidenceTier.HIGH
        }

        val flagCounts = LinkedHashMap<ValidationFlag, Int>()
        for (tx in transactions) {
            for (f in ValidationFlag.parseAll(tx.validationFlags)) {
                flagCounts[f] = (flagCounts[f] ?: 0) + 1
            }
        }

        if (feedback.isEmpty()) {
            return ValidationReport(
                pendingReviewCount = pending.size,
                flaggedCount = flaggedCount,
                highConfidencePendingCount = highPending,
                flagCounts = flagCounts
            )
        }

        val total = feedback.size
        val corrected = feedback.count { it.corrected }
        val confirmed = total - corrected
        val overallAcc = confirmed.toFloat() / total.toFloat()
        val overrideRate = corrected.toFloat() / total.toFloat()

        // Per-category confusion counts (predicted vs final).
        val cats = (feedback.map { it.predictedCategory } + feedback.map { it.finalCategory })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        val catMetrics = cats.map { cat ->
            val tp = feedback.count { it.predictedCategory == cat && it.finalCategory == cat }
            val fp = feedback.count { it.predictedCategory == cat && it.finalCategory != cat }
            val fn = feedback.count { it.predictedCategory != cat && it.finalCategory == cat }
            val support = tp + fn
            val prec = if (tp + fp > 0) tp.toFloat() / (tp + fp) else 0f
            val rec = if (tp + fn > 0) tp.toFloat() / (tp + fn) else 0f
            val f1 = if (prec + rec > 0f) 2f * prec * rec / (prec + rec) else 0f
            CategoryMetric(cat, tp, fp, fn, support, prec, rec, f1)
        }.sortedByDescending { it.support }

        val supportedCats = catMetrics.filter { it.support > 0 }
        val macroF1 = if (supportedCats.isNotEmpty()) {
            supportedCats.map { it.f1 }.average().toFloat()
        } else 0f

        // Source reliability breakdown.
        val bySource = feedback
            .groupBy { it.predictedSource.ifBlank { "unknown" } }
            .map { (src, entries) ->
                val ok = entries.count { !it.corrected }
                SourceMetric(
                    source = src,
                    total = entries.size,
                    confirmed = ok,
                    accuracy = ok.toFloat() / entries.size.toFloat()
                )
            }
            .sortedByDescending { it.total }

        // Top confusion pairs.
        val confusions = feedback
            .filter { it.corrected && it.predictedCategory != it.finalCategory }
            .groupBy { it.predictedCategory to it.finalCategory }
            .map { (pair, entries) -> ConfusionPair(pair.first, pair.second, entries.size) }
            .sortedByDescending { it.count }
            .take(8)

        return ValidationReport(
            totalFeedback = total,
            confirmedCount = confirmed,
            correctedCount = corrected,
            overallAccuracy = overallAcc,
            overrideRate = overrideRate,
            macroF1 = macroF1,
            pendingReviewCount = pending.size,
            flaggedCount = flaggedCount,
            highConfidencePendingCount = highPending,
            perCategory = catMetrics,
            bySource = bySource,
            confusionPairs = confusions,
            flagCounts = flagCounts
        )
    }

    /**
     * Exports reviewed transactions joined with their original SMS (redacted)
     * as JSONL suitable for local-only LoRA personalization in `tools/sms-llm/`.
     * Never writes raw card/account/OTP/phone digits.
     */
    fun exportScrubbedJsonl(
        transactions: List<Transaction>,
        feedback: List<ClassificationFeedback>
    ): String {
        val byTxId = feedback.associateBy { it.txId }
        val sb = StringBuilder()
        for (tx in transactions) {
            if (!tx.autoTagged || !tx.reviewed || tx.smsBody.isBlank()) continue
            val fb = byTxId[tx.id]
            val scrubbed = ClassificationValidator.redactSmsForDisplay(tx.smsBody)
            val obj = JSONObject()
                .put("sender", SmsTemplates.normalizeSender(tx.smsSender))
                .put("body", scrubbed)
                .put("regex_amount_minor", tx.amountMinor)
                .put("regex_merchant", tx.note.substringBefore(" · Auto-imported").substringBefore(" ·").trim())
                .put("predicted_category", fb?.predictedCategory ?: tx.predictedCategory.ifBlank { tx.category })
                .put("category", tx.category)
                .put("txn_type", tx.predictedTxnType.ifBlank { "DEBIT" })
                .put("is_spend", !tx.isIncome)
                .put("corrected", fb?.corrected ?: false)
            sb.append(obj.toString()).append('\n')
        }
        return sb.toString()
    }
}
