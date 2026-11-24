package com.jarvis.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that keeps the microphone open and waits for "Hey Claude" / "Claude".
 *
 * It uses the phone's own speech recognizer in a loop. When a transcript contains a wake phrase,
 * the words after it are the command ("Hey Claude, turn on the flashlight"). If nothing follows,
 * Jarvis chimes and listens for the command.
 */
class WakeWordService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var errorStreak = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Speaker.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs(this).wakeListenerEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification("Say \"Hey Claude\""),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
        if (!running) {
            running = true
            listen()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    private fun listen() {
        if (!running) return
        if (AssistantState.busy.value) {
            // A command is running and owns the microphone; check again shortly.
            handler.postDelayed({ listen() }, 700)
            return
        }
        val r = recognizer ?: VoiceListener.createRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { errorStreak = 0 }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {}

            override fun onError(error: Int) {
                // NO_MATCH / SPEECH_TIMEOUT are normal (silence). Back off on real errors.
                val delay = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 100L
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                        recognizer?.destroy(); recognizer = null; 1000L
                    }
                    else -> { errorStreak++; (1000L * errorStreak).coerceAtMost(15_000L) }
                }
                handler.postDelayed({ listen() }, delay)
            }

            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val hit = heard.firstNotNullOfOrNull { matchWake(it) }
                if (hit == null) {
                    handler.post { listen() }
                    return
                }
                // Release the mic before the command flow opens its own recognizer.
                recognizer?.destroy(); recognizer = null
                val onDone: () -> Unit = { handler.postDelayed({ listen() }, 500) }
                if (hit.isBlank()) {
                    CommandRunner.listenAndRun(this@WakeWordService, onDone)
                } else {
                    CommandRunner.chime()
                    CommandRunner.run(this@WakeWordService, hit, onDone)
                }
            }
        })
        try {
            r.startListening(VoiceListener.recognizerIntent(this, completeSilenceMs = 800))
        } catch (e: Exception) {
            recognizer?.destroy(); recognizer = null
            handler.postDelayed({ listen() }, 2000)
        }
    }

    /** Returns the command after the wake phrase ("" if none), or null if no wake phrase was said. */
    private fun matchWake(transcript: String): String? {
        val t = " " + transcript.lowercase().replace(Regex("[^\\p{L}\\p{N}' ]"), " ")
            .replace(Regex("\\s+"), " ").trim() + " "
        for (w in Prefs(this).wakeWordList()) {
            val idx = t.indexOf(" $w ")
            if (idx >= 0) return t.substring(idx + w.length + 2).trim()
        }
        return null
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Wake word listener", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_assistant)
            .setContentTitle("Jarvis is listening")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "wake"
        private const val NOTIF_ID = 1
        private const val ACTION_STOP = "stop"

        fun start(context: Context) {
            Prefs(context).wakeListenerEnabled = true
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
        }

        fun stop(context: Context) {
            Prefs(context).wakeListenerEnabled = false
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }
}
