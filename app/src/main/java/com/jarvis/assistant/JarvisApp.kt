package com.jarvis.assistant

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.jarvis.assistant.proactive.Reminders
import com.jarvis.assistant.ui.OrbOverlay

/**
 * Runs once when the app process starts, before any screen or service.
 * We set up the shared Assistant here so every entry point
 * (app screen, Quick Settings tile, floating bubble, Hey Jarvis) uses the same one.
 */
class JarvisApp : Application() {

    // Proactive battery warning: said once when battery falls to 15% (reset when charging).
    private var batteryWarned = false

    override fun onCreate() {
        super.onCreate()
        Assistant.init(this)
        // Siri-style floating orb when Jarvis works while you're in another app
        OrbOverlay.init(this)
        // Reminders + morning briefing
        Reminders.init(this)
        Reminders.scheduleBriefing(this)

        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val pct = level * 100 / scale
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                if (plugged || pct > 20) batteryWarned = false
                if (!plugged && pct in 1..15 && !batteryWarned && Assistant.settings.batteryAlert) {
                    batteryWarned = true
                    Assistant.announce("Sir, battery sirf $pct percent bachi hai. Charger laga lijiye.", once = "battery")
                }
            }
        }, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }
}
