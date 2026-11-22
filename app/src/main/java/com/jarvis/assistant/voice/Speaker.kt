package com.jarvis.assistant.voice

import android.content.Context
import com.jarvis.assistant.data.AppSettings

/**
 * Jarvis's mouth: the phone's own text-to-speech, which starts talking
 * instantly (no internet needed). Pick the voice, speed and depth in Settings.
 */
class Speaker(context: Context, private val settings: AppSettings) {

    companion object {
        /** What Jarvis says after "Hey Jarvis". */
        const val GREETING = "Ji sir?"
    }

    val phoneTts = PhoneTts(context)

    /** How long the last reply took until sound started (ms), for the timing info. */
    var lastFirstSoundMs: Long = 0
        private set

    /** Speaks [text] and waits until it's finished. */
    suspend fun speak(text: String) {
        if (text.isBlank()) return
        val start = System.currentTimeMillis()
        phoneTts.speak(text, settings.phoneVoice, settings.speechRate, settings.speechPitch) {
            lastFirstSoundMs = System.currentTimeMillis() - start
        }
    }

    fun stop() = phoneTts.stop()
}
