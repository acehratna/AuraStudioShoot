package com.aura.studioshoot.night

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.Keep
import com.aura.studioshoot.core.NightModeConfig
import java.io.ByteArrayOutputStream
import kotlin.math.pow

@Keep
object NightStackProcessor {

    /**
     * Engine dasar Night Sight (Multi-Frame Temporal Averaging + Adaptive Shadow Lift):
     * Menumpuk beberapa frame JPEG/YUV hasil burst untuk mereduksi noise acak
     * dan mengangkat detail bayangan gelap tanpa membakar highlight.
     */
    fun stackAndEnhance(
        framesJpeg: List<ByteArray>,
        config: NightModeConfig
    ): ByteArray? {
        if (framesJpeg.isEmpty()) return null
        if (framesJpeg.size == 1) {
            return enhanceSingleFrame(framesJpeg.first(), config)
        }

        // Decode frame pertama sebagai acuan dimensi
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val first = BitmapFactory.decodeByteArray(framesJpeg[0], 0, framesJpeg[0].size, opts)
            ?: return framesJpeg.first()

        val width = first.width
        val height = first.height
        val totalPixels = width * height

        val sumR = IntArray(totalPixels)
        val sumG = IntArray(totalPixels)
        val sumB = IntArray(totalPixels)
        val rowBuffer = IntArray(totalPixels)

        first.getPixels(rowBuffer, 0, width, 0, 0, width, height)
        first.recycle()

        var validFrames = 1
        for (i in 0 until totalPixels) {
            val px = rowBuffer[i]
            sumR[i] = (px ushr 16) and 0xFF
            sumG[i] = (px ushr 8) and 0xFF
            sumB[i] = px and 0xFF
        }

        for (f in 1 until framesJpeg.size) {
            val bmp = BitmapFactory.decodeByteArray(framesJpeg[f], 0, framesJpeg[f].size, opts)
                ?: continue
            if (bmp.width != width || bmp.height != height) {
                bmp.recycle()
                continue
            }
            bmp.getPixels(rowBuffer, 0, width, 0, 0, width, height)
            bmp.recycle()

            for (i in 0 until totalPixels) {
                val px = rowBuffer[i]
                sumR[i] += (px ushr 16) and 0xFF
                sumG[i] += (px ushr 8) and 0xFF
                sumB[i] += px and 0xFF
            }
            validFrames++
        }

        val invFrames = 1f / validFrames.toFloat()
        val toneLut = buildNightToneLut(config.lightBoost)

        for (i in 0 until totalPixels) {
            val avgR = (sumR[i] * invFrames).toInt().coerceIn(0, 255)
            val avgG = (sumG[i] * invFrames).toInt().coerceIn(0, 255)
            val avgB = (sumB[i] * invFrames).toInt().coerceIn(0, 255)

            val r = toneLut[avgR]
            val g = toneLut[avgG]
            val b = toneLut[avgB]

            rowBuffer[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        if (config.sharpen > 0.05f) {
            applySubtleSharpen(rowBuffer, width, height, config.sharpen * 0.45f)
        }

        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(rowBuffer, 0, width, 0, 0, width, height)

        val out = ByteArrayOutputStream(framesJpeg[0].size)
        outBitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
        outBitmap.recycle()
        return out.toByteArray()
    }

    private fun enhanceSingleFrame(jpegBytes: ByteArray, config: NightModeConfig): ByteArray {
        val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return jpegBytes
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        bmp.recycle()

        val toneLut = buildNightToneLut(config.lightBoost)
        for (i in pixels.indices) {
            val px = pixels[i]
            val r = toneLut[(px ushr 16) and 0xFF]
            val g = toneLut[(px ushr 8) and 0xFF]
            val b = toneLut[px and 0xFF]
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val out = ByteArrayOutputStream(jpegBytes.size)
        outBmp.compress(Bitmap.CompressFormat.JPEG, 96, out)
        outBmp.recycle()
        return out.toByteArray()
    }

    /**
     * Kurva pengangkat malam: shadow lift kuat di area gelap, roll-off halus di lampu terang.
     */
    private fun buildNightToneLut(lightBoost: Float): IntArray {
        val boost = lightBoost.coerceIn(0f, 1f)
        val gamma = 1f / (1f + boost * 1.15f)
        return IntArray(256) { i ->
            var v = i / 255f
            // Angkat bayangan dengan gamma adaptif
            v = v.pow(gamma)
            // Lindungi highlight agar lampu tidak terlalu pecah putih
            val highlightGuard = v.pow(3.5f) * boost * 0.08f
            v = (v - highlightGuard).coerceIn(0f, 1f)
            // Sedikit kontras agar hitam tetap dalam (tidak berkabut abu-abu)
            val s = v * v * (3f - 2f * v)
            v = v + (s - v) * 0.18f
            (v * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
    }

    /**
     * Penajaman 4-tetangga ringan agar detail bangunan/daun kembali tegas pasca averaging.
     */
    private fun applySubtleSharpen(pixels: IntArray, w: Int, h: Int, amount: Float) {
        val copy = pixels.clone()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = copy[idx]
                val l = copy[idx - 1]
                val r = copy[idx + 1]
                val u = copy[idx - w]
                val d = copy[idx + w]

                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF

                val avgR = (((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) shr 2
                val avgG = (((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) shr 2
                val avgB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) shr 2

                val outR = (cR + ((cR - avgR) * amount)).toInt().coerceIn(0, 255)
                val outG = (cG + ((cG - avgG) * amount)).toInt().coerceIn(0, 255)
                val outB = (cB + ((cB - avgB) * amount)).toInt().coerceIn(0, 255)

                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }
}
