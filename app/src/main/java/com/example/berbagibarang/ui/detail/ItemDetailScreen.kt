package com.example.berbagibarang.ui.detail

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.ExternalIntentHelper
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.NavigationDestination
import com.example.berbagibarang.services.PlaceInfo
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.FriendlyErrorCard
import com.example.berbagibarang.ui.components.OsmMiniMap
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.formatIsoDateIndonesian
import com.example.berbagibarang.ui.components.statusAvailableBg
import com.example.berbagibarang.ui.components.statusAvailableFg
import com.example.berbagibarang.ui.components.statusPendingBg
import com.example.berbagibarang.ui.components.statusPendingFg
import com.example.berbagibarang.ui.theme.BrandGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ClaimDialogAction {
    REQUEST_CLAIM,
    CONFIRM_DONOR,
    CANCEL_CLAIM
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailScreen(
    itemId: String,
    onBack: () -> Unit,
    onOpenChatRoom: (String) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onOpenChatList: () -> Unit = {},
    onStartNavigation: (NavigationDestination) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    var item by remember { mutableStateOf<Item?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var userLocation by remember { mutableStateOf<UserCoordinates?>(LocationService.cachedCoordinates) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<ClaimDialogAction?>(null) }
    var isUpdatingStatus by remember { mutableStateOf(false) }
    var isOpeningChat by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isDeletingItem by remember { mutableStateOf(false) }

    fun loadItem(showRefreshing: Boolean = false) {
        scope.launch {
            if (showRefreshing) isRefreshing = true else if (item == null) isLoading = true
            errorMessage = null
            try {
                val fetched = ItemRepository.fetchItemById(itemId)
                if (fetched == null) {
                    errorMessage = "Barang donasi tidak ditemukan."
                } else {
                    item = fetched
                }
            } catch (e: Exception) {
                errorMessage = formatFriendlyError(e, "Gagal memuat detail barang.")
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun fetchLocation(showFeedbackOnFail: Boolean = false) {
        scope.launch {
            isFetchingLocation = true
            try {
                if (!locationService.isLocationEnabled()) {
                    if (showFeedbackOnFail) {
                        snackbarHostState.showSnackbar("GPS HP sedang mati. Nyalakan Lokasi untuk menghitung jarak.")
                    }
                    return@launch
                }
                val coords = locationService.getCurrentCoordinates()
                if (coords != null) {
                    userLocation = coords
                } else if (showFeedbackOnFail) {
                    snackbarHostState.showSnackbar("Lokasi GPS belum terbaca. Coba lagi sebentar.")
                }
            } catch (e: Exception) {
                if (showFeedbackOnFail) {
                    snackbarHostState.showSnackbar(formatFriendlyError(e, "Gagal mengambil lokasi GPS."))
                }
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchLocation(showFeedbackOnFail = true)
        } else {
            scope.launch { snackbarHostState.showSnackbar("Izin lokasi ditolak.") }
        }
    }

    fun requestLocationWithFeedback() {
        if (locationService.hasLocationPermission()) {
            fetchLocation(showFeedbackOnFail = true)
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    fun executeClaimAction(action: ClaimDialogAction, target: Item) {
        scope.launch {
            isUpdatingStatus = true
            try {
                val updated = when (action) {
                    ClaimDialogAction.REQUEST_CLAIM -> ItemRepository.requestClaimItem(target.id)
                    ClaimDialogAction.CONFIRM_DONOR -> ItemRepository.confirmHandoverByDonor(target.id)
                    ClaimDialogAction.CANCEL_CLAIM -> ItemRepository.cancelClaimItem(target.id)
                }
                item = updated
                val msg = when (action) {
                    ClaimDialogAction.REQUEST_CLAIM ->
                        "Pengajuan klaim terkirim! Menunggu konfirmasi dari pendonasi."
                    ClaimDialogAction.CONFIRM_DONOR ->
                        "Serah terima terkonfirmasi! Barang resmi Sudah Didonasikan."
                    ClaimDialogAction.CANCEL_CLAIM ->
                        "Pengajuan klaim dibatalkan. Barang kembali Tersedia."
                }
                snackbarHostState.showSnackbar(msg)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(formatFriendlyError(e, "Gagal memperbarui status klaim."))
            } finally {
                isUpdatingStatus = false
            }
        }
    }

    LaunchedEffect(itemId) {
        loadItem()
        if (locationService.hasLocationPermission()) {
            fetchLocation(showFeedbackOnFail = false)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { _ ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                loadItem(showRefreshing = true)
                if (locationService.hasLocationPermission()) {
                    fetchLocation(showFeedbackOnFail = false)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            when {
                isLoading && item == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                errorMessage != null && item == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FriendlyErrorCard(
                            title = "Gagal Memuat Detail",
                            message = errorMessage.orEmpty(),
                            onRetry = { loadItem() }
                        )
                    }
                }

                item != null -> {
                    val currentItem = item!!
                    val currentUid = remember { ChatRepository.currentUserId() }
                    val isOwnItem = currentItem.donorId == currentUid
                    val isCurrentClaimer = currentItem.claimedBy != null && currentItem.claimedBy == currentUid
                    val distanceKm = userLocation?.let { loc ->
                        DistanceUtils.calculateDistanceKm(
                            loc.lat,
                            loc.lng,
                            currentItem.latitude,
                            currentItem.longitude
                        )
                    }
                    val donatedFormatted = formatIsoDateIndonesian(currentItem.donatedAt)

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Rounded Hero Photo dengan Floating Circular Back Button (persis Dribbble)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(290.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            AsyncImage(
                                model = currentItem.photoUrl,
                                contentDescription = currentItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .size(42.dp)
                            ) {
                                IconButton(onClick = onBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Kembali",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            StatusBadge(
                                isAvailable = currentItem.isAvailable,
                                label = if (isOwnItem && currentItem.isAvailable) "Milik Anda" else currentItem.statusLabel,
                                isPending = currentItem.isPendingConfirmation,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                            )
                        }

                        // Title + Gratis + Lokasi
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = currentItem.title,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Gratis",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandGreen
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = currentItem.areaLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // 3-Column White Rounded Spec Tiles (persis "Type | Wheel size | Gears" di Dribbble!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpecTile(
                                label = "Kategori",
                                value = currentItem.category,
                                modifier = Modifier.weight(1f)
                            )
                            SpecTile(
                                label = "Status",
                                value = when {
                                    currentItem.isDonated -> "Selesai"
                                    currentItem.isPendingConfirmation -> "Menunggu"
                                    else -> "Tersedia"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SpecTile(
                                label = "Jarak",
                                value = when {
                                    distanceKm != null -> DistanceUtils.formatDistanceShort(distanceKm)
                                    isFetchingLocation -> "..."
                                    else -> "Cek GPS"
                                },
                                onClick = { requestLocationWithFeedback() },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Deskripsi
                        Text(
                            text = currentItem.description?.takeIf { it.isNotBlank() }
                                ?: "Barang layak pakai siap didonasikan gratis ke orang sekitar.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )

                        // Peta Mini + Rute & Pengarahan In-App + Fallback Google Maps
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                            ) {
                                OsmMiniMap(
                                    latitude = currentItem.latitude,
                                    longitude = currentItem.longitude,
                                    title = currentItem.title,
                                    isAvailable = currentItem.isAvailable,
                                    userLocation = userLocation,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = BrandGreen,
                                    modifier = Modifier
                                        .weight(1.55f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            onStartNavigation(
                                                NavigationDestination(
                                                    title = currentItem.title,
                                                    areaLabel = currentItem.areaLabel,
                                                    latitude = currentItem.latitude,
                                                    longitude = currentItem.longitude
                                                )
                                            )
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Directions,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = "Rute & Pengarahan",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            ExternalIntentHelper.openGoogleMapsNavigation(
                                                context = context,
                                                latitude = currentItem.latitude,
                                                longitude = currentItem.longitude,
                                                label = currentItem.title
                                            ).onFailure { err ->
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        err.message ?: "Tidak dapat membuka Google Maps."
                                                    )
                                                }
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Google Maps",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Kartu Verifikasi 2 Sisi (Penerima + Pendonasi)
                        TwoWayVerificationCard(
                            item = currentItem,
                            donatedFormatted = donatedFormatted
                        )

                        // Primary Pill CTAs (#000000 solid black pill persis "Book now" Dribbble)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Tombol Chat hanya muncul untuk BUKAN pemilik barang
                            if (!isOwnItem && !currentItem.isDonated) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            isOpeningChat = true
                                            try {
                                                val room = ChatRepository.getOrCreateRoom(currentItem)
                                                onOpenChatRoom(room.id)
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar(
                                                    formatFriendlyError(e, "Gagal membuka ruang obrolan.")
                                                )
                                            } finally {
                                                isOpeningChat = false
                                            }
                                        }
                                    },
                                    enabled = !isOpeningChat,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                ) {
                                    if (isOpeningChat) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Membuka Obrolan...")
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(19.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Chat Donatur", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            when {
                                currentItem.isDonated -> {
                                    if (isOwnItem) {
                                        OutlinedButton(
                                            onClick = { showDeleteDialog = true },
                                            enabled = !isDeletingItem,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                        ) {
                                            if (isDeletingItem) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Menghapus...")
                                            } else {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Hapus Barang dari Riwayat")
                                            }
                                        }
                                    }
                                }

                                currentItem.isAvailable -> {
                                    if (isOwnItem) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = { showEditDialog = true },
                                                enabled = !isDeletingItem,
                                                shape = RoundedCornerShape(999.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(52.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Edit Barang", fontWeight = FontWeight.SemiBold)
                                            }
                                            OutlinedButton(
                                                onClick = { showDeleteDialog = true },
                                                enabled = !isDeletingItem,
                                                shape = RoundedCornerShape(999.dp),
                                                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                                modifier = Modifier
                                                    .weight(0.85f)
                                                    .height(52.dp)
                                            ) {
                                                if (isDeletingItem) {
                                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                } else {
                                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Hapus", fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Ini adalah barang donasi milik Anda. Anda dapat mengedit atau menghapus barang ini sebelum ada penerima yang mengajukan klaim.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { activeDialog = ClaimDialogAction.REQUEST_CLAIM },
                                            enabled = !isUpdatingStatus,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                        ) {
                                            if (isUpdatingStatus) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("Memproses...")
                                            } else {
                                                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Ajukan & Konfirmasi Klaim", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }

                                currentItem.isPendingConfirmation -> {
                                    val claimerLabel = currentItem.claimedByName?.takeIf { it.isNotBlank() } ?: "Penerima"
                                    when {
                                        isOwnItem -> {
                                            Button(
                                                onClick = { activeDialog = ClaimDialogAction.CONFIRM_DONOR },
                                                enabled = !isUpdatingStatus,
                                                shape = RoundedCornerShape(999.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = BrandGreen,
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(54.dp)
                                            ) {
                                                if (isUpdatingStatus) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(18.dp),
                                                        strokeWidth = 2.dp,
                                                        color = Color.White
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Mengonfirmasi...")
                                                } else {
                                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(19.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Konfirmasi Serah Terima ke $claimerLabel", fontWeight = FontWeight.SemiBold)
                                                }
                                            }

                                            OutlinedButton(
                                                onClick = { activeDialog = ClaimDialogAction.CANCEL_CLAIM },
                                                enabled = !isUpdatingStatus,
                                                shape = RoundedCornerShape(999.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                            ) {
                                                Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Tolak / Batalkan Klaim")
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Untuk mengedit atau menghapus barang, batalkan pengajuan klaim terlebih dahulu.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }

                                        isCurrentClaimer -> {
                                            OutlinedButton(
                                                onClick = { activeDialog = ClaimDialogAction.CANCEL_CLAIM },
                                                enabled = !isUpdatingStatus,
                                                shape = RoundedCornerShape(999.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                            ) {
                                                Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Batalkan Pengajuan Klaim")
                                            }
                                        }

                                        else -> {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = statusPendingBg(),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Barang ini sedang dalam proses konfirmasi klaim oleh $claimerLabel.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = statusPendingFg(),
                                                    modifier = Modifier.padding(14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                    }

                    if (showEditDialog && isOwnItem) {
                        EditDonationItemDialog(
                            item = currentItem,
                            onDismiss = { showEditDialog = false },
                            onUpdated = { updatedItem ->
                                item = updatedItem
                                showEditDialog = false
                                scope.launch {
                                    snackbarHostState.showSnackbar("Perubahan barang berhasil disimpan.")
                                }
                            },
                            onError = { errMsg ->
                                scope.launch { snackbarHostState.showSnackbar(errMsg) }
                            }
                        )
                    }

                    if (showDeleteDialog && isOwnItem) {
                        AlertDialog(
                            onDismissRequest = { if (!isDeletingItem) showDeleteDialog = false },
                            title = { Text("Hapus Barang Donasi?", fontWeight = FontWeight.Bold) },
                            text = {
                                Text("Barang \"${currentItem.title}\" beserta ruang obrolan terkait akan dihapus permanen dan tidak dapat dikembalikan.")
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showDeleteDialog = false
                                        scope.launch {
                                            isDeletingItem = true
                                            try {
                                                ItemRepository.deleteItem(currentItem)
                                                onBack()
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar(
                                                    formatFriendlyError(e, "Gagal menghapus barang donasi.")
                                                )
                                            } finally {
                                                isDeletingItem = false
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("Ya, Hapus")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteDialog = false }) {
                                    Text("Batal")
                                }
                            }
                        )
                    }

                    activeDialog?.let { action ->
                        val claimerLabel = currentItem.claimedByName?.takeIf { it.isNotBlank() } ?: "penerima"
                        val (dialogTitle, dialogBody, confirmLabel, isDestructive) = when (action) {
                            ClaimDialogAction.REQUEST_CLAIM -> Quad(
                                "Ajukan Klaim Barang?",
                                "Pengajuan klaim untuk \"${currentItem.title}\" akan dikirim ke pendonasi. Status baru akan menjadi Sudah Didonasikan setelah pendonasi juga mengonfirmasi serah terima.",
                                "Ya, Ajukan Klaim",
                                false
                            )
                            ClaimDialogAction.CONFIRM_DONOR -> Quad(
                                "Konfirmasi Serah Terima?",
                                "Pastikan \"${currentItem.title}\" benar-benar diserahkan kepada $claimerLabel. Setelah dikonfirmasi kedua pihak, barang akan berstatus Sudah Didonasikan.",
                                "Ya, Konfirmasi",
                                false
                            )
                            ClaimDialogAction.CANCEL_CLAIM -> Quad(
                                "Batalkan Pengajuan Klaim?",
                                "Status \"${currentItem.title}\" akan dikembalikan menjadi Tersedia agar bisa diklaim kembali.",
                                "Ya, Batalkan",
                                true
                            )
                        }

                        AlertDialog(
                            onDismissRequest = { activeDialog = null },
                            title = { Text(dialogTitle, fontWeight = FontWeight.Bold) },
                            text = { Text(dialogBody) },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        activeDialog = null
                                        executeClaimAction(action, currentItem)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    colors = if (isDestructive) {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    }
                                ) {
                                    Text(confirmLabel)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { activeDialog = null }) {
                                    Text("Tutup")
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun SpecTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TwoWayVerificationCard(
    item: Item,
    donatedFormatted: String?
) {
    val recipientName = item.claimedByName?.takeIf { it.isNotBlank() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Verifikasi Serah Terima 2 Sisi",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            VerificationStepRow(
                done = item.recipientConfirmed || item.isDonated,
                title = "Konfirmasi Penerima",
                subtitle = when {
                    recipientName != null && (item.recipientConfirmed || item.isDonated) ->
                        "Terkonfirmasi oleh $recipientName"
                    item.isDonated -> "Penerima terkonfirmasi"
                    else -> "Belum ada pengajuan klaim"
                }
            )

            VerificationStepRow(
                done = item.donorConfirmed || item.isDonated,
                title = "Konfirmasi Pendonasi",
                subtitle = when {
                    item.donorConfirmed || item.isDonated ->
                        if (donatedFormatted != null) "Disetujui pada $donatedFormatted"
                        else "Serah terima disetujui pendonasi"
                    item.isPendingConfirmation -> "Menunggu persetujuan pendonasi"
                    else -> "Menunggu pengajuan penerima"
                }
            )

            if (recipientName != null) {
                val badgeBg = if (item.isDonated) statusAvailableBg() else statusPendingBg()
                val badgeFg = if (item.isDonated) statusAvailableFg() else statusPendingFg()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = badgeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (item.isDonated) "Diterima oleh: $recipientName"
                            else "Calon penerima: $recipientName",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerificationStepRow(
    done: Boolean,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = CircleShape,
            color = if (done) statusAvailableBg() else MaterialTheme.colorScheme.background,
            modifier = Modifier.size(28.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                    contentDescription = null,
                    tint = if (done) BrandGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditDonationItemDialog(
    item: Item,
    onDismiss: () -> Unit,
    onUpdated: (Item) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locationService = remember(context) { LocationService(context) }

    var title by rememberSaveable(item.id) { mutableStateOf(item.title) }
    var description by rememberSaveable(item.id) { mutableStateOf(item.description.orEmpty()) }
    var category by rememberSaveable(item.id) {
        mutableStateOf(
            Item.CATEGORIES.firstOrNull { it.equals(item.category, ignoreCase = true) }
                ?: Item.CATEGORIES.first()
        )
    }
    var newPhotoPath by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var newPhotoUriString by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var pendingCameraPath by rememberSaveable(item.id) { mutableStateOf<String?>(null) }
    var newPlace by remember { mutableStateOf<PlaceInfo?>(null) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var savingStage by remember { mutableStateOf("") }
    var inlineError by remember { mutableStateOf<String?>(null) }

    val newPhotoFile = newPhotoPath?.let { File(it) }
    val newPhotoUri = newPhotoUriString?.let { Uri.parse(it) }
    val previewModel: Any = newPhotoFile ?: newPhotoUri ?: item.photoUrl

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok && pendingCameraPath != null) {
            newPhotoPath = pendingCameraPath
            newPhotoUriString = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            newPhotoUriString = uri.toString()
            newPhotoPath = null
        }
    }

    fun takePhoto() {
        val file = File(context.cacheDir, "edit_donasi_${System.currentTimeMillis()}.jpg")
        pendingCameraPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    fun refreshLocation() {
        scope.launch {
            isFetchingLocation = true
            inlineError = null
            try {
                newPlace = locationService.getCurrentPlace()
            } catch (e: Exception) {
                inlineError = formatFriendlyError(e, "Gagal mengambil lokasi GPS.")
            } finally {
                isFetchingLocation = false
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            refreshLocation()
        } else {
            inlineError = "Izin lokasi ditolak."
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface
    )

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Edit Barang Donasi", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(165.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = previewModel,
                        contentDescription = "Foto barang",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { takePhoto() },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Kamera")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Galeri")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nama barang") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Kategori",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Item.CATEGORIES.forEach { cat ->
                            val selected = category == cat
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = !isSaving) { category = cat }
                            ) {
                                Text(
                                    text = cat,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Deskripsi kondisi") },
                    minLines = 3,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Lokasi: ${newPlace?.label?.ifBlank { "Koordinat GPS diperbarui" } ?: item.areaLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            if (locationService.hasLocationPermission()) {
                                refreshLocation()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        enabled = !isSaving && !isFetchingLocation,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isFetchingLocation) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Mendeteksi lokasi...")
                        } else {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Perbarui Lokasi GPS (Opsional)")
                        }
                    }
                }

                if (!inlineError.isNullOrBlank()) {
                    Text(
                        text = inlineError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && title.isNotBlank(),
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    scope.launch {
                        isSaving = true
                        inlineError = null
                        try {
                            val newPhotoBytes = if (newPhotoFile != null || newPhotoUri != null) {
                                savingStage = "Memproses foto..."
                                withContext(Dispatchers.Default) {
                                    when {
                                        newPhotoFile != null -> ImageUtils.compress(newPhotoFile)
                                        newPhotoUri != null -> ImageUtils.compressUri(context, newPhotoUri)
                                        else -> null
                                    }
                                }
                            } else {
                                null
                            }

                            val updated = ItemRepository.updateItem(
                                existingItem = item,
                                title = title,
                                description = description,
                                category = category,
                                newPhotoBytes = newPhotoBytes,
                                newPlace = newPlace,
                                onStageChange = { stage -> savingStage = stage }
                            )
                            onUpdated(updated)
                        } catch (e: Exception) {
                            val msg = formatFriendlyError(e, "Gagal menyimpan perubahan barang.")
                            inlineError = msg
                            onError(msg)
                        } finally {
                            isSaving = false
                            savingStage = ""
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(savingStage.ifBlank { "Menyimpan..." })
                } else {
                    Text("Simpan Perubahan")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Batal")
            }
        }
    )
}
