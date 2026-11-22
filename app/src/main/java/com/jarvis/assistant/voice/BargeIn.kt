package com.jarvis.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * "Interrupt Jarvis by talking": while Jarvis speaks, this listens to the mic
 * with echo cancellation (so Jarvis's own voice is mostly removed) and returns
 * as soon as YOU start speaking.
 */
object BargeIn {

    /**
     * Suspends until the user's voice is detected (returns true), or until
     * cancelled. Returns false if the mic can't be used.
     */
    @SuppressLint("MissingPermission")
    suspend fun waitForVoice(): Boolean = withContext(Dispatchers.IO) {
        val rate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return@withContext false
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, // has echo cancellation on most phones
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2,
            )
        } catch (e: Exception) {
            return@withContext false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@withContext false }
        val aec = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        val ns = if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        try {
            rec.startRecording()
            val frame = ShortArray(rate / 50) // 20 ms
            var frames = 0
            var baseline = 0.0
            var loud = 0
            while (isActive) {
                val n = rec.read(frame, 0, frame.size)
                if (n <= 0) continue
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                val db = 20 * log10(sqrt(sum / n) + 1.0)
                frames++
                if (frames <= 15) { // first 0.3 s: learn the background level (incl. Jarvis's leftover echo)
                    baseline = maxOf(baseline, db)
                    continue
                }
                // Your voice must be clearly louder than the background for ~0.25 s
                if (db > maxOf(baseline + 12.0, 55.0)) loud++ else loud = maxOf(0, loud - 1)
                if (loud >= 12) return@withContext true
            }
            false
        } finally {
            runCatching { rec.stop() }
            rec.release()
            runCatching { aec?.release() }
            runCatching { ns?.release() }
        }
    }
}
