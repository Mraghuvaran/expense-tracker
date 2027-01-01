package com.minimalist.expenses.ai

import android.util.Log
import com.minimalist.expenses.data.LlmValidationSignal
import com.minimalist.expenses.data.ParsedSms
import com.minimalist.expenses.data.SmsParser
import com.minimalist.expenses.data.SmsTemplates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Hybrid AI fallback for SMS parsing.
 *
 * The 270M model is a reliable parse/skip + amount signal but hallucinates
 * merchants/dates, so it is used DECISION-ONLY: when the model answers
 * extract_transaction, amount + merchant + category come from the
 * deterministic regex path. Regex stays first; this runs only when regex
 * abstains (amount present, no debit word, no skip word).
 *
 * Blocking model load + inference — always call off the main thread.
 */
object ModelSmsParser {

    private val verdictRegex =
        Regex("""(?:<start_function_call>)?(?:call:)?(extract_transaction|skip_message)""")

    private const val DEVELOPER =
        "You are a financial transaction extractor. Analyze SMS messages and:\n" +
            "1. If the message describes a completed financial transaction (money sent, received, " +
            "debited, or credited), use extract_transaction to capture the details.\n" +
            "2. If the message is not a transaction (OTP, promotional, application status, " +
            "payment request, etc.), use skip_message.\n\n" +
            "Only extract actual completed transactions with concrete amounts, not payment " +
            "requests or pending transactions."

    private const val DECL_EXTRACT =
        "declaration:extract_transaction{description:<escape>Extract transaction details from a " +
            "banking SMS message<escape>,parameters:{properties:{source:{type:<escape>STRING<escape>}," +
            "currency:{type:<escape>STRING<escape>},amount:{type:<escape>NUMBER<escape>}," +
            "date:{type:<escape>STRING<escape>},destination:{type:<escape>STRING<escape>}," +
            "type:{type:<escape>STRING<escape>}},required:[<escape>source<escape>,<escape>currency<escape>," +
            "<escape>amount<escape>,<escape>date<escape>,<escape>destination<escape>,<escape>type<escape>]," +
            "type:<escape>OBJECT<escape>}}"

    private const val DECL_SKIP =
        "declaration:skip_message{description:<escape>Skip messages that are not financial " +
            "transactions<escape>,parameters:{properties:{reason:{type:<escape>STRING<escape>}}," +
            "required:[<escape>reason<escape>],type:<escape>OBJECT<escape>}}"

    private const val SHOT1_SMS =
        "Mobile: Rs 1,250.00 debited from HDFC A/C XX4521 on 12-Jan-25 towards ZOMATO " +
            "via UPI Ref 123456789012. Avl Bal Rs 45,210.33"
    private const val SHOT1_OUT =
        """<start_function_call>extract_transaction""" + "\n" +
            """{"source":"HDFC Bank","currency":"INR","amount":1250.00,"date":"12-Jan-25","destination":"ZOMATO","type":"debit"}<end_function_call>"""

    private const val SHOT2_SMS = "OTP 483920 for Rs 5000 txn at AMAZON. Never share."
    private const val SHOT2_OUT =
        """<start_function_call>skip_message""" + "\n" +
            """{"reason":"OTP / verification message"}<end_function_call>"""

    fun buildPrompt(sms: String): String {
        // Leading literal <bos>: parse_special=true turns it into the single
        // BOS token Gemma was trained with. Zero-BOS prompts make the verdict
        // head collapse to bare skip_message (verified on-device).
        return "<bos><start_of_turn>developer\n" + DEVELOPER +
            "<start_function_declaration>" + DECL_EXTRACT + "<end_function_declaration>" +
            "<start_function_declaration>" + DECL_SKIP + "<end_function_declaration>" +
            "<end_of_turn>\n<start_of_turn>user\n" + SHOT1_SMS +
            "<end_of_turn>\n<start_of_turn>model\n" + SHOT1_OUT +
            "<end_of_turn>\n<start_of_turn>user\n" + SHOT2_SMS +
            "<end_of_turn>\n<start_of_turn>model\n" + SHOT2_OUT +
            "<end_of_turn>\n<start_of_turn>user\n" + sms +
            "<end_of_turn>\n<start_of_turn>model\n"
    }

    // GBNF grammar that restricts generation to only valid <start_function_call> blocks
    // of either extract_transaction or skip_message, preventing hallucinated tags.
    // Internal (not private) so the on-device A/B instrumented test can reuse
    // the exact production grammar instead of duplicating it.
    internal const val VERDICT_GBNF =
        "root ::= \"<start_function_call>\" ( extract | skip ) \"<end_function_call>\"\n" +
        "extract ::= \"extract_transaction\" [\\n] \"{\" ws \"\\\"is_transaction\\\":\" ws \"true\" ws \"}\"\n" +
        "skip ::= \"skip_message\" [\\n] \"{\" ws \"\\\"is_transaction\\\":\" ws \"false\" ws \"}\"\n" +
        "ws ::= [ \\t\\n\\r]*\n"

    /**
     * Extracts the verdict tag from raw generation output. Internal so the
     * on-device A/B instrumented test classifies with the production regex.
     */
    internal fun verdictOf(out: String): String? =
        verdictRegex.find(out)?.groupValues?.get(1)

    // Multi-task GBNF grammar for the custom Kaggle LoRA fine-tuned classifier
    // (`sms-classifier-v1-Q4_K_M.gguf`). Strictly enum/boolean JSON: zero
    // free-text hallucination surface.
    internal const val CLASSIFY_GBNF =
        "root ::= \"{\" ws " +
            "\"\\\"txn_type\\\":\" ws txntype \",\" ws " +
            "\"\\\"is_spend\\\":\" ws bool \",\" ws " +
            "\"\\\"category\\\":\" ws cat \",\" ws " +
            "\"\\\"amount_valid\\\":\" ws bool \",\" ws " +
            "\"\\\"merchant_clean_ok\\\":\" ws bool \",\" ws " +
            "\"\\\"confidence\\\":\" ws conf ws \"}\"\n" +
            "txntype ::= \"\\\"DEBIT\\\"\" | \"\\\"CREDIT\\\"\" | \"\\\"REFUND\\\"\" | \"\\\"RECHARGE\\\"\" | \"\\\"TRANSFER\\\"\" | \"\\\"PROMO\\\"\" | \"\\\"OTP\\\"\" | \"\\\"NOTICE\\\"\" | \"\\\"UNKNOWN\\\"\"\n" +
            "cat ::= \"\\\"Food & Drink\\\"\" | \"\\\"Groceries\\\"\" | \"\\\"Transport\\\"\" | \"\\\"Shopping\\\"\" | \"\\\"Bills & Utilities\\\"\" | \"\\\"Rent & Home\\\"\" | \"\\\"Health\\\"\" | \"\\\"Transfers\\\"\" | \"\\\"Other\\\"\"\n" +
            "bool ::= \"true\" | \"false\"\n" +
            "conf ::= \"\\\"HIGH\\\"\" | \"\\\"MEDIUM\\\"\" | \"\\\"LOW\\\"\"\n" +
            "ws ::= [ \\t\\n\\r]*\n"

    /** Compact 0-shot prompt (~60-100 tokens) matching `tools/sms-llm/dataset_builder.py`. */
    fun buildClassifyPrompt(
        body: String,
        sender: String,
        regexAmountRupees: String? = null,
        regexMerchant: String? = null
    ): String {
        val normSender = SmsTemplates.normalizeSender(sender).ifBlank { "UNKNOWN" }
        val amt = regexAmountRupees?.ifBlank { "NONE" } ?: "NONE"
        val merch = regexMerchant?.ifBlank { "NONE" } ?: "NONE"
        return "<task>sms_classify_v1</task>\n" +
            "sender: $normSender\n" +
            "body: ${body.take(400).replace('\n', ' ')}\n" +
            "regex_amount: $amt\n" +
            "regex_merchant: $merch\n" +
            "json: "
    }

    /** Pure parser for the multi-task GBNF JSON output. Never throws. */
    internal fun parseStructuredSignal(raw: String): LlmValidationSignal? {
        return try {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val o = JSONObject(raw.substring(start, end + 1))
            LlmValidationSignal(
                txnType = o.optString("txn_type", "UNKNOWN"),
                isSpend = o.optBoolean("is_spend", false),
                category = o.optString("category", "Other"),
                amountValid = o.optBoolean("amount_valid", true),
                merchantCleanOk = o.optBoolean("merchant_clean_ok", true),
                confidence = o.optString("confidence", "LOW")
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Frees any cached native llama.cpp weights or ONNX session after a batch resync. */
    fun endSession() {
        Thx01DecisionEngine.unload()
        try {
            if (LlamaBridge.ensureLoaded()) LlamaBridge.unloadSession()
        } catch (_: Exception) {
        }
    }

    /**
     * Runs the fine-tuned THX-01 v2 INT8 ONNX decision model in one forward pass
     * (100% OOD real-30 direction / 0% FPR / 88.2% 9-cat). Never supplies amounts
     * or merchant names — deterministic [SmsParser.buildParsed] owns extraction.
     */
    suspend fun decideWithThx(
        context: android.content.Context,
        body: String,
        sender: String
    ): AiDecision = withContext(Dispatchers.IO) {
        val signal = Thx01DecisionEngine.classify(context, body)
            ?: return@withContext AiDecision.Error(null)
        if (!signal.isSpend && signal.category != "Transfers") {
            return@withContext AiDecision.Skip
        }
        if (signal.txnType == "CREDIT" || signal.txnType == "UNKNOWN") {
            return@withContext AiDecision.Skip
        }
        val parsed = SmsParser.parse(body, sender) ?: SmsParser.buildParsed(body, sender)
            ?: return@withContext AiDecision.Error(null)
        AiDecision.Extract(parsed, signal)
    }

    /**
     * Rich outcome of one on-device verdict call (AI-PARSER item).
     */
    sealed interface AiDecision {
        /** Model returned extract_transaction and deterministic extraction succeeded. */
        data class Extract(
            val parsed: ParsedSms,
            val signal: LlmValidationSignal? = null
        ) : AiDecision

        /** Model returned skip_message: not a transaction. Final, no fallback. */
        data object Skip : AiDecision

        /** Infrastructure failure (load/generate/extract failed or threw). */
        data class Error(val cause: Throwable?) : AiDecision
    }

    /**
     * Runs one GBNF-constrained inference call using the session-cached
     * native bridge. Automatically chooses the multi-task 0-shot classifier
     * prompt when running `sms-classifier-v1-*.gguf`, or the legacy 2-shot
     * FunctionGemma binary verdict for older weights.
     */
    suspend fun decideWithAi(body: String, sender: String, modelPath: String): AiDecision =
        withContext(Dispatchers.IO) {
            try {
                if (!LlamaBridge.ensureLoaded()) {
                    Log.e("Expenses", "ai parse: native lib not loaded")
                    return@withContext AiDecision.Error(null)
                }
                val t0 = android.os.SystemClock.elapsedRealtime()
                val isTuned = modelPath.contains(ModelManager.TUNED_MODEL_NAME)
                val regexParsed = SmsParser.parse(body, sender)

                if (isTuned) {
                    val amtStr = regexParsed?.let {
                        java.math.BigDecimal.valueOf(it.amountMinor, 2).toPlainString()
                    }
                    val merchStr = regexParsed?.merchant?.substringBefore(" ·")?.trim()
                    val prompt = buildClassifyPrompt(body, sender, amtStr, merchStr)
                    val out = LlamaBridge.generateWithSession(
                        modelPath = modelPath,
                        prompt = prompt,
                        maxTokens = 96,
                        grammar = CLASSIFY_GBNF,
                        grammarRoot = "root",
                        stopTag = "}"
                    ) ?: return@withContext AiDecision.Error(null)
                    Log.i("Expenses", "ai classify (tuned): ${android.os.SystemClock.elapsedRealtime() - t0} ms")
                    val signal = parseStructuredSignal(out)
                        ?: return@withContext AiDecision.Error(null)
                    if (!signal.isSpend) return@withContext AiDecision.Skip
                    val parsed = regexParsed ?: SmsParser.buildParsed(body, sender)
                        ?: return@withContext AiDecision.Error(null)
                    return@withContext AiDecision.Extract(parsed, signal)
                }

                Log.i("Expenses", "ai parse (legacy verdict): inference start")
                val out = LlamaBridge.generateWithSession(
                    modelPath = modelPath,
                    prompt = buildPrompt(body.take(500)),
                    maxTokens = 64,
                    grammar = VERDICT_GBNF,
                    grammarRoot = "root",
                    stopTag = "<end_function_call>"
                )
                Log.i("Expenses", "ai parse: inference done in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
                if (out == null) {
                    Log.e("Expenses", "ai parse: generate returned null")
                    return@withContext AiDecision.Error(null)
                }
                val verdict = verdictOf(out)
                Log.i("Expenses", "ai parse: verdict=$verdict outLen=${out.length}")
                if (verdict != "extract_transaction") return@withContext AiDecision.Skip
                val parsed = regexParsed ?: SmsParser.buildParsed(body, sender)
                    ?: return@withContext AiDecision.Error(null)
                AiDecision.Extract(parsed, null)
            } catch (e: Exception) {
                Log.e("Expenses", "ai parse failed: ${e.message}")
                AiDecision.Error(e)
            }
        }

    /**
     * Returns a [ParsedSms] when the model judges this a real transaction,
     * null on skip / abstain / any failure. Amount + merchant are always
     * deterministic — never taken from model output.
     *
     * Behavior-identical to the pre-AiDecision implementation: any non-extract
     * outcome maps to null. Backs the live-receiver path (`AiParseWorker`),
     * which is frozen.
     */
    suspend fun parseWithAi(body: String, sender: String, modelPath: String): ParsedSms? =
        (decideWithAi(body, sender, modelPath) as? AiDecision.Extract)?.parsed
}
