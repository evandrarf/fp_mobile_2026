package com.example.berbagibarang.services

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Menerima push notification dari Firebase Cloud Messaging (FCM) saat aplikasi
 * berada di foreground maupun background, serta memperbarui token perangkat saat rotasi.
 */
class BerbagiFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        serviceScope.launch {
            FcmTokenManager.saveTokenForCurrentUser(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val type = data["type"].orEmpty()
        val roomId = data["room_id"].orEmpty()

        // Jangan tampilkan banner notifikasi chat jika pengguna sedang berada di ruang chat yang sama
        if (type == "chat" && roomId.isNotBlank() && NotificationHelper.activeChatRoomId == roomId) {
            return
        }

        val title = data["title"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.title
            ?: "BerbagiBarang"
        val body = data["body"]?.takeIf { it.isNotBlank() }
            ?: message.notification?.body
            ?: return

        val route = data["route"]?.takeIf { it.isNotBlank() }
            ?: when {
                type == "chat" && roomId.isNotBlank() -> "chat_room/$roomId"
                !data["item_id"].isNullOrBlank() -> "item_detail/${data["item_id"]}"
                else -> "home"
            }

        val channelId = if (type == "chat" || data["channel"] == NotificationHelper.CHANNEL_CHAT) {
            NotificationHelper.CHANNEL_CHAT
        } else {
            NotificationHelper.CHANNEL_DONATIONS
        }

        val dedupeKey = data["dedupe_key"]?.takeIf { it.isNotBlank() }
            ?: "${type}_${roomId}_${data["item_id"].orEmpty()}_${body.hashCode()}"

        NotificationHelper.showPushNotification(
            context = applicationContext,
            channelId = channelId,
            dedupeKey = dedupeKey,
            title = title,
            body = body,
            route = route
        )
    }
}
