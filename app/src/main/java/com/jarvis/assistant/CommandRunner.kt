package com.jarvis.assistant

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Single entry point for "the user said something to Jarvis". Only one command runs at a time. */
object CommandRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    fun chime() {
        runCatching {
            ToneGenerator(AudioManager.STREAM_MUSIC, 70).apply {
                startTone(ToneGenerator.TONE_PROP_ACK, 150)
            }
        }
    }

    /** Wake word heard with no command yet: chime, listen for the command, then run it. */
    fun listenAndRun(context: Context, onDone: () -> Unit = {}) {
        start(context, null, onDone)
    }

    /** Run an already-transcribed command (e.g. "Hey Claude, open YouTube" or typed text). */
    fun run(context: Context, command: String, onDone: () -> Unit = {}) {
        start(context, command, onDone)
    }

    fun cancel() {
        job?.cancel()
        Speaker.stop()
    }

    private fun start(context: Context, preset: String?, onDone: () -> Unit) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        Speaker.init(app)
        AssistantState.busy.value = true
        job = scope.launch {
            try {
                var command = preset
                if (command.isNullOrBlank()) {
                    AssistantState.setStatus("Listening…")
                    command = VoiceListener.listenOnce(app) { chime() }
                }
                if (command.isNullOrBlank()) {
                    AssistantState.setStatus("Didn't catch that")
                    return@launch
                }
                AssistantState.log("You: $command")
                val prefs = Prefs(app)
                if (prefs.apiKey.isBlank()) {
                    Speaker.speak("Please add your Claude API key in the Jarvis app first.")
                    return@launch
                }
                AssistantState.setStatus("Thinking…")
                val tools = PhoneTools(app) { question ->
                    AssistantState.log("Jarvis asks: $question")
                    Speaker.speak(question)
                    VoiceListener.listenOnce(app) { chime() }.also { AssistantState.log("You: ${it ?: "(nothing)"}") }
                }
                val agent = ClaudeAgent(prefs.apiKey, prefs.model, tools) { step ->
                    AssistantState.setStatus(step)
                    AssistantState.log("  · $step")
                }
                val ctx = "Phone: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android " +
                    "${android.os.Build.VERSION.RELEASE}. Local time: ${java.util.Date()}. Phone control " +
                    (if (PhoneControlService.isEnabled) "is enabled." else "is NOT enabled (screen tools will fail).")
                val reply = agent.run(command, ctx)
                AssistantState.log("Jarvis: $reply")
                AssistantState.setStatus("Speaking…")
                Speaker.speak(reply)
            } finally {
                AssistantState.setStatus("Idle")
                AssistantState.busy.value = false
                onDone()
            }
        }
    }
}
