package com.jarvis.assistant.data

import androidx.compose.runtime.mutableStateListOf

/** Who wrote a chat line. */
enum class Who {
    USER,        // you
    JARVIS,      // Jarvis's replies
    SYSTEM,      // problems (shown in red)
    SYSTEM_INFO, // small progress notes, e.g. screen agent steps
}

/**
 * One line in the chat log.
 * [detail] is an optional small grey line, e.g. what Jarvis understood.
 */
data class ChatEntry(
    val who: Who,
    val text: String,
    val detail: String? = null,
    val time: Long = System.currentTimeMillis(),
)

/**
 * The conversation shown on the home screen.
 * It is a Compose "state list", so the screen updates automatically
 * whenever something is added. Only change it from the main thread.
 */
object ChatLog {
    val entries = mutableStateListOf<ChatEntry>()

    fun add(who: Who, text: String, detail: String? = null) {
        entries.add(ChatEntry(who, text, detail))
        // Keep memory small: only the last 200 lines.
        while (entries.size > 200) entries.removeAt(0)
    }

    /** Replaces the small grey line under the newest message (used for timings). */
    fun updateLastDetail(detail: String) {
        if (entries.isEmpty()) return
        val last = entries.size - 1
        entries[last] = entries[last].copy(detail = detail)
    }

    fun clear() = entries.clear()
}
