package com.jarvis.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID

/** Text-to-speech wrapper whose speak() suspends until the sentence has been spoken. */
object Speaker {
    private var tts: TextToSpeech? = null
    private val ready = CompletableDeferred<Boolean>()
    private val pending = mutableMapOf<String, CompletableDeferred<Unit>>()

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) { complete(id) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String) { complete(id) }
                    override fun onError(id: String, errorCode: Int) { complete(id) }
                })
            }
            ready.complete(status == TextToSpeech.SUCCESS)
        }
    }

    private fun complete(id: String) {
        synchronized(pending) { pending.remove(id) }?.complete(Unit)
    }

    suspend fun speak(text: String) {
        if (text.isBlank()) return
        if (withTimeoutOrNull(5_000) { ready.await() } != true) return
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        synchronized(pending) { pending[id] = done }
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, id)
        // Rough upper bound so a stuck engine can never hang the assistant.
        withTimeoutOrNull(5_000L + text.length * 120L) { done.await() }
    }

    fun stop() {
        tts?.stop()
    }
}
