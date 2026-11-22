package com.jarvis.assistant

import android.content.Context
import android.util.Log
import com.jarvis.assistant.actions.ActionExecutor
import com.jarvis.assistant.actions.Outcome
import com.jarvis.assistant.actions.Safety
import com.jarvis.assistant.agent.ScreenAgent
import com.jarvis.assistant.brain.BrainResult
import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.brain.Lang
import com.jarvis.assistant.brain.LocalCommands
import com.jarvis.assistant.data.AppSettings
import com.jarvis.assistant.data.ChatLog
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
 *     listen -> understand (fast local rules or Gemini) -> act -> speak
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
        speaker = Speaker(app, settings)
        brain = JarvisBrain(settings)
        executor = ActionExecutor(app)
        listener = SpeechListener(app).apply {
            onLevel = { _micLevel.value = it }
            onPartial = { _status.value = Status(Phase.LISTENING, "“$it”") }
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
            if (greet) {
                setStatus(Phase.SPEAKING, "Ji sir?")
                speaker.speakQuick(Speaker.GREETING)
            }
            var text = typed ?: listenWithRetry()
            if (text == null) {
                setStatus(Phase.IDLE, "Kuch suna nahi. Tap the mic and try again.")
                return
            }
            // Up to 2 follow-up questions in one turn ("Kisko call karun?" -> "Mummy ko")
            var followUps = 0
            while (true) {
                ChatLog.add(Who.USER, text!!)
                if (Safety.isStopCommand(text)) {
                    speakNow(Lang.pick(Lang.detect(text), "Ji sir.", "Okay."))
                    break
                }
                val wantsMore = handleCommand(text)
                if (!wantsMore || followUps >= 2) break
                followUps++
                text = listenOnce(settings.speechLang) ?: break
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
     * Understands and carries out one command.
     * Returns true if Jarvis asked a follow-up question and wants to listen again.
     */
    private suspend fun handleCommand(text: String): Boolean {
        setStatus(Phase.THINKING, "Thinking…")
        val started = System.currentTimeMillis()

        // 1. Fast path: simple, clear commands run instantly without Gemini.
        var result: BrainResult? = LocalCommands.parseFast(text)?.takeIf { fast ->
            // Only take "open X" locally if such an app really exists; else let Gemini decide.
            fast.intent != "open_app" || executor.apps.find(fast.params.optString("app")) != null
        }
        var source = "fast"

        // 2. Gemini for everything else.
        if (result == null) {
            source = "gemini"
            // Show a live counter ("Thinking… 3s") so you can see Jarvis isn't stuck.
            val ticker = scope.launch {
                var s = 0
                while (true) {
                    delay(1000)
                    s++
                    setStatus(Phase.THINKING, "Thinking… ${s}s")
                }
            }
            result = try {
                withContext(Dispatchers.IO) { brain.think(text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ticker.cancel()
                ChatLog.add(Who.SYSTEM, e.message ?: "Gemini error")
                // 3. Gemini unreachable: try the offline rules.
                source = "offline"
                LocalCommands.parseOffline(text) ?: run {
                    val lang = Lang.detect(text)
                    speakWithPhoneVoice(Lang.pick(lang, "Sorry sir, Gemini se connect nahi ho paya. Internet check kijiye.",
                        "Sorry sir, I couldn't reach Gemini. Please check the internet."))
                    setStatus(Phase.IDLE, e.message ?: "Error")
                    return false
                }
            } finally {
                ticker.cancel()
            }
        }
        if (source == "gemini" && brain.lastModel.isNotEmpty() && brain.lastModel != settings.thinkModel) {
            source = "backup ${brain.lastModel}"
        }
        val r = result!!
        val thinkMs = System.currentTimeMillis() - started
        val understood = "${r.intent}" + (if (r.params.length() > 0) " ${r.params}" else "") + " · ${r.lang} · $source ${secs(thinkMs)}"
        Log.i(TAG, "understood: $understood")

        // Do it
        setStatus(Phase.ACTING, "Working…")
        val outcome: Outcome = executor.execute(r) { question -> confirm(question) }
        ChatLog.add(Who.JARVIS, outcome.say.ifBlank { "…" }, understood)

        if (outcome.say.isNotBlank()) speakNow(outcome.say)
        outcome.after?.invoke()

        // Phase 4: hand over to the screen agent
        outcome.screenGoal?.let { goal ->
            setStatus(Phase.ACTING, "Working on screen…")
            val summary = agent.run(goal, r.lang)
            ChatLog.add(Who.JARVIS, summary, "screen agent")
            speakNow(summary)
        }
        return outcome.followUp
    }

    // ------------------------------------------------------------------ voice helpers

    private suspend fun speakNow(text: String) {
        if (text.isBlank()) return
        val prev = _status.value.phase
        setStatus(Phase.SPEAKING, "Speaking…")
        speaker.speak(text)
        if (prev == Phase.ACTING) setStatus(Phase.ACTING, "Working…")
    }

    private suspend fun speakWithPhoneVoice(text: String) {
        setStatus(Phase.SPEAKING, "Speaking…")
        speaker.speakWithPhone(text)
    }

    /** Asks a question by voice and returns the spoken answer (or null). */
    private suspend fun askUser(question: String): String? {
        ChatLog.add(Who.JARVIS, question)
        speakNow(question)
        val answer = listenOnce(settings.speechLang) ?: listenOnce(settings.speechLang)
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

    private suspend fun listenOnce(lang: String, statusAlreadySet: Boolean = false): String? {
        if (!statusAlreadySet) setStatus(Phase.LISTENING, "Listening… ($lang)")
        return listener.listen(lang)
    }

    private fun secs(ms: Long) = String.format(Locale.US, "%.1fs", ms / 1000.0)

    private fun setStatus(phase: Phase, message: String) {
        _status.value = Status(phase, message)
    }
}
