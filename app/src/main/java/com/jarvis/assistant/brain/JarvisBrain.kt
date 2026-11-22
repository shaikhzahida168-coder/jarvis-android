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

    /** The model that answered last (shows in the chat if a backup was used). */
    var lastModel: String = ""
        private set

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

INTENTS (pick exactly one)
open_app {app}                         e.g. "WhatsApp kholo"
call {contact}                         e.g. "mummy ko call karo" -> {"contact":"mummy"} (keep the user's word)
send_sms {contact, message}
send_whatsapp {contact, message}       a WhatsApp message to a person
set_alarm {hour (0-23), minute, label} "kal subah 6 baje ka alarm" -> {"hour":6,"minute":0}
set_timer {seconds}
torch {on: true|false}
volume {action: "up"|"down"|"mute"|"unmute"|"max"}
open_settings {page: "wifi"|"bluetooth"}
play_youtube {query}                   play a song/video on YouTube
web_search {query}
tell_time {}, tell_date {}, tell_battery {}
screen_task {goal}                     anything that needs operating an app's screen step by step
                                       (e.g. "Instagram pe reels chalao", "WhatsApp pe Rahul ka last message padho").
                                       goal = a clear English description of the whole task.
refuse {}                              anything involving banking, UPI, payments, money transfer
                                       or payment apps (GPay, PhonePe, Paytm, bank apps). Politely refuse.
chat {}                                general talk, questions, facts, jokes
unclear {}                             something important is missing (who to call, what message,
                                       which time). Reply with ONE short follow-up question.

RULES
- Keep contact words exactly as said ("mummy", "papa", "bhaiya", "Rahul").
- For actions, the reply is what you'd say while doing it ("Ji sir, mummy ko call kar raha hoon.").
- For tell_time/tell_date/tell_battery the app fills in the real value; reply can be "".
- Never claim you did something that isn't in the intent list.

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

        // Builds the request for a given model (Gemini 3 models get "low" thinking = faster).
        fun body(model: String): JSONObject {
            val genConfig = JSONObject()
                .put("responseMimeType", "application/json")
                .put("temperature", 0.4)
            if (model.startsWith("gemini-3")) {
                genConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
            }
            return JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
                .put("contents", contents)
                .put("generationConfig", genConfig)
        }

        // Tries your model first; if Google says it's busy, uses a backup model.
        val (reply, model) = GeminiClient.generateWithFallback(settings.apiKey, settings.thinkModels()) { body(it) }
        lastModel = model
        val raw = GeminiClient.firstText(reply)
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
