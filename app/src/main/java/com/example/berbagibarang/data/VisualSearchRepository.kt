package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.GeminiEmbeddingService
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object VisualSearchRepository {
    private const val TABLE_ITEMS = "items"
    private const val TABLE_WISHLISTS = "wishlists"
    private const val BUCKET_PHOTOS = "item-photos"

    @Serializable
    private data class MatchItemsParams(
        @SerialName("query_embedding") val queryEmbedding: String,
        @SerialName("match_threshold") val matchThreshold: Double,
        @SerialName("match_count") val matchCount: Int,
        @SerialName("only_available") val onlyAvailable: Boolean,
        @SerialName("filter_category") val filterCategory: String?
    )

    @Serializable
    private data class MatchWishlistsParams(
        @SerialName("match_threshold") val matchThreshold: Double,
        @SerialName("max_per_wishlist") val maxPerWishlist: Int,
        @SerialName("exclude_own_items") val excludeOwnItems: Boolean
    )

    @Serializable
    private data class CountMatchingWishlistsParams(
        @SerialName("p_item_id") val itemId: String,
        @SerialName("match_threshold") val matchThreshold: Double
    )

    /**
     * Mencari barang donasi paling cocok dengan ambang akurasi tinggi + penyaring selisih skor
     * agar barang yang tidak relevan tidak ikut tampil.
     */
    suspend fun searchSimilarItems(
        embedding: List<Float>,
        matchThreshold: Double = 0.72,
        matchCount: Int = 20,
        onlyAvailable: Boolean = true,
        filterCategory: String? = null
    ): List<SimilarItem> {
        val vectorLiteral = GeminiEmbeddingService.toPgVectorString(embedding)
        val rawResults = supabase.postgrest.rpc(
            function = "match_items",
            parameters = MatchItemsParams(
                queryEmbedding = vectorLiteral,
                matchThreshold = matchThreshold,
                matchCount = matchCount,
                onlyAvailable = onlyAvailable,
                filterCategory = filterCategory?.takeIf { it.isNotBlank() }
            )
        ).decodeList<SimilarItem>()

        if (rawResults.size <= 1) return rawResults

        // Jika hasil teratas sangat kuat (>= 0.76), saring hasil noise yang jauh di bawahnya
        val topScore = rawResults.first().similarity
        return if (topScore >= 0.76) {
            val dynamicCutoff = maxOf(matchThreshold, topScore - 0.065)
            rawResults.filter { it.similarity >= dynamicCutoff }
        } else {
            rawResults
        }
    }

    /**
     * Menyimpan wishlist baru beserta foto referensi (opsional) dan representasi AI ke Supabase.
     */
    suspend fun createWishlist(
        title: String,
        notes: String?,
        category: String?,
        photoBytes: ByteArray?,
        embedding: List<Float>
    ): Wishlist {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")

        val photoUrl = if (photoBytes != null) {
            val path = "wishlists/${user.id}/${System.currentTimeMillis()}.jpg"
            val bucket = supabase.storage.from(BUCKET_PHOTOS)
            bucket.upload(path, photoBytes)
            bucket.publicUrl(path)
        } else {
            null
        }

        val vectorLiteral = GeminiEmbeddingService.toPgVectorString(embedding)
        return supabase.from(TABLE_WISHLISTS)
            .insert(
                NewWishlist(
                    userId = user.id,
                    title = title.trim(),
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    category = category?.trim()?.takeIf { it.isNotEmpty() },
                    photoUrl = photoUrl,
                    embedding = vectorLiteral
                )
            ) {
                select(
                    Columns.list(
                        "id",
                        "user_id",
                        "title",
                        "notes",
                        "category",
                        "photo_url",
                        "created_at"
                    )
                )
            }
            .decodeSingle<Wishlist>()
    }

    suspend fun fetchMyWishlists(): List<Wishlist> {
        val user = supabase.auth.currentUserOrNull() ?: return emptyList()
        return supabase.from(TABLE_WISHLISTS)
            .select(
                Columns.list(
                    "id",
                    "user_id",
                    "title",
                    "notes",
                    "category",
                    "photo_url",
                    "created_at"
                )
            ) {
                filter {
                    eq("user_id", user.id)
                }
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Wishlist>()
    }

    suspend fun deleteWishlist(wishlistId: String) {
        supabase.from(TABLE_WISHLISTS).delete {
            filter {
                eq("id", wishlistId)
            }
        }
    }

    /**
     * Mencocokkan semua wishlist milik pengguna aktif dengan barang donasi yang tersedia.
     */
    suspend fun fetchWishlistMatches(
        matchThreshold: Double = 0.72,
        maxPerWishlist: Int = 5,
        excludeOwnItems: Boolean = false
    ): List<WishlistMatch> {
        val rawMatches = supabase.postgrest.rpc(
            function = "match_user_wishlists_with_items",
            parameters = MatchWishlistsParams(
                matchThreshold = matchThreshold,
                maxPerWishlist = maxPerWishlist,
                excludeOwnItems = excludeOwnItems
            )
        ).decodeList<WishlistMatch>()

        // Saring per wishlist agar hanya barang yang benar-benar relevan yang muncul
        return rawMatches
            .groupBy { it.wishlistId }
            .values
            .flatMap { group ->
                val sorted = group.sortedByDescending { it.similarity }
                val top = sorted.firstOrNull()?.similarity ?: return@flatMap emptyList()
                if (top >= 0.76) {
                    val cutoff = maxOf(matchThreshold, top - 0.065)
                    sorted.filter { it.similarity >= cutoff }
                } else {
                    sorted
                }
            }
            .sortedByDescending { it.similarity }
    }

    suspend fun countMatchingWishlistsForItem(
        itemId: String,
        matchThreshold: Double = 0.73
    ): Int {
        return runCatching {
            supabase.postgrest.rpc(
                function = "count_matching_wishlists_for_item",
                parameters = CountMatchingWishlistsParams(
                    itemId = itemId,
                    matchThreshold = matchThreshold
                )
            ).decodeAs<Int>()
        }.getOrDefault(0)
    }

    /**
     * Memperbarui data pencarian untuk barang lama yang belum teranalisis.
     */
    suspend fun backfillMissingEmbeddings(
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): Pair<Int, Int> {
        val missingItems = supabase.from(TABLE_ITEMS)
            .select(
                Columns.list(
                    "id", "title", "description", "category", "photo_url",
                    "latitude", "longitude", "kelurahan", "kecamatan",
                    "donor_id", "donor_whatsapp", "status", "created_at"
                )
            ) {
                filter {
                    exact("embedding", null)
                }
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Item>()

        if (missingItems.isEmpty()) return 0 to 0

        var successCount = 0
        missingItems.forEachIndexed { index, item ->
            onProgress(index + 1, missingItems.size)
            runCatching {
                val photoBytes = GeminiEmbeddingService.downloadImageBytes(item.photoUrl)
                val vector = GeminiEmbeddingService.embedDonationItem(
                    imageBytes = photoBytes,
                    title = item.title,
                    category = item.category,
                    description = item.description
                )
                val vectorLiteral = GeminiEmbeddingService.toPgVectorString(vector)
                supabase.from(TABLE_ITEMS).update({
                    set("embedding", vectorLiteral)
                }) {
                    filter {
                        eq("id", item.id)
                    }
                }
            }.onSuccess {
                successCount++
            }
        }
        return successCount to missingItems.size
    }
}
