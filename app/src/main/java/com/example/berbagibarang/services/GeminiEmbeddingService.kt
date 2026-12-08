package com.example.berbagibarang.services

import android.util.Base64
import com.example.berbagibarang.BuildConfig
import com.example.berbagibarang.data.Item
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.sqrt

data class VisionAnalysis(
    val itemName: String,
    val category: String?,
    val tags: String,
    val visualDetails: String,
    val suggestedTitle: String = "",
    val suggestedDescription: String = "",
    val conditionHint: String = ""
) {
    /** Judul donasi siap pakai untuk auto-fill form. */
    fun bestTitle(): String {
        val raw = suggestedTitle.trim().ifBlank { itemName.trim() }
        return raw.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.forLanguageTag("id-ID")) else ch.toString()
        }
    }

    /** Deskripsi lengkap + saran kondisi siap pakai untuk auto-fill form. */
    fun bestDescription(): String {
        val desc = suggestedDescription.trim().ifBlank { visualDetails.trim() }
        val cond = conditionHint.trim()
        return when {
            desc.isNotBlank() && cond.isNotBlank() && !desc.contains(cond, ignoreCase = true) ->
                "$desc\nPerkiraan kondisi: $cond"
            desc.isNotBlank() -> desc
            cond.isNotBlank() -> "Perkiraan kondisi: $cond"
            else -> ""
        }
    }
}

data class SearchVectorQuery(
    val vector: List<Float>,
    val detectedItemName: String? = null,
    val detectedCategory: String? = null
)

/**
 * Layanan AI untuk mengenali jenis barang dari foto dan mencocokkannya secara semantik.
 * Menggunakan dua tahap:
 * 1) Vision Recognition (Gemini Flash) -> mengenali nama objek, kategori, warna & ciri fisik.
 * 2) Semantic Retrieval (gemini-embedding-001 dengan taskType RETRIEVAL_DOCUMENT / RETRIEVAL_QUERY)
 *    -> menghasilkan jarak kemiripan yang tajam antara barang relevan vs tidak relevan.
 */
object GeminiEmbeddingService {
    const val EMBEDDING_DIMENSION = 768

    private val visionModels = listOf(
        "gemini-2.5-flash",
        "gemini-flash-latest"
    )

    private val embeddingModels = listOf(
        "gemini-embedding-001",
        "gemini-embedding-2"
    )

    private val json = Json {
        ignoreUnknownKeys = true
    }

    private val httpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                    readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
                }
            }
        }
    }

    fun isConfigured(): Boolean = BuildConfig.GEMINI_API_KEY.isNotBlank()

    fun buildItemContextText(title: String, category: String, description: String?): String {
        val parts = mutableListOf<String>()
        if (title.isNotBlank()) parts += "Judul: ${title.trim()}"
        if (category.isNotBlank()) parts += "Kategori: ${category.trim()}"
        if (!description.isNullOrBlank()) parts += "Deskripsi: ${description.trim()}"
        return parts.joinToString(". ")
    }

    /**
     * Mengenali barang utama, kategori, dan ciri visual dari foto menggunakan Vision AI.
     */
    suspend fun analyzeImage(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): VisionAnalysis = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        val optimizedBytes = runCatching { ImageUtils.compressBytes(imageBytes, maxSide = 768, quality = 75) }
            .getOrDefault(imageBytes)
        val b64 = Base64.encodeToString(optimizedBytes, Base64.NO_WRAP)

        val prompt = """
            Analisis foto barang ini untuk aplikasi berbagi barang bekas di Indonesia.
            Balas HANYA JSON valid tanpa markdown dengan format persis:
            {"item":"nama jenis barang utama singkat bahasa Indonesia (contoh: kursi kayu, jaket denim, sepatu sneakers, headphone, buku, lampu meja, tas ransel, meja lipat)","title":"judul donasi singkat & jelas bahasa Indonesia maksimal 50 karakter (contoh: Jaket Denim Biru Lengan Panjang)","category":"pilih SATU saja dari: Pakaian, Elektronik, Buku, Perabot, Lainnya","condition":"taksiran kondisi singkat & jujur dari tampilan foto (contoh: Terlihat terawat dan layak pakai, atau Ada sedikit tanda pemakaian wajar)","description":"deskripsi informatif 1-2 kalimat bahasa Indonesia mencakup bentuk, warna, bahan, dan kegunaan barang untuk calon penerima","tags":"5 kata kunci bahasa Indonesia relevan dipisah koma","visual":"deskripsi singkat bentuk, warna, dan bahan"}
        """.trimIndent()

        var lastError: Exception? = null
        for (model in visionModels) {
            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", prompt) })
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", mimeType)
                                    put("data", b64)
                                })
                            })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("responseMimeType", "application/json")
                    put("temperature", 0.1)
                })
            }.toString()

            val response = httpClient.post(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            ) {
                header("x-goog-api-key", apiKey)
                contentType(ContentType.Application.Json)
                setBody(payload)
            }

            val bodyText = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound) {
                lastError = IllegalStateException("Model $model tidak tersedia.")
                continue
            }

            if (response.status.value !in 200..299) {
                throw IllegalStateException(mapApiError(response.status.value, bodyText))
            }

            return@withContext parseVisionAnalysis(bodyText)
        }

        throw lastError ?: IllegalStateException("Gagal mengenali foto barang.")
    }

    /**
     * Membuat representasi pencarian untuk barang donasi yang akan disimpan di database.
     * Jika [precomputedVision] sudah tersedia (mis. dari AI Auto-Fill), tidak perlu memanggil Vision API ulang.
     */
    suspend fun embedDonationItem(
        imageBytes: ByteArray?,
        title: String,
        category: String,
        description: String?,
        precomputedVision: VisionAnalysis? = null
    ): List<Float> {
        val vision = precomputedVision ?: imageBytes?.let { bytes ->
            runCatching { analyzeImage(bytes) }.getOrNull()
        }

        val canonicalParts = mutableListOf<String>()
        if (vision != null && vision.itemName.isNotBlank()) {
            canonicalParts += "Barang: ${vision.itemName}"
        }
        if (title.isNotBlank()) {
            canonicalParts += "Judul: ${title.trim()}"
        }
        val finalCategory = category.ifBlank { vision?.category.orEmpty() }
        if (finalCategory.isNotBlank()) {
            canonicalParts += "Kategori: $finalCategory"
        }
        if (vision != null && vision.tags.isNotBlank()) {
            canonicalParts += "Kata kunci: ${vision.tags}"
        }
        if (vision != null && vision.visualDetails.isNotBlank()) {
            canonicalParts += "Visual: ${vision.visualDetails}"
        }
        if (!description.isNullOrBlank()) {
            canonicalParts += "Catatan: ${description.trim()}"
        }

        return embedTextWithTask(
            text = canonicalParts.joinToString(". "),
            taskType = "RETRIEVAL_DOCUMENT"
        )
    }

    /**
     * Membuat query pencarian dari foto dan/atau teks deskripsi.
     * Mengembalikan vektor pencarian beserta nama objek & kategori yang terdeteksi dari foto.
     */
    suspend fun buildSearchQuery(
        imageBytes: ByteArray? = null,
        text: String? = null
    ): SearchVectorQuery {
        val cleanText = text?.trim()?.takeIf { it.isNotEmpty() }
        require(imageBytes != null || cleanText != null) {
            "Ambil/pilih foto barang atau ketik kata pencarian terlebih dahulu."
        }

        val vision = imageBytes?.let { analyzeImage(it) }
        val queryParts = mutableListOf<String>()
        if (vision != null && vision.itemName.isNotBlank()) {
            queryParts += "Mencari barang: ${vision.itemName}"
        }
        if (cleanText != null) {
            queryParts += if (queryParts.isEmpty()) "Mencari barang: $cleanText" else "Detail tambahan: $cleanText"
        }
        if (vision?.category != null) {
            queryParts += "Kategori: ${vision.category}"
        }
        if (vision != null && vision.tags.isNotBlank()) {
            queryParts += "Kata kunci: ${vision.tags}"
        }
        if (vision != null && vision.visualDetails.isNotBlank()) {
            queryParts += "Visual: ${vision.visualDetails}"
        }

        val vector = embedTextWithTask(
            text = queryParts.joinToString(". "),
            taskType = "RETRIEVAL_QUERY"
        )

        return SearchVectorQuery(
            vector = vector,
            detectedItemName = vision?.itemName?.takeIf { it.isNotBlank() },
            detectedCategory = vision?.category
        )
    }

    /**
     * Membuat representasi untuk Smart Wishlist (foto referensi dan/atau judul + catatan).
     */
    suspend fun embedWishlist(
        imageBytes: ByteArray?,
        title: String,
        category: String?,
        notes: String?
    ): List<Float> {
        val vision = imageBytes?.let { runCatching { analyzeImage(it) }.getOrNull() }
        val parts = mutableListOf<String>()
        if (vision != null && vision.itemName.isNotBlank()) {
            parts += "Mencari barang: ${vision.itemName}"
        }
        if (title.isNotBlank()) {
            parts += if (parts.isEmpty()) "Mencari barang: ${title.trim()}" else "Nama barang: ${title.trim()}"
        }
        val effectiveCat = category?.takeIf { it.isNotBlank() } ?: vision?.category
        if (!effectiveCat.isNullOrBlank()) {
            parts += "Kategori: $effectiveCat"
        }
        if (vision != null && vision.tags.isNotBlank()) {
            parts += "Kata kunci: ${vision.tags}"
        }
        if (vision != null && vision.visualDetails.isNotBlank()) {
            parts += "Visual: ${vision.visualDetails}"
        }
        if (!notes.isNullOrBlank()) {
            parts += "Catatan: ${notes.trim()}"
        }
        return embedTextWithTask(
            text = parts.joinToString(". "),
            taskType = "RETRIEVAL_QUERY"
        )
    }

    private suspend fun embedTextWithTask(
        text: String,
        taskType: String
    ): List<Float> = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        require(text.isNotBlank()) { "Teks pencarian tidak boleh kosong." }

        var lastError: Exception? = null
        for (model in embeddingModels) {
            val payload = buildJsonObject {
                put("model", "models/$model")
                put("content", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", text) })
                    })
                })
                put("taskType", taskType)
                put("outputDimensionality", EMBEDDING_DIMENSION)
            }.toString()

            val response = httpClient.post(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:embedContent"
            ) {
                header("x-goog-api-key", apiKey)
                contentType(ContentType.Application.Json)
                setBody(payload)
            }

            val bodyText = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound) {
                lastError = IllegalStateException("Model $model tidak ditemukan.")
                continue
            }

            if (response.status.value !in 200..299) {
                throw IllegalStateException(mapApiError(response.status.value, bodyText))
            }

            val values = parseEmbeddingValues(bodyText)
            if (values.size != EMBEDDING_DIMENSION) {
                throw IllegalStateException("Format hasil analisis AI tidak sesuai.")
            }
            return@withContext normalizeL2(values)
        }

        throw lastError ?: IllegalStateException("Gagal terhubung ke layanan AI.")
    }

    /** Mengunduh byte foto dari URL publik (untuk pembaruan data barang lama). */
    suspend fun downloadImageBytes(photoUrl: String): ByteArray = withContext(Dispatchers.IO) {
        val response = httpClient.get(photoUrl)
        if (response.status.value !in 200..299) {
            throw IllegalStateException("Gagal mengunduh foto (${response.status.value})")
        }
        response.bodyAsBytes()
    }

    /**
     * Format daftar float menjadi literal vector PostgreSQL menggunakan Locale.US (titik desimal).
     */
    fun toPgVectorString(embedding: List<Float>): String {
        val sb = StringBuilder(embedding.size * 10 + 2)
        sb.append('[')
        embedding.forEachIndexed { index, value ->
            if (index > 0) sb.append(',')
            sb.append(String.format(Locale.US, "%.6f", value))
        }
        sb.append(']')
        return sb.toString()
    }

    private fun requireApiKey(): String {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        require(apiKey.isNotBlank()) {
            "Layanan pencarian pintar belum dikonfigurasi. Hubungi pengembang untuk mengatur API key."
        }
        return apiKey
    }

    private fun normalizeL2(values: List<Float>): List<Float> {
        var sumSq = 0.0
        for (v in values) sumSq += v.toDouble() * v.toDouble()
        val norm = sqrt(sumSq)
        if (norm <= 1e-12) return values
        return values.map { (it / norm).toFloat() }
    }

    private fun parseVisionAnalysis(bodyText: String): VisionAnalysis {
        val root = json.parseToJsonElement(bodyText).jsonObject
        val rawText = root["candidates"]?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.content
            ?.trim()
            ?: throw IllegalStateException("Foto tidak dapat dikenali. Coba ambil foto lebih jelas.")

        val cleanedJson = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val parsed = json.parseToJsonElement(cleanedJson).jsonObject
        val itemName = parsed["item"]?.jsonPrimitive?.content?.trim().orEmpty()
        val rawCategory = parsed["category"]?.jsonPrimitive?.content?.trim().orEmpty()
        val validCategory = Item.CATEGORIES.firstOrNull { it.equals(rawCategory, ignoreCase = true) }
        val tags = parsed["tags"]?.jsonPrimitive?.content?.trim().orEmpty()
        val visual = parsed["visual"]?.jsonPrimitive?.content?.trim().orEmpty()
        val suggestedTitle = parsed["title"]?.jsonPrimitive?.content?.trim().orEmpty()
        val suggestedDesc = parsed["description"]?.jsonPrimitive?.content?.trim().orEmpty()
        val conditionHint = parsed["condition"]?.jsonPrimitive?.content?.trim().orEmpty()

        return VisionAnalysis(
            itemName = itemName,
            category = validCategory,
            tags = tags,
            visualDetails = visual,
            suggestedTitle = suggestedTitle,
            suggestedDescription = suggestedDesc,
            conditionHint = conditionHint
        )
    }

    private fun parseEmbeddingValues(bodyText: String): List<Float> {
        val root = json.parseToJsonElement(bodyText).jsonObject
        val embeddingObj = root["embedding"]?.jsonObject
            ?: throw IllegalStateException("Respons layanan AI tidak lengkap.")
        val valuesArr = embeddingObj["values"]?.jsonArray
            ?: throw IllegalStateException("Respons layanan AI tidak valid.")
        return valuesArr.map { elem ->
            elem.jsonPrimitive.doubleOrNull?.toFloat()
                ?: throw IllegalStateException("Nilai hasil analisis tidak valid.")
        }
    }

    private fun mapApiError(statusCode: Int, bodyText: String): String {
        val apiMessage = runCatching {
            val root = json.parseToJsonElement(bodyText).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull() ?: "Permintaan gagal"

        return when (statusCode) {
            401, 403 -> "Kunci layanan AI tidak valid. Periksa kembali konfigurasi."
            429 -> "Layanan AI sedang sibuk. Coba lagi beberapa detik lagi."
            else -> "Gagal memproses pencarian AI: $apiMessage"
        }
    }
}
