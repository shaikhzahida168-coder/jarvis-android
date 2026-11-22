package com.jarvis.assistant.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.data.AppSettings
import com.jarvis.assistant.service.BubbleService
import com.jarvis.assistant.wake.VoskModel
import com.jarvis.assistant.wake.WakeWordService
import com.jarvis.assistant.brain.GroqClient
import com.jarvis.assistant.data.Memory
import com.jarvis.assistant.proactive.Reminders
import com.jarvis.assistant.voice.OrpheusTts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings. Every change is saved on the phone immediately; no Save button needed.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val s = Assistant.settings
    val speaker = Assistant.speaker
    val scope = rememberCoroutineScope()

    // Local copies so the fields update as you type; each change is also saved.
    var groqKey by remember { mutableStateOf(s.groqKey) }
    var showKey by remember { mutableStateOf(false) }
    var brainModel by remember { mutableStateOf(s.brainModel) }
    var agentModel by remember { mutableStateOf(s.agentModel) }
    var showAdvanced by remember { mutableStateOf(false) }
    var lang by remember { mutableStateOf(s.speechLang) }
    var phoneVoice by remember { mutableStateOf(s.phoneVoice) }
    var rate by remember { mutableFloatStateOf(s.speechRate) }
    var pitch by remember { mutableFloatStateOf(s.speechPitch) }
    var bubble by remember { mutableStateOf(s.bubbleEnabled && Settings.canDrawOverlays(context)) }
    var pingMsg by remember { mutableStateOf("") }

    val phoneVoices by speaker.phoneTts.voices.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { speaker.phoneTts.awaitReady() }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = JarvisCyan)
            }
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = JarvisCyan)
        }

        // ---------------- AI brain ----------------
        Section("AI brain (Groq – super fast)")
        Hint("Phone commands (open apps, call, torch, alarms…) work instantly without this. The key is for questions and conversation.")
        OutlinedTextField(
            value = groqKey,
            onValueChange = { groqKey = it; s.groqKey = it },
            label = { Text("Groq API key") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))
        }) { Text("Get a free key at console.groq.com/keys") }
        OutlinedButton(onClick = {
            pingMsg = "Testing…"
            scope.launch {
                pingMsg = try {
                    val (ms, model) = withContext(Dispatchers.IO) { GroqClient.ping(s.groqKey, s.brainModels()) }
                    "✓ AI answered in ${ms / 1000.0} s ($model)"
                } catch (e: Exception) {
                    "✗ ${e.message}"
                }
            }
        }) { Text("Test connection") }
        if (pingMsg.isNotEmpty()) Text(pingMsg, color = Color.LightGray, fontSize = 13.sp)

        TextButton(onClick = { showAdvanced = !showAdvanced }) {
            Text(if (showAdvanced) "Hide advanced ▴" else "Advanced (AI models) ▾")
        }
        if (showAdvanced) {
            OutlinedTextField(
                value = brainModel,
                onValueChange = { brainModel = it; s.brainModel = it },
                label = { Text("Conversation model") },
                supportingText = { Text("Default: ${AppSettings.DEFAULT_BRAIN_MODEL}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = agentModel,
                onValueChange = { agentModel = it; s.agentModel = it },
                label = { Text("Screen-control model") },
                supportingText = { Text("Default: ${AppSettings.DEFAULT_AGENT_MODEL}. Backups: ${AppSettings.BACKUP_MODELS.joinToString()}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ---------------- Voice ----------------
        Section("Jarvis voice")
        var engine by remember { mutableStateOf(s.voiceEngine) }
        var aiVoice by remember { mutableStateOf(s.aiVoice) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = engine == AppSettings.VOICE_PHONE,
                onClick = { engine = AppSettings.VOICE_PHONE; s.voiceEngine = engine },
                label = { Text("Phone voice (instant, Hinglish)") },
            )
            FilterChip(
                selected = engine == AppSettings.VOICE_AI,
                onClick = { engine = AppSettings.VOICE_AI; s.voiceEngine = engine },
                label = { Text("AI voice (natural)") },
            )
        }
        if (engine == AppSettings.VOICE_AI) {
            SimpleDropdown(
                label = "AI voice",
                options = OrpheusTts.VOICES.map { it to it.replaceFirstChar { c -> c.uppercase() } + if (it in listOf("troy", "daniel", "austin")) " (male)" else " (female)" },
                selected = aiVoice,
                onSelect = { aiVoice = it; s.aiVoice = it },
            )
            Hint("Natural English voice by Groq (~0.5 s). Hinglish sounds best with the phone voice. One-time step: open the link below, sign in and accept the voice model's terms.")
            TextButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OrpheusTts.TERMS_URL)))
            }) { Text("Accept AI voice terms on console.groq.com") }
            speaker.lastAiVoiceError?.let { Hint("Last AI voice problem: $it") }
        }
        val autoName = speaker.phoneTts.autoPickMale()?.name ?: "none found"
        SimpleDropdown(
            label = "Voice",
            options = listOf(AppSettings.PHONE_VOICE_AUTO to "Auto: male India ($autoName)") +
                phoneVoices.map { v ->
                    v.name to v.name + (if (v.isNetworkConnectionRequired) " (online)" else "")
                },
            selected = phoneVoice,
            onSelect = { phoneVoice = it; s.phoneVoice = it },
        )
        Text("Speed: ${"%.2f".format(rate)}", color = Color.White, fontSize = 14.sp)
        Slider(value = rate, onValueChange = { rate = it; s.speechRate = it }, valueRange = 0.7f..1.5f)
        Text("Depth (lower = deeper): ${"%.2f".format(pitch)}", color = Color.White, fontSize = 14.sp)
        Slider(value = pitch, onValueChange = { pitch = it; s.speechPitch = it }, valueRange = 0.6f..1.2f)
        OutlinedButton(onClick = {
            scope.launch { speaker.speak("Ji sir, main Jarvis hoon. All systems are online. How can I help you?") }
        }) { Text("Test voice") }
        Hint("Tip: try each en-in / hi-in voice in the list and keep the deepest one. If the list is empty, install \"Speech Services by Google\" and download English (India) voices in its settings.")

        // ---------------- Listening ----------------
        Section("Listening language")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = lang == AppSettings.LANG_EN_IN,
                onClick = { lang = AppSettings.LANG_EN_IN; s.speechLang = lang },
                label = { Text("English + Hinglish (en-IN)") },
            )
            FilterChip(
                selected = lang == AppSettings.LANG_HI_IN,
                onClick = { lang = AppSettings.LANG_HI_IN; s.speechLang = lang },
                label = { Text("Hindi (hi-IN)") },
            )
        }

        // ---------------- Conversation ----------------
        Section("Conversation")
        var continuous by remember { mutableStateOf(s.continuousConversation) }
        var bargeIn by remember { mutableStateOf(s.interruptByVoice) }
        var micSound by remember { mutableStateOf(s.micSound) }
        SwitchRow("Keep listening after answering (no need to say Hey Jarvis again)", continuous) { continuous = it; s.continuousConversation = it }
        SwitchRow("Interrupt Jarvis by talking while it speaks", bargeIn) { bargeIn = it; s.interruptByVoice = it }
        SwitchRow("Jarvis sound when the mic turns on", micSound) { micSound = it; s.micSound = it }
        OutlinedButton(onClick = { speaker.sounds.listenStart() }) { Text("Play mic sound") }

        // ---------------- Proactive ----------------
        Section("Proactive Jarvis")
        var briefing by remember { mutableStateOf(s.briefingEnabled) }
        var bHour by remember { mutableIntStateOf(s.briefingHour) }
        var bMin by remember { mutableIntStateOf(s.briefingMinute) }
        var city by remember { mutableStateOf(s.city) }
        var battery by remember { mutableStateOf(s.batteryAlert) }
        SwitchRow("Morning briefing (date, battery, reminders, weather)", briefing) {
            briefing = it; s.briefingEnabled = it; Reminders.scheduleBriefing(context)
        }
        if (briefing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Time: %d:%02d".format(bHour, bMin), color = Color.White, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = {
                    android.app.TimePickerDialog(context, { _, h, m ->
                        bHour = h; bMin = m; s.briefingHour = h; s.briefingMinute = m; Reminders.scheduleBriefing(context)
                    }, bHour, bMin, false).show()
                }) { Text("Change") }
            }
            OutlinedTextField(
                value = city,
                onValueChange = { city = it; s.city = it },
                label = { Text("Your city (for weather)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SwitchRow("Warn me when battery is low (15%)", battery) { battery = it; s.batteryAlert = it }
        Text("Reminders", color = Color.White, fontWeight = FontWeight.Bold)
        Hint("Say \"5 baje yaad dilana ki mummy ko call karna hai\" or \"remind me in 20 minutes to …\".")
        val fmt = remember { java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.ENGLISH) }
        if (Reminders.list.isEmpty()) Hint("No reminders.")
        Reminders.list.sortedBy { it.timeMillis }.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("• ${fmt.format(java.util.Date(r.timeMillis))} – ${r.text}", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                TextButton(onClick = { Reminders.remove(context, r.id) }) { Text("Delete") }
            }
        }

        // ---------------- Notifications ----------------
        Section("Messages & calls")
        var calls by remember { mutableStateOf(s.announceCalls) }
        var msgs by remember { mutableStateOf(s.announceMessages) }
        Hint(if (SetupHelper.isNotificationAccessEnabled(context)) "✓ Notification access is on." else "Needs Notification access: Setup screen → 3b.")
        SwitchRow("Announce incoming calls (\"Papa ka call aa raha hai\")", calls) { calls = it; s.announceCalls = it }
        SwitchRow("Read new messages aloud automatically", msgs) { msgs = it; s.announceMessages = it }
        Hint("Or ask any time: \"naye messages padho\", \"Rahul ko reply karo ki main aa raha hoon\".")

        // ---------------- Memory ----------------
        Section("Jarvis memory")
        Hint("Say \"yaad rakhna ki ...\" / \"remember that ...\", or just tell Jarvis about yourself. Saved only on this phone.")
        if (Memory.facts.isEmpty()) Hint("Nothing remembered yet.")
        Memory.facts.toList().forEach { fact ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("• $fact", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                TextButton(onClick = { Memory.remove(fact) }) { Text("Forget") }
            }
        }
        if (Memory.facts.isNotEmpty()) {
            OutlinedButton(onClick = { Memory.clear() }) { Text("Forget everything") }
        }

        // ---------------- Bubble ----------------
        Section("Floating bubble")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show Jarvis bubble over other apps", Modifier.weight(1f), color = Color.White)
            Switch(checked = bubble, onCheckedChange = { on ->
                if (on && !Settings.canDrawOverlays(context)) {
                    // Must allow "Display over other apps" first.
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                    s.bubbleEnabled = true // will start next time you open Jarvis
                    return@Switch
                }
                bubble = on
                s.bubbleEnabled = on
                if (on) BubbleService.start(context) else BubbleService.stop(context)
            })
        }
        Hint("Tap bubble = talk. Tap while Jarvis is busy = stop. Drag to move.")

        // ---------------- Look ----------------
        Section("Look")
        var boot by remember { mutableStateOf(s.bootAnimation) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Start-up animation when Jarvis opens", Modifier.weight(1f), color = Color.White)
            Switch(checked = boot, onCheckedChange = { boot = it; s.bootAnimation = it })
        }

        // ---------------- Wake word ----------------
        Section("\"Hey Jarvis\" (hands-free)")
        val modelStatus by VoskModel.progress.collectAsStateWithLifecycle()
        var wake by remember { mutableStateOf(s.wakeEnabled) }
        var saver by remember { mutableStateOf(s.wakeBatterySaver) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Listen for \"Hey Jarvis\"", Modifier.weight(1f), color = Color.White)
            Switch(checked = wake, onCheckedChange = { on ->
                wake = on
                s.wakeEnabled = on
                if (on) {
                    scope.launch {
                        // Downloads the offline model the first time (~40 MB), then starts.
                        if (VoskModel.ensure(context)) WakeWordService.start(context)
                    }
                } else {
                    WakeWordService.stop(context)
                }
            })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Battery saver: only while screen is on or charging", Modifier.weight(1f), color = Color.White)
            Switch(checked = saver, onCheckedChange = { saver = it; s.wakeBatterySaver = it })
        }
        if (modelStatus.isNotEmpty()) Hint(modelStatus)
        Hint("Works offline over any app. Say \"Hey Jarvis\" → Jarvis answers \"Ji sir?\" → say your command. Starts again after reboot.")

        Spacer(Modifier.height(40.dp))
    }
}

/** A label with an on/off switch. */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider(color = Color.DarkGray)
    Text(title, color = JarvisCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

@Composable
private fun Hint(text: String) = Text(text, color = Color.Gray, fontSize = 13.sp)

/** A button that opens a list to choose from. options = (value, label). */
@Composable
private fun SimpleDropdown(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: selected
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: $current ▾", maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(value); open = false })
            }
        }
    }
}
