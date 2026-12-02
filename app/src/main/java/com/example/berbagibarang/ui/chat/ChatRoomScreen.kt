package com.example.berbagibarang.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.ChatMessage
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.ChatRoom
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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

    fun send(textToSend: String) {
        val clean = textToSend.trim()
        if (clean.isEmpty() || isSending) return
        scope.launch {
            isSending = true
            try {
                val sent = ChatRepository.sendMessage(roomId, clean)
                draftText = ""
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

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            placeholder = { Text("Tulis pesan... (tekan lama pesan untuk hapus)") },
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
                            color = if (draftText.isNotBlank() && !isSending) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.size(46.dp)
                        ) {
                            IconButton(
                                onClick = { send(draftText) },
                                enabled = draftText.isNotBlank() && !isSending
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
                                        tint = if (draftText.isNotBlank()) MaterialTheme.colorScheme.onPrimary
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
        AlertDialog(
            onDismissRequest = { messageToDelete = null },
            title = { Text("Hapus Pesan?") },
            text = { Text("\"${targetMsg.content}\"") },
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    message: ChatMessage,
    isMe: Boolean,
    onLongClick: () -> Unit
) {
    val timeText = formatIsoDateIndonesian(message.createdAt)?.substringAfter(", ")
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
                    onClick = {},
                    onLongClick = onLongClick
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
                if (timeText != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }
    }
}
