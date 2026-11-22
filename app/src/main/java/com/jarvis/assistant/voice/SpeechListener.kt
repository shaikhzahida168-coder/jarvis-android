package com.jarvis.assistant.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A real problem with listening (not just "you said nothing"). */
class ListenException(message: String) : Exception(message)

/**
 * Wraps Android's SpeechRecognizer into one simple call:
 *     val text = listener.listen("en-IN")   // null if nothing was heard
 * Must be called from the main thread.
 */
class SpeechListener(private val context: Context) {

    /** Called with the microphone loudness (0..1) so the UI can animate. */
    var onLevel: (Float) -> Unit = {}

    /** All of the recogniser's guesses for the last result (best first), for the corrector. */
    var lastAlternatives: List<String> = emptyList()
        private set

    /** Called with partial words while you are still speaking. */
    var onPartial: (String) -> Unit = {}

    private val mainHandler = Handler(Looper.getMainLooper())

    // Google's recognizer understands Indian English + Hindi best,
    // so we prefer it when it's installed. Otherwise we use the phone default.
    private val googleService = ComponentName(
        "com.google.android.googlequicksearchbox",
        "com.google.android.voicesearch.serviceapi.GoogleRecognitionService",
    )

    private fun createRecognizer(): SpeechRecognizer {
        val services = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        val hasGoogle = services.any {
            it.serviceInfo.packageName == googleService.packageName && it.serviceInfo.name == googleService.className
        }
        return if (hasGoogle) {
            SpeechRecognizer.createSpeechRecognizer(context, googleService)
        } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            throw ListenException("No speech recognizer found. Please install/update the Google app.")
        }
    }

    /**
     * Listens once. Returns the text, or null if nothing understandable was said.
     * Throws ListenException for real errors (no permission, no internet...).
     */
    /**
     * [earlyAccept]: if a partial result already is a complete command (e.g. "torch on karo"),
     * and it stays the same for a moment, we stop listening right away instead of waiting
     * ~1 second for the silence. That makes simple commands feel instant.
     */
    suspend fun listen(language: String, earlyAccept: ((String) -> Boolean)? = null): String? = suspendCancellableCoroutine { cont ->
        val recognizer = try {
            createRecognizer()
        } catch (e: Exception) {
            cont.resumeWithException(e as? ListenException ?: ListenException(e.message ?: "Recognizer error"))
            return@suspendCancellableCoroutine
        }

        lastAlternatives = emptyList()
        var finished = false
        var lastPartial: String? = null
        var earlyRunnable = Runnable {}
        fun finish(text: String?, error: Exception? = null) {
            if (finished) return
            finished = true
            mainHandler.removeCallbacks(earlyRunnable)
            onLevel(0f)
            recognizer.destroy()
            if (!cont.isActive) return
            if (error != null) cont.resumeWithException(error) else cont.resume(text)
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                lastAlternatives = list.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
                finish(list?.firstOrNull()?.trim()?.ifBlank { null })
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (text.isBlank()) return
                onPartial(text)
                if (earlyAccept != null && earlyAccept(text)) {
                    lastPartial = text
                    mainHandler.removeCallbacks(earlyRunnable)
                    earlyRunnable = Runnable {
                        if (!finished && lastPartial == text) {
                            lastAlternatives = listOf(text)
                            recognizer.cancel()
                            finish(text)
                        }
                    }
                    mainHandler.postDelayed(earlyRunnable, 300)
                } else {
                    lastPartial = null
                    mainHandler.removeCallbacks(earlyRunnable)
                }
            }

            override fun onError(error: Int) {
                when (error) {
                    // "Didn't hear / understand anything" -> not an error, just empty.
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    12 /* ERROR_LANGUAGE_NOT_SUPPORTED */,
                    13 /* ERROR_LANGUAGE_UNAVAILABLE */ -> finish(null)
                    else -> finish(null, ListenException(errorText(error)))
                }
            }

            override fun onRmsChanged(rmsdB: Float) {
                // rmsdB is roughly -2 (quiet) .. 10 (loud). Convert to 0..1.
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5) // several guesses for the corrector
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            // Ask the recognizer to finish sooner after you stop talking
            // (some phones ignore these hints, but they help on many).
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
        }
        recognizer.startListening(intent)

        // If the coroutine is cancelled (you tapped stop), stop the mic.
        cont.invokeOnCancellation {
            mainHandler.post {
                if (!finished) {
                    finished = true
                    onLevel(0f)
                    recognizer.cancel()
                    recognizer.destroy()
                }
            }
        }
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "No internet for speech recognition."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again."
        SpeechRecognizer.ERROR_AUDIO -> "Microphone error."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer stopped. Try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech server error."
        else -> "Speech recognition error ($code)."
    }
}
