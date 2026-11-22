package com.jarvis.assistant.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.service.BubbleService
import com.jarvis.assistant.wake.VoskModel
import com.jarvis.assistant.wake.WakeWordService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Used ONLY by the automatic tests on GitHub (via adb). Protected by the DUMP
 * permission in the manifest, which normal apps can't get, so other apps on
 * your phone cannot send commands to Jarvis.
 *
 *   adb shell am broadcast -n com.jarvis.assistant/.debug.TestReceiver --es command "torch on"
 *   adb shell am broadcast -n com.jarvis.assistant/.debug.TestReceiver --es dump screen
 */
class TestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("command")?.let {
            Log.i("JarvisTest", "command: $it")
            Assistant.runText(it)
        }
        // Turn on "Hey Jarvis" (downloads the model) to test the offline engine loads.
        if (intent.getStringExtra("wake") == "on") {
            Assistant.settings.wakeEnabled = true
            val pending = goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val ok = VoskModel.ensure(context)
                    Log.i("JarvisTest", "wake model ready: $ok (${VoskModel.progress.value})")
                    if (ok) Log.i("JarvisTest", "wake service started: ${WakeWordService.start(context)}")
                } finally {
                    pending.finish()
                }
            }
        }
        if (intent.getStringExtra("bubble") == "on") {
            Assistant.settings.bubbleEnabled = true
            BubbleService.start(context)
            Log.i("JarvisTest", "bubble started")
        }
        if (intent.getStringExtra("dump") == "screen") {
            val snap = JarvisAccessibilityService.instance?.snapshot()
            Log.i("JarvisTest", "screen: " + (snap?.toJson()?.toString()?.take(3500) ?: "accessibility service not running"))
        }
    }
}
