package com.example.berbagibarang

import com.example.berbagibarang.data.Item
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.ExternalIntentHelper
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
}
