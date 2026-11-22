package com.jarvis.assistant.brain

import com.jarvis.assistant.data.AppSettings
import com.jarvis.assistant.data.Memory
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One action Jarvis should do.
 * @param intent  e.g. "open_app", "call", "chat"
 * @param params  details, e.g. {"app":"WhatsApp"}
 * @param reply   short sentence to speak for this action ("" = default)
 * @param lang    "hinglish" or "english"
 */
data class BrainResult(
    val intent: String,
    val params: JSONObject,
    val reply: String,
    val lang: String,
)

/** What the AI decided: one or more actions plus what to say. */
data class BrainPlan(
    val steps: List<BrainResult>,
    val reply: String,
    val lang: String,
    val model: String,
    /** The AI's corrected reading of what you said (speech mistakes fixed). */
    val understood: String = "",
)

/**
 * The AI part of Jarvis (Groq). Used only for things the instant command
 * engine doesn't understand: questions, conversation, complex tasks.
 * It knows your saved memory facts and the last few messages.
 */
class JarvisBrain(private val settings: AppSettings) {

    // Last few messages, so Jarvis follows the conversation.
    private val history = ArrayList<JSONObject>()

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return """
You are J.A.R.V.I.S, the user's personal AI assistant on their Android phone in India, like Iron Man's Jarvis:
calm, witty, loyal, very quick. Call the user "sir". Now: $now.

WHAT YOU REMEMBER ABOUT THE USER:
${Memory.forPrompt()}

SPEECH ERRORS: The text comes from speech recognition and may contain misheard words
("what's up" = WhatsApp, "touch" = torch, wrong spellings of names). Work out what the user
most likely MEANT and act on that. Put your corrected version of their sentence in "understood".

LANGUAGE: The user speaks English or Hinglish (Roman or Devanagari). Reply in the SAME style:
plain English -> English; Hinglish/Hindi -> natural Hinglish in ROMAN script only (never Devanagari).

REPLY: 1-2 short spoken sentences. No emojis, lists or markdown. Be direct and useful.
LIVE INFO: You have NO internet yourself. Never invent weather, temperatures, scores, news, prices
or today's events. For those use the live_answer action (reply e.g. "Ek second sir, check karta hoon.").

ACTIONS (zero, one or several, in order):
open_app {app} | call {contact} | send_whatsapp {contact, message} | send_sms {contact, message}
set_alarm {hour 0-23, minute} | set_timer {seconds} | torch {on} | volume {action: up|down|mute|unmute|max}
open_settings {page: wifi|bluetooth} | play_youtube {query, play: true|false} | web_search {query}
app_search {app, query} | navigate {place} | tell_time {} | tell_date {} | tell_battery {}
remind {text, hour, minute, day: "today"|"tomorrow"} or remind {text, in_seconds}   -> spoken reminder
read_messages {}  -> read out new WhatsApp/SMS notifications | reply_message {contact, message}
live_answer {query} -> CURRENT info from the internet (weather, scores, news, prices, today's events)
screen_task {goal}   -> anything that needs tapping through an app (follow, subscribe, like, post settings,
                        read a chat...). goal = clear English step-by-step description.
refuse {}            -> banking, UPI, payments, money transfer, payment apps: politely refuse.
If information is missing (who? what message? what time?), use NO action and ask ONE short question.
Keep contact words exactly as said ("mummy", "papa", "bhaiya", "Rahul").

MEMORY: If the user tells you a lasting personal fact or preference (names, birthdays, routines, likes),
add it to "remember" as a short third-person sentence, e.g. "User's mother is called Sunita".

Return ONLY JSON:
{"understood":"...","lang":"hinglish|english","reply":"...","actions":[{"intent":"...","params":{}}],"remember":[],"ask":false}
"ask": true when your reply is a question and you need the user's answer.
""".trimIndent()
    }

    /** Asks the AI. Blocking network call: run on Dispatchers.IO. */
    fun think(userText: String): BrainPlan {
        val messages = JSONArray().put(GroqClient.message("system", systemPrompt()))
        history.forEach { messages.put(it) }
        messages.put(GroqClient.message("user", userText))

        val (raw, model) = GroqClient.chat(settings.groqKey, settings.brainModels(), messages, json = true, maxTokens = 350)
        val plan = parsePlan(raw, model)

        history.add(GroqClient.message("user", userText))
        history.add(GroqClient.message("assistant", raw))
        while (history.size > 16) history.removeAt(0)
        return plan
    }

    companion object {
    /** Turns the AI's JSON into a plan. Never throws. */
    fun parsePlan(raw: String, model: String = ""): BrainPlan {
        val o = GroqClient.extractJson(raw)
            ?: return BrainPlan(listOf(BrainResult("chat", JSONObject(), "", Lang.ENGLISH)), raw.take(300), Lang.ENGLISH, model)
        val lang = o.optString("lang", Lang.ENGLISH).ifBlank { Lang.ENGLISH }
        val reply = o.optString("reply").trim()

        o.optJSONArray("remember")?.let { arr ->
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { Memory.add(it) }
        }

        val steps = ArrayList<BrainResult>()
        val actions = o.optJSONArray("actions")
        if (actions != null) {
            for (i in 0 until actions.length()) {
                val a = actions.optJSONObject(i) ?: continue
                val intent = a.optString("intent")
                if (intent.isBlank()) continue
                steps.add(BrainResult(intent, a.optJSONObject("params") ?: JSONObject(), "", lang))
            }
        } else if (o.has("intent")) { // older single-action format
            steps.add(BrainResult(o.optString("intent"), o.optJSONObject("params") ?: JSONObject(), "", lang))
        }
        val ask = o.optBoolean("ask", false)
        if (steps.isEmpty()) steps.add(BrainResult(if (ask) "unclear" else "chat", JSONObject(), "", lang))
        // A single action speaks the AI's reply; several actions speak their own short results + the reply.
        if (steps.size == 1) steps[0] = steps[0].copy(reply = reply)
        return BrainPlan(steps, reply, lang, model, o.optString("understood").trim())
    }
    }

    /** Adds an exchange that didn't go through the AI (so it has context later). */
    fun note(user: String, jarvis: String) {
        history.add(GroqClient.message("user", user))
        history.add(GroqClient.message("assistant", """{"reply":${JSONObject.quote(jarvis)}}"""))
        while (history.size > 16) history.removeAt(0)
    }

    fun forget() = history.clear()
}
