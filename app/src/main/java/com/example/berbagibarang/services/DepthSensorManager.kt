package com.example.berbagibarang.services

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlin.math.roundToInt

data class DepthSensorCapability(
    val hasHardwareDepthSensor: Boolean,
    val depthCameraCount: Int
) {
    val badgeLabel: String
        get() = if (hasHardwareDepthSensor) {
            "Sensor Depth / ToF Aktif"
        } else {
            "Tanpa Sensor LiDAR/ToF"
        }

    val statusDescription: String
        get() = if (hasHardwareDepthSensor) {
            "Perangkat ini memiliki $depthCameraCount sensor Depth/ToF (Camera2 DEPTH_OUTPUT) yang terdeteksi secara hardware."
        } else {
            "Perangkat Android ini tidak memiliki sensor hardware LiDAR/ToF khusus. Anda tetap dapat mencatat perkiraan dimensi (P × L × T) secara manual agar penerima tahu ukuran barang."
        }
}

data class DimensionMeasurement(
    val lengthCm: Double? = null,
    val widthCm: Double? = null,
    val heightCm: Double? = null,
    val sourceLabel: String = "Manual"
) {
    val hasAnyValue: Boolean
        get() = lengthCm != null || widthCm != null || heightCm != null

    fun formattedDimensions(): String {
        val entries = listOfNotNull(
            lengthCm?.let { "P" to it },
            widthCm?.let { "L" to it },
            heightCm?.let { "T" to it }
        )
        if (entries.isEmpty()) return ""
        if (entries.size == 1) {
            return "${entries.first().second.roundToInt()} cm"
        }
        val numbers = entries.joinToString(" × ") { it.second.roundToInt().toString() }
        val labels = entries.joinToString("×") { it.first }
        return "$numbers cm ($labels)"
    }

    fun toDescriptionLine(): String {
        if (!hasAnyValue) return ""
        return "Perkiraan dimensi ($sourceLabel): ${formattedDimensions()}"
    }
}

/**
 * Mendeteksi ketersediaan sensor hardware Depth / ToF (setara LiDAR di ekosistem Android)
 * melalui Camera2 API (REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT) tanpa memerlukan izin kamera.
 */
object DepthSensorManager {
    fun detectCapability(context: Context): DepthSensorCapability {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return DepthSensorCapability(hasHardwareDepthSensor = false, depthCameraCount = 0)

        var depthCount = 0
        runCatching {
            for (cameraId in cameraManager.cameraIdList) {
                val chars = cameraManager.getCameraCharacteristics(cameraId)
                val capabilities = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?: IntArray(0)
                if (capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)) {
                    depthCount++
                }
            }
        }
        return DepthSensorCapability(
            hasHardwareDepthSensor = depthCount > 0,
            depthCameraCount = depthCount
        )
    }

    fun mergeIntoDescription(existingDescription: String, dimensionLine: String): String {
        if (dimensionLine.isBlank()) return existingDescription
        val cleaned = existingDescription
            .lines()
            .filterNot { it.trimStart().startsWith("Perkiraan dimensi (") }
            .joinToString("\n")
            .trim()
        return if (cleaned.isEmpty()) dimensionLine else "$cleaned\n$dimensionLine"
    }
}
