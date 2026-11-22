package com.jarvis.assistant

import android.content.Context
import com.jarvis.assistant.brain.GeminiClient
import com.jarvis.assistant.brain.JarvisBrain
import com.jarvis.assistant.data.AppSettings
import com.jarvis.assistant.data.ChatLog
import com.jarvis.assistant.data.Who
import com.jarvis.assistant.voice.ListenException
import com.jarvis.assistant.voice.SpeechListener
import com.jarvis.assistant.voice.Speaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What Jarvis is doing right now (drives the mic button colour/text). */
enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }

data class Status(val phase: Phase, val message: String)

/**
 * The heart of Jarvis. One conversation turn:
 *     listen  ->  ask Gemini  ->  speak the reply
 * It's a single shared object so the app screen, Quick Settings tile
 * and floating bubble all control the same Jarvis.
 */
object Assistant {

    lateinit var settings: AppSettings
        private set
    lateinit var speaker: Speaker
        private set
    private lateinit var listener: SpeechListener
    private lateinit var brain: JarvisBrain

    // Everything runs on the main thread; slow work hops to Dispatchers.IO.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val _status = MutableStateFlow(Status(Phase.IDLE, "Tap the mic and speak"))
    val status: StateFlow<Status> = _status

    /** Mic loudness 0..1 for the pulsing animation. */
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel

    fun init(context: Context) {
        val app = context.applicationContext
        settings = AppSettings(app)
        speaker = Speaker(app, settings)
        brain = JarvisBrain(settings)
        listener = SpeechListener(app).apply {
            onLevel = { _micLevel.value = it }
            onPartial = { _status.value = Status(Phase.LISTENING, "“$it”") }
        }
    }

    val isBusy: Boolean get() = job?.isActive == true

    /** Mic button / tile / bubble: start a turn, or stop if one is running. */
    fun toggle() {
        if (isBusy) stop() else start()
    }

    fun start() {
        if (isBusy) return
        job = scope.launch { runTurn() }
    }

    /** Stops listening/thinking/speaking immediately. */
    fun stop() {
        job?.cancel()
        speaker.stop()
        _micLevel.value = 0f
        setStatus(Phase.IDLE, "Stopped. Tap the mic to speak.")
    }

    /** Speaks a sentence outside a normal turn (e.g. "Test voice" button). */
    fun say(text: String) {
        if (isBusy) stop()
        job = scope.launch {
            try {
                setStatus(Phase.SPEAKING, "Speaking…")
                speaker.speak(text)
            } finally {
                setStatus(Phase.IDLE, "Tap the mic and speak")
            }
        }
    }

    private suspend fun runTurn() {
        try {
            speaker.stop()
            // Open the connection to Gemini now, while you're still talking.
            scope.launch(Dispatchers.IO) { GeminiClient.warmUp() }

            // 1. LISTEN
            val heard = listenWithRetry()
            if (heard == null) {
                setStatus(Phase.IDLE, "Kuch suna nahi. Tap the mic and try again.")
                return
            }
            ChatLog.add(Who.USER, heard)

            // 2. THINK
            setStatus(Phase.THINKING, "Thinking…")
            val thinkStart = System.currentTimeMillis()
            val result = try {
                withContext(Dispatchers.IO) { brain.think(heard) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatLog.add(Who.SYSTEM, e.message ?: "Gemini error")
                setStatus(Phase.SPEAKING, "Gemini se connect nahi ho paya")
                // Use the phone voice: if Gemini is down, Gemini TTS will be too.
                speaker.speakWithPhone("Sorry sir, Gemini se connect nahi ho paya.")
                setStatus(Phase.IDLE, e.message ?: "Error")
                return
            }
            val understood = "understood: ${result.intent}" +
                (if (result.params.length() > 0) " ${result.params}" else "") +
                " · ${result.lang}"
            val thinkMs = System.currentTimeMillis() - thinkStart
            ChatLog.add(Who.JARVIS, result.reply, understood)

            // 3. SPEAK
            setStatus(Phase.SPEAKING, "Speaking…")
            speaker.speak(result.reply)

            // Show how long each step took, e.g. "think 1.8s · voice 0.9s"
            ChatLog.updateLastDetail("$understood\nthink ${secs(thinkMs)} · voice ${secs(speaker.lastFirstSoundMs)}")
            setStatus(Phase.IDLE, "Tap the mic and speak")
        } catch (e: CancellationException) {
            throw e
        } catch (e: ListenException) {
            ChatLog.add(Who.SYSTEM, e.message ?: "Listening error")
            setStatus(Phase.IDLE, e.message ?: "Listening error")
        } catch (e: Exception) {
            ChatLog.add(Who.SYSTEM, "Error: ${e.message}")
            setStatus(Phase.IDLE, "Error: ${e.message}")
        }
    }

    /**
     * Listens in your chosen language. If nothing is recognised,
     * tries ONE more time in the other language (en-IN <-> hi-IN).
     */
    private suspend fun listenWithRetry(): String? {
        val first = settings.speechLang
        setStatus(Phase.LISTENING, "Listening… ($first)")
        listener.listen(first)?.let { return it }

        val other = if (first == AppSettings.LANG_HI_IN) AppSettings.LANG_EN_IN else AppSettings.LANG_HI_IN
        setStatus(Phase.LISTENING, "Phir se boliye… ($other)")
        return listener.listen(other)
    }

    private fun secs(ms: Long) = String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)

    private fun setStatus(phase: Phase, message: String) {
        _status.value = Status(phase, message)
    }
}
