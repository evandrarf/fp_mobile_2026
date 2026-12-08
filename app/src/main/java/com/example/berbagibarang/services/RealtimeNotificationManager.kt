package com.example.berbagibarang.services

import android.content.Context
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.ChatMessage
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.VisualSearchRepository
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeOldRecord
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * Listener global Supabase Realtime WebSockets untuk memicu notifikasi Android native
 * pada setiap event penting:
 * 1) Pesan chat baru masuk (kecuali room yang sedang dibuka)
 * 2) Pengajuan klaim baru masuk ke pendonasi
 * 3) Pendonasi mengonfirmasi serah terima barang -> notif ke penerima
 * 4) Klaim dibatalkan / ditolak -> notif ke pihak terkait
 * 5) Donasi baru diunggah yang cocok dengan Smart Wishlist pengguna
 */
object RealtimeNotificationManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeChannel: RealtimeChannel? = null
    private var activeJob: Job? = null
    private var listeningUserId: String? = null

    fun start(context: Context, userId: String) {
        if (listeningUserId == userId && activeChannel != null) return
        stop()

        val appContext = context.applicationContext
        NotificationHelper.ensureChannels(appContext)
        listeningUserId = userId

        val channel = supabase.channel("user-notifs-$userId-${System.currentTimeMillis()}")
        activeChannel = channel

        activeJob = scope.launch {
            runCatching {
                // 1. Pesan Chat Baru
                channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                    table = "chat_messages"
                }.onEach { action ->
                    runCatching { action.decodeRecord<ChatMessage>() }
                        .onSuccess { msg ->
                            handleIncomingChatMessage(appContext, userId, msg)
                        }
                }.launchIn(this)

                // 2. Perubahan Status Barang (Klaim 2 Sisi: Pengajuan / Diterima / Dibatalkan)
                channel.postgresChangeFlow<PostgresAction.Update>(schema = "public") {
                    table = "items"
                }.onEach { action ->
                    val newItem = runCatching { action.decodeRecord<Item>() }.getOrNull() ?: return@onEach
                    val oldItem = runCatching { action.decodeOldRecord<Item>() }.getOrNull()
                    handleItemStatusUpdate(appContext, userId, oldItem, newItem)
                }.launchIn(this)

                // 3. Barang Donasi Baru -> Cek kecocokan Smart Wishlist pengguna
                channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
                    table = "items"
                }.onEach { action ->
                    val newItem = runCatching { action.decodeRecord<Item>() }.getOrNull() ?: return@onEach
                    if (newItem.donorId != userId) {
                        handleNewDonationForWishlist(appContext, newItem)
                    }
                }.launchIn(this)

                channel.subscribe()
            }
        }
    }

    fun stop() {
        listeningUserId = null
        activeJob?.cancel()
        activeJob = null
        val channel = activeChannel
        activeChannel = null
        if (channel != null) {
            scope.launch {
                runCatching {
                    channel.unsubscribe()
                    supabase.realtime.removeChannel(channel)
                }
            }
        }
    }

    private suspend fun handleIncomingChatMessage(
        context: Context,
        currentUid: String,
        msg: ChatMessage
    ) {
        // Jangan notifikasi pesan milik sendiri atau room yang sedang aktif dibuka
        if (msg.senderId == currentUid) return
        if (NotificationHelper.activeChatRoomId == msg.roomId) return

        // Verifikasi lewat RLS bahwa room ini milik pengguna aktif
        val room = runCatching { ChatRepository.fetchRoomById(msg.roomId) }.getOrNull() ?: return
        val fallbackName = (if (room.donorId == msg.senderId) room.donorName else room.requesterName)
            ?.takeIf { it.isNotBlank() }
        val senderLabel = msg.senderName?.takeIf { it.isNotBlank() }
            ?: fallbackName
            ?: "Pesan Baru"

        val bodyText = when {
            !msg.audioUrl.isNullOrBlank() -> "🎤 Mengirim pesan suara"
            !msg.imageUrl.isNullOrBlank() && msg.content.isBlank() -> "📷 Mengirim foto"
            !msg.imageUrl.isNullOrBlank() -> "📷 ${msg.content.trim()}"
            else -> msg.content
        }

        NotificationHelper.notifyNewChatMessage(
            context = context,
            roomId = msg.roomId,
            senderName = senderLabel,
            itemTitle = room.itemTitle,
            content = bodyText
        )
    }

    private fun handleItemStatusUpdate(
        context: Context,
        currentUid: String,
        oldItem: Item?,
        newItem: Item
    ) {
        val wasPending = oldItem?.isPendingConfirmation == true
        val wasDonated = oldItem?.isDonated == true

        // Event A: Penerima mengajukan klaim -> notifikasi ke Pendonasi
        if (newItem.donorId == currentUid && newItem.isPendingConfirmation && !wasPending) {
            val claimer = newItem.claimedByName?.takeIf { it.isNotBlank() } ?: "Seseorang"
            NotificationHelper.notifyClaimRequested(
                context = context,
                itemId = newItem.id,
                itemTitle = newItem.title,
                claimerName = claimer
            )
            return
        }

        // Event B: Pendonasi mengonfirmasi serah terima -> notifikasi ke Penerima
        if (newItem.claimedBy == currentUid && newItem.isDonated && !wasDonated) {
            NotificationHelper.notifyHandoverConfirmed(
                context = context,
                itemId = newItem.id,
                itemTitle = newItem.title
            )
            return
        }

        // Event C: Klaim yang sedang menunggu dibatalkan -> kembali Tersedia
        if (wasPending && newItem.isAvailable) {
            when {
                oldItem?.claimedBy == currentUid -> {
                    NotificationHelper.notifyClaimCancelled(
                        context = context,
                        itemId = newItem.id,
                        itemTitle = newItem.title,
                        cancelledByDonor = true
                    )
                }
                oldItem?.donorId == currentUid -> {
                    NotificationHelper.notifyClaimCancelled(
                        context = context,
                        itemId = newItem.id,
                        itemTitle = newItem.title,
                        cancelledByDonor = false
                    )
                }
            }
        }
    }

    private suspend fun handleNewDonationForWishlist(
        context: Context,
        newItem: Item
    ) {
        val matches = runCatching {
            VisualSearchRepository.fetchWishlistMatches(matchThreshold = 0.72, maxPerWishlist = 3)
        }.getOrDefault(emptyList())

        val matched = matches.firstOrNull { it.itemId == newItem.id } ?: return
        NotificationHelper.notifyWishlistMatch(
            context = context,
            itemId = newItem.id,
            itemTitle = newItem.title,
            wishlistTitle = matched.wishlistTitle,
            similarityPercent = matched.similarityPercent
        )
    }
}
