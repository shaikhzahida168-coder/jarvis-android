package com.jarvis.assistant.brain

import com.jarvis.assistant.data.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What Gemini understood from one sentence.
 * @param intent  e.g. "open_app", "call", "chat" (actions are executed in Phase 3)
 * @param params  extra details, e.g. {"app":"WhatsApp"}
 * @param reply   short sentence Jarvis should speak
 * @param lang    "hinglish" or "english"
 */
data class BrainResult(
    val intent: String,
    val params: JSONObject,
    val reply: String,
    val lang: String,
)

/**
 * Sends what you said to Gemini and gets back a short reply in the
 * same style (Hinglish or English) plus the intent it understood.
 */
class JarvisBrain(private val settings: AppSettings) {

    // Last few messages, so Jarvis remembers the conversation a little.
    private val history = ArrayList<JSONObject>()

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return """
You are Jarvis, a personal voice assistant living on the user's Android phone in India.
Current date and time on the phone: $now.

LANGUAGE
- The user speaks English or Hinglish (Hindi + English mixed). Speech recognition may write Hindi
  words in Roman script ("WhatsApp kholo") or Devanagari ("व्हाट्सएप खोलो"). Understand both.
- If the user spoke plain English, reply in English.
- If the user spoke Hinglish or Hindi, reply in natural Hinglish written ONLY in Roman script
  (example: "Ji sir, WhatsApp khol raha hoon."). Never use Devanagari in the reply.
- Common words: kholo/khol do = open, band karo = close/turn off, laga do = set, karo = do,
  call karo = call, bhejo = send, kal = tomorrow (or yesterday), subah = morning, shaam = evening,
  raat = night, baje = o'clock, mummy/maa = mother, papa = father, bhaiya = elder brother,
  didi = elder sister.

STYLE
- You are a calm, polite butler. Call the user "sir".
- Reply in 1-2 short sentences. It will be spoken aloud, so no emojis, lists or markdown.

INTENTS (pick one)
open_app {app}, call {contact}, send_sms {contact, message}, send_whatsapp {contact, message},
set_alarm {hour (0-23), minute, day: "today"|"tomorrow"|"", label}, set_timer {seconds},
torch {on: true|false}, volume {action: "up"|"down"|"mute"|"unmute"},
open_settings {page: "wifi"|"bluetooth"}, play_youtube {query}, web_search {query},
tell_time {}, tell_date {}, tell_battery {}, chat {} (general talk or questions), unclear {}.
If the command is missing something important (who to call, what message), use intent "unclear"
and ask one short follow-up question as the reply.

OUTPUT
Return ONLY this JSON object, nothing else:
{"lang": "hinglish" or "english", "intent": "...", "params": {...}, "reply": "..."}
""".trimIndent()
    }

    /** Asks Gemini. Blocking network call: run on a background thread. */
    fun think(userText: String): BrainResult {
        val contents = JSONArray()
        history.forEach { contents.put(it) }
        contents.put(GeminiClient.content("user", userText))

        val genConfig = JSONObject()
            .put("responseMimeType", "application/json")
            .put("temperature", 0.4)
        // Gemini 3 models support a "thinking level"; "low" keeps replies fast.
        if (settings.thinkModel.startsWith("gemini-3")) {
            genConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
        }

        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", contents)
            .put("generationConfig", genConfig)

        val raw = GeminiClient.firstText(GeminiClient.generate(settings.apiKey, settings.thinkModel, body))
        val result = parse(raw)

        // Remember this exchange (keep the last 6 user+model pairs).
        history.add(GeminiClient.content("user", userText))
        history.add(GeminiClient.content("model", raw))
        while (history.size > 12) history.removeAt(0)
        return result
    }

    /** Turns Gemini's JSON text into a BrainResult, tolerating ```json fences. */
    private fun parse(raw: String): BrainResult {
        val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            val o = JSONObject(cleaned)
            BrainResult(
                intent = o.optString("intent", "chat"),
                params = o.optJSONObject("params") ?: JSONObject(),
                reply = o.optString("reply", "").ifBlank { "Ji sir." },
                lang = o.optString("lang", "english"),
            )
        } catch (e: Exception) {
            // Not JSON? Just speak whatever Gemini wrote.
            BrainResult("chat", JSONObject(), cleaned.take(300), "english")
        }
    }

    fun forget() = history.clear()
}
