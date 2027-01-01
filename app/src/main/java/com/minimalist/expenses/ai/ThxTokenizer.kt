package com.minimalist.expenses.ai

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin reader + BPE encoder for `THXT` v1 (`thx_tokenizer.bin`),
 * matching `thx01.common.build_sequence` exactly:
 *
 *   [BOS] "choice question: <instruction>" [EOS]
 *         [MASK] " <opt0>" [MASK] " <opt1>" ... [EOS]
 *         <state> [EOS]
 *
 * `markerPositions[i]` points to the exact token index of the `i`-th `[MASK]`.
 */
class ThxTokenizer private constructor(
    private val idToToken: Array<String>,
    private val tokenToId: Map<String, Int>,
    private val merges: Map<Long, Int>,
    private val byteFallbackIds: IntArray,
    val padId: Int,
    val eosId: Int,
    val bosId: Int,
    val unkId: Int,
    val maskId: Int
) {
    /** Exact BPE-encoded sequence + `[MASK]` positions matching `thx01.common.build_sequence`. */
    data class EncodedQuestion(
        val inputIds: LongArray,
        val attentionMask: LongArray,
        val markerPositions: IntArray
    )

    /** Greedy BPE encoding with SentencePiece `▁` space marker and `<0xXX>` byte fallback. */
    fun encode(text: String, maxTokens: Int = 512): IntArray {
        if (text.isEmpty() || maxTokens <= 0) return IntArray(0)
        // Split into whitespace-preserving chunks using SentencePiece's `▁` marker.
        val sp = text.replace(' ', '▁')
        val ids = ArrayList<Int>(sp.length)
        var i = 0
        while (i < sp.length && ids.size < maxTokens * 4) {
            val cp = sp.codePointAt(i)
            val chLen = Character.charCount(cp)
            val ch = sp.substring(i, i + chLen)
            val direct = tokenToId[ch]
            if (direct != null) {
                ids.add(direct)
            } else {
                // UTF-8 byte fallback (`<0xXX>`) for symbols/emojis/Indic chars not single-token.
                val bytes = ch.toByteArray(Charsets.UTF_8)
                for (b in bytes) {
                    val fb = byteFallbackIds[b.toInt() and 0xFF]
                    ids.add(if (fb >= 0) fb else unkId)
                }
            }
            i += chLen
        }

        // Iteratively apply the lowest-rank valid BPE merge present in `tokenToId`.
        while (ids.size > 1) {
            var bestRank = Int.MAX_VALUE
            var bestPos = -1
            var bestMergedId = -1
            for (pos in 0 until ids.size - 1) {
                val a = ids[pos]
                val b = ids[pos + 1]
                val key = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)
                val rank = merges[key] ?: continue
                if (rank < bestRank) {
                    val merged = tokenToId[idToToken[a] + idToToken[b]] ?: continue
                    bestRank = rank
                    bestPos = pos
                    bestMergedId = merged
                }
            }
            if (bestPos < 0) break
            ids[bestPos] = bestMergedId
            ids.removeAt(bestPos + 1)
        }

        val outLen = minOf(ids.size, maxTokens)
        return IntArray(outLen) { ids[it] }
    }

    /**
     * Builds the exact token sequence and `[MASK]` marker positions used during
     * THX-01 training (`thx01/common.py:build_sequence`).
     */
    fun buildSequence(
        state: String,
        qType: String,
        instruction: String,
        renderedOptions: List<String>,
        maxLen: Int = 512,
        headMaxLen: Int = 256
    ): EncodedQuestion {
        val cleanIns = instruction.replace("<mask>", " ")
        var headIds = encode("$qType question: $cleanIns", headMaxLen)

        val optIds = ArrayList<IntArray>(renderedOptions.size)
        for (opt in renderedOptions) {
            val bodyIds = encode(" " + opt.replace("<mask>", " "), 48)
            val piece = IntArray(bodyIds.size + 1)
            piece[0] = maskId
            bodyIds.copyInto(piece, 1)
            optIds.add(piece)
        }

        val totalOptLen = optIds.sumOf { it.size }
        var optBudget = headMaxLen - totalOptLen
        if (optBudget < 16) {
            val per = maxOf(4, (headMaxLen - 16) / maxOf(1, optIds.size))
            for (idx in optIds.indices) {
                if (optIds[idx].size > per) {
                    optIds[idx] = optIds[idx].copyOf(per)
                }
            }
            optBudget = headMaxLen - optIds.sumOf { it.size }
        }
        val headKeep = maxOf(8, optBudget)
        if (headIds.size > headKeep) {
            headIds = headIds.copyOf(headKeep)
        }

        val seq = LongArray(maxLen) { padId.toLong() }
        val att = LongArray(maxLen) { 0L }
        val markers = IntArray(optIds.size)
        var pos = 0

        fun emit(id: Int) {
            if (pos < maxLen) {
                seq[pos] = id.toLong()
                att[pos] = 1L
                pos++
            }
        }

        emit(bosId)
        for (id in headIds) emit(id)
        emit(eosId)
        for (i in optIds.indices) {
            markers[i] = pos.coerceAtMost(maxLen - 1)
            for (id in optIds[i]) emit(id)
        }
        emit(eosId)

        val room = (maxLen - pos - 1).coerceAtLeast(0)
        if (room > 0) {
            val stIds = encode(state.replace("<mask>", " "), room)
            for (id in stIds) emit(id)
        }
        emit(eosId)

        return EncodedQuestion(seq, att, markers)
    }

    companion object {
        private fun readU16LE(bytes: ByteArray, off: Int): Int =
            (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)

        private fun readI32LE(bytes: ByteArray, off: Int): Int =
            ByteBuffer.wrap(bytes, off, 4).order(ByteOrder.LITTLE_ENDIAN).int

        /** Internal factory for deterministic JVM unit tests without a binary file. */
        internal fun fromTables(
            vocab: List<String>,
            mergePairs: List<Pair<Int, Int>>,
            padId: Int = 0,
            eosId: Int = 1,
            bosId: Int = 2,
            unkId: Int = 3,
            maskId: Int = 4
        ): ThxTokenizer {
            val idToToken = vocab.toTypedArray()
            val tokenToId = HashMap<String, Int>(vocab.size)
            val byteFallbacks = IntArray(256) { -1 }
            for (i in idToToken.indices) {
                val s = idToToken[i]
                tokenToId.putIfAbsent(s, i)
                if (s.length == 6 && s.startsWith("<0x") && s.endsWith(">")) {
                    val code = s.substring(3, 5).toIntOrNull(16)
                    if (code != null && code in 0..255) byteFallbacks[code] = i
                }
            }
            val merges = HashMap<Long, Int>(mergePairs.size)
            for (rank in mergePairs.indices) {
                val (a, b) = mergePairs[rank]
                val key = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)
                merges.putIfAbsent(key, rank)
            }
            return ThxTokenizer(idToToken, tokenToId, merges, byteFallbacks, padId, eosId, bosId, unkId, maskId)
        }

        fun load(file: File): ThxTokenizer {
            DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { inp ->
                val header = ByteArray(9)
                inp.readFully(header)
                val magic = String(header, 0, 4, Charsets.US_ASCII)
                require(magic == "THXT") { "Invalid THXT tokenizer magic: $magic" }
                val version = header[4].toInt() and 0xFF
                require(version == 1) { "Unsupported THXT version: $version" }
                val vocabSize = readI32LE(header, 5)
                val idToToken = Array(vocabSize) { "" }
                val tokenToId = HashMap<String, Int>(vocabSize)
                val byteFallbacks = IntArray(256) { -1 }
                val lenBuf = ByteArray(2)
                for (id in 0 until vocabSize) {
                    inp.readFully(lenBuf)
                    val len = readU16LE(lenBuf, 0)
                    val sBuf = ByteArray(len)
                    inp.readFully(sBuf)
                    val s = String(sBuf, Charsets.UTF_8)
                    idToToken[id] = s
                    tokenToId.putIfAbsent(s, id)
                    if (s.length == 6 && s.startsWith("<0x") && s.endsWith(">")) {
                        val code = s.substring(3, 5).toIntOrNull(16)
                        if (code != null && code in 0..255) byteFallbacks[code] = id
                    }
                }
                val countBuf = ByteArray(4)
                inp.readFully(countBuf)
                val nMerges = readI32LE(countBuf, 0)
                val merges = HashMap<Long, Int>(nMerges)
                val pairBuf = ByteArray(8)
                for (rank in 0 until nMerges) {
                    inp.readFully(pairBuf)
                    val a = readI32LE(pairBuf, 0)
                    val b = readI32LE(pairBuf, 4)
                    val key = (a.toLong() shl 32) or (b.toLong() and 0xffffffffL)
                    merges.putIfAbsent(key, rank)
                }
                // Trailing added special token overrides (keeps exact ID parity).
                try {
                    inp.readFully(countBuf)
                    val nAdded = readI32LE(countBuf, 0)
                    val idBuf = ByteArray(4)
                    for (i in 0 until nAdded) {
                        inp.readFully(idBuf)
                        val tid = readI32LE(idBuf, 0)
                        inp.readFully(lenBuf)
                        val len = readU16LE(lenBuf, 0)
                        val sBuf = ByteArray(len)
                        inp.readFully(sBuf)
                        val s = String(sBuf, Charsets.UTF_8)
                        tokenToId[s] = tid
                        if (tid in idToToken.indices) idToToken[tid] = s
                    }
                } catch (_: Exception) {
                    // Optional trailing section.
                }
                return ThxTokenizer(
                    idToToken = idToToken,
                    tokenToId = tokenToId,
                    merges = merges,
                    byteFallbackIds = byteFallbacks,
                    padId = tokenToId["<pad>"] ?: 0,
                    eosId = tokenToId["<eos>"] ?: 1,
                    bosId = tokenToId["<bos>"] ?: 2,
                    unkId = tokenToId["<unk>"] ?: 3,
                    maskId = tokenToId["<mask>"] ?: 4
                )
            }
        }
    }
}
