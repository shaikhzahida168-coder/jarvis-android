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
 * Blocking network calls: run on a background thread.
 */
object GeminiTts {

    private fun requestBody(voice: String, style: String, text: String): JSONObject {
        // The style is given as "director's notes" and the words as a "transcript".
        // This format tells the voice model to follow the notes but speak ONLY the
        // transcript (a plain "style + text" prompt made it read the style aloud).
        val prompt = buildPrompt(style, text)
        return JSONObject()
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
    }

    /**
     * Streams speech: [onAudio] receives each piece of audio as soon as Gemini
     * sends it, so playback can start before the whole sentence is ready.
     * Return false from [onAudio] to stop. Returns the complete audio (for the cache).
     */
    fun stream(
        apiKey: String,
        model: String,
        voice: String,
        style: String,
        text: String,
        onAudio: (pcm: ByteArray, sampleRate: Int) -> Boolean,
    ): TtsAudio {
        val all = java.io.ByteArrayOutputStream()
        var rate = 24_000
        GeminiClient.stream(apiKey, model, requestBody(voice, style, text), readTimeoutMs = 8_000) { chunk ->
            var keepGoing = true
            val parts = chunk.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val inline = parts.getJSONObject(i).optJSONObject("inlineData") ?: continue
                    val bytes = Base64.decode(inline.getString("data"), Base64.DEFAULT)
                    rate = parseRate(inline.optString("mimeType"))
                    all.write(bytes)
                    if (!onAudio(bytes, rate)) keepGoing = false
                }
            }
            keepGoing
        }
        if (all.size() == 0) throw GeminiException("Gemini TTS returned no audio.")
        return TtsAudio(all.toByteArray(), rate)
    }

    /** Builds the TTS prompt. Public so it can be unit-tested. */
    fun buildPrompt(style: String, text: String): String = """
Generate speech for the TRANSCRIPT only. The DIRECTOR'S NOTES describe how to speak; never read the notes aloud.

### DIRECTOR'S NOTES
${style.trim().ifBlank { "Natural, clear voice." }}

#### TRANSCRIPT
${text.trim()}
""".trim()

    /** mimeType looks like "audio/L16;codec=pcm;rate=24000" */
    private fun parseRate(mime: String): Int =
        Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toIntOrNull() ?: 24_000
}
