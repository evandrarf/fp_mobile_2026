package com.example.berbagibarang.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import java.io.File
import kotlin.math.roundToInt

enum class AmbientLightLevel {
    UNAVAILABLE,
    WAITING,
    DARK,
    MODERATE,
    BRIGHT
}

data class AmbientLightState(
    val hasSensor: Boolean,
    val lux: Float? = null,
    val level: AmbientLightLevel = AmbientLightLevel.UNAVAILABLE
) {
    val luxRounded: Int?
        get() = lux?.roundToInt()?.coerceAtLeast(0)

    val statusLabel: String
        get() = when (level) {
            AmbientLightLevel.UNAVAILABLE -> "Analisis foto aktif"
            AmbientLightLevel.WAITING -> "Membaca cahaya..."
            AmbientLightLevel.DARK -> "Cahaya redup (${luxRounded ?: 0} lux)"
            AmbientLightLevel.MODERATE -> "Cahaya cukup (${luxRounded ?: 0} lux)"
            AmbientLightLevel.BRIGHT -> "Cahaya terang (${luxRounded ?: 0} lux)"
        }

    val isLowLight: Boolean
        get() = level == AmbientLightLevel.DARK
}

enum class PhotoBrightnessLevel {
    TOO_DARK,
    SLIGHTLY_DIM,
    GOOD
}

data class PhotoBrightnessReport(
    val averageLuminance: Double, // 0.0 .. 255.0
    val level: PhotoBrightnessLevel
) {
    val brightnessPercent: Int
        get() = ((averageLuminance / 255.0) * 100.0).roundToInt().coerceIn(0, 100)

    val warningTitle: String
        get() = when (level) {
            PhotoBrightnessLevel.TOO_DARK -> "Foto Terlalu Gelap ($brightnessPercent%)"
            PhotoBrightnessLevel.SLIGHTLY_DIM -> "Foto Agak Redup ($brightnessPercent%)"
            PhotoBrightnessLevel.GOOD -> "Pencahayaan Foto Baik ($brightnessPercent%)"
        }

    val warningMessage: String
        get() = when (level) {
            PhotoBrightnessLevel.TOO_DARK ->
                "Detail barang sulit terlihat oleh AI dan calon penerima. Sebaiknya nyalakan flash/lampu lalu foto ulang."
            PhotoBrightnessLevel.SLIGHTLY_DIM ->
                "Foto agak gelap. Pastikan warna dan kondisi barang tetap terlihat jelas sebelum diunggah."
            PhotoBrightnessLevel.GOOD ->
                "Pencahayaan foto sudah cukup jelas untuk analisis AI."
        }

    val shouldWarn: Boolean
        get() = level != PhotoBrightnessLevel.GOOD
}

/**
 * Mengelola Android Hardware Ambient Light Sensor (`Sensor.TYPE_LIGHT`, satuan lux)
 * dengan batch latency 0 (respons instan) serta analisis kecerahan (perceptual luminance) foto.
 */
object LightSensorManager {
    const val LOW_LIGHT_LUX_THRESHOLD = 40f
    const val BRIGHT_LIGHT_LUX_THRESHOLD = 150f

    const val PHOTO_TOO_DARK_LUMINANCE = 65.0
    const val PHOTO_DIM_LUMINANCE = 95.0

    fun classifyLux(lux: Float): AmbientLightLevel = when {
        lux < LOW_LIGHT_LUX_THRESHOLD -> AmbientLightLevel.DARK
        lux < BRIGHT_LIGHT_LUX_THRESHOLD -> AmbientLightLevel.MODERATE
        else -> AmbientLightLevel.BRIGHT
    }

    fun classifyLuminance(averageLuminance: Double): PhotoBrightnessLevel = when {
        averageLuminance < PHOTO_TOO_DARK_LUMINANCE -> PhotoBrightnessLevel.TOO_DARK
        averageLuminance < PHOTO_DIM_LUMINANCE -> PhotoBrightnessLevel.SLIGHTLY_DIM
        else -> PhotoBrightnessLevel.GOOD
    }

    fun perceptualLuminance(r: Int, g: Int, b: Int): Double {
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    /**
     * Mendaftarkan listener `Sensor.TYPE_LIGHT` secara real-time dengan `maxReportLatencyUs = 0`
     * agar pembacaan awal dan perubahan cahaya langsung diterima tanpa buffering.
     */
    fun observeAmbientLight(
        context: Context,
        onUpdate: (AmbientLightState) -> Unit
    ): () -> Unit {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

        if (sensorManager == null || lightSensor == null) {
            onUpdate(AmbientLightState(hasSensor = false, lux = null, level = AmbientLightLevel.UNAVAILABLE))
            return {}
        }

        // Beri tahu UI segera bahwa sensor hardware tersedia sambil menunggu nilai lux pertama
        onUpdate(AmbientLightState(hasSensor = true, lux = null, level = AmbientLightLevel.WAITING))

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val lux = event?.values?.firstOrNull() ?: return
                if (!lux.isFinite() || lux < 0f) return
                onUpdate(
                    AmbientLightState(
                        hasSensor = true,
                        lux = lux,
                        level = classifyLux(lux)
                    )
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = runCatching {
            sensorManager.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_UI, 0)
        }.getOrDefault(false)

        if (!registered) {
            onUpdate(AmbientLightState(hasSensor = false, lux = null, level = AmbientLightLevel.UNAVAILABLE))
            return {}
        }

        return {
            runCatching { sensorManager.unregisterListener(listener) }
        }
    }

    /** Menganalisis tingkat kecerahan rata-rata foto dari [File]. */
    fun analyzePhotoFile(file: File): PhotoBrightnessReport? {
        val bitmap = decodeSampledBitmap(file) ?: return null
        return try {
            analyzeBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /** Menganalisis tingkat kecerahan rata-rata foto dari [Uri] galeri. */
    fun analyzePhotoUri(context: Context, uri: Uri): PhotoBrightnessReport? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetMax = 128)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null
        return try {
            analyzeBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeSampledBitmap(file: File): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, targetMax = 128)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun computeInSampleSize(width: Int, height: Int, targetMax: Int): Int {
        var sample = 1
        val longest = maxOf(width, height)
        if (longest <= 0) return 1
        while (longest / (sample * 2) >= targetMax) {
            sample *= 2
        }
        return sample
    }

    private fun analyzeBitmap(bitmap: Bitmap): PhotoBrightnessReport {
        val softwareBmp = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val scaled = Bitmap.createScaledBitmap(softwareBmp, 48, 48, true)
        val pixels = IntArray(48 * 48)
        scaled.getPixels(pixels, 0, 48, 0, 0, 48, 48)
        if (scaled !== softwareBmp) scaled.recycle()
        if (softwareBmp !== bitmap) softwareBmp.recycle()

        var sum = 0.0
        for (px in pixels) {
            sum += perceptualLuminance(Color.red(px), Color.green(px), Color.blue(px))
        }
        val avg = if (pixels.isNotEmpty()) sum / pixels.size else 128.0
        return PhotoBrightnessReport(
            averageLuminance = avg,
            level = classifyLuminance(avg)
        )
    }
}
