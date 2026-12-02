package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

object ChatRepository {
    private const val TABLE_ROOMS = "chat_rooms"
    private const val TABLE_MESSAGES = "chat_messages"

    fun currentUserId(): String? = supabase.auth.currentUserOrNull()?.id

    private fun currentUserDisplayName(): String {
        val user = supabase.auth.currentUserOrNull() ?: return "Pengguna"
        val meta = user.userMetadata
        return meta?.get("full_name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: meta?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: user.email?.substringBefore("@")
            ?: "Pengguna"
    }

    /**
     * Membuka ruang chat yang sudah ada untuk (barang, pengguna), atau membuat ruang chat baru.
     */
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
                    donorName = if (item.donorId == user.id) myName else "Donatur",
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

    suspend fun sendMessage(roomId: String, content: String): ChatMessage {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")
        val clean = content.trim()
        require(clean.isNotEmpty()) { "Pesan tidak boleh kosong." }

        return supabase.from(TABLE_MESSAGES)
            .insert(
                NewChatMessage(
                    roomId = roomId,
                    senderId = user.id,
                    senderName = currentUserDisplayName(),
                    content = clean
                )
            ) {
                select()
            }
            .decodeSingle<ChatMessage>()
    }
}
