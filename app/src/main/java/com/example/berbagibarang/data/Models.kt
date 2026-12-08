package com.example.berbagibarang.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class NewItem(
    val title: String,
    val description: String,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String,
    val kecamatan: String,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String?,
    val status: String = "tersedia",
    val embedding: String? = null
)

// Dipakai Orang 2 & Orang 3 untuk membaca data barang
@Serializable
data class Item(
    val id: String,
    val title: String,
    val description: String? = null,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String? = null,
    val kecamatan: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("claimed_by") val claimedBy: String? = null,
    @SerialName("claimed_by_name") val claimedByName: String? = null,
    @SerialName("recipient_confirmed") val recipientConfirmed: Boolean = false,
    @SerialName("donor_confirmed") val donorConfirmed: Boolean = false,
    @SerialName("donated_at") val donatedAt: String? = null
) {
    val isDonated: Boolean
        get() = status.equals(STATUS_SUDAH_DIDONASIKAN, ignoreCase = true) ||
            status.equals(STATUS_DIDONASIKAN, ignoreCase = true)

    val isPendingConfirmation: Boolean
        get() = !isDonated && (
            status.equals(STATUS_MENUNGGU_KONFIRMASI, ignoreCase = true) ||
                (claimedBy != null && recipientConfirmed && !donorConfirmed)
            )

    val isAvailable: Boolean
        get() = !isDonated && !isPendingConfirmation

    val statusLabel: String
        get() = when {
            isDonated -> "Sudah Didonasikan"
            isPendingConfirmation -> "Menunggu Konfirmasi"
            else -> "Tersedia"
        }

    val areaLabel: String
        get() = listOfNotNull(kelurahan, kecamatan)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Lokasi GPS tersedia" }

    companion object {
        const val STATUS_TERSEDIA = "tersedia"
        const val STATUS_MENUNGGU_KONFIRMASI = "menunggu_konfirmasi"
        const val STATUS_SUDAH_DIDONASIKAN = "sudah_didonasikan"
        const val STATUS_DIDONASIKAN = "didonasikan"

        val CATEGORIES = listOf("Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya")
    }
}

// Dipakai Orang 3 untuk hasil Visual Search (pgvector cosine similarity)
@Serializable
data class SimilarItem(
    val id: String,
    val title: String,
    val description: String? = null,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String? = null,
    val kecamatan: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    val similarity: Double = 0.0
) {
    val isAvailable: Boolean
        get() = status.equals(Item.STATUS_TERSEDIA, ignoreCase = true)

    val statusLabel: String
        get() = if (isAvailable) "Tersedia" else "Sudah Didonasikan"

    val areaLabel: String
        get() = listOfNotNull(kelurahan, kecamatan)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Lokasi GPS tersedia" }

    val similarityPercent: Int
        get() = (similarity.coerceIn(0.0, 1.0) * 100.0).roundToInt()
}

// Dipakai Orang 3 untuk fitur Smart Wishlist Matching
@Serializable
data class NewWishlist(
    @SerialName("user_id") val userId: String,
    val title: String,
    val notes: String? = null,
    val category: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    val embedding: String
)

@Serializable
data class Wishlist(
    val id: String,
    @SerialName("user_id") val userId: String,
    val title: String,
    val notes: String? = null,
    val category: String? = null,
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class WishlistMatch(
    @SerialName("wishlist_id") val wishlistId: String,
    @SerialName("wishlist_title") val wishlistTitle: String,
    @SerialName("wishlist_photo_url") val wishlistPhotoUrl: String? = null,
    @SerialName("item_id") val itemId: String,
    val title: String,
    val description: String? = null,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String? = null,
    val kecamatan: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null,
    val similarity: Double = 0.0
) {
    val isAvailable: Boolean
        get() = status.equals(Item.STATUS_TERSEDIA, ignoreCase = true)

    val statusLabel: String
        get() = if (isAvailable) "Tersedia" else "Sudah Didonasikan"

    val areaLabel: String
        get() = listOfNotNull(kelurahan, kecamatan)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Lokasi GPS tersedia" }

    val similarityPercent: Int
        get() = (similarity.coerceIn(0.0, 1.0) * 100.0).roundToInt()
}

// Model untuk fitur Chat In-App (Supabase Realtime WebSockets)
@Serializable
data class NewChatRoom(
    @SerialName("item_id") val itemId: String,
    @SerialName("item_title") val itemTitle: String,
    @SerialName("item_photo_url") val itemPhotoUrl: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_name") val donorName: String? = null,
    @SerialName("requester_id") val requesterId: String,
    @SerialName("requester_name") val requesterName: String? = null
)

@Serializable
data class ChatRoom(
    val id: String,
    @SerialName("item_id") val itemId: String,
    @SerialName("item_title") val itemTitle: String,
    @SerialName("item_photo_url") val itemPhotoUrl: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_name") val donorName: String? = null,
    @SerialName("requester_id") val requesterId: String,
    @SerialName("requester_name") val requesterName: String? = null,
    @SerialName("last_message") val lastMessage: String? = null,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class NewChatMessage(
    @SerialName("room_id") val roomId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_name") val senderName: String? = null,
    val content: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_duration_sec") val audioDurationSec: Int? = null
)

@Serializable
data class ChatMessage(
    val id: String,
    @SerialName("room_id") val roomId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_name") val senderName: String? = null,
    val content: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_duration_sec") val audioDurationSec: Int? = null,
    @SerialName("is_read") val isRead: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null
)
