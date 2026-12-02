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

    static func fetchItems() async throws -> [Item] {
        try await SupabaseManager.client
            .from(table)
            .select(columns)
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
