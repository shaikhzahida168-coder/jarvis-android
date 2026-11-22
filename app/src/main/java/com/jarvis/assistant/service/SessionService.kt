package com.jarvis.assistant.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.R

/**
 * Keeps Jarvis allowed to use the microphone while it works inside OTHER apps
 * (Android only lets background apps use the mic from a foreground service).
 * Runs only while Jarvis is busy; shows a "Stop" button in the notification.
 */
class SessionService : Service() {

    companion object {
        private const val CHANNEL_ID = "jarvis_session"
        private const val ACTION_STOP = "com.jarvis.assistant.STOP_SESSION"

        /** Only call while Jarvis's screen is visible (Android requires that for microphone services). */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java))
            } catch (e: Exception) {
                Log.w("JarvisSession", "Can't start session service: ${e.message}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SessionService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Jarvis working", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 6, Intent(this, SessionService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Jarvis is working…")
            .setContentText("Tap Stop, press Volume Down, or say \"stop\" to cancel.")
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
        if (!Foreground.startWithMic(this, 3, n)) stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Assistant.stop()
            stopSelf()
        }
        return START_NOT_STICKY
    }
}
