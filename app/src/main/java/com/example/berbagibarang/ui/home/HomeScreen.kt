package com.example.berbagibarang.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.CategoryBadge
import com.example.berbagibarang.ui.components.StatusBadge
import kotlinx.coroutines.launch

private enum class FeedSortMode { TERBARU, TERDEKAT }

private const val CATEGORY_ALL = "Semua"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onItemClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var selectedCategory by rememberSaveable { mutableStateOf(CATEGORY_ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortMode by rememberSaveable { mutableStateOf(FeedSortMode.TERBARU) }
    var onlyAvailable by rememberSaveable { mutableStateOf(false) }

    var userLocation by remember { mutableStateOf<UserCoordinates?>(null) }
    var isFetchingLocation by remember { mutableStateOf(false) }

    val filterCategories = remember { listOf(CATEGORY_ALL) + Item.CATEGORIES }

    fun loadItems(showRefreshing: Boolean = false) {
        scope.launch {
            if (showRefreshing) isRefreshing = true else if (items.isEmpty()) isLoading = true
            errorMessage = null
            try {
                items = ItemRepository.fetchItems()
            } catch (e: Exception) {
                errorMessage = e.message ?: "Gagal memuat daftar barang donasi."
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun fetchUserLocation(switchToNearestOnSuccess: Boolean = false) {
        scope.launch {
            isFetchingLocation = true
            try {
                val coords = locationService.getCurrentCoordinates()
                if (coords != null) {
                    userLocation = coords
                    if (switchToNearestOnSuccess) {
                        sortMode = FeedSortMode.TERDEKAT
                    }
                } else {
                    snackbarHostState.showSnackbar("Lokasi GPS belum terbaca. Pastikan GPS aktif.")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.message ?: "Gagal mengambil lokasi GPS.")
            } finally {
                isFetchingLocation = false
            }
        }
    }

    var pendingSortNearest by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchUserLocation(switchToNearestOnSuccess = pendingSortNearest)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Izin lokasi ditolak. Jarak tidak dapat dihitung.")
            }
        }
        pendingSortNearest = false
    }

    fun requestLocation(forNearestSort: Boolean = false) {
        if (locationService.hasLocationPermission()) {
            fetchUserLocation(switchToNearestOnSuccess = forNearestSort)
        } else {
            pendingSortNearest = forNearestSort
            locationPermissionLauncher.launch(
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
            fetchUserLocation()
        }
    }

    // Muat ulang otomatis saat kembali dari layar Detail atau Donasi
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasInitialLoad) {
                loadItems(showRefreshing = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val displayedItems = remember(items, selectedCategory, searchQuery, sortMode, onlyAvailable, userLocation) {
        val query = searchQuery.trim().lowercase()
        val filtered = items.filter { item ->
            val matchCategory = selectedCategory == CATEGORY_ALL ||
                item.category.equals(selectedCategory, ignoreCase = true)
            val matchAvailability = !onlyAvailable || item.isAvailable
            val matchQuery = query.isBlank() ||
                item.title.lowercase().contains(query) ||
                (item.description?.lowercase()?.contains(query) == true) ||
                (item.kelurahan?.lowercase()?.contains(query) == true) ||
                (item.kecamatan?.lowercase()?.contains(query) == true)
            matchCategory && matchAvailability && matchQuery
        }

        val withDistance = filtered.map { item ->
            val distKm = userLocation?.let { loc ->
                DistanceUtils.calculateDistanceKm(loc.lat, loc.lng, item.latitude, item.longitude)
            }
            item to distKm
        }

        if (sortMode == FeedSortMode.TERDEKAT && userLocation != null) {
            withDistance.sortedBy { it.second ?: Double.MAX_VALUE }
        } else {
            withDistance
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("BerbagiBarang", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (userLocation != null) "Jelajahi donasi di sekitar Anda"
                            else "Jelajahi barang donasi terbaru",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { requestLocation() }) {
                        if (isFetchingLocation) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MyLocation,
                                contentDescription = "Perbarui Lokasi GPS",
                                tint = if (userLocation != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                    IconButton(onClick = { loadItems(showRefreshing = true) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Muat ulang")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari barang, kelurahan, atau kecamatan...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Hapus pencarian")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(10.dp))

            // Banner aktifkan GPS jika lokasi belum tersedia
            if (userLocation == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NearMe,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Aktifkan GPS untuk melihat jarak terdekat",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = { requestLocation() },
                            enabled = !isFetchingLocation
                        ) {
                            Text(if (isFetchingLocation) "Mencari..." else "Aktifkan")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Filter Kategori
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterCategories.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category) }
                    )
                }
            }

            // Bar Urutan & Status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = sortMode == FeedSortMode.TERBARU,
                    onClick = { sortMode = FeedSortMode.TERBARU },
                    label = { Text("Terbaru") }
                )
                FilterChip(
                    selected = sortMode == FeedSortMode.TERDEKAT,
                    onClick = {
                        if (userLocation != null) {
                            sortMode = FeedSortMode.TERDEKAT
                        } else {
                            requestLocation(forNearestSort = true)
                        }
                    },
                    label = { Text("Terdekat") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.NearMe,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = onlyAvailable,
                    onClick = { onlyAvailable = !onlyAvailable },
                    label = { Text("Hanya Tersedia") },
                    leadingIcon = if (onlyAvailable) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null
                )
            }

            Spacer(Modifier.height(4.dp))

            // Konten Daftar Barang
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    loadItems(showRefreshing = true)
                    if (locationService.hasLocationPermission()) {
                        fetchUserLocation()
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    isLoading && items.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "Memuat barang donasi...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    errorMessage != null && items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Gagal Memuat Data",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { loadItems() }) {
                                    Text("Coba Lagi")
                                }
                            }
                        }
                    }

                    displayedItems.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (items.isEmpty()) "Belum ada barang donasi"
                                    else "Barang tidak ditemukan",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (items.isEmpty()) {
                                        "Jadilah yang pertama mendonasikan barang bermanfaat!"
                                    } else {
                                        "Coba ubah kata kunci pencarian atau filter kategori."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (selectedCategory != CATEGORY_ALL || searchQuery.isNotBlank() || onlyAvailable) {
                                    Spacer(Modifier.height(12.dp))
                                    OutlinedButton(onClick = {
                                        selectedCategory = CATEGORY_ALL
                                        searchQuery = ""
                                        onlyAvailable = false
                                    }) {
                                        Text("Reset Filter")
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(displayedItems, key = { it.first.id }) { (item, distanceKm) ->
                                DonationItemCard(
                                    item = item,
                                    distanceKm = distanceKm,
                                    onClick = { onItemClick(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonationItemCard(
    item: Item,
    distanceKm: Double?,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .alpha(if (item.isAvailable) 1f else 0.78f),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = item.photoUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryBadge(category = item.category)
                    StatusBadge(isAvailable = item.isAvailable, label = item.statusLabel)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!item.description.isNullOrBlank()) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = item.areaLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (distanceKm != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NearMe,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = DistanceUtils.formatDistance(distanceKm),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
