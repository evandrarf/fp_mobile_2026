package com.example.berbagibarang

import com.example.berbagibarang.data.SimilarItem
import com.example.berbagibarang.services.GeminiEmbeddingService
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class GeminiEmbeddingServiceTest {

    @Test
    fun toPgVectorString_usesUsDecimalDotEvenInIndonesianLocale() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("id-ID"))
            val literal = GeminiEmbeddingService.toPgVectorString(listOf(0.5f, -0.25f, 0f))
            assertEquals("[0.500000,-0.250000,0.000000]", literal)
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun buildItemContextText_formatsNonBlankFieldsOnly() {
        val full = GeminiEmbeddingService.buildItemContextText(
            title = "Jaket Denim",
            category = "Pakaian",
            description = "Ukuran L warna biru"
        )
        assertEquals("Judul: Jaket Denim. Kategori: Pakaian. Deskripsi: Ukuran L warna biru", full)

        val noDesc = GeminiEmbeddingService.buildItemContextText(
            title = "Kursi Belajar",
            category = "Perabot",
            description = "   "
        )
        assertEquals("Judul: Kursi Belajar. Kategori: Perabot", noDesc)
    }

    @Test
    fun similarItem_clampsSimilarityPercent() {
        val item = SimilarItem(
            id = "1",
            title = "Buku Algoritma",
            category = "Buku",
            photoUrl = "https://example.com/a.jpg",
            latitude = -7.25,
            longitude = 112.75,
            donorId = "donor-1",
            status = "tersedia",
            similarity = 0.876
        )
        assertEquals(88, item.similarityPercent)
        assertEquals(true, item.isAvailable)
    }
}
