package com.minimalist.expenses.ai

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device A/B verdict check: runs the exact production prompt + GBNF
 * grammar through [LlamaBridge] against every model file present in the
 * app's models dir (new bank-tuned + legacy generic) and logs each
 * verdict. Read-only: touches no database, prefs, or inbox — pure
 * inference of files already on disk.
 *
 * Run with: connectedDebugAndroidTest on a device holding the models.
 * Verdict lines are tagged "ModelVerdictAB".
 */
@RunWith(AndroidJUnit4::class)
class ModelVerdictTest {

    // Grammar under test. Flip GRAMMAR_VARIANT between instrumented runs:
    // "prod" = current VERDICT_GBNF, "B" = self-contained alternatives
    // (no shared-prefix literal + group).
    private val GRAMMAR_VARIANT = "B"

    private val GRAMMAR_B =
        "root ::= extract | skip\n" +
            "extract ::= \"<start_function_call>extract_transaction\" [\\n] \"{\" ws \"\\\"is_transaction\\\":\" ws \"true\" ws \"}\" \"<end_function_call>\"\n" +
            "skip ::= \"<start_function_call>skip_message\" [\\n] \"{\" ws \"\\\"is_transaction\\\":\" ws \"false\" ws \"}\" \"<end_function_call>\"\n" +
            "ws ::= [ \\t\\n\\r]*\n"

    private fun grammar(): String =
        if (GRAMMAR_VARIANT == "B") GRAMMAR_B else ModelSmsParser.VERDICT_GBNF

    private val battery = listOf(
        // Abstain-shaped (amount, no debit word): the AI path's real input.
        "e-Mandate Rs 499 towards SPOTIFY approved on 10-Aug-26.",
        // Skip-shaped.
        "Your OTP is 482910 for Rs 5000 txn at AMAZON. Never share."
    )

    private fun verdictFor(modelPath: String, sms: String): String {
        assertTrue("native lib missing", LlamaBridge.ensureLoaded())
        val out = LlamaBridge.generateWithGrammar(
            modelPath = modelPath,
            prompt = ModelSmsParser.buildPrompt(sms.take(500)),
            maxTokens = 64,
            grammar = grammar(),
            grammarRoot = "root"
        )
        assertNotNull("null generation for: $sms", out)
        Log.i("ModelVerdictAB", "grammar=$GRAMMAR_VARIANT raw=${out!!.take(160)}")
        val verdict = ModelSmsParser.verdictOf(out)
        assertNotNull("unparseable output for '$sms': $out", verdict)
        return verdict!!
    }

    @Test(timeout = 30 * 60 * 1000L)
    fun bothModelsEmitValidVerdicts() {
        val targetCtx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(targetCtx.filesDir, "models")
        val candidates = listOf(
            "bank-tuned" to File(dir, ModelManager.MODEL_NAME),
            "legacy-generic" to File(dir, ModelManager.LEGACY_MODEL_NAME)
        ).filter { (_, f) -> f.exists() && f.length() > 0 }
        assertTrue(
            "no model file in ${dir.absolutePath}: ${dir.list()?.toList()}",
            candidates.isNotEmpty()
        )
        for ((label, file) in candidates) {
            Log.i("ModelVerdictAB", "model=$label bytes=${file.length()}")
            for (sms in battery) {
                val verdict = verdictFor(file.absolutePath, sms)
                Log.i("ModelVerdictAB", "model=$label verdict=$verdict sms=${sms.take(60)}")
            }
        }
    }
}
