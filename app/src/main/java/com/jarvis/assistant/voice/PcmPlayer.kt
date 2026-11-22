package com.jarvis.assistant.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Plays raw audio (16-bit mono PCM), which is what Gemini TTS returns.
 * play() waits until the sound has finished, or stops early if cancelled.
 */
class PcmPlayer {

    @Volatile
    private var current: AudioTrack? = null

    suspend fun play(pcm: ByteArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuf, 16_384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        current = track
        try {
            track.play()
            // Feed the audio in small chunks so we can stop quickly.
            var offset = 0
            while (offset < pcm.size && isActive) {
                val n = track.write(pcm, offset, minOf(4096, pcm.size - offset))
                if (n <= 0) break
                offset += n
            }
            // Wait for the speaker to actually finish playing.
            val totalFrames = pcm.size / 2
            val maxWaitMs = totalFrames * 1000L / sampleRate + 2000
            val start = System.currentTimeMillis()
            while (isActive &&
                track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                track.playbackHeadPosition < totalFrames &&
                System.currentTimeMillis() - start < maxWaitMs
            ) {
                delay(40)
            }
        } finally {
            runCatching { track.stop() }
            track.release()
            if (current === track) current = null
        }
    }

    /** Stops whatever is playing right now. */
    fun stop() {
        runCatching { current?.pause(); current?.flush() }
    }
}
