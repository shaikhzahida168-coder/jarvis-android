package com.jarvis.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Jarvis's own short HUD sounds (made in code, no sound files):
 *  - [listenStart]: a quick rising "ti-ding" when the mic turns on
 *  - [listenEnd]:   a soft falling blip when Jarvis stops listening
 * It also briefly mutes the phone's default "mic on" beep so you only hear Jarvis's sound.
 */
class JarvisSounds(context: Context) {

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val rate = 44_100

    private val startSound = build(listOf(Tone(1320.0, 0.055, 0.0), Tone(1980.0, 0.11, 0.05)), 0.32)
    private val endSound = build(listOf(Tone(1500.0, 0.05, 0.0), Tone(990.0, 0.09, 0.045)), 0.22)

    private data class Tone(val freq: Double, val dur: Double, val start: Double)

    /** Mixes short sine "pings" with a fast attack and smooth decay into 16-bit PCM. */
    private fun build(tones: List<Tone>, volume: Double): ShortArray {
        val total = tones.maxOf { it.start + it.dur }
        val n = (total * rate).toInt() + 1
        val buf = DoubleArray(n)
        for (t in tones) {
            val s0 = (t.start * rate).toInt()
            val len = (t.dur * rate).toInt()
            for (i in 0 until len) {
                val x = i.toDouble() / rate
                val attack = min(1.0, i / (0.004 * rate))
                val env = attack * exp(-x * 28.0)
                // fundamental + a touch of the octave for a "glassy" HUD sound
                val v = sin(2 * PI * t.freq * x) + 0.35 * sin(2 * PI * t.freq * 2 * x)
                if (s0 + i < n) buf[s0 + i] += v * env
            }
        }
        val peak = buf.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
        return ShortArray(n) { (buf[it] / peak * volume * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun play(pcm: ShortArray) {
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT) // not the system stream we mute below
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, pcm.size)
            track.play()
            handler.postDelayed({ runCatching { track.release() } }, 600)
        }
    }

    fun listenStart() = play(startSound)
    fun listenEnd() = play(endSound)

    // ---- muting the recogniser's own beep ----
    private val beepStreams = listOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)
    private var muted = false

    /** Mutes the system beep streams for ~[ms] milliseconds (while the recogniser starts). */
    fun muteSystemBeep(ms: Long = 900) {
        if (muted) return
        muted = true
        for (s in beepStreams) runCatching { audio.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0) }
        handler.postDelayed({ unmute() }, ms)
    }

    fun unmute() {
        if (!muted) return
        muted = false
        for (s in beepStreams) runCatching { audio.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) }
    }
}
