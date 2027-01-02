package com.aura.studioshoot.core

enum class WhiteBalancePreset(val label: String, val kelvin: Int) {
    AUTO("AWB", 0),
    DAYLIGHT("5500K", 5500),
    CLOUDY("6500K", 6500),
    FLUORESCENT("4200K", 4200),
    TUNGSTEN("3200K", 3200)
}

enum class IspQualityMode(val label: String) {
    HQ("HQ"),
    FAST("FAST"),
    OFF("RAW")
}

data class ProCameraConfig(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNs: Long = 16_666_666L, // ~1/60s
    val focusAuto: Boolean = true,
    val focusDistance: Float = 0f,     // 0f = infinity, max = macro
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val aeAfLocked: Boolean = false,
    val ispMode: IspQualityMode = IspQualityMode.HQ
)

data class ProHardwareCaps(
    val minIso: Int = 50,
    val maxIso: Int = 3200,
    val minShutterNs: Long = 250_000L,      // 1/4000s
    val maxShutterNs: Long = 500_000_000L,  // 1/2s
    val maxFocusDistance: Float = 10f,
    val supportsManualFocus: Boolean = false,
    val supportsManualSensor: Boolean = false
)
