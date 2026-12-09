package com.example.berbagibarang.services

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class TravelMode(val label: String) {
    DRIVING("Kendaraan"),
    WALKING("Jalan Kaki")
}

enum class ManeuverType {
    DEPART,
    STRAIGHT,
    SLIGHT_LEFT,
    LEFT,
    SHARP_LEFT,
    SLIGHT_RIGHT,
    RIGHT,
    SHARP_RIGHT,
    UTURN,
    ROUNDABOUT,
    ARRIVE
}

data class NavigationDestination(
    val title: String,
    val areaLabel: String,
    val latitude: Double,
    val longitude: Double
)

data class RouteStep(
    val index: Int,
    val instruction: String,
    val roadName: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val maneuverType: ManeuverType,
    val location: UserCoordinates
)

data class NavigationRoute(
    val mode: TravelMode,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val polylinePoints: List<UserCoordinates>,
    val steps: List<RouteStep>
)

data class LiveLocationFix(
    val lat: Double,
    val lng: Double,
    val bearing: Float = 0f,
    val hasBearing: Boolean = false,
    val accuracyMeters: Float = 0f
) {
    val coordinates: UserCoordinates get() = UserCoordinates(lat, lng)
}

/**
 * Layanan routing jalan (OSRM OpenStreetMap — gratis tanpa API key) serta utilitas
 * perhitungan jarak, langkah belokan turn-by-turn, dan deteksi keluar jalur.
 */
object RouteNavigationService {
    private val json = Json { ignoreUnknownKeys = true }

    private val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
        }
    }

    suspend fun fetchRoute(
        origin: UserCoordinates,
        destination: UserCoordinates,
        mode: TravelMode
    ): NavigationRoute = withContext(Dispatchers.IO) {
        val coordPair = String.format(
            Locale.US,
            "%.6f,%.6f;%.6f,%.6f",
            origin.lng, origin.lat, destination.lng, destination.lat
        )
        val query = "overview=full&geometries=geojson&steps=true&annotations=false"

        val candidateUrls = when (mode) {
            TravelMode.DRIVING -> listOf(
                "https://router.project-osrm.org/route/v1/driving/$coordPair?$query",
                "https://routing.openstreetmap.de/routed-car/route/v1/driving/$coordPair?$query"
            )
            TravelMode.WALKING -> listOf(
                "https://routing.openstreetmap.de/routed-foot/route/v1/driving/$coordPair?$query",
                "https://router.project-osrm.org/route/v1/foot/$coordPair?$query"
            )
        }

        var lastError: Exception? = null
        for (url in candidateUrls) {
            try {
                val response = httpClient.get(url) {
                    header("User-Agent", "BerbagiBarang/1.0 (Android)")
                    header("Accept", "application/json")
                }
                if (response.status != HttpStatusCode.OK) {
                    lastError = IllegalStateException("Server rute merespons HTTP ${response.status.value}")
                    continue
                }
                val body = response.bodyAsText()
                return@withContext parseOsrmResponse(body, mode)
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw IllegalStateException(
            lastError?.message?.takeIf { it.isNotBlank() }
                ?: "Gagal menghitung rute jalan. Periksa koneksi internet Anda."
        )
    }

    private fun parseOsrmResponse(rawJson: String, mode: TravelMode): NavigationRoute {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val code = root["code"]?.jsonPrimitive?.content.orEmpty()
        if (!code.equals("Ok", ignoreCase = true)) {
            throw IllegalStateException("Rute tidak ditemukan untuk lokasi tersebut.")
        }

        val routes = root["routes"]?.jsonArray
            ?: throw IllegalStateException("Data rute kosong.")
        val firstRoute = routes.firstOrNull()?.jsonObject
            ?: throw IllegalStateException("Rute tidak tersedia.")

        val totalDistance = firstRoute["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val totalDuration = firstRoute["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0

        val geometryCoords = firstRoute["geometry"]?.jsonObject?.get("coordinates")?.jsonArray
        val polylinePoints = buildList {
            geometryCoords?.forEach { pairEl ->
                val pair = pairEl.jsonArray
                if (pair.size >= 2) {
                    val lng = pair[0].jsonPrimitive.doubleOrNull
                    val lat = pair[1].jsonPrimitive.doubleOrNull
                    if (lat != null && lng != null) {
                        add(UserCoordinates(lat = lat, lng = lng))
                    }
                }
            }
        }

        val legs = firstRoute["legs"]?.jsonArray.orEmpty()
        val parsedSteps = mutableListOf<RouteStep>()

        legs.forEach { legEl ->
            val stepsArr = legEl.jsonObject["steps"]?.jsonArray.orEmpty()
            stepsArr.forEach { stepEl ->
                val stepObj = stepEl.jsonObject
                val dist = stepObj["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val dur = stepObj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val rawName = stepObj["name"]?.jsonPrimitive?.content.orEmpty().trim()
                val rawRef = stepObj["ref"]?.jsonPrimitive?.content.orEmpty().trim()
                val roadName = when {
                    rawName.isNotEmpty() -> rawName
                    rawRef.isNotEmpty() -> rawRef
                    else -> ""
                }

                val maneuverObj = stepObj["maneuver"]?.jsonObject
                val type = maneuverObj?.get("type")?.jsonPrimitive?.content.orEmpty()
                val modifier = maneuverObj?.get("modifier")?.jsonPrimitive?.content.orEmpty()
                val exit = maneuverObj?.get("exit")?.jsonPrimitive?.intOrNull
                val locArr = maneuverObj?.get("location")?.jsonArray
                val lng = locArr?.getOrNull(0)?.jsonPrimitive?.doubleOrNull
                    ?: polylinePoints.firstOrNull()?.lng ?: 0.0
                val lat = locArr?.getOrNull(1)?.jsonPrimitive?.doubleOrNull
                    ?: polylinePoints.firstOrNull()?.lat ?: 0.0

                val maneuverType = mapManeuverType(type, modifier)
                val instruction = translateManeuverToIndonesian(type, modifier, roadName, exit)

                parsedSteps += RouteStep(
                    index = parsedSteps.size,
                    instruction = instruction,
                    roadName = roadName,
                    distanceMeters = dist,
                    durationSeconds = dur,
                    maneuverType = maneuverType,
                    location = UserCoordinates(lat, lng)
                )
            }
        }

        if (polylinePoints.isEmpty()) {
            throw IllegalStateException("Geometri rute tidak tersedia.")
        }

        return NavigationRoute(
            mode = mode,
            totalDistanceMeters = totalDistance,
            totalDurationSeconds = totalDuration,
            polylinePoints = polylinePoints,
            steps = parsedSteps
        )
    }

    private fun mapManeuverType(type: String, modifier: String): ManeuverType {
        return when (type.lowercase(Locale.US)) {
            "depart" -> ManeuverType.DEPART
            "arrive" -> ManeuverType.ARRIVE
            "roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary" -> ManeuverType.ROUNDABOUT
            else -> when (modifier.lowercase(Locale.US)) {
                "uturn" -> ManeuverType.UTURN
                "sharp left" -> ManeuverType.SHARP_LEFT
                "left" -> ManeuverType.LEFT
                "slight left" -> ManeuverType.SLIGHT_LEFT
                "slight right" -> ManeuverType.SLIGHT_RIGHT
                "right" -> ManeuverType.RIGHT
                "sharp right" -> ManeuverType.SHARP_RIGHT
                else -> ManeuverType.STRAIGHT
            }
        }
    }

    private fun translateManeuverToIndonesian(
        type: String,
        modifier: String,
        roadName: String,
        exit: Int?
    ): String {
        val ontoRoad = if (roadName.isNotBlank()) " ke $roadName" else ""
        val onRoad = if (roadName.isNotBlank()) " di $roadName" else ""
        val t = type.lowercase(Locale.US)
        val m = modifier.lowercase(Locale.US)

        return when (t) {
            "depart" -> {
                if (roadName.isNotBlank()) "Mulai perjalanan melalui $roadName"
                else "Mulai perjalanan mengikuti rute"
            }
            "arrive" -> "Anda tiba di lokasi tujuan"
            "roundabout", "rotary", "roundabout turn" -> {
                val exitPart = if (exit != null && exit > 0) ", ambil jalan keluar ke-$exit" else ""
                "Masuk bundaran$exitPart$ontoRoad"
            }
            "exit roundabout", "exit rotary" -> "Keluar dari bundaran$ontoRoad"
            "merge" -> "Bergabung ke jalur$ontoRoad"
            "fork" -> when (m) {
                "slight left", "left" -> "Tetap di kiri pada percabangan$ontoRoad"
                "slight right", "right" -> "Tetap di kanan pada percabangan$ontoRoad"
                else -> "Lurus di percabangan$ontoRoad"
            }
            "end of road" -> when (m) {
                "left", "slight left", "sharp left" -> "Di ujung jalan, belok kiri$ontoRoad"
                "right", "slight right", "sharp right" -> "Di ujung jalan, belok kanan$ontoRoad"
                else -> "Di ujung jalan, lanjutkan$ontoRoad"
            }
            "new name", "continue" -> when (m) {
                "left" -> "Belok kiri$ontoRoad"
                "slight left" -> "Serong kiri$ontoRoad"
                "right" -> "Belok kanan$ontoRoad"
                "slight right" -> "Serong kanan$ontoRoad"
                "uturn" -> "Putar balik$ontoRoad"
                else -> "Lurus terus$onRoad"
            }
            else -> when (m) {
                "uturn" -> "Putar balik$ontoRoad"
                "sharp left" -> "Belok tajam ke kiri$ontoRoad"
                "left" -> "Belok kiri$ontoRoad"
                "slight left" -> "Serong kiri$ontoRoad"
                "slight right" -> "Serong kanan$ontoRoad"
                "right" -> "Belok kanan$ontoRoad"
                "sharp right" -> "Belok tajam ke kanan$ontoRoad"
                else -> "Lurus terus$onRoad"
            }
        }
    }

    // --- Utilitas Geometri & Format ---

    fun distanceMeters(a: UserCoordinates, b: UserCoordinates): Double {
        return DistanceUtils.calculateDistanceKm(a.lat, a.lng, b.lat, b.lng) * 1000.0
    }

    /**
     * Jarak minimum titik pengguna terhadap segmen garis polyline (dalam meter),
     * dipakai untuk mendeteksi jika pengguna keluar jalur (> 65 m).
     */
    fun distanceToPolylineMeters(point: UserCoordinates, polyline: List<UserCoordinates>): Double {
        if (polyline.isEmpty()) return Double.MAX_VALUE
        if (polyline.size == 1) return distanceMeters(point, polyline.first())

        var minDist = Double.MAX_VALUE
        // Sampling adaptif agar tetap super cepat untuk rute panjang
        val stride = max(1, polyline.size / 400)
        var i = 0
        while (i < polyline.size - 1) {
            val nextIdx = min(i + stride, polyline.size - 1)
            val d = pointToSegmentMeters(point, polyline[i], polyline[nextIdx])
            if (d < minDist) minDist = d
            i = nextIdx
        }
        return minDist
    }

    private fun pointToSegmentMeters(
        p: UserCoordinates,
        a: UserCoordinates,
        b: UserCoordinates
    ): Double {
        val latScale = 111_320.0
        val lngScale = 111_320.0 * cos(Math.toRadians(p.lat))

        val px = (p.lng - a.lng) * lngScale
        val py = (p.lat - a.lat) * latScale
        val bx = (b.lng - a.lng) * lngScale
        val by = (b.lat - a.lat) * latScale

        val lenSq = bx * bx + by * by
        val t = if (lenSq < 1e-6) 0.0 else ((px * bx + py * by) / lenSq).coerceIn(0.0, 1.0)
        val projX = t * bx
        val projY = t * by
        val dx = px - projX
        val dy = py - projY
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Menentukan langkah (step) belokan yang sedang aktif secara progresif berdasarkan posisi GPS.
     */
    fun resolveActiveStepIndex(
        userPos: UserCoordinates,
        route: NavigationRoute,
        currentIndex: Int
    ): Int {
        val steps = route.steps
        if (steps.isEmpty()) return 0
        val safeCurrent = currentIndex.coerceIn(0, steps.lastIndex)

        // Jika sudah sangat dekat dengan titik tujuan akhir, langsung lompat ke langkah tiba
        val lastStep = steps.last()
        if (distanceMeters(userPos, lastStep.location) <= 25.0) {
            return steps.lastIndex
        }

        // Jika masih di langkah Depart (0) dan sudah menjauh atau lebih dekat ke langkah 1
        if (safeCurrent == 0 && steps.size > 1) {
            val distToStart = distanceMeters(userPos, steps[0].location)
            val distToNext = distanceMeters(userPos, steps[1].location)
            if (distToStart > 20.0 || distToNext < distToStart) {
                return 1
            }
        }

        // Periksa apakah pengguna sudah mencapai manuver aktif saat ini (radius 28 m)
        if (safeCurrent < steps.lastIndex) {
            val distToCurrentManeuver = distanceMeters(userPos, steps[safeCurrent].location)
            if (safeCurrent > 0 && distToCurrentManeuver <= 28.0) {
                return safeCurrent + 1
            }
            // Cek juga apakah pengguna melewatkan satu langkah dan sudah jauh lebih dekat ke langkah berikutnya
            val nextIdx = safeCurrent + 1
            val distToNextManeuver = distanceMeters(userPos, steps[nextIdx].location)
            if (nextIdx < steps.lastIndex && distToNextManeuver <= 28.0) {
                return nextIdx + 1
            }
        }

        return safeCurrent
    }

    fun estimateRemainingMeters(
        userPos: UserCoordinates?,
        route: NavigationRoute,
        activeStepIndex: Int
    ): Double {
        if (route.steps.isEmpty()) return route.totalDistanceMeters
        val idx = activeStepIndex.coerceIn(0, route.steps.lastIndex)
        if (userPos == null) {
            return route.steps.drop(idx).sumOf { it.distanceMeters }
        }
        val distToActive = distanceMeters(userPos, route.steps[idx].location)
        val remainingAfter = if (idx < route.steps.lastIndex) {
            route.steps.drop(idx).sumOf { it.distanceMeters }
        } else {
            0.0
        }
        return if (idx == route.steps.lastIndex) distToActive else max(distToActive, remainingAfter)
    }

    fun estimateRemainingSeconds(
        remainingMeters: Double,
        route: NavigationRoute
    ): Double {
        if (route.totalDistanceMeters <= 1.0) return route.totalDurationSeconds
        val ratio = (remainingMeters / route.totalDistanceMeters).coerceIn(0.0, 1.5)
        return route.totalDurationSeconds * ratio
    }

    fun formatDistanceMeters(meters: Double): String {
        val safe = meters.coerceAtLeast(0.0)
        return when {
            safe < 15.0 -> "${safe.roundToInt()} m"
            safe < 1000.0 -> "${((safe / 5.0).roundToInt() * 5)} m"
            else -> String.format(Locale.forLanguageTag("id-ID"), "%.1f km", safe / 1000.0)
        }
    }

    fun formatDurationIndonesian(seconds: Double): String {
        val totalMinutes = max(1, (seconds / 60.0).roundToInt())
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours <= 0 -> "$totalMinutes mnt"
            mins == 0 -> "$hours jam"
            else -> "$hours jam $mins mnt"
        }
    }

    fun formatEtaClock(remainingSeconds: Double): String {
        val etaMillis = System.currentTimeMillis() + (remainingSeconds * 1000.0).toLong()
        val sdf = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID"))
        return sdf.format(Date(etaMillis))
    }

    fun computeBearingDegrees(from: UserCoordinates, to: UserCoordinates): Float {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLng = Math.toRadians(to.lng - from.lng)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }
}

/**
 * Pelacak GPS berkelanjutan (FusedLocationProviderClient) khusus mode pengarahan live.
 */
class LiveLocationTracker(private val context: Context) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private val _location = MutableStateFlow<LiveLocationFix?>(null)
    val location: StateFlow<LiveLocationFix?> = _location.asStateFlow()

    private var callback: LocationCallback? = null

    fun hasPermission(): Boolean {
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
    fun start() {
        if (callback != null || !hasPermission()) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1200L)
            .setMinUpdateDistanceMeters(2.5f)
            .build()

        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                _location.value = LiveLocationFix(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    bearing = loc.bearing,
                    hasBearing = loc.hasBearing(),
                    accuracyMeters = loc.accuracy
                )
            }
        }
        callback = cb
        runCatching {
            client.requestLocationUpdates(request, cb, Looper.getMainLooper())
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        runCatching { client.removeLocationUpdates(cb) }
    }
}

/**
 * Panduan suara turn-by-turn Bahasa Indonesia menggunakan Android TextToSpeech native.
 */
class VoiceGuidanceEngine(context: Context) {
    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady = false
    private var lastSpokenKey: String? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val idLocale = Locale.forLanguageTag("id-ID")
                val res = tts?.setLanguage(idLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.getDefault()
                }
                tts?.setSpeechRate(1.0f)
                isReady = true
            }
        }
    }

    fun speak(text: String, dedupeKey: String? = null, enabled: Boolean = true) {
        if (!enabled || !isReady || text.isBlank()) return
        if (dedupeKey != null && dedupeKey == lastSpokenKey) return
        lastSpokenKey = dedupeKey
        runCatching {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, dedupeKey ?: "nav_${System.currentTimeMillis()}")
        }
    }

    fun resetHistory() {
        lastSpokenKey = null
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        isReady = false
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
