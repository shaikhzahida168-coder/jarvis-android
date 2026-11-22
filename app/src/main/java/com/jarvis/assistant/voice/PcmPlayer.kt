package com.jarvis.assistant.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Plays raw audio (16-bit mono PCM), which is what Gemini TTS returns.
 * Supports streaming: audio can be fed in pieces while it is downloading.
 */
class PcmPlayer {

    @Volatile
    private var current: AudioTrack? = null

    /** Plays a complete sound and waits until it has finished. */
    suspend fun play(pcm: ByteArray, sampleRate: Int) = playStreaming { feed -> feed(pcm, sampleRate) }

    /**
     * Streaming playback. [producer] runs on a background thread and calls
     * feed(bytes, sampleRate) for each piece of audio; sound starts with the
     * first piece. feed() returns false once playback was cancelled.
     * Waits until everything has been heard.
     */
    suspend fun playStreaming(producer: CoroutineScope.(feed: (ByteArray, Int) -> Boolean) -> Unit) =
        withContext(Dispatchers.IO) {
            var track: AudioTrack? = null
            var rate = 24_000
            var framesWritten = 0L
            var leftover: Byte? = null // samples are 2 bytes; keep an odd byte for the next piece
            try {
                // Called for every piece of audio. Returns false when we should stop.
                val feed = fun(bytes: ByteArray, sampleRate: Int): Boolean {
                    if (!isActive) return false
                    if (track == null) {
                        rate = sampleRate
                        track = createTrack(sampleRate).also { current = it; it.play() }
                    }
                    var data = bytes
                    val odd = leftover
                    if (odd != null) {
                        data = byteArrayOf(odd) + data
                        leftover = null
                    }
                    if (data.size % 2 == 1) {
                        leftover = data.last()
                        data = data.copyOf(data.size - 1)
                    }
                    val t = track ?: return false
                    var offset = 0
                    while (offset < data.size && isActive) {
                        val n = t.write(data, offset, minOf(4096, data.size - offset))
                        if (n <= 0) break
                        offset += n
                    }
                    framesWritten += data.size / 2
                    return isActive
                }
                producer(this, feed)
                // Wait for the speaker to actually finish playing.
                val t = track ?: return@withContext
                val maxWaitMs = framesWritten * 1000L / rate + 2000
                val start = System.currentTimeMillis()
                while (isActive &&
                    t.playState == AudioTrack.PLAYSTATE_PLAYING &&
                    t.playbackHeadPosition < framesWritten &&
                    System.currentTimeMillis() - start < maxWaitMs
                ) {
                    delay(30)
                }
            } finally {
                track?.let { t ->
                    runCatching { t.stop() }
                    t.release()
                    if (current === t) current = null
                }
            }
        }

    private fun createTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        return AudioTrack.Builder()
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
    }

    /** Stops whatever is playing right now. */
    fun stop() {
        runCatching { current?.pause(); current?.flush() }
    }
}
