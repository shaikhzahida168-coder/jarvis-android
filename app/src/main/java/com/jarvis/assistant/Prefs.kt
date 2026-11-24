package com.jarvis.assistant

import android.content.Context

/** User settings. Stored in app-private SharedPreferences (only this app can read them). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) = sp.edit().putString("api_key", v.trim()).apply()

    /** Comma separated wake phrases. Mis-hearings of "Claude" are included on purpose. */
    var wakeWords: String
        get() = sp.getString("wake_words", DEFAULT_WAKE_WORDS) ?: DEFAULT_WAKE_WORDS
        set(v) = sp.edit().putString("wake_words", v).apply()

    var model: String
        get() = sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(v) = sp.edit().putString("model", v.trim().ifEmpty { DEFAULT_MODEL }).apply()

    var wakeListenerEnabled: Boolean
        get() = sp.getBoolean("wake_enabled", false)
        set(v) = sp.edit().putBoolean("wake_enabled", v).apply()

    fun wakeWordList(): List<String> =
        wakeWords.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            // Longest first so "hey claude" wins over "claude".
            .sortedByDescending { it.length }

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        const val DEFAULT_WAKE_WORDS =
            "hey claude, hi claude, ok claude, okay claude, hey cloud, hey claud, hey clod, claude, claud"
    }
}
