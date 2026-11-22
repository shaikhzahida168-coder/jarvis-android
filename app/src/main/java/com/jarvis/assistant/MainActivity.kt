package com.jarvis.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.jarvis.assistant.service.BubbleService
import com.jarvis.assistant.ui.BootSequence
import com.jarvis.assistant.ui.HomeScreen
import com.jarvis.assistant.ui.JarvisTheme
import com.jarvis.assistant.ui.SettingsScreen
import com.jarvis.assistant.ui.SetupScreen
import com.jarvis.assistant.wake.VoskModel
import com.jarvis.assistant.wake.WakeWordService
import kotlinx.coroutines.launch

/**
 * The app's only Activity. Shows Home, Settings or Setup.
 * If opened by the tile/bubble with EXTRA_LISTEN, it starts listening at once.
 */
class MainActivity : ComponentActivity() {

    companion object {
        /** True while this screen is visible (needed to start microphone services). */
        @Volatile
        var isVisible = false
            private set

        private const val EXTRA_LISTEN = "listen"
        /** From the "Tap to turn on Hey Jarvis" notification after a reboot. */
        const val EXTRA_START_WAKE = "start_wake"
        /** Open a screen directly: "settings" or "setup". */
        const val EXTRA_SCREEN = "screen"

        /** Intent that opens Jarvis and starts listening (used by tile + bubble). */
        fun listenIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_LISTEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    private enum class Screen { HOME, SETTINGS, SETUP }

    private var screen by mutableStateOf(Screen.HOME)

    // If you pressed the mic before granting permission, start right after you allow it.
    private var listenAfterPermission = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result[Manifest.permission.RECORD_AUDIO] == true && listenAfterPermission) {
                Assistant.start()
            }
            listenAfterPermission = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Show the start-up animation once per launch (not again when the screen rotates).
        val playBoot = savedInstanceState == null && Assistant.settings.bootAnimation &&
            intent?.getBooleanExtra(EXTRA_LISTEN, false) != true
        setContent {
            JarvisTheme {
                var booting by rememberSaveable { mutableStateOf(playBoot) }
                Box {
                when (screen) {
                    Screen.SETTINGS -> {
                        BackHandler { screen = Screen.HOME }
                        SettingsScreen(onBack = { screen = Screen.HOME })
                    }
                    Screen.SETUP -> {
                        BackHandler { screen = Screen.HOME }
                        SetupScreen(onBack = { screen = Screen.HOME })
                    }
                    Screen.HOME -> HomeScreen(
                        onMicClick = { onMicPressed() },
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onOpenSetup = { screen = Screen.SETUP },
                    )
                }
                // Start-up animation on top; fades away when done (tap to skip)
                AnimatedVisibility(visible = booting, enter = fadeIn(), exit = fadeOut()) {
                    BootSequence(onDone = { booting = false })
                }
                }
            }
        }

        // First launch: ask for microphone (+ notifications on Android 13+).
        if (savedInstanceState == null) askPermissions(listenAfter = false)

        val s = Assistant.settings
        if (s.bubbleEnabled) BubbleService.start(this)
        // "Hey Jarvis": make sure the offline model is on the phone, then (re)start the service.
        lifecycleScope.launch {
            if (s.wakeEnabled && VoskModel.ensure(this@MainActivity)) WakeWordService.startIfEnabled(this@MainActivity)
        }
        // First launch on Wi-Fi: download the "Hey Jarvis" model in the background.
        VoskModel.downloadOnWifiInBackground(applicationContext)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        isVisible = true
    }

    override fun onStop() {
        isVisible = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.getStringExtra(EXTRA_SCREEN)) {
            "settings" -> screen = Screen.SETTINGS
            "setup" -> screen = Screen.SETUP
            "home" -> screen = Screen.HOME
        }
        intent.removeExtra(EXTRA_SCREEN)

        if (intent.getBooleanExtra(EXTRA_START_WAKE, false)) {
            intent.removeExtra(EXTRA_START_WAKE)
            WakeWordService.startIfEnabled(this)
        }
        if (intent.getBooleanExtra(EXTRA_LISTEN, false)) {
            intent.removeExtra(EXTRA_LISTEN) // don't re-trigger on screen rotation
            if (hasMic()) Assistant.start() else askPermissions(listenAfter = true)
        }
    }

    private fun onMicPressed() {
        if (hasMic()) Assistant.toggle() else askPermissions(listenAfter = true)
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions(listenAfter: Boolean) {
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            if (listenAfter) Assistant.start()
            return
        }
        listenAfterPermission = listenAfter
        permissionLauncher.launch(missing.toTypedArray())
    }
}
