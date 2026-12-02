package com.example.berbagibarang.ui.chat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.ChatMessage
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.ChatRoom
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.NotificationHelper
import com.example.berbagibarang.ui.components.FriendlyErrorCard
import com.example.berbagibarang.ui.components.StatusAvailableDot
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.formatIsoDateIndonesian
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeOldRecord
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val quickReplies = listOf(
    "Halo, apakah barang ini masih tersedia?",
    "Bisa saya ambil hari ini?",
    "Lokasi tepatnya di mana ya?"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    roomId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val currentUid = remember { ChatRepository.currentUserId() }

    var room by remember { mutableStateOf<ChatRoom?>(null) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var draftText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }

    var selectedPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPhotoUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var fullscreenPhotoUrl by remember { mutableStateOf<String?>(null) }

    val selectedPhotoModel: Any? = selectedPhotoPath?.let { File(it) }
        ?: selectedPhotoUriString?.let { Uri.parse(it) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok && pendingCameraPath != null) {
            selectedPhotoPath = pendingCameraPath
            selectedPhotoUriString = null
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            selectedPhotoUriString = uri.toString()
            selectedPhotoPath = null
        }
    }

    fun launchCamera() {
        val file = File(context.cacheDir, "chat_photo_${System.currentTimeMillis()}.jpg")
        pendingCameraPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    var showDeleteRoomDialog by remember { mutableStateOf(false) }
    var messageToDelete by remember { mutableStateOf<ChatMessage?>(null) }

    val channel = remember(roomId) {
        supabase.channel("chat-room-$roomId-${System.currentTimeMillis()}")
    }
    val channelStatus by channel.status.collectAsState()
    val isLiveConnected = channelStatus == RealtimeChannel.Status.SUBSCRIBED

    fun appendMessageUnique(incoming: ChatMessage) {
        if (incoming.roomId != roomId) return
        if (messages.none { it.id == incoming.id }) {
            messages = messages + incoming
        }
        if (incoming.senderId != currentUid) {
            scope.launch { ChatRepository.markRoomMessagesAsRead(roomId) }
        }
    }

    fun loadInitial() {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                room = ChatRepository.fetchRoomById(roomId)
                messages = ChatRepository.fetchMessages(roomId)
                ChatRepository.markRoomMessagesAsRead(roomId)
            } catch (e: Exception) {
                errorMessage = formatFriendlyError(e, "Gagal memuat percakapan.")
            } finally {
                isLoading = false
            }
        }
    }

    fun send(textToSend: String, includeAttachment: Boolean = true) {
        val clean = textToSend.trim()
        val photoPath = if (includeAttachment) selectedPhotoPath else null
        val photoUriStr = if (includeAttachment) selectedPhotoUriString else null
        val hasPhoto = photoPath != null || photoUriStr != null
        if ((clean.isEmpty() && !hasPhoto) || isSending) return

        scope.launch {
            isSending = true
            try {
                val compressedBytes: ByteArray? = if (hasPhoto) {
                    withContext(Dispatchers.Default) {
                        when {
                            photoPath != null -> ImageUtils.compress(File(photoPath), maxSide = 1200, quality = 78)
                            photoUriStr != null -> ImageUtils.compressUri(context, Uri.parse(photoUriStr), maxSide = 1200, quality = 78)
                            else -> null
                        }
                    }
                } else {
                    null
                }

                val sent = ChatRepository.sendMessage(
                    roomId = roomId,
                    content = clean,
                    imageBytes = compressedBytes
                )
                draftText = ""
                if (includeAttachment) {
                    selectedPhotoPath = null
                    selectedPhotoUriString = null
                }
                appendMessageUnique(sent)
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(formatFriendlyError(e, "Gagal mengirim pesan."))
            } finally {
                isSending = false
            }
        }
    }

    // Tandai room ini aktif agar tidak memunculkan notifikasi popup saat sedang membaca obrolan ini
    DisposableEffect(roomId) {
        NotificationHelper.activeChatRoomId = roomId
        onDispose {
            if (NotificationHelper.activeChatRoomId == roomId) {
                NotificationHelper.activeChatRoomId = null
            }
        }
    }

    LaunchedEffect(roomId) {
        loadInitial()
    }

    // Subscribe ke Supabase Realtime WebSocket untuk INSERT dan DELETE pesan
    DisposableEffect(channel) {
        val job = scope.launch {
            runCatching {
                channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                    table = "chat_messages"
                }.onEach { action ->
                    when (action) {
                        is PostgresAction.Insert -> {
                            runCatching { action.decodeRecord<ChatMessage>() }
                                .onSuccess { msg -> appendMessageUnique(msg) }
                        }
                        is PostgresAction.Delete -> {
                            runCatching { action.decodeOldRecord<ChatMessage>() }
                                .onSuccess { oldMsg ->
                                    if (oldMsg.roomId == roomId) {
                                        messages = messages.filterNot { it.id == oldMsg.id }
                                    }
                                }
                        }
                        else -> Unit
                    }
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

    // Fallback polling otomatis setiap 4 detik HANYA jika WebSocket belum tersambung
    LaunchedEffect(roomId, isLiveConnected) {
        if (isLiveConnected) return@LaunchedEffect
        while (isActive) {
            delay(4_000)
            runCatching { ChatRepository.fetchMessages(roomId) }
                .onSuccess { latest ->
                    if (latest.size != messages.size || latest.lastOrNull()?.id != messages.lastOrNull()?.id) {
                        messages = latest
                        ChatRepository.markRoomMessagesAsRead(roomId)
                    }
                }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!room?.itemPhotoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = room?.itemPhotoUrl,
                                contentDescription = room?.itemTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val partnerTitle = room?.let { r ->
                                val partner = if (r.donorId == currentUid) {
                                    r.requesterName?.takeIf { it.isNotBlank() } ?: "Peminat"
                                } else {
                                    r.donorName?.takeIf { it.isNotBlank() } ?: "Donatur"
                                }
                                "$partner • ${r.itemTitle}"
                            } ?: "Obrolan Donasi"
                            Text(
                                text = partnerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isLiveConnected) StatusAvailableDot
                                            else MaterialTheme.colorScheme.outline
                                        )
                                )
                                Text(
                                    text = if (isLiveConnected) "Terhubung langsung" else "Sinkronisasi otomatis",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteRoomDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Hapus obrolan",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (messages.isEmpty() && !isLoading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickReplies.forEach { reply ->
                                AssistChip(
                                    onClick = { send(reply) },
                                    label = { Text(reply, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    if (selectedPhotoModel != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box {
                                AsyncImage(
                                    model = selectedPhotoModel,
                                    contentDescription = "Preview foto",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(22.dp)
                                        .clickable {
                                            selectedPhotoPath = null
                                            selectedPhotoUriString = null
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Hapus lampiran",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Foto siap dikirim. Tambahkan keterangan (opsional) atau langsung kirim.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    val canSend = (draftText.isNotBlank() || selectedPhotoModel != null) && !isSending

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                enabled = !isSending
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddPhotoAlternate,
                                    contentDescription = "Kirim foto",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Ambil dari Kamera") },
                                    leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        launchCamera()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Pilih dari Galeri") },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        galleryLauncher.launch("image/*")
                                    }
                                )
                            }
                        }

                        TextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            placeholder = {
                                Text(
                                    if (selectedPhotoModel != null) "Tulis keterangan foto..."
                                    else "Tulis pesan..."
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Surface(
                            shape = CircleShape,
                            color = if (canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(
                                onClick = { send(draftText, includeAttachment = true) },
                                enabled = canSend
                            ) {
                                if (isSending) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Kirim pesan",
                                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        when {
            isLoading && messages.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            errorMessage != null && messages.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FriendlyErrorCard(
                        title = "Gagal Memuat Chat",
                        message = errorMessage.orEmpty(),
                        onRetry = { loadInitial() }
                    )
                }
            }

            messages.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Mulai obrolan dengan donatur",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tanyakan kondisi barang atau atur waktu pengambilan yang nyaman untuk kalian berdua.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        val isMe = msg.senderId == currentUid
                        ChatBubble(
                            message = msg,
                            isMe = isMe,
                            onImageClick = { url -> fullscreenPhotoUrl = url },
                            onLongClick = {
                                if (isMe) messageToDelete = msg
                            }
                        )
                    }
                }
            }
        }
    }

    if (showDeleteRoomDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteRoomDialog = false },
            title = { Text("Hapus Obrolan Ini?") },
            text = { Text("Seluruh riwayat pesan di obrolan ini akan dihapus permanen.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteRoomDialog = false
                        scope.launch {
                            try {
                                ChatRepository.deleteRoom(roomId)
                                onBack()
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
                TextButton(onClick = { showDeleteRoomDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    messageToDelete?.let { targetMsg ->
        val deletePreview = targetMsg.content.ifBlank { "Foto" }
        AlertDialog(
            onDismissRequest = { messageToDelete = null },
            title = { Text("Hapus Pesan?") },
            text = { Text("\"$deletePreview\"") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = targetMsg.id
                        messageToDelete = null
                        scope.launch {
                            try {
                                ChatRepository.deleteMessage(id)
                                messages = messages.filterNot { it.id == id }
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar(
                                    formatFriendlyError(e, "Gagal menghapus pesan.")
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
                TextButton(onClick = { messageToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }

    fullscreenPhotoUrl?.let { photoUrl ->
        Dialog(
            onDismissRequest = { fullscreenPhotoUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { fullscreenPhotoUrl = null }
            ) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "Foto penuh",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 48.dp, end = 20.dp)
                        .size(42.dp)
                ) {
                    IconButton(onClick = { fullscreenPhotoUrl = null }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Tutup",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    message: ChatMessage,
    isMe: Boolean,
    onImageClick: (String) -> Unit,
    onLongClick: () -> Unit
) {
    val timeText = formatIsoDateIndonesian(message.createdAt)?.substringAfter(", ")
    val imageUrl = message.imageUrl?.takeIf { it.isNotBlank() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        if (!isMe && !message.senderName.isNullOrBlank()) {
            Text(
                text = message.senderName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
            )
        }

        val bubbleShape = RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp,
            bottomStart = if (isMe) 18.dp else 4.dp,
            bottomEnd = if (isMe) 4.dp else 18.dp
        )

        Surface(
            shape = bubbleShape,
            color = if (isMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = if (isMe) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(bubbleShape)
                .combinedClickable(
                    onClick = { if (imageUrl != null) onImageClick(imageUrl) },
                    onLongClick = onLongClick
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = if (imageUrl != null) 6.dp else 13.dp, vertical = if (imageUrl != null) 6.dp else 9.dp)) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = "Foto obrolan",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(236.dp)
                            .height(190.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
                if (message.content.isNotBlank()) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = if (imageUrl != null) Modifier.padding(horizontal = 7.dp, vertical = 6.dp) else Modifier
                    )
                }
                if (timeText != null) {
                    Spacer(Modifier.height(if (imageUrl != null && message.content.isBlank()) 4.dp else 3.dp))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.End)
                            .then(if (imageUrl != null) Modifier.padding(horizontal = 6.dp, vertical = 2.dp) else Modifier)
                    )
                }
            }
        }
    }
}
