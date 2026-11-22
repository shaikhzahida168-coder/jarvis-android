package com.jarvis.assistant.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.jarvis.assistant.brain.BrainException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * The natural "AI voice" for Jarvis, using Groq's Orpheus text-to-speech
 * (very fast, English voices). Short phrases are saved on the phone so they play instantly.
 * NOTE: Groq asks you to accept the model's terms once at
 * console.groq.com/playground?model=canopylabs%2Forpheus-v1-english
 */
class OrpheusTts(private val cacheDir: File) {

    companion object {
        const val MODEL = "canopylabs/orpheus-v1-english"
        /** Voices offered in Settings (first ones are male). */
        val VOICES = listOf("troy", "daniel", "austin", "hannah", "diana", "autumn")
        const val TERMS_URL = "https://console.groq.com/playground?model=canopylabs%2Forpheus-v1-english"
    }

    /** Raw 16-bit PCM + its format, from a WAV file. */
    class Pcm(val data: ByteArray, val sampleRate: Int, val channels: Int)

    @Volatile private var track: AudioTrack? = null

    init { cacheDir.mkdirs() }

    /** Downloads (or loads from cache) the speech for [text]. Blocking: call on Dispatchers.IO. */
    fun fetch(apiKey: String, voice: String, text: String): Pcm {
        val key = MessageDigest.getInstance("SHA-1").digest("$voice|$text".toByteArray()).joinToString("") { "%02x".format(it) }
        val cached = File(cacheDir, "$key.wav")
        if (cached.exists()) return parseWav(cached.readBytes())

        if (apiKey.isBlank()) throw BrainException("No Groq key", -1)
        val conn = URL("https://api.groq.com/openai/v1/audio/speech").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 5_000
            conn.readTimeout = 6_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            conn.setRequestProperty("User-Agent", "Jarvis-Android/2.0")
            val body = JSONObject().put("model", MODEL).put("voice", voice).put("input", text.take(600)).put("response_format", "wav")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
                val msg = runCatching { JSONObject(err).getJSONObject("error").getString("message") }.getOrDefault(err.take(160))
                throw BrainException(if (err.contains("terms")) "Accept the voice terms once on console.groq.com (link in Settings)." else "AI voice error $code: $msg", code)
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            // Keep short phrases for instant replay next time.
            if (text.length <= 60) runCatching { cached.writeBytes(bytes) }
            return parseWav(bytes)
        } catch (e: BrainException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw BrainException("AI voice timeout", 0, timedOut = true)
        } catch (e: Exception) {
            throw BrainException("AI voice network problem: ${e.message}", 0)
        } finally {
            conn.disconnect()
        }
    }

    /** Finds the "fmt " and "data" parts of a WAV file. */
    private fun parseWav(bytes: ByteArray): Pcm {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = 24_000
        var channels = 1
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            var size = bb.getInt(pos + 4)
            if (id == "fmt ") {
                channels = bb.getShort(pos + 10).toInt().coerceAtLeast(1)
                rate = bb.getInt(pos + 12)
            } else if (id == "data") {
                // Streamed WAVs may have size 0/-1: take the rest of the file.
                if (size <= 0 || pos + 8 + size > bytes.size) size = bytes.size - pos - 8
                return Pcm(bytes.copyOfRange(pos + 8, pos + 8 + size), rate, channels)
            }
            pos += 8 + size + (size and 1)
        }
        return Pcm(bytes.copyOfRange(minOf(44, bytes.size), bytes.size), rate, channels)
    }

    /**
     * Plays the audio and waits until it ends. [onStart] fires when sound begins.
     * Returns early if [stop] is called.
     */
    suspend fun play(pcm: Pcm, onStart: () -> Unit) = withContext(Dispatchers.IO) {
        val channelMask = if (pcm.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(pcm.sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(channelMask).build(),
            )
            .setBufferSizeInBytes(pcm.data.size.coerceAtLeast(4096))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track = t
        try {
            t.write(pcm.data, 0, pcm.data.size)
            t.play()
            onStart()
            val frames = pcm.data.size / (2 * pcm.channels)
            val maxMs = frames * 1000L / pcm.sampleRate + 1500
            val start = System.currentTimeMillis()
            while (isActive && t.playState == AudioTrack.PLAYSTATE_PLAYING &&
                t.playbackHeadPosition < frames && System.currentTimeMillis() - start < maxMs
            ) delay(30)
        } finally {
            runCatching { t.stop() }
            t.release()
            if (track === t) track = null
        }
    }

    fun stop() {
        runCatching { track?.pause(); track?.flush(); track?.stop() }
    }
}
