package com.jarvis.assistant.agent

import org.json.JSONObject

/**
 * ONE step the screen agent wants to take, parsed from Gemini's JSON.
 * Example: {"action":"tap","id":7,"say":"WhatsApp khol raha hoon"}
 */
data class AgentAction(
    val action: String,         // tap, long_press, type, scroll, swipe, back, home, recents,
                                // notifications, open_app, wait, ask_user, done
    val id: Int = -1,
    val text: String = "",
    val direction: String = "",
    val name: String = "",
    val ms: Long = 0,
    val question: String = "",
    val summary: String = "",
    val say: String = "",       // optional short status to speak
    val sensitive: Boolean = false, // Gemini thinks this step sends/calls/deletes/pays
) {
    companion object {
        val KNOWN = setOf(
            "tap", "long_press", "type", "scroll", "swipe", "back", "home", "recents",
            "notifications", "open_app", "wait", "ask_user", "done",
        )

        /** Parses Gemini's reply. Unknown/broken replies become ask_user/done so we never crash. */
        fun parse(raw: String): AgentAction {
            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val o = try {
                JSONObject(cleaned)
            } catch (e: Exception) {
                return AgentAction("done", summary = "I got confused by the screen, so I stopped.")
            }
            val action = o.optString("action").trim().lowercase().replace(' ', '_')
            if (action !in KNOWN) return AgentAction("done", summary = "I wasn't sure what to do next, so I stopped.")
            return AgentAction(
                action = action,
                id = o.optInt("id", -1),
                text = o.optString("text"),
                direction = o.optString("direction").lowercase(),
                name = o.optString("name").ifBlank { o.optString("app") },
                ms = o.optLong("ms", 1000).coerceIn(100, 5000),
                question = o.optString("question"),
                summary = o.optString("summary"),
                say = o.optString("say"),
                sensitive = o.optBoolean("sensitive", false),
            )
        }
    }

    /** Short description for the chat log, e.g. "tap #7". */
    fun describe(): String = when (action) {
        "tap", "long_press" -> "$action #$id"
        "type" -> "type #$id \"${text.take(30)}\""
        "scroll", "swipe" -> "$action $direction"
        "open_app" -> "open $name"
        "wait" -> "wait ${ms}ms"
        "ask_user" -> "ask: $question"
        "done" -> "done"
        else -> action
    }
}
