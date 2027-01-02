package com.aura.studioshoot.color

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.annotation.Keep
import com.aura.studioshoot.core.PictureStyle
import java.io.ByteArrayOutputStream

@Keep
object PictureStyleProcessor {

    fun buildColorMatrix(style: PictureStyle): ColorMatrix? = when (style) {
        PictureStyle.STANDARD -> null
        PictureStyle.LANDSCAPE -> ColorMatrix().apply {
            setSaturation(1.22f)
            postConcat(contrastMatrix(1.08f, -6f))
        }
        PictureStyle.PORTRAIT -> ColorMatrix().apply {
            setSaturation(1.05f)
            postConcat(contrastMatrix(0.96f, 6f))
        }
        PictureStyle.NEUTRAL -> ColorMatrix().apply {
            setSaturation(0.90f)
            postConcat(contrastMatrix(0.94f, 4f))
        }
        PictureStyle.MONO -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(contrastMatrix(1.18f, -12f))
        }
    }

    fun processJpegBytes(jpegBytes: ByteArray, style: PictureStyle): ByteArray {
        val matrix = buildColorMatrix(style) ?: return jpegBytes
        val src = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return jpegBytes
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        src.recycle()

        val stream = ByteArrayOutputStream(jpegBytes.size)
        out.compress(Bitmap.CompressFormat.JPEG, 97, stream)
        out.recycle()
        return stream.toByteArray()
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
