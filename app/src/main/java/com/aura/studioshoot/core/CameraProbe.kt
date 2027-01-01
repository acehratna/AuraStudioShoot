package com.aura.studioshoot.core

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraExtensionCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.os.Build
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class CameraHardwareInfo(
    val cameraId: String,
    val facing: String,
    val hardwareLevel: String,
    val physicalIds: List<String>,
    val focalLengthsMm: List<Float>,
    val apertures: List<Float>,
    val sensorSizeMm: String,
    val activeArraySize: String,
    val capabilities: List<String>,
    val supportedExtensions: List<String>,
    val isoRange: String,
    val exposureTimeRange: String,
    val maxDigitalZoom: Float,
    val zoomRatioRange: String,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val noiseReductionModes: List<String>,
    val edgeModes: List<String>,
    val maxJpegSize: String,
    val maxRawSize: String,
    val maxVideoSize: String,
    val highSpeedVideoSpecs: List<String>,
    val supportedAeFpsRanges: List<String>
) {
    fun toFormattedReport(): String = buildString {
        appendLine("=== Camera ID: $cameraId ($facing) ===")
        appendLine("Hardware Level : $hardwareLevel")
        if (physicalIds.isNotEmpty()) {
            appendLine("Physical IDs   : ${physicalIds.joinToString(", ")}")
        }
        appendLine("Focal Length   : ${focalLengthsMm.joinToString { "${it}mm" }}")
        appendLine("Aperture       : ${apertures.joinToString { "f/$it" }}")
        appendLine("Sensor Size    : $sensorSizeMm")
        appendLine("Active Array   : $activeArraySize")
        appendLine("ISO Range      : $isoRange")
        appendLine("Shutter Range  : $exposureTimeRange")
        appendLine("Max Zoom (Dig) : ${String.format(Locale.US, "%.2fx", maxDigitalZoom)}")
        appendLine("Zoom Ratio Rng : $zoomRatioRange")
        appendLine("OIS / EIS      : OIS=${if (hasOis) "YES" else "NO"} | EIS=${if (hasEis) "YES" else "NO"}")
        appendLine("OEM Extensions : ${if (supportedExtensions.isEmpty()) "TIDAK ADA / DIKUNCI" else supportedExtensions.joinToString(", ")}")
        appendLine("Max JPEG       : $maxJpegSize")
        appendLine("Max RAW (DNG)  : $maxRawSize")
        appendLine("Max Video      : $maxVideoSize")
        appendLine("NR Modes       : ${noiseReductionModes.joinToString(", ")}")
        appendLine("Edge Modes     : ${edgeModes.joinToString(", ")}")
        appendLine("AE FPS Ranges  : ${supportedAeFpsRanges.joinToString(", ")}")
        appendLine("Capabilities   : ${capabilities.joinToString(", ")}")
        if (highSpeedVideoSpecs.isNotEmpty()) {
            appendLine("Slow-Mo Specs  : ${highSpeedVideoSpecs.joinToString(" | ")}")
        }
    }
}

data class DeviceProbeReport(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val cameras: List<CameraHardwareInfo>
) {
    fun toFullText(): String = buildString {
        appendLine("AURA STUDIO SHOOT - HARDWARE PROBE REPORT")
        appendLine("Device : $manufacturer $model")
        appendLine("OS     : Android $androidVersion (API $sdkInt)")
        appendLine("Total  : ${cameras.size} logical camera IDs")
        appendLine()
        cameras.forEach {
            appendLine(it.toFormattedReport())
            appendLine()
        }
    }
}

object CameraProbe {

    suspend fun inspectDevice(context: Context): DeviceProbeReport = withContext(Dispatchers.IO) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraList = manager.cameraIdList.mapNotNull { id ->
            runCatching { readCameraInfo(manager, id) }.getOrNull()
        }
        DeviceProbeReport(
            manufacturer = Build.MANUFACTURER.uppercase(Locale.US),
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            cameras = cameraList
        )
    }

    private fun readCameraInfo(manager: CameraManager, cameraId: String): CameraHardwareInfo {
        val chars = manager.getCameraCharacteristics(cameraId)

        val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> "BACK"
            CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
            CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
            else -> "UNKNOWN"
        }

        val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (Tertinggi)"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "UNKNOWN"
        }

        val physicalIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            chars.physicalCameraIds.sorted()
        } else {
            emptyList()
        }

        val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty()
        val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.toList().orEmpty()

        val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let {
            String.format(Locale.US, "%.2f x %.2f mm", it.width, it.height)
        } ?: "N/A"

        val activeArray = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)?.let {
            "${it.width()} x ${it.height()}"
        } ?: "N/A"

        val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?.map { mapCapabilityName(it) }
            ?.distinct()
            .orEmpty()

        val supportedExtensions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val extChars = manager.getCameraExtensionCharacteristics(cameraId)
                extChars.supportedExtensions.map { mapExtensionName(it) }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let {
            "${it.lower} - ${it.upper}"
        } ?: "N/A"

        val exposureRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let {
            "${formatExposureNs(it.lower)} - ${formatExposureNs(it.upper)}"
        } ?: "N/A"

        val maxDigZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f

        val zoomRatioRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let {
                String.format(Locale.US, "%.2fx - %.2fx", it.lower, it.upper)
            } ?: "N/A"
        } else {
            "API < 30"
        }

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val hasOis = oisModes?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true

        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
        val hasEis = eisModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true

        val nrModes = chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
            ?.map { mapNrMode(it) }.orEmpty()

        val edgeModes = chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            ?.map { mapEdgeMode(it) }.orEmpty()

        val streamMap = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxJpeg = streamMap?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.area() }?.formatSize() ?: "N/A"
        val maxRaw = streamMap?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.area() }?.formatSize() ?: "Tidak didukung"
        val maxVideo = streamMap?.getOutputSizes(MediaRecorder::class.java)?.maxByOrNull { it.area() }?.formatSize() ?: "N/A"

        val highSpeedSpecs = streamMap?.highSpeedVideoSizes?.mapNotNull { size ->
            val fps = streamMap.getHighSpeedVideoFpsRangesFor(size)
                ?.joinToString("/") { "${it.upper}fps" }
                .orEmpty()
            if (fps.isNotEmpty()) "${size.width}x${size.height}@$fps" else null
        }.orEmpty()

        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.map { "[${it.lower}-${it.upper}]" }
            .orEmpty()

        return CameraHardwareInfo(
            cameraId = cameraId,
            facing = facing,
            hardwareLevel = hwLevel,
            physicalIds = physicalIds,
            focalLengthsMm = focalLengths,
            apertures = apertures,
            sensorSizeMm = sensorSize,
            activeArraySize = activeArray,
            capabilities = capabilities,
            supportedExtensions = supportedExtensions,
            isoRange = isoRange,
            exposureTimeRange = exposureRange,
            maxDigitalZoom = maxDigZoom,
            zoomRatioRange = zoomRatioRange,
            hasOis = hasOis,
            hasEis = hasEis,
            noiseReductionModes = nrModes,
            edgeModes = edgeModes,
            maxJpegSize = maxJpeg,
            maxRawSize = maxRaw,
            maxVideoSize = maxVideo,
            highSpeedVideoSpecs = highSpeedSpecs,
            supportedAeFpsRanges = fpsRanges
        )
    }

    private fun Size.area(): Long = width.toLong() * height.toLong()

    private fun Size.formatSize(): String {
        val mp = (width.toLong() * height.toLong()) / 1_000_000.0
        return String.format(Locale.US, "%dx%d (%.1f MP)", width, height, mp)
    }

    private fun formatExposureNs(ns: Long): String {
        val seconds = ns / 1_000_000_000.0
        return if (seconds >= 1.0) {
            String.format(Locale.US, "%.2fs", seconds)
        } else {
            val denom = (1.0 / seconds).toLong().coerceAtLeast(1L)
            "1/${denom}s"
        }
    }

    private fun mapExtensionName(ext: Int): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        when (ext) {
            CameraExtensionCharacteristics.EXTENSION_AUTOMATIC -> "AUTO"
            CameraExtensionCharacteristics.EXTENSION_BOKEH -> "BOKEH"
            CameraExtensionCharacteristics.EXTENSION_HDR -> "HDR"
            CameraExtensionCharacteristics.EXTENSION_NIGHT -> "NIGHT"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ext == CameraExtensionCharacteristics.EXTENSION_FACE_RETOUCH
                ) {
                    "FACE_RETOUCH"
                } else {
                    "EXT_$ext"
                }
            }
        }
    } else {
        "EXT_$ext"
    }

    private fun mapCapabilityName(cap: Int): String = when (cap) {
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "BACKWARD_COMPATIBLE"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "MANUAL_POST_PROCESSING"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW_DNG"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS -> "READ_SENSOR"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO -> "HIGH_SPEED_VIDEO"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESS"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "PRIV_REPROCESS"
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA
            ) {
                "LOGICAL_MULTI_CAM"
            } else {
                "CAP_$cap"
            }
        }
    }

    private fun mapNrMode(mode: Int): String = when (mode) {
        CameraMetadata.NOISE_REDUCTION_MODE_OFF -> "OFF"
        CameraMetadata.NOISE_REDUCTION_MODE_FAST -> "FAST"
        CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY -> "HQ"
        CameraMetadata.NOISE_REDUCTION_MODE_MINIMAL -> "MINIMAL"
        CameraMetadata.NOISE_REDUCTION_MODE_ZERO_SHUTTER_LAG -> "ZSL"
        else -> "NR_$mode"
    }

    private fun mapEdgeMode(mode: Int): String = when (mode) {
        CameraMetadata.EDGE_MODE_OFF -> "OFF"
        CameraMetadata.EDGE_MODE_FAST -> "FAST"
        CameraMetadata.EDGE_MODE_HIGH_QUALITY -> "HQ"
        CameraMetadata.EDGE_MODE_ZERO_SHUTTER_LAG -> "ZSL"
        else -> "EDGE_$mode"
    }
}
