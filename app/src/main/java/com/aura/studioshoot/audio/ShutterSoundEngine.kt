package com.aura.studioshoot.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Synthesizer suara shutter mekanis DSLR (gaya kamera wartawan konferensi pers).
 * Tidak membutuhkan file audio eksternal, latensi sangat rendah, dan aman untuk burst cepat.
 */
class ShutterSoundEngine {
    private val sampleRate = 44100
    private val executor = Executors.newSingleThreadExecutor()

    private val singleShutterPcm: ShortArray by lazy {
        synthesizeDslrShutter(
            durationMs = 115,
            mirrorDelayMs = 4,
            curtainCloseMs = 48,
            pitchScale = 1.0,
            gain = 0.92
        )
    }

    private val burstShutterPcms: List<ShortArray> by lazy {
        // 3 variasi mikro agar bunyi burst terdengar organik seperti DSLR mekanis sungguhan
        listOf(1.00, 1.03, 0.98).map { pitch ->
            synthesizeDslrShutter(
                durationMs = 78,
                mirrorDelayMs = 2,
                curtainCloseMs = 28,
                pitchScale = pitch,
                gain = 0.88
            )
        }
    }

    @Volatile
    var enabled: Boolean = true

    fun playSingle() {
        if (!enabled) return
        executor.execute { playPcm(singleShutterPcm) }
    }

    fun playBurstTick(frameIndex: Int = 0) {
        if (!enabled) return
        val pcm = burstShutterPcms[frameIndex.coerceAtLeast(0) % burstShutterPcms.size]
        executor.execute { playPcm(pcm) }
    }

    private fun playPcm(samples: ShortArray) {
        runCatching {
            val byteSize = samples.size * 2
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(samples, 0, samples.size)
            track.play()

            val durationMs = (samples.size * 1000L) / sampleRate
            Thread.sleep(durationMs + 15L)
            track.stop()
            track.release()
        }
    }

    /**
     * Membentuk 3 lapisan fisik suara DSLR:
     * 1) Mirror Slap (benturan rendah 130-220Hz + noise singkat)
     * 2) First Curtain Snap (klik logam tajam 2.2-4.8kHz)
     * 3) Second Curtain Return (klik kedua yang sedikit lebih padat dan ringan)
     */
    private fun synthesizeDslrShutter(
        durationMs: Int,
        mirrorDelayMs: Int,
        curtainCloseMs: Int,
        pitchScale: Double,
        gain: Double
    ): ShortArray {
        val totalSamples = (sampleRate * durationMs) / 1000
        val out = ShortArray(totalSamples)
        val rng = Random(42)

        val mirrorStart = (sampleRate * mirrorDelayMs) / 1000
        val curtainOpenStart = mirrorStart + (sampleRate * 5) / 1000
        val curtainCloseStart = (sampleRate * curtainCloseMs) / 1000

        for (i in 0 until totalSamples) {
            var sample = 0.0

            // 1. Mirror Slap (thump mekanis)
            if (i >= mirrorStart) {
                val t = (i - mirrorStart).toDouble() / sampleRate
                if (t < 0.032) {
                    val env = exp(-t * 145.0)
                    val thump = sin(2.0 * PI * (185.0 * pitchScale) * t) * 0.65 +
                        sin(2.0 * PI * (340.0 * pitchScale) * t) * 0.35
                    val clickNoise = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 320.0) * 0.55
                    sample += (thump * 0.55 + clickNoise) * env
                }
            }

            // 2. First Curtain Open (snap logam renyah ala kamera pers)
            if (i >= curtainOpenStart) {
                val t = (i - curtainOpenStart).toDouble() / sampleRate
                if (t < 0.025) {
                    val env = exp(-t * 260.0)
                    val metallic = sin(2.0 * PI * (2450.0 * pitchScale) * t) * 0.42 +
                        sin(2.0 * PI * (4100.0 * pitchScale) * t) * 0.28 +
                        (rng.nextDouble() * 2.0 - 1.0) * 0.85
                    sample += metallic * env * 0.72
                }
            }

            // 3. Second Curtain Close (clack balik khas DSLR)
            if (i >= curtainCloseStart) {
                val t = (i - curtainCloseStart).toDouble() / sampleRate
                if (t < 0.030) {
                    val env = exp(-t * 210.0)
                    val body = sin(2.0 * PI * (240.0 * pitchScale) * t) * 0.45 +
                        sin(2.0 * PI * (1850.0 * pitchScale) * t) * 0.32 +
                        (rng.nextDouble() * 2.0 - 1.0) * 0.70
                    sample += body * env * 0.62
                }
            }

            val finalVal = (sample * gain).coerceIn(-0.98, 0.98)
            out[i] = (finalVal * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    fun release() {
        executor.shutdownNow()
    }
}
