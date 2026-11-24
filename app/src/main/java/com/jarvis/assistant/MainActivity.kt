package com.jarvis.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/** Setup + test screen. Walks the user through every permission Jarvis needs. */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var checklist: TextView
    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var wakeButton: Button

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Speaker.init(this)
        setContentView(buildUi())

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { AssistantState.status.collect { statusView.text = "Status: $it" } }
                launch { AssistantState.log.collect { logView.text = it.takeLast(40).joinToString("\n") } }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("SetTextI18n")
    private fun buildUi(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        fun header(t: String) = col.addView(TextView(this).apply {
            text = t; textSize = 18f; setPadding(0, dp(20), 0, dp(6))
        })
        fun note(t: String) = col.addView(TextView(this).apply { text = t; textSize = 13f; alpha = 0.75f })
        fun button(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setOnClickListener { onClick() }
        }.also { col.addView(it) }
        fun field(hint: String, value: String, secret: Boolean = false) = EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT
            isSingleLine = true
        }.also { col.addView(it) }

        col.addView(TextView(this).apply { text = "Jarvis"; textSize = 28f })
        note("Say \"Hey Claude\" (or \"Claude\") and tell it what to do. Claude reads your screen and taps, types and swipes for you.")

        header("Setup checklist")
        checklist = TextView(this).apply { textSize = 15f; setLineSpacing(0f, 1.3f) }
        col.addView(checklist)

        header("1. Claude API key")
        note("Create one at console.anthropic.com. It is stored only on this phone.")
        val keyField = field("sk-ant-…", prefs.apiKey, secret = true)
        val modelField = field("Model", prefs.model)
        button("Save key") {
            prefs.apiKey = keyField.text.toString()
            prefs.model = modelField.text.toString()
            toast("Saved"); refresh()
        }

        header("2. Permissions")
        button("Grant microphone, calls, SMS, contacts, notifications") { requestPermissions() }

        header("3. Let Jarvis control the phone")
        note("Open Accessibility → Installed apps → \"Jarvis phone control\" → turn on.")
        button("Open Accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        header("4. Make Jarvis the default digital assistant")
        note("Choose Jarvis under Default apps → Digital assistant app. Then long-press Home / Power (or swipe up from a bottom corner) to talk to it.")
        button("Open Default apps settings") { openAssistantSettings() }

        header("5. Always-on \"Hey Claude\"")
        note("Keeps the microphone listening in the background (shows a notification). Uses more battery.")
        wakeButton = button("Start listening for \"Hey Claude\"") {
            if (prefs.wakeListenerEnabled) WakeWordService.stop(this) else {
                if (!hasMic()) { requestPermissions(); return@button }
                WakeWordService.start(this)
            }
            refresh()
        }
        button("Don't let Android kill the listener (battery)") { askIgnoreBattery() }
        val wakeField = field("Wake phrases, comma separated", prefs.wakeWords)
        button("Save wake phrases") { prefs.wakeWords = wakeField.text.toString(); toast("Saved") }

        header("Try it")
        val cmdField = field("Type a command, e.g. open YouTube and search lofi", "")
        button("Run typed command") {
            val c = cmdField.text.toString()
            if (c.isNotBlank()) CommandRunner.run(this, c)
        }
        button("Talk now") {
            if (hasMic()) CommandRunner.listenAndRun(this) else requestPermissions()
        }
        button("Stop") { CommandRunner.cancel() }
        statusView = TextView(this).apply { textSize = 15f; setPadding(0, dp(12), 0, dp(6)) }
        col.addView(statusView)
        logView = TextView(this).apply { textSize = 13f; setTextIsSelectable(true) }
        col.addView(logView)

        return ScrollView(this).apply { addView(col) }
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.SEND_SMS,
            Manifest.permission.READ_CONTACTS,
        )
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun openAssistantSettings() {
        val intents = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in intents) {
            try { startActivity(i); return } catch (_: Exception) {}
        }
    }

    @SuppressLint("BatteryLife")
    private fun askIgnoreBattery() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) { toast("Already allowed"); return }
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }

    private fun isDefaultAssistant(): Boolean {
        val rm = getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    private fun refresh() {
        if (!::checklist.isInitialized) return
        fun row(ok: Boolean, t: String) = (if (ok) "✅ " else "⬜ ") + t
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        checklist.text = listOf(
            row(prefs.apiKey.isNotBlank(), "Claude API key saved"),
            row(hasMic(), "Microphone permission"),
            row(PhoneControlService.isEnabled, "Phone control (Accessibility) on"),
            row(isDefaultAssistant(), "Default digital assistant"),
            row(prefs.wakeListenerEnabled, "\"Hey Claude\" listener running"),
            row(battery, "Battery optimisation off"),
        ).joinToString("\n")
        wakeButton.text = if (prefs.wakeListenerEnabled) "Stop listening for \"Hey Claude\""
        else "Start listening for \"Hey Claude\""
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
