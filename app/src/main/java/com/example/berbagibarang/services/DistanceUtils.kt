package com.example.berbagibarang.services

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object DistanceUtils {
    private const val EARTH_RADIUS_KM = 6371.0

    /**
     * Menghitung jarak garis lurus (Haversine) antara dua koordinat GPS dalam satuan kilometer.
     */
    fun calculateDistanceKm(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(radLat1) * cos(radLat2) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }

    /**
     * Memformat jarak ke teks ramah pengguna, misal:
     * - "350 m dari lokasi Anda"
     * - "1.2 km dari lokasi Anda"
     */
    fun formatDistance(distanceKm: Double): String {
        val safeKm = distanceKm.coerceAtLeast(0.0)
        return if (safeKm < 1.0) {
            val meters = (safeKm * 1000).roundToInt()
            if (meters < 10) "< 10 m dari lokasi Anda" else "$meters m dari lokasi Anda"
        } else {
            String.format(Locale.US, "%.1f km dari lokasi Anda", safeKm)
        }
    }

    /**
     * Memformat jarak singkat untuk badge, misal: "350 m" atau "1.2 km".
     */
    fun formatDistanceShort(distanceKm: Double): String {
        val safeKm = distanceKm.coerceAtLeast(0.0)
        return if (safeKm < 1.0) {
            val meters = (safeKm * 1000).roundToInt()
            if (meters < 10) "< 10 m" else "$meters m"
        } else {
            String.format(Locale.US, "%.1f km", safeKm)
        }
    }
}
