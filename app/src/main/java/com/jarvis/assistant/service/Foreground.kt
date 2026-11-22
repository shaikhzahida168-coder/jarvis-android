package com.jarvis.assistant.service

import android.app.Notification
import android.app.Service
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.ServiceCompat

/** Small helpers shared by Jarvis's background services. */
object Foreground {

    /**
     * Puts [service] in the foreground with [notification].
     * Tries microphone access first. If Android refuses that (e.g. started in the
     * background on Android 14/15), it falls back to a plain foreground service,
     * so the app never crashes. Returns true only if microphone access was granted.
     */
    fun startWithMic(service: Service, id: Int, notification: Notification): Boolean {
        if (Build.VERSION.SDK_INT < 30) {
            service.startForeground(id, notification)
            return true
        }
        return try {
            ServiceCompat.startForeground(service, id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            true
        } catch (e: Exception) {
            Log.w("JarvisFg", "Microphone foreground refused: ${e.message}")
            if (Build.VERSION.SDK_INT >= 34) {
                runCatching {
                    ServiceCompat.startForeground(service, id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                }
            }
            false
        }
    }
}
