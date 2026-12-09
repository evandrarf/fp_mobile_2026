package com.example.berbagibarang.ui.map

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.berbagibarang.services.ExternalIntentHelper
import com.example.berbagibarang.services.LiveLocationTracker
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.ManeuverType
import com.example.berbagibarang.services.NavigationDestination
import com.example.berbagibarang.services.NavigationRoute
import com.example.berbagibarang.services.RouteNavigationService
import com.example.berbagibarang.services.RouteStep
import com.example.berbagibarang.services.TravelMode
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.services.VoiceGuidanceEngine
import com.example.berbagibarang.ui.components.MapCameraAction
import com.example.berbagibarang.ui.components.OsmRouteNavigationMap
import com.example.berbagibarang.ui.theme.BrandGreen
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

/**
 * Penampung sementara tujuan navigasi agar layar rute dapat dibuka instan dari Peta atau Detail Barang.
 */
object NavigationTargetStore {
    var pendingDestination: NavigationDestination? = null
}

@Composable
fun RouteNavigationScreen(
    destination: NavigationDestination,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val locationService = remember(context) { LocationService(context) }
    val liveTracker = remember(context) { LiveLocationTracker(context) }
    val voiceEngine = remember(context) { VoiceGuidanceEngine(context) }

    val liveFix by liveTracker.location.collectAsState()
    var initialLocation by remember { mutableStateOf<UserCoordinates?>(LocationService.cachedCoordinates) }
    val currentUserLocation: UserCoordinates? = liveFix?.coordinates ?: initialLocation

    var hasLocationPermission by remember { mutableStateOf(locationService.hasLocationPermission()) }
    var travelMode by remember { mutableStateOf(TravelMode.DRIVING) }
    var route by remember { mutableStateOf<NavigationRoute?>(null) }
    var isLoadingRoute by remember { mutableStateOf(false) }
    var routeError by remember { mutableStateOf<String?>(null) }

    var isGuiding by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var followUser by remember { mutableStateOf(false) }
    var showStepsSheet by remember { mutableStateOf(false) }
    var activeStepIndex by remember { mutableIntStateOf(0) }
    var hasArrived by remember { mutableStateOf(false) }
    var lastRerouteAtMs by remember { mutableLongStateOf(0L) }

    var cameraTrigger by remember { mutableIntStateOf(0) }
    var cameraAction by remember { mutableStateOf<MapCameraAction?>(null) }

    val destinationCoords = remember(destination) {
        UserCoordinates(destination.latitude, destination.longitude)
    }

    fun triggerCamera(action: MapCameraAction) {
        cameraAction = action
        cameraTrigger += 1
    }

    fun fitFullRoute(currentRoute: NavigationRoute?) {
        followUser = false
        val pts = buildList {
            currentRoute?.polylinePoints?.forEach { add(GeoPoint(it.lat, it.lng)) }
            if (isEmpty()) {
                currentUserLocation?.let { add(GeoPoint(it.lat, it.lng)) }
                add(GeoPoint(destination.latitude, destination.longitude))
            }
        }
        if (pts.isNotEmpty()) {
            triggerCamera(MapCameraAction.FitPoints(pts))
        }
    }

    fun loadRoute(origin: UserCoordinates, mode: TravelMode, announceReroute: Boolean = false) {
        scope.launch {
            isLoadingRoute = true
            routeError = null
            try {
                val computed = RouteNavigationService.fetchRoute(
                    origin = origin,
                    destination = destinationCoords,
                    mode = mode
                )
                route = computed
                activeStepIndex = if (computed.steps.size > 1) 1 else 0
                hasArrived = RouteNavigationService.distanceMeters(origin, destinationCoords) <= 25.0
                if (announceReroute && isGuiding) {
                    val firstInstruction = computed.steps.getOrNull(activeStepIndex)?.instruction.orEmpty()
                    voiceEngine.speak(
                        text = "Rute diperbarui. $firstInstruction",
                        dedupeKey = "reroute_${System.currentTimeMillis() / 5000}",
                        enabled = voiceEnabled
                    )
                } else if (!isGuiding) {
                    fitFullRoute(computed)
                }
            } catch (e: Exception) {
                routeError = e.message ?: "Gagal menghitung rute jalan."
            } finally {
                isLoadingRoute = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.any { it }
        hasLocationPermission = granted
        if (granted) {
            liveTracker.start()
            scope.launch {
                val coords = locationService.getCurrentCoordinates()
                if (coords != null) {
                    initialLocation = coords
                    loadRoute(coords, travelMode)
                } else {
                    routeError = "GPS belum mendapatkan posisi. Pastikan layanan lokasi aktif."
                }
            }
        } else {
            routeError = "Izin lokasi diperlukan untuk menghitung rute dari posisi Anda."
        }
    }

    // Jaga layar tetap menyala saat pengarahan live aktif
    DisposableEffect(isGuiding, view) {
        val prev = view.keepScreenOn
        if (isGuiding) view.keepScreenOn = true
        onDispose { view.keepScreenOn = prev }
    }

    // Bersihkan GPS tracker & TTS saat layar ditutup
    DisposableEffect(Unit) {
        if (hasLocationPermission) {
            liveTracker.start()
        }
        onDispose {
            liveTracker.stop()
            voiceEngine.shutdown()
        }
    }

    // Muat lokasi & rute awal saat layar dibuka atau mode perjalanan diubah
    LaunchedEffect(travelMode, hasLocationPermission) {
        if (!hasLocationPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return@LaunchedEffect
        }
        liveTracker.start()
        val origin = currentUserLocation ?: locationService.getCurrentCoordinates()?.also {
            initialLocation = it
        }
        if (origin != null) {
            loadRoute(origin, travelMode)
        } else {
            routeError = "Menunggu sinyal GPS... Ketuk Coba Lagi jika lokasi sudah aktif."
        }
    }

    // Hitung ulang rute otomatis jika GPS baru pertama kali masuk sementara rute masih kosong
    LaunchedEffect(liveFix) {
        val fix = liveFix ?: return@LaunchedEffect
        if (route == null && !isLoadingRoute && hasLocationPermission) {
            loadRoute(fix.coordinates, travelMode)
            return@LaunchedEffect
        }

        val currentRoute = route ?: return@LaunchedEffect
        if (!isGuiding) return@LaunchedEffect

        // 1. Cek kedatangan di tujuan
        val distToDest = RouteNavigationService.distanceMeters(fix.coordinates, destinationCoords)
        if (distToDest <= 25.0 && !hasArrived) {
            hasArrived = true
            activeStepIndex = currentRoute.steps.lastIndex.coerceAtLeast(0)
            voiceEngine.speak(
                text = "Anda telah tiba di lokasi tujuan, ${destination.title}.",
                dedupeKey = "arrived",
                enabled = voiceEnabled
            )
            return@LaunchedEffect
        }

        // 2. Progres langkah belokan otomatis
        val nextIdx = RouteNavigationService.resolveActiveStepIndex(
            userPos = fix.coordinates,
            route = currentRoute,
            currentIndex = activeStepIndex
        )
        if (nextIdx != activeStepIndex) {
            activeStepIndex = nextIdx
            val step = currentRoute.steps.getOrNull(nextIdx)
            if (step != null) {
                val distStep = RouteNavigationService.distanceMeters(fix.coordinates, step.location)
                val spoken = if (step.maneuverType == ManeuverType.ARRIVE || distStep < 35.0) {
                    step.instruction
                } else {
                    "Dalam ${RouteNavigationService.formatDistanceMeters(distStep)}, ${step.instruction}"
                }
                voiceEngine.speak(spoken, dedupeKey = "step_$nextIdx", enabled = voiceEnabled)
            }
        } else {
            // Pengingat suara saat mendekati belokan berikutnya (<= 65 m)
            val currentStep = currentRoute.steps.getOrNull(activeStepIndex)
            if (currentStep != null && currentStep.maneuverType != ManeuverType.DEPART) {
                val distToTurn = RouteNavigationService.distanceMeters(fix.coordinates, currentStep.location)
                if (distToTurn in 25.0..65.0) {
                    voiceEngine.speak(
                        text = "Sebentar lagi, ${currentStep.instruction}",
                        dedupeKey = "approach_$activeStepIndex",
                        enabled = voiceEnabled
                    )
                }
            }
        }

        // 3. Auto-reroute jika keluar jalur > 65 meter (dibatasi tiap 12 detik)
        val offRouteDist = RouteNavigationService.distanceToPolylineMeters(
            point = fix.coordinates,
            polyline = currentRoute.polylinePoints
        )
        val nowMs = SystemClock.elapsedRealtime()
        if (offRouteDist > 65.0 && !isLoadingRoute && (nowMs - lastRerouteAtMs) > 12_000L) {
            lastRerouteAtMs = nowMs
            loadRoute(fix.coordinates, travelMode, announceReroute = true)
        }
    }

    val activeStep = route?.steps?.getOrNull(activeStepIndex)
    val nextStepPreview = route?.steps?.getOrNull(activeStepIndex + 1)

    val distanceToActiveTurnMeters: Double? = remember(currentUserLocation, activeStep) {
        if (currentUserLocation != null && activeStep != null) {
            RouteNavigationService.distanceMeters(currentUserLocation, activeStep.location)
        } else {
            activeStep?.distanceMeters
        }
    }

    val remainingMeters = remember(currentUserLocation, route, activeStepIndex) {
        route?.let {
            RouteNavigationService.estimateRemainingMeters(currentUserLocation, it, activeStepIndex)
        }
    }

    val remainingSeconds = remember(remainingMeters, route) {
        val r = route
        val rem = remainingMeters
        if (r != null && rem != null) {
            RouteNavigationService.estimateRemainingSeconds(rem, r)
        } else null
    }

    val effectiveBearing: Float? = remember(liveFix, activeStep) {
        when {
            liveFix?.hasBearing == true -> liveFix?.bearing
            liveFix != null && activeStep != null -> RouteNavigationService.computeBearingDegrees(
                liveFix!!.coordinates,
                activeStep.location
            )
            else -> null
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Peta Rute Interaktif Full-Screen
            OsmRouteNavigationMap(
                destinationLat = destination.latitude,
                destinationLng = destination.longitude,
                destinationTitle = destination.title,
                userLocation = currentUserLocation,
                userBearing = effectiveBearing,
                routePoints = route?.polylinePoints.orEmpty(),
                activeStepLocation = activeStep?.location,
                isGuiding = isGuiding,
                followUser = followUser,
                cameraAction = cameraTrigger to cameraAction,
                onUserDraggedMap = { followUser = false },
                modifier = Modifier.fillMaxSize()
            )

            // HEADER ATAS: Preview Mode vs Turn-by-Turn Guidance Banner
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isGuiding && activeStep != null) {
                    TurnByTurnGuidanceBanner(
                        step = activeStep,
                        nextStep = nextStepPreview,
                        distanceMeters = distanceToActiveTurnMeters ?: activeStep.distanceMeters,
                        hasArrived = hasArrived,
                        isRecalculating = isLoadingRoute,
                        voiceEnabled = voiceEnabled,
                        onToggleVoice = {
                            voiceEnabled = !voiceEnabled
                            if (!voiceEnabled) voiceEngine.stopSpeaking()
                        },
                        onClose = onBack
                    )
                } else {
                    RoutePreviewTopBar(
                        destination = destination,
                        selectedMode = travelMode,
                        isLoading = isLoadingRoute,
                        onModeChange = { mode ->
                            if (travelMode != mode) {
                                travelMode = mode
                            }
                        },
                        onBack = onBack
                    )
                }
            }

            // KONTROL FLOATING KANAN (Suara, Ikuti GPS, Fit Rute, Buka Google Maps)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isGuiding) {
                    SmallFloatingActionButton(
                        onClick = {
                            voiceEnabled = !voiceEnabled
                            if (!voiceEnabled) voiceEngine.stopSpeaking()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    if (voiceEnabled) "Panduan suara aktif" else "Panduan suara dimatikan"
                                )
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Icon(
                            imageVector = if (voiceEnabled) Icons.AutoMirrored.Filled.VolumeUp
                            else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Panduan suara"
                        )
                    }
                }

                SmallFloatingActionButton(
                    onClick = { fitFullRoute(route) },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Icon(Icons.Default.ZoomOutMap, contentDescription = "Lihat seluruh rute")
                }

                SmallFloatingActionButton(
                    onClick = {
                        val loc = currentUserLocation
                        if (loc != null) {
                            followUser = true
                            triggerCamera(
                                MapCameraAction.CenterOn(
                                    loc.lat,
                                    loc.lng,
                                    zoom = if (isGuiding) 17.5 else 15.8
                                )
                            )
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    containerColor = if (followUser) BrandGreen else MaterialTheme.colorScheme.surface
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = "Ikuti lokasi saya",
                        tint = if (followUser) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }

                SmallFloatingActionButton(
                    onClick = {
                        ExternalIntentHelper.openGoogleMapsNavigation(
                            context = context,
                            latitude = destination.latitude,
                            longitude = destination.longitude,
                            label = destination.title
                        ).onFailure { err ->
                            scope.launch {
                                snackbarHostState.showSnackbar(err.message ?: "Gagal membuka Google Maps.")
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Buka di Google Maps")
                }
            }

            // PANEL BAWAH: Ringkasan ETA, Daftar Arah Belokan, & CTA Mulai/Hentikan Pengarahan
            Surface(
                shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Handle bar visual
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )

                    when {
                        isLoadingRoute && route == null -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.4.dp,
                                    color = BrandGreen
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "Menghitung rute terbaik (${travelMode.label})...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        routeError != null && route == null -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = routeError ?: "Rute tidak dapat dimuat.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (hasLocationPermission) {
                                                scope.launch {
                                                    val origin = currentUserLocation
                                                        ?: locationService.getCurrentCoordinates()
                                                    if (origin != null) {
                                                        initialLocation = origin
                                                        loadRoute(origin, travelMode)
                                                    } else {
                                                        snackbarHostState.showSnackbar("GPS belum ditemukan.")
                                                    }
                                                }
                                            } else {
                                                permissionLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.weight(1f).height(46.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Coba Lagi")
                                    }
                                    Button(
                                        onClick = {
                                            ExternalIntentHelper.openGoogleMapsNavigation(
                                                context = context,
                                                latitude = destination.latitude,
                                                longitude = destination.longitude,
                                                label = destination.title
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.weight(1.2f).height(46.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Google Maps")
                                    }
                                }
                            }
                        }

                        route != null -> {
                            val activeRoute = route!!
                            val remDist = remainingMeters ?: activeRoute.totalDistanceMeters
                            val remSec = remainingSeconds ?: activeRoute.totalDurationSeconds

                            // Baris Metrik Utama: Durasi · Jarak · ETA
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (hasArrived) "Tiba!" else RouteNavigationService.formatDurationIndonesian(remSec),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BrandGreen
                                        )
                                        Text(
                                            text = "· ${RouteNavigationService.formatDistanceMeters(remDist)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = if (hasArrived) {
                                            "Anda berada di sekitar ${destination.title}"
                                        } else {
                                            "Tiba sekitar ${RouteNavigationService.formatEtaClock(remSec)} · ${destination.areaLabel}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Toggle Daftar Langkah Belokan
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { showStepsSheet = !showStepsSheet }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${activeRoute.steps.size} arah",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(
                                            imageVector = if (showStepsSheet) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                            contentDescription = "Daftar arah",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            // Daftar Arah Belokan (Expandable)
                            AnimatedVisibility(
                                visible = showStepsSheet,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 220.dp),
                                        contentPadding = PaddingValues(vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(activeRoute.steps, key = { it.index }) { step ->
                                            val isCurrent = isGuiding && step.index == activeStepIndex
                                            val isDone = isGuiding && step.index < activeStepIndex
                                            RouteStepRow(
                                                step = step,
                                                isCurrent = isCurrent,
                                                isDone = isDone,
                                                onClick = {
                                                    followUser = false
                                                    triggerCamera(
                                                        MapCameraAction.CenterOn(
                                                            step.location.lat,
                                                            step.location.lng,
                                                            zoom = 17.5
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                }
                            }

                            // Tombol Aksi Utama: Mulai / Hentikan Pengarahan Live
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isGuiding) {
                                    Button(
                                        onClick = {
                                            isGuiding = false
                                            followUser = false
                                            voiceEngine.stopSpeaking()
                                            fitFullRoute(activeRoute)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFEF4444),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f).height(50.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Hentikan Pengarahan", fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Button(
                                        onClick = {
                                            isGuiding = true
                                            followUser = true
                                            showStepsSheet = false
                                            hasArrived = false
                                            voiceEngine.resetHistory()
                                            val startIdx = if (activeRoute.steps.size > 1) 1 else 0
                                            activeStepIndex = startIdx
                                            val firstStep = activeRoute.steps.getOrNull(startIdx)
                                            if (firstStep != null) {
                                                voiceEngine.speak(
                                                    text = "Memulai pengarahan menuju ${destination.title}. ${firstStep.instruction}",
                                                    dedupeKey = "start_guidance",
                                                    enabled = voiceEnabled
                                                )
                                            }
                                            currentUserLocation?.let { loc ->
                                                triggerCamera(MapCameraAction.CenterOn(loc.lat, loc.lng, zoom = 17.5))
                                            }
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BrandGreen,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f).height(50.dp)
                                    ) {
                                        Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Mulai Pengarahan", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutePreviewTopBar(
    destination: NavigationDestination,
    selectedMode: TravelMode,
    isLoading: Boolean,
    onModeChange: (TravelMode) -> Unit,
    onBack: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = destination.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Dari Lokasi Anda → ${destination.areaLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = BrandGreen
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TravelMode.entries.forEach { mode ->
                    val selected = mode == selectedMode
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = if (selected) null else BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onModeChange(mode) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (mode == TravelMode.DRIVING) Icons.Default.DirectionsCar
                                else Icons.AutoMirrored.Filled.DirectionsWalk,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TurnByTurnGuidanceBanner(
    step: RouteStep,
    nextStep: RouteStep?,
    distanceMeters: Double,
    hasArrived: Boolean,
    isRecalculating: Boolean,
    voiceEnabled: Boolean,
    onToggleVoice: () -> Unit,
    onClose: () -> Unit
) {
    val bannerBg = if (hasArrived) BrandGreen else Color(0xFF111827)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = bannerBg,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Ikon Manuver Besar
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (hasArrived) Icons.Default.CheckCircle else maneuverIcon(step.maneuverType),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isRecalculating -> "Menghitung ulang rute..."
                            hasArrived -> "Anda Telah Tiba"
                            else -> RouteNavigationService.formatDistanceMeters(distanceMeters)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = step.instruction,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onToggleVoice,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = if (voiceEnabled) Icons.AutoMirrored.Filled.VolumeUp
                            else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Suara pengarahan",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (!hasArrived && nextStep != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF1F2937).copy(alpha = 0.94f),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Berikutnya",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                    Icon(
                        imageVector = maneuverIcon(nextStep.maneuverType),
                        contentDescription = null,
                        tint = BrandGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = nextStep.instruction,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteStepRow(
    step: RouteStep,
    isCurrent: Boolean,
    isDone: Boolean,
    onClick: () -> Unit
) {
    val bgColor = if (isCurrent) BrandGreen.copy(alpha = 0.12f) else Color.Transparent
    val alpha = if (isDone) 0.45f else 1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (isCurrent) BrandGreen
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = maneuverIcon(step.maneuverType),
                contentDescription = null,
                tint = if (isCurrent) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.instruction,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (step.distanceMeters > 0) {
                Text(
                    text = RouteNavigationService.formatDistanceMeters(step.distanceMeters),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
                )
            }
        }
    }
}

private fun maneuverIcon(type: ManeuverType): ImageVector = when (type) {
    ManeuverType.DEPART -> Icons.Default.Navigation
    ManeuverType.STRAIGHT -> Icons.Default.Straight
    ManeuverType.SLIGHT_LEFT -> Icons.Default.TurnSlightLeft
    ManeuverType.LEFT -> Icons.Default.TurnLeft
    ManeuverType.SHARP_LEFT -> Icons.Default.TurnSharpLeft
    ManeuverType.SLIGHT_RIGHT -> Icons.Default.TurnSlightRight
    ManeuverType.RIGHT -> Icons.Default.TurnRight
    ManeuverType.SHARP_RIGHT -> Icons.Default.TurnSharpRight
    ManeuverType.UTURN -> Icons.Default.UTurnLeft
    ManeuverType.ROUNDABOUT -> Icons.Default.RoundaboutRight
    ManeuverType.ARRIVE -> Icons.Default.Flag
}
