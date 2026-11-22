package com.jarvis.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Phase 6: one screen with every permission and vivo setting Jarvis needs.
 * Green ✓ = done. Tap a button to fix the ones that aren't.
 */
@Composable
fun SetupScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    // Re-check everything whenever you come back to this screen from Settings.
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = JarvisCyan) }
            Text("Setup", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = JarvisCyan)
        }
        Hint2("Do these once. Come back here any time; green ✓ means done.")

        // ---------- 1. Permissions ----------
        Header("1. Permissions")
        val perms = SetupHelper.runtimePermissions()
        perms.forEach { (name, perm) ->
            StatusRow(name, SetupHelper.hasPermission(context, perm), refresh)
        }
        OutlinedButton(onClick = {
            permLauncher.launch(perms.map { it.second }.toTypedArray())
        }) { Text("Allow all permissions") }
        Hint2("If a permission says \"denied\" forever, open App info → Permissions and allow it there.")
        OutlinedButton(onClick = { SetupHelper.openAppInfo(context) }) { Text("Open App info") }

        // ---------- 2. Overlay ----------
        Header("2. Display over other apps")
        StatusRow("Floating bubble allowed", SetupHelper.canDrawOverlays(context), refresh)
        OutlinedButton(onClick = { SetupHelper.openOverlaySettings(context) }) { Text("Allow display over other apps") }

        // ---------- 3. Accessibility ----------
        Header("3. Accessibility (screen control)")
        StatusRow("Jarvis accessibility service ON", SetupHelper.isAccessibilityEnabled(context), refresh)
        Hint2(
            "Android 13+ blocks this for apps installed from a file. If Jarvis is greyed out:\n" +
                "a) Tap \"Open App info\" → ⋮ (top-right) → \"Allow restricted settings\" → confirm.\n" +
                "b) Then tap \"Open Accessibility\" → Installed apps / Downloaded apps → Jarvis → ON.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { SetupHelper.openAppInfo(context) }) { Text("Open App info") }
            OutlinedButton(onClick = { SetupHelper.openAccessibilitySettings(context) }) { Text("Open Accessibility") }
        }

        // ---------- 3b. Notification access ----------
        Header("3b. Notification access (read & reply messages)")
        StatusRow("Jarvis can read notifications", SetupHelper.isNotificationAccessEnabled(context), refresh)
        Hint2("Lets Jarvis read new WhatsApp/SMS messages, reply by voice and announce calls. Also needs \"Allow restricted settings\" (step 3a).")
        OutlinedButton(onClick = { SetupHelper.openNotificationAccess(context) }) { Text("Open Notification access") }

        // ---------- 4. vivo battery ----------
        Header("4. vivo: stop Jarvis being killed")
        StatusRow("Battery optimization ignored", SetupHelper.isIgnoringBatteryOptimizations(context), refresh)
        OutlinedButton(onClick = { SetupHelper.requestIgnoreBatteryOptimizations(context) }, Modifier.fillMaxWidth()) {
            Text("Ignore battery optimization")
        }
        OutlinedButton(onClick = { SetupHelper.openVivoBackgroundPower(context) }, Modifier.fillMaxWidth()) {
            Text("Background power → Jarvis → Allow")
        }
        Hint2("vivo: Settings → Battery → Background power consumption management → Jarvis → Allow.")
        OutlinedButton(onClick = { SetupHelper.openVivoAutostart(context) }, Modifier.fillMaxWidth()) {
            Text("Autostart / Auto-launch → Jarvis ON")
        }
        Hint2("vivo: Settings → Apps → Autostart (or i Manager → App manager → Auto-launch) → Jarvis ON.")
        Hint2("Also: open Recent apps, pull the Jarvis card down (or tap ⋮) and choose Lock 🔒, so vivo doesn't close it.")

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Header(text: String) {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider(color = Color.DarkGray)
    Text(text, color = JarvisCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

@Composable
private fun Hint2(text: String) = Text(text, color = Color.Gray, fontSize = 13.sp)

/** A line like "✓ Microphone" (green) or "✗ Microphone" (red). */
@Composable
private fun StatusRow(label: String, ok: Boolean, @Suppress("UNUSED_PARAMETER") refresh: Int) {
    Text(
        (if (ok) "✓  " else "✗  ") + label,
        color = if (ok) Color(0xFF69F0AE) else Color(0xFFFF8A80),
        fontSize = 15.sp,
    )
}
