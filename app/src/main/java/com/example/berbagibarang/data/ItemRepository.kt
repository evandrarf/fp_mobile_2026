package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.GeminiEmbeddingService
import com.example.berbagibarang.services.PlaceInfo
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object ItemRepository {
    private const val TABLE_ITEMS = "items"
    private const val BUCKET_PHOTOS = "item-photos"

    private val ITEM_COLUMNS = Columns.list(
        "id",
        "title",
        "description",
        "category",
        "photo_url",
        "latitude",
        "longitude",
        "kelurahan",
        "kecamatan",
        "donor_id",
        "donor_whatsapp",
        "status",
        "created_at",
        "claimed_by",
        "claimed_by_name",
        "recipient_confirmed",
        "donor_confirmed",
        "donated_at"
    )

    @Serializable
    private data class ItemIdParam(
        @SerialName("p_item_id") val itemId: String
    )

    /** Mengambil seluruh barang donasi diurutkan dari yang terbaru. */
    suspend fun fetchItems(): List<Item> {
        return supabase.from(TABLE_ITEMS)
            .select(ITEM_COLUMNS) {
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Item>()
    }

    /** Mengambil daftar barang yang didonasikan oleh pengguna tertentu. */
    suspend fun fetchItemsByDonor(donorId: String): List<Item> {
        return supabase.from(TABLE_ITEMS)
            .select(ITEM_COLUMNS) {
                filter {
                    eq("donor_id", donorId)
                }
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Item>()
    }

    /** Mengambil daftar barang yang diklaim / diajukan klaim oleh pengguna tertentu. */
    suspend fun fetchItemsClaimedBy(userId: String): List<Item> {
        return supabase.from(TABLE_ITEMS)
            .select(ITEM_COLUMNS) {
                filter {
                    eq("claimed_by", userId)
                }
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Item>()
    }

    /** Mengambil detail satu barang berdasarkan ID. */
    suspend fun fetchItemById(itemId: String): Item? {
        return supabase.from(TABLE_ITEMS)
            .select(ITEM_COLUMNS) {
                filter {
                    eq("id", itemId)
                }
            }
            .decodeSingleOrNull<Item>()
    }

    /** Memperbarui detail barang donasi milik sendiri (foto opsional, lokasi opsional, + regenerasi AI embedding). */
    suspend fun updateItem(
        existingItem: Item,
        title: String,
        description: String,
        category: String,
        newPhotoBytes: ByteArray? = null,
        newPlace: PlaceInfo? = null,
        onStageChange: (String) -> Unit = {}
    ): Item {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")
        require(existingItem.donorId == user.id) {
            "Hanya pendonasi pemilik barang yang dapat mengedit barang ini."
        }
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        require(cleanTitle.isNotEmpty()) { "Nama barang tidak boleh kosong." }

        var finalPhotoUrl = existingItem.photoUrl
        var oldPhotoPathToDelete: String? = null
        if (newPhotoBytes != null) {
            onStageChange("Mengunggah foto baru...")
            val path = "${user.id}/${System.currentTimeMillis()}.jpg"
            val bucket = supabase.storage.from(BUCKET_PHOTOS)
            bucket.upload(path, newPhotoBytes)
            finalPhotoUrl = bucket.publicUrl(path)
            oldPhotoPathToDelete = extractStoragePath(existingItem.photoUrl)
        }

        val contentChanged = newPhotoBytes != null ||
            cleanTitle != existingItem.title ||
            category != existingItem.category ||
            cleanDesc != existingItem.description.orEmpty()

        var updatedEmbedding: String? = null
        if (contentChanged && GeminiEmbeddingService.isConfigured()) {
            onStageChange("Memperbarui indeks AI...")
            runCatching {
                val aiImageBytes = newPhotoBytes
                    ?: runCatching { GeminiEmbeddingService.downloadImageBytes(finalPhotoUrl) }.getOrNull()
                val vector = GeminiEmbeddingService.embedDonationItem(
                    imageBytes = aiImageBytes,
                    title = cleanTitle,
                    category = category,
                    description = cleanDesc
                )
                GeminiEmbeddingService.toPgVectorString(vector)
            }.onSuccess { literal ->
                updatedEmbedding = literal
            }
        }

        onStageChange("Menyimpan perubahan...")
        val updated = supabase.from(TABLE_ITEMS)
            .update({
                set("title", cleanTitle)
                set("description", cleanDesc)
                set("category", category)
                set("photo_url", finalPhotoUrl)
                if (newPlace != null) {
                    set("latitude", newPlace.lat)
                    set("longitude", newPlace.lng)
                    set("kelurahan", newPlace.kelurahan)
                    set("kecamatan", newPlace.kecamatan)
                }
                if (updatedEmbedding != null) {
                    set("embedding", updatedEmbedding)
                }
            }) {
                filter {
                    eq("id", existingItem.id)
                    eq("donor_id", user.id)
                }
                select(ITEM_COLUMNS)
            }
            .decodeSingleOrNull<Item>()
            ?: throw IllegalStateException("Gagal menyimpan perubahan. Pastikan Anda pemilik barang ini.")

        if (oldPhotoPathToDelete != null) {
            runCatching {
                supabase.storage.from(BUCKET_PHOTOS).delete(oldPhotoPathToDelete)
            }
        }

        return updated
    }

    /** Menghapus barang donasi milik sendiri beserta foto di storage (best-effort). */
    suspend fun deleteItem(item: Item) {
        val user = supabase.auth.currentUserOrNull()
            ?: throw IllegalStateException("Silakan masuk ke akun Anda terlebih dahulu.")
        require(item.donorId == user.id) {
            "Hanya pendonasi pemilik barang yang dapat menghapus barang ini."
        }

        supabase.from(TABLE_ITEMS).delete {
            filter {
                eq("id", item.id)
                eq("donor_id", user.id)
            }
        }

        val storagePath = extractStoragePath(item.photoUrl)
        if (storagePath != null) {
            runCatching {
                supabase.storage.from(BUCKET_PHOTOS).delete(storagePath)
            }
        }
    }

    /** Tahap 1 Klaim 2 Sisi: Penerima mengajukan & mengonfirmasi klaim (tidak boleh self-claim). */
    suspend fun requestClaimItem(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "request_claim_item",
            parameters = ItemIdParam(itemId)
        ).decodeAs<Item>()
    }

    /** Tahap 2 Klaim 2 Sisi: Pendonasi mengonfirmasi serah terima barang ke penerima. */
    suspend fun confirmHandoverByDonor(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "confirm_handover_donor",
            parameters = ItemIdParam(itemId)
        ).decodeAs<Item>()
    }

    /** Membatalkan / menolak pengajuan klaim yang masih menunggu konfirmasi. */
    suspend fun cancelClaimItem(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "cancel_claim_item",
            parameters = ItemIdParam(itemId)
        ).decodeAs<Item>()
    }

    /** Mengekstrak object path relatif dari public URL Supabase Storage bucket item-photos. */
    internal fun extractStoragePath(photoUrl: String): String? {
        val marker = "/storage/v1/object/public/$BUCKET_PHOTOS/"
        val idx = photoUrl.indexOf(marker)
        if (idx < 0) return null
        val raw = photoUrl.substring(idx + marker.length).substringBefore("?").trim()
        return raw.takeIf { it.isNotEmpty() }
    }
}
