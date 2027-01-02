package com.aura.studioshoot.studio

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

enum class StudioWorkflowMode(val label: String) {
    AUTO("AUTO"),     // Hunting cepat: langsung master di background & simpan ke Galeri
    STUDIO("STUDIO")  // Foto santai: buka editor Studio dulu sebelum simpan
}

private enum class EditorTab(val label: String) {
    TONE("TONE"),
    COLOR("COLOR"),
    DETAIL("DETAIL"),
    OPTIC("OPTIC")
}

private val StudioBg = Color(0xFF06070A)
private val StudioSurface = Color(0xFF11141B)
private val StudioBorder = Color(0x28FFFFFF)
private val StudioAccent = Color(0xFF00E5FF)
private val StudioAmber = Color(0xFFFFB300)
private val StudioText = Color(0xFFF3F6FA)
private val StudioMuted = Color(0xFF9EA7B3)

@Composable
fun StudioEditorScreen(
    rawJpegBytes: ByteArray,
    initialPreset: StudioPreset = StudioPreset.SONY_ALPHA,
    onSave: (StudioRecipe) -> Unit,
    onDiscard: () -> Unit
) {
    var recipe by remember(rawJpegBytes) {
        mutableStateOf(StudioRecipe.fromPreset(initialPreset))
    }
    var activeTab by remember { mutableStateOf(EditorTab.TONE) }
    var showOriginal by remember { mutableStateOf(false) }

    // Decode bitmap ringan untuk preview real-time (bebas OOM)
    val basePreview = remember(rawJpegBytes) {
        AuraPhotoEngine.decodePreviewBitmap(rawJpegBytes, maxDimension = 1080)
    }
    var renderedPreview by remember(basePreview) { mutableStateOf<Bitmap?>(basePreview) }

    // Render ulang di Dispatchers.Default setiap slider atau preset berubah
    LaunchedEffect(basePreview, recipe) {
        val src = basePreview ?: return@LaunchedEffect
        val out = withContext(Dispatchers.Default) {
            AuraPhotoEngine.renderPreview(src, recipe)
        }
        renderedPreview = out
    }

    DisposableEffect(basePreview) {
        onDispose {
            // Hindari recycle bitmap yang sedang digambar Compose sebelum selesai
            renderedPreview = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .systemBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. HEADER
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "BATAL",
                color = Color(0xFFFF5E7E),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(StudioSurface)
                    .border(0.75.dp, Color(0x55FF5E7E), RoundedCornerShape(50))
                    .clickable(onClick = onDiscard)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "AURA STUDIO",
                    color = StudioText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Preset: ${recipe.preset.label}",
                    color = StudioAccent,
                    fontSize = 10.sp
                )
            }
            Text(
                text = "SIMPAN",
                color = Color.Black,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(StudioAccent)
                    .clickable { onSave(recipe) }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            )
        }

        // 2. PREVIEW AREA (tahan layar untuk lihat BEFORE)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black)
                .border(0.75.dp, StudioBorder, RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            showOriginal = true
                            tryAwaitRelease()
                            showOriginal = false
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val activeBmp = if (showOriginal) basePreview else renderedPreview
            if (activeBmp != null) {
                Image(
                    bitmap = activeBmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (showOriginal) StudioAmber else Color(0xAA000000))
                    .border(0.75.dp, if (showOriginal) StudioAmber else StudioBorder, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (showOriginal) "ASLI (BEFORE)" else "TAHAN: BANDINGKAN",
                    color = if (showOriginal) Color.Black else StudioText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 3. PRESET STRIP (1-TAP)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StudioPreset.entries.filter { it != StudioPreset.CUSTOM }.forEach { preset ->
                val selected = recipe.preset == preset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) StudioAccent else StudioSurface)
                        .border(0.75.dp, if (selected) StudioAccent else StudioBorder, RoundedCornerShape(50))
                        .clickable { recipe = StudioRecipe.fromPreset(preset) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (selected) Color.Black else StudioText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. TAB SELECTOR & SLIDERS
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioSurface)
                .border(0.75.dp, StudioBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EditorTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) Color(0xFF1F2A36) else Color.Transparent)
                                .border(0.6.dp, if (selected) StudioAccent else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { activeTab = tab }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = tab.label,
                                color = if (selected) StudioAccent else StudioMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = "RESET",
                    color = StudioMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { recipe = StudioRecipe.fromPreset(StudioPreset.NATURAL) }
                )
            }

            when (activeTab) {
                EditorTab.TONE -> {
                    StudioSliderRow("EXP", recipe.exposure, -2f..2f, StudioAmber) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, exposure = it)
                    }
                    StudioSliderRow("CONT", recipe.contrast, -1f..1f, StudioAccent) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, contrast = it)
                    }
                    StudioSliderRow("HIGH", recipe.highlights, -1f..1f, Color.White) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, highlights = it)
                    }
                    StudioSliderRow("SHAD", recipe.shadows, -1f..1f, Color(0xFF80D8FF)) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, shadows = it)
                    }
                }
                EditorTab.COLOR -> {
                    StudioSliderRow("TEMP", recipe.temperature, -1f..1f, StudioAmber) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, temperature = it)
                    }
                    StudioSliderRow("TINT", recipe.tint, -1f..1f, Color(0xFFFF86C8)) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, tint = it)
                    }
                    StudioSliderRow("VIBR", recipe.vibrance, -1f..1f, Color(0xFF69F0AE)) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, vibrance = it)
                    }
                    StudioSliderRow("SAT", recipe.saturation, -1f..1f, Color(0xFFFF5E7E)) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, saturation = it)
                    }
                }
                EditorTab.DETAIL -> {
                    StudioSliderRow("CLAR", recipe.clarity, 0f..1f, StudioAccent) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, clarity = it)
                    }
                    StudioSliderRow("SHRP", recipe.sharpen, 0f..1f, Color.White) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, sharpen = it)
                    }
                    StudioSliderRow("DENO", recipe.denoise, 0f..1f, Color(0xFF80CBC4)) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, denoise = it)
                    }
                }
                EditorTab.OPTIC -> {
                    StudioSliderRow("VIGN", recipe.vignette, 0f..1f, Color.LightGray) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, vignette = it)
                    }
                    StudioSliderRow("GRIN", recipe.grain, 0f..1f, StudioAmber) {
                        recipe = recipe.copy(preset = StudioPreset.CUSTOM, grain = it)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    color: Color,
    onChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = StudioMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(42.dp)
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = Color(0x33FFFFFF)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = String.format(Locale.US, "%+.2f", value),
            color = StudioText,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(42.dp)
        )
    }
}
