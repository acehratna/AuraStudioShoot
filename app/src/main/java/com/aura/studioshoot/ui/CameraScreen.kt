package com.aura.studioshoot.ui

import android.content.Intent
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.aura.studioshoot.camera.Camera2Controller
import com.aura.studioshoot.core.CameraProfile
import com.aura.studioshoot.core.CameraTelemetry
import com.aura.studioshoot.core.FlashMode
import com.aura.studioshoot.core.GridMode
import com.aura.studioshoot.core.OutputFormat
import kotlinx.coroutines.delay
import java.util.Locale

private val OledBlack = Color(0xFF000000)
private val GlassBg = Color(0xAA101318)
private val GlassBorder = Color(0x26FFFFFF)
private val AuraCyan = Color(0xFF00E5FF)
private val AuraAmber = Color(0xFFFFB300)
private val TextPrimary = Color(0xFFF3F6FA)
private val TextMuted = Color(0xFF9EA7B3)

@Composable
fun CameraScreen(onOpenProbe: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var telemetry by remember { mutableStateOf(CameraTelemetry()) }
    var activeProfile by remember { mutableStateOf(CameraProfile.NATURAL) }
    var outputFormat by remember { mutableStateOf(OutputFormat.JPEG) }
    var flashMode by remember { mutableStateOf(FlashMode.OFF) }
    var gridMode by remember { mutableStateOf(GridMode.RULE_OF_THIRDS) }
    var showEvSlider by remember { mutableStateOf(false) }
    var showZoomSlider by remember { mutableStateOf(false) }
    var shutterFlash by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var currentZoom by remember { mutableFloatStateOf(1f) }
    var evStep by remember { mutableIntStateOf(0) }

    val controller = remember(context) {
        Camera2Controller(
            context = context,
            onTelemetry = { t ->
                telemetry = t
            },
            onCaptureSaved = { msg ->
                statusMessage = msg
            },
            onError = { err ->
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            }
        )
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1400L)
            focusPoint = null
        }
    }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(110L)
            shutterFlash = false
        }
    }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
            delay(2000L)
            statusMessage = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.stop() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .systemBarsPadding(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. TOP MICRO-BAR (Obsidian Cinema)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopPill(
                label = outputFormat.shortLabel,
                active = outputFormat != OutputFormat.JPEG,
                activeColor = AuraAmber
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val next = when (outputFormat) {
                    OutputFormat.JPEG -> OutputFormat.RAW_DNG
                    OutputFormat.RAW_DNG -> OutputFormat.RAW_PLUS_JPEG
                    OutputFormat.RAW_PLUS_JPEG -> OutputFormat.JPEG
                }
                outputFormat = next
                controller.setOutputFormat(next)
            }

            TopPill(
                label = "FLASH:${flashMode.shortLabel}",
                active = flashMode != FlashMode.OFF,
                activeColor = AuraAmber
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val next = when (flashMode) {
                    FlashMode.OFF -> FlashMode.AUTO
                    FlashMode.AUTO -> FlashMode.ON
                    FlashMode.ON -> FlashMode.OFF
                }
                flashMode = next
                controller.setFlashMode(next)
            }

            TopPill(
                label = gridMode.shortLabel,
                active = gridMode != GridMode.NONE,
                activeColor = AuraCyan
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                gridMode = when (gridMode) {
                    GridMode.NONE -> GridMode.RULE_OF_THIRDS
                    GridMode.RULE_OF_THIRDS -> GridMode.GOLDEN_RATIO
                    GridMode.GOLDEN_RATIO -> GridMode.NONE
                }
            }

            TopPill(
                label = "EV ${telemetry.formattedEv()}",
                active = showEvSlider || evStep != 0,
                activeColor = AuraAmber
            ) {
                showEvSlider = !showEvSlider
            }

            TopPill(
                label = "PROBE",
                active = false,
                activeColor = AuraCyan,
                onClick = onOpenProbe
            )
        }

        // 2. VIEWFINDER (4:3 sesuai sensor asli 4080x3060 / 2304x1728)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .background(Color.Black)
                .pointerInput(telemetry.maxZoom) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        if (zoomChange != 1f) {
                            val next = (currentZoom * zoomChange).coerceIn(1f, telemetry.maxZoom)
                            currentZoom = next
                            controller.setZoom(next)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        focusPoint = offset
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        controller.tapToFocus(nx, ny)
                    }
                }
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        controller.start(tv)
                    }
                }
            )

            // Grid Overlay
            if (gridMode != GridMode.NONE) {
                GridOverlay(gridMode)
            }

            // Focus Reticle
            focusPoint?.let { pt ->
                FocusReticle(pt)
            }

                        // Capture Flash Effect
            androidx.compose.animation.AnimatedVisibility(
                visible = shutterFlash,
                enter = fadeIn(),
                exit = fadeOut()
            ) {

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.55f))
                )
            }

            // Floating Telemetry Pill
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(GlassBg)
                    .border(0.5.dp, GlassBorder, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                val apertureText = if (telemetry.aperture > 0f) {
                    String.format(Locale.US, "f/%.2f", telemetry.aperture)
                } else "f/--"
                Text(
                    text = "ISO ${if (telemetry.iso > 0) telemetry.iso else "--"}  •  ${telemetry.formattedShutter()}  •  $apertureText  •  ${String.format(Locale.US, "%.1fx", currentZoom)}",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Status / Save Feedback Pill
            statusMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC002B33))
                        .border(0.75.dp, AuraCyan, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = msg,
                        color = AuraCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 3. BOTTOM CONTROL DECK (Thumb-Zone First)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // EV Slider (tampil saat tombol EV diketuk)
            AnimatedVisibility(visible = showEvSlider) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassBg)
                        .border(0.5.dp, GlassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("EV", color = AuraAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = evStep.toFloat(),
                        onValueChange = {
                            val next = it.toInt()
                            if (next != evStep) {
                                evStep = next
                                controller.setEvStep(next)
                            }
                        },
                        valueRange = telemetry.minEvStep.toFloat()..telemetry.maxEvStep.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = AuraAmber,
                            activeTrackColor = AuraAmber
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        telemetry.formattedEv(),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Zoom Slider (buka lewat ketuk ulang tombol zoom aktif)
            AnimatedVisibility(visible = showZoomSlider) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassBg)
                        .border(0.5.dp, GlassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ZOOM", color = AuraCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = currentZoom,
                        onValueChange = {
                            currentZoom = it
                            controller.setZoom(it)
                        },
                        valueRange = 1f..telemetry.maxZoom.coerceAtLeast(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = AuraCyan,
                            activeTrackColor = AuraCyan
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        String.format(Locale.US, "%.1fx", currentZoom),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Zoom Quick Rail
            val zoomStops = if (telemetry.isFrontCamera) {
                listOf(1f, 2f, 4f)
            } else {
                listOf(1f, 2f, 3f, 5f, 10f).filter { it <= telemetry.maxZoom + 0.01f }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(GlassBg)
                        .border(0.5.dp, GlassBorder, RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    zoomStops.forEach { stop ->
                        val selected = kotlin.math.abs(currentZoom - stop) < 0.25f
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) AuraCyan else Color.Transparent)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (selected) {
                                        showZoomSlider = !showZoomSlider
                                    } else {
                                        currentZoom = stop
                                        controller.setZoom(stop)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${stop.toInt()}x",
                                color = if (selected) Color.Black else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 1-Tap Profile Switcher (Tahap selanjutnya: aktifkan shader Vivid, Night, Beauty, Cinema)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)
            ) {
                CameraProfile.entries.forEach { profile ->
                    val selected = profile == activeProfile
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (profile == CameraProfile.NATURAL) {
                                activeProfile = profile
                            } else {
                                Toast.makeText(
                                    context,
                                    "Mode ${profile.label} masuk tahap berikutnya — Natural aktif penuh.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    ) {
                        Text(
                            text = profile.label,
                            color = if (selected) AuraCyan else TextMuted,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .size(width = if (selected) 18.dp else 0.dp, height = 2.dp)
                                .background(AuraCyan, RoundedCornerShape(1.dp))
                        )
                    }
                }
            }

            // Shutter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Shortcut
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(GlassBg)
                        .border(1.dp, GlassBorder, CircleShape)
                        .clickable {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    type = "image/*"
                                    data = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                }
                                context.startActivity(intent)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("IMG", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }

                // Adaptive Shutter Button
                val shutterScale by animateFloatAsState(
                    targetValue = if (shutterFlash) 0.9f else 1f,
                    label = "shutterScale"
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .border(3.5.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (outputFormat == OutputFormat.RAW_DNG) AuraAmber else Color.White)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            shutterFlash = true
                            controller.capturePhoto(0)
                        }
                )

                // Switch Front / Back Camera
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(GlassBg)
                        .border(1.dp, GlassBorder, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentZoom = 1f
                            evStep = 0
                            controller.switchCamera()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("↻", color = AuraCyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TopPill(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) activeColor.copy(alpha = 0.18f) else GlassBg)
            .border(0.75.dp, if (active) activeColor else GlassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) activeColor else TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun GridOverlay(mode: GridMode) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.32f)
        val stroke = 1.dp.toPx()
        val f1 = if (mode == GridMode.GOLDEN_RATIO) 0.382f else 1f / 3f
        val f2 = if (mode == GridMode.GOLDEN_RATIO) 0.618f else 2f / 3f

        drawLine(lineColor, Offset(size.width * f1, 0f), Offset(size.width * f1, size.height), stroke)
        drawLine(lineColor, Offset(size.width * f2, 0f), Offset(size.width * f2, size.height), stroke)
        drawLine(lineColor, Offset(0f, size.height * f1), Offset(size.width, size.height * f1), stroke)
        drawLine(lineColor, Offset(0f, size.height * f2), Offset(size.width, size.height * f2), stroke)
    }
}

@Composable
private fun FocusReticle(point: Offset) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            color = AuraCyan,
            radius = 32.dp.toPx(),
            center = point,
            style = Stroke(width = 1.8.dp.toPx())
        )
        drawCircle(
            color = AuraCyan,
            radius = 3.dp.toPx(),
            center = point
        )
    }
}
