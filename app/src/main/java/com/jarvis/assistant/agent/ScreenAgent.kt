package com.jarvis.assistant.agent

import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.accessibility.ScreenSnapshot
import com.jarvis.assistant.actions.AppFinder
import com.jarvis.assistant.actions.Safety
import com.jarvis.assistant.brain.GeminiClient
import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Phase 4: the screen agent. Loop:
 *   read screen -> ask Gemini for ONE action -> safety checks -> do it -> repeat
 * Stops after [MAX_STEPS] steps, when Gemini says "done", or when you say stop.
 */
class ScreenAgent(
    private val settings: AppSettings,
    private val apps: AppFinder,
    /** Speaks a sentence and waits. */
    private val speak: suspend (String) -> Unit,
    /** Speaks a question and returns your spoken answer (or null). */
    private val ask: suspend (String) -> String?,
    /** Speaks a yes/no question; true only if you said yes. */
    private val confirm: suspend (String) -> Boolean,
    /** Adds a line to the chat log. */
    private val log: (String) -> Unit,
) {
    companion object {
        const val MAX_STEPS = 15
    }

    private fun systemPrompt(lang: String) = """
You control an Android phone for the user by choosing ONE action at a time.
You get: the user's goal, the steps done so far, and the current screen as JSON.
Screen nodes: id, t=text, d=description, r=view id, c=clickable, e=editable, s=scrollable,
pw=password field, b=[left,top,right,bottom] in pixels.

Reply with ONLY one JSON object:
{"action": "...", ...fields..., "say": "", "sensitive": false}

Actions:
- {"action":"tap","id":N}
- {"action":"long_press","id":N}
- {"action":"type","id":N,"text":"..."}            (types into a text box; replaces its text)
- {"action":"scroll","direction":"down|up|left|right"}
- {"action":"swipe","direction":"down|up|left|right"}
- {"action":"back"} | {"action":"home"} | {"action":"recents"} | {"action":"notifications"}
- {"action":"open_app","name":"WhatsApp"}          (fastest way to start an app)
- {"action":"wait","ms":1000}                     (screen still loading)
- {"action":"ask_user","question":"..."}           (you need information only the user has)
- {"action":"done","summary":"..."}                (goal finished, or impossible)

Rules:
- Prefer open_app to start an app instead of hunting for icons.
- Set "sensitive": true for any step that sends a message, posts, makes a call, deletes/removes
  something, pays, buys, orders, or confirms a payment/purchase. The app will ask the user first.
- NEVER type into password fields (pw=1). If a password/PIN/OTP is needed, use ask_user to tell the
  user to type it themselves, or finish with done.
- NEVER operate banking, UPI, wallet or payment apps (GPay, PhonePe, Paytm, BHIM, bank apps). Finish
  with done and explain politely.
- If the same action did not change the screen twice, try something else or finish with done.
- "say": a very short status for the user, ONLY on the first step or when something important
  happens, otherwise "". "question", "summary" and "say" must be in ${if (lang == Lang.HINGLISH) "Hinglish written in Roman script (e.g. \"WhatsApp khol raha hoon\")" else "English"}, max 1-2 short sentences.
""".trimIndent()

    /**
     * Runs the agent for [goal]. Returns a short summary to speak at the end.
     * Throws CancellationException when you stop it.
     */
    suspend fun run(goal: String, lang: String): String {
        fun say(h: String, e: String) = Lang.pick(lang, h, e)
        val history = JSONArray()
        var paymentConfirmed = false

        for (step in 1..MAX_STEPS) {
            val service = JarvisAccessibilityService.instance
                ?: return say("Accessibility band ho gaya, main ruk gaya.", "Accessibility was turned off, so I stopped.")

            delay(if (step == 1) 300 else 900) // let the screen settle
            val screen: ScreenSnapshot = service.snapshot()

            // SAFETY: refuse banking/UPI apps immediately.
            if (Safety.isBlockedApp(screen.packageName, apps.labelOf(screen.packageName))) {
                service.home()
                return Safety.bankingRefusal(lang)
            }
            val payment = Safety.looksLikePaymentScreen(screen.allText)

            val action = withContext(Dispatchers.IO) { nextAction(goal, lang, step, history, screen) }
            log("step $step: ${action.describe()}")
            if (action.say.isNotBlank()) speak(action.say)

            // SAFETY: ask before risky steps (Gemini's flag OR our own word check)
            val target = screen.nodes.firstOrNull { it.id == action.id }
            val risky = action.sensitive ||
                (action.action in setOf("tap", "long_press") && target != null && Safety.isSensitiveTarget(target.label))
            if (payment && !paymentConfirmed && action.action !in setOf("done", "ask_user", "back", "home")) {
                if (!confirm(say("Yeh payment ya purchase screen lag raha hai. Kya main aage badhun?",
                        "This looks like a payment or purchase screen. Should I continue?"))) {
                    return say("Theek hai, maine kuch nahi kiya.", "Okay, I stopped without doing anything.")
                }
                paymentConfirmed = true
            } else if (risky) {
                val what = target?.label?.take(40)?.ifBlank { null } ?: action.describe()
                if (!confirm(say("Kya main \"$what\" dabaun? Haan ya na?", "Should I press \"$what\"? Yes or no?"))) {
                    return say("Theek hai, cancel kar diya.", "Okay, cancelled.")
                }
            }

            val result: String = when (action.action) {
                "tap" -> if (service.tap(action.id)) "ok" else "failed: no element ${action.id}"
                "long_press" -> if (service.longPress(action.id)) "ok" else "failed"
                "type" -> {
                    if (target?.password == true) "refused: password field"
                    else service.type(action.id, action.text) ?: "ok"
                }
                "scroll" -> if (service.scroll(action.direction)) "ok" else "failed"
                "swipe" -> if (service.swipe(action.direction)) "ok" else "failed"
                "back" -> { service.back(); "ok" }
                "home" -> { service.home(); "ok" }
                "recents" -> { service.recents(); "ok" }
                "notifications" -> { service.notifications(); "ok" }
                "open_app" -> {
                    val app = apps.find(action.name)
                    when {
                        app == null -> "failed: app not found"
                        Safety.isBlockedApp(app.packageName, app.label) -> return Safety.bankingRefusal(lang)
                        apps.launch(app) -> { delay(1200); "ok" }
                        else -> "failed"
                    }
                }
                "wait" -> { delay(action.ms); "ok" }
                "ask_user" -> {
                    val answer = ask(action.question)
                    if (answer == null) return say("Jawab nahi mila, isliye ruk gaya.", "I didn't get an answer, so I stopped.")
                    if (Safety.isStopCommand(answer)) return say("Theek hai, ruk gaya.", "Okay, stopped.")
                    "user answered: $answer"
                }
                "done" -> return action.summary.ifBlank { say("Ho gaya, sir.", "Done, sir.") }
                else -> "unknown action"
            }
            history.put(JSONObject().put("step", step).put("action", action.describe()).put("result", result))
            while (history.length() > 8) history.remove(0)
        }
        return say("15 steps ho gaye, isliye main ruk gaya. Baaki aap dekh lijiye.",
            "I reached the 15-step limit, so I stopped. Please take it from here.")
    }

    /** Asks Gemini for the next action. Blocking: run on Dispatchers.IO. */
    private fun nextAction(goal: String, lang: String, step: Int, history: JSONArray, screen: ScreenSnapshot): AgentAction {
        val user = JSONObject()
            .put("goal", goal)
            .put("step", "$step of $MAX_STEPS")
            .put("done_so_far", history)
            .put("screen", screen.toJson())
            .toString()
        fun body(model: String): JSONObject {
            val genConfig = JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2)
            if (model.startsWith("gemini-3")) {
                genConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
            }
            return JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt(lang)))))
                .put("contents", JSONArray().put(GeminiClient.content("user", user)))
                .put("generationConfig", genConfig)
        }
        val (reply, _) = GeminiClient.generateWithFallback(settings.apiKey, settings.thinkModels()) { body(it) }
        val raw = GeminiClient.firstText(reply)
        return AgentAction.parse(raw)
    }
}
