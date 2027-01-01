package com.minimalist.expenses.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Thx01DecisionEngineTest {

    @Test
    fun softmaxWithTempNormalizesAndSharpens() {
        val probs = Thx01DecisionEngine.softmaxWithTemp(floatArrayOf(2f, 0f, 0f), count = 3, temperature = 0.5f)
        assertEquals(1f, probs.sum(), 1e-4f)
        assertTrue(probs[0] > 0.95f)
    }

    @Test
    fun mapToSignalHandlesDebitTransferAndNonTxn() {
        val debitFood = Thx01DecisionEngine.mapToSignal(
            dirProbs = floatArrayOf(0.95f, 0.03f, 0.02f),
            catProbs = floatArrayOf(0.91f, 0.02f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f)
        )
        assertEquals("DEBIT", debitFood.txnType)
        assertTrue(debitFood.isSpend)
        assertEquals("Food & Drink", debitFood.category)
        assertEquals("HIGH", debitFood.confidence)

        val transfer = Thx01DecisionEngine.mapToSignal(
            dirProbs = floatArrayOf(0.92f, 0.04f, 0.04f),
            catProbs = floatArrayOf(0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.92f, 0.01f)
        )
        assertEquals("TRANSFER", transfer.txnType)
        assertFalse(transfer.isSpend)
        assertEquals("Transfers", transfer.category)

        val otp = Thx01DecisionEngine.mapToSignal(
            dirProbs = floatArrayOf(0.02f, 0.02f, 0.96f),
            catProbs = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f)
        )
        assertFalse(otp.isSpend)
        assertEquals("UNKNOWN", otp.txnType)
    }

    @Test
    fun tokenizerPerformsBpeMergeAndPlacesExactMaskMarkers() {
        val tok = ThxTokenizer.fromTables(
            vocab = listOf("<pad>", "<eos>", "<bos>", "<unk>", "<mask>", "▁", "a", "b", "c", "ab", "abc", "<0xE2>"),
            mergePairs = listOf(6 to 7, 9 to 8) // a+b -> ab, ab+c -> abc
        )
        val merged = tok.encode("abc")
        assertEquals(1, merged.size)
        assertEquals(10, merged[0]) // "abc"

        val q = tok.buildSequence(
            state = "abc",
            qType = "choice",
            instruction = "a",
            renderedOptions = listOf("a", "b", "c"),
            maxLen = 32,
            headMaxLen = 24
        )
        assertEquals(2L, q.inputIds[0]) // BOS
        assertEquals(3, q.markerPositions.size)
        for (mp in q.markerPositions) {
            assertEquals("markerPos must point to MASK token", 4L, q.inputIds[mp])
        }
        assertEquals(1L, q.inputIds[q.attentionMask.indexOfLast { it == 1L }]) // trailing EOS
    }
}
