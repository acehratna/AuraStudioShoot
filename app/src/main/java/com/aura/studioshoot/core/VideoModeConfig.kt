package com.aura.studioshoot.core

enum class VideoResolution(val label: String, val width: Int, val height: Int) {
    FHD("1080p", 1920, 1080),
    UHD_4K("4K", 3840, 2160)
}

data class VideoModeConfig(
    val resolution: VideoResolution = VideoResolution.FHD,
    val fps: Int = 30,              // 24 atau 30
    val bitrateMbps: Int = 25,      // 12, 25, atau 50 Mbps
    val stabilization: Boolean = true
)
