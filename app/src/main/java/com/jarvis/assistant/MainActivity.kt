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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.jarvis.assistant.service.BubbleService
import com.jarvis.assistant.ui.HomeScreen
import com.jarvis.assistant.ui.JarvisTheme
import com.jarvis.assistant.ui.SettingsScreen

/**
 * The app's only screen holder. Shows Home or Settings.
 * If opened by the tile/bubble with EXTRA_LISTEN, it starts listening at once.
 */
class MainActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_LISTEN = "listen"

        /** Intent that opens Jarvis and starts listening (used by tile + bubble). */
        fun listenIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_LISTEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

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

        setContent {
            JarvisTheme {
                var showSettings by remember { mutableStateOf(false) }
                if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(onBack = { showSettings = false })
                } else {
                    HomeScreen(
                        onMicClick = { onMicPressed() },
                        onOpenSettings = { showSettings = true },
                    )
                }
            }
        }

        // First launch: ask for microphone (+ notifications on Android 13+).
        askPermissions(listenAfter = false)

        if (Assistant.settings.bubbleEnabled) BubbleService.start(this)
        handleListenIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleListenIntent(intent)
    }

    private fun handleListenIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_LISTEN, false) == true) {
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
