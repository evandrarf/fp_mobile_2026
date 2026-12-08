package com.example.berbagibarang

import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.services.AmbientLightLevel
import com.example.berbagibarang.services.DepthSensorManager
import com.example.berbagibarang.services.DimensionMeasurement
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.ExternalIntentHelper
import com.example.berbagibarang.services.LightSensorManager
import com.example.berbagibarang.services.PhotoBrightnessLevel
import com.example.berbagibarang.services.PhotoBrightnessReport
import com.example.berbagibarang.services.formatAudioDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DistanceUtilsTest {

    @Test
    fun calculateDistanceKm_sameCoordinates_isZero() {
        val dist = DistanceUtils.calculateDistanceKm(-6.2088, 106.8456, -6.2088, 106.8456)
        assertEquals(0.0, dist, 0.0001)
    }

    @Test
    fun calculateDistanceKm_monasToBundaranHI_approxTwoKm() {
        // Monas (-6.1754, 106.8272) ke Bundaran HI (-6.1950, 106.8230) ~ 2.2 km
        val dist = DistanceUtils.calculateDistanceKm(-6.1754, 106.8272, -6.1950, 106.8230)
        assertTrue("Expected ~2.2 km, got $dist", dist in 2.0..2.5)
    }

    @Test
    fun formatDistance_formatsMetersAndKilometers() {
        assertEquals("< 10 m dari lokasi Anda", DistanceUtils.formatDistance(0.004))
        assertEquals("350 m dari lokasi Anda", DistanceUtils.formatDistance(0.35))
        assertEquals("1.2 km dari lokasi Anda", DistanceUtils.formatDistance(1.23))
    }

    @Test
    fun normalizeWhatsappNumber_handlesIndonesianFormats() {
        assertEquals("6281234567890", ExternalIntentHelper.normalizeWhatsappNumber("0812-3456-7890"))
        assertEquals("6281234567890", ExternalIntentHelper.normalizeWhatsappNumber("+62 812 3456 7890"))
        assertEquals("6281234567890", ExternalIntentHelper.normalizeWhatsappNumber("81234567890"))
        assertNull(ExternalIntentHelper.normalizeWhatsappNumber(""))
        assertNull(ExternalIntentHelper.normalizeWhatsappNumber("123"))
        assertNull(ExternalIntentHelper.normalizeWhatsappNumber(null))
    }

    @Test
    fun itemHelpers_statusAndAreaLabels() {
        val available = Item(
            id = "1",
            title = "Jaket Hangat",
            category = "Pakaian",
            photoUrl = "https://example.com/a.jpg",
            latitude = -6.2,
            longitude = 106.8,
            kelurahan = "Keputih",
            kecamatan = "Sukolilo",
            donorId = "donor-1",
            status = Item.STATUS_TERSEDIA
        )
        assertTrue(available.isAvailable)
        assertEquals("Tersedia", available.statusLabel)
        assertEquals("Keputih, Sukolilo", available.areaLabel)

        val donated = available.copy(status = Item.STATUS_SUDAH_DIDONASIKAN)
        assertFalse(donated.isAvailable)
        assertEquals("Sudah Didonasikan", donated.statusLabel)
    }

    @Test
    fun extractStoragePath_parsesSupabasePublicUrlsOnly() {
        assertEquals(
            "uid-123/1710000000.jpg",
            ItemRepository.extractStoragePath("https://abc.supabase.co/storage/v1/object/public/item-photos/uid-123/1710000000.jpg")
        )
        assertEquals(
            "items/uid-123/1710000000.jpg",
            ItemRepository.extractStoragePath("https://abc.supabase.co/storage/v1/object/public/item-photos/items/uid-123/1710000000.jpg?t=1")
        )
        assertNull(ItemRepository.extractStoragePath("https://images.unsplash.com/photo-123"))
    }

    @Test
    fun dimensionMeasurement_formatsAndReplacesExistingLine() {
        val dims = DimensionMeasurement(lengthCm = 65.2, widthCm = 45.0, heightCm = 80.4, sourceLabel = "Depth/ToF")
        assertEquals("65 × 45 × 80 cm (P×L×T)", dims.formattedDimensions())
        assertEquals("Perkiraan dimensi (Depth/ToF): 65 × 45 × 80 cm (P×L×T)", dims.toDescriptionLine())

        val merged = DepthSensorManager.mergeIntoDescription(
            existingDescription = "Kursi kayu kokoh.\nPerkiraan dimensi (Manual): 50 cm",
            dimensionLine = dims.toDescriptionLine()
        )
        assertEquals(
            "Kursi kayu kokoh.\nPerkiraan dimensi (Depth/ToF): 65 × 45 × 80 cm (P×L×T)",
            merged
        )
    }

    @Test
    fun lightSensorManager_classifiesLuxAndPhotoLuminance() {
        assertEquals(AmbientLightLevel.DARK, LightSensorManager.classifyLux(12f))
        assertEquals(AmbientLightLevel.MODERATE, LightSensorManager.classifyLux(80f))
        assertEquals(AmbientLightLevel.BRIGHT, LightSensorManager.classifyLux(300f))

        assertEquals(PhotoBrightnessLevel.TOO_DARK, LightSensorManager.classifyLuminance(35.0))
        assertEquals(PhotoBrightnessLevel.SLIGHTLY_DIM, LightSensorManager.classifyLuminance(80.0))
        assertEquals(PhotoBrightnessLevel.GOOD, LightSensorManager.classifyLuminance(150.0))

        assertEquals(0.0, LightSensorManager.perceptualLuminance(0, 0, 0), 0.01)
        assertEquals(255.0, LightSensorManager.perceptualLuminance(255, 255, 255), 0.01)

        val darkReport = PhotoBrightnessReport(averageLuminance = 51.0, level = PhotoBrightnessLevel.TOO_DARK)
        assertTrue(darkReport.shouldWarn)
        assertEquals(20, darkReport.brightnessPercent)

        assertEquals("0:00", formatAudioDuration(0))
        assertEquals("0:07", formatAudioDuration(7))
        assertEquals("1:05", formatAudioDuration(65))
    }
}
