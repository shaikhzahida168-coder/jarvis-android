package com.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.jarvis.assistant.ui.JarvisTheme
import com.jarvis.assistant.ui.ReadyScreen

/**
 * The app's entry point. Android opens this when you tap the Jarvis icon.
 * All it does is hand the screen over to Jetpack Compose.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JarvisTheme {
                ReadyScreen()
            }
        }
    }
}
