package com.minimalist.expenses.ai

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * On-demand download + lifecycle of the on-device SMS parsing model.
 *
 * The ~200MB Q4 GGUF is NOT bundled with the APK — it is fetched once from
 * Hugging Face into internal storage when the user enables AI parsing.
 */
object ModelManager {

    const val MODEL_URL =
        "https://huggingface.co/kartikaybagla/functiongemma-bank-sms-parser/resolve/main/functiongemma-270m-bank-sms-parser-Q4_K_M.gguf"
    const val MODEL_NAME = "functiongemma-270m-bank-sms-parser-Q4_K_M.gguf"

    /**
     * Drop-in filename slot for the custom Kaggle LoRA fine-tuned classifier
     * (`tools/sms-llm/export_gguf.py`). When pushed to `filesDir/models/`,
     * [activeModelFile] automatically promotes it over the generic fallback
     * and activates the compact 0-shot multi-task GBNF JSON schema.
     */
    const val TUNED_MODEL_NAME = "sms-classifier-v1-Q4_K_M.gguf"

    /**
     * THX-01 v2 non-autoregressive 3-task decision model (INT8 ONNX, ~310 MB).
     * Fine-tuned on Kaggle T4 (varanraghu/thx01-indian-sms-v2-ft) across
     * Kaggle 20k + HF flashflow-bank-sms + HF Sumeetgpt:
     *   - OOD real-30 direction: 100.0% (0.0% non-txn FPR)
     *   - OOD real-30 payment mode: 96.0%
     *   - OOD real-30 9-category: 88.24%
     */
    const val THX_MODEL_URL =
        "https://huggingface.co/varanraghu/thx01-indian-sms/resolve/main/thx01-v2-int8.onnx"
    const val THX_MODEL_NAME = "thx01-v2-int8.onnx"
    const val THX_TOKENIZER_URL =
        "https://huggingface.co/varanraghu/thx01-indian-sms/resolve/main/thx_tokenizer.bin"
    const val THX_TOKENIZER_NAME = "thx_tokenizer.bin"

    fun thxModelFile(context: Context): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, THX_MODEL_NAME)

    fun thxTokenizerFile(context: Context): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, THX_TOKENIZER_NAME)

    fun hasThxModel(context: Context): Boolean {
        val m = File(File(context.filesDir, "models"), THX_MODEL_NAME)
        val t = File(File(context.filesDir, "models"), THX_TOKENIZER_NAME)
        return m.exists() && m.length() > MIN_BYTES && t.exists() && t.length() > 1_000_000L
    }

    /** Downloads THX-01 v2 INT8 ONNX + THXT tokenizer atomically into `filesDir/models/`. */
    suspend fun downloadThx(
        context: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val tokOk = downloadFile(THX_TOKENIZER_URL, thxTokenizerFile(context), minBytes = 1_000_000L) { _, _ -> }
        if (!tokOk) return@withContext false
        downloadFile(THX_MODEL_URL, thxModelFile(context), minBytes = MIN_BYTES, onProgress = onProgress)
    }

    private suspend fun downloadFile(
        urlStr: String,
        dest: File,
        minBytes: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val tmp = File(dest.parent, "${dest.name}.tmp")
        try {
            tmp.delete()
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "minimalist-expenses/2.0")
            }
            conn.connect()
            if (conn.responseCode !in 200..299) return@withContext false
            val total = conn.contentLengthLong
            var done = 0L
            var lastEmit = -1L
            onProgress(0L, total)
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastEmit > 512 * 1024) {
                            lastEmit = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            onProgress(done, total)
            if (tmp.length() < minBytes) {
                tmp.delete()
                return@withContext false
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                return@withContext false
            }
            true
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            Log.e("Expenses", "download failed (${dest.name}): ${e.message}")
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** True when the custom fine-tuned multi-task classifier GGUF is installed. */
    fun hasTunedModel(context: Context): Boolean {
        val f = File(File(context.filesDir, "models"), TUNED_MODEL_NAME)
        return f.exists() && f.length() > MIN_BYTES
    }

    /** Active model file: prefers custom fine-tuned classifier over legacy fallback. */
    fun activeModelFile(context: Context): File {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val tuned = File(dir, TUNED_MODEL_NAME)
        return if (tuned.exists() && tuned.length() > MIN_BYTES) tuned else File(dir, MODEL_NAME)
    }

    /** Lowercase hex SHA-256 checksum for verifying custom GGUF integrity. */
    fun sha256Of(file: File): String? = try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        null
    }

    /**
     * Superseded generic instruct model (shipped in v2.0). Same 270M class,
     * but not bank-tuned. Removed on sight — same filename family, different
     * weights — so it can never orphan ~241MB next to the new file.
     */
    const val LEGACY_MODEL_NAME = "functiongemma-270m-it-Q4_K_M.gguf"

    /** Deletes the superseded model + its tmp file, if present. Idempotent, instant (unlink). */
    fun deleteLegacy(context: Context) {
        val dir = File(context.filesDir, "models")
        File(dir, LEGACY_MODEL_NAME).delete()
        File(dir, "$LEGACY_MODEL_NAME.tmp").delete()
    }

    /** Sanity floor: anything smaller is a truncated download, never load it. */
    private const val MIN_BYTES = 50L * 1024 * 1024

    fun modelFile(context: Context): File =
        File(File(context.filesDir, "models").apply { mkdirs() }, MODEL_NAME)

    fun isDownloaded(context: Context): Boolean {
        deleteLegacy(context)
        val active = activeModelFile(context)
        return active.exists() && active.length() > MIN_BYTES
    }

    fun modelReady(context: Context): Boolean {
        deleteLegacy(context)
        return activeModelFile(context).exists()
    }

    fun downloadedBytes(context: Context): Long {
        val f = File(File(context.filesDir, "models"), MODEL_NAME)
        return if (f.exists()) f.length() else 0L
    }

    /**
     * Streams the model to disk, calling [onProgress] with (downloaded, total).
     * Total may be -1 when the server omits Content-Length. Cancellable via
     * coroutine cancellation. Returns true only for a complete, sane file.
     */
    suspend fun download(
        context: Context,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val dest = modelFile(context)
        deleteLegacy(context)
        val tmp = File(dest.parent, "$MODEL_NAME.tmp")
        try {
            tmp.delete()
            conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "minimalist-expenses/1.0")
            }
            conn.connect()
            if (conn.responseCode !in 200..299) {
                Log.e("Expenses", "model download http ${conn.responseCode}")
                return@withContext false
            }
            val total = conn.contentLengthLong
            var done = 0L
            var lastEmit = -1L
            onProgress(0L, total)
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastEmit > 512 * 1024) {
                            lastEmit = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            onProgress(done, total)
            if (tmp.length() < MIN_BYTES) {
                Log.e("Expenses", "model download truncated: ${tmp.length()}")
                tmp.delete()
                return@withContext false
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                Log.e("Expenses", "model rename failed")
                tmp.delete()
                return@withContext false
            }
            Log.i("Expenses", "model downloaded: ${dest.length()}")
            true
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            Log.e("Expenses", "model download failed: ${e.message}")
            return@withContext false
        } finally {
            conn?.disconnect()
        }
    }

    fun delete(context: Context) {
        File(File(context.filesDir, "models"), MODEL_NAME).delete()
        File(File(context.filesDir, "models"), "$MODEL_NAME.tmp").delete()
        deleteLegacy(context)
    }
}
