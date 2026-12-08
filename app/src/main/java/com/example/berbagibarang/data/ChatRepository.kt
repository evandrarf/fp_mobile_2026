package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

object ChatRepository {
    private const val TABLE_ROOMS = "chat_rooms"
    private const val TABLE_MESSAGES = "chat_messages"
    private const val BUCKET_PHOTOS = "item-photos"

    @Serializable
    private data class UnreadMsgRow(
        @SerialName("room_id") val roomId: String
    )

    fun currentUserId(): String? = supabase.auth.currentUserOrNull()?.id

    private fun currentUserDisplayName(): String {
        val user = supabase.auth.currentUserOrNull() ?: return "Pengguna"
        val meta = user.userMetadata
        return meta?.get("full_name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: meta?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Pengguna"
    }

    /** Membuka ruang chat yang sudah ada untuk (barang, pengguna), atau membuat ruang chat baru. */
    suspend fun getOrCreateRoom(item: Item): ChatRoom {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")

        require(item.donorId != user.id) {
            "Ini adalah barang donasi Anda sendiri. Cek tab Pesan untuk membalas peminat."
        }

        val existing = supabase.from(TABLE_ROOMS)
            .select {
                filter {
                    eq("item_id", item.id)
                    eq("requester_id", user.id)
                }
            }
            .decodeSingleOrNull<ChatRoom>()

        if (existing != null) return existing

        val myName = currentUserDisplayName()
        return supabase.from(TABLE_ROOMS)
            .insert(
                NewChatRoom(
                    itemId = item.id,
                    itemTitle = item.title,
                    itemPhotoUrl = item.photoUrl,
                    donorId = item.donorId,
                    donorName = "Donatur",
                    requesterId = user.id,
                    requesterName = myName
                )
            ) {
                select()
            }
            .decodeSingle<ChatRoom>()
    }

    suspend fun fetchMyRooms(): List<ChatRoom> {
        val uid = currentUserId() ?: return emptyList()
        return supabase.from(TABLE_ROOMS)
            .select {
                filter {
                    or {
                        eq("donor_id", uid)
                        eq("requester_id", uid)
                    }
                }
                order(column = "last_message_at", order = Order.DESCENDING)
            }
            .decodeList<ChatRoom>()
    }

    suspend fun fetchRoomById(roomId: String): ChatRoom? {
        return supabase.from(TABLE_ROOMS)
            .select {
                filter {
                    eq("id", roomId)
                }
            }
            .decodeSingleOrNull<ChatRoom>()
    }

    suspend fun fetchMessages(roomId: String): List<ChatMessage> {
        return supabase.from(TABLE_MESSAGES)
            .select {
                filter {
                    eq("room_id", roomId)
                }
                order(column = "created_at", order = Order.ASCENDING)
            }
            .decodeList<ChatMessage>()
    }

    suspend fun sendMessage(
        roomId: String,
        content: String,
        imageBytes: ByteArray? = null,
        audioBytes: ByteArray? = null,
        audioDurationSec: Int? = null
    ): ChatMessage {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")
        val clean = content.trim()
        require(clean.isNotEmpty() || imageBytes != null || audioBytes != null) {
            "Pesan, foto, atau pesan suara tidak boleh kosong."
        }

        val uploadedImageUrl = if (imageBytes != null) {
            val path = "chat/$roomId/${user.id}_${System.currentTimeMillis()}.jpg"
            val bucket = supabase.storage.from(BUCKET_PHOTOS)
            bucket.upload(path, imageBytes)
            bucket.publicUrl(path)
        } else {
            null
        }

        val uploadedAudioUrl = if (audioBytes != null) {
            val path = "chat/$roomId/voice_${user.id}_${System.currentTimeMillis()}.m4a"
            val bucket = supabase.storage.from(BUCKET_PHOTOS)
            bucket.upload(path, audioBytes)
            bucket.publicUrl(path)
        } else {
            null
        }

        return supabase.from(TABLE_MESSAGES)
            .insert(
                NewChatMessage(
                    roomId = roomId,
                    senderId = user.id,
                    senderName = currentUserDisplayName(),
                    content = clean,
                    imageUrl = uploadedImageUrl,
                    audioUrl = uploadedAudioUrl,
                    audioDurationSec = if (uploadedAudioUrl != null) audioDurationSec?.coerceAtLeast(1) else null
                )
            ) {
                select()
            }
            .decodeSingle<ChatMessage>()
    }

    /** Menandai semua pesan masuk dari lawan bicara di room ini sebagai sudah dibaca. */
    suspend fun markRoomMessagesAsRead(roomId: String) {
        val uid = currentUserId() ?: return
        runCatching {
            supabase.from(TABLE_MESSAGES).update({
                set("is_read", true)
            }) {
                filter {
                    eq("room_id", roomId)
                    neq("sender_id", uid)
                    eq("is_read", false)
                }
            }
        }
    }

    /** Mengambil jumlah pesan belum dibaca per roomId untuk pengguna aktif. */
    suspend fun fetchUnreadCountsByRoom(): Map<String, Int> {
        val uid = currentUserId() ?: return emptyMap()
        return runCatching {
            val rows = supabase.from(TABLE_MESSAGES)
                .select(Columns.list("room_id")) {
                    filter {
                        neq("sender_id", uid)
                        eq("is_read", false)
                    }
                }
                .decodeList<UnreadMsgRow>()
            rows.groupingBy { it.roomId }.eachCount()
        }.getOrDefault(emptyMap())
    }

    /** Total seluruh pesan belum dibaca di semua ruang obrolan pengguna aktif. */
    suspend fun fetchTotalUnreadCount(): Int {
        return fetchUnreadCountsByRoom().values.sum()
    }

    /** Menghapus satu ruang obrolan beserta seluruh pesannya. */
    suspend fun deleteRoom(roomId: String) {
        supabase.from(TABLE_ROOMS).delete {
            filter {
                eq("id", roomId)
            }
        }
    }

    /** Menghapus satu pesan milik sendiri di dalam ruang obrolan. */
    suspend fun deleteMessage(messageId: String) {
        supabase.from(TABLE_MESSAGES).delete {
            filter {
                eq("id", messageId)
            }
        }
    }
}
