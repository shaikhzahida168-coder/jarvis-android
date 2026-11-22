package com.jarvis.assistant.voice

import android.content.Context
import android.util.Log
import com.jarvis.assistant.data.AppSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * Jarvis's mouth.
 *  - Phone voice: starts instantly, works offline, handles Hinglish.
 *  - AI voice (Groq Orpheus): natural, Jarvis-like English voice; falls back to the
 *    phone voice if it is slow or fails.
 * While speaking it can listen for you to interrupt (barge-in).
 */
class Speaker(context: Context, private val settings: AppSettings) {

    companion object {
        private const val TAG = "JarvisSpeaker"
        /** What Jarvis says after "Hey Jarvis". */
        const val GREETING = "Ji sir?"
    }

    val phoneTts = PhoneTts(context)
    val aiVoice = OrpheusTts(File(context.cacheDir, "ai_voice"))
    val sounds = JarvisSounds(context)

    /** How long the last reply took until sound started (ms), for the timing info. */
    var lastFirstSoundMs: Long = 0
        private set

    /** Last AI-voice problem (shown in Settings). */
    var lastAiVoiceError: String? = null
        private set

    /**
     * Speaks [text] and waits until it's finished.
     * Returns true if YOU interrupted by speaking (then Jarvis should listen).
     */
    suspend fun speak(text: String, allowInterrupt: Boolean = settings.interruptByVoice): Boolean {
        if (text.isBlank()) return false
        val start = System.currentTimeMillis()
        val soundStarted = CompletableDeferred<Unit>()
        return coroutineScope {
            val speaking = async { say(text, start) { soundStarted.complete(Unit) } }
            var interrupted = false
            val watcher = if (allowInterrupt) launch {
                // Only start listening once Jarvis is audible, so the background level
                // we learn includes Jarvis's own (echo-cancelled) voice.
                soundStarted.await()
                if (BargeIn.waitForVoice()) {
                    interrupted = true
                    stop()
                    speaking.cancel()
                }
            } else null
            runCatching { speaking.await() }
            watcher?.cancel()
            interrupted
        }
    }

    private suspend fun say(text: String, start: Long, onSound: () -> Unit) {
        if (settings.voiceEngine == AppSettings.VOICE_AI && settings.groqKey.isNotBlank()) {
            try {
                val pcm = withTimeout(5_000) {
                    withContext(Dispatchers.IO) { aiVoice.fetch(settings.groqKey, settings.aiVoice, text) }
                }
                lastAiVoiceError = null
                aiVoice.play(pcm) { lastFirstSoundMs = System.currentTimeMillis() - start; onSound() }
                return
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) {
                    lastAiVoiceError = "AI voice was slow, used phone voice"
                } else throw e
            } catch (e: Exception) {
                lastAiVoiceError = e.message
                Log.w(TAG, "AI voice failed: ${e.message}")
            }
        }
        phoneTts.speak(text, settings.phoneVoice, settings.speechRate, settings.speechPitch) {
            lastFirstSoundMs = System.currentTimeMillis() - start
            onSound()
        }
    }

    fun stop() {
        phoneTts.stop()
        aiVoice.stop()
    }
}
