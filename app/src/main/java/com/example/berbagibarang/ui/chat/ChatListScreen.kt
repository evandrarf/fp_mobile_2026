package com.example.berbagibarang.ui.chat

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import com.example.berbagibarang.data.ChatRoom
import com.example.berbagibarang.ui.components.FriendlyErrorCard
import com.example.berbagibarang.ui.components.UnreadRed
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.formatIsoDateIndonesian
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    onBack: () -> Unit,
    onRoomClick: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val currentUid = remember { ChatRepository.currentUserId() }

    var rooms by remember { mutableStateOf<List<ChatRoom>>(emptyList()) }
    var unreadByRoom by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedFilter by rememberSaveable { mutableIntStateOf(0) } // 0=Semua, 1=Barang Dicari, 2=Donasi Saya
    var roomToDelete by remember { mutableStateOf<ChatRoom?>(null) }

    fun loadRooms(showSpinner: Boolean = false, showRefreshing: Boolean = false) {
        scope.launch {
            if (showRefreshing) isRefreshing = true else if (showSpinner || rooms.isEmpty()) isLoading = true
            errorMessage = null
            try {
                rooms = ChatRepository.fetchMyRooms()
                unreadByRoom = ChatRepository.fetchUnreadCountsByRoom()
            } catch (e: Exception) {
                errorMessage = formatFriendlyError(e, "Gagal memuat daftar obrolan.")
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    var hasLoadedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        loadRooms(showSpinner = true)
        hasLoadedOnce = true
    }

    // Muat ulang otomatis saat kembali dari ChatRoom agar badge merah langsung hilang
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasLoadedOnce) {
                loadRooms(showSpinner = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live WebSocket refresh ketika ada pesan atau perubahan ruang chat
    DisposableEffect(Unit) {
        val channel = supabase.channel("chat-inbox-${System.currentTimeMillis()}")
        val job = scope.launch {
            runCatching {
                channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_rooms"
                }.onEach {
                    loadRooms(showSpinner = false)
                }.launchIn(this)
                channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_messages"
                }.onEach {
                    loadRooms(showSpinner = false)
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

    val filteredRooms = remember(rooms, selectedFilter, currentUid) {
        when (selectedFilter) {
            1 -> rooms.filter { it.requesterId == currentUid }
            2 -> rooms.filter { it.donorId == currentUid }
            else -> rooms
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val totalUnread = unreadByRoom.values.sum()
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Daftar Obrolan", fontWeight = FontWeight.Bold)
                            if (totalUnread > 0) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = UnreadRed
                                ) {
                                    Text(
                                        text = "$totalUnread baru",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (rooms.isEmpty()) "Obrolan donasi langsung di aplikasi"
                            else "${rooms.size} percakapan aktif",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Filter Semua / Barang Dicari / Donasi Saya
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val filterLabels = listOf(
                    "Semua (${rooms.size})",
                    "Barang Dicari",
                    "Donasi Saya"
                )
                filterLabels.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedFilter == idx,
                        onClick = { selectedFilter = idx },
                        label = { Text(label) },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { loadRooms(showRefreshing = true) },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    isLoading && rooms.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    errorMessage != null && rooms.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            FriendlyErrorCard(
                                title = "Gagal Memuat Pesan",
                                message = errorMessage.orEmpty(),
                                onRetry = { loadRooms(showSpinner = true) }
                            )
                        }
                    }

                    filteredRooms.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (rooms.isEmpty()) "Belum ada percakapan"
                                        else "Belum ada obrolan di kategori ini",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Buka detail barang donasi milik orang lain lalu ketuk \"Chat Donatur di Aplikasi\" untuk mulai mengobrol.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filteredRooms, key = { it.id }) { room ->
                                val isDonor = room.donorId == currentUid
                                val roleLabel = if (isDonor) "Peminat" else "Donatur"
                                val partnerName = if (isDonor) {
                                    room.requesterName?.takeIf { it.isNotBlank() } ?: "Peminat"
                                } else {
                                    room.donorName?.takeIf { it.isNotBlank() } ?: "Donatur"
                                }
                                val timeText = formatIsoDateIndonesian(room.lastMessageAt ?: room.createdAt)
                                val unreadCount = unreadByRoom[room.id] ?: 0

                                ChatRoomListItemCard(
                                    partnerName = partnerName,
                                    roleLabel = roleLabel,
                                    itemTitle = room.itemTitle,
                                    itemPhotoUrl = room.itemPhotoUrl,
                                    lastMessage = room.lastMessage,
                                    timeText = timeText,
                                    unreadCount = unreadCount,
                                    onClick = { onRoomClick(room.id) },
                                    onDeleteClick = { roomToDelete = room }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    roomToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { roomToDelete = null },
            title = { Text("Hapus Obrolan?") },
            text = {
                Text("Percakapan untuk \"${target.itemTitle}\" beserta seluruh riwayat pesannya akan dihapus permanen.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        roomToDelete = null
                        scope.launch {
                            try {
                                ChatRepository.deleteRoom(id)
                                rooms = rooms.filterNot { it.id == id }
                                unreadByRoom = unreadByRoom - id
                                snackbarHostState.showSnackbar("Obrolan berhasil dihapus.")
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar(
                                    formatFriendlyError(e, "Gagal menghapus obrolan.")
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { roomToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun ChatRoomListItemCard(
    partnerName: String,
    roleLabel: String,
    itemTitle: String,
    itemPhotoUrl: String?,
    lastMessage: String?,
    timeText: String?,
    unreadCount: Int,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val initials = remember(partnerName) {
        partnerName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (unreadCount > 0) 2.dp else 1.dp),
        border = BorderStroke(
            width = if (unreadCount > 0) 1.5.dp else 1.dp,
            color = if (unreadCount > 0) UnreadRed.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Avatar lawan bicara + thumbnail kecil barang + titik merah jika ada pesan baru
            Box(modifier = Modifier.size(56.dp)) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (unreadCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .align(Alignment.TopStart)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(UnreadRed)
                    )
                }
                if (!itemPhotoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = itemPhotoUrl,
                        contentDescription = itemTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.BottomEnd)
                            .clip(RoundedCornerShape(7.dp))
                            .background(MaterialTheme.colorScheme.surface)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = partnerName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = roleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (timeText != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = timeText.substringAfter(", "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (unreadCount > 0) UnreadRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (unreadCount > 0) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }

                // Tag nama barang
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Inventory2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = itemTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = lastMessage?.takeIf { it.isNotBlank() }
                            ?: "Belum ada pesan. Ketuk untuk mulai mengobrol.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (unreadCount > 0) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (unreadCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = UnreadRed
                        ) {
                            Text(
                                text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Hapus obrolan",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
