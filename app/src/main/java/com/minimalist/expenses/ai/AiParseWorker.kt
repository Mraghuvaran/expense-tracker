package com.minimalist.expenses.ai

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.minimalist.expenses.data.ExpensePrefs
import com.minimalist.expenses.data.ExpenseRepository
import com.minimalist.expenses.data.SmsBackfill
import com.minimalist.expenses.data.SmsParser
import com.minimalist.expenses.data.SmsReceiver
import kotlinx.coroutines.flow.first

/**
 * Runs the on-device verdict model for one SMS that regex abstained on.
 *
 * Exists because a manifest SMS broadcast must finish within ~10s (bg ANR
 * kill on Android 15) while a cold model load + 450-token prefill takes
 * longer even on flagship silicon. The receiver only enqueues; all heavy
 * work happens here with no deadline pressure.
 *
 * Writes the row through the same builders as the receiver
 * ([SmsBackfill.applyRules] + [SmsBackfill.smsTransaction]) so an AI-imported
 * expense carries the user's merchant alias/category and the same `reviewed`
 * flag semantics as a regex-imported one.
 */
class AiParseWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val sender = inputData.getString(KEY_SENDER) ?: return Result.success()
        val body = inputData.getString(KEY_BODY) ?: return Result.success()
        return try {
            // Re-check the full gate (exists + MIN_BYTES floor): the file
            // could have changed between enqueue and this run. A truncated
            // file is never loaded for inference.
            val hasThx = ModelManager.hasThxModel(applicationContext)
            if (!hasThx && !ModelManager.isDownloaded(applicationContext)) return Result.success()
            val decision = if (hasThx) {
                ModelSmsParser.decideWithThx(applicationContext, body, sender)
            } else {
                ModelSmsParser.decideWithAi(
                    body, sender, ModelManager.activeModelFile(applicationContext).absolutePath
                )
            }
            val extract = decision as? ModelSmsParser.AiDecision.Extract ?: return Result.success()
            val parsed = extract.parsed
            val rules = ExpensePrefs(applicationContext).merchantRules.first()
            val tag = SmsBackfill.applyRules(parsed, body, rules)
            val now = System.currentTimeMillis()
            val validation = com.minimalist.expenses.data.ClassificationValidator.validate(
                parsed = parsed.copy(category = tag.category),
                body = body,
                sender = sender,
                timestamp = now,
                matchSource = "llm",
                isUserRule = tag.reviewed,
                llmSignal = extract.signal
            )
            ExpenseRepository(applicationContext).addTransaction(
                SmsBackfill.smsTransaction(
                    amountMinor = parsed.amountMinor,
                    finalMerchant = tag.merchant,
                    finalCategory = validation.finalCategory,
                    timestamp = now,
                    reviewed = !validation.needsReview,
                    smsRef = SmsBackfill.extractRefForProvenance(body),
                    smsSender = sender.trim().uppercase(),
                    smsBody = body,
                    classificationSource = validation.source,
                    classificationConfidence = validation.confidence,
                    predictedCategory = validation.finalCategory,
                    predictedTxnType = validation.txnType,
                    validationFlags = validation.encodedFlags,
                    validationScore = validation.validationScore
                )
            )
            Log.i("Expenses", "sms import (ai): merchantHash=${SmsReceiver.merchantHash(tag.merchant)} amountBucket=${SmsReceiver.amountBucket(parsed.amountMinor)}")
            Result.success()
        } catch (e: Exception) {
            Log.e("Expenses", "ai worker failed: ${e.message}")
            Result.success()
        }
    }

    companion object {
        private const val KEY_SENDER = "sender"
        private const val KEY_BODY = "body"

        fun enqueue(context: Context, sender: String, body: String) {
            val name = "ai-parse-" + (sender + "|" + body).hashCode()
            val req = OneTimeWorkRequestBuilder<AiParseWorker>()
                .setInputData(workDataOf(KEY_SENDER to sender, KEY_BODY to body.take(500)))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                name, ExistingWorkPolicy.KEEP, req
            )
        }
    }
}
