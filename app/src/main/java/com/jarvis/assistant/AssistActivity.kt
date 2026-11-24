package com.jarvis.assistant

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Small popup shown when the assistant is invoked from the system (long-press home/power,
 * corner swipe, headset button) or from the voice interaction session.
 * It listens for one command, hands it to [CommandRunner] and gets out of the way so Claude
 * can operate the app underneath.
 */
class AssistActivity : AppCompatActivity() {

    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        statusView = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            text = "Listening…"
        }
        setContentView(LinearLayout(this).apply {
            setPadding(pad, pad, pad, pad)
            addView(statusView)
        })
        setFinishOnTouchOutside(true)
        start()
    }

    private fun start() {
        Speaker.init(this)
        if (AssistantState.busy.value) {
            CommandRunner.cancel()
        }
        AssistantState.busy.value = true
        lifecycleScope.launch {
            val command = VoiceListener.listenOnce(this@AssistActivity) {
                CommandRunner.chime()
                statusView.text = "Listening…"
            }
            AssistantState.busy.value = false
            if (command.isNullOrBlank()) {
                statusView.text = "Didn't catch that"
                statusView.postDelayed({ finish() }, 900)
                return@launch
            }
            statusView.text = "“$command”"
            CommandRunner.run(applicationContext, command)
            statusView.postDelayed({ finish() }, 600)
        }
    }
}
