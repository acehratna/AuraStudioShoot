package com.aura.studioshoot.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import androidx.annotation.Keep
import com.aura.studioshoot.core.PictureStyle
import java.io.ByteArrayOutputStream
import kotlin.math.pow

@Keep
object PictureStyleProcessor {

    private data class StyleParams(
        val sCurveStrength: Float,  // 0..1 (kontras film/DSLR S-curve)
        val gamma: Float,           // <1 lebih terang di shadow/midtone, >1 lebih dramatis
        val vibrance: Float,        // boost warna kusam tanpa merusak kulit
        val saturation: Float,      // saturasi global (1.0 = netral)
        val warmth: Float,          // >0 sedikit hangat, <0 sejuk
        val sharpenAmount: Float,   // 0..1 (unsharp mask 3x3)
        val mono: Boolean = false
    )

    private fun paramsFor(style: PictureStyle): StyleParams = when (style) {
        // STANDARD: Tidak lagi hambar! Tone DSLR bersih, tajam, warna hidup alami
        PictureStyle.STANDARD -> StyleParams(
            sCurveStrength = 0.28f,
            gamma = 0.96f,
            vibrance = 0.22f,
            saturation = 1.06f,
            warmth = 0.015f,
            sharpenAmount = 0.42f
        )
        // LANDSCAPE: Langit & daun lebih dalam, kontras dan ketajaman tinggi
        PictureStyle.LANDSCAPE -> StyleParams(
            sCurveStrength = 0.42f,
            gamma = 0.95f,
            vibrance = 0.35f,
            saturation = 1.14f,
            warmth = -0.01f,
            sharpenAmount = 0.55f
        )
        // PORTRAIT: Kulit lembut alami, midtone cerah, sharpening halus
        PictureStyle.PORTRAIT -> StyleParams(
            sCurveStrength = 0.18f,
            gamma = 0.92f,
            vibrance = 0.14f,
            saturation = 1.02f,
            warmth = 0.03f,
            sharpenAmount = 0.26f
        )
        // NEUTRAL: Dinamis lebar untuk edit lanjut, tapi tetap tajam & tidak pucat
        PictureStyle.NEUTRAL -> StyleParams(
            sCurveStrength = 0.10f,
            gamma = 0.98f,
            vibrance = 0.08f,
            saturation = 1.00f,
            warmth = 0f,
            sharpenAmount = 0.20f
        )
        // MONO: Hitam-putih kontras tinggi ala film silver gelatin
        PictureStyle.MONO -> StyleParams(
            sCurveStrength = 0.52f,
            gamma = 0.96f,
            vibrance = 0f,
            saturation = 0f,
            warmth = 0f,
            sharpenAmount = 0.58f,
            mono = true
        )
    }

    /**
     * ColorMatrix ringan untuk Live Preview agar apa yang tampil di viewfinder
     * mendekati hasil akhir di galeri (WYSIWYG).
     */
    fun buildColorMatrix(style: PictureStyle): ColorMatrix {
        val p = paramsFor(style)
        if (p.mono) {
            return ColorMatrix().apply {
                setSaturation(0f)
                postConcat(contrastMatrix(1.22f, -10f))
            }
        }
        val contrast = 1f + p.sCurveStrength * 0.28f
        val lift = (1f - p.gamma) * 140f
        return ColorMatrix().apply {
            setSaturation(p.saturation + p.vibrance * 0.45f)
            postConcat(contrastMatrix(contrast, lift - 4f))
        }
    }

    /**
     * Pipeline Mastering JPEG Penuh:
     * 1. Precomputed S-Curve + Gamma LUT (super cepat O(1) per channel)
     * 2. Smart Vibrance & Warmth Balancing
     * 3. 3x3 Unsharp Mask Sharpening dengan rolling 3-row buffer (hemat RAM!)
     */
    fun processJpegBytes(jpegBytes: ByteArray, style: PictureStyle): ByteArray {
        val p = paramsFor(style)
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val src = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts) ?: return jpegBytes
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // 1. Siapkan Lookup Table (LUT) untuk S-Curve + Gamma
        val lut = IntArray(256) { i ->
            var v = i / 255f
            if (p.gamma != 1f) {
                v = v.pow(p.gamma)
            }
            if (p.sCurveStrength > 0f) {
                // Smoothstep S-curve dicampur linier berdasarkan sCurveStrength
                val s = v * v * (3f - 2f * v)
                v = v * (1f - p.sCurveStrength) + s * p.sCurveStrength
            }
            (v * 255f).toInt().coerceIn(0, 255)
        }

        // Rolling 3-row buffer agar tidak boros memori pada foto beresolusi besar
        val rowPrev = IntArray(w)
        val rowCurr = IntArray(w)
        val rowNext = IntArray(w)
        val rowOut = IntArray(w)

        val rGain = 1f + p.warmth
        val bGain = 1f - p.warmth
        val sharp = p.sharpenAmount
        val doSharp = sharp > 0.01f

        // Muat baris pertama
        src.getPixels(rowCurr, 0, w, 0, 0, w, 1)
        System.arraycopy(rowCurr, 0, rowPrev, 0, w)

        for (y in 0 until h) {
            if (y + 1 < h) {
                src.getPixels(rowNext, 0, w, 0, y + 1, w, 1)
            } else {
                System.arraycopy(rowCurr, 0, rowNext, 0, w)
            }

            for (x in 0 until w) {
                val c = rowCurr[x]
                var r = lut[(c ushr 16) and 0xFF]
                var g = lut[(c ushr 8) and 0xFF]
                var b = lut[c and 0xFF]

                // Unsharp Mask 3x3 ringan berbasis luminance
                if (doSharp && x > 0 && x < w - 1) {
                    val lCenter = (r * 77 + g * 150 + b * 29) ushr 8
                    val cL = rowCurr[x - 1]
                    val cR = rowCurr[x + 1]
                    val cU = rowPrev[x]
                    val cD = rowNext[x]

                    val lAvg = (
                        lumaOf(cL) + lumaOf(cR) + lumaOf(cU) + lumaOf(cD)
                        ) ushr 2
                    val delta = lCenter - lAvg
                    // Threshold kecil (3) agar noise halus di area polos/langit tidak ikut tajam
                    if (delta > 3 || delta < -3) {
                        val boost = (delta * sharp).toInt().coerceIn(-36, 36)
                        r = (r + boost).coerceIn(0, 255)
                        g = (g + boost).coerceIn(0, 255)
                        b = (b + boost).coerceIn(0, 255)
                    }
                }

                if (p.mono) {
                    val yVal = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
                    rowOut[x] = (0xFF shl 24) or (yVal shl 16) or (yVal shl 8) or yVal
                } else {
                    // Warmth halus
                    var rf = r * rGain
                    var gf = g.toFloat()
                    var bf = b * bGain

                    // Smart Vibrance: dorong warna yang saturasinya rendah
                    val maxC = maxOf(rf, gf, bf)
                    val minC = minOf(rf, gf, bf)
                    val avg = (rf + gf + bf) * 0.3333f
                    val curSat = if (maxC > 1f) (maxC - minC) / maxC else 0f
                    val totalBoost = (p.saturation - 1f) + p.vibrance * (1f - curSat)
                    if (totalBoost != 0f) {
                        val factor = 1f + totalBoost
                        rf = avg + (rf - avg) * factor
                        gf = avg + (gf - avg) * factor
                        bf = avg + (bf - avg) * factor
                    }

                    val ri = rf.toInt().coerceIn(0, 255)
                    val gi = gf.toInt().coerceIn(0, 255)
                    val bi = bf.toInt().coerceIn(0, 255)
                    rowOut[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }

            out.setPixels(rowOut, 0, w, 0, y, w, 1)

            // Geser rolling buffer
            val tmp = rowPrev
            System.arraycopy(rowCurr, 0, rowPrev, 0, w)
            System.arraycopy(rowNext, 0, rowCurr, 0, w)
            // tmp tetap tersedia
            if (tmp.isEmpty()) break
        }

        src.recycle()
        val stream = ByteArrayOutputStream(jpegBytes.size)
        out.compress(Bitmap.CompressFormat.JPEG, 98, stream)
        out.recycle()
        return stream.toByteArray()
    }

    private fun lumaOf(color: Int): Int {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }

    private fun contrastMatrix(contrast: Float, brightness: Float): ColorMatrix {
        val t = (-0.5f * contrast + 0.5f) * 255f + brightness
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
}
