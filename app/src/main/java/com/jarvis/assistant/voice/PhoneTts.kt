package com.jarvis.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline/backup voice using Android's built-in TextToSpeech.
 * We ask for Google's engine ("Speech Services by Google"); if it's not
 * installed Android automatically uses the phone's default engine.
 */
class PhoneTts(context: Context) {

    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val startCallbacks = ConcurrentHashMap<String, () -> Unit>()

    /** India voices (English + Hindi) found on this phone. */
    private val _voices = MutableStateFlow<List<Voice>>(emptyList())
    val voices: StateFlow<List<Voice>> = _voices

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext, { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }, "com.google.android.tts")

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { startCallbacks.remove(utteranceId)?.invoke() }
            override fun onDone(utteranceId: String?) { pending.remove(utteranceId)?.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { pending.remove(utteranceId)?.complete(Unit) }
            override fun onError(utteranceId: String?, errorCode: Int) { pending.remove(utteranceId)?.complete(Unit) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { pending.remove(utteranceId)?.complete(Unit) }
        })
    }

    /** Waits for the engine to start and loads the list of India voices. */
    suspend fun awaitReady(): Boolean {
        val ok = ready.await()
        if (ok && _voices.value.isEmpty()) {
            _voices.value = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
                .filter { it.locale.country == "IN" && it.locale.language in listOf("en", "hi") }
                .sortedBy { it.name }
        }
        return ok
    }

    /**
     * Best guess at a male Indian voice.
     * 1) a voice whose name/features say "male"
     * 2) Google voices commonly male on Android (names vary by phone/version)
     * 3) any Indian English voice, then any Indian voice.
     * Offline ("local") voices are preferred so it works without internet.
     */
    fun autoPickMale(): Voice? {
        val list = _voices.value.sortedBy { if (it.isNetworkConnectionRequired) 1 else 0 }
        list.firstOrNull {
            val info = (it.name + " " + it.features.orEmpty().joinToString(" ")).lowercase()
            info.contains("male") && !info.contains("female")
        }?.let { return it }
        val likelyMale = listOf("en-in-x-ene", "en-in-x-end", "hi-in-x-hie", "hi-in-x-hid")
        for (prefix in likelyMale) list.firstOrNull { it.name.startsWith(prefix) }?.let { return it }
        return list.firstOrNull { it.locale.language == "en" } ?: list.firstOrNull()
    }

    private var currentVoiceName: String? = null

    /**
     * Speaks [text] and waits until it's finished. [voiceName] "" = auto.
     * [onSoundStart] is called the moment sound begins (for timing).
     */
    suspend fun speak(
        text: String,
        voiceName: String,
        rate: Float = 1.05f,
        pitch: Float = 0.85f,
        onSoundStart: () -> Unit = {},
    ) {
        if (!awaitReady()) return
        val voice = _voices.value.firstOrNull { it.name == voiceName } ?: autoPickMale()
        // Only switch voice when it changes (switching is slow on some phones).
        if (voice != null && voice.name != currentVoiceName) {
            tts.voice = voice
            currentVoiceName = voice.name
        } else if (voice == null && currentVoiceName == null) {
            tts.language = Locale("en", "IN")
            currentVoiceName = ""
        }
        tts.setPitch(pitch)
        tts.setSpeechRate(rate)

        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Unit>()
        pending[id] = done
        startCallbacks[id] = onSoundStart
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        // Safety timeout so we never hang forever.
        withTimeoutOrNull(30_000) { done.await() }
    }

    fun stop() {
        tts.stop()
        pending.values.forEach { it.complete(Unit) }
        pending.clear()
    }
}
