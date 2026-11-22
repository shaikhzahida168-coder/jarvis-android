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
        /**
         * Conversation brain on Groq. Tested: ~0.5 s per answer, best Hinglish and memory.
         * (gpt-oss-20b was equally fast but forgot memory facts more often.)
         */
        const val DEFAULT_BRAIN_MODEL = "openai/gpt-oss-120b"
        /** Screen control: tested ~0.4–1.0 s per step. */
        const val DEFAULT_AGENT_MODEL = "openai/gpt-oss-120b"
        /** Used automatically if the chosen model is busy (both available on Groq, tested). */
        val BACKUP_MODELS = listOf("qwen/qwen3.8-27b", "openai/gpt-oss-20b")

        const val LANG_EN_IN = "en-IN"
        const val LANG_HI_IN = "hi-IN"

        const val VOICE_PHONE = "phone" // instant, offline, Hinglish
        const val VOICE_AI = "ai"       // natural Jarvis-like English voice (Groq Orpheus)

        /** Empty string = let Jarvis auto-pick a male Indian voice. */
        const val PHONE_VOICE_AUTO = ""
    }

    // Small helpers so each setting below is one line.
    private fun str(key: String, def: String) = prefs.getString(key, def) ?: def
    private fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()

    /** Groq API key (free at console.groq.com/keys). */
    var groqKey: String
        get() = str("groq_key", "")
        set(v) = put("groq_key", v.trim())

    var brainModel: String
        get() = str("brain_model", DEFAULT_BRAIN_MODEL).ifBlank { DEFAULT_BRAIN_MODEL }
        set(v) = put("brain_model", v.trim())

    var agentModel: String
        get() = str("agent_model", DEFAULT_AGENT_MODEL).ifBlank { DEFAULT_AGENT_MODEL }
        set(v) = put("agent_model", v.trim())

    /** Your brain model first, then the backups. */
    fun brainModels(): List<String> = (listOf(brainModel) + BACKUP_MODELS).distinct()

    /** Screen-control model first, then the brain model, then backups. */
    fun agentModels(): List<String> = (listOf(agentModel, brainModel) + BACKUP_MODELS).distinct()

    /** Speech recognition language: en-IN (default) or hi-IN. */
    var speechLang: String
        get() = str("speech_lang", LANG_EN_IN)
        set(v) = put("speech_lang", v)

    /** Name of the phone voice Jarvis speaks with ("" = auto male India voice). */
    var phoneVoice: String
        get() = str("phone_voice", PHONE_VOICE_AUTO)
        set(v) = put("phone_voice", v)

    /** Speaking speed: 1.0 = normal. */
    var speechRate: Float
        get() = prefs.getFloat("speech_rate", 1.05f)
        set(v) = prefs.edit().putFloat("speech_rate", v).apply()

    /** Voice pitch: lower = deeper. */
    var speechPitch: Float
        get() = prefs.getFloat("speech_pitch", 0.85f)
        set(v) = prefs.edit().putFloat("speech_pitch", v).apply()

    /** Which voice speaks: phone (instant) or AI (natural). */
    var voiceEngine: String
        get() = str("voice_engine", VOICE_PHONE)
        set(v) = put("voice_engine", v)

    /** Orpheus voice name for the AI voice. */
    var aiVoice: String
        get() = str("ai_voice", "troy")
        set(v) = put("ai_voice", v)

    /** Keep listening for a follow-up after Jarvis answers (no need to say "Hey Jarvis" again). */
    var continuousConversation: Boolean
        get() = prefs.getBoolean("continuous", true)
        set(v) = prefs.edit().putBoolean("continuous", v).apply()

    /** Start talking while Jarvis speaks to interrupt it. */
    var interruptByVoice: Boolean
        get() = prefs.getBoolean("barge_in", true)
        set(v) = prefs.edit().putBoolean("barge_in", v).apply()

    /** Jarvis HUD sound when the mic turns on (instead of the phone's beep). */
    var micSound: Boolean
        get() = prefs.getBoolean("mic_sound", true)
        set(v) = prefs.edit().putBoolean("mic_sound", v).apply()

    /** Proactive: morning briefing (daily) at this time, if enabled. */
    var briefingEnabled: Boolean
        get() = prefs.getBoolean("briefing", false)
        set(v) = prefs.edit().putBoolean("briefing", v).apply()
    var briefingHour: Int
        get() = prefs.getInt("briefing_h", 7)
        set(v) = prefs.edit().putInt("briefing_h", v).apply()
    var briefingMinute: Int
        get() = prefs.getInt("briefing_m", 0)
        set(v) = prefs.edit().putInt("briefing_m", v).apply()

    /** City for the weather in the morning briefing ("" = skip weather). */
    var city: String
        get() = str("city", "")
        set(v) = put("city", v.trim())

    /** Proactive: say "battery low" once when battery drops to 15%. */
    var batteryAlert: Boolean
        get() = prefs.getBoolean("battery_alert", true)
        set(v) = prefs.edit().putBoolean("battery_alert", v).apply()

    /** Notifications: announce incoming calls ("Papa ka call aa raha hai"). */
    var announceCalls: Boolean
        get() = prefs.getBoolean("announce_calls", true)
        set(v) = prefs.edit().putBoolean("announce_calls", v).apply()

    /** Notifications: read out new messages automatically. */
    var announceMessages: Boolean
        get() = prefs.getBoolean("announce_msgs", false)
        set(v) = prefs.edit().putBoolean("announce_msgs", v).apply()

    /** "Hey Jarvis" wake word. */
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
