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
        val f = modelFile(context)
        return f.exists() && f.length() > MIN_BYTES
    }

    /**
     * Presence gate for the resync LLM-primary path (AI-PARSER item) and the
     * live-receiver enqueue check.
     *
     * Choice: `exists()`-based, mirroring the long-standing convention in
     * `SmsBackfill.resync` and `SmsReceiver`/`AiParseWorker` (which all gate on
     * `modelFile(...).exists()`), so introducing the missing-model flag changes
     * no previously-working behavior. Distinct from [isDownloaded], which
     * additionally enforces the [MIN_BYTES] sanity floor: a truncated file that
     * exists but fails the floor can still be "ready" here yet unusable for
     * inference — that failure surfaces per-SMS as an LLM `Error` verdict with
     * regex fallback (see `SmsBackfill.resyncPaged`), never as a crash.
     */
    fun modelReady(context: Context): Boolean {
        deleteLegacy(context)
        return modelFile(context).exists()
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
