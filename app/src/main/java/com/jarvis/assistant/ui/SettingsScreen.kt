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
import com.jarvis.assistant.brain.GeminiClient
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

    // Local copies so the text fields update as you type; each change is also saved.
    var apiKey by remember { mutableStateOf(s.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var thinkModel by remember { mutableStateOf(s.thinkModel) }
    var ttsModel by remember { mutableStateOf(s.ttsModel) }
    var voice by remember { mutableStateOf(s.voiceName) }
    var style by remember { mutableStateOf(s.stylePrompt) }
    var lang by remember { mutableStateOf(s.speechLang) }
    var phoneVoice by remember { mutableStateOf(s.phoneVoice) }
    var replyVoice by remember { mutableStateOf(s.replyVoice) }
    var bubble by remember { mutableStateOf(s.bubbleEnabled && Settings.canDrawOverlays(context)) }
    var voiceMsg by remember { mutableStateOf("") }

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

        // ---------------- Gemini ----------------
        Section("Gemini")
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it; s.apiKey = it },
            label = { Text("Gemini API key") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }) { Text("Get a free key at aistudio.google.com/apikey") }

        OutlinedTextField(
            value = thinkModel,
            onValueChange = { thinkModel = it; s.thinkModel = it },
            label = { Text("Thinking model") },
            supportingText = { Text("Default: ${AppSettings.DEFAULT_THINK_MODEL}. If busy, Jarvis uses: ${AppSettings.BACKUP_THINK_MODELS.joinToString()}") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        var pingMsg by remember { mutableStateOf("") }
        OutlinedButton(onClick = {
            pingMsg = "Testing ${s.thinkModel}…"
            scope.launch {
                pingMsg = try {
                    val (ms, model) = withContext(Dispatchers.IO) { GeminiClient.ping(s.apiKey, s.thinkModels()) }
                    "✓ Gemini answered in ${ms / 1000.0} s" +
                        if (model != s.thinkModel) " using backup model $model (${s.thinkModel} is busy right now)" else ""
                } catch (e: Exception) {
                    "✗ ${e.message}"
                }
            }
        }) { Text("Test connection") }
        if (pingMsg.isNotEmpty()) Text(pingMsg, color = Color.LightGray, fontSize = 13.sp)

        OutlinedTextField(
            value = ttsModel,
            onValueChange = { ttsModel = it; s.ttsModel = it },
            label = { Text("Voice (TTS) model") },
            supportingText = { Text("Default: ${AppSettings.DEFAULT_TTS_MODEL}. If busy: ${AppSettings.BACKUP_TTS_MODELS.joinToString()}, then phone voice") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // ---------------- Jarvis voice ----------------
        Section("Jarvis voice (Gemini)")
        Text("Speak replies with:", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = replyVoice == AppSettings.REPLY_VOICE_GEMINI,
                onClick = { replyVoice = AppSettings.REPLY_VOICE_GEMINI; s.replyVoice = replyVoice },
                label = { Text("Jarvis voice (best)") },
            )
            FilterChip(
                selected = replyVoice == AppSettings.REPLY_VOICE_PHONE,
                onClick = { replyVoice = AppSettings.REPLY_VOICE_PHONE; s.replyVoice = replyVoice },
                label = { Text("Phone voice (instant)") },
            )
        }
        Hint("Jarvis voice now streams, so it starts talking sooner. Saved quick phrases always use the Jarvis voice.")
        SimpleDropdown(
            label = "Voice",
            options = AppSettings.MALE_VOICES.map { it to it },
            selected = voice,
            onSelect = { voice = it; s.voiceName = it },
        )
        OutlinedTextField(
            value = style,
            onValueChange = { style = it; s.stylePrompt = it },
            label = { Text("Speaking style") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                voiceMsg = "Testing ${s.voiceName}…"
                scope.launch {
                    voiceMsg = try {
                        if (speaker.speakWithGemini("Ji sir, main Jarvis hoon. How can I help you today?")) {
                            "✓ Gemini voice works"
                        } else {
                            "Add your API key first"
                        }
                    } catch (e: Exception) {
                        "✗ ${e.message}"
                    }
                }
            }) { Text("Test voice") }
            OutlinedButton(onClick = {
                voiceMsg = "Preparing quick phrases…"
                scope.launch {
                    val n = speaker.prepareCommonPhrases()
                    voiceMsg = "$n of ${com.jarvis.assistant.voice.Speaker.COMMON_PHRASES.size} quick phrases ready" +
                        (speaker.lastError?.let { if (n == 0) " ($it)" else "" } ?: "")
                }
            }) { Text("Prepare quick phrases") }
        }
        if (voiceMsg.isNotEmpty()) Text(voiceMsg, color = Color.LightGray, fontSize = 13.sp)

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
        Hint("If nothing is heard, Jarvis automatically tries once more in the other language.")

        // ---------------- Fallback voice ----------------
        Section("Backup voice (offline)")
        Hint("Used when there's no internet or Gemini fails.")
        val autoName = speaker.phoneTts.autoPickMale()?.name ?: "none found"
        SimpleDropdown(
            label = "Phone voice",
            options = listOf(AppSettings.PHONE_VOICE_AUTO to "Auto: male India ($autoName)") +
                phoneVoices.map { v ->
                    v.name to v.name + (if (v.isNetworkConnectionRequired) " (online)" else "")
                },
            selected = phoneVoice,
            onSelect = { phoneVoice = it; s.phoneVoice = it },
        )
        OutlinedButton(onClick = {
            scope.launch { speaker.speakWithPhone("Ji sir, yeh meri backup awaaz hai. This is my backup voice.") }
        }) { Text("Test backup voice") }
        if (phoneVoices.isEmpty()) {
            Hint("No India voices found. Install \"Speech Services by Google\" from Play Store, then in its settings download English (India) and Hindi voices.")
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
                        // Save "Ji sir, bataiye." etc. in the Jarvis voice so the greeting is instant.
                        if (s.apiKey.isNotBlank()) speaker.prepareCommonPhrases()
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
        Hint("Works offline over any app. Say \"Hey Jarvis\" → Jarvis answers \"Ji sir, bataiye\" → say your command. Starts again after reboot.")

        Spacer(Modifier.height(40.dp))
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
