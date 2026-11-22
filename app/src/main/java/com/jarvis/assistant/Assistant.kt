package com.jarvis.assistant

import android.content.Context
import android.util.Log
import com.jarvis.assistant.actions.ActionExecutor
import com.jarvis.assistant.actions.Outcome
import com.jarvis.assistant.actions.Safety
import com.jarvis.assistant.agent.ScreenAgent
import com.jarvis.assistant.brain.BrainException
import com.jarvis.assistant.brain.BrainResult
import com.jarvis.assistant.brain.GroqClient
import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.brain.LocalCommands
import com.jarvis.assistant.brain.TextFixer
import com.jarvis.assistant.data.AppSettings
import com.jarvis.assistant.data.ChatLog
import com.jarvis.assistant.data.Memory
import com.jarvis.assistant.data.Who
import com.jarvis.assistant.service.SessionService
import com.jarvis.assistant.voice.ListenException
import com.jarvis.assistant.voice.SpeechListener
import com.jarvis.assistant.voice.Speaker
import com.jarvis.assistant.wake.WakeWordService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** What Jarvis is doing right now (drives the mic button colour/text). */
enum class Phase { IDLE, LISTENING, THINKING, SPEAKING, ACTING }

data class Status(val phase: Phase, val message: String)

/**
 * The heart of Jarvis. One conversation turn:
 *     listen -> understand (instant engine or the AI) -> act -> speak
 * It's a single shared object so the app screen, Quick Settings tile,
 * floating bubble and "Hey Jarvis" all control the same Jarvis.
 */
object Assistant {
    private const val TAG = "Jarvis"

    lateinit var settings: AppSettings
        private set
    lateinit var speaker: Speaker
        private set
    private lateinit var appContext: Context
    private lateinit var listener: SpeechListener
    private lateinit var brain: JarvisBrain
    private lateinit var executor: ActionExecutor
    private lateinit var agent: ScreenAgent

    // Everything runs on the main thread; slow work hops to Dispatchers.IO.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _status = MutableStateFlow(Status(Phase.IDLE, "Tap the mic and speak"))
    val status: StateFlow<Status> = _status

    /** Words for the floating orb's caption (what you said, then Jarvis's reply). */
    private val _caption = MutableStateFlow("")
    val caption: StateFlow<String> = _caption

    /** The current question (what you're saying / said) and Jarvis's current answer, for the orb card. */
    private val _question = MutableStateFlow("")
    val question: StateFlow<String> = _question
    private val _answer = MutableStateFlow("")
    val answer: StateFlow<String> = _answer

    /** Mic loudness 0..1 for the pulsing animation. */
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        appContext = app
        settings = AppSettings(app)
        Memory.init(app)
        ChatLog.init(app)
        speaker = Speaker(app, settings)
        brain = JarvisBrain(settings)
        executor = ActionExecutor(app)
        listener = SpeechListener(app).apply {
            onLevel = { _micLevel.value = it }
            onPartial = {
                _status.value = Status(Phase.LISTENING, "“$it”")
                _caption.value = it
                _question.value = it
                _answer.value = ""
            }
        }
        agent = ScreenAgent(
            settings, executor.apps,
            speak = { text -> speakNow(text) },
            ask = { question -> askUser(question) },
            confirm = { question -> confirm(question) },
            log = { line -> ChatLog.add(Who.SYSTEM_INFO, line) },
        )
    }

    val isBusy: Boolean get() = job?.isActive == true

    /** Mic button / tile / bubble: start a turn, or stop if one is running. */
    fun toggle() {
        if (isBusy) stop() else start()
    }

    fun start() {
        if (isBusy) return
        job = scope.launch { runTurn(typed = null) }
    }

    /** Started by "Hey Jarvis": greets you ("Ji sir, bataiye?") and then listens. */
    fun startFromWakeWord() {
        if (isBusy) return
        job = scope.launch { runTurn(typed = null, greet = true) }
    }

    /** Runs a command as if you had said it (used for testing and typed commands). */
    fun runText(text: String) {
        if (isBusy) stop()
        job = scope.launch { runTurn(typed = text) }
    }

    /** Stops listening/thinking/speaking/acting immediately. */
    fun stop() {
        job?.cancel()
        speaker.stop()
        _micLevel.value = 0f
        SessionService.stop(appContext)
        setStatus(Phase.IDLE, "Stopped. Tap the mic to speak.")
    }

    /** Speaks a sentence outside a normal turn (e.g. "Test voice" button). */
    fun say(text: String) {
        if (isBusy) stop()
        job = scope.launch {
            try {
                speakNow(text)
            } finally {
                setStatus(Phase.IDLE, "Tap the mic and speak")
            }
        }
    }

    // ------------------------------------------------------------------ one turn

    private suspend fun runTurn(typed: String?, greet: Boolean = false) {
        // Keep mic access while we work inside other apps (not needed if
        // the "Hey Jarvis" service is already running in the foreground).
        // Android only allows starting it while Jarvis's screen is visible.
        if (!WakeWordService.isRunning && MainActivity.isVisible) SessionService.start(appContext)
        try {
            speaker.stop()
            _caption.value = ""
            _question.value = ""
            _answer.value = ""
            if (greet) {
                setStatus(Phase.SPEAKING, "Ji sir?")
                speaker.speak(Speaker.GREETING)
            }
            var text = typed ?: listenWithRetry()
            if (text == null) {
                setStatus(Phase.IDLE, "Kuch suna nahi. Tap the mic and try again.")
                return
            }
            // Conversation loop:
            //  - Jarvis asked a question ("Kisko call karun?") -> listen for the answer
            //  - you interrupted Jarvis by talking            -> listen right away
            //  - continuous conversation is on               -> listen ~5 s for a follow-up
            var followUps = 0
            while (true) {
                // CORRECTOR: fix mishearings / pick the recogniser guess that makes sense
                val heard = text!!
                val alternatives = if (typed != null && followUps == 0) listOf(heard)
                    else listener.lastAlternatives.ifEmpty { listOf(heard) }
                text = TextFixer.pickBest(alternatives)
                ChatLog.add(Who.USER, text, if (!text.equals(heard, ignoreCase = true)) "heard: $heard" else null)
                _caption.value = text
                _question.value = text
                _answer.value = ""
                if (Safety.isStopCommand(text)) {
                    speakNow(Lang.pick(Lang.detect(text), "Ji sir.", "Okay."))
                    break
                }
                interrupted = false
                val askedQuestion = handleCommand(text)
                val keepGoing = askedQuestion || interrupted || settings.continuousConversation
                if (!keepGoing || followUps >= 8) break
                followUps++
                setStatus(Phase.LISTENING, if (askedQuestion) "Listening…" else "Aur kuch, sir?")
                text = listenOnce(settings.speechLang, statusAlreadySet = true) ?: break
            }
            setStatus(Phase.IDLE, "Tap the mic and speak")
        } catch (e: CancellationException) {
            throw e
        } catch (e: ListenException) {
            ChatLog.add(Who.SYSTEM, e.message ?: "Listening error")
            setStatus(Phase.IDLE, e.message ?: "Listening error")
        } catch (e: Exception) {
            Log.e(TAG, "Turn failed", e)
            ChatLog.add(Who.SYSTEM, "Error: ${e.message}")
            setStatus(Phase.IDLE, "Error: ${e.message}")
        } finally {
            SessionService.stop(appContext)
        }
    }

    /**
     * Understands and carries out what you said.
     * 1. INSTANT engine on the phone (most commands, ~0.01 s, works offline),
     *    including several commands at once ("torch on karo aur volume full karo").
     * 2. Otherwise the fast AI brain (Groq), which can also return several actions.
     * Returns true if Jarvis asked a question and wants to listen again.
     */
    private suspend fun handleCommand(text: String): Boolean {
        val started = System.currentTimeMillis()
        val lang = Lang.detect(text)

        // 1. Instant engine
        val parts = LocalCommands.splitMulti(text)
        val local = parts.mapNotNull { LocalCommands.parse(it) }
        val localOk = local.size == parts.size && local.isNotEmpty() && local.all { r ->
            // "open X" only counts if X is really installed; otherwise ask the AI
            r.intent != "open_app" || executor.apps.find(r.params.optString("app")) != null
        }
        if (localOk) {
            val ms = System.currentTimeMillis() - started
            brain.note(text, local.joinToString(". ") { it.reply }.ifBlank { "ok" })
            return runSteps(local, combinedReply = null, label = "instant ${secs(ms)}")
        }

        // 2. AI brain
        setStatus(Phase.THINKING, "Thinking…")
        val plan = try {
            withContext(Dispatchers.IO) { brain.think(text) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ChatLog.add(Who.SYSTEM, e.message ?: "AI error")
            speakNow(
                if (e is BrainException && e.code == -1) Lang.pick(lang, "Pehle Settings mein Groq key daaliye, sir.", "Please add your Groq key in Settings first, sir.")
                else Lang.pick(lang, "Sorry sir, abhi AI se connect nahi ho paya.", "Sorry sir, I couldn't reach the AI right now."),
            )
            return false
        }
        val ms = System.currentTimeMillis() - started
        // Show the AI's corrected reading under your message (e.g. heard "what's up" -> "WhatsApp")
        if (plan.understood.isNotBlank() && !plan.understood.equals(text, ignoreCase = true)) {
            ChatLog.updateLastDetail("understood: ${plan.understood}")
        }
        val backup = if (plan.model.isNotEmpty() && plan.model != settings.brainModel) " (backup ${plan.model})" else ""
        return runSteps(plan.steps, combinedReply = plan.reply.takeIf { plan.steps.size > 1 }, label = "AI ${secs(ms)}$backup")
    }

    /** Weather / scores / news: asks the AI to search the web and speaks the answer. */
    private suspend fun answerLive(query: String, lang: String) {
        setStatus(Phase.THINKING, "Searching the internet…")
        val started = System.currentTimeMillis()
        val answer = try {
            withContext(Dispatchers.IO) { GroqClient.liveAnswer(settings.groqKey, query, lang == Lang.HINGLISH) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No key / no internet: open Google instead
            executor.execute(BrainResult("web_search", org.json.JSONObject().put("query", query), "", lang)) { false }
            ChatLog.add(Who.SYSTEM, e.message ?: "Live search failed")
            speakNow(Lang.pick(lang, "Live jawab nahi mil paya, Google pe khol diya.", "Couldn't get a live answer, opened Google instead."))
            return
        }
        ChatLog.add(Who.JARVIS, answer, "live · ${secs(System.currentTimeMillis() - started)}")
        speakNow(answer)
    }

    /**
     * Carries out one or more actions in order, speaking short results.
     * [combinedReply] = the AI's sentence when it planned several actions.
     */
    private suspend fun runSteps(steps: List<BrainResult>, combinedReply: String?, label: String): Boolean {
        var wantsMore = false
        val spoken = ArrayList<String>()
        for (r in steps) {
            if (r.intent == "stop") { speaker.stop(); return false }
            setStatus(Phase.ACTING, "Working…")
            val outcome: Outcome = executor.execute(r) { question -> confirm(question) }
            val detail = "${r.intent}" + (if (r.params.length() > 0) " ${r.params}" else "") + " · $label"
            Log.i(TAG, "done: $detail")
            if (outcome.say.isNotBlank() || outcome.screenGoal != null) {
                ChatLog.add(Who.JARVIS, outcome.say.ifBlank { "…" }, detail)
            }
            // Several actions: say them together at the end (faster than one by one)
            if (steps.size > 1 && outcome.after == null && outcome.screenGoal == null && !outcome.followUp) {
                if (outcome.say.isNotBlank()) spoken.add(outcome.say)
            } else {
                if (outcome.say.isNotBlank()) speakNow(outcome.say)
            }
            outcome.after?.invoke()
            outcome.liveQuery?.let { q -> answerLive(q, r.lang) }
            outcome.screenGoal?.let { goal ->
                setStatus(Phase.ACTING, "Working on screen…")
                val summary = agent.run(goal, r.lang)
                ChatLog.add(Who.JARVIS, summary, "screen agent")
                speakNow(summary)
            }
            if (outcome.followUp) wantsMore = true
        }
        val finalText = combinedReply?.takeIf { it.isNotBlank() } ?: spoken.joinToString(" ")
        if (finalText.isNotBlank()) {
            if (combinedReply != null) ChatLog.add(Who.JARVIS, combinedReply, label)
            speakNow(finalText)
        }
        return wantsMore
    }

    // ------------------------------------------------------------------ voice helpers

    /** Set when you interrupted Jarvis by talking (then it listens right away). */
    @Volatile private var interrupted = false

    private suspend fun speakNow(text: String, allowInterrupt: Boolean = true) {
        if (text.isBlank()) return
        _caption.value = text
        _answer.value = text
        val prev = _status.value.phase
        setStatus(Phase.SPEAKING, "Speaking…")
        if (speaker.speak(text, allowInterrupt && settings.interruptByVoice)) interrupted = true
        if (prev == Phase.ACTING) setStatus(Phase.ACTING, "Working…")
    }

    // ------------------------------------------------------------------ proactive announcements

    private val recentAnnouncements = HashMap<String, Long>()

    /**
     * Jarvis speaks on its own (reminders, morning briefing, incoming calls, battery low).
     * Skipped if Jarvis is busy with you. [once] avoids repeating the same announcement within a minute.
     */
    fun announce(text: String, once: String? = null) {
        scope.launch {
            if (!initialized || isBusy || text.isBlank()) return@launch
            val now = System.currentTimeMillis()
            if (once != null) {
                recentAnnouncements.entries.removeAll { now - it.value > 60_000 }
                if (recentAnnouncements.containsKey(once)) return@launch
                recentAnnouncements[once] = now
            }
            job = scope.launch {
                try {
                    ChatLog.add(Who.JARVIS, text, "Jarvis (on its own)")
                    _question.value = ""
                    speakNow(text, allowInterrupt = false)
                } finally {
                    setStatus(Phase.IDLE, "Tap the mic and speak")
                }
            }
        }
    }

    /** Asks a question by voice and returns the spoken answer (or null). */
    private suspend fun askUser(question: String): String? {
        ChatLog.add(Who.JARVIS, question)
        speakNow(question)
        val quickYesNo: (String) -> Boolean = { Safety.parseYesNo(it) != null && Lang.words(it).size <= 3 }
        val answer = listenOnce(settings.speechLang, earlyAccept = quickYesNo) ?: listenOnce(settings.speechLang, earlyAccept = quickYesNo)
        answer?.let { ChatLog.add(Who.USER, it) }
        setStatus(Phase.ACTING, "Working…")
        return answer
    }

    /** SAFETY: asks a yes/no question by voice. Only a clear "yes" returns true. */
    private suspend fun confirm(question: String): Boolean {
        val answer = askUser(question)
        var yes = Safety.parseYesNo(answer)
        if (yes == null && answer != null) {
            val again = askUser(Lang.pick(Lang.detect(question), "Haan ya na?", "Yes or no?"))
            yes = Safety.parseYesNo(again)
        }
        return yes == true
    }

    /**
     * Listens in your chosen language. If nothing is recognised,
     * tries ONE more time in the other language (en-IN <-> hi-IN).
     */
    private suspend fun listenWithRetry(): String? {
        val first = settings.speechLang
        listenOnce(first)?.let { return it }
        val other = if (first == AppSettings.LANG_HI_IN) AppSettings.LANG_EN_IN else AppSettings.LANG_HI_IN
        setStatus(Phase.LISTENING, "Phir se boliye… ($other)")
        return listenOnce(other, statusAlreadySet = true)
    }

    private suspend fun listenOnce(
        lang: String,
        statusAlreadySet: Boolean = false,
        earlyAccept: ((String) -> Boolean)? = { LocalCommands.isCompleteQuickCommand(TextFixer.fix(it)) },
    ): String? {
        if (!statusAlreadySet) setStatus(Phase.LISTENING, "Listening… ($lang)")
        if (settings.micSound) {
            // Jarvis's own "ti-ding" instead of the phone's default mic beep
            speaker.sounds.listenStart()
            delay(130)
            speaker.sounds.muteSystemBeep()
        }
        val heard = listener.listen(lang, earlyAccept)
        if (settings.micSound && heard != null) speaker.sounds.listenEnd()
        return heard
    }

    private fun secs(ms: Long) = String.format(Locale.US, "%.1fs", ms / 1000.0)

    private fun setStatus(phase: Phase, message: String) {
        _status.value = Status(phase, message)
    }
}
