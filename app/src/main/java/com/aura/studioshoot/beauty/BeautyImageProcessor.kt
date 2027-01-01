package com.aura.studioshoot.beauty

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import androidx.annotation.Keep
import com.aura.studioshoot.core.BeautyModeConfig
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.pow

@Keep
object BeautyImageProcessor {

    /**
     * ColorMatrix ringan untuk live preview 60 FPS di viewfinder Mode BEAUTY.
     */
    fun buildPreviewColorMatrix(config: BeautyModeConfig): ColorMatrix {
        val brightLift = config.brighten * 24f
        val rosyBoost = config.rosy * 0.08f
        val contrast = 1f - (config.smooth * 0.05f) + (config.clarity * 0.06f)
        val t = (-0.5f * contrast + 0.5f) * 255f + brightLift

        val rScale = contrast * (1f + rosyBoost + config.brighten * 0.04f)
        val gScale = contrast * (1f + config.brighten * 0.03f)
        val bScale = contrast * (1f + config.brighten * 0.05f - rosyBoost * 0.35f)

        return ColorMatrix(
            floatArrayOf(
                rScale, 0f, 0f, 0f, t,
                0f, gScale, 0f, 0f, t,
                0f, 0f, bScale, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    /**
     * Pemrosesan foto JPEG Mode BEAUTY:
     * - Deteksi area kulit berbasis ruang warna YCbCr (ringan & akurat di semua ras kulit)
     * - Edge-Preserving Skin Smoothing (menghaluskan pori, menjaga alis/mata/bibir tajam)
     * - Pencerah kulit lembut & rona segar (rosy glow)
     */
    fun processJpegBytes(jpegBytes: ByteArray, config: BeautyModeConfig): ByteArray {
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return jpegBytes
        val width = decoded.width
        val height = decoded.height
        val total = width * height
        val src = IntArray(total)
        decoded.getPixels(src, 0, width, 0, 0, width, height)
        decoded.recycle()

        val dst = src.clone()
        val smoothAmt = config.smooth.coerceIn(0f, 1f)
        val brightAmt = config.brighten.coerceIn(0f, 1f)
        val rosyAmt = config.rosy.coerceIn(0f, 1f)
        val clarityAmt = config.clarity.coerceIn(0f, 1f)

        // Precompute skin brightening curve agar area terang tidak gosong
        val brightLut = FloatArray(256) { i ->
            val v = i / 255f
            val lifted = v.pow(1f / (1f + brightAmt * 0.48f))
            (v + (lifted - v) * 0.85f).coerceIn(0f, 1f)
        }

        // Radius adaptif agar tetap halus di resolusi 12.5 MP tanpa lambat
        val step = if (width >= 2500) 4 else 2

        for (y in step until height - step) {
            val row = y * width
            for (x in step until width - step) {
                val idx = row + x
                val px = src[idx]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val skinWeight = computeSkinWeightYCbCr(r, g, b)

                var outR = r.toFloat()
                var outG = g.toFloat()
                var outB = b.toFloat()

                if (skinWeight > 0.05f && smoothAmt > 0.01f) {
                    // Edge-preserving bilateral sampling 8-tetangga
                    val l = src[idx - step]
                    val ri = src[idx + step]
                    val u = src[idx - step * width]
                    val d = src[idx + step * width]
                    val ul = src[idx - step * width - step]
                    val ur = src[idx - step * width + step]
                    val dl = src[idx + step * width - step]
                    val dr = src[idx + step * width + step]

                    val threshold = 24f + smoothAmt * 34f
                    var wSum = 1f
                    var sR = outR
                    var sG = outG
                    var sB = outB

                    val neighbors = intArrayOf(l, ri, u, d, ul, ur, dl, dr)
                    for (n in neighbors) {
                        val nr = ((n ushr 16) and 0xFF).toFloat()
                        val ng = ((n ushr 8) and 0xFF).toFloat()
                        val nb = (n and 0xFF).toFloat()
                        val diff = abs(nr - outR) + abs(ng - outG) + abs(nb - outB)
                        if (diff < threshold * 2.5f) {
                            val w = (1f - diff / (threshold * 2.5f)).coerceIn(0f, 1f)
                            sR += nr * w
                            sG += ng * w
                            sB += nb * w
                            wSum += w
                        }
                    }

                    val blurR = sR / wSum
                    val blurG = sG / wSum
                    val blurB = sB / wSum
                    val mix = skinWeight * smoothAmt * 0.88f

                    outR = outR + (blurR - outR) * mix
                    outG = outG + (blurG - outG) * mix
                    outB = outB + (blurB - outB) * mix
                } else if (clarityAmt > 0.05f) {
                    // Pertajam sedikit area non-kulit (mata, alis, bulu mata, rambut)
                    val l = src[idx - 1]
                    val ri = src[idx + 1]
                    val u = src[idx - width]
                    val d = src[idx + width]
                    val avgR = (((l ushr 16) and 0xFF) + ((ri ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) * 0.25f
                    val avgG = (((l ushr 8) and 0xFF) + ((ri ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) * 0.25f
                    val avgB = ((l and 0xFF) + (ri and 0xFF) + (u and 0xFF) + (d and 0xFF)) * 0.25f
                    val sharp = clarityAmt * 0.45f
                    outR = (outR + (outR - avgR) * sharp).coerceIn(0f, 255f)
                    outG = (outG + (outG - avgG) * sharp).coerceIn(0f, 255f)
                    outB = (outB + (outB - avgB) * sharp).coerceIn(0f, 255f)
                }

                // Brighten lebih kuat di area kulit, lebih lembut di latar belakang
                if (brightAmt > 0.01f) {
                    val bMix = 0.25f + skinWeight * 0.75f
                    val lR = brightLut[outR.toInt().coerceIn(0, 255)] * 255f
                    val lG = brightLut[outG.toInt().coerceIn(0, 255)] * 255f
                    val lB = brightLut[outB.toInt().coerceIn(0, 255)] * 255f
                    outR += (lR - outR) * bMix
                    outG += (lG - outG) * bMix
                    outB += (lB - outB) * bMix
                }

                // Rona segar kemerahan halus pada kulit
                if (rosyAmt > 0.01f && skinWeight > 0.05f) {
                    val glow = skinWeight * rosyAmt
                    outR += glow * 10f
                    outB += glow * 2.5f
                }

                val fr = outR.toInt().coerceIn(0, 255)
                val fg = outG.toInt().coerceIn(0, 255)
                val fb = outB.toInt().coerceIn(0, 255)
                dst[idx] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }

        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(dst, 0, width, 0, 0, width, height)

        val outStream = ByteArrayOutputStream(jpegBytes.size)
        outBitmap.compress(Bitmap.CompressFormat.JPEG, 96, outStream)
        outBitmap.recycle()
        return outStream.toByteArray()
    }

    private fun computeSkinWeightYCbCr(r: Int, g: Int, b: Int): Float {
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
        val luma = 0.299f * r + 0.587f * g + 0.114f * b

        if (luma < 35f || luma > 250f) return 0f

        val cbScore = bandWeight(cb, 77f, 127f, 16f)
        val crScore = bandWeight(cr, 133f, 173f, 16f)
        return (cbScore * crScore).coerceIn(0f, 1f)
    }

    private fun bandWeight(value: Float, low: Float, high: Float, feather: Float): Float {
        if (value in low..high) return 1f
        val dist = if (value < low) low - value else value - high
        return if (dist >= feather) 0f else 1f - (dist / feather)
    }
}
