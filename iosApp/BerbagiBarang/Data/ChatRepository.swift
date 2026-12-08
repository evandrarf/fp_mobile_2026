import Foundation
import Supabase

enum ChatRepository {
    private static let tableRooms = "chat_rooms"
    private static let tableMessages = "chat_messages"
    private static let bucketPhotos = "item-photos"

    private struct UnreadMsgRow: Decodable {
        let room_id: String
    }

    private struct ReadUpdate: Encodable {
        let is_read: Bool
    }

    static func currentUserId() async -> String? {
        try? await SupabaseManager.client.auth.session.user.id.uuidString.lowercased()
    }

    static func currentUserDisplayName() async -> String {
        guard let user = try? await SupabaseManager.client.auth.session.user else { return "Pengguna" }
        if case .string(let full) = user.userMetadata["full_name"], !full.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return full
        }
        if case .string(let name) = user.userMetadata["name"], !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return name
        }
        if let email = user.email, let prefix = email.split(separator: "@").first, !prefix.isEmpty {
            return String(prefix)
        }
        return "Pengguna"
    }

    static func getOrCreateRoom(item: Item) async throws -> ChatRoom {
        guard let uid = await currentUserId() else {
            throw NSError(domain: "ChatRepository", code: 401, userInfo: [NSLocalizedDescriptionKey: "Silakan masuk ke akun Anda terlebih dahulu."])
        }
        if item.donorId.lowercased() == uid {
            throw NSError(domain: "ChatRepository", code: 400, userInfo: [NSLocalizedDescriptionKey: "Ini adalah barang donasi Anda sendiri. Cek daftar obrolan untuk membalas peminat."])
        }

        let existing: [ChatRoom] = try await SupabaseManager.client
            .from(tableRooms)
            .select()
            .eq("item_id", value: item.id)
            .eq("requester_id", value: uid)
            .limit(1)
            .execute()
            .value

        if let room = existing.first { return room }

        let myName = await currentUserDisplayName()
        let created: [ChatRoom] = try await SupabaseManager.client
            .from(tableRooms)
            .insert(
                NewChatRoom(
                    itemId: item.id,
                    itemTitle: item.title,
                    itemPhotoUrl: item.photoUrl,
                    donorId: item.donorId,
                    donorName: "Donatur",
                    requesterId: uid,
                    requesterName: myName
                )
            )
            .select()
            .execute()
            .value

        guard let room = created.first else {
            throw NSError(domain: "ChatRepository", code: -1, userInfo: [NSLocalizedDescriptionKey: "Gagal membuka ruang obrolan."])
        }
        return room
    }

    static func fetchMyRooms() async throws -> [ChatRoom] {
        guard let uid = await currentUserId() else { return [] }
        return try await SupabaseManager.client
            .from(tableRooms)
            .select()
            .or("donor_id.eq.\(uid),requester_id.eq.\(uid)")
            .order("last_message_at", ascending: false)
            .execute()
            .value
    }

    static func fetchRoomById(_ roomId: String) async throws -> ChatRoom? {
        let rows: [ChatRoom] = try await SupabaseManager.client
            .from(tableRooms)
            .select()
            .eq("id", value: roomId)
            .limit(1)
            .execute()
            .value
        return rows.first
    }

    static func fetchMessages(roomId: String) async throws -> [ChatMessage] {
        try await SupabaseManager.client
            .from(tableMessages)
            .select()
            .eq("room_id", value: roomId)
            .order("created_at", ascending: true)
            .execute()
            .value
    }

    static func sendMessage(
        roomId: String,
        content: String,
        imageData: Data? = nil,
        audioData: Data? = nil,
        audioDurationSec: Int? = nil
    ) async throws -> ChatMessage {
        guard let uid = await currentUserId() else {
            throw NSError(domain: "ChatRepository", code: 401, userInfo: [NSLocalizedDescriptionKey: "Silakan masuk ke akun Anda terlebih dahulu."])
        }
        let clean = content.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty || imageData != nil || audioData != nil else {
            throw NSError(domain: "ChatRepository", code: 400, userInfo: [NSLocalizedDescriptionKey: "Pesan, foto, atau pesan suara tidak boleh kosong."])
        }

        var uploadedImageUrl: String? = nil
        if let imageData {
            let path = "chat/\(roomId)/\(uid)_\(Int(Date().timeIntervalSince1970 * 1000)).jpg"
            try await SupabaseManager.client.storage
                .from(bucketPhotos)
                .upload(path, data: imageData, options: FileOptions(contentType: "image/jpeg", upsert: false))
            uploadedImageUrl = try SupabaseManager.client.storage
                .from(bucketPhotos)
                .getPublicURL(path: path)
                .absoluteString
        }

        var uploadedAudioUrl: String? = nil
        if let audioData {
            let path = "chat/\(roomId)/voice_\(uid)_\(Int(Date().timeIntervalSince1970 * 1000)).m4a"
            try await SupabaseManager.client.storage
                .from(bucketPhotos)
                .upload(path, data: audioData, options: FileOptions(contentType: "audio/mp4", upsert: false))
            uploadedAudioUrl = try SupabaseManager.client.storage
                .from(bucketPhotos)
                .getPublicURL(path: path)
                .absoluteString
        }

        let name = await currentUserDisplayName()
        let rows: [ChatMessage] = try await SupabaseManager.client
            .from(tableMessages)
            .insert(
                NewChatMessage(
                    roomId: roomId,
                    senderId: uid,
                    senderName: name,
                    content: clean,
                    imageUrl: uploadedImageUrl,
                    audioUrl: uploadedAudioUrl,
                    audioDurationSec: uploadedAudioUrl != nil ? max(1, audioDurationSec ?? 1) : nil
                )
            )
            .select()
            .execute()
            .value

        guard let msg = rows.first else {
            throw NSError(domain: "ChatRepository", code: -1, userInfo: [NSLocalizedDescriptionKey: "Gagal mengirim pesan."])
        }
        return msg
    }

    static func markRoomMessagesAsRead(roomId: String) async {
        guard let uid = await currentUserId() else { return }
        _ = try? await SupabaseManager.client
            .from(tableMessages)
            .update(ReadUpdate(is_read: true))
            .eq("room_id", value: roomId)
            .neq("sender_id", value: uid)
            .eq("is_read", value: false)
            .execute()
    }

    static func fetchUnreadCountsByRoom() async -> [String: Int] {
        guard let uid = await currentUserId() else { return [:] }
        do {
            let rows: [UnreadMsgRow] = try await SupabaseManager.client
                .from(tableMessages)
                .select("room_id")
                .neq("sender_id", value: uid)
                .eq("is_read", value: false)
                .execute()
                .value
            return Dictionary(grouping: rows, by: \.room_id).mapValues(\.count)
        } catch {
            return [:]
        }
    }

    static func fetchTotalUnreadCount() async -> Int {
        await fetchUnreadCountsByRoom().values.reduce(0, +)
    }

    static func deleteRoom(_ roomId: String) async throws {
        try await SupabaseManager.client
            .from(tableRooms)
            .delete()
            .eq("id", value: roomId)
            .execute()
    }

    static func deleteMessage(_ messageId: String) async throws {
        try await SupabaseManager.client
            .from(tableMessages)
            .delete()
            .eq("id", value: messageId)
            .execute()
    }
}
