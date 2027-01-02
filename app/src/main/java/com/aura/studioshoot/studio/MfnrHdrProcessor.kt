package com.aura.studioshoot.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.exp

@Keep
enum class MfnrHdrMode(val label: String) {
    OFF("OFF"),
    MFNR("MFNR"),
    HDR("HDR")
}

@Keep
object MfnrHdrProcessor {

    // Batas sisi terpanjang agar proses 3-frame tidak memicu OOM di HP
    private const val MAX_PROCESSING_DIM = 3264

    /**
     * Menggabungkan 3 frame JPEG (MFNR atau HDR -1/0/+1 EV) menjadi 1 JPEG hasil fusion.
     * Jika jumlah frame kurang dari 2 atau decode gagal, mengembalikan frame referensi.
     */
    fun fuseFrames(frames: List<ByteArray>, mode: MfnrHdrMode): ByteArray {
        if (frames.isEmpty()) return ByteArray(0)
        if (frames.size == 1 || mode == MfnrHdrMode.OFF) return frames.first()

        // Frame referensi: tengah untuk HDR ([under, normal, over]), pertama untuk MFNR
        val refIndex = if (mode == MfnrHdrMode.HDR && frames.size >= 3) 1 else 0
        val refBytes = frames[refIndex]

        val sampleSize = computeSafeSampleSize(refBytes)
        val decoded = frames.mapNotNull { decodeWithSample(it, sampleSize) }
        if (decoded.size < 2) {
            decoded.forEach { it.recycle() }
            return refBytes
        }

        val baseBmp = decoded[if (refIndex < decoded.size) refIndex else 0]
        val w = baseBmp.width
        val h = baseBmp.height
        val total = w * h

        // Pastikan semua frame memiliki dimensi persis sama
        val aligned = decoded.filter { it.width == w && it.height == h }
        if (aligned.size < 2) {
            decoded.forEach { it.recycle() }
            return refBytes
        }

        val outPixels = IntArray(total)
        val refPixels = IntArray(total)
        baseBmp.getPixels(refPixels, 0, w, 0, 0, w, h)

        val allPixels = aligned.map { bmp ->
            if (bmp === baseBmp) {
                refPixels
            } else {
                IntArray(total).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
            }
        }

        val count = allPixels.size
        // Ambang batas anti-ghost (perbedaan luma maksimum agar piksel ikut dirata-rata)
        val ghostThreshold = if (mode == MfnrHdrMode.HDR) 115f else 48f

        for (i in 0 until total) {
            val refC = refPixels[i]
            val rr = (refC ushr 16) and 0xFF
            val rg = (refC ushr 8) and 0xFF
            val rb = refC and 0xFF
            val refLuma = 0.299f * rr + 0.587f * rg + 0.114f * rb

            var sumR = 0f
            var sumG = 0f
            var sumB = 0f
            var sumW = 0f

            for (f in 0 until count) {
                val c = allPixels[f][i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val luma = 0.299f * r + 0.587f * g + 0.114f * b

                val weight = if (mode == MfnrHdrMode.HDR) {
                    // Exposure Fusion: prioritaskan piksel yang terekspos ideal (sekitar mid-tone 128)
                    val norm = (luma / 255f) - 0.5f
                    val expW = exp(-(norm * norm) / (2f * 0.22f * 0.22f))
                    // Redam bobot bila ada gerakan besar dibandingkan frame tengah
                    val diff = abs(luma - refLuma)
                    val ghostGuard = if (diff > ghostThreshold) 0.08f else 1f
                    (expW * ghostGuard).coerceAtLeast(0.01f)
                } else {
                    // MFNR: rata-rata merata untuk piksel statis, tolak piksel yang bergerak
                    val diff = abs(luma - refLuma)
                    if (diff <= ghostThreshold) {
                        1f
                    } else if (diff < ghostThreshold * 1.8f) {
                        1f - ((diff - ghostThreshold) / (ghostThreshold * 0.8f))
                    } else {
                        0f
                    }
                }

                sumR += r * weight
                sumG += g * weight
                sumB += b * weight
                sumW += weight
            }

            if (sumW > 0.0001f) {
                val outR = (sumR / sumW).toInt().coerceIn(0, 255)
                val outG = (sumG / sumW).toInt().coerceIn(0, 255)
                val outB = (sumB / sumW).toInt().coerceIn(0, 255)
                outPixels[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            } else {
                outPixels[i] = refC
            }
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)

        val baos = ByteArrayOutputStream()
        outBmp.compress(Bitmap.CompressFormat.JPEG, 96, baos)
        val resultBytes = baos.toByteArray()

        outBmp.recycle()
        decoded.forEach { it.recycle() }

        return resultBytes
    }

    private fun computeSafeSampleSize(bytes: ByteArray): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > MAX_PROCESSING_DIM) {
            sample *= 2
        }
        return sample
    }

    private fun decodeWithSample(bytes: ByteArray, sampleSize: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }
}
