package com.minimalist.expenses.ai

import android.util.Log

/** Loads the vendored llama.cpp JNI bridge (libexpensellama.so). */
object LlamaBridge {
    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("expensellama")
            loaded = true
            Log.i("Expenses", "expensellama loaded")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.e("Expenses", "expensellama load failed: ${e.message}")
            false
        }
    }

    /**
     * Runs a completion reusing cached model weights across calls in a batch
     * (e.g. SMS resync). Call [unloadSession] in a `finally` block once the
     * batch completes to free native memory.
     */
    external fun generateWithSession(
        modelPath: String,
        prompt: String,
        maxTokens: Int,
        grammar: String?,
        grammarRoot: String? = "root",
        stopTag: String? = "<end_function_call>"
    ): String?

    /** Frees any cached native model weights. Safe to call when idle. */
    external fun unloadSession()

    /**
     * Runs one stateless completion with optional GBNF grammar constraints.
     * When [grammar] is provided, generation is mathematically constrained to
     * match the specified GBNF production rules (e.g. strict JSON or enum lists).
     */
    external fun generateWithGrammar(
        modelPath: String,
        prompt: String,
        maxTokens: Int,
        grammar: String?,
        grammarRoot: String? = "root"
    ): String?

    /** Legacy unconstrained completion wrapper. */
    fun generate(modelPath: String, prompt: String, maxTokens: Int): String? =
        generateWithGrammar(modelPath, prompt, maxTokens, null, null)
}
