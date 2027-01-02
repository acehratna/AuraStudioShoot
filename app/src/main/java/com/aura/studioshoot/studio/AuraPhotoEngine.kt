package com.aura.studioshoot.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

@Keep
object AuraPhotoEngine {

    /**
     * Render pratinjau cepat (ideal untuk lebar/tinggi <= 1080px saat user menggeser slider).
     */
    fun renderPreview(source: Bitmap, recipe: StudioRecipe): Bitmap {
        return processBitmap(source, recipe, fastPreview = true)
    }

    /**
     * Mastering penuh dari JPEG staging (bisa dipanggil langsung secara Auto-Master
     * setelah shutter ditekan maupun dari tombol Simpan di layar Studio Editor).
     */
    fun masterFullRes(jpegBytes: ByteArray, recipe: StudioRecipe): ByteArray {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val src = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
            ?: return jpegBytes

        val mastered = processBitmap(src, recipe, fastPreview = false)
        src.recycle()

        val out = ByteArrayOutputStream(jpegBytes.size)
        mastered.compress(Bitmap.CompressFormat.JPEG, recipe.jpegQuality.coerceIn(85, 100), out)
        mastered.recycle()
        return out.toByteArray()
    }

    /**
     * Membuat thumbnail/preview ringan dari JPEG staging tanpa membebani RAM.
     */
    fun decodePreviewBitmap(jpegBytes: ByteArray, maxDimension: Int = 1080): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
    }

    private fun processBitmap(
        src: Bitmap,
        recipe: StudioRecipe,
        fastPreview: Boolean
    ): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // 1. Precomputed Tone LUT (Exposure + Shadows + Highlights + Blacks/Whites + S-Curve Contrast)
        val expGain = 2f.pow(recipe.exposure.coerceIn(-2f, 2f))
        val cAmt = recipe.contrast.coerceIn(-1f, 1f)
        val shAmt = recipe.shadows.coerceIn(-1f, 1f)
        val hiAmt = recipe.highlights.coerceIn(-1f, 1f)
        val blkAmt = recipe.blacks.coerceIn(-1f, 1f) * 0.08f
        val whtAmt = recipe.whites.coerceIn(-1f, 1f) * 0.08f

        val lut = IntArray(256) { i ->
            var v = (i / 255f) * expGain
            v = v.coerceIn(0f, 1f)

            // Shadow lift / crush (fokus di area gelap v < 0.5)
            val shadowMask = (1f - v) * (1f - v)
            v += shAmt * 0.30f * shadowMask * v.coerceAtLeast(0.08f)

            // Highlight recovery / boost (fokus di area terang v > 0.5)
            val hiMask = v * v
            v += hiAmt * 0.28f * hiMask

            // Black & white point
            v = (v - blkAmt) / (1f - blkAmt + whtAmt).coerceAtLeast(0.2f)
            v = v.coerceIn(0f, 1f)

            // Smooth S-Curve contrast
            if (cAmt > 0f) {
                val s = v * v * (3f - 2f * v)
                v = v * (1f - cAmt * 0.65f) + s * (cAmt * 0.65f)
            } else if (cAmt < 0f) {
                v = 0.5f + (v - 0.5f) * (1f + cAmt * 0.5f)
            }

            (v * 255f).toInt().coerceIn(0, 255)
        }

        val rTemp = 1f + recipe.temperature * 0.16f
        val bTemp = 1f - recipe.temperature * 0.16f
        val gTint = 1f - recipe.tint * 0.08f

        val doSpatial = !fastPreview || recipe.sharpen > 0.05f || recipe.clarity > 0.05f
        val sharpAmt = recipe.sharpen.coerceIn(0f, 1f) * 0.9f
        val clarityAmt = recipe.clarity.coerceIn(0f, 1f) * 0.45f
        val denoiseAmt = if (fastPreview) 0f else recipe.denoise.coerceIn(0f, 1f) * 0.45f
        val vigAmt = recipe.vignette.coerceIn(0f, 1f) * 0.55f
        val grainAmt = recipe.grain.coerceIn(0f, 1f) * 18f

        val cx = w * 0.5f
        val cy = h * 0.5f
        val invMaxDist = 1f / sqrt(cx * cx + cy * cy).coerceAtLeast(1f)

        val rowPrev = IntArray(w)
        val rowCurr = IntArray(w)
        val rowNext = IntArray(w)
        val rowOut = IntArray(w)

        src.getPixels(rowCurr, 0, w, 0, 0, w, 1)
        System.arraycopy(rowCurr, 0, rowPrev, 0, w)

        // PRNG cepat (xorshift) untuk film grain organik tanpa alokasi objek
        var rng = 0x5F3759DF

        for (y in 0 until h) {
            if (y + 1 < h) {
                src.getPixels(rowNext, 0, w, 0, y + 1, w, 1)
            } else {
                System.arraycopy(rowCurr, 0, rowNext, 0, w)
            }

            val dy = (y - cy) * invMaxDist

            for (x in 0 until w) {
                val c = rowCurr[x]
                var r = lut[(c ushr 16) and 0xFF]
                var g = lut[(c ushr 8) and 0xFF]
                var b = lut[c and 0xFF]

                // Spatial Pass (Edge-preserving denoise + Clarity + Unsharp Mask)
                if (doSpatial && x > 0 && x < w - 1) {
                    val lCenter = (r * 77 + g * 150 + b * 29) ushr 8
                    val lL = lutLuma(rowCurr[x - 1], lut)
                    val lR = lutLuma(rowCurr[x + 1], lut)
                    val lU = lutLuma(rowPrev[x], lut)
                    val lD = lutLuma(rowNext[x], lut)
                    val lAvg = (lL + lR + lU + lD) ushr 2
                    val delta = lCenter - lAvg
                    val absD = abs(delta)

                    var lShift = 0f
                    if (denoiseAmt > 0f && absD in 1..10) {
                        // Area polos/halus: redam bintik noise
                        lShift -= delta * denoiseAmt
                    } else if (absD > 3) {
                        // Area detail/tepi: Clarity + Unsharp Mask
                        lShift += delta * (sharpAmt + clarityAmt)
                    }
                    val shift = lShift.toInt().coerceIn(-38, 38)
                    r = (r + shift).coerceIn(0, 255)
                    g = (g + shift).coerceIn(0, 255)
                    b = (b + shift).coerceIn(0, 255)
                }

                // Optical Vignette
                if (vigAmt > 0.005f) {
                    val dx = (x - cx) * invMaxDist
                    val distSq = dx * dx + dy * dy
                    val vig = (1f - distSq * vigAmt).coerceIn(0.35f, 1f)
                    r = (r * vig).toInt()
                    g = (g * vig).toInt()
                    b = (b * vig).toInt()
                }

                // Organic Film Grain (tidak merusak highlight murni / shadow pekat)
                if (grainAmt > 0.5f) {
                    rng = rng xor (rng shl 13)
                    rng = rng xor (rng ushr 17)
                    rng = rng xor (rng shl 5)
                    val n = (((rng and 0xFF) / 127.5f) - 1f) * grainAmt
                    val ni = n.toInt()
                    r = (r + ni).coerceIn(0, 255)
                    g = (g + ni).coerceIn(0, 255)
                    b = (b + ni).coerceIn(0, 255)
                }

                if (recipe.monochrome) {
                    val yVal = ((r * 77 + g * 150 + b * 29) ushr 8).coerceIn(0, 255)
                    rowOut[x] = (0xFF shl 24) or (yVal shl 16) or (yVal shl 8) or yVal
                } else {
                    var rf = r * rTemp
                    var gf = g * gTint
                    var bf = b * bTemp

                    // Skin-Safe Smart Vibrance + Saturation
                    val maxC = maxOf(rf, gf, bf)
                    val minC = minOf(rf, gf, bf)
                    val avg = (rf + gf + bf) * 0.3333f
                    val curSat = if (maxC > 1f) (maxC - minC) / maxC else 0f

                    // Reduksi sedikit boost pada rentang warna kulit (R > G > B) agar tetap natural
                    val skinFactor = if (rf > gf && gf > bf && (rf - bf) > 20f) 0.55f else 1.0f
                    val boost = recipe.saturation + recipe.vibrance * (1f - curSat) * skinFactor
                    if (boost != 0f) {
                        val f = (1f + boost).coerceIn(0f, 2f)
                        rf = avg + (rf - avg) * f
                        gf = avg + (gf - avg) * f
                        bf = avg + (bf - avg) * f
                    }

                    val ri = rf.toInt().coerceIn(0, 255)
                    val gi = gf.toInt().coerceIn(0, 255)
                    val bi = bf.toInt().coerceIn(0, 255)
                    rowOut[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
            }

            out.setPixels(rowOut, 0, w, 0, y, w, 1)
            System.arraycopy(rowCurr, 0, rowPrev, 0, w)
            System.arraycopy(rowNext, 0, rowCurr, 0, w)
        }

        return out
    }

    private fun lutLuma(color: Int, lut: IntArray): Int {
        val r = lut[(color ushr 16) and 0xFF]
        val g = lut[(color ushr 8) and 0xFF]
        val b = lut[color and 0xFF]
        return (r * 77 + g * 150 + b * 29) ushr 8
    }
}
