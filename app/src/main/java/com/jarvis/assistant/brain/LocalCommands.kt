package com.jarvis.assistant.brain

import org.json.JSONObject

/**
 * Understands simple commands WITHOUT the internet.
 * Used two ways:
 *  1. Fast path: very clear commands ("torch on", "time kya hai") run instantly.
 *  2. Fallback: if Gemini can't be reached, Jarvis still handles common commands.
 */
object LocalCommands {

    private fun result(intent: String, lang: String, reply: String, params: JSONObject = JSONObject()) =
        BrainResult(intent, params, reply, lang)

    /**
     * Only very clear, safe, one-step commands. Returns null when unsure
     * (then Gemini decides).
     */
    fun parseFast(text: String): BrainResult? {
        val lang = Lang.detect(text)
        val w = Lang.words(text)
        val t = " " + w.joinToString(" ") + " "
        fun has(vararg any: String) = any.any { t.contains(" $it ") }

        // Long sentences need Gemini.
        if (w.size > 7) return null

        // ---- Torch / flashlight ----
        if (has("torch", "flashlight", "flash light", "flash")) {
            val off = has("off", "band", "bandh", "bujha", "bujhao", "hatao", "close")
            val on = has("on", "chalu", "jala", "jalao", "kholo", "start")
            if (off || on) {
                return result(
                    "torch", lang,
                    if (off) Lang.pick(lang, "Torch band kar di, sir.", "Torch is off, sir.")
                    else Lang.pick(lang, "Torch on kar di, sir.", "Torch is on, sir."),
                    JSONObject().put("on", !off),
                )
            }
        }

        // ---- Volume ----
        if (has("volume", "awaaz", "awaz", "aawaz", "aavaz", "sound")) {
            val action = when {
                has("unmute") -> "unmute"
                has("mute", "silent", "band") -> "mute"
                has("full", "max", "maximum", "poora", "pura") -> "max"
                has("up", "badhao", "badha", "increase", "zyada", "jyada", "tez", "louder", "upar") -> "up"
                has("down", "kam", "ghatao", "decrease", "lower", "dheere", "dheema", "neeche", "niche") -> "down"
                else -> null
            }
            if (action != null) {
                val reply = when (action) {
                    "up" -> Lang.pick(lang, "Volume badha diya.", "Volume up.")
                    "down" -> Lang.pick(lang, "Volume kam kar diya.", "Volume down.")
                    "mute" -> Lang.pick(lang, "Mute kar diya.", "Muted.")
                    "unmute" -> Lang.pick(lang, "Unmute kar diya.", "Unmuted.")
                    else -> Lang.pick(lang, "Volume full kar diya.", "Volume at maximum.")
                }
                return result("volume", lang, reply, JSONObject().put("action", action))
            }
        }

        // ---- Time / date / battery (the reply text is filled in with real values later) ----
        if (has("time", "samay", "baje", "bajje") && has("kya", "kitne", "kitna", "what", "whats", "tell", "batao", "hua", "hai", "is")) {
            if (!has("alarm", "timer", "reminder", "laga", "lagao", "set")) return result("tell_time", lang, "")
        }
        if (has("date", "tarikh", "tareekh", "din", "day") && has("kya", "kaun", "what", "whats", "tell", "batao", "aaj", "today", "hai", "is")) {
            if (!has("alarm", "reminder", "calendar", "kal")) return result("tell_date", lang, "")
        }
        if (has("battery", "charge", "charging") && has("kitni", "kitna", "how", "much", "what", "whats", "batao", "level", "percent", "status", "hai")) {
            return result("tell_battery", lang, "")
        }

        // ---- Wi-Fi / Bluetooth settings ----
        if (has("wifi", "wi fi", "wi-fi") && has("setting", "settings", "kholo", "open", "on", "off", "band", "chalu")) {
            return result("open_settings", lang, Lang.pick(lang, "Wi-Fi settings khol raha hoon.", "Opening Wi-Fi settings."), JSONObject().put("page", "wifi"))
        }
        if (has("bluetooth", "blue tooth") && has("setting", "settings", "kholo", "open", "on", "off", "band", "chalu")) {
            return result("open_settings", lang, Lang.pick(lang, "Bluetooth settings khol raha hoon.", "Opening Bluetooth settings."), JSONObject().put("page", "bluetooth"))
        }

        // ---- "<app> kholo" / "open <app>" (short commands only) ----
        val openWords = setOf("kholo", "khol", "open", "launch", "start", "chalao", "chalu")
        if (w.size in 2..4 && (w.first() in openWords || w.last() in openWords || (w.size >= 3 && w[w.size - 2] == "khol"))) {
            val app = w.filter { it !in openWords && it !in setOf("do", "dijiye", "karo", "app", "please", "zara", "jara", "the", "jarvis") }
                .joinToString(" ")
            if (app.isNotBlank()) {
                return result("open_app", lang, Lang.pick(lang, "Ji sir, $app khol raha hoon.", "Opening $app."), JSONObject().put("app", app))
            }
        }
        return null
    }

    /**
     * Used when Gemini is unreachable: tries the fast commands, then a few
     * more patterns (call, alarm). Returns null if it can't understand.
     */
    fun parseOffline(text: String): BrainResult? {
        parseFast(text)?.let { return it }
        val lang = Lang.detect(text)
        val w = Lang.words(text)
        val t = " " + w.joinToString(" ") + " "

        // "mummy ko call karo" / "call papa"
        if (t.contains(" call ") || t.contains(" phone ") || t.contains(" phone karo ")) {
            val name = w.filter { it !in setOf("call", "phone", "karo", "kar", "do", "ko", "lagao", "laga", "please", "jarvis", "a", "to", "make") }
                .joinToString(" ")
            if (name.isNotBlank()) {
                return result("call", lang, "", JSONObject().put("contact", name))
            }
        }

        // "6 baje ka alarm" / "alarm for 6:30"
        if (t.contains(" alarm ")) {
            val nums = Regex("\\d{1,2}").findAll(text).map { it.value.toInt() }.toList()
            if (nums.isNotEmpty()) {
                var hour = nums[0]
                val minute = nums.getOrNull(1)?.takeIf { it < 60 } ?: 0
                val evening = listOf(" shaam ", " raat ", " pm ", " p m ", " evening ", " night ", " dopahar ").any { t.contains(it) }
                if (evening && hour in 1..11) hour += 12
                if (hour in 0..23) {
                    return result(
                        "set_alarm", lang, "",
                        JSONObject().put("hour", hour).put("minute", minute).put("label", "Jarvis"),
                    )
                }
            }
        }
        return null
    }
}
