package com.jarvis.assistant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.OutlinedTextField
import android.content.Context
import android.os.BatteryManager
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import com.jarvis.assistant.data.Memory
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.Assistant
import com.jarvis.assistant.Phase
import com.jarvis.assistant.R
import com.jarvis.assistant.data.ChatEntry
import com.jarvis.assistant.data.ChatLog
import com.jarvis.assistant.data.Who

/** Main screen: chat log on top, status text + big mic button at the bottom. */
@Composable
fun HomeScreen(onMicClick: () -> Unit, onOpenSettings: () -> Unit, onOpenSetup: () -> Unit) {
    val status by Assistant.status.collectAsStateWithLifecycle()
    val level by Assistant.micLevel.collectAsStateWithLifecycle()
    val accent by animateColorAsState(phaseColor(status.phase), label = "accent")

    // Live animated HUD behind everything
    Box(Modifier.fillMaxSize().background(Color(0xFF020409))) {
    HudBackground(accent)
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(), // keep away from status bar / nav bar
    ) {
        // ----- Top bar -----
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "J.A.R.V.I.S",
                color = JarvisCyan,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSetup) { Text("Setup", color = JarvisCyan) }
            IconButton(onClick = { ChatLog.clear() }) {
                Icon(Icons.Default.Delete, contentDescription = "Clear chat", tint = Color.Gray)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = JarvisCyan)
            }
        }

        // ----- HUD gauges -----
        HudGauges(accent)

        // ----- Chat log -----
        val listState = rememberLazyListState()
        LaunchedEffect(ChatLog.entries.size) {
            if (ChatLog.entries.isNotEmpty()) listState.animateScrollToItem(ChatLog.entries.size - 1)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ChatLog.entries.isEmpty()) {
                Text(
                    "Try saying:\n\n“WhatsApp kholo”\n“Torch on karo aur volume full karo”\n“Mummy ko call karo”\n" +
                        "“Kal subah saade 6 baje ka alarm laga do”\n“Arijit Singh ka gaana chalao”\n“Yaad rakhna ki mera birthday 5 June ko hai”",
                    color = Color.Gray,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ChatLog.entries) { ChatBubble(it) }
            }
        }

        // ----- Type a command instead of speaking (handy in noisy places) -----
        var typed by remember { mutableStateOf("") }
        fun sendTyped() {
            val cmd = typed.trim()
            if (cmd.isNotEmpty()) {
                Assistant.runText(cmd)
                typed = ""
            }
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = { Text("Or type a command…") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { sendTyped() }),
            trailingIcon = {
                IconButton(onClick = { sendTyped() }) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = JarvisCyan)
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )

        // ----- Status + mic -----
        Text(
            status.message,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ArcReactor(accent, level, size = 150.dp, onClick = onMicClick)
        }
        Spacer(Modifier.height(16.dp))
    }
    }
}

/** Colour for what Jarvis is doing: cyan idle, red listening, gold thinking, green speaking, purple working. */
fun phaseColor(phase: Phase): Color = when (phase) {
    Phase.IDLE -> JarvisCyan
    Phase.LISTENING -> Color(0xFFFF5252)
    Phase.THINKING -> Color(0xFFFFC107)
    Phase.SPEAKING -> Color(0xFF69F0AE)
    Phase.ACTING -> Color(0xFFB388FF)
}

/** Battery %, voice mode and Hey Jarvis status as little HUD rings. */
@Composable
private fun HudGauges(accent: Color) {
    val context = LocalContext.current
    var battery by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        while (true) {
            battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            delay(30_000)
        }
    }
    val s = Assistant.settings
    val memoryCount = Memory.facts.size
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        MiniGauge(battery / 100f, "$battery%", "POWER", accent)
        MiniGauge((memoryCount / 20f).coerceAtMost(1f), "$memoryCount", "MEMORY", accent)
        MiniGauge(if (s.wakeEnabled) 1f else 0f, if (s.wakeEnabled) "ON" else "OFF", "HEY JARVIS", accent)
        MiniGauge(if (s.groqKey.isNotBlank()) 1f else 0f, if (s.groqKey.isNotBlank()) "OK" else "—", "AI BRAIN", accent)
    }
}

/** One chat message: yours on the right, Jarvis on the left, errors in red. */
@Composable
private fun ChatBubble(entry: ChatEntry) {
    if (entry.who == Who.SYSTEM_INFO) {
        // Small grey progress line (e.g. "step 2: tap #7")
        Text(entry.text, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        return
    }
    val mine = entry.who == Who.USER
    val bg = when (entry.who) {
        Who.USER -> Color(0xCC16323F)
        Who.JARVIS -> Color(0xCC0B1A24)
        Who.SYSTEM, Who.SYSTEM_INFO -> Color(0xCC3A1414)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                when (entry.who) { Who.USER -> "You"; Who.JARVIS -> "Jarvis"; else -> "Problem" },
                color = if (mine) Color.LightGray else JarvisCyan,
                fontSize = 11.sp,
            )
            Text(entry.text, color = Color.White, fontSize = 16.sp)
            entry.detail?.let { Text(it, color = Color.Gray, fontSize = 11.sp) }
        }
    }
}
