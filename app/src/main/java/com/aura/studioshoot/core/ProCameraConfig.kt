package com.aura.studioshoot.core

enum class WhiteBalancePreset(val label: String, val kelvin: Int) {
    AUTO("AWB", 0),
    DAYLIGHT("DAY", 5500),
    CLOUDY("CLOUD", 6500),
    FLUORESCENT("FLUOR", 4200),
    TUNGSTEN("TUNG", 3200),
    SHADE("SHADE", 7500)
}

enum class IspQualityMode(val label: String) {
    HQ("HQ"),
    FAST("FAST"),
    OFF("RAW")
}

enum class MeteringMode(val label: String) {
    MATRIX("MTRX"),
    CENTER("CNTR"),
    SPOT("SPOT")
}

enum class TimerMode(val label: String, val seconds: Int) {
    OFF("OFF", 0),
    S3("3s", 3),
    S5("5s", 5),
    S10("10s", 10)
}

enum class PictureStyle(val label: String) {
    STANDARD("STD"),
    LANDSCAPE("LAND"),
    PORTRAIT("PORT"),
    NEUTRAL("NEUT"),
    MONO("MONO")
}

enum class DriveMode(val label: String, val frames: Int) {
    SINGLE("S", 1),
    BURST_5("B5", 5),
    BURST_10("B10", 10),
    AEB_3("AEB", 3)
}

data class ProCameraConfig(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNs: Long = 16_666_666L, // ~1/60s
    val focusAuto: Boolean = true,
    val focusDistance: Float = 0f,     // 0f = infinity, max = macro
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val meteringMode: MeteringMode = MeteringMode.MATRIX,
    val timerMode: TimerMode = TimerMode.OFF,
    val driveMode: DriveMode = DriveMode.SINGLE,
    val pictureStyle: PictureStyle = PictureStyle.STANDARD,
    val showHistogram: Boolean = true,
    val showLevel: Boolean = true,
    val showPeaking: Boolean = false,
    val showZebra: Boolean = false,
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
