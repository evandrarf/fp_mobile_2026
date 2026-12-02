package com.example.berbagibarang.services

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.berbagibarang.MainActivity
import com.example.berbagibarang.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

object NotificationHelper {
    const val CHANNEL_CHAT = "berbagibarang_chat"
    const val CHANNEL_DONATIONS = "berbagibarang_donations"
    const val EXTRA_NOTIF_ROUTE = "extra_notif_route"
    private const val DEDUPE_WINDOW_MS = 12_000L

    @Volatile
    var activeChatRoomId: String? = null

    private val recentNotifications = ConcurrentHashMap<String, Long>()

    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute: StateFlow<String?> = _pendingRoute.asStateFlow()

    fun handleNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val explicitRoute = intent.getStringExtra(EXTRA_NOTIF_ROUTE)?.takeIf { it.isNotBlank() }
        val fcmRoute = intent.getStringExtra("route")?.takeIf { it.isNotBlank() }
        val fallbackRoute = when {
            !intent.getStringExtra("room_id").isNullOrBlank() ->
                "chat_room/${intent.getStringExtra("room_id")}"
            !intent.getStringExtra("item_id").isNullOrBlank() ->
                "item_detail/${intent.getStringExtra("item_id")}"
            else -> null
        }
        val route = explicitRoute ?: fcmRoute ?: fallbackRoute
        if (route != null) {
            _pendingRoute.value = route
            intent.removeExtra(EXTRA_NOTIF_ROUTE)
            intent.removeExtra("route")
            intent.removeExtra("room_id")
            intent.removeExtra("item_id")
        }
    }

    private fun shouldSuppressDuplicate(dedupeKey: String): Boolean {
        val now = System.currentTimeMillis()
        val previous = recentNotifications.put(dedupeKey, now)
        if (recentNotifications.size > 100) {
            recentNotifications.entries.removeIf { now - it.value > DEDUPE_WINDOW_MS * 2 }
        }
        return previous != null && (now - previous) < DEDUPE_WINDOW_MS
    }

    fun showPushNotification(
        context: Context,
        channelId: String,
        dedupeKey: String,
        title: String,
        body: String,
        route: String
    ) {
        if (shouldSuppressDuplicate(dedupeKey)) return
        showNotification(
            context = context,
            channelId = channelId,
            notificationId = stableId(dedupeKey),
            title = title,
            body = body,
            route = route
        )
    }

    fun consumePendingRoute() {
        _pendingRoute.value = null
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val chatChannel = NotificationChannel(
            CHANNEL_CHAT,
            "Pesan Obrolan",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi saat ada pesan baru dari donatur atau peminat."
            enableVibration(true)
        }

        val donationChannel = NotificationChannel(
            CHANNEL_DONATIONS,
            "Status Donasi & Klaim",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi pengajuan klaim, serah terima dikonfirmasi, dan barang Wishlist."
            enableVibration(true)
        }

        manager.createNotificationChannel(chatChannel)
        manager.createNotificationChannel(donationChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyNewChatMessage(
        context: Context,
        roomId: String,
        senderName: String,
        itemTitle: String,
        content: String
    ) {
        val key = "chat_${roomId}_${content.trim().hashCode()}"
        if (shouldSuppressDuplicate(key)) return
        showNotification(
            context = context,
            channelId = CHANNEL_CHAT,
            notificationId = stableId("chat_$roomId"),
            title = "$senderName · $itemTitle",
            body = content,
            route = "chat_room/$roomId"
        )
    }

    fun notifyClaimRequested(
        context: Context,
        itemId: String,
        itemTitle: String,
        claimerName: String
    ) {
        val key = "claim_req_$itemId"
        if (shouldSuppressDuplicate(key)) return
        showNotification(
            context = context,
            channelId = CHANNEL_DONATIONS,
            notificationId = stableId(key),
            title = "Pengajuan Klaim Baru",
            body = "$claimerName mengajukan klaim untuk \"$itemTitle\". Ketuk untuk konfirmasi serah terima.",
            route = "item_detail/$itemId"
        )
    }

    fun notifyHandoverConfirmed(
        context: Context,
        itemId: String,
        itemTitle: String
    ) {
        val key = "handover_$itemId"
        if (shouldSuppressDuplicate(key)) return
        showNotification(
            context = context,
            channelId = CHANNEL_DONATIONS,
            notificationId = stableId(key),
            title = "Donasi Berhasil Diterima!",
            body = "Pendonasi telah mengonfirmasi serah terima \"$itemTitle\". Selamat menikmati barangnya!",
            route = "item_detail/$itemId"
        )
    }

    fun notifyClaimCancelled(
        context: Context,
        itemId: String,
        itemTitle: String,
        cancelledByDonor: Boolean
    ) {
        val key = "claim_cancel_$itemId"
        if (shouldSuppressDuplicate(key)) return
        val body = if (cancelledByDonor) {
            "Pengajuan klaim untuk \"$itemTitle\" dibatalkan oleh pendonasi."
        } else {
            "Penerima membatalkan pengajuan klaim untuk \"$itemTitle\". Barang kembali tersedia."
        }
        showNotification(
            context = context,
            channelId = CHANNEL_DONATIONS,
            notificationId = stableId(key),
            title = "Klaim Dibatalkan",
            body = body,
            route = "item_detail/$itemId"
        )
    }

    fun notifyWishlistMatch(
        context: Context,
        itemId: String,
        itemTitle: String,
        wishlistTitle: String,
        similarityPercent: Int
    ) {
        val key = "wishlist_${itemId}_$wishlistTitle"
        if (shouldSuppressDuplicate(key)) return
        showNotification(
            context = context,
            channelId = CHANNEL_DONATIONS,
            notificationId = stableId(key),
            title = "Barang Wishlist Tersedia!",
            body = "\"$itemTitle\" ($similarityPercent% cocok) sesuai dengan wishlist \"$wishlistTitle\" kamu.",
            route = "item_detail/$itemId"
        )
    }

    @SuppressLint("MissingPermission")
    private fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String,
        route: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTIF_ROUTE, route)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_berbagi)
            .setColor(0xFF24A841.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(
                if (channelId == CHANNEL_CHAT) NotificationCompat.CATEGORY_MESSAGE
                else NotificationCompat.CATEGORY_STATUS
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    private fun stableId(key: String): Int = (abs(key.hashCode()) % 1_000_000) + 100
}
