package com.example.berbagibarang.services

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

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

    companion object {
        @Volatile
        var cachedCoordinates: UserCoordinates? = null
            private set

        @Volatile
        var cachedAreaLabel: String? = null
            private set
    }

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

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinates(): UserCoordinates? {
        if (!hasLocationPermission()) return null

        val client = LocationServices.getFusedLocationProviderClient(context)

        // 1. Coba FusedLocation getCurrentLocation dengan timeout 6 detik agar tidak menggantung
        val cts = CancellationTokenSource()
        val freshFused = withTimeoutOrNull(6_000) {
            runCatching {
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                    .setMaxUpdateAgeMillis(60_000)
                    .build()
                client.getCurrentLocation(request, cts.token).await()
            }.getOrNull()
        }
        if (freshFused == null) {
            cts.cancel()
        } else {
            return saveAndReturn(freshFused)
        }

        // 2. Fallback: FusedLocation lastLocation
        val lastFused = runCatching { client.lastLocation.await() }.getOrNull()
        if (lastFused != null) {
            return saveAndReturn(lastFused)
        }

        // 3. Fallback: Android LocationManager (GPS / Network / Passive) — sangat membantu di HP Xiaomi/OPPO indoor
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm != null) {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            val bestLast = providers
                .mapNotNull { provider ->
                    runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
                }
                .maxByOrNull { it.time }
            if (bestLast != null) {
                return saveAndReturn(bestLast)
            }

            // 4. Fallback aktif Android 11+ (API 30+): LocationManager.getCurrentLocation
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val activeProvider = when {
                    runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.NETWORK_PROVIDER
                    runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.GPS_PROVIDER
                    else -> null
                }
                if (activeProvider != null) {
                    val activeLoc = withTimeoutOrNull(5_000) {
                        suspendCancellableCoroutine<Location?> { cont ->
                            val signal = android.os.CancellationSignal()
                            cont.invokeOnCancellation { signal.cancel() }
                            runCatching {
                                lm.getCurrentLocation(
                                    activeProvider,
                                    signal,
                                    ContextCompat.getMainExecutor(context)
                                ) { loc ->
                                    if (cont.isActive) cont.resume(loc)
                                }
                            }.onFailure {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    }
                    if (activeLoc != null) {
                        return saveAndReturn(activeLoc)
                    }
                }
            }
        }

        return cachedCoordinates
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentPlace(): PlaceInfo {
        if (!hasLocationPermission()) {
            throw Exception("Izin lokasi belum diberikan.")
        }
        if (!isLocationEnabled()) {
            throw Exception("GPS HP sedang mati. Aktifkan Lokasi di pengaturan cepat terlebih dahulu.")
        }
        val coords = getCurrentCoordinates()
            ?: throw Exception("Lokasi belum terbaca. Pastikan GPS aktif dan coba di dekat jendela/luar ruangan.")

        val (kel, kec) = reverseGeocode(coords.lat, coords.lng)
        return PlaceInfo(coords.lat, coords.lng, kel, kec)
    }

    suspend fun resolveAreaLabel(coords: UserCoordinates): String {
        val (kel, kec) = reverseGeocode(coords.lat, coords.lng)
        val label = listOf(kel, kec).filter { it.isNotBlank() }.joinToString(", ")
        if (label.isNotBlank()) cachedAreaLabel = label
        return label
    }

    private fun saveAndReturn(loc: Location): UserCoordinates {
        val coords = UserCoordinates(loc.latitude, loc.longitude)
        cachedCoordinates = coords
        return coords
    }

    private suspend fun reverseGeocode(lat: Double, lng: Double): Pair<String, String> =
        withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(context, Locale.forLanguageTag("id-ID"))
                @Suppress("DEPRECATION")
                val a = geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                (a?.subLocality ?: "") to (a?.locality ?: a?.subAdminArea ?: "")
            } catch (_: Exception) {
                "" to ""
            }
        }
}
