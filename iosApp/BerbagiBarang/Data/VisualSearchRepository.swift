import Foundation
import Supabase

enum VisualSearchRepository {
    private static let tableWishlists = "wishlists"
    private static let bucketPhotos = "item-photos"
    private static let wishlistColumns = "id,user_id,title,notes,category,photo_url,created_at"

    private struct MatchItemsParams: Encodable {
        let query_embedding: String
        let match_threshold: Double
        let match_count: Int
        let only_available: Bool
        let filter_category: String?
    }

    private struct MatchWishlistsParams: Encodable {
        let match_threshold: Double
        let max_per_wishlist: Int
        let exclude_own_items: Bool
    }

    private struct CountMatchingWishlistsParams: Encodable {
        let p_item_id: String
        let match_threshold: Double
    }

    static func searchSimilarItems(
        embedding: [Float],
        matchThreshold: Double = 0.72,
        matchCount: Int = 20,
        onlyAvailable: Bool = true,
        filterCategory: String? = nil
    ) async throws -> [SimilarItem] {
        let vectorLiteral = GeminiEmbeddingService.toPgVectorString(embedding)
        let cat = filterCategory?.trimmingCharacters(in: .whitespacesAndNewlines)
        let rawResults: [SimilarItem] = try await SupabaseManager.client
            .rpc(
                "match_items",
                params: MatchItemsParams(
                    query_embedding: vectorLiteral,
                    match_threshold: matchThreshold,
                    match_count: matchCount,
                    only_available: onlyAvailable,
                    filter_category: (cat?.isEmpty == false) ? cat : nil
                )
            )
            .execute()
            .value

        guard rawResults.count > 1, let topScore = rawResults.first?.similarity else {
            return rawResults
        }
        if topScore >= 0.76 {
            let cutoff = max(matchThreshold, topScore - 0.065)
            return rawResults.filter { $0.similarity >= cutoff }
        }
        return rawResults
    }

    static func createWishlist(
        title: String,
        notes: String?,
        category: String?,
        photoData: Data?,
        embedding: [Float]
    ) async throws -> Wishlist {
        let user = try await SupabaseManager.client.auth.session.user
        let uid = user.id.uuidString.lowercased()

        var photoUrl: String? = nil
        if let photoData {
            let path = "wishlists/\(uid)/\(Int(Date().timeIntervalSince1970 * 1000)).jpg"
            try await SupabaseManager.client.storage
                .from(bucketPhotos)
                .upload(path, data: photoData, options: FileOptions(contentType: "image/jpeg", upsert: false))
            photoUrl = try SupabaseManager.client.storage
                .from(bucketPhotos)
                .getPublicURL(path: path)
                .absoluteString
        }

        let vectorLiteral = GeminiEmbeddingService.toPgVectorString(embedding)
        let cleanNotes = notes?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanCat = category?.trimmingCharacters(in: .whitespacesAndNewlines)

        let inserted: [Wishlist] = try await SupabaseManager.client
            .from(tableWishlists)
            .insert(
                NewWishlist(
                    userId: uid,
                    title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                    notes: (cleanNotes?.isEmpty == false) ? cleanNotes : nil,
                    category: (cleanCat?.isEmpty == false) ? cleanCat : nil,
                    photoUrl: photoUrl,
                    embedding: vectorLiteral
                )
            )
            .select(wishlistColumns)
            .execute()
            .value

        guard let wishlist = inserted.first else {
            throw NSError(domain: "VisualSearchRepository", code: -1, userInfo: [NSLocalizedDescriptionKey: "Gagal menyimpan wishlist."])
        }
        return wishlist
    }

    static func fetchMyWishlists() async throws -> [Wishlist] {
        guard let uid = await ChatRepository.currentUserId() else { return [] }
        return try await SupabaseManager.client
            .from(tableWishlists)
            .select(wishlistColumns)
            .eq("user_id", value: uid)
            .order("created_at", ascending: false)
            .execute()
            .value
    }

    static func deleteWishlist(_ wishlistId: String) async throws {
        try await SupabaseManager.client
            .from(tableWishlists)
            .delete()
            .eq("id", value: wishlistId)
            .execute()
    }

    static func fetchWishlistMatches(
        matchThreshold: Double = 0.72,
        maxPerWishlist: Int = 5,
        excludeOwnItems: Bool = false
    ) async throws -> [WishlistMatch] {
        let rawMatches: [WishlistMatch] = try await SupabaseManager.client
            .rpc(
                "match_user_wishlists_with_items",
                params: MatchWishlistsParams(
                    match_threshold: matchThreshold,
                    max_per_wishlist: maxPerWishlist,
                    exclude_own_items: excludeOwnItems
                )
            )
            .execute()
            .value

        let grouped = Dictionary(grouping: rawMatches, by: \.wishlistId)
        return grouped.values.flatMap { group -> [WishlistMatch] in
            let sorted = group.sorted { $0.similarity > $1.similarity }
            guard let top = sorted.first?.similarity else { return [] }
            if top >= 0.76 {
                let cutoff = max(matchThreshold, top - 0.065)
                return sorted.filter { $0.similarity >= cutoff }
            }
            return sorted
        }
        .sorted { $0.similarity > $1.similarity }
    }

    static func countMatchingWishlistsForItem(
        _ itemId: String,
        matchThreshold: Double = 0.73
    ) async -> Int {
        (try? await SupabaseManager.client
            .rpc(
                "count_matching_wishlists_for_item",
                params: CountMatchingWishlistsParams(
                    p_item_id: itemId,
                    match_threshold: matchThreshold
                )
            )
            .execute()
            .value) ?? 0
    }
}
