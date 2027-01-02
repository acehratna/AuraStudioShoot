package com.aura.studioshoot.studio

import androidx.annotation.Keep

@Keep
enum class StudioPreset(val label: String) {
    NATURAL("NAT"),
    SONY_ALPHA("SONY"),
    LEICA_M("LEICA"),
    FILM_KODAK("KODAK"),
    CINEMA_TEAL("CINE"),
    PORTRAIT_PRO("PORT"),
    NOIR_MONO("NOIR"),
    CUSTOM("CUST")
}

/**
 * Resep mastering non-destruktif terpadu untuk Foto & Video.
 * Semua nilai dinormalisasi agar bisa langsung dieksekusi oleh
 * AuraPhotoEngine (CPU LUT/Buffer) maupun AuraVideoShader (GPU GLSL).
 */
@Keep
data class StudioRecipe(
    val preset: StudioPreset = StudioPreset.NATURAL,
    // Eksposur & Dinamika
    val exposure: Float = 0f,          // -2.0 .. +2.0 EV
    val contrast: Float = 0.08f,       // -1.0 .. +1.0
    val highlights: Float = -0.10f,    // -1.0 .. +1.0 (negatif = selamatkan langit)
    val shadows: Float = 0.14f,        // -1.0 .. +1.0 (positif = angkat detail gelap)
    val blacks: Float = -0.04f,        // -1.0 .. +1.0 (kedalaman bayangan)
    val whites: Float = 0.04f,         // -1.0 .. +1.0
    // Warna & White Balance
    val temperature: Float = 0f,       // -1.0 (cool) .. +1.0 (warm)
    val tint: Float = 0f,              // -1.0 (green) .. +1.0 (magenta)
    val vibrance: Float = 0.18f,       // -1.0 .. +1.0 (skin-safe boost)
    val saturation: Float = 0.04f,     // -1.0 .. +1.0
    // Detail & Tekstur
    val clarity: Float = 0.16f,        // 0.0 .. +1.0 (micro-contrast / struktur)
    val sharpen: Float = 0.36f,        // 0.0 .. +1.0 (edge unsharp mask)
    val denoise: Float = 0.12f,        // 0.0 .. +1.0 (edge-preserving luma smooth)
    // Optik & Film
    val vignette: Float = 0.10f,       // 0.0 .. +1.0
    val grain: Float = 0f,             // 0.0 .. +1.0 (organic film grain)
    val monochrome: Boolean = false,
    // Mode eksekusi pasca-jepret
    val jpegQuality: Int = 98
) {
    companion object {
        fun fromPreset(preset: StudioPreset): StudioRecipe = when (preset) {
            StudioPreset.NATURAL -> StudioRecipe(
                preset = preset,
                contrast = 0.06f,
                highlights = -0.08f,
                shadows = 0.10f,
                vibrance = 0.14f,
                clarity = 0.12f,
                sharpen = 0.30f,
                denoise = 0.10f,
                vignette = 0.06f
            )
            StudioPreset.SONY_ALPHA -> StudioRecipe(
                preset = preset,
                exposure = 0.05f,
                contrast = 0.16f,
                highlights = -0.24f,
                shadows = 0.22f,
                blacks = -0.08f,
                temperature = -0.03f,
                vibrance = 0.22f,
                saturation = 0.06f,
                clarity = 0.28f,
                sharpen = 0.48f,
                denoise = 0.16f,
                vignette = 0.08f
            )
            StudioPreset.LEICA_M -> StudioRecipe(
                preset = preset,
                contrast = 0.30f,
                highlights = -0.18f,
                shadows = 0.06f,
                blacks = -0.18f,
                temperature = 0.06f,
                vibrance = 0.10f,
                saturation = -0.04f,
                clarity = 0.34f,
                sharpen = 0.42f,
                denoise = 0.08f,
                vignette = 0.32f,
                grain = 0.12f
            )
            StudioPreset.FILM_KODAK -> StudioRecipe(
                preset = preset,
                exposure = 0.08f,
                contrast = 0.14f,
                highlights = -0.20f,
                shadows = 0.26f,
                blacks = 0.04f,
                temperature = 0.16f,
                tint = 0.04f,
                vibrance = 0.20f,
                saturation = 0.08f,
                clarity = 0.10f,
                sharpen = 0.28f,
                denoise = 0.10f,
                vignette = 0.18f,
                grain = 0.22f
            )
            StudioPreset.CINEMA_TEAL -> StudioRecipe(
                preset = preset,
                contrast = 0.26f,
                highlights = -0.28f,
                shadows = 0.18f,
                blacks = -0.12f,
                temperature = -0.10f,
                tint = -0.04f,
                vibrance = 0.28f,
                saturation = 0.04f,
                clarity = 0.22f,
                sharpen = 0.38f,
                denoise = 0.14f,
                vignette = 0.26f,
                grain = 0.10f
            )
            StudioPreset.PORTRAIT_PRO -> StudioRecipe(
                preset = preset,
                exposure = 0.10f,
                contrast = 0.06f,
                highlights = -0.16f,
                shadows = 0.28f,
                temperature = 0.08f,
                tint = 0.05f,
                vibrance = 0.12f,
                saturation = 0.02f,
                clarity = 0.06f,
                sharpen = 0.24f,
                denoise = 0.28f,
                vignette = 0.14f
            )
            StudioPreset.NOIR_MONO -> StudioRecipe(
                preset = preset,
                contrast = 0.42f,
                highlights = -0.12f,
                shadows = 0.08f,
                blacks = -0.22f,
                clarity = 0.40f,
                sharpen = 0.52f,
                denoise = 0.10f,
                vignette = 0.38f,
                grain = 0.20f,
                monochrome = true
            )
            StudioPreset.CUSTOM -> StudioRecipe(preset = StudioPreset.CUSTOM)
        }
    }
}
