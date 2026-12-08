import Foundation
import Supabase

enum ItemRepository {
    private static let table = "items"
    private static let bucket = "item-photos"
    private static let columns = """
        id,title,description,category,photo_url,latitude,longitude,kelurahan,kecamatan,\
        donor_id,donor_whatsapp,status,created_at,claimed_by,claimed_by_name,\
        recipient_confirmed,donor_confirmed,donated_at
        """

    private struct ItemIdParam: Encodable {
        let p_item_id: String
    }

    private struct ItemUpdatePayload: Encodable, Sendable {
        let title: String
        let description: String
        let category: String
        let photo_url: String
        let latitude: Double
        let longitude: Double
        let kelurahan: String
        let kecamatan: String
        let embedding: String?

        enum CodingKeys: String, CodingKey {
            case title, description, category, photo_url, latitude, longitude, kelurahan, kecamatan, embedding
        }

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(title, forKey: .title)
            try container.encode(description, forKey: .description)
            try container.encode(category, forKey: .category)
            try container.encode(photo_url, forKey: .photo_url)
            try container.encode(latitude, forKey: .latitude)
            try container.encode(longitude, forKey: .longitude)
            try container.encode(kelurahan, forKey: .kelurahan)
            try container.encode(kecamatan, forKey: .kecamatan)
            if let embedding {
                try container.encode(embedding, forKey: .embedding)
            }
        }
    }

    static func fetchItems() async throws -> [Item] {
        try await SupabaseManager.client
            .from(table)
            .select(columns)
            .order("created_at", ascending: false)
            .execute()
            .value
    }

    static func fetchItemsByDonor(_ donorId: String) async throws -> [Item] {
        try await SupabaseManager.client
            .from(table)
            .select(columns)
            .eq("donor_id", value: donorId)
            .order("created_at", ascending: false)
            .execute()
            .value
    }

    static func fetchItemsClaimedBy(_ userId: String) async throws -> [Item] {
        try await SupabaseManager.client
            .from(table)
            .select(columns)
            .eq("claimed_by", value: userId)
            .order("created_at", ascending: false)
            .execute()
            .value
    }

    static func fetchItemById(_ itemId: String) async throws -> Item? {
        let rows: [Item] = try await SupabaseManager.client
            .from(table)
            .select(columns)
            .eq("id", value: itemId)
            .limit(1)
            .execute()
            .value
        return rows.first
    }

    static func updateItem(
        existingItem: Item,
        title: String,
        description: String,
        category: String,
        newPhotoData: Data? = nil,
        newPlace: LocationPlace? = nil
    ) async throws -> Item {
        let user = try await SupabaseManager.client.auth.session.user
        let uid = user.id.uuidString.lowercased()
        guard existingItem.donorId.lowercased() == uid else {
            throw NSError(domain: "ItemRepository", code: 403, userInfo: [NSLocalizedDescriptionKey: "Hanya pendonasi pemilik barang yang dapat mengedit barang ini."])
        }

        let cleanTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanDesc = description.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanTitle.isEmpty else {
            throw NSError(domain: "ItemRepository", code: 400, userInfo: [NSLocalizedDescriptionKey: "Nama barang tidak boleh kosong."])
        }

        var finalPhotoUrl = existingItem.photoUrl
        var oldPhotoPathToDelete: String? = nil

        if let newPhotoData {
            let path = "items/\(uid)/\(Int(Date().timeIntervalSince1970 * 1000)).jpg"
            try await SupabaseManager.client.storage
                .from(bucket)
                .upload(path, data: newPhotoData, options: FileOptions(contentType: "image/jpeg", upsert: false))
            finalPhotoUrl = try SupabaseManager.client.storage
                .from(bucket)
                .getPublicURL(path: path)
                .absoluteString
            oldPhotoPathToDelete = extractStoragePath(from: existingItem.photoUrl)
        }

        let contentChanged = newPhotoData != nil ||
            cleanTitle != existingItem.title ||
            category != existingItem.category ||
            cleanDesc != (existingItem.description ?? "")

        var updatedEmbedding: String? = nil
        if contentChanged && GeminiEmbeddingService.isConfigured {
            var aiImageData = newPhotoData
            if aiImageData == nil, let url = URL(string: finalPhotoUrl) {
                aiImageData = try? await URLSession.shared.data(from: url).0
            }
            if let vector = try? await GeminiEmbeddingService.embedDonationItem(
                imageData: aiImageData,
                title: cleanTitle,
                category: category,
                description: cleanDesc
            ) {
                updatedEmbedding = GeminiEmbeddingService.toPgVectorString(vector)
            }
        }

        let payload = ItemUpdatePayload(
            title: cleanTitle,
            description: cleanDesc,
            category: category,
            photo_url: finalPhotoUrl,
            latitude: newPlace?.lat ?? existingItem.latitude,
            longitude: newPlace?.lng ?? existingItem.longitude,
            kelurahan: newPlace?.kelurahan ?? (existingItem.kelurahan ?? ""),
            kecamatan: newPlace?.kecamatan ?? (existingItem.kecamatan ?? ""),
            embedding: updatedEmbedding
        )

        let updatedRows: [Item] = try await SupabaseManager.client
            .from(table)
            .update(payload)
            .eq("id", value: existingItem.id)
            .eq("donor_id", value: uid)
            .select(columns)
            .execute()
            .value

        guard let updated = updatedRows.first else {
            throw NSError(domain: "ItemRepository", code: -1, userInfo: [NSLocalizedDescriptionKey: "Gagal menyimpan perubahan barang."])
        }

        if let oldPath = oldPhotoPathToDelete {
            _ = try? await SupabaseManager.client.storage.from(bucket).remove(paths: [oldPath])
        }

        return updated
    }

    static func deleteItem(_ item: Item) async throws {
        let user = try await SupabaseManager.client.auth.session.user
        let uid = user.id.uuidString.lowercased()
        guard item.donorId.lowercased() == uid else {
            throw NSError(domain: "ItemRepository", code: 403, userInfo: [NSLocalizedDescriptionKey: "Hanya pendonasi pemilik barang yang dapat menghapus barang ini."])
        }

        try await SupabaseManager.client
            .from(table)
            .delete()
            .eq("id", value: item.id)
            .eq("donor_id", value: uid)
            .execute()

        if let storagePath = extractStoragePath(from: item.photoUrl) {
            _ = try? await SupabaseManager.client.storage.from(bucket).remove(paths: [storagePath])
        }
    }

    private static func extractStoragePath(from photoUrl: String) -> String? {
        let marker = "/storage/v1/object/public/\(bucket)/"
        guard let range = photoUrl.range(of: marker) else { return nil }
        let pathPart = String(photoUrl[range.upperBound...])
            .components(separatedBy: "?").first?
            .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return pathPart.isEmpty ? nil : pathPart
    }

    static func createDonationItem(
        title: String,
        description: String,
        category: String,
        photoData: Data,
        place: LocationPlace,
        whatsapp: String?,
        embedding: String?
    ) async throws -> Item {
        let user = try await SupabaseManager.client.auth.session.user
        let uid = user.id.uuidString.lowercased()
        let path = "items/\(uid)/\(Int(Date().timeIntervalSince1970 * 1000)).jpg"

        try await SupabaseManager.client.storage
            .from(bucket)
            .upload(path, data: photoData, options: FileOptions(contentType: "image/jpeg", upsert: false))

        let photoUrl = try SupabaseManager.client.storage
            .from(bucket)
            .getPublicURL(path: path)
            .absoluteString

        let cleanWa = whatsapp?.trimmingCharacters(in: .whitespacesAndNewlines)
        let payload = NewItem(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            description: description.trimmingCharacters(in: .whitespacesAndNewlines),
            category: category,
            photoUrl: photoUrl,
            latitude: place.lat,
            longitude: place.lng,
            kelurahan: place.kelurahan,
            kecamatan: place.kecamatan,
            donorId: uid,
            donorWhatsapp: (cleanWa?.isEmpty == false) ? cleanWa : nil,
            status: "tersedia",
            embedding: embedding
        )

        let inserted: [Item] = try await SupabaseManager.client
            .from(table)
            .insert(payload)
            .select(columns)
            .execute()
            .value

        guard let item = inserted.first else {
            throw NSError(domain: "ItemRepository", code: -1, userInfo: [NSLocalizedDescriptionKey: "Gagal menyimpan barang donasi."])
        }
        return item
    }

    static func requestClaimItem(_ itemId: String) async throws -> Item {
        try await SupabaseManager.client
            .rpc("request_claim_item", params: ItemIdParam(p_item_id: itemId))
            .execute()
            .value
    }

    static func confirmHandoverByDonor(_ itemId: String) async throws -> Item {
        try await SupabaseManager.client
            .rpc("confirm_handover_donor", params: ItemIdParam(p_item_id: itemId))
            .execute()
            .value
    }

    static func cancelClaimItem(_ itemId: String) async throws -> Item {
        try await SupabaseManager.client
            .rpc("cancel_claim_item", params: ItemIdParam(p_item_id: itemId))
            .execute()
            .value
    }
}
