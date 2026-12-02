package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object ItemRepository {
    private const val TABLE_ITEMS = "items"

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

    /** Tahap 1 Klaim 2 Sisi: Penerima mengajukan & mengonfirmasi klaim (tidak boleh self-claim). */
    suspend fun requestClaimItem(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "request_claim_item",
            parameters = ItemIdParam(itemId)
        ).decodeSingle<Item>()
    }

    /** Tahap 2 Klaim 2 Sisi: Pendonasi mengonfirmasi serah terima barang ke penerima. */
    suspend fun confirmHandoverByDonor(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "confirm_handover_donor",
            parameters = ItemIdParam(itemId)
        ).decodeSingle<Item>()
    }

    /** Membatalkan / menolak pengajuan klaim yang masih menunggu konfirmasi. */
    suspend fun cancelClaimItem(itemId: String): Item {
        return supabase.postgrest.rpc(
            function = "cancel_claim_item",
            parameters = ItemIdParam(itemId)
        ).decodeSingle<Item>()
    }
}
