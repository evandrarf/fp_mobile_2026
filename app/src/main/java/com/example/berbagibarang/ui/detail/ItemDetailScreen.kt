package com.example.berbagibarang.ui.detail

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.ExternalIntentHelper
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.CategoryBadge
import com.example.berbagibarang.ui.components.OsmMiniMap
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.StatusDonatedBg
import com.example.berbagibarang.ui.components.StatusDonatedFg
import com.example.berbagibarang.ui.components.WhatsAppGreen
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.formatIsoDateIndonesian
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailScreen(
    itemId: String,
    onBack: () -> Unit,
    onOpenChatRoom: (String) -> Unit = {},
    onOpenChatList: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    var item by remember { mutableStateOf<Item?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var userLocation by remember { mutableStateOf<UserCoordinates?>(null) }
    var showConfirmClaimDialog by remember { mutableStateOf(false) }
    var isUpdatingStatus by remember { mutableStateOf(false) }
    var isOpeningChat by remember { mutableStateOf(false) }

    fun loadItem() {
        scope.launch {
            isLoading = true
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
            }
        }
    }

    fun fetchLocation() {
        scope.launch {
            try {
                userLocation = locationService.getCurrentCoordinates()
            } catch (_: Exception) {
                // Abaikan jika lokasi tidak tersedia
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchLocation()
        } else {
            scope.launch { snackbarHostState.showSnackbar("Izin lokasi ditolak.") }
        }
    }

    fun markAsDonated(target: Item) {
        scope.launch {
            isUpdatingStatus = true
            try {
                val updated = ItemRepository.markItemAsDonated(target.id)
                item = updated
                snackbarHostState.showSnackbar("Status barang diubah menjadi Sudah Didonasikan!")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.message ?: "Gagal mengubah status barang.")
            } finally {
                isUpdatingStatus = false
            }
        }
    }

    LaunchedEffect(itemId) {
        loadItem()
        if (locationService.hasLocationPermission()) {
            fetchLocation()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Detail Barang") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { loadItem() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Muat ulang")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        when {
            isLoading && item == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            errorMessage != null && item == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { loadItem() }) {
                            Text("Coba Lagi")
                        }
                    }
                }
            }

            item != null -> {
                val currentItem = item!!
                val distanceKm = userLocation?.let { loc ->
                    DistanceUtils.calculateDistanceKm(
                        loc.lat,
                        loc.lng,
                        currentItem.latitude,
                        currentItem.longitude
                    )
                }
                val isOwnItem = currentItem.donorId == ChatRepository.currentUserId()
                val createdFormatted = formatIsoDateIndonesian(currentItem.createdAt)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Foto Barang
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        AsyncImage(
                            model = currentItem.photoUrl,
                            contentDescription = currentItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Badge Kategori, Status & Milik Sendiri
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryBadge(category = currentItem.category)
                            StatusBadge(
                                isAvailable = currentItem.isAvailable,
                                label = currentItem.statusLabel
                            )
                            if (isOwnItem) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Barang Anda",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Judul Barang
                        Text(
                            text = currentItem.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )

                        // Jarak & Tanggal Unggah
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.NearMe,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (distanceKm != null) {
                                            DistanceUtils.formatDistance(distanceKm)
                                        } else {
                                            "Jarak belum diketahui"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (distanceKm != null) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }

                                if (distanceKm == null) {
                                    TextButton(
                                        onClick = {
                                            permissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                )
                                            )
                                        }
                                    ) {
                                        Text("Hitung Jarak")
                                    }
                                }
                            }

                            if (createdFormatted != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarToday,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Diunggah $createdFormatted",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        // Deskripsi Barang
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Deskripsi Barang",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = currentItem.description?.takeIf { it.isNotBlank() }
                                    ?: "Tidak ada deskripsi tambahan dari donatur.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider()

                        // Bagian Lokasi & Peta Mini
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Lokasi Pengambilan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = currentItem.areaLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Koordinat: %.5f, %.5f",
                                            currentItem.latitude,
                                            currentItem.longitude
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Peta Mini OpenStreetMap
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                            ) {
                                OsmMiniMap(
                                    latitude = currentItem.latitude,
                                    longitude = currentItem.longitude,
                                    title = currentItem.title,
                                    isAvailable = currentItem.isAvailable,
                                    userLocation = userLocation,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(14.dp))
                                )
                            }

                            // Tombol Navigasi ke Google Maps
                            OutlinedButton(
                                onClick = {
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
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Directions, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Navigasi ke Google Maps")
                            }
                        }

                        HorizontalDivider()

                        // Bagian Serah Terima & Klaim
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (isOwnItem) "Donasi Milik Anda" else "Hubungi Donatur & Klaim Barang",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (isOwnItem) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Ini adalah barang donasi milik Anda. Anda dapat menandainya sebagai Sudah Didonasikan setelah barang diserahkan.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                // Tombol Chat Donatur In-App (Realtime WebSockets)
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
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                ) {
                                    if (isOpeningChat) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Membuka Obrolan...")
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Chat Donatur di Aplikasi",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            // Tombol Perubahan Status: Tersedia -> Sudah Didonasikan
                            if (currentItem.isAvailable) {
                                Button(
                                    onClick = { showConfirmClaimDialog = true },
                                    enabled = !isUpdatingStatus,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                ) {
                                    if (isUpdatingStatus) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Memperbarui Status...")
                                    } else {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Klaim & Tandai Sudah Didonasikan",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = StatusDonatedBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = StatusDonatedFg
                                        )
                                        Text(
                                            text = "Barang ini berstatus Sudah Didonasikan.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = StatusDonatedFg
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                    }
                }

                if (showConfirmClaimDialog) {
                    AlertDialog(
                        onDismissRequest = { showConfirmClaimDialog = false },
                        icon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                        title = { Text("Konfirmasi Klaim Barang") },
                        text = {
                            Text(
                                "Apakah Anda yakin ingin mengubah status \"${currentItem.title}\" dari Tersedia menjadi Sudah Didonasikan?"
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showConfirmClaimDialog = false
                                    markAsDonated(currentItem)
                                }
                            ) {
                                Text("Ya, Sudah Didonasikan")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showConfirmClaimDialog = false }) {
                                Text("Batal")
                            }
                        }
                    )
                }
            }
        }
    }
}
