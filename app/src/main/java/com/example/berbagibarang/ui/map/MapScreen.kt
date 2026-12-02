package com.example.berbagibarang.ui.map

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.ExternalIntentHelper
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.CategoryBadge
import com.example.berbagibarang.ui.components.InteractiveItemsMap
import com.example.berbagibarang.ui.components.MapCameraAction
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.formatFriendlyError
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint

private const val MAP_CATEGORY_ALL = "Semua"

@Composable
fun MapScreen(
    onItemClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var selectedCategory by rememberSaveable { mutableStateOf(MAP_CATEGORY_ALL) }
    var onlyAvailable by rememberSaveable { mutableStateOf(true) }
    var selectedItemId by rememberSaveable { mutableStateOf<String?>(null) }

    var userLocation by remember { mutableStateOf<UserCoordinates?>(LocationService.cachedCoordinates) }
    var isFetchingLocation by remember { mutableStateOf(false) }

    var cameraTrigger by remember { mutableIntStateOf(0) }
    var cameraAction by remember { mutableStateOf<MapCameraAction?>(null) }

    val filterCategories = remember { listOf(MAP_CATEGORY_ALL) + Item.CATEGORIES }

    fun triggerCamera(action: MapCameraAction) {
        cameraAction = action
        cameraTrigger += 1
    }

    fun loadItems() {
        scope.launch {
            isLoading = true
            try {
                items = ItemRepository.fetchItems()
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(formatFriendlyError(e, "Gagal memuat lokasi barang."))
            } finally {
                isLoading = false
            }
        }
    }

    fun fetchUserLocation(centerMap: Boolean = false) {
        scope.launch {
            isFetchingLocation = true
            try {
                val coords = locationService.getCurrentCoordinates()
                if (coords != null) {
                    userLocation = coords
                    if (centerMap) {
                        triggerCamera(MapCameraAction.CenterOn(coords.lat, coords.lng, zoom = 15.0))
                    }
                } else {
                    snackbarHostState.showSnackbar("Lokasi GPS tidak ditemukan. Pastikan GPS aktif.")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.message ?: "Gagal mengambil lokasi GPS.")
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchUserLocation(centerMap = true)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Izin lokasi ditolak.")
            }
        }
    }

    fun centerToMyLocation() {
        if (locationService.hasLocationPermission()) {
            val current = userLocation
            if (current != null) {
                triggerCamera(MapCameraAction.CenterOn(current.lat, current.lng, zoom = 15.0))
            }
            fetchUserLocation(centerMap = current == null)
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    var hasInitialLoad by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        loadItems()
        hasInitialLoad = true
        if (locationService.hasLocationPermission()) {
            fetchUserLocation(centerMap = false)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasInitialLoad) {
                loadItems()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filteredItems = remember(items, selectedCategory, onlyAvailable) {
        items.filter { item ->
            val matchCat = selectedCategory == MAP_CATEGORY_ALL ||
                item.category.equals(selectedCategory, ignoreCase = true)
            val matchStatus = !onlyAvailable || item.isAvailable
            matchCat && matchStatus
        }
    }

    val selectedItem = remember(filteredItems, selectedItemId) {
        filteredItems.find { it.id == selectedItemId }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 84.dp)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Peta OpenStreetMap Interaktif
            InteractiveItemsMap(
                items = filteredItems,
                selectedItemId = selectedItem?.id,
                userLocation = userLocation,
                cameraAction = cameraTrigger to cameraAction,
                onMarkerClick = { tapped ->
                    selectedItemId = tapped.id
                    triggerCamera(MapCameraAction.CenterOn(tapped.latitude, tapped.longitude, zoom = 15.5))
                },
                onMapTap = {
                    selectedItemId = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Overlay Filter Kategori & Status di Bagian Atas
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filterCategories.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = {
                                selectedCategory = category
                                selectedItemId = null
                            },
                            label = { Text(category) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                    FilterChip(
                        selected = onlyAvailable,
                        onClick = {
                            onlyAvailable = !onlyAvailable
                            selectedItemId = null
                        },
                        label = { Text("Tersedia") },
                        shape = RoundedCornerShape(999.dp),
                        leadingIcon = if (onlyAvailable) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Indikator jumlah pin & legenda warna
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shadowElevation = 2.dp,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Memuat pin...",
                                style = MaterialTheme.typography.labelSmall
                            )
                        } else {
                            Text(
                                text = "${filteredItems.size} barang di peta",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            LegendDot(color = Color(0xFF10B981), label = "Tersedia")
                            if (!onlyAvailable) {
                                LegendDot(color = Color(0xFF9CA3AF), label = "Didonasikan")
                            }
                        }
                    }
                }
            }

            // Tombol Kontrol Peta (Fit All & Lokasi Saya — tanpa tombol refresh manual)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        val pts = buildList {
                            filteredItems.forEach { add(GeoPoint(it.latitude, it.longitude)) }
                            userLocation?.let { add(GeoPoint(it.lat, it.lng)) }
                        }
                        if (pts.isNotEmpty()) {
                            triggerCamera(MapCameraAction.FitPoints(pts))
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar("Belum ada pin barang untuk ditampilkan.")
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Icon(Icons.Default.ZoomOutMap, contentDescription = "Lihat semua pin")
                }

                SmallFloatingActionButton(
                    onClick = { centerToMyLocation() },
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ) {
                    if (isFetchingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = "Lokasi saya",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Kartu Preview Barang saat Pin Diketuk (melayang rapi di atas floating nav pill)
            AnimatedVisibility(
                visible = selectedItem != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
            ) {
                selectedItem?.let { item ->
                    val distanceKm = userLocation?.let { loc ->
                        DistanceUtils.calculateDistanceKm(loc.lat, loc.lng, item.latitude, item.longitude)
                    }
                    MapItemPreviewCard(
                        item = item,
                        distanceKm = distanceKm,
                        onDismiss = { selectedItemId = null },
                        onNavigateClick = {
                            ExternalIntentHelper.openGoogleMapsNavigation(
                                context = context,
                                latitude = item.latitude,
                                longitude = item.longitude,
                                label = item.title
                            ).onFailure { err ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(err.message ?: "Gagal membuka Google Maps.")
                                }
                            }
                        },
                        onDetailClick = { onItemClick(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MapItemPreviewCard(
    item: Item,
    distanceKm: Double?,
    onDismiss: () -> Unit,
    onNavigateClick: () -> Unit,
    onDetailClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.background)
            ) {
                AsyncImage(
                    model = item.photoUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                StatusBadge(
                    isAvailable = item.isAvailable,
                    label = item.statusLabel,
                    isPending = item.isPendingConfirmation,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(32.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.category} · ${item.areaLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (distanceKm != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = DistanceUtils.formatDistanceShort(distanceKm),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onNavigateClick,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Rute")
                }

                Button(
                    onClick = onDetailClick,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1.3f).height(46.dp)
                ) {
                    Text("Lihat Detail", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
