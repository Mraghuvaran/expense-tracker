package com.minimalist.expenses.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.minimalist.expenses.data.LlmValidationSignal
import java.io.File
import java.nio.LongBuffer
import kotlin.math.exp

/**
 * On-device non-autoregressive 3-task decision engine backed by
 * `thx01-v2-int8.onnx` (`varanraghu/thx01-indian-sms`).
 *
 * Benchmarks (Kaggle T4, multi-source training):
 *  - OOD Real-30 direction: 100.0% (0.0% non-txn FPR)
 *  - OOD Real-30 payment mode: 96.0%
 *  - OOD Real-30 9-category: 88.24%
 *  - OOD flashflow eval (200): 100% / 100% / 100%
 *
 * Caches a single [OrtSession] + [ThxTokenizer] across batch calls; call
 * [unload] after a resync batch or under memory pressure.
 */
object Thx01DecisionEngine {

    private const val EXPORT_LEN = 512
    private const val HEAD_MAX_LEN = 256
    private const val K = 10
    private const val TEMP = 0.5f // calibrated on OOD holdout (metrics_thx01_v2.json)

    private val DIRECTIONS = listOf("debit", "credit", "not_a_transaction")
    private const val DIRECTION_INS =
        "Does this bank SMS confirm money left the account, money came into the account, " +
            "or is it not a completed transaction?"
    private val DIRECTION_OPTS = listOf(
        "debit: money was debited, spent, paid, withdrawn or sent out of the account",
        "credit: money was credited, received, refunded or paid into the account",
        "not_a_transaction: OTP, promotional offer, statement, balance enquiry, request or future debit"
    )

    private val CATEGORIES = listOf(
        "Food & Drink", "Groceries", "Transport", "Shopping",
        "Bills & Utilities", "Rent & Home", "Health", "Transfers", "Other"
    )
    private const val CATEGORY_INS =
        "Which expense category best matches this Indian debit transaction?"
    private val CATEGORY_OPTS = listOf(
        "Food & Drink: restaurants, cafes, Swiggy, Zomato, Dominos, food delivery or dining",
        "Groceries: Blinkit, Zepto, BigBasket, DMart, Instamart, kirana or supermarket groceries",
        "Transport: Uber, Ola, Rapido, fuel, petrol, metro, bus, train, IRCTC, FASTag or flights",
        "Shopping: Amazon, Flipkart, Myntra, retail, clothes, electronics, movies or entertainment",
        "Bills & Utilities: electricity, broadband, mobile recharge, DTH, gas, insurance or streaming subscriptions",
        "Rent & Home: rent, landlord, society maintenance, plumber, electrician or home services",
        "Health: pharmacy, Apollo, MedPlus, PharmEasy, hospital, clinic, doctor or lab tests",
        "Transfers: person-to-person UPI, credit card bill payment, ATM cash withdrawal or bank transfer",
        "Other: EMI, loan repayment, mutual fund SIP, education, courier or anything else"
    )

    @Volatile
    private var ortEnv: OrtEnvironment? = null

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var tokenizer: ThxTokenizer? = null

    @Volatile
    private var cachedModelPath: String? = null

    /** Calibrated softmax with temperature scaling (pure JVM, unit-testable). */
    internal fun softmaxWithTemp(logits: FloatArray, count: Int, temperature: Float = TEMP): FloatArray {
        val n = count.coerceIn(1, logits.size)
        val t = temperature.coerceAtLeast(0.05f)
        var maxVal = Float.NEGATIVE_INFINITY
        for (i in 0 until n) {
            val v = logits[i] / t
            if (v > maxVal) maxVal = v
        }
        val exps = FloatArray(n)
        var sum = 0.0
        for (i in 0 until n) {
            val e = exp((logits[i] / t - maxVal).toDouble())
            exps[i] = e.toFloat()
            sum += e
        }
        val inv = (1.0 / sum.coerceAtLeast(1e-12)).toFloat()
        for (i in 0 until n) exps[i] *= inv
        return exps
    }

    /** Maps calibrated THX-01 probability vectors to a [LlmValidationSignal]. */
    internal fun mapToSignal(
        dirProbs: FloatArray,
        catProbs: FloatArray
    ): LlmValidationSignal {
        val dirIdx = dirProbs.indices.maxByOrNull { dirProbs[it] } ?: 0
        val dirConf = dirProbs.getOrElse(dirIdx) { 0.5f }
        val catIdx = catProbs.indices.maxByOrNull { catProbs[it] } ?: (CATEGORIES.lastIndex)
        val catConf = catProbs.getOrElse(catIdx) { 0.5f }

        val direction = DIRECTIONS.getOrElse(dirIdx) { "not_a_transaction" }
        val category = CATEGORIES.getOrElse(catIdx) { "Other" }
        val isSpend = direction == "debit" && category != "Transfers"
        val txnType = when {
            direction == "credit" -> "CREDIT"
            direction == "not_a_transaction" -> "UNKNOWN"
            category == "Transfers" -> "TRANSFER"
            else -> "DEBIT"
        }
        val confBucket = when {
            minOf(dirConf, catConf) >= 0.80f -> "HIGH"
            minOf(dirConf, catConf) >= 0.55f -> "MEDIUM"
            else -> "LOW"
        }
        return LlmValidationSignal(
            txnType = txnType,
            isSpend = isSpend,
            category = category,
            amountValid = true,
            merchantCleanOk = true,
            confidence = confBucket
        )
    }

    @Synchronized
    private fun ensureLoaded(modelFile: File, tokFile: File): Boolean {
        if (session != null && tokenizer != null && cachedModelPath == modelFile.absolutePath) {
            return true
        }
        unload()
        return try {
            val env = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
            }
            ortEnv = env
            session = env.createSession(modelFile.absolutePath, opts)
            tokenizer = ThxTokenizer.load(tokFile)
            cachedModelPath = modelFile.absolutePath
            Log.i("Expenses", "THX-01 v2 ONNX session loaded")
            true
        } catch (e: Exception) {
            Log.e("Expenses", "THX-01 v2 ONNX load failed: ${e.message}")
            unload()
            false
        }
    }

    /**
     * Runs one batched `[2, 512]` forward pass (row 0 = direction, row 1 = 9-category)
     * and returns a calibrated [LlmValidationSignal]. Never throws.
     */
    fun classify(context: Context, body: String): LlmValidationSignal? {
        val modelFile = ModelManager.thxModelFile(context)
        val tokFile = ModelManager.thxTokenizerFile(context)
        if (!modelFile.exists() || !tokFile.exists()) return null
        return try {
            if (!ensureLoaded(modelFile, tokFile)) return null
            val env = ortEnv ?: return null
            val sess = session ?: return null
            val tok = tokenizer ?: return null

            val dirEnc = tok.buildSequence(
                state = body.take(400),
                qType = "choice",
                instruction = DIRECTION_INS,
                renderedOptions = DIRECTION_OPTS,
                maxLen = EXPORT_LEN,
                headMaxLen = HEAD_MAX_LEN
            )
            val catEnc = tok.buildSequence(
                state = body.take(400),
                qType = "choice",
                instruction = CATEGORY_INS,
                renderedOptions = CATEGORY_OPTS,
                maxLen = EXPORT_LEN,
                headMaxLen = HEAD_MAX_LEN
            )

            val idsFlat = LongArray(2 * EXPORT_LEN)
            val attFlat = LongArray(2 * EXPORT_LEN)
            dirEnc.inputIds.copyInto(idsFlat, 0)
            catEnc.inputIds.copyInto(idsFlat, EXPORT_LEN)
            dirEnc.attentionMask.copyInto(attFlat, 0)
            catEnc.attentionMask.copyInto(attFlat, EXPORT_LEN)

            val posFlat = LongArray(2 * K) { 0L }
            for (i in dirEnc.markerPositions.indices) {
                if (i < K) posFlat[i] = dirEnc.markerPositions[i].toLong()
            }
            for (i in catEnc.markerPositions.indices) {
                if (i < K) posFlat[K + i] = catEnc.markerPositions[i].toLong()
            }
            val mask2d = arrayOf(
                BooleanArray(K) { col -> col < dirEnc.markerPositions.size },
                BooleanArray(K) { col -> col < catEnc.markerPositions.size }
            )
            val qtypeFlat = LongArray(2) { 0L }

            val tIds = OnnxTensor.createTensor(env, LongBuffer.wrap(idsFlat), longArrayOf(2, EXPORT_LEN.toLong()))
            val tAtt = OnnxTensor.createTensor(env, LongBuffer.wrap(attFlat), longArrayOf(2, EXPORT_LEN.toLong()))
            val tPos = OnnxTensor.createTensor(env, LongBuffer.wrap(posFlat), longArrayOf(2, K.toLong()))
            val tMask = OnnxTensor.createTensor(env, mask2d)
            val tQt = OnnxTensor.createTensor(env, LongBuffer.wrap(qtypeFlat), longArrayOf(2))

            try {
                val res = sess.run(
                    mapOf(
                        "input_ids" to tIds,
                        "attention_mask" to tAtt,
                        "marker_pos" to tPos,
                        "marker_mask" to tMask,
                        "qtype" to tQt
                    )
                )
                res.use { r ->
                    @Suppress("UNCHECKED_CAST")
                    val logits = r[0].value as Array<FloatArray>
                    val dirProbs = softmaxWithTemp(logits[0], 3, TEMP)
                    val catProbs = softmaxWithTemp(logits[1], 9, TEMP)
                    mapToSignal(dirProbs, catProbs)
                }
            } finally {
                tIds.close()
                tAtt.close()
                tPos.close()
                tMask.close()
                tQt.close()
            }
        } catch (e: Exception) {
            Log.e("Expenses", "THX-01 v2 classify failed: ${e.message}")
            null
        }
    }

    @Synchronized
    fun unload() {
        try {
            session?.close()
        } catch (_: Exception) {
        }
        session = null
        tokenizer = null
        cachedModelPath = null
        ortEnv = null
    }
}
