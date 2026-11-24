package com.jarvis.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the wake-word listener after a reboot if the user had it on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Prefs(context).wakeListenerEnabled) {
            runCatching { WakeWordService.start(context) }
        }
    }
}
