import Foundation

struct VisionAnalysis: Sendable {
    let itemName: String
    let category: String?
    let tags: String
    let visualDetails: String
    let suggestedTitle: String
    let suggestedDescription: String
    let conditionHint: String

    var bestTitle: String {
        let raw = suggestedTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        let base = raw.isEmpty ? itemName.trimmingCharacters(in: .whitespacesAndNewlines) : raw
        guard let first = base.first else { return "" }
        return String(first).uppercased() + base.dropFirst()
    }

    var bestDescription: String {
        let rawDesc = suggestedDescription.trimmingCharacters(in: .whitespacesAndNewlines)
        let desc = rawDesc.isEmpty ? visualDetails.trimmingCharacters(in: .whitespacesAndNewlines) : rawDesc
        let cond = conditionHint.trimmingCharacters(in: .whitespacesAndNewlines)
        if !desc.isEmpty && !cond.isEmpty && !desc.localizedCaseInsensitiveContains(cond) {
            return "\(desc)\nPerkiraan kondisi: \(cond)"
        }
        if !desc.isEmpty { return desc }
        if !cond.isEmpty { return "Perkiraan kondisi: \(cond)" }
        return ""
    }
}

struct SearchVectorQuery: Sendable {
    let vector: [Float]
    let detectedItemName: String?
    let detectedCategory: String?
}

enum GeminiError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self { case .message(let m): return m }
    }
}

/// 2-stage AI pipeline identik dengan Android:
/// 1) Vision Recognition (gemini-2.5-flash -> fallback gemini-flash-latest)
/// 2) Semantic Retrieval Embedding (gemini-embedding-001 -> fallback gemini-embedding-2, 768-dim, L2-normalized)
enum GeminiEmbeddingService {
    static let embeddingDimension = 768
    private static let visionModels = ["gemini-2.5-flash", "gemini-flash-latest"]
    private static let embeddingModels = ["gemini-embedding-001", "gemini-embedding-2"]

    static var isConfigured: Bool { !AppConfig.geminiApiKey.isEmpty }

    static func analyzeImage(_ imageData: Data, mimeType: String = "image/jpeg") async throws -> VisionAnalysis {
        let apiKey = try requireApiKey()
        let b64 = imageData.base64EncodedString()
        let prompt = """
        Analisis foto barang ini untuk aplikasi berbagi barang bekas di Indonesia.
        Balas HANYA JSON valid tanpa markdown dengan format persis:
        {"item":"nama jenis barang utama singkat bahasa Indonesia (contoh: kursi kayu, jaket denim, sepatu sneakers, headphone, buku, lampu meja, tas ransel, meja lipat)","title":"judul donasi singkat & jelas bahasa Indonesia maksimal 50 karakter (contoh: Jaket Denim Biru Lengan Panjang)","category":"pilih SATU saja dari: Pakaian, Elektronik, Buku, Perabot, Lainnya","condition":"taksiran kondisi singkat & jujur dari tampilan foto (contoh: Terlihat terawat dan layak pakai, atau Ada sedikit tanda pemakaian wajar)","description":"deskripsi informatif 1-2 kalimat bahasa Indonesia mencakup bentuk, warna, bahan, dan kegunaan barang untuk calon penerima","tags":"5 kata kunci bahasa Indonesia relevan dipisah koma","visual":"deskripsi singkat bentuk, warna, dan bahan"}
        """

        let payload: [String: Any] = [
            "contents": [[
                "parts": [
                    ["text": prompt],
                    ["inlineData": ["mimeType": mimeType, "data": b64]]
                ]
            ]],
            "generationConfig": [
                "responseMimeType": "application/json",
                "temperature": 0.1
            ]
        ]

        var lastError: Error?
        for model in visionModels {
            let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent")!
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.timeoutInterval = 45
            req.setValue(apiKey, forHTTPHeaderField: "x-goog-api-key")
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: payload)

            let (data, response) = try await URLSession.shared.data(for: req)
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            if status == 404 {
                lastError = GeminiError.message("Model \(model) tidak tersedia.")
                continue
            }
            guard (200...299).contains(status) else {
                throw GeminiError.message(mapApiError(status: status, data: data))
            }
            return try parseVisionAnalysis(data: data)
        }
        throw lastError ?? GeminiError.message("Gagal mengenali foto barang.")
    }

    static func embedDonationItem(
        imageData: Data?,
        title: String,
        category: String,
        description: String?,
        precomputedVision: VisionAnalysis? = nil
    ) async throws -> [Float] {
        var vision: VisionAnalysis? = precomputedVision
        if vision == nil, let imageData {
            vision = try? await analyzeImage(imageData)
        }
        var parts: [String] = []
        if let v = vision, !v.itemName.isEmpty { parts.append("Barang: \(v.itemName)") }
        let cleanTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanTitle.isEmpty { parts.append("Judul: \(cleanTitle)") }
        let finalCategory = category.isEmpty ? (vision?.category ?? "") : category
        if !finalCategory.isEmpty { parts.append("Kategori: \(finalCategory)") }
        if let v = vision, !v.tags.isEmpty { parts.append("Kata kunci: \(v.tags)") }
        if let v = vision, !v.visualDetails.isEmpty { parts.append("Visual: \(v.visualDetails)") }
        let cleanDesc = (description ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanDesc.isEmpty { parts.append("Catatan: \(cleanDesc)") }

        return try await embedText(parts.joined(separator: ". "), taskType: "RETRIEVAL_DOCUMENT")
    }

    static func buildSearchQuery(imageData: Data? = nil, text: String? = nil) async throws -> SearchVectorQuery {
        let cleanText = text?.trimmingCharacters(in: .whitespacesAndNewlines)
        let nonEmptyText = (cleanText?.isEmpty == false) ? cleanText : nil
        guard imageData != nil || nonEmptyText != nil else {
            throw GeminiError.message("Ambil/pilih foto barang atau ketik kata pencarian terlebih dahulu.")
        }

        var vision: VisionAnalysis?
        if let imageData {
            vision = try await analyzeImage(imageData)
        }

        var parts: [String] = []
        if let v = vision, !v.itemName.isEmpty { parts.append("Mencari barang: \(v.itemName)") }
        if let t = nonEmptyText {
            parts.append(parts.isEmpty ? "Mencari barang: \(t)" : "Detail tambahan: \(t)")
        }
        if let cat = vision?.category { parts.append("Kategori: \(cat)") }
        if let v = vision, !v.tags.isEmpty { parts.append("Kata kunci: \(v.tags)") }
        if let v = vision, !v.visualDetails.isEmpty { parts.append("Visual: \(v.visualDetails)") }

        let vector = try await embedText(parts.joined(separator: ". "), taskType: "RETRIEVAL_QUERY")
        return SearchVectorQuery(
            vector: vector,
            detectedItemName: vision?.itemName.isEmpty == false ? vision?.itemName : nil,
            detectedCategory: vision?.category
        )
    }

    static func embedWishlist(
        imageData: Data?,
        title: String,
        category: String?,
        notes: String?
    ) async throws -> [Float] {
        var vision: VisionAnalysis?
        if let imageData {
            vision = try? await analyzeImage(imageData)
        }
        var parts: [String] = []
        if let v = vision, !v.itemName.isEmpty { parts.append("Mencari barang: \(v.itemName)") }
        let cleanTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanTitle.isEmpty {
            parts.append(parts.isEmpty ? "Mencari barang: \(cleanTitle)" : "Nama barang: \(cleanTitle)")
        }
        let effCat = (category?.isEmpty == false ? category : nil) ?? vision?.category
        if let effCat, !effCat.isEmpty { parts.append("Kategori: \(effCat)") }
        if let v = vision, !v.tags.isEmpty { parts.append("Kata kunci: \(v.tags)") }
        if let v = vision, !v.visualDetails.isEmpty { parts.append("Visual: \(v.visualDetails)") }
        let cleanNotes = (notes ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanNotes.isEmpty { parts.append("Catatan: \(cleanNotes)") }

        return try await embedText(parts.joined(separator: ". "), taskType: "RETRIEVAL_QUERY")
    }

    static func toPgVectorString(_ embedding: [Float]) -> String {
        let posix = Locale(identifier: "en_US_POSIX")
        let joined = embedding.map { String(format: "%.6f", locale: posix, $0) }.joined(separator: ",")
        return "[\(joined)]"
    }

    // MARK: - Private Helpers

    private static func embedText(_ text: String, taskType: String) async throws -> [Float] {
        let apiKey = try requireApiKey()
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw GeminiError.message("Teks pencarian tidak boleh kosong.")
        }

        var lastError: Error?
        for model in embeddingModels {
            let payload: [String: Any] = [
                "model": "models/\(model)",
                "content": ["parts": [["text": text]]],
                "taskType": taskType,
                "outputDimensionality": embeddingDimension
            ]
            let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(model):embedContent")!
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.timeoutInterval = 45
            req.setValue(apiKey, forHTTPHeaderField: "x-goog-api-key")
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: payload)

            let (data, response) = try await URLSession.shared.data(for: req)
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            if status == 404 {
                lastError = GeminiError.message("Model \(model) tidak ditemukan.")
                continue
            }
            guard (200...299).contains(status) else {
                throw GeminiError.message(mapApiError(status: status, data: data))
            }

            let root = try JSONSerialization.jsonObject(with: data) as? [String: Any]
            let emb = root?["embedding"] as? [String: Any]
            let rawValues = emb?["values"] as? [NSNumber] ?? []
            guard rawValues.count == embeddingDimension else {
                throw GeminiError.message("Format hasil analisis AI tidak sesuai.")
            }
            let floats = rawValues.map { $0.floatValue }
            return normalizeL2(floats)
        }
        throw lastError ?? GeminiError.message("Gagal terhubung ke layanan AI.")
    }

    private static func requireApiKey() throws -> String {
        let key = AppConfig.geminiApiKey
        guard !key.isEmpty else {
            throw GeminiError.message("Layanan pencarian pintar belum dikonfigurasi.")
        }
        return key
    }

    private static func normalizeL2(_ values: [Float]) -> [Float] {
        let sumSq = values.reduce(0.0) { $0 + Double($1) * Double($1) }
        let norm = sqrt(sumSq)
        guard norm > 1e-12 else { return values }
        return values.map { Float(Double($0) / norm) }
    }

    private static func parseVisionAnalysis(data: Data) throws -> VisionAnalysis {
        let root = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        let candidates = root?["candidates"] as? [[String: Any]]
        let content = candidates?.first?["content"] as? [String: Any]
        let parts = content?["parts"] as? [[String: Any]]
        guard var rawText = parts?.first?["text"] as? String else {
            throw GeminiError.message("Foto tidak dapat dikenali. Coba ambil foto lebih jelas.")
        }
        rawText = rawText
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "```json", with: "")
            .replacingOccurrences(of: "```", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)

        guard let innerData = rawText.data(using: .utf8),
              let parsed = try JSONSerialization.jsonObject(with: innerData) as? [String: Any] else {
            throw GeminiError.message("Foto tidak dapat dikenali. Coba ambil foto lebih jelas.")
        }

        let itemName = (parsed["item"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let rawCat = (parsed["category"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let validCat = Item.categories.first { $0.caseInsensitiveCompare(rawCat) == .orderedSame }
        let tags = (parsed["tags"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let visual = (parsed["visual"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let suggestedTitle = (parsed["title"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let suggestedDesc = (parsed["description"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let conditionHint = (parsed["condition"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return VisionAnalysis(
            itemName: itemName,
            category: validCat,
            tags: tags,
            visualDetails: visual,
            suggestedTitle: suggestedTitle,
            suggestedDescription: suggestedDesc,
            conditionHint: conditionHint
        )
    }

    private static func mapApiError(status: Int, data: Data) -> String {
        let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        let err = root?["error"] as? [String: Any]
        let msg = err?["message"] as? String ?? "Permintaan gagal"
        switch status {
        case 401, 403: return "Kunci layanan AI tidak valid. Periksa konfigurasi."
        case 429: return "Layanan AI sedang sibuk. Coba beberapa detik lagi."
        default: return "Gagal memproses pencarian AI: \(msg)"
        }
    }
}
