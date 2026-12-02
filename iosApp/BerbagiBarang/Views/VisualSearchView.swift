import PhotosUI
import SwiftUI

struct VisualSearchView: View {
    let onItemClick: (String) -> Void

    @ObservedObject private var locationManager = LocationManager.shared

    @State private var selectedTab = 0 // 0 = Cari Foto, 1 = Wishlist

    // Visual Search State
    @State private var queryPhotoItem: PhotosPickerItem?
    @State private var queryImage: UIImage?
    @State private var showSearchCamera = false
    @State private var queryText = ""
    @State private var selectedCategory = "Semua"
    @State private var onlyAvailable = true
    @State private var matchThreshold = 0.72
    @State private var isSearching = false
    @State private var searchStage = ""
    @State private var hasSearched = false
    @State private var detectedLabel: String?
    @State private var searchResults: [SimilarItem] = []
    @State private var searchError: String?

    // Smart Wishlist State
    @State private var wishlists: [Wishlist] = []
    @State private var wishlistMatches: [WishlistMatch] = []
    @State private var isLoadingWishlists = false
    @State private var showAddWishlistSheet = false
    @State private var wishlistToDelete: Wishlist?
    @State private var toastMessage: String?

    private let filterCategories = ["Semua", "Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya"]
    private let strictnessOptions: [(label: String, threshold: Double)] = [
        ("Ketat", 0.76),
        ("Seimbang", 0.72),
        ("Luas", 0.68)
    ]

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            VStack(spacing: 0) {
                // Segmented Pill Header (Cari Foto / Wishlist)
                HStack(spacing: 4) {
                    tabPill(title: "Cari Foto", icon: "photo.badge.magnifyingglass", index: 0, badge: 0)
                    tabPill(title: "Wishlist", icon: "heart.fill", index: 1, badge: wishlistMatches.count)
                }
                .padding(4)
                .background(AppColors.surface, in: Capsule())
                .overlay(Capsule().stroke(AppColors.hairline, lineWidth: 1))
                .padding(.horizontal, 20)
                .padding(.top, 10)
                .padding(.bottom, 12)

                if selectedTab == 0 {
                    visualSearchBody
                } else {
                    smartWishlistBody
                }
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 96)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .sheet(isPresented: $showSearchCamera) {
            CameraPickerView { queryImage = $0 }
        }
        .sheet(isPresented: $showAddWishlistSheet) {
            AddWishlistSheet { createdTitle in
                showToast("Wishlist \"\(createdTitle)\" berhasil disimpan!")
                Task { await loadWishlistsAndMatches() }
            }
        }
        .alert(item: $wishlistToDelete) { wl in
            Alert(
                title: Text("Hapus Wishlist?"),
                message: Text("Wishlist \"\(wl.title)\" akan dihapus."),
                primaryButton: .destructive(Text("Hapus")) {
                    Task {
                        try? await VisualSearchRepository.deleteWishlist(wl.id)
                        await loadWishlistsAndMatches()
                    }
                },
                secondaryButton: .cancel(Text("Batal"))
            )
        }
        .onChange(of: queryPhotoItem) { _, newItem in
            Task {
                if let data = try? await newItem?.loadTransferable(type: Data.self),
                   let img = UIImage(data: data) {
                    queryImage = img
                }
            }
        }
        .task {
            locationManager.requestLocation()
            await loadWishlistsAndMatches()
        }
    }

    private func tabPill(title: String, icon: String, index: Int, badge: Int) -> some View {
        let selected = selectedTab == index
        return Button {
            selectedTab = index
            if index == 1 { Task { await loadWishlistsAndMatches() } }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 14, weight: .semibold))
                Text(title)
                    .font(selected ? AppFont.labelBold(13) : AppFont.bodyMedium(13))
                if badge > 0 {
                    Text("\(badge)")
                        .font(AppFont.labelBold(10))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(AppColors.alertRed, in: Capsule())
                }
            }
            .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.mutedInk)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(selected ? AppColors.primaryButton : Color.clear, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    // MARK: - Tab 1: Visual Search

    private var visualSearchBody: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 14) {
                // Query Photo Preview + Pickers
                VStack(spacing: 12) {
                    if let queryImage {
                        ZStack(alignment: .topTrailing) {
                            Image(uiImage: queryImage)
                                .resizable()
                                .scaledToFill()
                                .frame(maxWidth: .infinity)
                                .frame(height: 190)
                                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                            Button {
                                self.queryImage = nil
                                self.queryPhotoItem = nil
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 13, weight: .bold))
                                    .foregroundStyle(.white)
                                    .frame(width: 30, height: 30)
                                    .background(Color.black.opacity(0.6), in: Circle())
                            }
                            .padding(10)
                        }
                    }

                    HStack(spacing: 10) {
                        Button { showSearchCamera = true } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "camera")
                                Text("Kamera")
                            }
                            .font(AppFont.labelBold(14))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(AppColors.outline, lineWidth: 1))
                        }
                        .buttonStyle(.plain)

                        PhotosPicker(selection: $queryPhotoItem, matching: .images) {
                            HStack(spacing: 6) {
                                Image(systemName: "photo.on.rectangle")
                                Text("Galeri")
                            }
                            .font(AppFont.labelBold(14))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(AppColors.outline, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                    }

                    // Optional Text Prompt
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(AppColors.mutedInk)
                        TextField("Atau ketik barang yang dicari...", text: $queryText)
                            .font(AppFont.body(14))
                            .foregroundStyle(AppColors.ink)
                        if !queryText.isEmpty {
                            Button { queryText = "" } label: {
                                Image(systemName: "xmark.circle.fill").foregroundStyle(AppColors.mutedInk)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 46)
                    .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
                }

                // Category Chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filterCategories, id: \.self) { cat in
                            let selected = selectedCategory == cat
                            Button { selectedCategory = cat } label: {
                                Text(cat)
                                    .font(selected ? AppFont.labelBold(12) : AppFont.caption(12))
                                    .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .background(selected ? AppColors.primaryButton : AppColors.surface, in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                // Strictness + Availability Chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        Button { onlyAvailable.toggle() } label: {
                            HStack(spacing: 4) {
                                if onlyAvailable { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)) }
                                Text("Hanya Tersedia")
                            }
                            .font(onlyAvailable ? AppFont.labelBold(12) : AppFont.caption(12))
                            .foregroundStyle(onlyAvailable ? AppColors.onPrimaryButton : AppColors.ink)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(onlyAvailable ? AppColors.primaryButton : AppColors.surface, in: Capsule())
                        }
                        .buttonStyle(.plain)

                        ForEach(strictnessOptions, id: \.label) { opt in
                            let selected = matchThreshold == opt.threshold
                            Button { matchThreshold = opt.threshold } label: {
                                Text(opt.label)
                                    .font(selected ? AppFont.labelBold(12) : AppFont.caption(12))
                                    .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(selected ? AppColors.primaryButton : AppColors.surface, in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                // Search Button
                Button {
                    Task { await runVisualSearch() }
                } label: {
                    HStack(spacing: 8) {
                        if isSearching {
                            ProgressView().tint(AppColors.onPrimaryButton)
                            Text(searchStage.isEmpty ? "Mencari barang..." : searchStage)
                        } else {
                            Image(systemName: "sparkle.magnifyingglass")
                            Text("Cari Barang Serupa")
                        }
                    }
                    .font(AppFont.titleBold(15))
                    .foregroundStyle(AppColors.onPrimaryButton)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                    .background(
                        (queryImage != nil || !queryText.trimmingCharacters(in: .whitespaces).isEmpty)
                            ? AppColors.primaryButton
                            : AppColors.mutedInk.opacity(0.4),
                        in: Capsule()
                    )
                }
                .disabled(isSearching || (queryImage == nil && queryText.trimmingCharacters(in: .whitespaces).isEmpty))

                if let detectedLabel, !detectedLabel.isEmpty, !isSearching {
                    HStack(spacing: 8) {
                        Image(systemName: "sparkles")
                            .foregroundStyle(AppColors.brandGreen)
                        Text("Terdeteksi: \(detectedLabel)")
                            .font(AppFont.labelBold(13))
                            .foregroundStyle(AppColors.availableFg)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(AppColors.availableBg, in: Capsule())
                }

                if let searchError {
                    FriendlyErrorCardView(title: "Pencarian Gagal", message: searchError) {
                        Task { await runVisualSearch() }
                    }
                } else if hasSearched && !isSearching {
                    if searchResults.isEmpty {
                        VStack(spacing: 10) {
                            Text("Belum ada barang serupa yang cocok.")
                                .font(AppFont.titleBold(15))
                                .foregroundStyle(AppColors.ink)
                            Button {
                                matchThreshold = 0.68
                                Task { await runVisualSearch(overrideThreshold: 0.68) }
                            } label: {
                                Text("Coba Pencarian Lebih Luas")
                                    .font(AppFont.labelBold(13))
                                    .foregroundStyle(AppColors.ink)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 10)
                                    .background(AppColors.surface, in: Capsule())
                                    .overlay(Capsule().stroke(AppColors.outline, lineWidth: 1))
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 28)
                    } else {
                        LazyVStack(spacing: 16) {
                            ForEach(searchResults) { item in
                                similarResultCard(item)
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 110)
        }
    }

    private func similarResultCard(_ item: SimilarItem) -> some View {
        let dist = locationManager.coordinates.map {
            DistanceUtils.calculateDistanceKm(lat1: $0.lat, lng1: $0.lng, lat2: item.latitude, lng2: item.longitude)
        }
        return Button { onItemClick(item.id) } label: {
            VStack(alignment: .leading, spacing: 8) {
                ZStack(alignment: .topLeading) {
                    AsyncImage(url: URL(string: item.photoUrl)) { phase in
                        if case .success(let img) = phase {
                            img.resizable().scaledToFill()
                        } else {
                            AppColors.surface
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 185)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                    HStack {
                        SimilarityBadgeView(percent: item.similarityPercent)
                        Spacer()
                        StatusBadgeView(isAvailable: item.isAvailable, isPending: false, label: item.statusLabel)
                    }
                    .padding(10)
                }

                HStack {
                    Text(item.title)
                        .font(AppFont.titleBold(16))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1)
                    Spacer()
                    if let dist {
                        Text(DistanceUtils.formatDistance(dist))
                            .font(AppFont.caption(12))
                            .foregroundStyle(AppColors.mutedInk)
                    }
                }
                Text("\(item.category) · \(item.areaLabel)")
                    .font(AppFont.caption(13))
                    .foregroundStyle(AppColors.mutedInk)
            }
        }
        .buttonStyle(.plain)
    }

    // MARK: - Tab 2: Smart Wishlist

    private var smartWishlistBody: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 18) {
                Button { showAddWishlistSheet = true } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "plus.circle.fill")
                        Text("Tambah Smart Wishlist")
                    }
                    .font(AppFont.titleBold(15))
                    .foregroundStyle(AppColors.onPrimaryButton)
                    .frame(maxWidth: .infinity)
                    .frame(height: 50)
                    .background(AppColors.primaryButton, in: Capsule())
                }

                if isLoadingWishlists && wishlists.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity)
                        .padding(.top, 40)
                } else {
                    // Matches Section
                    if !wishlistMatches.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Rekomendasi Cocok untukmu")
                                .font(AppFont.headline(19))
                                .foregroundStyle(AppColors.ink)

                            ForEach(wishlistMatches) { match in
                                Button { onItemClick(match.itemId) } label: {
                                    HStack(spacing: 12) {
                                        AsyncImage(url: URL(string: match.photoUrl)) { phase in
                                            if case .success(let img) = phase {
                                                img.resizable().scaledToFill()
                                            } else {
                                                AppColors.surfaceElevated
                                            }
                                        }
                                        .frame(width: 78, height: 78)
                                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                                        VStack(alignment: .leading, spacing: 4) {
                                            HStack {
                                                Text(match.title)
                                                    .font(AppFont.titleBold(15))
                                                    .foregroundStyle(AppColors.ink)
                                                    .lineLimit(1)
                                                Spacer()
                                                SimilarityBadgeView(percent: match.similarityPercent)
                                            }
                                            Text("Cocok dengan: \(match.wishlistTitle)")
                                                .font(AppFont.label(12))
                                                .foregroundStyle(AppColors.brandGreen)
                                                .lineLimit(1)
                                            Text("\(match.category) · \(match.areaLabel)")
                                                .font(AppFont.caption(12))
                                                .foregroundStyle(AppColors.mutedInk)
                                                .lineLimit(1)
                                        }
                                    }
                                    .padding(12)
                                    .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    // My Wishlists Section
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Daftar Wishlist Saya (\(wishlists.count))")
                            .font(AppFont.headline(19))
                            .foregroundStyle(AppColors.ink)

                        if wishlists.isEmpty {
                            Text("Belum ada wishlist. Tambahkan barang yang kamu butuhkan agar otomatis dicocokkan saat ada donasi baru.")
                                .font(AppFont.caption(13))
                                .foregroundStyle(AppColors.mutedInk)
                                .padding(16)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        } else {
                            ForEach(wishlists) { wl in
                                let count = wishlistMatches.filter { $0.wishlistId == wl.id }.count
                                HStack(spacing: 12) {
                                    if let url = wl.photoUrl, !url.isEmpty {
                                        AsyncImage(url: URL(string: url)) { phase in
                                            if case .success(let img) = phase {
                                                img.resizable().scaledToFill()
                                            } else {
                                                AppColors.surfaceElevated
                                            }
                                        }
                                        .frame(width: 54, height: 54)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    }

                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(wl.title)
                                            .font(AppFont.titleBold(15))
                                            .foregroundStyle(AppColors.ink)
                                        if let notes = wl.notes, !notes.isEmpty {
                                            Text(notes)
                                                .font(AppFont.caption(12))
                                                .foregroundStyle(AppColors.mutedInk)
                                                .lineLimit(2)
                                        }
                                        HStack(spacing: 6) {
                                            if let cat = wl.category, !cat.isEmpty {
                                                CategoryBadgeView(category: cat)
                                            }
                                            Text(count > 0 ? "\(count) barang cocok" : "Belum ada cocok")
                                                .font(AppFont.labelBold(11))
                                                .foregroundStyle(count > 0 ? AppColors.availableFg : AppColors.mutedInk)
                                                .padding(.horizontal, 8)
                                                .padding(.vertical, 3)
                                                .background(count > 0 ? AppColors.availableBg : AppColors.surfaceElevated, in: Capsule())
                                        }
                                    }
                                    Spacer()
                                    Button { wishlistToDelete = wl } label: {
                                        Image(systemName: "trash")
                                            .foregroundStyle(AppColors.alertRed)
                                            .padding(8)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(14)
                                .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 110)
        }
        .refreshable {
            await loadWishlistsAndMatches()
        }
    }

    // MARK: - Actions

    private func runVisualSearch(overrideThreshold: Double? = nil) async {
        let threshold = overrideThreshold ?? matchThreshold
        isSearching = true
        searchError = nil
        hasSearched = true
        detectedLabel = nil
        defer {
            isSearching = false
            searchStage = ""
        }

        do {
            let imgData: Data? = queryImage.flatMap { ImageProcessor.compress($0, maxSide: 768, quality: 0.75) }
            searchStage = imgData != nil ? "Mengenali foto barang..." : "Memproses pencarian..."
            let query = try await GeminiEmbeddingService.buildSearchQuery(imageData: imgData, text: queryText)
            detectedLabel = query.detectedItemName

            searchStage = "Mencocokkan katalog donasi..."
            let catFilter = selectedCategory == "Semua" ? nil : selectedCategory
            searchResults = try await VisualSearchRepository.searchSimilarItems(
                embedding: query.vector,
                matchThreshold: threshold,
                onlyAvailable: onlyAvailable,
                filterCategory: catFilter
            )
        } catch {
            searchError = FriendlyError.format(error, fallback: "Gagal melakukan pencarian visual.")
        }
    }

    private func loadWishlistsAndMatches() async {
        isLoadingWishlists = true
        defer { isLoadingWishlists = false }
        do {
            wishlists = try await VisualSearchRepository.fetchMyWishlists()
            if !wishlists.isEmpty {
                wishlistMatches = try await VisualSearchRepository.fetchWishlistMatches(matchThreshold: 0.72)
            } else {
                wishlistMatches = []
            }
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal memuat wishlist."))
        }
    }

    private func showToast(_ msg: String) {
        withAnimation { toastMessage = msg }
        Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            withAnimation { toastMessage = nil }
        }
    }
}

private struct AddWishlistSheet: View {
    let onCreated: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var title = ""
    @State private var notes = ""
    @State private var category = "Pakaian"
    @State private var photoItem: PhotosPickerItem?
    @State private var photoImage: UIImage?
    @State private var isSaving = false
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            ZStack {
                AppColors.canvas.ignoresSafeArea()
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        TextField("Barang yang dicari (contoh: Sepatu Lari)", text: $title)
                            .font(AppFont.body(15))
                            .padding(14)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        TextField("Catatan / ukuran (opsional)", text: $notes, axis: .vertical)
                            .font(AppFont.body(14))
                            .lineLimit(2...4)
                            .padding(14)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Item.categories, id: \.self) { cat in
                                    let selected = category == cat
                                    Button { category = cat } label: {
                                        Text(cat)
                                            .font(selected ? AppFont.labelBold(13) : AppFont.caption(13))
                                            .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                            .padding(.horizontal, 14)
                                            .padding(.vertical, 8)
                                            .background(selected ? AppColors.primaryButton : AppColors.surface, in: Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }

                        if let photoImage {
                            Image(uiImage: photoImage)
                                .resizable()
                                .scaledToFill()
                                .frame(maxWidth: .infinity)
                                .frame(height: 150)
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }

                        PhotosPicker(selection: $photoItem, matching: .images) {
                            HStack {
                                Image(systemName: "photo")
                                Text(photoImage == nil ? "Tambah Foto Referensi (Opsional)" : "Ganti Foto Referensi")
                            }
                            .font(AppFont.labelBold(13))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }

                        if let errorMsg {
                            Text(errorMsg)
                                .font(AppFont.caption(12))
                                .foregroundStyle(AppColors.alertRed)
                        }

                        Button {
                            Task { await saveWishlist() }
                        } label: {
                            HStack {
                                if isSaving { ProgressView().tint(AppColors.onPrimaryButton) }
                                Text(isSaving ? "Menyimpan..." : "Simpan Wishlist")
                            }
                            .font(AppFont.titleBold(15))
                            .foregroundStyle(AppColors.onPrimaryButton)
                            .frame(maxWidth: .infinity)
                            .frame(height: 50)
                            .background(AppColors.primaryButton, in: Capsule())
                        }
                        .disabled(isSaving || title.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                    .padding(20)
                }
            }
            .navigationTitle("Tambah Wishlist")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Batal") { dismiss() }
                }
            }
            .onChange(of: photoItem) { _, newItem in
                Task {
                    if let data = try? await newItem?.loadTransferable(type: Data.self),
                       let img = UIImage(data: data) {
                        photoImage = img
                    }
                }
            }
        }
    }

    private func saveWishlist() async {
        isSaving = true
        errorMsg = nil
        defer { isSaving = false }
        do {
            let imgData = photoImage.flatMap { ImageProcessor.compress($0, maxSide: 768, quality: 0.75) }
            let vector = try await GeminiEmbeddingService.embedWishlist(
                imageData: imgData,
                title: title,
                category: category,
                notes: notes
            )
            let created = try await VisualSearchRepository.createWishlist(
                title: title,
                notes: notes,
                category: category,
                photoData: imgData,
                embedding: vector
            )
            onCreated(created.title)
            dismiss()
        } catch {
            errorMsg = FriendlyError.format(error, fallback: "Gagal menyimpan wishlist.")
        }
    }
}
