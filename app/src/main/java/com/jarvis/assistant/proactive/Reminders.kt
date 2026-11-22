package com.jarvis.assistant.proactive

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** One reminder: Jarvis will SAY [text] at [timeMillis]. */
data class Reminder(val id: Int, val timeMillis: Long, val text: String)

/**
 * Reminders ("5 baje yaad dilana ki mummy ko call karna hai") and the daily
 * morning briefing. Uses Android's alarm system, so they fire on time even if
 * Jarvis is closed; they're re-scheduled after a reboot.
 */
object Reminders {
    private const val PREFS = "jarvis_reminders"
    private const val BRIEFING_ID = 999_999

    /** Upcoming reminders (Compose list so the Settings screen updates by itself). */
    val list = mutableStateListOf<Reminder>()

    fun init(context: Context) {
        list.clear()
        val now = System.currentTimeMillis()
        runCatching {
            val arr = JSONArray(prefs(context).getString("list", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val r = Reminder(o.getInt("id"), o.getLong("t"), o.getString("x"))
                if (r.timeMillis > now - 60_000) list.add(r)
            }
        }
        save(context)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun save(context: Context) {
        val arr = JSONArray()
        list.sortedBy { it.timeMillis }.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.timeMillis).put("x", it.text)) }
        prefs(context).edit().putString("list", arr.toString()).apply()
    }

    /** Adds and schedules a reminder. Returns it. */
    fun add(context: Context, timeMillis: Long, text: String): Reminder {
        val id = (System.currentTimeMillis() % 900_000).toInt() + list.size
        val r = Reminder(id, timeMillis, text.trim())
        list.add(r)
        save(context)
        schedule(context, r.id, r.timeMillis)
        return r
    }

    fun remove(context: Context, id: Int) {
        list.removeAll { it.id == id }
        save(context)
        alarmManager(context).cancel(pending(context, id))
    }

    /** Called when a reminder fired. */
    fun fired(context: Context, id: Int): Reminder? {
        val r = list.firstOrNull { it.id == id }
        list.removeAll { it.id == id }
        save(context)
        return r
    }

    /** Reminders due today (for the morning briefing). */
    fun today(): List<Reminder> {
        val end = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
        return list.filter { it.timeMillis <= end }.sortedBy { it.timeMillis }
    }

    /** Re-schedules everything (after reboot / app update). */
    fun rescheduleAll(context: Context) {
        init(context)
        list.forEach { schedule(context, it.id, it.timeMillis) }
        scheduleBriefing(context)
    }

    // ---------------------------------------------------------------- morning briefing

    /** Schedules (or cancels) the daily morning briefing from Settings. */
    fun scheduleBriefing(context: Context) {
        val s = com.jarvis.assistant.Assistant.settings
        val pi = pending(context, BRIEFING_ID)
        if (!s.briefingEnabled) {
            alarmManager(context).cancel(pi)
            return
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, s.briefingHour)
            set(Calendar.MINUTE, s.briefingMinute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        schedule(context, BRIEFING_ID, cal.timeInMillis)
    }

    fun isBriefing(id: Int) = id == BRIEFING_ID

    // ---------------------------------------------------------------- alarm plumbing

    private fun alarmManager(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pending(context: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, id,
            Intent(context, ReminderReceiver::class.java).putExtra(ReminderReceiver.EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun schedule(context: Context, id: Int, at: Long) {
        val am = alarmManager(context)
        val pi = pending(context, id)
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        runCatching {
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) // may be a few minutes late
        }
    }
}
