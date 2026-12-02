import PhotosUI
import SwiftUI

struct DonateView: View {
    @ObservedObject private var locationManager = LocationManager.shared

    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var selectedImage: UIImage?
    @State private var showCamera = false

    @State private var title = ""
    @State private var description = ""
    @State private var category = Item.categories[0]
    @State private var whatsapp = ""
    @State private var place: LocationPlace?

    @State private var isLocating = false
    @State private var isSubmitting = false
    @State private var submitStage = ""
    @State private var toastMessage: String?

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Donasikan Barang")
                        .font(AppFont.display(26))
                        .foregroundStyle(AppColors.ink)
                        .padding(.top, 8)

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
                                Image(uiImage: selectedImage)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 210)
                                    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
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
                            .buttonStyle(.plain)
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

                    // Description
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Deskripsi & kondisi barang")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)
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
                    .disabled(!canSubmit || isSubmitting)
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
            }
        }
        .onChange(of: selectedPhotoItem) { _, newItem in
            Task {
                if let data = try? await newItem?.loadTransferable(type: Data.self),
                   let img = UIImage(data: data) {
                    selectedImage = img
                }
            }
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
                    description: description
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

            if matchedCount > 0 {
                showToast("Donasi dipublikasikan! Cocok dengan \(matchedCount) wishlist pengguna.")
            } else {
                showToast("Donasi berhasil dipublikasikan!")
            }
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal mengunggah donasi."))
        }
    }

    private func showToast(_ msg: String) {
        withAnimation { toastMessage = msg }
        Task {
            try? await Task.sleep(nanoseconds: 3_500_000_000)
            withAnimation { toastMessage = nil }
        }
    }
}
