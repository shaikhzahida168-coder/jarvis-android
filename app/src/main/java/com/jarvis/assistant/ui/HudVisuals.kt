package com.jarvis.assistant.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/*
 * The animated "Iron Man HUD" look. Everything here is drawn with code
 * (no video files), so it costs nothing in app size and reacts to Jarvis:
 * the colour follows what Jarvis is doing and the core pulses with your voice.
 */

/** A circuit line from the centre outwards, in 0..1 screen coordinates. */
private class Trace(val points: List<Offset>, val offset: Float)

/** Builds random circuit traces (same every time thanks to the fixed seed). */
private fun makeTraces(count: Int): List<Trace> {
    val rnd = Random(7)
    val dirs = listOf(
        Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f),
        Offset(0.7f, 0.7f), Offset(-0.7f, 0.7f), Offset(0.7f, -0.7f), Offset(-0.7f, -0.7f),
    )
    return List(count) { i ->
        var p = Offset(0.5f + (rnd.nextFloat() - 0.5f) * 0.12f, 0.42f + (rnd.nextFloat() - 0.5f) * 0.12f)
        var d = dirs[i % 4] // start straight out of the "chip"
        val pts = mutableListOf(p)
        repeat(3 + rnd.nextInt(3)) {
            val len = 0.08f + rnd.nextFloat() * 0.22f
            p = Offset(p.x + d.x * len, p.y + d.y * len * 0.6f)
            pts.add(p)
            d = dirs[rnd.nextInt(dirs.size)]
        }
        Trace(pts, rnd.nextFloat())
    }
}

/**
 * Full-screen moving background: dark gradient, scrolling grid, circuit
 * traces with energy pulses running along them, and floating particles.
 */
@Composable
fun HudBackground(accent: Color, modifier: Modifier = Modifier) {
    val traces = remember { makeTraces(20) }
    val particles = remember { List(36) { Triple(Random.nextFloat(), Random.nextFloat(), 0.3f + Random.nextFloat()) } }
    val t = rememberInfiniteTransition(label = "hud")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "pulse")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(20000, easing = LinearEasing)), label = "drift")

    Spacer(
        modifier.fillMaxSize().drawWithCache {
            // Built once per screen size (cheap frames): trace paths + grid spacing.
            val w = size.width
            val h = size.height
            val paths = traces.map { tr ->
                Path().apply {
                    moveTo(tr.points[0].x * w, tr.points[0].y * h)
                    for (pt in tr.points.drop(1)) lineTo(pt.x * w, pt.y * h)
                }
            }
            val step = 34.dp.toPx()
            val pulseLen = 0.06f * maxOf(w, h)
            val gap = 2.2f * maxOf(w, h)
            val dot = 3.dp.toPx()
            val particleR = 1.6.dp.toPx()
            val c = 22.dp.toPx()
            val m = 10.dp.toPx()
            val glow = Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color(0xFF020409)), Offset(w / 2, h * 0.42f), maxOf(w, h) * 0.8f)
            val baseStroke = Stroke(1.5f)

            onDrawBehind {
                drawRect(glow)
                // Scrolling grid
                val shift = drift * step
                var x = -step + shift
                while (x < w) { drawLine(accent.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, h), 1f); x += step }
                var y = -step + shift
                while (y < h) { drawLine(accent.copy(alpha = 0.05f), Offset(0f, y), Offset(w, y), 1f); y += step }

                // Circuit traces + travelling energy pulses
                for ((i, tr) in traces.withIndex()) {
                    val path = paths[i]
                    drawPath(path, accent.copy(alpha = 0.16f), style = baseStroke)
                    val phase = -(((pulse + tr.offset) % 1f) * (pulseLen + gap))
                    drawPath(
                        path, accent.copy(alpha = 0.85f),
                        style = Stroke(3f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(pulseLen, gap), phase)),
                    )
                    val end = tr.points.last()
                    drawCircle(accent.copy(alpha = 0.35f), dot, Offset(end.x * w, end.y * h))
                }

                // Floating particles drifting upwards
                for ((px, py, speed) in particles) {
                    val yy = ((py - drift * speed * 3f) % 1f + 1f) % 1f
                    drawCircle(accent.copy(alpha = 0.25f * speed), particleR * speed, Offset(px * w, yy * h))
                }

                // Thin HUD frame corners
                val col = accent.copy(alpha = 0.5f)
                drawLine(col, Offset(m, m), Offset(m + c, m), 2f); drawLine(col, Offset(m, m), Offset(m, m + c), 2f)
                drawLine(col, Offset(w - m, m), Offset(w - m - c, m), 2f); drawLine(col, Offset(w - m, m), Offset(w - m, m + c), 2f)
                drawLine(col, Offset(m, h - m), Offset(m + c, h - m), 2f); drawLine(col, Offset(m, h - m), Offset(m, h - m - c), 2f)
                drawLine(col, Offset(w - m, h - m), Offset(w - m - c, h - m), 2f); drawLine(col, Offset(w - m, h - m), Offset(w - m, h - m - c), 2f)
            }
        },
    )
}

/**
 * The arc-reactor button: rotating rings and ticks around a glowing core.
 * [level] (0..1, your voice loudness) makes the core pulse.
 */
@Composable
fun ArcReactor(
    accent: Color,
    level: Float,
    size: Dp,
    modifier: Modifier = Modifier,
    showMic: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val t = rememberInfiniteTransition(label = "reactor")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "spin")
    val spinFast by t.animateFloat(360f, 0f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "spinFast")
    val breath by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
    val voice by animateFloatAsState(level, label = "voice")

    val clickMod = if (onClick != null) {
        Modifier.clip(CircleShape).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    } else Modifier

    Box(modifier.size(size).then(clickMod), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = min(this.size.width, this.size.height) / 2
            val c = center
            // Outer glow (stronger while you speak)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.25f + 0.35f * voice), Color.Transparent), c, r), r)

            // 1. Tick ring, slowly turning
            rotate(spin, c) {
                for (i in 0 until 72) {
                    val a = i * 5f * PI.toFloat() / 180f
                    val long = i % 6 == 0
                    val r1 = r * 0.93f
                    val r2 = r * (if (long) 0.84f else 0.88f)
                    drawLine(
                        accent.copy(alpha = if (long) 0.9f else 0.45f),
                        Offset(c.x + cos(a) * r1, c.y + sin(a) * r1), Offset(c.x + cos(a) * r2, c.y + sin(a) * r2),
                        if (long) 3f else 1.5f,
                    )
                }
            }
            // 2. Three thick arc segments, turning the other way
            rotate(spinFast, c) {
                for (k in 0 until 3) arcRing(accent.copy(alpha = 0.85f), c, r * 0.76f, k * 120f, 80f, r * 0.06f)
            }
            // 3. Dashed inner ring
            rotate(-spin * 2, c) {
                drawCircle(
                    accent.copy(alpha = 0.6f), r * 0.62f, c,
                    style = Stroke(2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.08f, r * 0.05f))),
                )
            }
            // 4. Thin full ring
            drawCircle(accent.copy(alpha = 0.35f), r * 0.52f, c, style = Stroke(1.5f))
            // 5. Glowing core that breathes and pulses with your voice
            val core = r * (0.36f + 0.04f * breath + 0.12f * voice)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), accent, accent.copy(alpha = 0f)), c, core), core, c)
            drawCircle(accent, core * 0.78f, c, style = Stroke(2f))
        }
        if (showMic) {
            Icon(
                painterResource(R.drawable.ic_mic), contentDescription = "Mic",
                tint = Color(0xFF02121A), modifier = Modifier.size(size * 0.2f),
            )
        }
    }
}

private fun DrawScope.arcRing(color: Color, c: Offset, radius: Float, start: Float, sweep: Float, width: Float) {
    drawArc(
        color, start, sweep, useCenter = false,
        topLeft = Offset(c.x - radius, c.y - radius), size = Size(radius * 2, radius * 2),
        style = Stroke(width, cap = StrokeCap.Butt),
    )
}

/** Small ring gauge like "75%" in a HUD. [fraction] 0..1. */
@Composable
fun MiniGauge(fraction: Float, value: String, label: String, accent: Color) {
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "gauge")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2 - 3.dp.toPx()
                arcRing(accent.copy(alpha = 0.18f), center, r, 0f, 360f, 4.dp.toPx())
                arcRing(accent, center, r, -90f, 360f * anim, 4.dp.toPx())
            }
            Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, color = accent.copy(alpha = 0.8f), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
    }
}

/**
 * Start-up animation: the reactor powers up while boot lines type out.
 * Calls [onDone] after ~2.8 s (or when you tap).
 */
@Composable
fun BootSequence(onDone: () -> Unit) {
    val lines = listOf(
        "INITIALIZING J.A.R.V.I.S …",
        "VOICE SYSTEMS ........ ONLINE",
        "GEMINI LINK .......... ONLINE",
        "HINGLISH MODULE ...... ONLINE",
        "SAFETY PROTOCOLS ..... ACTIVE",
        "ALL SYSTEMS READY, SIR",
    )
    var shown by remember { mutableIntStateOf(0) }
    val power = remember { Animatable(0.2f) }
    LaunchedEffect(Unit) {
        power.animateTo(1f, tween(1400, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        for (i in 1..lines.size) {
            delay(380)
            shown = i
        }
        delay(600)
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF020409))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onDone() },
        contentAlignment = Alignment.Center,
    ) {
        HudBackground(JarvisCyan, Modifier.alpha(power.value))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            ArcReactor(JarvisCyan, level = 0f, size = 200.dp, modifier = Modifier.scale(power.value), showMic = false)
            Spacer(Modifier.height(28.dp))
            Text("J.A.R.V.I.S", color = JarvisCyan, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.padding(horizontal = 32.dp)) {
                lines.take(shown).forEachIndexed { i, line ->
                    Text(
                        "> $line",
                        color = if (i == lines.size - 1) Color(0xFF69F0AE) else JarvisCyan.copy(alpha = 0.85f),
                        fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
