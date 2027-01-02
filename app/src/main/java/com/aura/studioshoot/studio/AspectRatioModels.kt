package com.aura.studioshoot.studio

import android.graphics.Bitmap
import androidx.annotation.Keep
import kotlin.math.abs

@Keep
enum class AspectRatioMode(
    val label: String,
    val ratioW: Float,   // Lebar relatif dalam orientasi portrait
    val ratioH: Float,   // Tinggi relatif dalam orientasi portrait
    val description: String
) {
    RATIO_3_4("3:4", 3f, 4f, "Sensor penuh 4:3 (Detail maksimal)"),
    RATIO_4_5("4:5", 4f, 5f, "Ideal potret & feed Instagram"),
    RATIO_1_1("1:1", 1f, 1f, "Medium format klasik"),
    RATIO_9_16("9:16", 9f, 16f, "Layar penuh vertikal / Reels / Story"),
    RATIO_16_9("16:9", 16f, 9f, "Landscape widescreen / YouTube"),
    RATIO_2_39("2.39:1", 2.39f, 1f, "Cinemascope anamorphic lebar"),
    FULL("FULL", 9f, 20f, "Layar penuh perangkat (Edge-to-Edge)");

    /**
     * Rasio lebar/tinggi untuk Compose Modifier.aspectRatio() di mode portrait.
     */
    val portraitAspectRatio: Float
        get() = (ratioW / ratioH).coerceIn(0.42f, 2.5f)
}

@Keep
data class DslrUltraConfig(
    val enabled: Boolean = true,
    val chromaDenoise: Float = 0.55f,      // 0..1: hapus bintik warna tanpa kaburkan detail
    val localToneBoost: Float = 0.45f,     // 0..1: angkat shadow + selamatkan highlight lokal
    val microContrast: Float = 0.35f,      // 0..1: struktur / dimensi lensa prime
    val antiHaloSharpen: Float = 0.42f,    // 0..1: penajaman cerdas bebas garis putih
    val fringeSuppression: Float = 0.40f,  // 0..1: reduksi purple/green fringe di langit terang
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_3_4
)

@Keep
object AspectRatioCropper {

    /**
     * Memotong Bitmap secara presisi di tengah (center crop) agar sesuai dengan bingkai pilihan.
     * Otomatis menyesuaikan orientasi portrait maupun landscape dari foto kamera.
     */
    fun cropToMode(src: Bitmap, mode: AspectRatioMode): Bitmap {
        if (mode == AspectRatioMode.RATIO_3_4) {
            // 3:4 adalah rasio natif sensor 4:3 -> tidak perlu buang piksel
            return src
        }

        val w = src.width
        val h = src.height
        val srcIsPortrait = h >= w

        // Rasio target (lebar / tinggi) disesuaikan dengan orientasi foto
        val targetRatio = when (mode) {
            AspectRatioMode.RATIO_16_9 -> if (srcIsPortrait) 16f / 9f else 16f / 9f
            AspectRatioMode.RATIO_2_39 -> 2.39f
            AspectRatioMode.RATIO_9_16 -> if (srcIsPortrait) 9f / 16f else 16f / 9f
            AspectRatioMode.FULL -> if (srcIsPortrait) 9f / 20f else 20f / 9f
            AspectRatioMode.RATIO_4_5 -> if (srcIsPortrait) 4f / 5f else 5f / 4f
            AspectRatioMode.RATIO_1_1 -> 1f
            AspectRatioMode.RATIO_3_4 -> if (srcIsPortrait) 3f / 4f else 4f / 3f
        }

        val currentRatio = w.toFloat() / h.toFloat()
        if (abs(currentRatio - targetRatio) < 0.01f) return src

        val cropW: Int
        val cropH: Int
        if (currentRatio > targetRatio) {
            // Foto lebih lebar dari target -> potong kiri & kanan
            cropH = h
            cropW = (h * targetRatio).toInt().coerceIn(1, w)
        } else {
            // Foto lebih tinggi dari target -> potong atas & bawah
            cropW = w
            cropH = (w / targetRatio).toInt().coerceIn(1, h)
        }

        val startX = ((w - cropW) / 2).coerceAtLeast(0)
        val startY = ((h - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(src, startX, startY, cropW, cropH)
    }
}
