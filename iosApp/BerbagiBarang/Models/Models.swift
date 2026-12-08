import Foundation

struct UserCoordinates: Equatable, Sendable {
    let lat: Double
    let lng: Double
}

struct LocationPlace: Equatable, Sendable {
    let lat: Double
    let lng: Double
    let kelurahan: String
    let kecamatan: String

    var label: String {
        [kelurahan, kecamatan]
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: ", ")
    }
}

struct NewItem: Encodable, Sendable {
    let title: String
    let description: String
    let category: String
    let photoUrl: String
    let latitude: Double
    let longitude: Double
    let kelurahan: String
    let kecamatan: String
    let donorId: String
    let donorWhatsapp: String?
    let status: String
    let embedding: String?

    enum CodingKeys: String, CodingKey {
        case title, description, category, latitude, longitude, kelurahan, kecamatan, status, embedding
        case photoUrl = "photo_url"
        case donorId = "donor_id"
        case donorWhatsapp = "donor_whatsapp"
    }
}

struct Item: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let title: String
    let description: String?
    let category: String
    let photoUrl: String
    let latitude: Double
    let longitude: Double
    let kelurahan: String?
    let kecamatan: String?
    let donorId: String
    let donorWhatsapp: String?
    let status: String
    let createdAt: String?
    let claimedBy: String?
    let claimedByName: String?
    let recipientConfirmed: Bool
    let donorConfirmed: Bool
    let donatedAt: String?

    enum CodingKeys: String, CodingKey {
        case id, title, description, category, latitude, longitude, kelurahan, kecamatan, status
        case photoUrl = "photo_url"
        case donorId = "donor_id"
        case donorWhatsapp = "donor_whatsapp"
        case createdAt = "created_at"
        case claimedBy = "claimed_by"
        case claimedByName = "claimed_by_name"
        case recipientConfirmed = "recipient_confirmed"
        case donorConfirmed = "donor_confirmed"
        case donatedAt = "donated_at"
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        title = try c.decode(String.self, forKey: .title)
        description = try c.decodeIfPresent(String.self, forKey: .description)
        category = try c.decode(String.self, forKey: .category)
        photoUrl = try c.decode(String.self, forKey: .photoUrl)
        latitude = try c.decode(Double.self, forKey: .latitude)
        longitude = try c.decode(Double.self, forKey: .longitude)
        kelurahan = try c.decodeIfPresent(String.self, forKey: .kelurahan)
        kecamatan = try c.decodeIfPresent(String.self, forKey: .kecamatan)
        donorId = try c.decode(String.self, forKey: .donorId)
        donorWhatsapp = try c.decodeIfPresent(String.self, forKey: .donorWhatsapp)
        status = try c.decode(String.self, forKey: .status)
        createdAt = try c.decodeIfPresent(String.self, forKey: .createdAt)
        claimedBy = try c.decodeIfPresent(String.self, forKey: .claimedBy)
        claimedByName = try c.decodeIfPresent(String.self, forKey: .claimedByName)
        recipientConfirmed = try c.decodeIfPresent(Bool.self, forKey: .recipientConfirmed) ?? false
        donorConfirmed = try c.decodeIfPresent(Bool.self, forKey: .donorConfirmed) ?? false
        donatedAt = try c.decodeIfPresent(String.self, forKey: .donatedAt)
    }

    static let categories = ["Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya"]

    var isDonated: Bool {
        let s = status.lowercased()
        return s == "sudah_didonasikan" || s == "didonasikan"
    }

    var isPendingConfirmation: Bool {
        if isDonated { return false }
        let s = status.lowercased()
        return s == "menunggu_konfirmasi" || (claimedBy != nil && recipientConfirmed && !donorConfirmed)
    }

    var isAvailable: Bool {
        !isDonated && !isPendingConfirmation
    }

    var statusLabel: String {
        if isDonated { return "Sudah Didonasikan" }
        if isPendingConfirmation { return "Menunggu Konfirmasi" }
        return "Tersedia"
    }

    var areaLabel: String {
        let parts = [kelurahan, kecamatan]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? "Lokasi GPS tersedia" : parts.joined(separator: ", ")
    }
}

struct SimilarItem: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let title: String
    let description: String?
    let category: String
    let photoUrl: String
    let latitude: Double
    let longitude: Double
    let kelurahan: String?
    let kecamatan: String?
    let donorId: String
    let donorWhatsapp: String?
    let status: String
    let createdAt: String?
    let similarity: Double

    enum CodingKeys: String, CodingKey {
        case id, title, description, category, latitude, longitude, kelurahan, kecamatan, status, similarity
        case photoUrl = "photo_url"
        case donorId = "donor_id"
        case donorWhatsapp = "donor_whatsapp"
        case createdAt = "created_at"
    }

    var isAvailable: Bool { status.lowercased() == "tersedia" }
    var statusLabel: String { isAvailable ? "Tersedia" : "Sudah Didonasikan" }
    var similarityPercent: Int { Int((min(max(similarity, 0), 1) * 100).rounded()) }
    var areaLabel: String {
        let parts = [kelurahan, kecamatan]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? "Lokasi GPS tersedia" : parts.joined(separator: ", ")
    }
}

struct NewWishlist: Encodable, Sendable {
    let userId: String
    let title: String
    let notes: String?
    let category: String?
    let photoUrl: String?
    let embedding: String

    enum CodingKeys: String, CodingKey {
        case title, notes, category, embedding
        case userId = "user_id"
        case photoUrl = "photo_url"
    }
}

struct Wishlist: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let userId: String
    let title: String
    let notes: String?
    let category: String?
    let photoUrl: String?
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, title, notes, category
        case userId = "user_id"
        case photoUrl = "photo_url"
        case createdAt = "created_at"
    }
}

struct WishlistMatch: Codable, Identifiable, Hashable, Sendable {
    let wishlistId: String
    let wishlistTitle: String
    let wishlistPhotoUrl: String?
    let itemId: String
    let title: String
    let description: String?
    let category: String
    let photoUrl: String
    let latitude: Double
    let longitude: Double
    let kelurahan: String?
    let kecamatan: String?
    let donorId: String
    let donorWhatsapp: String?
    let status: String
    let createdAt: String?
    let similarity: Double

    var id: String { "\(wishlistId)_\(itemId)" }

    enum CodingKeys: String, CodingKey {
        case title, description, category, latitude, longitude, kelurahan, kecamatan, status, similarity
        case wishlistId = "wishlist_id"
        case wishlistTitle = "wishlist_title"
        case wishlistPhotoUrl = "wishlist_photo_url"
        case itemId = "item_id"
        case photoUrl = "photo_url"
        case donorId = "donor_id"
        case donorWhatsapp = "donor_whatsapp"
        case createdAt = "created_at"
    }

    var isAvailable: Bool { status.lowercased() == "tersedia" }
    var similarityPercent: Int { Int((min(max(similarity, 0), 1) * 100).rounded()) }
    var areaLabel: String {
        let parts = [kelurahan, kecamatan]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? "Lokasi GPS tersedia" : parts.joined(separator: ", ")
    }
}

struct NewChatRoom: Encodable, Sendable {
    let itemId: String
    let itemTitle: String
    let itemPhotoUrl: String?
    let donorId: String
    let donorName: String?
    let requesterId: String
    let requesterName: String?

    enum CodingKeys: String, CodingKey {
        case itemId = "item_id"
        case itemTitle = "item_title"
        case itemPhotoUrl = "item_photo_url"
        case donorId = "donor_id"
        case donorName = "donor_name"
        case requesterId = "requester_id"
        case requesterName = "requester_name"
    }
}

struct ChatRoom: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let itemId: String
    let itemTitle: String
    let itemPhotoUrl: String?
    let donorId: String
    let donorName: String?
    let requesterId: String
    let requesterName: String?
    let lastMessage: String?
    let lastMessageAt: String?
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id
        case itemId = "item_id"
        case itemTitle = "item_title"
        case itemPhotoUrl = "item_photo_url"
        case donorId = "donor_id"
        case donorName = "donor_name"
        case requesterId = "requester_id"
        case requesterName = "requester_name"
        case lastMessage = "last_message"
        case lastMessageAt = "last_message_at"
        case createdAt = "created_at"
    }
}

struct NewChatMessage: Encodable, Sendable {
    let roomId: String
    let senderId: String
    let senderName: String?
    let content: String
    let imageUrl: String?
    let audioUrl: String?
    let audioDurationSec: Int?

    enum CodingKeys: String, CodingKey {
        case content
        case roomId = "room_id"
        case senderId = "sender_id"
        case senderName = "sender_name"
        case imageUrl = "image_url"
        case audioUrl = "audio_url"
        case audioDurationSec = "audio_duration_sec"
    }
}

struct ChatMessage: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let roomId: String
    let senderId: String
    let senderName: String?
    let content: String
    let imageUrl: String?
    let audioUrl: String?
    let audioDurationSec: Int?
    let isRead: Bool
    let createdAt: String?

    enum CodingKeys: String, CodingKey {
        case id, content
        case roomId = "room_id"
        case senderId = "sender_id"
        case senderName = "sender_name"
        case imageUrl = "image_url"
        case audioUrl = "audio_url"
        case audioDurationSec = "audio_duration_sec"
        case isRead = "is_read"
        case createdAt = "created_at"
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        roomId = try c.decode(String.self, forKey: .roomId)
        senderId = try c.decode(String.self, forKey: .senderId)
        senderName = try c.decodeIfPresent(String.self, forKey: .senderName)
        content = try c.decode(String.self, forKey: .content)
        imageUrl = try c.decodeIfPresent(String.self, forKey: .imageUrl)
        audioUrl = try c.decodeIfPresent(String.self, forKey: .audioUrl)
        audioDurationSec = try c.decodeIfPresent(Int.self, forKey: .audioDurationSec)
        isRead = try c.decodeIfPresent(Bool.self, forKey: .isRead) ?? false
        createdAt = try c.decodeIfPresent(String.self, forKey: .createdAt)
    }
}
