package com.jarvis.assistant.wake

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.service.BubbleService

/**
 * Runs after the phone restarts. Restarts "Hey Jarvis" and the bubble if you had them on.
 * Note: Android 15 doesn't allow microphone services to start directly at boot. In that case
 * Jarvis shows a notification "Tap to turn on Hey Jarvis" (one tap and it's back).
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        // Alarms are cleared by a reboot: schedule reminders + morning briefing again.
        runCatching { com.jarvis.assistant.proactive.Reminders.rescheduleAll(context) }
        if (Assistant.settings.bubbleEnabled) runCatching { BubbleService.start(context) }
        if (Assistant.settings.wakeEnabled && VoskModel.isReady(context)) {
            WakeWordService.startIfEnabled(context, fromBoot = true)
        }
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_boot"

        /** Notification that turns "Hey Jarvis" back on with one tap. */
        fun showTapToStartNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Jarvis start-up", NotificationManager.IMPORTANCE_DEFAULT))
            val tap = PendingIntent.getActivity(
                context, 4,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_START_WAKE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle("Tap to turn on \"Hey Jarvis\"")
                .setContentText("Android needs one tap after a restart to allow the microphone.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(5, n) }
        }
    }
}
