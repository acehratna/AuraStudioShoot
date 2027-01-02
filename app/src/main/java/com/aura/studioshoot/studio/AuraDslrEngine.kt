package com.aura.studioshoot.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import kotlin.math.abs

@Keep
object AuraDslrEngine {

    /**
     * Pipeline DSLR Ultra penuh:
     * 1. Decode resolusi penuh ARGB_8888
     * 2. Crop sesuai AspectRatioMode pilihan user
     * 3. Chroma-Luma Separated Denoise (bersih warna, detail utuh)
     * 4. Local Adaptive Tone Mapping (pseudo-HDR dynamic range)
     * 5. Purple/Green Fringe Suppression di tepi highlight tinggi
     * 6. Halo-Free Micro-Contrast & Unsharp Mask
     * 7. Final Color & Tone Pass dari StudioRecipe (bila diinginkan)
     */
    fun processFullRes(
        jpegBytes: ByteArray,
        dslrConfig: DslrUltraConfig,
        recipe: StudioRecipe
    ): ByteArray {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val rawBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
            ?: return jpegBytes

        // 1. Crop tepat sesuai bingkai (Aspect Ratio)
        val cropped = AspectRatioCropper.cropToMode(rawBitmap, dslrConfig.aspectRatio)
        if (cropped !== rawBitmap) rawBitmap.recycle()

        // 2. Jalankan mesin DSLR Ultra (Chroma denoise, DR boost, Fringe, Anti-halo sharpen)
        val enhanced = if (dslrConfig.enabled) {
            runComputationalPass(cropped, dslrConfig).also {
                if (it !== cropped) cropped.recycle()
            }
        } else {
            cropped
        }

        // 3. Encode sementara lalu lewatkan ke AuraPhotoEngine untuk resep warna & LUT Studio
        val midOut = ByteArrayOutputStream(jpegBytes.size)
        enhanced.compress(Bitmap.CompressFormat.JPEG, 99, midOut)
        enhanced.recycle()

        return AuraPhotoEngine.masterFullRes(
            jpegBytes = midOut.toByteArray(),
            recipe = recipe.copy(jpegQuality = 98)
        )
    }

    /**
     * Preview cepat untuk StudioEditorScreen / uji bingkai.
     */
    fun processPreview(
        source: Bitmap,
        dslrConfig: DslrUltraConfig
    ): Bitmap {
        val cropped = AspectRatioCropper.cropToMode(source, dslrConfig.aspectRatio)
        return if (dslrConfig.enabled) {
            runComputationalPass(cropped, dslrConfig)
        } else {
            cropped
        }
    }

    private fun runComputationalPass(
        src: Bitmap,
        cfg: DslrUltraConfig
    ): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        val rowPrev = IntArray(w)
        val rowCurr = IntArray(w)
        val rowNext = IntArray(w)
        val rowOut = IntArray(w)

        val chromaStrength = cfg.chromaDenoise.coerceIn(0f, 1f) * 0.65f
        val toneStrength = cfg.localToneBoost.coerceIn(0f, 1f)
        val microStrength = cfg.microContrast.coerceIn(0f, 1f) * 0.45f
        val sharpStrength = cfg.antiHaloSharpen.coerceIn(0f, 1f) * 0.70f
        val fringeStrength = cfg.fringeSuppression.coerceIn(0f, 1f)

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
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                // Konversi ke YCbCr (BT.601 integer cepat)
                var luma = ((77 * r + 150 * g + 29 * b) ushr 8).toFloat()
                var cb = (-43 * r - 85 * g + 128 * b) / 256f
                var cr = (128 * r - 107 * g - 21 * b) / 256f

                if (x > 0 && x < w - 1) {
                    val pL = rowCurr[x - 1]
                    val pR = rowCurr[x + 1]
                    val pU = rowPrev[x]
                    val pD = rowNext[x]

                    val yL = lumaOf(pL)
                    val yR = lumaOf(pR)
                    val yU = lumaOf(pU)
                    val yD = lumaOf(pD)
                    val yAvg = (yL + yR + yU + yD) * 0.25f

                    // 1. Chroma-Luma Separated Denoise
                    // Haluskan bintik warna (Cb/Cr) di area polos tanpa menyentuh ketajaman Y
                    val localEdge = abs(yL - yR) + abs(yU - yD)
                    if (chromaStrength > 0.01f && localEdge < 34f) {
                        val avgCb = (cbOf(pL) + cbOf(pR) + cbOf(pU) + cbOf(pD)) * 0.25f
                        val avgCr = (crOf(pL) + crOf(pR) + crOf(pU) + crOf(pD)) * 0.25f
                        val wChroma = chromaStrength * (1f - (localEdge / 34f))
                        cb = cb * (1f - wChroma) + avgCb * wChroma
                        cr = cr * (1f - wChroma) + avgCr * wChroma
                    }

                    // 2. Local Adaptive Tone Mapping (pseudo-HDR DR Boost)
                    if (toneStrength > 0.01f) {
                        val normAvg = yAvg / 255f
                        if (normAvg < 0.35f) {
                            // Area bayangan lokal -> angkat lembut supaya detail keluar
                            val lift = (0.35f - normAvg) * toneStrength * 38f
                            luma += lift * (luma / 90f).coerceIn(0.25f, 1f)
                        } else if (normAvg > 0.72f) {
                            // Area highlight lokal -> tekan halus supaya langit tidak gosong
                            val compress = (normAvg - 0.72f) * toneStrength * 26f
                            luma -= compress
                        }
                    }

                    // 3. Halo-Free Micro-Contrast & Unsharp Mask
                    val delta = luma - yAvg
                    val absD = abs(delta)
                    if (absD in 2.5f..42f) {
                        // Clamping anti-halo: redam boost saat mendekati tepi ekstrem
                        val haloGuard = 1f - ((absD - 2.5f) / 48f).coerceIn(0f, 0.72f)
                        val boost = delta * (microStrength + sharpStrength) * haloGuard
                        luma += boost.coerceIn(-22f, 22f)
                    }

                    // 4. Chromatic Aberration / Purple Fringe Suppression
                    if (fringeStrength > 0.01f && luma > 185f && localEdge > 28f) {
                        val isPurpleFringe = (cr > 10f && cb > 6f)
                        val isGreenFringe = (cr < -10f && cb < -8f)
                        if (isPurpleFringe || isGreenFringe) {
                            val atten = (1f - fringeStrength * 0.75f).coerceIn(0.15f, 1f)
                            cb *= atten
                            cr *= atten
                        }
                    }
                }

                // Konversi balik YCbCr -> RGB
                val outR = (luma + 1.402f * cr).toInt().coerceIn(0, 255)
                val outG = (luma - 0.344136f * cb - 0.714136f * cr).toInt().coerceIn(0, 255)
                val outB = (luma + 1.772f * cb).toInt().coerceIn(0, 255)

                rowOut[x] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }

            out.setPixels(rowOut, 0, w, 0, y, w, 1)
            System.arraycopy(rowCurr, 0, rowPrev, 0, w)
            System.arraycopy(rowNext, 0, rowCurr, 0, w)
        }

        return out
    }

    private fun lumaOf(c: Int): Float {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return (77 * r + 150 * g + 29 * b) / 256f
    }

    private fun cbOf(c: Int): Float {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return (-43 * r - 85 * g + 128 * b) / 256f
    }

    private fun crOf(c: Int): Float {
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return (128 * r - 107 * g - 21 * b) / 256f
    }
}
