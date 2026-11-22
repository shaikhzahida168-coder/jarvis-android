package com.jarvis.assistant.wake

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads the small offline speech model used to hear "Hey Jarvis".
 * It is downloaded once onto the phone (about 40 MB) and never stored in git.
 */
object VoskModel {

    /** Small English model (~40 MB). Works offline on the phone. */
    const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"

    private val _progress = MutableStateFlow("")
    /** Human-readable download status for the Settings screen. */
    val progress: StateFlow<String> = _progress

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Downloads the model in the background, but only on Wi-Fi (it's ~40 MB). */
    fun downloadOnWifiInBackground(context: Context) {
        if (isReady(context) || downloading) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (cm.activeNetwork == null || cm.isActiveNetworkMetered) return
        backgroundScope.launch { ensure(context) }
    }

    fun dir(context: Context) = File(context.filesDir, "vosk-model")

    /** True when the model is downloaded and unpacked. */
    fun isReady(context: Context) = File(dir(context), "READY").exists()

    @Volatile
    private var downloading = false

    /**
     * Downloads + unzips the model if needed. Safe to call many times.
     * Returns true when the model is ready.
     */
    suspend fun ensure(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (isReady(context)) return@withContext true
        if (downloading) return@withContext false
        downloading = true
        val zip = File(context.cacheDir, "vosk-model.zip")
        try {
            _progress.value = "Downloading wake word model…"
            val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            try {
                if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    zip.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else -1
                            if (pct != lastPct) {
                                lastPct = pct
                                _progress.value = if (pct >= 0) "Downloading wake word model… $pct%"
                                else "Downloading wake word model… ${done / 1_000_000} MB"
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            _progress.value = "Unpacking model…"
            val target = dir(context)
            target.deleteRecursively()
            target.mkdirs()
            ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    // Zip contains "vosk-model-small-en-us-0.15/..." -> drop that first folder
                    val rel = entry.name.substringAfter('/', "")
                    if (rel.isEmpty() || rel.contains("..")) continue
                    val f = File(target, rel)
                    if (entry.isDirectory) f.mkdirs()
                    else {
                        f.parentFile?.mkdirs()
                        f.outputStream().use { zin.copyTo(it) }
                    }
                }
            }
            File(target, "READY").writeText("ok")
            _progress.value = "Wake word model ready ✓"
            true
        } catch (e: Exception) {
            _progress.value = "Model download failed: ${e.message}. Check internet and try again."
            false
        } finally {
            zip.delete()
            downloading = false
        }
    }
}
