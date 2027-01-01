package com.aura.studioshoot.core

enum class VividPreset(val label: String) {
    HASLI("HASLI"),
    BLUE_SKY("SKY+"),
    DEEP_RED("RED+"),
    GOLDEN("GOLD")
}

data class VividColorConfig(
    val preset: VividPreset = VividPreset.HASLI,
    val intensity: Float = 0.85f,   // 0..1 master mix
    val blueBoost: Float = 0.55f,   // 0..1 selective blue (sky, water)
    val redBoost: Float = 0.45f,    // 0..1 selective red (flowers, accents)
    val greenBoost: Float = 0.35f,  // 0..1 selective green (foliage)
    val hdrLift: Float = 0.40f,     // 0..1 shadow lift + highlight roll-off
    val contrast: Float = 0.25f,    // 0..1 punchy S-curve contrast
    val warmth: Float = 0.08f       // -0.5..0.5 subtle color temperature
) {
    companion object {
        fun fromPreset(preset: VividPreset): VividColorConfig = when (preset) {
            VividPreset.HASLI -> VividColorConfig(
                preset = VividPreset.HASLI,
                intensity = 0.85f,
                blueBoost = 0.55f,
                redBoost = 0.45f,
                greenBoost = 0.35f,
                hdrLift = 0.40f,
                contrast = 0.25f,
                warmth = 0.06f
            )
            VividPreset.BLUE_SKY -> VividColorConfig(
                preset = VividPreset.BLUE_SKY,
                intensity = 0.95f,
                blueBoost = 0.90f,
                redBoost = 0.25f,
                greenBoost = 0.40f,
                hdrLift = 0.45f,
                contrast = 0.30f,
                warmth = -0.06f
            )
            VividPreset.DEEP_RED -> VividColorConfig(
                preset = VividPreset.DEEP_RED,
                intensity = 0.95f,
                blueBoost = 0.30f,
                redBoost = 0.92f,
                greenBoost = 0.25f,
                hdrLift = 0.35f,
                contrast = 0.32f,
                warmth = 0.12f
            )
            VividPreset.GOLDEN -> VividColorConfig(
                preset = VividPreset.GOLDEN,
                intensity = 0.88f,
                blueBoost = 0.20f,
                redBoost = 0.60f,
                greenBoost = 0.30f,
                hdrLift = 0.50f,
                contrast = 0.22f,
                warmth = 0.24f
            )
        }
    }
}
