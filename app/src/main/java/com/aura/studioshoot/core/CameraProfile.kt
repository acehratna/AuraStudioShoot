package com.aura.studioshoot.core

enum class CameraProfile(val label: String) {
    NATURAL("NATURAL"),
    VIVID("VIVID"),
    NIGHT("NIGHT"),
    BEAUTY("BEAUTY"),
    CINEMA("CINEMA")
}

enum class OutputFormat(val shortLabel: String) {
    JPEG("JPG"),
    RAW_DNG("RAW"),
    RAW_PLUS_JPEG("R+J")
}

enum class FlashMode(val shortLabel: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON")
}

enum class GridMode(val shortLabel: String) {
    NONE("GRID"),
    RULE_OF_THIRDS("3×3"),
    GOLDEN_RATIO("PHI")
}

data class CameraTelemetry(
    val iso: Int = 0,
    val exposureNs: Long = 0L,
    val aperture: Float = 0f,
    val zoomRatio: Float = 1f,
    val evStep: Int = 0,
    val minEvStep: Int = -6,
    val maxEvStep: Int = 6,
    val evCompensationStepSize: Float = 0.5f,
    val maxZoom: Float = 10f,
    val isFrontCamera: Boolean = false
) {
    fun formattedShutter(): String {
        if (exposureNs <= 0L) return "--"
        val seconds = exposureNs / 1_000_000_000.0
        return if (seconds >= 1.0) {
            String.format(java.util.Locale.US, "%.1fs", seconds)
        } else {
            val denom = (1.0 / seconds).toLong().coerceAtLeast(1L)
            "1/$denom"
        }
    }

    fun formattedEv(): String {
        val value = evStep * evCompensationStepSize
        return if (value >= 0f) {
            String.format(java.util.Locale.US, "+%.1f", value)
        } else {
            String.format(java.util.Locale.US, "%.1f", value)
        }
    }
}
