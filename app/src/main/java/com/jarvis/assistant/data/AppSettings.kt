package com.jarvis.assistant.data

import android.content.Context

/**
 * All user settings, saved privately on the phone (SharedPreferences).
 * Nothing here is ever uploaded to GitHub. allowBackup=false in the
 * manifest also keeps your API key out of cloud backups.
 */
class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)

    companion object {
        // Defaults. You can change all of these in the Settings screen.
        // Lite = fastest and least often "busy". The bigger Flash models are backups.
        const val DEFAULT_THINK_MODEL = "gemini-flash-lite-latest"
        const val DEFAULT_TTS_MODEL = "gemini-3.8-flash-tts"
        const val DEFAULT_VOICE = "Charon"
        const val DEFAULT_STYLE =
            "Speak as a calm, confident, polite AI butler with a slight Indian accent. " +
                "Slightly deep, clear, not too fast. Pronounce Hinglish naturally."

        /**
         * Backups used automatically when the chosen model is busy ("503 high demand").
         * Lite models are the least likely to be overloaded.
         */
        val BACKUP_THINK_MODELS = listOf("gemini-3.8-flash", "gemini-3.6-flash")
        val BACKUP_TTS_MODELS = listOf("gemini-3.8-flash-lite-tts")

        /** Male Gemini voices offered in the dropdown. */
        val MALE_VOICES = listOf("Charon", "Fenrir", "Orus", "Puck", "Iapetus", "Enceladus")

        const val LANG_EN_IN = "en-IN"
        const val LANG_HI_IN = "hi-IN"

        /** How replies are spoken. */
        const val REPLY_VOICE_GEMINI = "gemini" // JARVIS-style voice, needs internet, ~1-3 s
        const val REPLY_VOICE_PHONE = "phone"   // instant robotic voice, works offline

        /** Empty string = let Jarvis auto-pick a male Indian phone voice. */
        const val PHONE_VOICE_AUTO = ""
    }

    // Small helpers so each setting below is one line.
    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def
    private fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()

    var apiKey: String
        get() = str("api_key", "")
        set(v) = put("api_key", v.trim())

    var thinkModel: String
        get() = str("think_model", DEFAULT_THINK_MODEL).ifBlank { DEFAULT_THINK_MODEL }
        set(v) = put("think_model", v.trim())

    /** Your thinking model first, then the backups. */
    fun thinkModels(): List<String> = (listOf(thinkModel) + BACKUP_THINK_MODELS).distinct()

    /** Your voice model first, then the backups. */
    fun ttsModels(): List<String> = (listOf(ttsModel) + BACKUP_TTS_MODELS).distinct()

    var ttsModel: String
        get() = str("tts_model", DEFAULT_TTS_MODEL).ifBlank { DEFAULT_TTS_MODEL }
        set(v) = put("tts_model", v.trim())

    var voiceName: String
        get() = str("voice", DEFAULT_VOICE)
        set(v) = put("voice", v)

    var stylePrompt: String
        get() = str("style", DEFAULT_STYLE).ifBlank { DEFAULT_STYLE }
        set(v) = put("style", v)

    /** Speech recognition language: en-IN (default) or hi-IN. */
    var speechLang: String
        get() = str("speech_lang", LANG_EN_IN)
        set(v) = put("speech_lang", v)

    /** Name of the Android TextToSpeech voice used as offline fallback. */
    var phoneVoice: String
        get() = str("phone_voice", PHONE_VOICE_AUTO)
        set(v) = put("phone_voice", v)

    /** Gemini voice (best) or phone voice (instant). Saved phrases always use Gemini voice. */
    var replyVoice: String
        get() = str("reply_voice", REPLY_VOICE_GEMINI)
        set(v) = put("reply_voice", v)

    /** "Hey Jarvis" wake word (Phase 5). */
    var wakeEnabled: Boolean
        get() = prefs.getBoolean("wake", false)
        set(v) = prefs.edit().putBoolean("wake", v).apply()

    /** Battery saver: only listen for "Hey Jarvis" while the screen is on or charging. */
    var wakeBatterySaver: Boolean
        get() = prefs.getBoolean("wake_battery_saver", true)
        set(v) = prefs.edit().putBoolean("wake_battery_saver", v).apply()

    /** Play the Jarvis start-up animation when the app opens. */
    var bootAnimation: Boolean
        get() = prefs.getBoolean("boot_anim", true)
        set(v) = prefs.edit().putBoolean("boot_anim", v).apply()

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean("bubble", false)
        set(v) = prefs.edit().putBoolean("bubble", v).apply()
}
