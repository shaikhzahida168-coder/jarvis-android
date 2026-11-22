package com.jarvis.assistant.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.accessibility.JarvisAccessibilityService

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
        if (intent.getStringExtra("dump") == "screen") {
            val snap = JarvisAccessibilityService.instance?.snapshot()
            Log.i("JarvisTest", "screen: " + (snap?.toJson()?.toString()?.take(3500) ?: "accessibility service not running"))
        }
    }
}
