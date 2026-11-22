package com.jarvis.assistant.voice

import android.util.Base64
import com.jarvis.assistant.brain.GeminiClient
import com.jarvis.assistant.brain.GeminiException
import org.json.JSONArray
import org.json.JSONObject

/** Audio from Gemini: raw 16-bit mono PCM samples at [sampleRate]. */
class TtsAudio(val pcm: ByteArray, val sampleRate: Int)

/**
 * Turns text into speech using Gemini's text-to-speech model.
 * Blocking network call: run on a background thread.
 */
object GeminiTts {

    fun synthesize(apiKey: String, model: String, voice: String, style: String, text: String): TtsAudio {
        // The style goes before the text, telling the model HOW to speak.
        val prompt = "${style.trim()}\n\nSay exactly this, nothing else:\n$text"

        val body = JSONObject()
            .put("contents", JSONArray().put(GeminiClient.content("user", prompt)))
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)),
                        ),
                    ),
            )

        val parts = GeminiClient.firstParts(GeminiClient.generate(apiKey, model, body, readTimeoutMs = 25_000))
        for (i in 0 until parts.length()) {
            val inline = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
            val bytes = Base64.decode(inline.getString("data"), Base64.DEFAULT)
            // mimeType looks like "audio/L16;codec=pcm;rate=24000"
            val rate = Regex("rate=(\\d+)").find(inline.optString("mimeType"))
                ?.groupValues?.get(1)?.toIntOrNull() ?: 24_000
            return TtsAudio(bytes, rate)
        }
        throw GeminiException("Gemini TTS returned no audio.")
    }
}
