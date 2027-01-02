package com.aura.studioshoot.studio

import android.content.Context
import android.media.ExifInterface
import android.os.Build
import androidx.annotation.Keep
import java.io.File

@Keep
object ExifPreserver {

    private val COPY_TAGS: List<String> = buildList {
        add(ExifInterface.TAG_MAKE)
        add(ExifInterface.TAG_MODEL)
        add(ExifInterface.TAG_DATETIME)
        add(ExifInterface.TAG_DATETIME_ORIGINAL)
        add(ExifInterface.TAG_DATETIME_DIGITIZED)
        add(ExifInterface.TAG_SUBSEC_TIME)
        add(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL)
        add(ExifInterface.TAG_SUBSEC_TIME_DIGITIZED)
        add(ExifInterface.TAG_EXPOSURE_TIME)
        add(ExifInterface.TAG_F_NUMBER)
        add(ExifInterface.TAG_APERTURE_VALUE)
        add(ExifInterface.TAG_SHUTTER_SPEED_VALUE)
        add(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)
        add(ExifInterface.TAG_FOCAL_LENGTH)
        add(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM)
        add(ExifInterface.TAG_WHITE_BALANCE)
        add(ExifInterface.TAG_FLASH)
        add(ExifInterface.TAG_METERING_MODE)
        add(ExifInterface.TAG_GPS_LATITUDE)
        add(ExifInterface.TAG_GPS_LATITUDE_REF)
        add(ExifInterface.TAG_GPS_LONGITUDE)
        add(ExifInterface.TAG_GPS_LONGITUDE_REF)
        add(ExifInterface.TAG_GPS_ALTITUDE)
        add(ExifInterface.TAG_GPS_ALTITUDE_REF)
        add(ExifInterface.TAG_GPS_TIMESTAMP)
        add(ExifInterface.TAG_GPS_DATESTAMP)
        @Suppress("DEPRECATION")
        add(ExifInterface.TAG_ISO_SPEED_RATINGS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
        }
    }

    /**
     * Menyalin metadata EXIF dari JPEG asli (rawBytes) ke JPEG hasil olahan (processedBytes).
     * Aman dipanggil dari background thread. Jika gagal, mengembalikan processedBytes apa adanya.
     */
    fun copyExif(
        context: Context,
        rawBytes: ByteArray,
        processedBytes: ByteArray
    ): ByteArray {
        val cacheDir = File(context.cacheDir, "aura_exif").apply { mkdirs() }
        val stamp = System.nanoTime()
        val srcFile = File(cacheDir, "src_$stamp.jpg")
        val dstFile = File(cacheDir, "dst_$stamp.jpg")

        return try {
            srcFile.writeBytes(rawBytes)
            dstFile.writeBytes(processedBytes)

            val srcExif = ExifInterface(srcFile.absolutePath)
            val dstExif = ExifInterface(dstFile.absolutePath)

            for (tag in COPY_TAGS) {
                val value = srcExif.getAttribute(tag)
                if (!value.isNullOrEmpty()) {
                    dstExif.setAttribute(tag, value)
                }
            }

            // Software signature opsional
            dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "Aura Studio Shoot DSLR")

            // Pastikan orientasi normal karena Bitmap hasil Camera2 sudah di-bake tegak
            dstExif.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString()
            )

            dstExif.saveAttributes()
            dstFile.readBytes()
        } catch (_: Throwable) {
            processedBytes
        } finally {
            runCatching { srcFile.delete() }
            runCatching { dstFile.delete() }
        }
    }
}
