package com.aura.studioshoot.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import androidx.annotation.Keep
import com.aura.studioshoot.core.VividColorConfig
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Keep
object VividImageProcessor {

    /**
     * ColorMatrix ringan untuk preview real-time 60 FPS di viewfinder.
     */
    fun buildPreviewColorMatrix(config: VividColorConfig): ColorMatrix {
        val mix = config.intensity.coerceIn(0f, 1f)
        val matrix = ColorMatrix()

        // Vibrance + saturasi adaptif
        val satBoost = 1f + mix * (0.28f + config.redBoost * 0.20f + config.blueBoost * 0.20f + config.greenBoost * 0.12f)
        val satMatrix = ColorMatrix().apply { setSaturation(satBoost) }
        matrix.postConcat(satMatrix)

        // Contrast + HDR brightness lift
        val c = 1f + mix * config.contrast * 0.35f
        val lift = mix * (config.hdrLift * 14f)
        val t = (-0.5f * c + 0.5f) * 255f + lift

        // Subtle warmth & channel boost (blue/red/green)
        val rScale = c * (1f + mix * (config.redBoost * 0.08f + config.warmth * 0.10f))
        val gScale = c * (1f + mix * (config.greenBoost * 0.06f + config.warmth * 0.02f))
        val bScale = c * (1f + mix * (config.blueBoost * 0.12f - config.warmth * 0.10f))

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                rScale, 0f, 0f, 0f, t,
                0f, gScale, 0f, 0f, t,
                0f, 0f, bScale, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        matrix.postConcat(toneMatrix)
        return matrix
    }

    /**
     * Pemrosesan per-piksel presisi tinggi untuk file JPEG hasil jepretan Mode VIVID:
     * - HDR Shadow Lift & Highlight Roll-off
     * - Selective HSL Boost (Biru langit, Merah menyala, Hijau segar)
     * - Skin-Safe Vibrance agar warna kulit tetap alami
     */
    fun processJpegBytes(jpegBytes: ByteArray, config: VividColorConfig): ByteArray {
        val mix = config.intensity.coerceIn(0f, 1f)
        if (mix <= 0.01f) return jpegBytes

        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return jpegBytes
        val width = decoded.width
        val height = decoded.height
        val pixels = IntArray(width * height)
        decoded.getPixels(pixels, 0, width, 0, 0, width, height)
        decoded.recycle()

        val hdrStrength = config.hdrLift * mix
        val contrastStrength = config.contrast * mix
        val blueBoost = config.blueBoost * mix
        val redBoost = config.redBoost * mix
        val greenBoost = config.greenBoost * mix
        val warmthShift = config.warmth * mix * 0.08f

        // Precompute LUT untuk kurva tone (cepat & hemat CPU)
        val toneLut = FloatArray(256) { i ->
            var v = i / 255f
            // HDR Shadow Lift (angkat area gelap tanpa merusak hitam pekat)
            if (hdrStrength > 0f) {
                val shadowWeight = (1f - v).pow(2.2f)
                v += shadowWeight * hdrStrength * 0.22f
                // Highlight roll-off lembut
                val hiWeight = v.pow(3f)
                v -= hiWeight * hdrStrength * 0.06f
            }
            // S-curve contrast lembut
            if (contrastStrength > 0f) {
                val s = v * v * (3f - 2f * v)
                v = v + (s - v) * (contrastStrength * 0.55f)
            }
            v.coerceIn(0f, 1f)
        }

        for (idx in pixels.indices) {
            val px = pixels[idx]
            val a = px and -0x1000000

            var r = toneLut[(px ushr 16) and 0xFF]
            var g = toneLut[(px ushr 8) and 0xFF]
            var b = toneLut[px and 0xFF]

            // Subtle warmth
            if (warmthShift != 0f) {
                r = (r + warmthShift).coerceIn(0f, 1f)
                b = (b - warmthShift).coerceIn(0f, 1f)
            }

            // Skin-safe vibrance & selective color
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val chroma = maxC - minC

            if (chroma > 0.002f) {
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                val hue = computeHue(r, g, b, maxC, chroma)

                // Deteksi warna kulit (oranye lembut ~15..45°) agar tidak gosong/berlebih
                val skinFactor = smoothBand(hue, 15f, 45f, 14f)
                val vibranceFactor = (1f - chroma) * (1f - skinFactor * 0.55f)

                var boost = 0.16f * mix * (0.4f + vibranceFactor)

                // Selective Blue (190..260°)
                if (blueBoost > 0f) {
                    val wBlue = smoothBand(hue, 190f, 260f, 28f)
                    boost += wBlue * blueBoost * 0.42f
                }

                // Selective Red (340..360 atau 0..22°)
                if (redBoost > 0f) {
                    val wRed = max(
                        smoothBand(hue, 0f, 22f, 18f),
                        smoothBand(hue, 332f, 360f, 20f)
                    ) * (1f - skinFactor * 0.45f)
                    boost += wRed * redBoost * 0.44f
                }

                // Selective Green (75..165°)
                if (greenBoost > 0f) {
                    val wGreen = smoothBand(hue, 75f, 165f, 25f)
                    boost += wGreen * greenBoost * 0.36f
                }

                val scale = 1f + boost
                r = (luma + (r - luma) * scale).coerceIn(0f, 1f)
                g = (luma + (g - luma) * scale).coerceIn(0f, 1f)
                b = (luma + (b - luma) * scale).coerceIn(0f, 1f)
            }

            pixels[idx] = a or
                (((r * 255f + 0.5f).toInt().coerceIn(0, 255)) shl 16) or
                (((g * 255f + 0.5f).toInt().coerceIn(0, 255)) shl 8) or
                ((b * 255f + 0.5f).toInt().coerceIn(0, 255))
        }

        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, width, 0, 0, width, height)

        val outStream = ByteArrayOutputStream(jpegBytes.size)
        outBitmap.compress(Bitmap.CompressFormat.JPEG, 96, outStream)
        outBitmap.recycle()
        return outStream.toByteArray()
    }

    private fun computeHue(r: Float, g: Float, b: Float, maxC: Float, chroma: Float): Float {
        var h = when (maxC) {
            r -> ((g - b) / chroma) % 6f
            g -> ((b - r) / chroma) + 2f
            else -> ((r - g) / chroma) + 4f
        }
        h *= 60f
        if (h < 0f) h += 360f
        return h
    }

    private fun smoothBand(value: Float, low: Float, high: Float, feather: Float): Float {
        if (value in low..high) return 1f
        val dist = min(abs(value - low), abs(value - high))
        return if (dist >= feather) 0f else 1f - (dist / feather)
    }
}
