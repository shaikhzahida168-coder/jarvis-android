package com.jarvis.assistant.wake

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.Phase
import com.jarvis.assistant.R
import com.jarvis.assistant.service.Foreground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * Phase 5: listens for "Hey Jarvis" all the time, fully offline (Vosk).
 * Runs as a foreground service with a notification, so Android keeps it alive.
 * While Jarvis is busy it also listens for "stop" to cancel.
 * Battery saver: only listens while the screen is on or the phone is charging.
 */
class WakeWordService : Service(), RecognitionListener {

    companion object {
        private const val TAG = "JarvisWake"
        private const val CHANNEL_ID = "jarvis_wake"
        private const val NOTIFICATION_ID = 2
        private const val ACTION_STOP_SERVICE = "com.jarvis.assistant.STOP_WAKE"

        @Volatile
        var isRunning = false
            private set

        /** Starts the service. Returns false if Android refused (e.g. right after boot). */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Could not start wake word service: ${e.message}")
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** Starts only if you turned "Hey Jarvis" on and the model is downloaded. */
        fun startIfEnabled(context: Context, fromBoot: Boolean = false) {
            if (isRunning || !Assistant.settings.wakeEnabled || !VoskModel.isReady(context)) return
            if (!start(context) && fromBoot) BootReceiver.showTapToStartNotification(context)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var listening = false
    private var beeper: ToneGenerator? = null
    private var screenOn = true
    private var charging = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        if (!Foreground.startWithMic(this, NOTIFICATION_ID, buildNotification())) {
            // Android 14+/15 may refuse microphone services started in the background
            // (e.g. right after a reboot). Ask for one tap instead of crashing.
            BootReceiver.showTapToStartNotification(this)
            stopSelf()
            return
        }

        screenOn = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        charging = (getSystemService(BATTERY_SERVICE) as BatteryManager).isCharging
        registerReceiver(powerReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        })

        // Load the model (takes a second or two) off the main thread.
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val m = Model(VoskModel.dir(this@WakeWordService).absolutePath)
                    // Only these words are listened for: much more accurate and light.
                    val grammar = "[\"hey jarvis\", \"jarvis\", \"stop\", \"[unk]\"]"
                    model = m
                    recognizer = Recognizer(m, 16000f, grammar)
                }.onFailure { Log.e(TAG, "Model load failed", it) }.isSuccess
            }
            Log.i(TAG, "wake word model loaded: $loaded")
            if (!loaded) {
                stopSelf()
                return@launch
            }
            updateListening()
            // Pause the wake word while Jarvis itself is listening (they can't share the mic).
            Assistant.status.collect { updateListening() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            Assistant.settings.wakeEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        runCatching { unregisterReceiver(powerReceiver) }
        stopMic()
        runCatching { recognizer?.close() }
        runCatching { model?.close() }
        runCatching { beeper?.release() }
        scope.cancel()
        super.onDestroy()
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> screenOn = true
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                Intent.ACTION_POWER_CONNECTED -> charging = true
                Intent.ACTION_POWER_DISCONNECTED -> charging = false
            }
            updateListening()
        }
    }

    /** Decides whether the mic should be on right now. */
    private fun updateListening() {
        if (recognizer == null) return
        val batteryOk = !Assistant.settings.wakeBatterySaver || screenOn || charging
        val jarvisNeedsMic = Assistant.status.value.phase == Phase.LISTENING
        val shouldListen = batteryOk && !jarvisNeedsMic
        if (shouldListen && !listening) startMic() else if (!shouldListen && listening) stopMic()
    }

    private fun startMic() {
        val rec = recognizer ?: return
        try {
            rec.reset()
            speech = SpeechService(rec, 16000f).also { it.startListening(this) }
            listening = true
        } catch (e: Exception) {
            Log.e(TAG, "Mic start failed", e)
            listening = false
        }
    }

    private fun stopMic() {
        runCatching { speech?.stop() }
        runCatching { speech?.shutdown() }
        speech = null
        listening = false
    }

    // ---------------- Vosk callbacks (run on the main thread) ----------------

    override fun onResult(hypothesis: String?) = handle(hypothesis, "text")
    override fun onFinalResult(hypothesis: String?) = handle(hypothesis, "text")
    override fun onPartialResult(hypothesis: String?) {
        // React to "stop" quickly while Jarvis is working.
        val text = runCatching { JSONObject(hypothesis ?: "").optString("partial") }.getOrDefault("")
        // (Ignored while Jarvis itself is speaking, so its own voice can't stop it.)
        if (Assistant.isBusy && text.contains("stop") && Assistant.status.value.phase != Phase.SPEAKING) {
            Assistant.stop()
            recognizer?.reset()
        }
    }

    private fun handle(hypothesis: String?, key: String) {
        val text = runCatching { JSONObject(hypothesis ?: "").optString(key) }.getOrDefault("")
        if (text.isBlank()) return
        Log.d(TAG, "heard: $text")
        if (text.contains("jarvis") && !Assistant.isBusy) {
            // Short beep so you know Jarvis is listening, then start a normal turn.
            runCatching {
                val tone = beeper ?: ToneGenerator(AudioManager.STREAM_MUSIC, 60).also { beeper = it }
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            }
            stopMic() // free the microphone for the real speech recognizer
            Assistant.start()
        } else if (text.contains("stop") && Assistant.isBusy && Assistant.status.value.phase != Phase.SPEAKING) {
            Assistant.stop()
        }
    }

    override fun onError(exception: Exception?) {
        Log.e(TAG, "Vosk error", exception)
        stopMic()
        updateListening()
    }

    override fun onTimeout() {
        stopMic()
        updateListening()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Hey Jarvis", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 3, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP_SERVICE), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Listening for \"Hey Jarvis\"")
            .setContentText("Works offline. Say \"stop\" to cancel Jarvis.")
            .setContentIntent(open)
            .addAction(0, "Turn off", stop)
            .setOngoing(true)
            .build()
    }
}
