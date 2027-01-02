package com.minimalist.expenses.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.minimalist.expenses.ai.AiParseWorker
import com.minimalist.expenses.ai.ModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val appContext = context.applicationContext
                val prefs = ExpensePrefs(appContext)
                if (!prefs.smsEnabled.first()) return@launch
                val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
                if (messages.isNullOrEmpty()) return@launch
                val sender = messages[0].displayOriginatingAddress ?: ""
                val body = messages.joinToString(" ") { it.messageBody ?: "" }
                val detailed = SmsParser.parseDetailed(body, sender)
                val parsed = detailed?.parsed
                if (parsed == null && prefs.aiParsingEnabled.first() && SmsParser.abstains(body, sender)) {
                    if (ModelManager.hasThxModel(appContext) || ModelManager.isDownloaded(appContext)) {
                        AiParseWorker.enqueue(appContext, sender, body)
                        Log.i("Expenses", "sms queued for ai parse")
                    }
                    return@launch
                }
                val result = parsed ?: return@launch
                val rules = prefs.merchantRules.first()
                val tag = SmsBackfill.applyRules(result, body, rules)
                val now = System.currentTimeMillis()
                val validation = ClassificationValidator.validate(
                    parsed = result,
                    body = body,
                    sender = sender,
                    timestamp = now,
                    matchSource = detailed.matchSource,
                    txnType = detailed.txnType,
                    isUserRule = tag.reviewed
                )

                val repo = ExpenseRepository(appContext)
                repo.addTransaction(
                    SmsBackfill.smsTransaction(
                        amountMinor = result.amountMinor,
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
                Log.i("Expenses", "sms import: merchantHash=${merchantHash(tag.merchant)} amountBucket=${amountBucket(result.amountMinor)}")
            } catch (e: Exception) {
                Log.e("Expenses", "sms import failed: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        // PII-safe log helpers: never log raw merchant/amount. Merchant is
        // SHA-256 hashed (8 hex chars, lowercased/trimmed first); amount is
        // reduced to its decimal magnitude bucket (e.g. 1e4), never exact.
        internal fun merchantHash(s: String): String {
            return try {
                val d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(s.lowercase().trim().toByteArray())
                d.take(4).joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                "hash-err"
            }
        }

        internal fun amountBucket(amountMinor: Long): String {
            val v = kotlin.math.abs(amountMinor)
            if (v <= 0L) return "zero"
            var b = 0
            var n = v
            while (n >= 10) {
                n /= 10
                b++
            }
            return "1e$b"
        }
    }
}
