package com.example.berbagibarang.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NewItem(
    val title: String,
    val description: String,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String,
    val kecamatan: String,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String?,
    val status: String = "tersedia"
)

// Dipakai Orang 2 untuk membaca data
@Serializable
data class Item(
    val id: String,
    val title: String,
    val description: String? = null,
    val category: String,
    @SerialName("photo_url") val photoUrl: String,
    val latitude: Double,
    val longitude: Double,
    val kelurahan: String? = null,
    val kecamatan: String? = null,
    @SerialName("donor_id") val donorId: String,
    @SerialName("donor_whatsapp") val donorWhatsapp: String? = null,
    val status: String,
    @SerialName("created_at") val createdAt: String? = null
) {
    val isAvailable: Boolean
        get() = status.equals(STATUS_TERSEDIA, ignoreCase = true)

    val statusLabel: String
        get() = if (isAvailable) "Tersedia" else "Sudah Didonasikan"

    val areaLabel: String
        get() = listOfNotNull(kelurahan, kecamatan)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .ifBlank { "Lokasi GPS tersedia" }

    companion object {
        const val STATUS_TERSEDIA = "tersedia"
        const val STATUS_SUDAH_DIDONASIKAN = "sudah_didonasikan"
        const val STATUS_DIDONASIKAN = "didonasikan"

        val CATEGORIES = listOf("Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya")
    }
}