package com.aura.studioshoot.core

data class NightModeConfig(
    val frameCount: Int = 6,        // 4, 6, atau 8 frame burst
    val lightBoost: Float = 0.70f,  // 0..1 pengangkat bayangan malam
    val sharpen: Float = 0.30f      // 0..1 penajaman lembut pasca-stacking
)
