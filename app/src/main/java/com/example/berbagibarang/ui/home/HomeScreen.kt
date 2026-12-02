package com.example.berbagibarang.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.FriendlyErrorCard
import com.example.berbagibarang.ui.components.ShimmerDonationCard
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.UnreadRed
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.statusPendingFg
import com.example.berbagibarang.ui.theme.BrandGreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val CATEGORY_ALL = "Semua"
private const val CATEGORY_DONATED = "Sudah Didonasikan"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onItemClick: (String) -> Unit = {},
    onChatClick: () -> Unit = {},
    onOpenMap: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    val user = supabase.auth.currentUserOrNull()
    val currentUid = user?.id
    val userMeta = user?.userMetadata
    val userName = remember(user) {
        userMeta?.get("full_name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: userMeta?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")
            ?: "BerbagiBarang"
    }
    val userAvatar = remember(user) {
        userMeta?.get("avatar_url")?.jsonPrimitive?.contentOrNull
            ?: userMeta?.get("picture")?.jsonPrimitive?.contentOrNull
    }
    val userInitials = remember(userName) {
        userName.split(" ").filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercase() }.ifBlank { "BB" }
    }

    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var selectedPill by rememberSaveable { mutableStateOf(CATEGORY_ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var userLocation by remember { mutableStateOf<UserCoordinates?>(LocationService.cachedCoordinates) }
    var userAreaLabel by remember { mutableStateOf(LocationService.cachedAreaLabel) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var unreadChatCount by remember { mutableIntStateOf(0) }

    val filterPills = remember { listOf(CATEGORY_ALL) + Item.CATEGORIES + CATEGORY_DONATED }

    fun loadUnreadCount() {
        scope.launch {
            unreadChatCount = ChatRepository.fetchTotalUnreadCount()
        }
    }

    fun loadItems(showRefreshing: Boolean = false) {
        scope.launch {
            if (showRefreshing) isRefreshing = true else if (items.isEmpty()) isLoading = true
            errorMessage = null
            try {
                items = ItemRepository.fetchItems()
            } catch (e: Exception) {
                errorMessage = formatFriendlyError(e, "Gagal memuat daftar barang.")
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun fetchUserLocation(showFeedback: Boolean = false) {
        scope.launch {
            isFetchingLocation = true
            try {
                if (!locationService.isLocationEnabled()) {
                    if (showFeedback) {
                        snackbarHostState.showSnackbar("GPS HP sedang mati. Nyalakan Lokasi untuk melihat jarak.")
                    }
                    return@launch
                }
                val coords = locationService.getCurrentCoordinates()
                if (coords != null) {
                    userLocation = coords
                    val resolved = locationService.resolveAreaLabel(coords)
                    if (resolved.isNotBlank()) userAreaLabel = resolved
                } else if (showFeedback) {
                    snackbarHostState.showSnackbar("Lokasi GPS belum terbaca. Coba lagi sebentar.")
                }
            } catch (e: Exception) {
                if (showFeedback) {
                    snackbarHostState.showSnackbar(formatFriendlyError(e, "Gagal mengambil lokasi."))
                }
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchUserLocation(showFeedback = true)
        } else {
            scope.launch { snackbarHostState.showSnackbar("Izin lokasi ditolak.") }
        }
    }

    fun requestLocation() {
        if (locationService.hasLocationPermission()) {
            fetchUserLocation(showFeedback = true)
        } else {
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
        loadUnreadCount()
        hasInitialLoad = true
        if (locationService.hasLocationPermission()) {
            fetchUserLocation(showFeedback = false)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasInitialLoad) {
                loadItems(showRefreshing = false)
                loadUnreadCount()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live WebSocket untuk titik merah pesan baru
    DisposableEffect(Unit) {
        val channel = supabase.channel("home-unread-${System.currentTimeMillis()}")
        val job = scope.launch {
            runCatching {
                channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_messages"
                }.onEach {
                    loadUnreadCount()
                }.launchIn(this)
                channel.subscribe()
            }
        }
        onDispose {
            job.cancel()
            scope.launch {
                runCatching {
                    channel.unsubscribe()
                    supabase.realtime.removeChannel(channel)
                }
            }
        }
    }

    val isViewingDonated = selectedPill == CATEGORY_DONATED

    val filteredWithDistance = remember(items, selectedPill, searchQuery, userLocation) {
        val query = searchQuery.trim().lowercase()
        items.filter { item ->
            val matchStatus = if (selectedPill == CATEGORY_DONATED) item.isDonated else !item.isDonated
            val matchCategory = selectedPill == CATEGORY_ALL ||
                selectedPill == CATEGORY_DONATED ||
                item.category.equals(selectedPill, ignoreCase = true)
            val matchQuery = query.isBlank() ||
                item.title.lowercase().contains(query) ||
                (item.description?.lowercase()?.contains(query) == true) ||
                (item.kelurahan?.lowercase()?.contains(query) == true) ||
                (item.kecamatan?.lowercase()?.contains(query) == true) ||
                (item.claimedByName?.lowercase()?.contains(query) == true)
            matchStatus && matchCategory && matchQuery
        }.map { item ->
            val distKm = userLocation?.let { loc ->
                DistanceUtils.calculateDistanceKm(loc.lat, loc.lng, item.latitude, item.longitude)
            }
            item to distKm
        }
    }

    val nearYouItems = remember(filteredWithDistance, userLocation) {
        if (userLocation != null) {
            filteredWithDistance.sortedBy { it.second ?: Double.MAX_VALUE }.take(6)
        } else {
            filteredWithDistance.take(6)
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 84.dp)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Profile + Location + Chat Header (persis konsep Dribbble Ronas IT)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { requestLocation() }
                        .padding(vertical = 2.dp)
                ) {
                    if (!userAvatar.isNullOrBlank()) {
                        AsyncImage(
                            model = userAvatar,
                            contentDescription = userName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface)
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = BrandGreen,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = userInitials,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Column {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isFetchingLocation) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.5.dp
                                )
                            }
                            Text(
                                text = when {
                                    !userAreaLabel.isNullOrBlank() -> userAreaLabel!!
                                    userLocation != null -> "Lokasi GPS aktif"
                                    else -> "Ketuk untuk aktifkan lokasi"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Outlined Chat Icon dengan Badge Merah jika ada pesan belum dibaca
                Box(contentAlignment = Alignment.Center) {
                    IconButton(onClick = onChatClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = "Daftar Obrolan",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    if (unreadChatCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = UnreadRed,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.background),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                        ) {
                            Text(
                                text = if (unreadChatCount > 9) "9+" else unreadChatCount.toString(),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // Pure White Pill Search Bar di atas #EFEFEF ground
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Cari barang...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Hapus",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            )

            Spacer(Modifier.height(14.dp))

            // Horizontal Category Pills (#000000 active, #FFFFFF inactive)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterPills.forEach { pill ->
                    val selected = selectedPill == pill
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { selectedPill = pill }
                    ) {
                        Text(
                            text = pill,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Feed Utama dengan Pull-to-Refresh
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    loadItems(showRefreshing = true)
                    loadUnreadCount()
                    if (locationService.hasLocationPermission()) {
                        fetchUserLocation(showFeedback = false)
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    isLoading && items.isEmpty() -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 12.dp,
                                bottom = 104.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(3) { ShimmerDonationCard() }
                        }
                    }

                    errorMessage != null && items.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            FriendlyErrorCard(
                                title = "Belum Bisa Memuat Data",
                                message = errorMessage.orEmpty(),
                                onRetry = { loadItems() }
                            )
                        }
                    }

                    filteredWithDistance.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 28.dp, vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (isViewingDonated) "Belum ada barang selesai didonasikan"
                                    else "Belum ada barang ditemukan",
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Tarik layar ke bawah untuk memuat ulang atau pilih kategori lain.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (selectedPill != CATEGORY_ALL || searchQuery.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    OutlinedButton(
                                        onClick = {
                                            selectedPill = CATEGORY_ALL
                                            searchQuery = ""
                                        },
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text("Reset Filter")
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 12.dp, bottom = 108.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Section 1: "Di sekitarmu" (Horizontal Carousel + shortcut Peta, persis Dribbble)
                            if (!isViewingDonated && searchQuery.isBlank() && nearYouItems.isNotEmpty()) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Di sekitarmu",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                            IconButton(
                                                onClick = onOpenMap,
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Map,
                                                    contentDescription = "Buka Peta",
                                                    tint = MaterialTheme.colorScheme.onBackground,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }

                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 20.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            items(nearYouItems, key = { "near_${it.first.id}" }) { (item, distKm) ->
                                                NearYouCarouselCard(
                                                    item = item,
                                                    distanceKm = distKm,
                                                    isOwnItem = item.donorId == currentUid,
                                                    onClick = { onItemClick(item.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 2 Header: "Rekomendasi untukmu" atau "Sudah Didonasikan"
                            item {
                                Text(
                                    text = if (isViewingDonated) "Sudah Didonasikan" else "Rekomendasi untukmu",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 20.dp)
                                )
                            }

                            items(filteredWithDistance, key = { it.first.id }) { (item, distKm) ->
                                FeaturedDonationItem(
                                    item = item,
                                    distanceKm = distKm,
                                    isOwnItem = item.donorId == currentUid,
                                    onClick = { onItemClick(item.id) },
                                    modifier = Modifier.padding(horizontal = 20.dp)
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
private fun NearYouCarouselCard(
    item: Item,
    distanceKm: Double?,
    isOwnItem: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(216.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            AsyncImage(
                model = item.photoUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Single green/amber pill top-left persis "Free delivery" di Dribbble
            StatusBadge(
                isAvailable = item.isAvailable,
                label = when {
                    isOwnItem && item.isAvailable -> "Milik Anda"
                    item.isPendingConfirmation -> "Menunggu"
                    else -> "Gratis"
                },
                isPending = item.isPendingConfirmation,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (distanceKm != null) {
                    Spacer(Modifier.width(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = DistanceUtils.formatDistanceShort(distanceKm),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            Text(
                text = "${item.category} · ${item.areaLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FeaturedDonationItem(
    item: Item,
    distanceKm: Double?,
    isOwnItem: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .alpha(if (item.isDonated) 0.82f else 1f),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            AsyncImage(
                model = item.photoUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            StatusBadge(
                isAvailable = item.isAvailable,
                label = when {
                    item.isDonated -> "Sudah Didonasikan"
                    item.isPendingConfirmation -> "Menunggu Konfirmasi"
                    isOwnItem -> "Milik Anda"
                    else -> "Tersedia"
                },
                isPending = item.isPendingConfirmation,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (distanceKm != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = DistanceUtils.formatDistanceShort(distanceKm),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            Text(
                text = "${item.category} · ${item.areaLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val claimer = item.claimedByName?.takeIf { it.isNotBlank() }
            if (claimer != null && (item.isDonated || item.isPendingConfirmation)) {
                Text(
                    text = if (item.isDonated) "Diterima oleh $claimer" else "Diajukan oleh $claimer",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.isDonated) BrandGreen else statusPendingFg()
                )
            }
        }
    }
}
