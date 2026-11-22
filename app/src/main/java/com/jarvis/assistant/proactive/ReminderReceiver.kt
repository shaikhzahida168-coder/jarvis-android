package com.jarvis.assistant.proactive

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.brain.GroqClient
import com.jarvis.assistant.brain.Lang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Fires reminders and the morning briefing: shows a notification AND Jarvis speaks it. */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_ID = "reminder_id"
        private const val CHANNEL = "jarvis_reminders"

        fun notify(context: Context, id: Int, title: String, text: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis reminders", NotificationManager.IMPORTANCE_HIGH))
            val open = PendingIntent.getActivity(context, 10, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            runCatching { nm.notify(id, n) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, -1)
        val pending = goAsync() // keeps us alive while Jarvis speaks (up to ~10 s)
        CoroutineScope(Dispatchers.Main).launch {
            try {
                if (Reminders.isBriefing(id)) {
                    val text = buildBriefing(context)
                    notify(context, id, "Good morning from Jarvis", text)
                    Assistant.announce(text)
                    Reminders.scheduleBriefing(context) // tomorrow again
                } else {
                    val r = Reminders.fired(context, id) ?: return@launch
                    val hinglish = Lang.detect(r.text) == Lang.HINGLISH
                    val spoken = if (hinglish) "Sir, yaad dila raha hoon: ${r.text}" else "Sir, a reminder: ${r.text}"
                    notify(context, id, "Jarvis reminder", r.text)
                    Assistant.announce(spoken)
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** "Good morning sir. Today is Monday, 23 November. Battery 80%. 2 reminders today: ... Weather: ..." */
    private suspend fun buildBriefing(context: Context): String {
        val s = Assistant.settings
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when (hour) { in 4..11 -> "Good morning sir."; in 12..16 -> "Good afternoon sir."; else -> "Good evening sir." }
        val date = SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date())
        val battery = (context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val parts = mutableListOf("$greet Aaj $date hai. Battery $battery percent hai.")
        val today = Reminders.today()
        if (today.isNotEmpty()) {
            val fmt = SimpleDateFormat("h:mm a", Locale.ENGLISH)
            parts += "Aaj ke reminders: " + today.take(3).joinToString("; ") { "${fmt.format(Date(it.timeMillis))} ${it.text}" } + "."
        }
        if (s.city.isNotBlank() && s.groqKey.isNotBlank()) {
            val weather = withTimeoutOrNull(8_000) {
                withContext(Dispatchers.IO) { runCatching { GroqClient.liveAnswer(s.groqKey, "Today's weather in ${s.city} in one short sentence", true) }.getOrNull() }
            }
            if (!weather.isNullOrBlank()) parts += weather
        }
        parts += "Have a great day, sir."
        return parts.joinToString(" ")
    }
}
