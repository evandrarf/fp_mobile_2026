package com.example.berbagibarang.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.services.UserCoordinates
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

private object OsmConfig {
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val config = Configuration.getInstance()
        config.userAgentValue = "BerbagiBarang/1.0 (${appContext.packageName})"
        val basePath = File(appContext.cacheDir, "osmdroid")
        val tileCache = File(basePath, "tiles")
        if (!tileCache.exists()) tileCache.mkdirs()
        config.osmdroidBasePath = basePath
        config.osmdroidTileCache = tileCache
        initialized = true
    }
}

sealed interface MapCameraAction {
    data class CenterOn(val lat: Double, val lng: Double, val zoom: Double = 15.0) : MapCameraAction
    data class FitPoints(val points: List<GeoPoint>) : MapCameraAction
}

private const val DEFAULT_LAT = -6.2088
private const val DEFAULT_LNG = 106.8456

@Composable
fun InteractiveItemsMap(
    items: List<Item>,
    selectedItemId: String?,
    userLocation: UserCoordinates?,
    cameraAction: Pair<Int, MapCameraAction?>,
    onMarkerClick: (Item) -> Unit,
    onMapTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnMarkerClick by rememberUpdatedState(onMarkerClick)
    val latestOnMapTap by rememberUpdatedState(onMapTap)

    remember { OsmConfig.ensureInitialized(context); true }

    val availablePin = remember(context) {
        createPinDrawable(context, fillColor = 0xFF10B981.toInt(), borderColor = AndroidColor.WHITE, sizeDp = 36f)
    }
    val donatedPin = remember(context) {
        createPinDrawable(context, fillColor = 0xFF9CA3AF.toInt(), borderColor = AndroidColor.WHITE, sizeDp = 32f)
    }
    val selectedPin = remember(context) {
        createPinDrawable(context, fillColor = 0xFFEA580C.toInt(), borderColor = AndroidColor.WHITE, sizeDp = 44f)
    }
    val userDot = remember(context) {
        createUserDotDrawable(context)
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0
            maxZoomLevel = 19.5
            controller.setZoom(12.5)
            controller.setCenter(GeoPoint(DEFAULT_LAT, DEFAULT_LNG))
        }
    }

    var hasInitializedCamera by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        mapView.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    // Pemusatan kamera otomatis pertama kali saat lokasi GPS atau daftar barang tersedia
    LaunchedEffect(userLocation, items.size) {
        if (!hasInitializedCamera) {
            when {
                userLocation != null -> {
                    mapView.controller.setZoom(14.0)
                    mapView.controller.setCenter(GeoPoint(userLocation.lat, userLocation.lng))
                    hasInitializedCamera = true
                }
                items.isNotEmpty() -> {
                    val points = items.map { GeoPoint(it.latitude, it.longitude) }
                    applyFitPoints(mapView, points)
                    hasInitializedCamera = true
                }
            }
        }
    }

    // Eksekusi aksi kamera manual (FAB Lokasi Saya / Lihat Semua / Pilih Pin)
    LaunchedEffect(cameraAction.first) {
        when (val action = cameraAction.second) {
            is MapCameraAction.CenterOn -> {
                mapView.controller.animateTo(GeoPoint(action.lat, action.lng), action.zoom, 500L)
            }
            is MapCameraAction.FitPoints -> {
                if (action.points.isNotEmpty()) {
                    applyFitPoints(mapView, action.points)
                }
            }
            null -> Unit
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { view ->
            view.overlays.clear()

            // Tangkap ketukan area kosong pada peta untuk menutup kartu preview
            view.overlays.add(
                MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                        latestOnMapTap()
                        return false
                    }

                    override fun longPressHelper(p: GeoPoint?): Boolean = false
                })
            )

            // Marker posisi pengguna saat ini
            if (userLocation != null) {
                val userMarker = Marker(view).apply {
                    position = GeoPoint(userLocation.lat, userLocation.lng)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = userDot
                    title = "Lokasi Anda"
                    setInfoWindow(null)
                }
                view.overlays.add(userMarker)
            }

            // Marker pin seluruh barang donasi
            items.forEach { item ->
                val isSelected = item.id == selectedItemId
                val marker = Marker(view).apply {
                    position = GeoPoint(item.latitude, item.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = when {
                        isSelected -> selectedPin
                        item.isAvailable -> availablePin
                        else -> donatedPin
                    }
                    title = item.title
                    snippet = "${item.category} • ${item.statusLabel}"
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ ->
                        latestOnMarkerClick(item)
                        true
                    }
                }
                view.overlays.add(marker)
            }

            view.invalidate()
        }
    )
}

@Composable
fun OsmMiniMap(
    latitude: Double,
    longitude: Double,
    title: String,
    isAvailable: Boolean,
    userLocation: UserCoordinates?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember { OsmConfig.ensureInitialized(context); true }

    val pinIcon = remember(context, isAvailable) {
        val color = if (isAvailable) 0xFF10B981.toInt() else 0xFF9CA3AF.toInt()
        createPinDrawable(context, fillColor = color, borderColor = AndroidColor.WHITE, sizeDp = 38f)
    }
    val userDot = remember(context) { createUserDotDrawable(context) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            minZoomLevel = 5.0
            maxZoomLevel = 19.0
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        mapView.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    LaunchedEffect(latitude, longitude) {
        mapView.controller.setZoom(16.0)
        mapView.controller.setCenter(GeoPoint(latitude, longitude))
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { view ->
            view.overlays.clear()

            if (userLocation != null) {
                val userMarker = Marker(view).apply {
                    position = GeoPoint(userLocation.lat, userLocation.lng)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = userDot
                    setInfoWindow(null)
                }
                view.overlays.add(userMarker)
            }

            val itemMarker = Marker(view).apply {
                position = GeoPoint(latitude, longitude)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = pinIcon
                this.title = title
                setInfoWindow(null)
            }
            view.overlays.add(itemMarker)
            view.invalidate()
        }
    )
}

private fun applyFitPoints(mapView: MapView, points: List<GeoPoint>) {
    if (points.size == 1) {
        mapView.controller.animateTo(points.first(), 15.0, 450L)
        return
    }
    val box = BoundingBox.fromGeoPoints(points)
    val latSpan = (box.latNorth - box.latSouth).coerceAtLeast(0.01)
    val lonSpan = (box.lonEast - box.lonWest).coerceAtLeast(0.01)
    val padded = BoundingBox(
        (box.latNorth + latSpan * 0.2).coerceAtMost(85.0),
        (box.lonEast + lonSpan * 0.2).coerceAtMost(180.0),
        (box.latSouth - latSpan * 0.2).coerceAtLeast(-85.0),
        (box.lonWest - lonSpan * 0.2).coerceAtLeast(-180.0)
    )
    mapView.post {
        runCatching {
            mapView.zoomToBoundingBox(padded, true, 64)
        }.onFailure {
            mapView.controller.setCenter(points.first())
            mapView.controller.setZoom(13.0)
        }
    }
}

private fun createPinDrawable(
    context: Context,
    fillColor: Int,
    borderColor: Int,
    sizeDp: Float
): Drawable {
    val density = context.resources.displayMetrics.density
    val width = (sizeDp * density).toInt().coerceAtLeast(24)
    val height = (sizeDp * 1.25f * density).toInt().coerceAtLeast(30)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val cx = width / 2f
    val radius = width * 0.38f
    val cy = radius + density * 2f

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }
    canvas.drawOval(
        cx - radius * 0.55f,
        height - density * 4.5f,
        cx + radius * 0.55f,
        height - density * 1f,
        shadowPaint
    )

    val pinPath = Path().apply {
        addCircle(cx, cy, radius, Path.Direction.CW)
        moveTo(cx - radius * 0.85f, cy + radius * 0.45f)
        lineTo(cx, height - density * 3f)
        lineTo(cx + radius * 0.85f, cy + radius * 0.45f)
        close()
    }

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderColor
        style = Paint.Style.STROKE
        strokeWidth = density * 2.2f
        strokeJoin = Paint.Join.ROUND
    }
    val innerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }

    canvas.drawPath(pinPath, fillPaint)
    canvas.drawPath(pinPath, strokePaint)
    canvas.drawCircle(cx, cy, radius * 0.36f, innerDotPaint)

    return BitmapDrawable(context.resources, bitmap)
}

private fun createUserDotDrawable(context: Context): Drawable {
    val density = context.resources.displayMetrics.density
    val size = (28f * density).toInt().coerceAtLeast(24)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x442563EB
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.FILL
    }

    canvas.drawCircle(c, c, size * 0.46f, haloPaint)
    canvas.drawCircle(c, c, size * 0.28f, borderPaint)
    canvas.drawCircle(c, c, size * 0.21f, corePaint)

    return BitmapDrawable(context.resources, bitmap)
}

@Composable
fun OsmRouteNavigationMap(
    destinationLat: Double,
    destinationLng: Double,
    destinationTitle: String,
    userLocation: UserCoordinates?,
    userBearing: Float?,
    routePoints: List<UserCoordinates>,
    activeStepLocation: UserCoordinates?,
    isGuiding: Boolean,
    followUser: Boolean,
    cameraAction: Pair<Int, MapCameraAction?>,
    onUserDraggedMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnUserDragged by rememberUpdatedState(onUserDraggedMap)

    remember { OsmConfig.ensureInitialized(context); true }

    val destinationPin = remember(context) {
        createPinDrawable(context, fillColor = 0xFFEF4444.toInt(), borderColor = AndroidColor.WHITE, sizeDp = 42f)
    }
    val userDot = remember(context) { createUserDotDrawable(context) }
    val userArrow = remember(context) { createUserNavigationArrowDrawable(context) }
    val maneuverDot = remember(context) { createManeuverWaypointDrawable(context) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0
            maxZoomLevel = 19.5
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(destinationLat, destinationLng))
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                    latestOnUserDragged()
                }
                false
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        mapView.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    // Ikuti posisi GPS pengguna saat mode pengarahan aktif
    LaunchedEffect(userLocation, isGuiding, followUser) {
        if (followUser && userLocation != null) {
            val targetZoom = if (isGuiding) 17.5 else 15.5
            mapView.controller.animateTo(GeoPoint(userLocation.lat, userLocation.lng), targetZoom, 450L)
        }
    }

    // Eksekusi aksi kamera manual (Fit Rute / Recenter)
    LaunchedEffect(cameraAction.first) {
        when (val action = cameraAction.second) {
            is MapCameraAction.CenterOn -> {
                mapView.controller.animateTo(GeoPoint(action.lat, action.lng), action.zoom, 450L)
            }
            is MapCameraAction.FitPoints -> {
                if (action.points.isNotEmpty()) {
                    applyFitPoints(mapView, action.points)
                }
            }
            null -> Unit
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { view ->
            view.overlays.clear()

            val density = context.resources.displayMetrics.density

            // Garis rute jalan (outer casing putih + inner hijau khas BerbagiBarang)
            if (routePoints.size >= 2) {
                val geoPoints = routePoints.map { GeoPoint(it.lat, it.lng) }

                val casingLine = Polyline(view).apply {
                    setPoints(geoPoints)
                    outlinePaint.color = AndroidColor.WHITE
                    outlinePaint.strokeWidth = 9.5f * density
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    outlinePaint.isAntiAlias = true
                }
                view.overlays.add(casingLine)

                val mainLine = Polyline(view).apply {
                    setPoints(geoPoints)
                    outlinePaint.color = 0xFF24A841.toInt()
                    outlinePaint.strokeWidth = 6.0f * density
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    outlinePaint.strokeJoin = Paint.Join.ROUND
                    outlinePaint.isAntiAlias = true
                }
                view.overlays.add(mainLine)
            }

            // Penanda titik belokan aktif saat pengarahan live
            if (isGuiding && activeStepLocation != null) {
                val turnMarker = Marker(view).apply {
                    position = GeoPoint(activeStepLocation.lat, activeStepLocation.lng)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    icon = maneuverDot
                    setInfoWindow(null)
                }
                view.overlays.add(turnMarker)
            }

            // Pin lokasi tujuan
            val destMarker = Marker(view).apply {
                position = GeoPoint(destinationLat, destinationLng)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                icon = destinationPin
                title = destinationTitle
                setInfoWindow(null)
            }
            view.overlays.add(destMarker)

            // Marker posisi pengguna saat ini
            if (userLocation != null) {
                val userMarker = Marker(view).apply {
                    position = GeoPoint(userLocation.lat, userLocation.lng)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    if (isGuiding && userBearing != null) {
                        icon = userArrow
                        rotation = -userBearing
                    } else {
                        icon = userDot
                        rotation = 0f
                    }
                    title = "Lokasi Anda"
                    setInfoWindow(null)
                }
                view.overlays.add(userMarker)
            }

            view.invalidate()
        }
    )
}

private fun createUserNavigationArrowDrawable(context: Context): Drawable {
    val density = context.resources.displayMetrics.density
    val size = (38f * density).toInt().coerceAtLeast(32)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x382563EB
        style = Paint.Style.FILL
    }
    canvas.drawCircle(c, c, size * 0.46f, haloPaint)

    val arrowPath = Path().apply {
        moveTo(c, size * 0.14f)
        lineTo(size * 0.76f, size * 0.78f)
        lineTo(c, size * 0.62f)
        lineTo(size * 0.24f, size * 0.78f)
        close()
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeJoin = Paint.Join.ROUND
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
        style = Paint.Style.FILL
    }
    canvas.drawPath(arrowPath, strokePaint)
    canvas.drawPath(arrowPath, fillPaint)

    return BitmapDrawable(context.resources, bitmap)
}

private fun createManeuverWaypointDrawable(context: Context): Drawable {
    val density = context.resources.displayMetrics.density
    val size = (20f * density).toInt().coerceAtLeast(18)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val c = size / 2f

    val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF111827.toInt()
        style = Paint.Style.FILL
    }
    canvas.drawCircle(c, c, size * 0.45f, outer)
    canvas.drawCircle(c, c, size * 0.28f, inner)
    return BitmapDrawable(context.resources, bitmap)
}
