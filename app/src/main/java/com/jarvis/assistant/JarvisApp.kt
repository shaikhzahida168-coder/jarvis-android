package com.jarvis.assistant

import android.app.Application

/**
 * Runs once when the app process starts, before any screen or service.
 * We set up the shared Assistant here so every entry point
 * (app screen, Quick Settings tile, floating bubble) uses the same one.
 */
class JarvisApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Assistant.init(this)
        // Siri-style floating orb when Jarvis works while you're in another app
        com.jarvis.assistant.ui.OrbOverlay.init(this)
    }
}
