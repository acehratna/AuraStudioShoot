package com.aura.studioshoot.core

enum class BeautyPreset(val label: String) {
    SOFT("SOFT"),
    GLOW("GLOW"),
    PORCELAIN("WHITE")
}

data class BeautyModeConfig(
    val preset: BeautyPreset = BeautyPreset.GLOW,
    val smooth: Float = 0.60f,      // 0..1 kehalusan kulit (edge-preserving)
    val brighten: Float = 0.45f,    // 0..1 pencerah wajah
    val rosy: Float = 0.25f,        // 0..1 rona segar kemerahan halus
    val clarity: Float = 0.25f      // 0..1 ketajaman detail mata/alis/rambut
) {
    companion object {
        fun fromPreset(preset: BeautyPreset): BeautyModeConfig = when (preset) {
            BeautyPreset.SOFT -> BeautyModeConfig(
                preset = BeautyPreset.SOFT,
                smooth = 0.40f,
                brighten = 0.25f,
                rosy = 0.15f,
                clarity = 0.30f
            )
            BeautyPreset.GLOW -> BeautyModeConfig(
                preset = BeautyPreset.GLOW,
                smooth = 0.60f,
                brighten = 0.45f,
                rosy = 0.28f,
                clarity = 0.25f
            )
            BeautyPreset.PORCELAIN -> BeautyModeConfig(
                preset = BeautyPreset.PORCELAIN,
                smooth = 0.82f,
                brighten = 0.72f,
                rosy = 0.20f,
                clarity = 0.22f
            )
        }
    }
}
