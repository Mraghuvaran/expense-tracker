package com.minimalist.expenses.ai

import android.util.Log
import com.minimalist.expenses.data.ParsedSms
import com.minimalist.expenses.data.SmsParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    /**
     * Rich outcome of one on-device verdict call (AI-PARSER item).
     *
     * The resync LLM-primary path needs to distinguish a clean model "skip"
     * from an infrastructure failure (native lib missing, null generation,
     * exception) so failures — and only failures — take the per-SMS regex
     * fallback. [ParsedSms] payloads stay deterministic: [Extract] carries the
     * regex-built parse, never model-hallucinated fields.
     */
    sealed interface AiDecision {
        /** Model returned extract_transaction and deterministic extraction succeeded. */
        data class Extract(val parsed: ParsedSms) : AiDecision

        /** Model returned skip_message: not a transaction. Final, no fallback. */
        data object Skip : AiDecision

        /** Infrastructure failure (load/generate/extract failed or threw). */
        data class Error(val cause: Throwable?) : AiDecision
    }

    /**
     * Runs one GBNF-constrained verdict and classifies the outcome.
     * Never throws: all failures surface as [AiDecision.Error].
     */
    suspend fun decideWithAi(body: String, sender: String, modelPath: String): AiDecision =
        withContext(Dispatchers.IO) {
            try {
                if (!LlamaBridge.ensureLoaded()) {
                    Log.e("Expenses", "ai parse: native lib not loaded")
                    return@withContext AiDecision.Error(null)
                }
                val t0 = android.os.SystemClock.elapsedRealtime()
                Log.i("Expenses", "ai parse: inference start with GBNF grammar")
                val out = LlamaBridge.generateWithGrammar(
                    modelPath = modelPath,
                    prompt = buildPrompt(body.take(500)),
                    maxTokens = 64,
                    grammar = VERDICT_GBNF,
                    grammarRoot = "root"
                )
                Log.i("Expenses", "ai parse: inference done in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
                if (out == null) {
                    Log.e("Expenses", "ai parse: generate returned null")
                    return@withContext AiDecision.Error(null)
                }
                val verdict = verdictOf(out)
                Log.i("Expenses", "ai parse: verdict=$verdict outLen=${out.length}")
                if (verdict != "extract_transaction") return@withContext AiDecision.Skip
                val parsed = SmsParser.buildParsed(body, sender)
                    ?: return@withContext AiDecision.Error(null)
                AiDecision.Extract(parsed)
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
