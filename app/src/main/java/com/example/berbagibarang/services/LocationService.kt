package com.example.berbagibarang.services

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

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