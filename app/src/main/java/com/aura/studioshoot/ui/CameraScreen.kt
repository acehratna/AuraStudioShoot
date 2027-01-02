package com.aura.studioshoot.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.studioshoot.beauty.BeautyImageProcessor
import com.aura.studioshoot.camera.Camera2Controller
import com.aura.studioshoot.color.PictureStyleProcessor
import com.aura.studioshoot.color.VividImageProcessor
import com.aura.studioshoot.core.BeautyModeConfig
import com.aura.studioshoot.core.BeautyPreset
import com.aura.studioshoot.core.CameraProfile
import com.aura.studioshoot.core.CameraTelemetry
import com.aura.studioshoot.core.DriveMode
import com.aura.studioshoot.core.FlashMode
import com.aura.studioshoot.core.GridMode
import com.aura.studioshoot.core.IspQualityMode
import com.aura.studioshoot.core.MeteringMode
import com.aura.studioshoot.core.NightModeConfig
import com.aura.studioshoot.core.OutputFormat
import com.aura.studioshoot.core.PictureStyle
import com.aura.studioshoot.core.ProCameraConfig
import com.aura.studioshoot.core.ProHardwareCaps
import com.aura.studioshoot.core.TimerMode
import com.aura.studioshoot.core.VideoModeConfig
import com.aura.studioshoot.core.VideoResolution
import com.aura.studioshoot.core.VividColorConfig
import com.aura.studioshoot.core.VividPreset
import com.aura.studioshoot.core.WhiteBalancePreset
import com.aura.studioshoot.studio.AspectRatioMode
import com.aura.studioshoot.studio.CameraPrefs
import com.aura.studioshoot.studio.DslrUltraConfig
import com.aura.studioshoot.studio.MfnrHdrMode
import com.aura.studioshoot.studio.SavedDslrSettings
import com.aura.studioshoot.studio.StudioEditorScreen
import com.aura.studioshoot.studio.StudioPreset
import com.aura.studioshoot.studio.StudioWorkflowMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2

private val OledBlack = Color(0xFF000000)
private val GlassBg = Color(0xAA101318)
private val GlassBorder = Color(0x26FFFFFF)
private val AuraCyan = Color(0xFF00E5FF)
private val AuraAmber = Color(0xFFFFB300)
private val AuraGreen = Color(0xFF00E676)
private val AuraVivid = Color(0xFFFF5E7E)
private val AuraBeauty = Color(0xFFFF86C8)
private val AuraCinema = Color(0xFFFF3B5C)
private val TextPrimary = Color(0xFFF3F6FA)
private val TextMuted = Color(0xFF9EA7B3)

private val MASTER_DEFAULT_DSLR = DslrUltraConfig(
    enabled = true,
    aspectRatio = AspectRatioMode.RATIO_3_4,
    chromaDenoise = 0.55f,
    localToneBoost = 0.50f,
    microContrast = 0.45f,
    antiHaloSharpen = 0.42f,
    fringeSuppression = 0.48f
)

private val MASTER_DEFAULT_PRO = ProCameraConfig(
    ispMode = IspQualityMode.HQ,
    pictureStyle = PictureStyle.STANDARD,
    showLevel = true,
    showHistogram = false,
    showPeaking = false,
    showZebra = false
)

private val SHUTTER_STOPS_NS = listOf(
    250_000L,       // 1/4000
    500_000L,       // 1/2000
    1_000_000L,     // 1/1000
    2_000_000L,     // 1/500
    4_000_000L,     // 1/250
    8_000_000L,     // 1/125
    16_666_666L,    // 1/60
    33_333_333L,    // 1/30
    66_666_666L,    // 1/15
    125_000_000L,   // 1/8
    250_000_000L,   // 1/4
    500_000_000L,   // 1/2
    1_000_000_000L  // 1s
)

private fun formatShutterNs(ns: Long): String {
    return if (ns >= 1_000_000_000L) {
        String.format(Locale.US, "%.1fs", ns / 1_000_000_000f)
    } else {
        "1/${(1_000_000_000L / ns.coerceAtLeast(1L)).coerceAtLeast(1L)}"
    }
}

@Composable
fun CameraScreen(onOpenProbe: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val initialPrefs = remember(context) { CameraPrefs.load(context) }

    var deviceRotationDeg by remember { mutableIntStateOf(0) }
    var telemetry by remember { mutableStateOf(CameraTelemetry()) }
    var hwCaps by remember { mutableStateOf(ProHardwareCaps()) }
    var proConfig by remember {
        mutableStateOf(
            MASTER_DEFAULT_PRO.copy(
                pictureStyle = initialPrefs.pictureStyle,
                showHistogram = initialPrefs.showHistogram,
                showLevel = initialPrefs.showLevel,
                showPeaking = initialPrefs.showPeaking,
                showZebra = initialPrefs.showZebra
            )
        )
    }
    var dslrConfig by remember { mutableStateOf(initialPrefs.dslrConfig) }
    var mfnrHdrMode by remember { mutableStateOf(initialPrefs.mfnrHdrMode) }
    var shutterSoundEnabled by remember { mutableStateOf(true) }
    var activeProfile by remember { mutableStateOf(CameraProfile.NATURAL) }
    var vividConfig by remember { mutableStateOf(VividColorConfig()) }
    var nightConfig by remember { mutableStateOf(NightModeConfig()) }
    var beautyConfig by remember { mutableStateOf(BeautyModeConfig()) }
    var videoConfig by remember { mutableStateOf(VideoModeConfig()) }
    var videoPreset by remember { mutableStateOf<StudioPreset?>(StudioPreset.CINEMA_TEAL) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var countdownSec by remember { mutableIntStateOf(0) }

    var showProPanel by remember { mutableStateOf(false) }
    var showDslrTune by remember { mutableStateOf(false) }
    var showVividPanel by remember { mutableStateOf(false) }
    var showNightPanel by remember { mutableStateOf(false) }
    var showBeautyPanel by remember { mutableStateOf(false) }
    var showCinemaPanel by remember { mutableStateOf(false) }
    var compareBefore by remember { mutableStateOf(false) }

    var outputFormat by remember { mutableStateOf(OutputFormat.JPEG) }
    var flashMode by remember { mutableStateOf(FlashMode.OFF) }
    var gridMode by remember { mutableStateOf(initialPrefs.gridMode) }
    var showEvSlider by remember { mutableStateOf(false) }
    var showZoomSlider by remember { mutableStateOf(false) }
    var shutterFlash by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var processingMessage by remember { mutableStateOf<String?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var currentZoom by remember { mutableFloatStateOf(1f) }
    var evStep by remember { mutableIntStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    var lastPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var lastPhotoThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    val rootFocusRequester = remember { FocusRequester() }

    var histogramBins by remember { mutableStateOf(FloatArray(32)) }
    var horizonRollDeg by remember { mutableFloatStateOf(0f) }
    var pendingBurstFrames by remember { mutableStateOf<List<ByteArray>?>(null) }
    var workflowMode by remember { mutableStateOf(initialPrefs.workflowMode) }
    var pendingStudioPhoto by remember { mutableStateOf<ByteArray?>(null) }
    var peakingPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var zebraPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }

    val controller = remember(context) {
        Camera2Controller(
            context = context,
            onTelemetry = { t -> telemetry = t },
            onHardwareCaps = { caps -> hwCaps = caps },
            onCaptureSaved = { msg -> statusMessage = msg },
            onProcessingState = { msg -> processingMessage = msg },
            onBurstReady = { frames -> pendingBurstFrames = frames },
            onStudioPhotoReady = { bytes -> pendingStudioPhoto = bytes },
            onRecordingStateChanged = { rec ->
                isRecording = rec
                if (!rec) recordingSeconds = 0
            },
            onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() },
            onLastPhotoUri = { uri -> lastPhotoUri = uri }
        )
    }

    val triggerCapture: () -> Unit = {
        if (processingMessage == null && countdownSec == 0) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val timerSec = if (activeProfile == CameraProfile.NATURAL) proConfig.timerMode.seconds else 0
            if (timerSec > 0) {
                scope.launch {
                    for (s in timerSec downTo 1) {
                        countdownSec = s
                        delay(1000L)
                    }
                    countdownSec = 0
                    shutterFlash = true
                    controller.capturePhoto(deviceRotationDeg)
                }
            } else {
                if (activeProfile != CameraProfile.CINEMA) shutterFlash = true
                controller.capturePhoto(deviceRotationDeg)
            }
        }
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(
        dslrConfig,
        workflowMode,
        mfnrHdrMode,
        proConfig.pictureStyle,
        proConfig.showHistogram,
        proConfig.showLevel,
        proConfig.showPeaking,
        proConfig.showZebra,
        gridMode
    ) {
        CameraPrefs.save(
            context,
            SavedDslrSettings(
                dslrConfig = dslrConfig,
                workflowMode = workflowMode,
                mfnrHdrMode = mfnrHdrMode,
                pictureStyle = proConfig.pictureStyle,
                gridMode = gridMode,
                showHistogram = proConfig.showHistogram,
                showLevel = proConfig.showLevel,
                showPeaking = proConfig.showPeaking,
                showZebra = proConfig.showZebra
            )
        )
    }

    LaunchedEffect(lastPhotoUri) {
        val uri = lastPhotoUri ?: return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 12 }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
        if (decoded != null) {
            lastPhotoThumb = decoded
        }
    }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val angle = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                horizonRollDeg = horizonRollDeg * 0.82f + angle * 0.18f
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (accel != null) {
            sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sensorManager.unregisterListener(listener) }
    }

    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val snapped = when (orientation) {
                    in 45..134 -> 90
                    in 135..224 -> 180
                    in 225..314 -> 270
                    else -> 0
                }
                if (snapped != deviceRotationDeg) {
                    deviceRotationDeg = snapped
                }
            }
        }
        if (listener.canDetectOrientation()) {
            listener.enable()
        }
        onDispose { listener.disable() }
    }

    LaunchedEffect(textureViewRef, activeProfile, proConfig.showHistogram, proConfig.showPeaking, proConfig.showZebra) {
        val w = 48
        val h = 36
        val reuseBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val px = IntArray(w * h)
        while (activeProfile == CameraProfile.NATURAL && (proConfig.showHistogram || proConfig.showPeaking || proConfig.showZebra)) {
            val tv = textureViewRef
            if (tv != null && tv.isAvailable) {
                runCatching {
                    val bmp = tv.getBitmap(reuseBmp)
                    if (bmp != null) {
                        bmp.getPixels(px, 0, w, 0, 0, w, h)
                        if (proConfig.showHistogram) {
                            val bins = FloatArray(32)
                            var maxVal = 1f
                            for (c in px) {
                                val r = (c ushr 16) and 0xFF
                                val g = (c ushr 8) and 0xFF
                                val b = c and 0xFF
                                val luma = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
                                val idx = luma / 8
                                bins[idx] += 1f
                                if (bins[idx] > maxVal) maxVal = bins[idx]
                            }
                            for (i in bins.indices) bins[i] /= maxVal
                            histogramBins = bins
                        }

                        if (proConfig.showPeaking || proConfig.showZebra) {
                            val pList = mutableListOf<Offset>()
                            val zList = mutableListOf<Offset>()
                            for (y in 1 until h - 1) {
                                for (x in 1 until w - 1) {
                                    val c = px[y * w + x]
                                    val luma = ((c ushr 16) and 0xFF) * 0.299f + ((c ushr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f
                                    if (proConfig.showZebra && luma >= 242f) {
                                        zList.add(Offset(x.toFloat() / w, y.toFloat() / h))
                                    }
                                    if (proConfig.showPeaking) {
                                        val rPx = px[y * w + (x + 1)]
                                        val dPx = px[(y + 1) * w + x]
                                        val lr = ((rPx ushr 16) and 0xFF) * 0.299f + ((rPx ushr 8) and 0xFF) * 0.587f + (rPx and 0xFF) * 0.114f
                                        val ld = ((dPx ushr 16) and 0xFF) * 0.299f + ((dPx ushr 8) and 0xFF) * 0.587f + (dPx and 0xFF) * 0.114f
                                        if (abs(luma - lr) + abs(luma - ld) > 48f) {
                                            pList.add(Offset(x.toFloat() / w, y.toFloat() / h))
                                        }
                                    }
                                }
                            }
                            peakingPoints = pList
                            zebraPoints = zList
                        } else {
                            peakingPoints = emptyList()
                            zebraPoints = emptyList()
                        }
                    }
                }
            }
            delay(220L)
        }
        reuseBmp.recycle()
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            delay(1000L)
            recordingSeconds++
        }
    }

    LaunchedEffect(activeProfile, workflowMode, mfnrHdrMode, shutterSoundEnabled, dslrConfig, proConfig, vividConfig, nightConfig, beautyConfig, videoConfig, videoPreset, compareBefore, textureViewRef) {
        controller.setProfile(activeProfile)
        controller.setWorkflowMode(workflowMode)
        controller.setMfnrHdrMode(mfnrHdrMode)
        controller.setShutterSoundEnabled(shutterSoundEnabled)
        controller.setDslrUltraConfig(dslrConfig)
        controller.setProConfig(proConfig)
        controller.setVividConfig(vividConfig)
        controller.setNightConfig(nightConfig)
        controller.setBeautyConfig(beautyConfig)
        controller.setVideoConfig(videoConfig)
        controller.setVideoPreset(videoPreset)
        val view = textureViewRef ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val matrix = when {
                compareBefore -> null
                activeProfile == CameraProfile.NATURAL -> PictureStyleProcessor.buildColorMatrix(proConfig.pictureStyle)
                activeProfile == CameraProfile.VIVID -> VividImageProcessor.buildPreviewColorMatrix(vividConfig)
                activeProfile == CameraProfile.BEAUTY -> BeautyImageProcessor.buildPreviewColorMatrix(beautyConfig)
                else -> null
            }
            view.setRenderEffect(
                matrix?.let { RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(it)) }
            )
        }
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
            delay(2200L)
            statusMessage = null
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    controller.resume()
                    runCatching { rootFocusRequester.requestFocus() }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    controller.pause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.stop() }
    }

    val accentColor = when (activeProfile) {
        CameraProfile.VIVID -> AuraVivid
        CameraProfile.NIGHT -> AuraAmber
        CameraProfile.BEAUTY -> AuraBeauty
        CameraProfile.CINEMA -> AuraCinema
        else -> AuraCyan
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                if ((code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) &&
                    event.type == KeyEventType.KeyDown &&
                    event.nativeKeyEvent.repeatCount == 0
                ) {
                    triggerCapture()
                    true
                } else {
                    false
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(OledBlack)
                .systemBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. TOP MICRO-BAR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activeProfile == CameraProfile.CINEMA) {
                    TopPill(
                        label = "${videoConfig.resolution.label} ${videoConfig.fps}F",
                        active = showCinemaPanel,
                        activeColor = AuraCinema
                    ) {
                        if (!isRecording) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showCinemaPanel = !showCinemaPanel
                            showEvSlider = false
                            showZoomSlider = false
                        }
                    }
                } else {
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
                }

                TopPill(
                    label = "FL:${flashMode.shortLabel}",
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
                    activeColor = accentColor
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    gridMode = when (gridMode) {
                        GridMode.NONE -> GridMode.RULE_OF_THIRDS
                        GridMode.RULE_OF_THIRDS -> GridMode.GOLDEN_RATIO
                        GridMode.GOLDEN_RATIO -> GridMode.NONE
                    }
                }

                if (activeProfile == CameraProfile.NATURAL) {
                    TopPill(
                        label = workflowMode.label,
                        active = workflowMode == StudioWorkflowMode.STUDIO,
                        activeColor = AuraGreen
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        workflowMode = if (workflowMode == StudioWorkflowMode.AUTO) {
                            StudioWorkflowMode.STUDIO
                        } else {
                            StudioWorkflowMode.AUTO
                        }
                    }

                    val hasManual = !proConfig.isoAuto || !proConfig.shutterAuto || !proConfig.focusAuto ||
                        proConfig.wbPreset != WhiteBalancePreset.AUTO || proConfig.aeAfLocked ||
                        proConfig.pictureStyle != PictureStyle.STANDARD ||
                        proConfig.driveMode != DriveMode.SINGLE ||
                        mfnrHdrMode != MfnrHdrMode.OFF ||
                        dslrConfig.aspectRatio != AspectRatioMode.RATIO_3_4
                    TopPill(
                        label = if (proConfig.aeAfLocked) "LOCK" else "DSLR",
                        active = showProPanel || hasManual,
                        activeColor = if (proConfig.aeAfLocked) AuraAmber else AuraCyan
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showProPanel = !showProPanel
                        showEvSlider = false
                        showZoomSlider = false
                    }
                }

                if (activeProfile == CameraProfile.VIVID) {
                    TopPill(
                        label = if (compareBefore) "ORIG" else "COLOR",
                        active = showVividPanel || !compareBefore,
                        activeColor = AuraVivid
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showVividPanel = !showVividPanel
                        showEvSlider = false
                        showZoomSlider = false
                    }
                }

                if (activeProfile == CameraProfile.NIGHT) {
                    TopPill(
                        label = "${nightConfig.frameCount}F",
                        active = showNightPanel,
                        activeColor = AuraAmber
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showNightPanel = !showNightPanel
                        showEvSlider = false
                        showZoomSlider = false
                    }
                }

                if (activeProfile == CameraProfile.BEAUTY) {
                    TopPill(
                        label = beautyConfig.preset.label,
                        active = showBeautyPanel || !compareBefore,
                        activeColor = AuraBeauty
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showBeautyPanel = !showBeautyPanel
                        showEvSlider = false
                        showZoomSlider = false
                    }
                }

                TopPill(
                    label = "EV${telemetry.formattedEv()}",
                    active = showEvSlider || evStep != 0,
                    activeColor = AuraAmber
                ) {
                    showEvSlider = !showEvSlider
                    if (showEvSlider) {
                        showProPanel = false
                        showVividPanel = false
                        showNightPanel = false
                        showBeautyPanel = false
                        showCinemaPanel = false
                    }
                }

                TopPill(
                    label = "PROBE",
                    active = false,
                    activeColor = AuraCyan,
                    onClick = { if (!isRecording) onOpenProbe() }
                )
            }

            // 2. VIEWFINDER (4:3 + Exact Aspect Ratio Mask)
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
                            textureViewRef = tv
                            controller.start(tv)
                        }
                    }
                )

                if (activeProfile == CameraProfile.NATURAL &&
                    dslrConfig.aspectRatio != AspectRatioMode.RATIO_3_4
                ) {
                    AspectRatioMaskOverlay(dslrConfig.aspectRatio)
                }

                if (gridMode != GridMode.NONE) {
                    GridOverlay(gridMode)
                }

                if (activeProfile == CameraProfile.NATURAL && (proConfig.showPeaking || proConfig.showZebra)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (proConfig.showZebra) {
                            zebraPoints.forEach { pt ->
                                drawRect(
                                    color = Color(0x88FFEB3B),
                                    topLeft = Offset(pt.x * size.width, pt.y * size.height),
                                    size = Size(size.width / 44f, 3.dp.toPx())
                                )
                            }
                        }
                        if (proConfig.showPeaking) {
                            peakingPoints.forEach { pt ->
                                drawCircle(
                                    color = Color(0xCCFF1744),
                                    radius = 2.2.dp.toPx(),
                                    center = Offset(pt.x * size.width, pt.y * size.height)
                                )
                            }
                        }
                    }
                }

                if (activeProfile == CameraProfile.NATURAL && proConfig.showLevel) {
                    HorizonLevelOverlay(horizonRollDeg)
                }

                if (activeProfile == CameraProfile.NATURAL && proConfig.meteringMode != MeteringMode.MATRIX) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = if (proConfig.meteringMode == MeteringMode.SPOT) 18.dp.toPx() else 52.dp.toPx()
                        drawCircle(
                            color = AuraAmber.copy(alpha = 0.6f),
                            radius = r,
                            center = Offset(size.width / 2f, size.height / 2f),
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }
                }

                focusPoint?.let { pt ->
                    FocusReticle(pt, if (proConfig.aeAfLocked) AuraAmber else accentColor)
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = shutterFlash && activeProfile != CameraProfile.CINEMA,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.55f))
                    )
                }

                if (countdownSec > 0) {
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        Text(
                            text = "$countdownSec",
                            color = AuraAmber,
                            fontSize = 84.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // Floating Telemetry / REC Pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isRecording) AuraCinema.copy(alpha = 0.88f) else GlassBg)
                        .border(0.5.dp, if (isRecording) AuraCinema else GlassBorder, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    if (isRecording) {
                        val mins = recordingSeconds / 60
                        val secs = recordingSeconds % 60
                        Text(
                            text = String.format(Locale.US, "● REC %02d:%02d • %s %dM", mins, secs, videoConfig.resolution.label, videoConfig.bitrateMbps),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        val apertureText = if (telemetry.aperture > 0f) {
                            String.format(Locale.US, "f/%.2f", telemetry.aperture)
                        } else "f/--"
                        val badge = when (activeProfile) {
                            CameraProfile.NATURAL -> {
                                val tags = buildList {
                                    add(workflowMode.label)
                                    if (mfnrHdrMode != MfnrHdrMode.OFF) add(mfnrHdrMode.label)
                                    if (dslrConfig.enabled) add("ULTRA")
                                    add(dslrConfig.aspectRatio.label)
                                    if (!shutterSoundEnabled) add("MUTE")
                                    if (proConfig.aeAfLocked) add("AE-L")
                                    if (!proConfig.focusAuto) add("MF")
                                    if (proConfig.driveMode != DriveMode.SINGLE) add(proConfig.driveMode.label)
                                    if (proConfig.wbPreset != WhiteBalancePreset.AUTO) add(proConfig.wbPreset.label)
                                    if (proConfig.meteringMode != MeteringMode.MATRIX) add(proConfig.meteringMode.label)
                                    if (proConfig.pictureStyle != PictureStyle.STANDARD) add(proConfig.pictureStyle.label)
                                    if (proConfig.timerMode != TimerMode.OFF) add(proConfig.timerMode.label)
                                }
                                if (tags.isEmpty()) "" else " • ${tags.joinToString(" ")}"
                            }
                            CameraProfile.VIVID -> if (compareBefore) " • ORIG" else " • ${vividConfig.preset.label}"
                            CameraProfile.NIGHT -> " • NIGHT ${nightConfig.frameCount}F"
                            CameraProfile.BEAUTY -> if (compareBefore) " • ORIG" else " • ${beautyConfig.preset.label}"
                            CameraProfile.CINEMA -> " • ${videoConfig.resolution.label}@${videoConfig.fps} ${videoPreset?.label ?: "RAW"}"
                        }
                        Text(
                            text = "ISO ${if (telemetry.iso > 0) telemetry.iso else "--"} • ${telemetry.formattedShutter()} • $apertureText • ${String.format(Locale.US, "%.1fx", currentZoom)}$badge",
                            color = TextPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                if (activeProfile == CameraProfile.NATURAL && proConfig.showHistogram) {
                    HistogramOverlay(
                        bins = histogramBins,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 10.dp)
                    )
                }

                processingMessage?.let { pMsg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xDD1A1400))
                            .border(1.dp, AuraAmber, RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = pMsg,
                            color = AuraAmber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (activeProfile == CameraProfile.VIVID || activeProfile == CameraProfile.BEAUTY) {
                    val labelText = if (compareBefore) {
                        "BEFORE"
                    } else if (activeProfile == CameraProfile.VIVID) {
                        "VIVID ON"
                    } else {
                        "BEAUTY ON"
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (compareBefore) AuraAmber.copy(alpha = 0.85f) else GlassBg)
                            .border(0.75.dp, if (compareBefore) AuraAmber else accentColor, RoundedCornerShape(50))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                compareBefore = !compareBefore
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = labelText,
                            color = if (compareBefore) Color.Black else accentColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                statusMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xCC002B33))
                            .border(0.75.dp, accentColor, RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = msg,
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 3. BOTTOM CONTROL DECK
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // PRO DSLR Engine Panel (NATURAL)
                androidx.compose.animation.AnimatedVisibility(visible = activeProfile == CameraProfile.NATURAL && showProPanel) {
                    val safeShutterStops = remember(hwCaps) {
                        SHUTTER_STOPS_NS.filter { it in hwCaps.minShutterNs..hwCaps.maxShutterNs }
                            .ifEmpty { listOf(16_666_666L) }
                    }
                    val shutterIdx = safeShutterStops.indexOfFirst { it >= proConfig.shutterNs }
                        .let { if (it < 0) safeShutterStops.lastIndex else it }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GlassBg)
                            .border(0.5.dp, AuraCyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Baris 1: ISP + LOCK + HIST + LVL + SND/MUTE + RESET DEFAULT
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IspQualityMode.entries.forEach { mode ->
                                    StudioChip(mode.label, proConfig.ispMode == mode, AuraCyan) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        proConfig = proConfig.copy(ispMode = mode)
                                    }
                                }
                                StudioChip(if (proConfig.aeAfLocked) "LCK" else "LOCK", proConfig.aeAfLocked, AuraAmber) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    proConfig = proConfig.copy(aeAfLocked = !proConfig.aeAfLocked)
                                }
                                StudioChip("HIST", proConfig.showHistogram, AuraCyan) {
                                    proConfig = proConfig.copy(showHistogram = !proConfig.showHistogram)
                                }
                                StudioChip("LVL", proConfig.showLevel, AuraGreen) {
                                    proConfig = proConfig.copy(showLevel = !proConfig.showLevel)
                                }
                                StudioChip(
                                    label = if (shutterSoundEnabled) "SND" else "MUTE",
                                    selected = shutterSoundEnabled,
                                    color = AuraAmber
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    shutterSoundEnabled = !shutterSoundEnabled
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "RESET",
                                color = AuraAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    proConfig = MASTER_DEFAULT_PRO
                                    dslrConfig = MASTER_DEFAULT_DSLR
                                    mfnrHdrMode = MfnrHdrMode.MFNR
                                    workflowMode = StudioWorkflowMode.AUTO
                                    gridMode = GridMode.RULE_OF_THIRDS
                                    outputFormat = OutputFormat.JPEG
                                    flashMode = FlashMode.OFF
                                    evStep = 0
                                    currentZoom = 1f
                                    shutterSoundEnabled = true
                                    showDslrTune = false
                                    controller.setOutputFormat(OutputFormat.JPEG)
                                    controller.setFlashMode(FlashMode.OFF)
                                    controller.setEvStep(0)
                                    controller.setZoom(1f)
                                    statusMessage = "Setelan dikembalikan ke Master Default"
                                }
                            )
                        }

                        // Baris 3-Frame Fusion (OFF / MFNR / HDR) + Bingkai + ULTRA + TUNE
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("3F", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            MfnrHdrMode.entries.forEach { m ->
                                StudioChip(
                                    label = m.label,
                                    selected = mfnrHdrMode == m,
                                    color = if (m == MfnrHdrMode.HDR) AuraAmber else AuraCyan
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    mfnrHdrMode = m
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("FRM", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            AspectRatioMode.entries.forEach { mode ->
                                StudioChip(mode.label, dslrConfig.aspectRatio == mode, AuraGreen) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dslrConfig = dslrConfig.copy(aspectRatio = mode)
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            StudioChip("ULTRA", dslrConfig.enabled, AuraCyan) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dslrConfig = dslrConfig.copy(enabled = !dslrConfig.enabled)
                            }
                            StudioChip("TUNE", showDslrTune, AuraAmber) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showDslrTune = !showDslrTune
                            }
                        }

                        // 5 Slider Tuning Manual DslrUltraConfig
                        androidx.compose.animation.AnimatedVisibility(visible = showDslrTune && dslrConfig.enabled) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x55000000))
                                    .border(0.5.dp, AuraCyan.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                StudioMiniSlider("DENOISE", dslrConfig.chromaDenoise, AuraCyan) {
                                    dslrConfig = dslrConfig.copy(chromaDenoise = it)
                                }
                                StudioMiniSlider("DR BOOST", dslrConfig.localToneBoost, AuraAmber) {
                                    dslrConfig = dslrConfig.copy(localToneBoost = it)
                                }
                                StudioMiniSlider("MICRO-C", dslrConfig.microContrast, AuraGreen) {
                                    dslrConfig = dslrConfig.copy(microContrast = it)
                                }
                                StudioMiniSlider("SHARPEN", dslrConfig.antiHaloSharpen, Color.White) {
                                    dslrConfig = dslrConfig.copy(antiHaloSharpen = it)
                                }
                                StudioMiniSlider("FRINGE", dslrConfig.fringeSuppression, AuraVivid) {
                                    dslrConfig = dslrConfig.copy(fringeSuppression = it)
                                }
                            }
                        }

                        // ISO Row
                        Row(
                            modifier = Modifier.fillMaxWidth().height(25.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (proConfig.isoAuto) "ISO A" else "ISO",
                                color = if (proConfig.isoAuto) TextMuted else AuraCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(44.dp).clickable {
                                    proConfig = proConfig.copy(isoAuto = !proConfig.isoAuto)
                                }
                            )
                            Slider(
                                value = proConfig.isoValue.coerceIn(hwCaps.minIso, hwCaps.maxIso).toFloat(),
                                onValueChange = {
                                    proConfig = proConfig.copy(isoAuto = false, isoValue = (it.toInt() / 10) * 10)
                                },
                                valueRange = hwCaps.minIso.toFloat()..hwCaps.maxIso.toFloat(),
                                colors = SliderDefaults.colors(thumbColor = AuraCyan, activeTrackColor = AuraCyan, inactiveTrackColor = Color(0x33FFFFFF)),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (proConfig.isoAuto) "AUTO" else "${proConfig.isoValue}",
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(38.dp)
                            )
                        }

                        // Shutter Row
                        Row(
                            modifier = Modifier.fillMaxWidth().height(25.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (proConfig.shutterAuto) "S AUTO" else "S",
                                color = if (proConfig.shutterAuto) TextMuted else AuraCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(44.dp).clickable {
                                    proConfig = proConfig.copy(shutterAuto = !proConfig.shutterAuto)
                                }
                            )
                            Slider(
                                value = shutterIdx.toFloat(),
                                onValueChange = {
                                    val next = safeShutterStops[it.toInt().coerceIn(0, safeShutterStops.lastIndex)]
                                    proConfig = proConfig.copy(shutterAuto = false, shutterNs = next)
                                },
                                valueRange = 0f..safeShutterStops.lastIndex.coerceAtLeast(1).toFloat(),
                                colors = SliderDefaults.colors(thumbColor = AuraCyan, activeTrackColor = AuraCyan, inactiveTrackColor = Color(0x33FFFFFF)),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (proConfig.shutterAuto) "AUTO" else formatShutterNs(proConfig.shutterNs),
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(42.dp)
                            )
                        }

                        // Manual Focus Row
                        if (hwCaps.supportsManualFocus) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(25.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (proConfig.focusAuto) "AF" else "MF",
                                    color = if (proConfig.focusAuto) TextMuted else AuraAmber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(44.dp).clickable {
                                        proConfig = proConfig.copy(focusAuto = !proConfig.focusAuto)
                                    }
                                )
                                Slider(
                                    value = proConfig.focusDistance.coerceIn(0f, hwCaps.maxFocusDistance),
                                    onValueChange = {
                                        proConfig = proConfig.copy(focusAuto = false, focusDistance = it)
                                    },
                                    valueRange = 0f..hwCaps.maxFocusDistance.coerceAtLeast(0.1f),
                                    colors = SliderDefaults.colors(thumbColor = AuraAmber, activeTrackColor = AuraAmber, inactiveTrackColor = Color(0x33FFFFFF)),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (proConfig.focusAuto) "AUTO" else String.format(Locale.US, "%.1f", proConfig.focusDistance),
                                    color = TextPrimary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(38.dp)
                                )
                            }
                        }

                        // White Balance Presets
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("WB", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            WhiteBalancePreset.entries.forEach { preset ->
                                StudioChip(preset.label, proConfig.wbPreset == preset, AuraCyan) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    proConfig = proConfig.copy(wbPreset = preset)
                                }
                            }
                        }

                        // Metering + Timer
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("MTR", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            MeteringMode.entries.forEach { m ->
                                StudioChip(m.label, proConfig.meteringMode == m, AuraAmber) {
                                    proConfig = proConfig.copy(meteringMode = m)
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("TMR", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            TimerMode.entries.forEach { t ->
                                StudioChip(t.label, proConfig.timerMode == t, AuraGreen) {
                                    proConfig = proConfig.copy(timerMode = t)
                                }
                            }
                        }

                        // Drive Mode + Focus Peaking + Zebra
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("DRV", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            DriveMode.entries.forEach { d ->
                                StudioChip(d.label, proConfig.driveMode == d, AuraCyan) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    proConfig = proConfig.copy(driveMode = d)
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            StudioChip("PEAK", proConfig.showPeaking, Color(0xFFFF1744)) {
                                proConfig = proConfig.copy(showPeaking = !proConfig.showPeaking)
                            }
                            StudioChip("ZEB", proConfig.showZebra, Color(0xFFFFEB3B)) {
                                proConfig = proConfig.copy(showZebra = !proConfig.showZebra)
                            }
                        }

                        // Picture Style DSLR
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("STY", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            PictureStyle.entries.forEach { s ->
                                StudioChip(s.label, proConfig.pictureStyle == s, AuraVivid) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    proConfig = proConfig.copy(pictureStyle = s)
                                }
                            }
                        }
                    }
                }

                // Vivid Studio Panel
                androidx.compose.animation.AnimatedVisibility(visible = activeProfile == CameraProfile.VIVID && showVividPanel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GlassBg)
                            .border(0.5.dp, AuraVivid.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                VividPreset.entries.forEach { preset ->
                                    StudioChip(preset.label, vividConfig.preset == preset, AuraVivid) {
                                        vividConfig = VividColorConfig.fromPreset(preset)
                                        compareBefore = false
                                    }
                                }
                            }
                            Text("RESET", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                                vividConfig = VividColorConfig.fromPreset(VividPreset.HASLI)
                                compareBefore = false
                            })
                        }
                        StudioMiniSlider("INTENSITY", vividConfig.intensity, AuraVivid) { vividConfig = vividConfig.copy(intensity = it) }
                        StudioMiniSlider("BLUE", vividConfig.blueBoost, Color(0xFF4FC3F7)) { vividConfig = vividConfig.copy(blueBoost = it) }
                        StudioMiniSlider("RED", vividConfig.redBoost, Color(0xFFFF5252)) { vividConfig = vividConfig.copy(redBoost = it) }
                        StudioMiniSlider("GREEN", vividConfig.greenBoost, Color(0xFF69F0AE)) { vividConfig = vividConfig.copy(greenBoost = it) }
                        StudioMiniSlider("HDR LIFT", vividConfig.hdrLift, AuraAmber) { vividConfig = vividConfig.copy(hdrLift = it) }
                        StudioMiniSlider("CONTRAST", vividConfig.contrast, Color.White) { vividConfig = vividConfig.copy(contrast = it) }
                    }
                }

                // Night Studio Panel
                androidx.compose.animation.AnimatedVisibility(visible = activeProfile == CameraProfile.NIGHT && showNightPanel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GlassBg)
                            .border(0.5.dp, AuraAmber.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("NIGHT STACKING", color = AuraAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(4, 6, 8).forEach { count ->
                                    StudioChip("${count}F", nightConfig.frameCount == count, AuraAmber) {
                                        nightConfig = nightConfig.copy(frameCount = count)
                                    }
                                }
                            }
                        }
                        StudioMiniSlider("LIGHT", nightConfig.lightBoost, AuraAmber) { nightConfig = nightConfig.copy(lightBoost = it) }
                        StudioMiniSlider("SHARPEN", nightConfig.sharpen, Color.White) { nightConfig = nightConfig.copy(sharpen = it) }
                    }
                }

                // Beauty Studio Panel
                androidx.compose.animation.AnimatedVisibility(visible = activeProfile == CameraProfile.BEAUTY && showBeautyPanel) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GlassBg)
                            .border(0.5.dp, AuraBeauty.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                BeautyPreset.entries.forEach { preset ->
                                    StudioChip(preset.label, beautyConfig.preset == preset, AuraBeauty) {
                                        beautyConfig = BeautyModeConfig.fromPreset(preset)
                                        compareBefore = false
                                    }
                                }
                            }
                            Text("RESET", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                                beautyConfig = BeautyModeConfig.fromPreset(BeautyPreset.GLOW)
                                compareBefore = false
                            })
                        }
                        StudioMiniSlider("SMOOTH", beautyConfig.smooth, AuraBeauty) { beautyConfig = beautyConfig.copy(smooth = it) }
                        StudioMiniSlider("BRIGHT", beautyConfig.brighten, Color.White) { beautyConfig = beautyConfig.copy(brighten = it) }
                        StudioMiniSlider("ROSY", beautyConfig.rosy, Color(0xFFFF7A90)) { beautyConfig = beautyConfig.copy(rosy = it) }
                        StudioMiniSlider("CLARITY", beautyConfig.clarity, AuraCyan) { beautyConfig = beautyConfig.copy(clarity = it) }
                    }
                }

                // Cinema Video Studio Panel
                androidx.compose.animation.AnimatedVisibility(visible = activeProfile == CameraProfile.CINEMA && showCinemaPanel && !isRecording) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(GlassBg)
                            .border(0.5.dp, AuraCinema.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("RES", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                VideoResolution.entries.forEach { res ->
                                    StudioChip(res.label, videoConfig.resolution == res, AuraCinema) {
                                        videoConfig = videoConfig.copy(resolution = res)
                                    }
                                }
                            }
                            Text("FPS", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(24, 30).forEach { fps ->
                                    StudioChip("$fps", videoConfig.fps == fps, AuraCinema) {
                                        videoConfig = videoConfig.copy(fps = fps)
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("BITRATE", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(12, 25, 50).forEach { mb ->
                                    StudioChip("${mb}M", videoConfig.bitrateMbps == mb, AuraCinema) {
                                        videoConfig = videoConfig.copy(bitrateMbps = mb)
                                    }
                                }
                            }
                            StudioChip(
                                label = if (videoConfig.stabilization) "OIS+EIS" else "NO STAB",
                                selected = videoConfig.stabilization,
                                color = AuraCyan
                            ) {
                                videoConfig = videoConfig.copy(stabilization = !videoConfig.stabilization)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("GRADE", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            StudioChip("OFF", videoPreset == null, TextMuted) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                videoPreset = null
                            }
                            listOf(
                                StudioPreset.CINEMA_TEAL,
                                StudioPreset.SONY_ALPHA,
                                StudioPreset.LEICA_M,
                                StudioPreset.FILM_KODAK,
                                StudioPreset.NOIR_MONO
                            ).forEach { preset ->
                                StudioChip(preset.label, videoPreset == preset, AuraCinema) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    videoPreset = preset
                                }
                            }
                        }
                    }
                }

                // EV Slider
                androidx.compose.animation.AnimatedVisibility(visible = showEvSlider) {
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
                            colors = SliderDefaults.colors(thumbColor = AuraAmber, activeTrackColor = AuraAmber),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(telemetry.formattedEv(), color = TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }

                // Zoom Slider
                androidx.compose.animation.AnimatedVisibility(visible = showZoomSlider) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(GlassBg)
                            .border(0.5.dp, GlassBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ZOOM", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = currentZoom,
                            onValueChange = {
                                currentZoom = it
                                controller.setZoom(it)
                            },
                            valueRange = 1f..telemetry.maxZoom.coerceAtLeast(1f),
                            colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(String.format(Locale.US, "%.1fx", currentZoom), color = TextPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }

                // Zoom Quick Rail
                val zoomStops = if (telemetry.isFrontCamera) listOf(1f, 2f, 4f)
                else listOf(1f, 2f, 3f, 5f, 10f).filter { it <= telemetry.maxZoom + 0.01f }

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
                            val selected = abs(currentZoom - stop) < 0.25f
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) accentColor else Color.Transparent)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (selected) showZoomSlider = !showZoomSlider
                                        else {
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

                // 1-Tap Profile Switcher
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)
                ) {
                    CameraProfile.entries.forEach { profile ->
                        val selected = profile == activeProfile
                        val color = when (profile) {
                            CameraProfile.VIVID -> AuraVivid
                            CameraProfile.NIGHT -> AuraAmber
                            CameraProfile.BEAUTY -> AuraBeauty
                            CameraProfile.CINEMA -> AuraCinema
                            else -> AuraCyan
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable(enabled = !isRecording && countdownSec == 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (profile) {
                                    CameraProfile.NATURAL -> {
                                        if (activeProfile == CameraProfile.NATURAL) showProPanel = !showProPanel
                                        else {
                                            activeProfile = profile
                                            showVividPanel = false; showNightPanel = false
                                            showBeautyPanel = false; showCinemaPanel = false
                                            compareBefore = false
                                        }
                                    }
                                    CameraProfile.VIVID -> {
                                        if (activeProfile == CameraProfile.VIVID) showVividPanel = !showVividPanel
                                        else {
                                            activeProfile = profile; compareBefore = false
                                            showProPanel = false; showVividPanel = true
                                            showNightPanel = false; showBeautyPanel = false; showCinemaPanel = false
                                        }
                                    }
                                    CameraProfile.NIGHT -> {
                                        if (activeProfile == CameraProfile.NIGHT) showNightPanel = !showNightPanel
                                        else {
                                            activeProfile = profile; compareBefore = false
                                            showProPanel = false; showNightPanel = true
                                            showVividPanel = false; showBeautyPanel = false; showCinemaPanel = false
                                        }
                                    }
                                    CameraProfile.BEAUTY -> {
                                        if (activeProfile == CameraProfile.BEAUTY) showBeautyPanel = !showBeautyPanel
                                        else {
                                            activeProfile = profile; compareBefore = false
                                            showProPanel = false; showBeautyPanel = true
                                            showVividPanel = false; showNightPanel = false; showCinemaPanel = false
                                        }
                                    }
                                    CameraProfile.CINEMA -> {
                                        if (activeProfile == CameraProfile.CINEMA) showCinemaPanel = !showCinemaPanel
                                        else {
                                            activeProfile = profile; compareBefore = false
                                            showProPanel = false; showCinemaPanel = true
                                            showVividPanel = false; showNightPanel = false; showBeautyPanel = false
                                        }
                                    }
                                }
                            }
                        ) {
                            Text(
                                text = profile.label,
                                color = if (selected) color else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = 0.8.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(width = if (selected) 18.dp else 0.dp, height = 2.dp)
                                    .background(color, RoundedCornerShape(1.dp))
                            )
                        }
                    }
                }

                // Shutter / Record Row
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                            .border(
                                1.dp,
                                if (lastPhotoThumb != null && activeProfile != CameraProfile.CINEMA) accentColor else GlassBorder,
                                CircleShape
                            )
                            .clickable(enabled = !isRecording && countdownSec == 0) {
                                runCatching {
                                    val targetUri = if (activeProfile != CameraProfile.CINEMA && lastPhotoUri != null) {
                                        lastPhotoUri
                                    } else null
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        if (targetUri != null) {
                                            setDataAndType(targetUri, "image/*")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        } else {
                                            type = if (activeProfile == CameraProfile.CINEMA) "video/*" else "image/*"
                                            data = if (activeProfile == CameraProfile.CINEMA) {
                                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                            } else {
                                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                                            }
                                        }
                                    }
                                    context.startActivity(intent)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val thumb = lastPhotoThumb
                        if (thumb != null && activeProfile != CameraProfile.CINEMA) {
                            Image(
                                bitmap = thumb,
                                contentDescription = "Foto Terakhir",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = if (activeProfile == CameraProfile.CINEMA) "VID" else "IMG",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    val shutterScale by animateFloatAsState(
                        targetValue = if (shutterFlash && activeProfile != CameraProfile.CINEMA) 0.9f else 1f,
                        label = "shutterScale"
                    )
                    val innerColor = when {
                        activeProfile == CameraProfile.CINEMA -> AuraCinema
                        outputFormat == OutputFormat.RAW_DNG -> AuraAmber
                        activeProfile == CameraProfile.VIVID -> AuraVivid
                        activeProfile == CameraProfile.NIGHT -> AuraAmber
                        activeProfile == CameraProfile.BEAUTY -> AuraBeauty
                        activeProfile == CameraProfile.NATURAL && mfnrHdrMode == MfnrHdrMode.HDR -> AuraAmber
                        else -> Color.White
                    }
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .scale(shutterScale)
                            .clip(CircleShape)
                            .border(3.5.dp, Color.White, CircleShape)
                            .clickable(enabled = processingMessage == null && countdownSec == 0) {
                                triggerCapture()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRecording) {
                            Box(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(AuraCinema))
                        } else {
                            Box(modifier = Modifier.size(60.dp).clip(CircleShape).background(innerColor))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(GlassBg)
                            .border(1.dp, GlassBorder, CircleShape)
                            .clickable(enabled = !isRecording && countdownSec == 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentZoom = 1f
                                evStep = 0
                                controller.switchCamera()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("↻", color = accentColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        pendingBurstFrames?.let { frames ->
            BurstPickerOverlay(
                frames = frames,
                onSaveSelected = { chosen ->
                    controller.saveSelectedBurstFrames(chosen)
                    pendingBurstFrames = null
                },
                onDiscard = {
                    pendingBurstFrames = null
                }
            )
        }

        pendingStudioPhoto?.let { rawBytes ->
            StudioEditorScreen(
                rawJpegBytes = rawBytes,
                initialPreset = controller.mapStyleToStudioPreset(proConfig.pictureStyle),
                onSave = { recipe ->
                    controller.exportMasteredPhoto(rawBytes, recipe)
                    pendingStudioPhoto = null
                },
                onDiscard = {
                    pendingStudioPhoto = null
                }
            )
        }
    }
}

@Composable
private fun AspectRatioMaskOverlay(mode: AspectRatioMode) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val targetRatio = mode.portraitAspectRatio
        val viewRatio = size.width / size.height
        val maskColor = Color(0xBB000000)
        val lineColor = AuraCyan.copy(alpha = 0.45f)
        val stroke = 1.dp.toPx()

        if (targetRatio > viewRatio) {
            val activeH = size.width / targetRatio
            val barH = ((size.height - activeH) / 2f).coerceAtLeast(0f)
            drawRect(maskColor, Offset.Zero, Size(size.width, barH))
            drawRect(maskColor, Offset(0f, size.height - barH), Size(size.width, barH))
            drawLine(lineColor, Offset(0f, barH), Offset(size.width, barH), stroke)
            drawLine(lineColor, Offset(0f, size.height - barH), Offset(size.width, size.height - barH), stroke)
        } else {
            val activeW = size.height * targetRatio
            val barW = ((size.width - activeW) / 2f).coerceAtLeast(0f)
            drawRect(maskColor, Offset.Zero, Size(barW, size.height))
            drawRect(maskColor, Offset(size.width - barW, 0f), Size(barW, size.height))
            drawLine(lineColor, Offset(barW, 0f), Offset(barW, size.height), stroke)
            drawLine(lineColor, Offset(size.width - barW, 0f), Offset(size.width - barW, size.height), stroke)
        }
    }
}

@Composable
private fun HistogramOverlay(bins: FloatArray, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = 88.dp, height = 42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x99000000))
            .border(0.6.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp))
            .padding(4.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val barW = size.width / bins.size.toFloat()
            bins.forEachIndexed { idx, v ->
                val h = (v * size.height).coerceAtLeast(1f)
                val barColor = when {
                    idx == 0 && v > 0.35f -> Color(0xFF4FC3F7)
                    idx == bins.lastIndex && v > 0.35f -> Color(0xFFFF5252)
                    else -> Color(0xCCFFFFFF)
                }
                drawRect(
                    color = barColor,
                    topLeft = Offset(idx * barW, size.height - h),
                    size = Size(barW - 0.5f, h)
                )
            }
        }
    }
}

@Composable
private fun HorizonLevelOverlay(rollDeg: Float) {
    val isLevel = abs(rollDeg) < 1.5f
    val color = if (isLevel) AuraGreen else Color.White.copy(alpha = 0.55f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val half = 48.dp.toPx()
        drawLine(Color.White.copy(alpha = 0.35f), Offset(cx - half - 22.dp.toPx(), cy), Offset(cx - half - 6.dp.toPx(), cy), 1.4.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.35f), Offset(cx + half + 6.dp.toPx(), cy), Offset(cx + half + 22.dp.toPx(), cy), 1.4.dp.toPx())
        rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
            drawLine(color, Offset(cx - half, cy), Offset(cx + half, cy), if (isLevel) 2.2.dp.toPx() else 1.4.dp.toPx())
        }
    }
}

@Composable
private fun StudioChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) color else Color.Transparent)
            .border(0.6.dp, if (selected) color else GlassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = label, color = if (selected) Color.Black else TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StudioMiniSlider(label: String, value: Float, color: Color, onChange: (Float) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(62.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = Color(0x33FFFFFF)),
            modifier = Modifier.weight(1f)
        )
        Text(text = "${(value * 100).toInt()}", color = TextPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(26.dp))
    }
}

@Composable
private fun TopPill(label: String, active: Boolean, activeColor: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) activeColor.copy(alpha = 0.18f) else GlassBg)
            .border(0.75.dp, if (active) activeColor else GlassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = if (active) activeColor else TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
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
private fun FocusReticle(point: Offset, color: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(color = color, radius = 32.dp.toPx(), center = point, style = Stroke(width = 1.8.dp.toPx()))
        drawCircle(color = color, radius = 3.dp.toPx(), center = point)
    }
}
