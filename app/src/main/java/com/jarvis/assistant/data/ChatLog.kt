package com.jarvis.assistant.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
    private var file: File? = null

    /** Loads the saved chat, so it's still there after closing the app. */
    fun init(context: Context) {
        file = File(context.filesDir, "chat.json")
        runCatching {
            val arr = JSONArray(file!!.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                entries.add(
                    ChatEntry(
                        Who.valueOf(o.getString("w")), o.getString("t"),
                        if (o.has("d")) o.getString("d") else null, o.optLong("ts"),
                    ),
                )
            }
        }
    }

    fun add(who: Who, text: String, detail: String? = null) {
        entries.add(ChatEntry(who, text, detail))
        // Keep memory small: only the last 150 lines.
        while (entries.size > 150) entries.removeAt(0)
        save()
    }

    private fun save() {
        val f = file ?: return
        val arr = JSONArray()
        entries.filter { it.who != Who.SYSTEM_INFO }.forEach { e ->
            arr.put(JSONObject().put("w", e.who.name).put("t", e.text).put("ts", e.time).apply { e.detail?.let { put("d", it) } })
        }
        runCatching { f.writeText(arr.toString()) }
    }

    /** Replaces the small grey line under the newest message (used for timings). */
    fun updateLastDetail(detail: String) {
        if (entries.isEmpty()) return
        val last = entries.size - 1
        entries[last] = entries[last].copy(detail = detail)
        save()
    }

    fun clear() {
        entries.clear()
        save()
    }
}
