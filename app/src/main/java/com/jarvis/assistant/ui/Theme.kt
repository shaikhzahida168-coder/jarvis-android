package com.jarvis.assistant.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Jarvis colours: dark background with a cyan "arc reactor" accent.
val JarvisCyan = Color(0xFF29D3FF)
val JarvisDark = Color(0xFF05070A)

private val JarvisColors = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = Color.Black,
    background = JarvisDark,
    onBackground = Color(0xFFE6F7FF),
    surface = Color(0xFF0E141B),
    onSurface = Color(0xFFE6F7FF),
)

/** Wraps any screen so it uses the Jarvis colours. */
@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = JarvisColors, content = content)
}
