package com.example.coloros17ime.core.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class GlassSoundEngine {

    enum class ToneType { LETTER, SPECIAL, SPACE, DELETE }

    private val executor = Executors.newSingleThreadExecutor()
    private val queued = AtomicInteger(0)
    private val sampleRate = 24000

    private val letterPcm: ShortArray by lazy { synthesizeGlassDrop(baseFreq = 1180.0, overtone = 2360.0, durationMs = 15, decay = 9.0) }
    private val specialPcm: ShortArray by lazy { synthesizeGlassDrop(baseFreq = 860.0, overtone = 1720.0, durationMs = 18, decay = 8.0) }
    private val spacePcm: ShortArray by lazy { synthesizeGlassDrop(baseFreq = 640.0, overtone = 1280.0, durationMs = 20, decay = 7.5) }
    private val deletePcm: ShortArray by lazy { synthesizeGlassDrop(baseFreq = 520.0, overtone = 980.0, durationMs = 16, decay = 8.5) }

    fun play(volumePct: Int, type: ToneType = ToneType.LETTER) {
        if (volumePct <= 0) return
        val gain = (volumePct.coerceIn(0, 100) / 100f) * 0.45f
        val pcm = when (type) {
            ToneType.LETTER -> letterPcm
            ToneType.SPECIAL -> specialPcm
            ToneType.SPACE -> spacePcm
            ToneType.DELETE -> deletePcm
        }
        // Typing faster than the clicks can play must drop clicks, not play them late
        if (queued.get() >= 2) return
        try {
            queued.incrementAndGet()
            executor.execute {
                try {
                    playPcm(pcm, gain)
                } finally {
                    queued.decrementAndGet()
                }
            }
        } catch (_: RejectedExecutionException) {
            queued.decrementAndGet()
        }
    }

    private fun playPcm(samples: ShortArray, gain: Float) {
        var track: AudioTrack? = null
        try {
            val byteLen = samples.size * 2
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.setVolume(gain)
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(24L)
        } catch (_: Exception) {
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun synthesizeGlassDrop(
        baseFreq: Double,
        overtone: Double,
        durationMs: Int,
        decay: Double
    ): ShortArray {
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val norm = i.toDouble() / count
            val attack = (norm / 0.08).coerceAtMost(1.0)
            val env = attack * exp(-decay * norm)
            val freqShift = 1.0 + 0.14 * norm
            val wave = 0.72 * sin(2.0 * PI * baseFreq * freqShift * t) +
                0.28 * sin(2.0 * PI * overtone * t)
            out[i] = (wave * env * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun release() {
        executor.shutdownNow()
    }
}
