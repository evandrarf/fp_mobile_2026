package com.example.berbagibarang.services

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

data class UserCoordinates(
    val lat: Double,
    val lng: Double
)

data class PlaceInfo(
    val lat: Double,
    val lng: Double,
    val kelurahan: String,
    val kecamatan: String
) {
    val label: String
        get() = listOf(kelurahan, kecamatan).filter { it.isNotBlank() }.joinToString(", ")
}

class LocationService(private val context: Context) {

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinates(): UserCoordinates? {
        if (!hasLocationPermission()) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val fresh = runCatching {
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
        }.getOrNull()
        val loc = fresh ?: runCatching { client.lastLocation.await() }.getOrNull()
        return loc?.let { UserCoordinates(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission") // izin diminta di UI sebelum fungsi ini dipanggil
    suspend fun getCurrentPlace(): PlaceInfo {
        val client = LocationServices.getFusedLocationProviderClient(context)
        val loc = client
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .await()
            ?: throw Exception("Lokasi tidak ditemukan. Pastikan GPS aktif.")

        val (kel, kec) = reverseGeocode(loc.latitude, loc.longitude)
        return PlaceInfo(loc.latitude, loc.longitude, kel, kec)
    }

    private suspend fun reverseGeocode(lat: Double, lng: Double): Pair<String, String> =
        withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context, Locale.forLanguageTag("id-ID"))
                @Suppress("DEPRECATION")
                val a = geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                // Isi field alamat di Indonesia bisa beda tiap perangkat.
                // Cek hasilnya saat testing, lalu sesuaikan mapping ini.
                (a?.subLocality ?: "") to (a?.locality ?: a?.subAdminArea ?: "")
            } catch (e: Exception) {
                "" to ""
            }
        }
}