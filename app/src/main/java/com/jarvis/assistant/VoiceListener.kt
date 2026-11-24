package com.jarvis.assistant

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** One-shot speech recognition. Returns the best transcript, or null on silence / error. */
object VoiceListener {

    /**
     * Creates a recognizer backed by a real speech service. When Jarvis is the default assistant,
     * Android may point the system default at Jarvis's own placeholder service, so we pick
     * another installed recognizer explicitly (Google's first).
     */
    fun createRecognizer(context: Context): SpeechRecognizer {
        val pm = context.packageManager
        val services = pm.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
            .map { it.serviceInfo }
            .filter { it.packageName != context.packageName }
        val preferred = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts", "com.google.android.as")
        val pick = services.sortedBy { s -> preferred.indexOf(s.packageName).let { if (it < 0) 99 else it } }.firstOrNull()
        if (pick != null) {
            return SpeechRecognizer.createSpeechRecognizer(context, ComponentName(pick.packageName, pick.name))
        }
        if (android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        }
        return SpeechRecognizer.createSpeechRecognizer(context)
    }

    fun recognizerIntent(context: Context, completeSilenceMs: Long = 1500): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, completeSilenceMs)
        }

    suspend fun listenOnce(context: Context, onReady: (() -> Unit)? = null): String? =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val recognizer = createRecognizer(context.applicationContext)
                var finished = false
                fun finish(result: String?) {
                    if (finished) return
                    finished = true
                    Handler(Looper.getMainLooper()).post { recognizer.destroy() }
                    if (cont.isActive) cont.resume(result)
                }
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { onReady?.invoke() }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) { finish(null) }
                    override fun onResults(results: Bundle?) {
                        finish(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { finish(null) } }
                recognizer.startListening(recognizerIntent(context))
            }
        }
}
