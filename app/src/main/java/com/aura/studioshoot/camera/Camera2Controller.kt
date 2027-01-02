package com.aura.studioshoot.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView
import com.aura.studioshoot.audio.ShutterSoundEngine
import com.aura.studioshoot.beauty.BeautyImageProcessor
import com.aura.studioshoot.color.VividImageProcessor
import com.aura.studioshoot.core.BeautyModeConfig
import com.aura.studioshoot.core.CameraProfile
import com.aura.studioshoot.core.CameraTelemetry
import com.aura.studioshoot.core.DriveMode
import com.aura.studioshoot.core.FlashMode
import com.aura.studioshoot.core.IspQualityMode
import com.aura.studioshoot.core.MeteringMode
import com.aura.studioshoot.core.NightModeConfig
import com.aura.studioshoot.core.OutputFormat
import com.aura.studioshoot.core.PictureStyle
import com.aura.studioshoot.core.ProCameraConfig
import com.aura.studioshoot.core.ProHardwareCaps
import com.aura.studioshoot.core.VideoModeConfig
import com.aura.studioshoot.core.VividColorConfig
import com.aura.studioshoot.core.WhiteBalancePreset
import com.aura.studioshoot.night.NightStackProcessor
import com.aura.studioshoot.studio.AuraDslrEngine
import com.aura.studioshoot.studio.AuraVideoEngine
import com.aura.studioshoot.studio.DslrUltraConfig
import com.aura.studioshoot.studio.ExifPreserver
import com.aura.studioshoot.studio.MfnrHdrMode
import com.aura.studioshoot.studio.MfnrHdrProcessor
import com.aura.studioshoot.studio.StudioPreset
import com.aura.studioshoot.studio.StudioRecipe
import com.aura.studioshoot.studio.StudioWorkflowMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class Camera2Controller(
    private val context: Context,
    private val onTelemetry: (CameraTelemetry) -> Unit,
    private val onHardwareCaps: (ProHardwareCaps) -> Unit,
    private val onCaptureSaved: (String) -> Unit,
    private val onProcessingState: (String?) -> Unit,
    private val onBurstReady: (List<ByteArray>) -> Unit,
    private val onStudioPhotoReady: (ByteArray) -> Unit,
    private val onRecordingStateChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
    private val onLastPhotoUri: (Uri) -> Unit = {}
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val saveExecutor = Executors.newFixedThreadPool(2)
    private val shutterSound = ShutterSoundEngine()

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var textureView: TextureView? = null

    private var currentCameraId: String = "0"
    private var characteristics: CameraCharacteristics? = null
    private var sensorActiveArray: Rect? = null
    private var currentZoom: Float = 1f
    private var maxZoom: Float = 10f
    private var currentEvStep: Int = 0
    private var minEvStep: Int = -6
    private var maxEvStep: Int = 6
    private var evStepSize: Float = 0.5f
    private var currentFlashMode: FlashMode = FlashMode.OFF
    private var currentFormat: OutputFormat = OutputFormat.JPEG
    @Volatile private var currentProfile: CameraProfile = CameraProfile.NATURAL
    @Volatile private var currentWorkflowMode: StudioWorkflowMode = StudioWorkflowMode.AUTO
    @Volatile private var currentMfnrHdrMode: MfnrHdrMode = MfnrHdrMode.OFF
    @Volatile private var currentDslrConfig: DslrUltraConfig = DslrUltraConfig()
    @Volatile private var currentVividConfig: VividColorConfig = VividColorConfig()
    @Volatile private var currentNightConfig: NightModeConfig = NightModeConfig()
    @Volatile private var currentBeautyConfig: BeautyModeConfig = BeautyModeConfig()
    @Volatile private var currentVideoConfig: VideoModeConfig = VideoModeConfig()
    @Volatile private var currentVideoPreset: StudioPreset? = StudioPreset.CINEMA_TEAL
    @Volatile private var currentProConfig: ProCameraConfig = ProCameraConfig()
    private var currentCaps: ProHardwareCaps = ProHardwareCaps()
    private var primaryAperture: Float = 0f
    private var lastRawResult: TotalCaptureResult? = null
    private var lastRawImage: Image? = null
    private var lastTelemetryUpdateMs: Long = 0L

    // State khusus Night Burst Stacking
    private val nightBufferLock = Any()
    private var isCapturingNightBurst: Boolean = false
    private var expectedNightFrames: Int = 0
    private val nightFrames = mutableListOf<ByteArray>()

    // State khusus Sony-Style Continuous Burst & AEB
    private val burstBufferLock = Any()
    private var isCapturingDriveBurst: Boolean = false
    private var expectedDriveFrames: Int = 0
    private val driveFrames = mutableListOf<ByteArray>()

    // State khusus 3-Frame MFNR / Auto HDR (Mode Normal)
    private val mfnrBufferLock = Any()
    private var isCapturingMfnr: Boolean = false
    private var activeMfnrMode: MfnrHdrMode = MfnrHdrMode.OFF
    private val expectedMfnrFrames: Int = 3
    private val mfnrFrames = mutableListOf<ByteArray>()

    // State khusus Video Recording (MediaRecorder + GPU Staging)
    private var mediaRecorder: MediaRecorder? = null
    private var videoFileDescriptor: ParcelFileDescriptor? = null
    private var videoUri: Uri? = null
    private var stagingVideoFile: File? = null
    private var videoFileName: String = ""
    @Volatile private var isRecording: Boolean = false

    private val isFrontCamera: Boolean
        get() = characteristics?.get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_FRONT

    fun start(view: TextureView) {
        textureView = view
        view.surfaceTextureListener = surfaceTextureListener
        startBackgroundThread()
        if (view.isAvailable && cameraDevice == null) {
            openCamera(currentCameraId)
        }
    }

    fun resume() {
        val view = textureView ?: return
        startBackgroundThread()
        if (view.isAvailable && cameraDevice == null) {
            openCamera(currentCameraId)
        } else if (cameraDevice != null && captureSession == null) {
            createPreviewSession(cameraDevice!!)
        }
    }

    fun pause() {
        if (isRecording) {
            stopVideoRecording()
        }
        closeCamera()
        stopBackgroundThread()
    }

    fun stop() {
        pause()
        textureView = null
        shutterSound.release()
    }

    fun switchCamera() {
        if (isRecording) return
        val nextId = if (currentCameraId == "0") {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: "1"
        } else {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: "0"
        }

        if (nextId == currentCameraId) return
        currentCameraId = nextId
        currentZoom = 1f
        currentEvStep = 0
        closeCamera()
        openCamera(currentCameraId)
    }

    fun setZoom(zoom: Float) {
        val clamped = zoom.coerceIn(1f, maxZoom)
        currentZoom = clamped
        val builder = previewRequestBuilder ?: return
        applyZoom(builder, clamped)
        updateRepeatingPreview()
    }

    fun setEvStep(step: Int) {
        currentEvStep = step.coerceIn(minEvStep, maxEvStep)
        val builder = previewRequestBuilder ?: return
        builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentEvStep)
        updateRepeatingPreview()
    }

    fun setFlashMode(mode: FlashMode) {
        currentFlashMode = mode
        val builder = previewRequestBuilder ?: return
        applyFlashMode(builder, mode, isCapture = false)
        updateRepeatingPreview()
    }

    fun setOutputFormat(format: OutputFormat) {
        currentFormat = format
    }

    fun setWorkflowMode(mode: StudioWorkflowMode) {
        currentWorkflowMode = mode
    }

    fun setMfnrHdrMode(mode: MfnrHdrMode) {
        currentMfnrHdrMode = mode
    }

    fun setShutterSoundEnabled(enabled: Boolean) {
        shutterSound.enabled = enabled
    }

    fun setDslrUltraConfig(config: DslrUltraConfig) {
        currentDslrConfig = config
    }

    fun setProfile(profile: CameraProfile) {
        currentProfile = profile
        val builder = previewRequestBuilder ?: return
        applyProControls(builder, isCapture = false)
        updateRepeatingPreview()
    }

    fun setVividConfig(config: VividColorConfig) {
        currentVividConfig = config
    }

    fun setNightConfig(config: NightModeConfig) {
        currentNightConfig = config
    }

    fun setBeautyConfig(config: BeautyModeConfig) {
        currentBeautyConfig = config
    }

    fun setVideoConfig(config: VideoModeConfig) {
        currentVideoConfig = config
    }

    fun setVideoPreset(preset: StudioPreset?) {
        currentVideoPreset = preset
    }

    fun setProConfig(config: ProCameraConfig) {
        currentProConfig = config
        val builder = previewRequestBuilder ?: return
        if (!isRecording) {
            applyProControls(builder, isCapture = false)
            updateRepeatingPreview()
        }
    }

    fun mapStyleToStudioPreset(style: PictureStyle): StudioPreset = when (style) {
        PictureStyle.STANDARD -> StudioPreset.SONY_ALPHA
        PictureStyle.LANDSCAPE -> StudioPreset.CINEMA_TEAL
        PictureStyle.PORTRAIT -> StudioPreset.PORTRAIT_PRO
        PictureStyle.NEUTRAL -> StudioPreset.NATURAL
        PictureStyle.MONO -> StudioPreset.NOIR_MONO
    }

    fun exportMasteredPhoto(rawBytes: ByteArray, recipe: StudioRecipe) {
        val dslrSnapshot = currentDslrConfig
        onProcessingState("STUDIO DSLR: Mastering resolusi penuh...")
        saveExecutor.execute {
            val processed = runCatching {
                AuraDslrEngine.processFullRes(rawBytes, dslrSnapshot, recipe)
            }.getOrDefault(rawBytes)
            val out = ExifPreserver.copyExif(context, rawBytes, processed)
            onProcessingState(null)
            saveJpegBytes(
                bytes = out,
                prefix = "AURA_STUDIO",
                toastLabel = "STUDIO ${recipe.preset.label} • ${dslrSnapshot.aspectRatio.label}"
            )
        }
    }

    fun saveSelectedBurstFrames(selected: List<ByteArray>) {
        if (selected.isEmpty()) return
        val preset = mapStyleToStudioPreset(currentProConfig.pictureStyle)
        val recipe = StudioRecipe.fromPreset(preset)
        val dslrSnapshot = currentDslrConfig
        saveExecutor.execute {
            selected.forEachIndexed { idx, bytes ->
                val processed = runCatching {
                    AuraDslrEngine.processFullRes(bytes, dslrSnapshot, recipe)
                }.getOrDefault(bytes)
                val out = ExifPreserver.copyExif(context, bytes, processed)
                saveJpegBytes(out, "AURA_BURST_${idx + 1}", "Tersimpan ${idx + 1}/${selected.size}")
            }
            onCaptureSaved("${selected.size} foto burst (${preset.label} • ${dslrSnapshot.aspectRatio.label}) tersimpan!")
        }
    }

    private fun applyProControls(builder: CaptureRequest.Builder, isCapture: Boolean) {
        val pro = currentProConfig
        val useManual = currentProfile == CameraProfile.NATURAL

        if (useManual) {
            val nrMode = if (isCapture && currentDslrConfig.enabled && pro.ispMode == IspQualityMode.HQ) {
                CameraMetadata.NOISE_REDUCTION_MODE_FAST
            } else {
                when (pro.ispMode) {
                    IspQualityMode.HQ -> CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY
                    IspQualityMode.FAST -> CameraMetadata.NOISE_REDUCTION_MODE_FAST
                    IspQualityMode.OFF -> CameraMetadata.NOISE_REDUCTION_MODE_OFF
                }
            }
            val edgeMode = if (isCapture && currentDslrConfig.enabled && pro.ispMode == IspQualityMode.HQ) {
                CameraMetadata.EDGE_MODE_FAST
            } else {
                when (pro.ispMode) {
                    IspQualityMode.HQ -> CameraMetadata.EDGE_MODE_HIGH_QUALITY
                    IspQualityMode.FAST -> CameraMetadata.EDGE_MODE_FAST
                    IspQualityMode.OFF -> CameraMetadata.EDGE_MODE_OFF
                }
            }
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, nrMode)
            builder.set(CaptureRequest.EDGE_MODE, edgeMode)
            builder.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.HOT_PIXEL_MODE, CameraMetadata.HOT_PIXEL_MODE_HIGH_QUALITY)
            builder.set(
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.set(
                    CaptureRequest.DISTORTION_CORRECTION_MODE,
                    CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
                )
            }
        } else if (isCapture) {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.HOT_PIXEL_MODE, CameraMetadata.HOT_PIXEL_MODE_HIGH_QUALITY)
            builder.set(
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.set(
                    CaptureRequest.DISTORTION_CORRECTION_MODE,
                    CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
                )
            }
        }

        builder.set(CaptureRequest.CONTROL_AE_LOCK, useManual && pro.aeAfLocked)

        if (useManual && (!pro.isoAuto || !pro.shutterAuto) && currentCaps.supportsManualSensor) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            val safeIso = pro.isoValue.coerceIn(currentCaps.minIso, currentCaps.maxIso)
            val safeShutter = pro.shutterNs.coerceIn(currentCaps.minShutterNs, currentCaps.maxShutterNs)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, safeShutter)
        } else {
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentEvStep)
            applyFlashMode(builder, currentFlashMode, isCapture)
        }

        if (useManual && !pro.focusAuto && currentCaps.supportsManualFocus) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
            builder.set(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                pro.focusDistance.coerceIn(0f, currentCaps.maxFocusDistance)
            )
        } else {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }

        if (useManual) {
            val awbMode = when (pro.wbPreset) {
                WhiteBalancePreset.AUTO -> CameraMetadata.CONTROL_AWB_MODE_AUTO
                WhiteBalancePreset.DAYLIGHT -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalancePreset.CLOUDY -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                WhiteBalancePreset.FLUORESCENT -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
                WhiteBalancePreset.TUNGSTEN -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalancePreset.SHADE -> CameraMetadata.CONTROL_AWB_MODE_SHADE
            }
            builder.set(CaptureRequest.CONTROL_AWB_MODE, awbMode)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_HIGH_QUALITY)
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
        }

        if (useManual && !pro.aeAfLocked) {
            sensorActiveArray?.let { arr ->
                val cx = arr.width() / 2
                val cy = arr.height() / 2
                val region = when (pro.meteringMode) {
                    MeteringMode.MATRIX -> null
                    MeteringMode.CENTER -> {
                        val hw = (arr.width() * 0.25f).toInt()
                        val hh = (arr.height() * 0.25f).toInt()
                        arrayOf(MeteringRectangle(Rect(cx - hw, cy - hh, cx + hw, cy + hh), 1000))
                    }
                    MeteringMode.SPOT -> {
                        val hw = (arr.width() * 0.06f).toInt()
                        val hh = (arr.height() * 0.06f).toInt()
                        arrayOf(MeteringRectangle(Rect(cx - hw, cy - hh, cx + hw, cy + hh), 1000))
                    }
                }
                if (region != null) {
                    builder.set(CaptureRequest.CONTROL_AE_REGIONS, region)
                }
            }
        }
    }

    fun toggleVideoRecording(deviceRotationDeg: Int = 0) {
        if (isRecording) {
            stopVideoRecording()
        } else {
            startVideoRecording(deviceRotationDeg)
        }
    }

    private fun startVideoRecording(deviceRotationDeg: Int) {
        val device = cameraDevice ?: return
        val view = textureView ?: return
        val texture = view.surfaceTexture ?: return
        val handler = backgroundHandler ?: return
        val chars = characteristics ?: return

        val config = currentVideoConfig
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val supportedSizes = map.getOutputSizes(MediaRecorder::class.java).orEmpty()
        val chosenSize = supportedSizes.firstOrNull {
            it.width == config.resolution.width && it.height == config.resolution.height
        } ?: supportedSizes.firstOrNull {
            it.width == 1920 && it.height == 1080
        } ?: supportedSizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
        ?: Size(1920, 1080)

        videoFileName = "AURA_VID_${timestamp()}.mp4"
        val useGpuGrading = currentVideoPreset != null

        runCatching {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            if (useGpuGrading) {
                val stagingDir = File(context.cacheDir, "aura_staging").apply { mkdirs() }
                val file = File(stagingDir, "raw_$videoFileName")
                stagingVideoFile = file
                videoUri = null
                videoFileDescriptor = null

                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setOutputFile(file.absolutePath)
                    setVideoEncodingBitRate(config.bitrateMbps * 1_000_000)
                    setVideoFrameRate(config.fps)
                    setVideoSize(chosenSize.width, chosenSize.height)
                    setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(192_000)
                    setAudioSamplingRate(48_000)
                    setOrientationHint(computeJpegOrientation(deviceRotationDeg))
                    prepare()
                }
            } else {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, videoFileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_DCIM}/AuraStudioShoot/Video"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Gagal membuat file video")
                videoUri = uri
                stagingVideoFile = null
                val pfd = context.contentResolver.openFileDescriptor(uri, "w")
                    ?: throw IllegalStateException("FileDescriptor null")
                videoFileDescriptor = pfd

                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setOutputFile(pfd.fileDescriptor)
                    setVideoEncodingBitRate(config.bitrateMbps * 1_000_000)
                    setVideoFrameRate(config.fps)
                    setVideoSize(chosenSize.width, chosenSize.height)
                    setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(192_000)
                    setAudioSamplingRate(48_000)
                    setOrientationHint(computeJpegOrientation(deviceRotationDeg))
                    prepare()
                }
            }
            mediaRecorder = recorder

            captureSession?.close()
            captureSession = null

            val previewSize = chooseOptimalPreviewSize(map.getOutputSizes(SurfaceTexture::class.java))
            texture.setDefaultBufferSize(previewSize.width, previewSize.height)
            val previewSurface = Surface(texture)
            val recorderSurface = recorder.surface
            val surfaces = listOf(previewSurface, recorderSurface)

            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(previewSurface)
                addTarget(recorderSurface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentEvStep)
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(config.fps, config.fps))
                if (config.stabilization) {
                    set(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    )
                    if (!isFrontCamera) {
                        set(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
                        )
                    }
                }
                applyZoom(this, currentZoom)
            }
            previewRequestBuilder = builder

            val sessionCallback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    runCatching {
                        session.setRepeatingRequest(builder.build(), previewCallback, handler)
                        recorder.start()
                        isRecording = true
                        onRecordingStateChanged(true)
                    }.onFailure {
                        cleanupFailedRecording()
                        onError("Gagal mulai rekam: ${it.localizedMessage}")
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    cleanupFailedRecording()
                    onError("Gagal konfigurasi sesi video")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val configs = surfaces.map { OutputConfiguration(it) }
                val executor = Executor { cmd -> handler.post(cmd) }
                device.createCaptureSession(
                    SessionConfiguration(SessionConfiguration.SESSION_REGULAR, configs, executor, sessionCallback)
                )
            } else {
                @Suppress("DEPRECATION")
                device.createCaptureSession(surfaces, sessionCallback, handler)
            }
        }.onFailure {
            cleanupFailedRecording()
            onError("Video gagal dimulai: ${it.localizedMessage}")
        }
    }

    private fun stopVideoRecording() {
        isRecording = false
        onRecordingStateChanged(false)

        val recorder = mediaRecorder
        mediaRecorder = null

        runCatching {
            captureSession?.stopRepeating()
            captureSession?.abortCaptures()
        }

        val savedOk = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        runCatching { videoFileDescriptor?.close() }
        videoFileDescriptor = null

        val staging = stagingVideoFile
        stagingVideoFile = null
        val uri = videoUri
        videoUri = null
        val presetSnapshot = currentVideoPreset
        val outName = videoFileName

        if (staging != null) {
            if (savedOk && staging.exists() && staging.length() > 0L && presetSnapshot != null) {
                val recipe = StudioRecipe.fromPreset(presetSnapshot)
                onProcessingState("VIDEO GPU (${presetSnapshot.label}): 0%")
                saveExecutor.execute {
                    var lastPct = -1
                    try {
                        val res = AuraVideoEngine.masterAndExportToGallery(
                            context = context,
                            inputFile = staging,
                            outputFileName = outName,
                            recipe = recipe,
                            onProgress = { progress ->
                                val pct = (progress * 100f).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProcessingState("VIDEO GPU (${presetSnapshot.label}): $pct%")
                                }
                            }
                        )
                        onProcessingState(null)
                        res.onSuccess {
                            onCaptureSaved("VIDEO ${presetSnapshot.label} tersimpan: $outName")
                        }.onFailure { err ->
                            onError("GPU grading gagal: ${err.localizedMessage}")
                        }
                    } finally {
                        if (staging.exists()) staging.delete()
                    }
                }
            } else {
                if (staging.exists()) staging.delete()
                onError("Rekaman terlalu singkat / gagal disimpan")
            }
        } else if (uri != null) {
            if (savedOk) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    context.contentResolver.update(uri, values, null, null)
                }
                onCaptureSaved("Video tersimpan: $outName")
            } else {
                context.contentResolver.delete(uri, null, null)
                onError("Rekaman terlalu singkat / gagal disimpan")
            }
        }
        cameraDevice?.let { createPreviewSession(it) }
    }

    private fun cleanupFailedRecording() {
        isRecording = false
        onRecordingStateChanged(false)
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { videoFileDescriptor?.close() }
        videoFileDescriptor = null
        stagingVideoFile?.let { if (it.exists()) it.delete() }
        stagingVideoFile = null
        videoUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
        videoUri = null
        cameraDevice?.let { createPreviewSession(it) }
    }

    fun tapToFocus(normalizedX: Float, normalizedY: Float) {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val array = sensorActiveArray ?: return
        val handler = backgroundHandler ?: return

        if (currentProfile == CameraProfile.NATURAL && (!currentProConfig.focusAuto || currentProConfig.aeAfLocked)) {
            return
        }

        val focusX = (normalizedX.coerceIn(0f, 1f) * array.width()).toInt()
        val focusY = (normalizedY.coerceIn(0f, 1f) * array.height()).toInt()
        val halfBox = (minOf(array.width(), array.height()) * 0.08f).toInt()

        val rect = Rect(
            (focusX - halfBox).coerceAtLeast(0),
            (focusY - halfBox).coerceAtLeast(0),
            (focusX + halfBox).coerceAtMost(array.width()),
            (focusY + halfBox).coerceAtMost(array.height())
        )
        val meteringArea = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX))

        runCatching {
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, meteringArea)
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, meteringArea)
            builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
            builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START)
            session.capture(builder.build(), null, handler)

            builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
            builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
            session.setRepeatingRequest(builder.build(), previewCallback, handler)

            handler.postDelayed({
                runCatching {
                    previewRequestBuilder?.let { b ->
                        b.set(
                            CaptureRequest.CONTROL_AF_MODE,
                            if (isRecording) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                            else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                        )
                        updateRepeatingPreview()
                    }
                }
            }, 3500L)
        }
    }

    fun capturePhoto(deviceRotationDeg: Int = 0) {
        if (currentProfile == CameraProfile.CINEMA) {
            toggleVideoRecording(deviceRotationDeg)
            return
        }
        if (currentProfile == CameraProfile.NIGHT) {
            captureNightBurst(deviceRotationDeg)
            return
        }
        if (currentProfile == CameraProfile.NATURAL && currentProConfig.driveMode != DriveMode.SINGLE) {
            captureDriveBurst(currentProConfig.driveMode, deviceRotationDeg)
            return
        }
        if (currentProfile == CameraProfile.NATURAL &&
            currentFormat == OutputFormat.JPEG &&
            currentMfnrHdrMode != MfnrHdrMode.OFF
        ) {
            captureMfnrHdr(currentMfnrHdrMode, deviceRotationDeg)
            return
        }

        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val handler = backgroundHandler ?: return

        val captureJpeg = currentFormat == OutputFormat.JPEG || currentFormat == OutputFormat.RAW_PLUS_JPEG
        val captureRaw = (currentFormat == OutputFormat.RAW_DNG || currentFormat == OutputFormat.RAW_PLUS_JPEG) &&
            rawReader != null

        runCatching {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            if (captureJpeg) jpegReader?.surface?.let { builder.addTarget(it) }
            if (captureRaw) rawReader?.surface?.let { builder.addTarget(it) }

            builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            builder.set(CaptureRequest.CONTROL_CAPTURE_INTENT, CameraMetadata.CONTROL_CAPTURE_INTENT_STILL_CAPTURE)
            builder.set(CaptureRequest.JPEG_QUALITY, 100.toByte())
            builder.set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(deviceRotationDeg))

            applyZoom(builder, currentZoom)
            applyProControls(builder, isCapture = true)

            session.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureStarted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    timestamp: Long,
                    frameNumber: Long
                ) {
                    shutterSound.playSingle()
                }

                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    if (captureRaw) {
                        lastRawResult = result
                        trySavePendingRaw()
                    }
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    onError("Gagal mengambil foto (kode ${failure.reason})")
                }
            }, handler)
        }.onFailure {
            onError("Gagal memotret: ${it.localizedMessage}")
        }
    }

    private fun captureMfnrHdr(mode: MfnrHdrMode, deviceRotationDeg: Int) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val handler = backgroundHandler ?: return
        val surface = jpegReader?.surface ?: return

        synchronized(mfnrBufferLock) {
            if (isCapturingMfnr) return
            isCapturingMfnr = true
            activeMfnrMode = mode
            mfnrFrames.clear()
        }

        val label = if (mode == MfnrHdrMode.HDR) "AUTO HDR 3F" else "MFNR 3F"
        onProcessingState("$label: Menangkap 3 frame...")

        runCatching {
            val evOffsets = if (mode == MfnrHdrMode.HDR) listOf(-2, 0, 2) else listOf(0, 0, 0)
            val requests = evOffsets.map { offset ->
                device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(surface)
                    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_CAPTURE_INTENT, CameraMetadata.CONTROL_CAPTURE_INTENT_STILL_CAPTURE)
                    set(CaptureRequest.JPEG_QUALITY, 100.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(deviceRotationDeg))
                    applyZoom(this, currentZoom)
                    applyProControls(this, isCapture = true)
                    if (mode == MfnrHdrMode.HDR) {
                        set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                        set(
                            CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                            (currentEvStep + offset).coerceIn(minEvStep, maxEvStep)
                        )
                    }
                }.build()
            }

            var startedCount = 0
            session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureStarted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    timestamp: Long,
                    frameNumber: Long
                ) {
                    shutterSound.playBurstTick(startedCount++)
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    finalizeMfnrHdrIfReady(force = true)
                }
            }, handler)
        }.onFailure {
            synchronized(mfnrBufferLock) {
                isCapturingMfnr = false
                mfnrFrames.clear()
            }
            onProcessingState(null)
            onError("Gagal $label: ${it.localizedMessage}")
        }
    }

    private fun finalizeMfnrHdrIfReady(force: Boolean = false) {
        val framesToFuse: List<ByteArray>
        val modeSnapshot: MfnrHdrMode
        synchronized(mfnrBufferLock) {
            if (!isCapturingMfnr) return
            if (!force && mfnrFrames.size < expectedMfnrFrames) {
                onProcessingState("${activeMfnrMode.label}: ${mfnrFrames.size}/$expectedMfnrFrames frame...")
                return
            }
            isCapturingMfnr = false
            modeSnapshot = activeMfnrMode
            framesToFuse = mfnrFrames.toList()
            mfnrFrames.clear()
        }

        if (framesToFuse.isEmpty()) {
            onProcessingState(null)
            onError("Capture ${modeSnapshot.label} kosong")
            return
        }

        val workflowSnapshot = currentWorkflowMode
        val styleSnapshot = currentProConfig.pictureStyle
        val dslrSnapshot = currentDslrConfig
        val refBytes = if (modeSnapshot == MfnrHdrMode.HDR && framesToFuse.size >= 3) {
            framesToFuse[1]
        } else {
            framesToFuse.first()
        }

        onProcessingState("${modeSnapshot.label}: Menggabungkan ${framesToFuse.size} frame...")
        saveExecutor.execute {
            val fused = runCatching {
                MfnrHdrProcessor.fuseFrames(framesToFuse, modeSnapshot)
            }.getOrDefault(refBytes)

            if (workflowSnapshot == StudioWorkflowMode.STUDIO) {
                val fusedWithExif = ExifPreserver.copyExif(context, refBytes, fused)
                onProcessingState(null)
                onStudioPhotoReady(fusedWithExif)
            } else {
                val preset = mapStyleToStudioPreset(styleSnapshot)
                val recipe = StudioRecipe.fromPreset(preset)
                val processed = runCatching {
                    AuraDslrEngine.processFullRes(fused, dslrSnapshot, recipe)
                }.getOrDefault(fused)
                val out = ExifPreserver.copyExif(context, refBytes, processed)
                onProcessingState(null)
                saveJpegBytes(
                    bytes = out,
                    prefix = "AURA_${modeSnapshot.label}",
                    toastLabel = "${modeSnapshot.label} ${preset.label} • ${dslrSnapshot.aspectRatio.label}"
                )
            }
        }
    }

    private fun captureDriveBurst(mode: DriveMode, deviceRotationDeg: Int) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val handler = backgroundHandler ?: return
        val surface = jpegReader?.surface ?: return

        synchronized(burstBufferLock) {
            if (isCapturingDriveBurst) return
            isCapturingDriveBurst = true
            expectedDriveFrames = mode.frames
            driveFrames.clear()
        }

        val label = if (mode == DriveMode.AEB_3) "AEB -1/0/+1 EV" else "BURST ${mode.frames}F"
        onProcessingState("$label: Menangkap...")

        runCatching {
            val requests = if (mode == DriveMode.AEB_3) {
                listOf(-2, 0, 2).map { offset ->
                    device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                        addTarget(surface)
                        set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                        set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                        set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(deviceRotationDeg))
                        applyZoom(this, currentZoom)
                        applyProControls(this, isCapture = true)
                        set(
                            CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                            (currentEvStep + offset).coerceIn(minEvStep, maxEvStep)
                        )
                    }.build()
                }
            } else {
                List(mode.frames) {
                    device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                        addTarget(surface)
                        set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                        set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                        set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(deviceRotationDeg))
                        set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_FAST)
                        set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_FAST)
                        applyZoom(this, currentZoom)
                        applyProControls(this, isCapture = true)
                    }.build()
                }
            }

            var startedCount = 0
            session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureStarted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    timestamp: Long,
                    frameNumber: Long
                ) {
                    shutterSound.playBurstTick(startedCount++)
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    finalizeDriveBurstIfReady(force = true)
                }
            }, handler)
        }.onFailure {
            synchronized(burstBufferLock) {
                isCapturingDriveBurst = false
                driveFrames.clear()
            }
            onProcessingState(null)
            onError("Gagal Burst: ${it.localizedMessage}")
        }
    }

    private fun finalizeDriveBurstIfReady(force: Boolean = false) {
        val frames: List<ByteArray>
        synchronized(burstBufferLock) {
            if (!isCapturingDriveBurst) return
            if (!force && driveFrames.size < expectedDriveFrames) {
                onProcessingState("Menangkap ${driveFrames.size}/$expectedDriveFrames...")
                return
            }
            isCapturingDriveBurst = false
            frames = driveFrames.toList()
            driveFrames.clear()
        }
        onProcessingState(null)
        if (frames.isNotEmpty()) {
            onBurstReady(frames)
        } else {
            onError("Tidak ada frame yang tertangkap")
        }
    }

    private fun captureNightBurst(deviceRotationDeg: Int) {
        val device = cameraDevice ?: return
        val session = captureSession ?: return
        val handler = backgroundHandler ?: return
        val surface = jpegReader?.surface ?: return

        synchronized(nightBufferLock) {
            if (isCapturingNightBurst) return
            isCapturingNightBurst = true
            expectedNightFrames = currentNightConfig.frameCount.coerceIn(2, 8)
            nightFrames.clear()
        }

        onProcessingState("NIGHT: Menangkap ${currentNightConfig.frameCount} frame...")

        runCatching {
            val requests = List(expectedNightFrames) {
                device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(surface)
                    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    set(
                        CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                        (currentEvStep + 1).coerceIn(minEvStep, maxEvStep)
                    )
                    set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)
                    set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(deviceRotationDeg))
                    set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
                    set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_OFF)
                    applyZoom(this, currentZoom)
                }.build()
            }

            var startedCount = 0
            session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureStarted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    timestamp: Long,
                    frameNumber: Long
                ) {
                    shutterSound.playBurstTick(startedCount++)
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    finalizeNightBurstIfReady(force = true)
                }
            }, handler)
        }.onFailure {
            synchronized(nightBufferLock) {
                isCapturingNightBurst = false
                nightFrames.clear()
            }
            onProcessingState(null)
            onError("Gagal Night Burst: ${it.localizedMessage}")
        }
    }

    private fun finalizeNightBurstIfReady(force: Boolean = false) {
        val framesToProcess: List<ByteArray>
        val configSnapshot: NightModeConfig
        synchronized(nightBufferLock) {
            if (!isCapturingNightBurst) return
            if (!force && nightFrames.size < expectedNightFrames) {
                onProcessingState("NIGHT: ${nightFrames.size}/$expectedNightFrames frame...")
                return
            }
            isCapturingNightBurst = false
            framesToProcess = nightFrames.toList()
            nightFrames.clear()
            configSnapshot = currentNightConfig
        }

        if (framesToProcess.isEmpty()) {
            onProcessingState(null)
            onError("Night Burst kosong")
            return
        }

        onProcessingState("NIGHT: Menggabungkan ${framesToProcess.size} frame...")
        saveExecutor.execute {
            val stacked = runCatching {
                NightStackProcessor.stackAndEnhance(framesToProcess, configSnapshot)
            }.getOrNull()
            onProcessingState(null)
            if (stacked != null) {
                saveJpegBytes(stacked, prefix = "AURA_NIGHT", toastLabel = "NIGHT (${framesToProcess.size}f) tersimpan")
            } else {
                onError("Gagal memproses stacking malam")
            }
        }
    }

    private val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            if (cameraDevice == null) {
                openCamera(currentCameraId)
            }
        }
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    @SuppressLint("MissingPermission")
    private fun openCamera(cameraId: String) {
        val handler = backgroundHandler ?: return
        runCatching {
            val chars = cameraManager.getCameraCharacteristics(cameraId)
            characteristics = chars
            sensorActiveArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            primaryAperture = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.firstOrNull() ?: 0f

            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val supportsManual = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            currentCaps = ProHardwareCaps(
                minIso = isoRange?.lower ?: 50,
                maxIso = (isoRange?.upper ?: 3200).coerceAtMost(12800),
                minShutterNs = expRange?.lower ?: 250_000L,
                maxShutterNs = (expRange?.upper ?: 500_000_000L).coerceAtMost(4_000_000_000L),
                maxFocusDistance = minFocusDist,
                supportsManualFocus = minFocusDist > 0f,
                supportsManualSensor = supportsManual
            )
            onHardwareCaps(currentCaps)

            val maxDigZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
            maxZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper ?: maxDigZoom
            } else {
                maxDigZoom
            }

            val evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            minEvStep = evRange?.lower ?: -6
            maxEvStep = evRange?.upper ?: 6
            evStepSize = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.5f

            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val jpegSize = map?.getOutputSizes(ImageFormat.JPEG)
                ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                ?: Size(1920, 1080)

            jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 12).apply {
                setOnImageAvailableListener({ reader ->
                    val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                    try {
                        handleIncomingJpeg(image)
                    } finally {
                        image.close()
                    }
                }, handler)
            }

            val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)
                ?.maxByOrNull { it.width.toLong() * it.height.toLong() }

            rawReader = rawSize?.let { size ->
                ImageReader.newInstance(size.width, size.height, ImageFormat.RAW_SENSOR, 2).apply {
                    setOnImageAvailableListener({ reader ->
                        val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        lastRawImage?.close()
                        lastRawImage = image
                        trySavePendingRaw()
                    }, handler)
                }
            }

            cameraManager.openCamera(cameraId, stateCallback, handler)
        }.onFailure {
            onError("Tidak bisa membuka kamera $cameraId: ${it.localizedMessage}")
        }
    }

    private val stateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createPreviewSession(camera)
        }
        override fun onDisconnected(camera: CameraDevice) {
            camera.close()
            cameraDevice = null
        }
        override fun onError(camera: CameraDevice, error: Int) {
            camera.close()
            cameraDevice = null
            onError("Kamera error (kode $error)")
        }
    }

    private fun createPreviewSession(camera: CameraDevice) {
        val view = textureView ?: return
        val texture = view.surfaceTexture ?: return
        val chars = characteristics ?: return
        val handler = backgroundHandler ?: return

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val previewSize = chooseOptimalPreviewSize(map.getOutputSizes(SurfaceTexture::class.java))
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(texture)

        val surfaces = buildList {
            add(previewSurface)
            jpegReader?.surface?.let(::add)
            rawReader?.surface?.let(::add)
        }

        runCatching {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                applyZoom(this, currentZoom)
                applyProControls(this, isCapture = false)
            }
            previewRequestBuilder = builder

            val sessionCallback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null) return
                    captureSession = session
                    updateRepeatingPreview()
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    onError("Gagal konfigurasi sesi kamera")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val configs = surfaces.map { OutputConfiguration(it) }
                val executor = Executor { cmd -> handler.post(cmd) }
                camera.createCaptureSession(
                    SessionConfiguration(SessionConfiguration.SESSION_REGULAR, configs, executor, sessionCallback)
                )
            } else {
                @Suppress("DEPRECATION")
                camera.createCaptureSession(surfaces, sessionCallback, handler)
            }
        }.onFailure {
            onError("Gagal memulai preview: ${it.localizedMessage}")
        }
    }

    private fun updateRepeatingPreview() {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val handler = backgroundHandler ?: return
        runCatching {
            session.setRepeatingRequest(builder.build(), previewCallback, handler)
        }
    }

    private val previewCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val now = System.currentTimeMillis()
            if (now - lastTelemetryUpdateMs < 180L) return
            lastTelemetryUpdateMs = now

            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
            val expNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
            onTelemetry(
                CameraTelemetry(
                    iso = iso,
                    exposureNs = expNs,
                    aperture = primaryAperture,
                    zoomRatio = currentZoom,
                    evStep = currentEvStep,
                    minEvStep = minEvStep,
                    maxEvStep = maxEvStep,
                    evCompensationStepSize = evStepSize,
                    maxZoom = maxZoom,
                    isFrontCamera = isFrontCamera
                )
            )
        }
    }

    private fun applyZoom(builder: CaptureRequest.Builder, zoom: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        } else {
            val active = sensorActiveArray ?: return
            val cropW = (active.width() / zoom).toInt()
            val cropH = (active.height() / zoom).toInt()
            val left = (active.width() - cropW) / 2
            val top = (active.height() - cropH) / 2
            builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropW, top + cropH))
        }
    }

    private fun applyFlashMode(builder: CaptureRequest.Builder, mode: FlashMode, isCapture: Boolean) {
        if (isFrontCamera) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)
            return
        }
        when (mode) {
            FlashMode.OFF -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)
            }
            FlashMode.AUTO -> {
                builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH)
            }
            FlashMode.ON -> {
                builder.set(
                    CaptureRequest.CONTROL_AE_MODE,
                    if (isCapture) CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                    else CameraMetadata.CONTROL_AE_MODE_ON
                )
            }
        }
    }

    private fun chooseOptimalPreviewSize(sizes: Array<Size>?): Size {
        if (sizes.isNullOrEmpty()) return Size(1440, 1080)
        val fourByThree = sizes.filter {
            val ratio = it.width.toFloat() / it.height.toFloat()
            kotlin.math.abs(ratio - (4f / 3f)) < 0.05f && it.width <= 1920
        }
        return fourByThree.maxByOrNull { it.width * it.height }
            ?: sizes.firstOrNull { it.width <= 1920 }
            ?: sizes.first()
    }

    private fun computeJpegOrientation(deviceRotationDeg: Int): Int {
        val sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        return if (isFrontCamera) {
            (sensorOrientation + deviceRotationDeg) % 360
        } else {
            (sensorOrientation - deviceRotationDeg + 360) % 360
        }
    }

    private fun handleIncomingJpeg(image: Image) {
        val buffer = image.planes[0].buffer
        val rawBytes = ByteArray(buffer.remaining())
        buffer.get(rawBytes)

        val mfnrActive = synchronized(mfnrBufferLock) {
            if (isCapturingMfnr) {
                mfnrFrames.add(rawBytes)
                true
            } else false
        }
        if (mfnrActive) {
            finalizeMfnrHdrIfReady()
            return
        }

        val driveActive = synchronized(burstBufferLock) {
            if (isCapturingDriveBurst) {
                driveFrames.add(rawBytes)
                true
            } else false
        }
        if (driveActive) {
            finalizeDriveBurstIfReady()
            return
        }

        val nightActive = synchronized(nightBufferLock) {
            if (isCapturingNightBurst) {
                nightFrames.add(rawBytes)
                true
            } else false
        }
        if (nightActive) {
            finalizeNightBurstIfReady()
            return
        }

        if (currentProfile == CameraProfile.NATURAL && currentWorkflowMode == StudioWorkflowMode.STUDIO) {
            onStudioPhotoReady(rawBytes)
            return
        }

        val profileSnapshot = currentProfile
        val vividSnapshot = currentVividConfig
        val beautySnapshot = currentBeautyConfig
        val styleSnapshot = currentProConfig.pictureStyle
        val dslrSnapshot = currentDslrConfig

        saveExecutor.execute {
            val (finalBytes, prefix, toastLabel) = when (profileSnapshot) {
                CameraProfile.VIVID -> {
                    val out = runCatching { VividImageProcessor.processJpegBytes(rawBytes, vividSnapshot) }
                        .getOrDefault(rawBytes)
                    Triple(out, "AURA_VIVID", "VIVID tersimpan")
                }
                CameraProfile.BEAUTY -> {
                    val out = runCatching { BeautyImageProcessor.processJpegBytes(rawBytes, beautySnapshot) }
                        .getOrDefault(rawBytes)
                    Triple(out, "AURA_BEAUTY", "BEAUTY tersimpan")
                }
                else -> {
                    val preset = mapStyleToStudioPreset(styleSnapshot)
                    val recipe = StudioRecipe.fromPreset(preset)
                    val processed = runCatching {
                        AuraDslrEngine.processFullRes(rawBytes, dslrSnapshot, recipe)
                    }.getOrDefault(rawBytes)
                    val out = ExifPreserver.copyExif(context, rawBytes, processed)
                    Triple(out, "AURA_DSLR", "DSLR ${preset.label} • ${dslrSnapshot.aspectRatio.label}")
                }
            }
            saveJpegBytes(finalBytes, prefix, toastLabel)
        }
    }

    private fun saveJpegBytes(bytes: ByteArray, prefix: String, toastLabel: String) {
        val name = "${prefix}_${timestamp()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DCIM}/AuraStudioShoot"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            onError("Gagal membuat file JPEG")
            return
        }

        runCatching {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            onCaptureSaved("$toastLabel: $name")
            onLastPhotoUri(uri)
        }.onFailure {
            resolver.delete(uri, null, null)
            onError("Gagal menulis JPEG: ${it.localizedMessage}")
        }
    }

    @Synchronized
    private fun trySavePendingRaw() {
        val image = lastRawImage ?: return
        val result = lastRawResult ?: return
        val chars = characteristics ?: return

        lastRawImage = null
        lastRawResult = null

        val name = "AURA_${timestamp()}.dng"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DCIM}/AuraStudioShoot/RAW"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            image.close()
            onError("Gagal membuat file RAW DNG")
            return
        }

        try {
            DngCreator(chars, result).use { dng ->
                resolver.openOutputStream(uri)?.use { stream ->
                    dng.writeImage(stream, image)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            onCaptureSaved("RAW Tersimpan: $name")
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            onError("Gagal simpan DNG: ${t.localizedMessage}")
        } finally {
            image.close()
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    private fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { jpegReader?.close() }
        jpegReader = null
        runCatching { rawReader?.close() }
        rawReader = null
        lastRawImage?.close()
        lastRawImage = null
        lastRawResult = null
    }

    private fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("AuraCamera2Thread").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        runCatching { backgroundThread?.join() }
        backgroundThread = null
        backgroundHandler = null
    }
}
