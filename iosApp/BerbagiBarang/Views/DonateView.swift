import PhotosUI
import SwiftUI

struct DonateView: View {
    @ObservedObject private var locationManager = LocationManager.shared
    @StateObject private var lightMonitor = LightMonitorService()

    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var selectedImage: UIImage?
    @State private var photoBrightness: PhotoBrightnessReport?
    @State private var showCamera = false

    @State private var title = ""
    @State private var description = ""
    @State private var category = Item.categories[0]
    @State private var whatsapp = ""
    @State private var place: LocationPlace?

    @State private var isLocating = false
    @State private var isSubmitting = false
    @State private var submitStage = ""
    @State private var isAutoFilling = false
    @State private var aiVisionResult: VisionAnalysis?
    @State private var showAiBanner = false
    @State private var showLidarScanner = false
    @State private var measuredDimensions: LidarMeasurementResult?
    @State private var toastMessage: String?

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    HStack {
                        Text("Donasikan Barang")
                            .font(AppFont.display(26))
                            .foregroundStyle(AppColors.ink)
                        Spacer()
                        Button {
                            if lightMonitor.level == .needsPermission {
                                Task { await lightMonitor.requestPermissionAndStart() }
                            }
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: lightMonitor.isLowAmbientLight ? "moon.fill" : "sun.max.fill")
                                    .font(.system(size: 11, weight: .semibold))
                                Text(lightMonitor.statusLabel)
                                    .font(AppFont.labelBold(11))
                            }
                            .foregroundStyle(lightMonitor.isLowAmbientLight ? AppColors.pendingFg : AppColors.availableFg)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(
                                lightMonitor.isLowAmbientLight ? AppColors.pendingBg : AppColors.availableBg,
                                in: Capsule()
                            )
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.top, 8)

                    if lightMonitor.isLowAmbientLight {
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: "moon.fill")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(AppColors.pendingFg)
                                .padding(.top, 2)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Pencahayaan Sekitar Redup (\(lightMonitor.luxRounded ?? 0) lux)")
                                    .font(AppFont.labelBold(13))
                                    .foregroundStyle(AppColors.pendingFg)
                                Text("Nyalakan lampu/flash atau pindah ke area lebih terang saat memotret agar kondisi barang & AI Auto-Fill lebih akurat.")
                                    .font(AppFont.caption(12))
                                    .foregroundStyle(AppColors.pendingFg)
                            }
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(AppColors.pendingBg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }

                    // Photo Area
                    VStack(spacing: 12) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 22, style: .continuous)
                                .fill(AppColors.surface)
                                .frame(height: 210)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                                        .stroke(AppColors.hairline, lineWidth: 1)
                                )

                            if let selectedImage {
                                LocalCoverImage(image: selectedImage, height: 210, cornerRadius: 22)
                            } else {
                                VStack(spacing: 8) {
                                    Image(systemName: "camera.viewfinder")
                                        .font(.system(size: 36))
                                        .foregroundStyle(AppColors.mutedInk)
                                    Text("Ambil atau pilih foto barang")
                                        .font(AppFont.caption(13))
                                        .foregroundStyle(AppColors.mutedInk)
                                }
                            }
                        }

                        HStack(spacing: 10) {
                            Button {
                                lightMonitor.stop()
                                showCamera = true
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: "camera")
                                    Text(selectedImage == nil ? "Kamera" : "Foto Ulang")
                                }
                                .font(AppFont.labelBold(14))
                                .foregroundStyle(AppColors.ink)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.outline, lineWidth: 1))
                            }
                            .disabled(isSubmitting || isAutoFilling)
                            .buttonStyle(.plain)

                            PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                                HStack(spacing: 6) {
                                    Image(systemName: "photo.on.rectangle")
                                    Text("Galeri")
                                }
                                .font(AppFont.labelBold(14))
                                .foregroundStyle(AppColors.ink)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.outline, lineWidth: 1))
                            }
                            .disabled(isSubmitting || isAutoFilling)
                            .buttonStyle(.plain)
                        }

                        // Auto-warning foto terlalu gelap / agak redup
                        if selectedImage != nil, let report = photoBrightness, report.shouldWarn {
                            let isTooDark = report.level == .tooDark
                            let fg = isTooDark ? AppColors.alertRed : AppColors.pendingFg
                            let bg = isTooDark ? AppColors.alertRed.opacity(0.12) : AppColors.pendingBg

                            HStack(alignment: .center, spacing: 10) {
                                Image(systemName: "exclamationmark.triangle.fill")
                                    .font(.system(size: 17, weight: .semibold))
                                    .foregroundStyle(fg)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(report.warningTitle)
                                        .font(AppFont.labelBold(13))
                                        .foregroundStyle(fg)
                                    Text(report.warningMessage)
                                        .font(AppFont.caption(12))
                                        .foregroundStyle(fg)
                                }

                                Spacer(minLength: 4)

                                Button {
                                    lightMonitor.stop()
                                    showCamera = true
                                } label: {
                                    Text("Foto Ulang")
                                        .font(AppFont.labelBold(12))
                                        .foregroundStyle(fg)
                                }
                                .disabled(isSubmitting || isAutoFilling)
                                .buttonStyle(.plain)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(bg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                        }

                        // Tombol AI Auto-Fill muncul begitu foto dipilih/dipotret
                        if selectedImage != nil {
                            Button {
                                Task { await autoFillWithAi() }
                            } label: {
                                HStack(spacing: 8) {
                                    if isAutoFilling {
                                        ProgressView().tint(.white)
                                        Text("AI sedang mengenali barang...")
                                    } else {
                                        Image(systemName: "sparkles")
                                        Text(aiVisionResult == nil ? "Isi Otomatis dengan AI" : "Analisis Ulang dengan AI")
                                    }
                                }
                                .font(AppFont.titleBold(14))
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .background(AppColors.brandGreen, in: Capsule())
                            }
                            .disabled(isAutoFilling || isSubmitting)
                            .buttonStyle(.plain)

                            if showAiBanner, let vision = aiVisionResult {
                                HStack(alignment: .top, spacing: 10) {
                                    Image(systemName: "sparkles")
                                        .font(.system(size: 15, weight: .semibold))
                                        .foregroundStyle(AppColors.availableFg)
                                        .padding(.top, 2)

                                    VStack(alignment: .leading, spacing: 4) {
                                        let headerTitle = vision.bestTitle.isEmpty ? "Barang Donasi" : vision.bestTitle
                                        let catSuffix = vision.category.map { " · \($0)" } ?? ""
                                        Text("Terdeteksi AI: \(headerTitle)\(catSuffix)")
                                            .font(AppFont.labelBold(13))
                                            .foregroundStyle(AppColors.availableFg)

                                        if !vision.conditionHint.isEmpty {
                                            Text("Saran kondisi: \(vision.conditionHint)")
                                                .font(AppFont.caption(12))
                                                .foregroundStyle(AppColors.availableFg)
                                        }

                                        Text("Judul, kategori, dan deskripsi sudah diisi otomatis. Anda bisa langsung mengoreksi sebelum mengunggah.")
                                            .font(AppFont.caption(11))
                                            .foregroundStyle(AppColors.availableFg.opacity(0.85))
                                    }

                                    Spacer(minLength: 4)

                                    Button {
                                        withAnimation { showAiBanner = false }
                                    } label: {
                                        Image(systemName: "xmark")
                                            .font(.system(size: 12, weight: .bold))
                                            .foregroundStyle(AppColors.availableFg)
                                            .padding(4)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColors.availableBg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .transition(.opacity.combined(with: .move(edge: .top)))
                            }
                        }
                    }

                    // Title Input
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Nama barang")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)
                        TextField("Contoh: Jaket Denim Ukuran L", text: $title)
                            .font(AppFont.body(15))
                            .foregroundStyle(AppColors.ink)
                            .padding(.horizontal, 14)
                            .frame(height: 48)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
                    }

                    // Category Pills
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Kategori")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Item.categories, id: \.self) { cat in
                                    let selected = category == cat
                                    Button {
                                        category = cat
                                    } label: {
                                        Text(cat)
                                            .font(selected ? AppFont.labelBold(13) : AppFont.caption(13))
                                            .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                            .padding(.horizontal, 15)
                                            .padding(.vertical, 9)
                                            .background(selected ? AppColors.primaryButton : AppColors.surface, in: Capsule())
                                            .overlay(
                                                Capsule().stroke(selected ? Color.clear : AppColors.hairline, lineWidth: 1)
                                            )
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }

                    // Description + LiDAR Dimension Scanner
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text("Deskripsi & kondisi barang")
                                .font(AppFont.label(13))
                                .foregroundStyle(AppColors.mutedInk)
                            Spacer()
                            Button {
                                lightMonitor.stop()
                                showLidarScanner = true
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: "ruler")
                                        .font(.system(size: 12, weight: .semibold))
                                    Text(LidarCapability.hasHardwareLidar ? "Ukur LiDAR" : "Ukur AR")
                                        .font(AppFont.labelBold(12))
                                }
                                .foregroundStyle(AppColors.availableFg)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(AppColors.availableBg, in: Capsule())
                            }
                            .disabled(isSubmitting)
                            .buttonStyle(.plain)
                        }

                        if let dims = measuredDimensions, dims.hasAnyValue {
                            HStack(spacing: 8) {
                                Image(systemName: "cube.transparent")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(AppColors.availableFg)
                                Text(dims.descriptionLine)
                                    .font(AppFont.labelBold(12))
                                    .foregroundStyle(AppColors.availableFg)
                                Spacer()
                                Button {
                                    measuredDimensions = nil
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 11, weight: .bold))
                                        .foregroundStyle(AppColors.availableFg)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 9)
                            .background(AppColors.availableBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }

                        TextField("Ceritakan kondisi, ukuran, atau cara pengambilan...", text: $description, axis: .vertical)
                            .font(AppFont.body(15))
                            .foregroundStyle(AppColors.ink)
                            .lineLimit(3...6)
                            .padding(14)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
                    }

                    // Optional WhatsApp
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Nomor WhatsApp (opsional)")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)
                        TextField("0812xxxxxxxx", text: $whatsapp)
                            .font(AppFont.body(15))
                            .foregroundStyle(AppColors.ink)
                            .keyboardType(.phonePad)
                            .padding(.horizontal, 14)
                            .frame(height: 48)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
                    }

                    // Location Picker
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Lokasi pengambilan")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)

                        if let place {
                            HStack(spacing: 8) {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(AppColors.availableFg)
                                Text(place.label.isEmpty ? String(format: "%.4f, %.4f", place.lat, place.lng) : place.label)
                                    .font(AppFont.labelBold(13))
                                    .foregroundStyle(AppColors.ink)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(AppColors.availableBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }

                        Button {
                            Task { await captureLocation() }
                        } label: {
                            HStack(spacing: 8) {
                                if isLocating {
                                    ProgressView().scaleEffect(0.8)
                                } else {
                                    Image(systemName: "location.fill")
                                }
                                Text(place == nil ? "Ambil Lokasi GPS Saat Ini" : "Perbarui Lokasi GPS")
                            }
                            .font(AppFont.labelBold(14))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.outline, lineWidth: 1))
                        }
                        .disabled(isLocating)
                        .buttonStyle(.plain)
                    }

                    // Submit Button
                    Button {
                        Task { await submitDonation() }
                    } label: {
                        HStack(spacing: 10) {
                            if isSubmitting {
                                ProgressView().tint(AppColors.onPrimaryButton)
                                Text(submitStage.isEmpty ? "Mempublikasikan..." : submitStage)
                            } else {
                                Text("Publikasikan Donasi")
                            }
                        }
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(AppColors.onPrimaryButton)
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(
                            canSubmit ? AppColors.primaryButton : AppColors.mutedInk.opacity(0.4),
                            in: Capsule()
                        )
                    }
                    .disabled(!canSubmit || isSubmitting || isAutoFilling)
                    .padding(.top, 4)
                    .padding(.bottom, 110)
                }
                .padding(.horizontal, 20)
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 96)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(isPresented: $showCamera) {
            CameraPickerView { image in
                selectedImage = image
                aiVisionResult = nil
                showAiBanner = false
                photoBrightness = LightMonitorService.analyzePhoto(image)
            }
        }
        .fullScreenCover(isPresented: $showLidarScanner) {
            LidarMeasureView { result in
                measuredDimensions = result
                appendMeasurementToDescription(result.descriptionLine)
                showToast("Dimensi berhasil ditambahkan: \(result.formattedDimensions)")
            }
        }
        .onChange(of: selectedPhotoItem) { _, newItem in
            Task {
                if let data = try? await newItem?.loadTransferable(type: Data.self),
                   let img = UIImage(data: data) {
                    selectedImage = img
                    aiVisionResult = nil
                    showAiBanner = false
                    photoBrightness = LightMonitorService.analyzePhoto(img)
                }
            }
        }
        .onChange(of: showCamera) { _, isOpen in
            if isOpen {
                lightMonitor.stop()
            } else if !showLidarScanner {
                lightMonitor.startIfAuthorized()
            }
        }
        .onChange(of: showLidarScanner) { _, isOpen in
            if isOpen {
                lightMonitor.stop()
            } else if !showCamera {
                lightMonitor.startIfAuthorized()
            }
        }
        .onAppear {
            if !showCamera && !showLidarScanner {
                lightMonitor.startIfAuthorized()
            }
        }
        .onDisappear {
            lightMonitor.stop()
        }
    }

    private var canSubmit: Bool {
        selectedImage != nil && !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && place != nil
    }

    private func captureLocation() async {
        isLocating = true
        defer { isLocating = false }
        if let fetched = await locationManager.fetchCurrentPlace() {
            place = fetched
        } else {
            showToast("Izin lokasi belum aktif atau GPS belum tersedia.")
        }
    }

    private func autoFillWithAi() async {
        guard let selectedImage else {
            showToast("Ambil atau pilih foto barang terlebih dahulu.")
            return
        }
        guard GeminiEmbeddingService.isConfigured else {
            showToast("Layanan AI belum dikonfigurasi. Periksa GEMINI_API_KEY.")
            return
        }
        guard let aiBytes = ImageProcessor.compress(selectedImage, maxSide: 768, quality: 0.75) else {
            showToast("Gagal memproses foto.")
            return
        }

        isAutoFilling = true
        defer { isAutoFilling = false }

        do {
            let vision = try await GeminiEmbeddingService.analyzeImage(aiBytes)
            aiVisionResult = vision

            if !vision.bestTitle.isEmpty {
                title = vision.bestTitle
            }
            if let detectedCat = vision.category,
               let matched = Item.categories.first(where: { $0.caseInsensitiveCompare(detectedCat) == .orderedSame }) {
                category = matched
            }
            if !vision.bestDescription.isEmpty {
                description = vision.bestDescription
            }
            withAnimation { showAiBanner = true }
            showToast("Form berhasil diisi otomatis oleh AI. Silakan koreksi bila perlu.")
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal menganalisis foto dengan AI."))
        }
    }

    private func submitDonation() async {
        guard let selectedImage, let place else { return }
        guard let photoData = ImageProcessor.compress(selectedImage, maxSide: 1024, quality: 0.78) else {
            showToast("Gagal memproses foto.")
            return
        }

        isSubmitting = true
        defer {
            isSubmitting = false
            submitStage = ""
        }

        do {
            var vectorLiteral: String? = nil
            if GeminiEmbeddingService.isConfigured {
                submitStage = "Menganalisis foto barang..."
                let aiBytes = ImageProcessor.compress(selectedImage, maxSide: 768, quality: 0.75) ?? photoData
                if let vec = try? await GeminiEmbeddingService.embedDonationItem(
                    imageData: aiBytes,
                    title: title,
                    category: category,
                    description: description,
                    precomputedVision: aiVisionResult
                ) {
                    vectorLiteral = GeminiEmbeddingService.toPgVectorString(vec)
                }
            }

            submitStage = "Mengunggah donasi..."
            let created = try await ItemRepository.createDonationItem(
                title: title,
                description: description,
                category: category,
                photoData: photoData,
                place: place,
                whatsapp: whatsapp,
                embedding: vectorLiteral
            )

            let matchedCount = await VisualSearchRepository.countMatchingWishlistsForItem(created.id)
            title = ""
            description = ""
            whatsapp = ""
            self.selectedImage = nil
            self.selectedPhotoItem = nil
            self.photoBrightness = nil
            self.aiVisionResult = nil
            self.showAiBanner = false
            self.measuredDimensions = nil

            if matchedCount > 0 {
                showToast("Donasi dipublikasikan! Cocok dengan \(matchedCount) wishlist pengguna.")
            } else {
                showToast("Donasi berhasil dipublikasikan!")
            }
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal mengunggah donasi."))
        }
    }

    private func appendMeasurementToDescription(_ line: String) {
        guard !line.isEmpty else { return }
        let cleaned = description
            .split(separator: "\n", omittingEmptySubsequences: false)
            .filter { !$0.hasPrefix("Perkiraan dimensi (") }
            .joined(separator: "\n")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        description = cleaned.isEmpty ? line : "\(cleaned)\n\(line)"
    }

    private func showToast(_ msg: String) {
        withAnimation { toastMessage = msg }
        Task {
            try? await Task.sleep(nanoseconds: 3_500_000_000)
            withAnimation { toastMessage = nil }
        }
    }
}
