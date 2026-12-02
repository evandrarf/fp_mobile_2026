package com.example.berbagibarang.data

import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order

object ItemRepository {
    private const val TABLE_ITEMS = "items"

    /**
     * Mengambil seluruh barang donasi diurutkan dari yang terbaru.
     */
    suspend fun fetchItems(): List<Item> {
        return supabase.from(TABLE_ITEMS)
            .select {
                order(column = "created_at", order = Order.DESCENDING)
            }
            .decodeList<Item>()
    }

    /**
     * Mengambil detail satu barang berdasarkan ID.
     */
    suspend fun fetchItemById(itemId: String): Item? {
        return supabase.from(TABLE_ITEMS)
            .select {
                filter {
                    eq("id", itemId)
                }
            }
            .decodeSingleOrNull<Item>()
    }

    /**
     * Mengubah status barang dari Tersedia menjadi Sudah Didonasikan.
     */
    suspend fun markItemAsDonated(itemId: String): Item {
        val updated = try {
            updateStatus(itemId, Item.STATUS_SUDAH_DIDONASIKAN)
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("check", ignoreCase = true) || msg.contains("23514")) {
                updateStatus(itemId, Item.STATUS_DIDONASIKAN)
            } else {
                throw e
            }
        }
        return updated
            ?: throw IllegalStateException(
                "Status barang tidak dapat diperbarui. Pastikan akun Anda memiliki izin ubah status (kebijakan RLS Supabase)."
            )
    }

    private suspend fun updateStatus(itemId: String, newStatus: String): Item? {
        return supabase.from(TABLE_ITEMS)
            .update({
                set("status", newStatus)
            }) {
                filter {
                    eq("id", itemId)
                }
                select()
            }
            .decodeSingleOrNull<Item>()
    }
}
