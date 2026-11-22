package com.jarvis.assistant.voice

import android.content.Context
import android.util.Log
import com.jarvis.assistant.brain.GeminiClient
import com.jarvis.assistant.brain.GeminiException
import com.jarvis.assistant.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Jarvis's mouth. Order of preference:
 *   1. Saved audio on the phone (instant, for short common phrases)
 *   2. Gemini TTS (the nice JARVIS-style male voice)
 *   3. Android TextToSpeech (works offline, robotic but reliable)
 */
class Speaker(context: Context, private val settings: AppSettings) {

    companion object {
        private const val TAG = "JarvisSpeaker"

        /** What Jarvis says after "Hey Jarvis". */
        const val GREETING = "Ji sir, bataiye."

        /** Phrases prepared in advance so they play instantly. */
        val COMMON_PHRASES = listOf(
            "Ji sir.", "Ho gaya.", "Done.", "Opening…", "Ek second, sir.",
            "Sorry sir, samajh nahi aaya.", "Ji sir, bataiye.",
        )

        /** Change this to throw away all saved audio (e.g. after fixing the voice prompt). */
        private const val CACHE_VERSION = "v2"

        /** Any reply this short is also saved, since short replies repeat a lot. */
        private const val CACHE_MAX_CHARS = 40
    }

    val phoneTts = PhoneTts(context)
    private val player = PcmPlayer()
    private val cacheDir = File(context.filesDir, "tts_cache").apply {
        // Delete audio saved by older versions (it had the style instructions spoken in it).
        val marker = File(this, ".version")
        if (!marker.exists() || marker.readText() != CACHE_VERSION) {
            deleteRecursively()
            mkdirs()
            runCatching { marker.writeText(CACHE_VERSION) }
        }
        mkdirs()
    }

    /** Last reason Gemini voice failed (shown in Settings when testing). */
    var lastError: String? = null
        private set

    /** How long the last reply took until the first sound (ms). For the timing info in the chat. */
    var lastFirstSoundMs: Long = 0
        private set

    /**
     * When Gemini's voice fails (slow/no internet), we skip it for 2 minutes and
     * use the phone voice straight away, so you don't wait for timeouts every time.
     */
    @Volatile
    private var skipGeminiUntil = 0L

    /** Speaks [text]. Never throws; falls back to the phone voice if needed. */
    suspend fun speak(text: String) {
        if (text.isBlank()) return
        val started = System.currentTimeMillis()
        lastFirstSoundMs = 0
        val ok = try {
            val geminiResting = System.currentTimeMillis() < skipGeminiUntil
            // "Fast mode": phone voice for everything except saved phrases.
            if ((settings.replyVoice == AppSettings.REPLY_VOICE_PHONE || geminiResting) && !isCached(text)) {
                false
            } else {
                speakWithGemini(text, started)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e.message
            Log.w(TAG, "Gemini voice failed, using phone voice: ${e.message}")
            if (lastFirstSoundMs == 0L) skipGeminiUntil = System.currentTimeMillis() + 2 * 60_000
            false
        }
        if (!ok) {
            lastFirstSoundMs = System.currentTimeMillis() - started
            speakWithPhone(text)
        }
    }

    /**
     * For short phrases that must play INSTANTLY (the "Hey Jarvis" greeting):
     * the saved Jarvis voice if it's ready, otherwise the phone voice. Never waits for the internet.
     */
    suspend fun speakQuick(text: String) {
        val cached = if (settings.apiKey.isNotBlank()) withContext(Dispatchers.IO) { readCache(cacheFile(text)) } else null
        if (cached != null) player.play(cached.pcm, cached.sampleRate) else speakWithPhone(text)
    }

    /** Uses only the Android voice (also used by the "Test phone voice" button). */
    suspend fun speakWithPhone(text: String) = phoneTts.speak(text, settings.phoneVoice)

    /**
     * Plays from cache, or STREAMS from Gemini (sound starts with the first piece).
     * Returns false only if there's no API key; throws on network/API errors.
     */
    suspend fun speakWithGemini(text: String, started: Long = System.currentTimeMillis()): Boolean {
        if (settings.apiKey.isBlank()) {
            lastError = "No API key"
            return false
        }
        val file = cacheFile(text)
        val cached = withContext(Dispatchers.IO) { readCache(file) }
        if (cached != null) {
            lastFirstSoundMs = System.currentTimeMillis() - started
            player.play(cached.pcm, cached.sampleRate)
            return true
        }

        var full: TtsAudio? = null
        var complete = true
        player.playStreaming { feed ->
            full = streamWithFallback(text) { pcm, rate ->
                if (lastFirstSoundMs == 0L) lastFirstSoundMs = System.currentTimeMillis() - started
                val keepGoing = feed(pcm, rate)
                if (!keepGoing) complete = false
                keepGoing
            }
        }
        // Save short replies for next time (only if we got the whole sentence).
        val audio = full
        if (audio != null && complete && text.length <= CACHE_MAX_CHARS) {
            withContext(Dispatchers.IO) { writeCache(file, audio) }
        }
        lastError = null
        return true
    }

    /** Downloads and saves all COMMON_PHRASES. Returns how many are ready. */
    suspend fun prepareCommonPhrases(): Int {
        var count = 0
        for (p in COMMON_PHRASES) {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val file = cacheFile(p)
                    if (readCache(file) == null) {
                        val audio = streamWithFallback(p) { _, _ -> true }
                        writeCache(file, audio)
                    }
                }.onFailure { lastError = it.message }.isSuccess
            }
            if (ok) count++
        }
        return count
    }

    fun stop() {
        player.stop()
        phoneTts.stop()
    }

    /**
     * Streams speech from your voice model; if Google says it's busy (503) before
     * any sound arrived, tries the backup voice model. Blocking.
     */
    private fun streamWithFallback(text: String, onAudio: (ByteArray, Int) -> Boolean): TtsAudio {
        var last: GeminiException? = null
        for (model in GeminiClient.orderByHealth(settings.ttsModels())) {
            var gotAudio = false
            try {
                val audio = GeminiTts.stream(settings.apiKey, model, settings.voiceName, settings.stylePrompt, text) { pcm, rate ->
                    gotAudio = true
                    onAudio(pcm, rate)
                }
                GeminiClient.markHealthy(model)
                return audio
            } catch (e: GeminiException) {
                last = e
                if (gotAudio || !e.tryAnotherModel) throw e
                GeminiClient.markBusy(model)
                Log.w(TAG, "$model busy (${e.message}), trying next voice model")
            }
        }
        throw last ?: GeminiException("No voice model available.")
    }

    // ---------- cache helpers ----------

    private fun isCached(text: String) = cacheFile(text).exists()

    /** File name depends on text + voice + style + model, so changing the voice re-records. */
    private fun cacheFile(text: String): File {
        // "v2": audio saved by older versions (which read the style aloud) is ignored.
        val key = listOf(CACHE_VERSION, text.trim().lowercase(), settings.voiceName, settings.stylePrompt, settings.ttsModel)
            .joinToString("|")
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
        return File(cacheDir, "$hash.pcm")
    }

    // File format: 4-byte sample rate, then the raw PCM bytes.
    private fun readCache(file: File): TtsAudio? = runCatching {
        if (!file.exists()) return null
        DataInputStream(file.inputStream().buffered()).use { input ->
            val rate = input.readInt()
            TtsAudio(input.readBytes(), rate)
        }
    }.getOrNull()

    private fun writeCache(file: File, audio: TtsAudio) {
        runCatching {
            DataOutputStream(file.outputStream().buffered()).use { out ->
                out.writeInt(audio.sampleRate)
                out.write(audio.pcm)
            }
        }
    }

    /** Deletes saved audio (e.g. after changing the voice). */
    fun clearCache() {
        cacheDir.listFiles()?.forEach { it.delete() }
    }
}
