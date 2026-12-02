import SwiftUI

struct HomeView: View {
    let onItemClick: (String) -> Void
    let onChatClick: () -> Void
    let onOpenMap: () -> Void

    @ObservedObject private var locationManager = LocationManager.shared

    @State private var items: [Item] = []
    @State private var isLoading = true
    @State private var errorMessage: String?
    @State private var searchQuery = ""
    @State private var selectedPill = "Semua"
    @State private var unreadChatCount = 0
    @State private var displayName = "Pengguna"

    private let filterPills = ["Semua", "Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya", "Sudah Didonasikan"]

    private var filteredItems: [(item: Item, distanceKm: Double?)] {
        let showDonatedOnly = selectedPill == "Sudah Didonasikan"
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()

        return items
            .filter { item in
                let statusMatches = showDonatedOnly ? item.isDonated : !item.isDonated
                let categoryMatches = showDonatedOnly || selectedPill == "Semua" ||
                    item.category.caseInsensitiveCompare(selectedPill) == .orderedSame
                let queryMatches = q.isEmpty ||
                    item.title.lowercased().contains(q) ||
                    (item.description?.lowercased().contains(q) ?? false) ||
                    item.areaLabel.lowercased().contains(q) ||
                    item.category.lowercased().contains(q)
                return statusMatches && categoryMatches && queryMatches
            }
            .map { item in
                let dist = locationManager.coordinates.map { loc in
                    DistanceUtils.calculateDistanceKm(lat1: loc.lat, lng1: loc.lng, lat2: item.latitude, lng2: item.longitude)
                }
                return (item: item, distanceKm: dist)
            }
            .sorted { a, b in
                switch (a.distanceKm, b.distanceKm) {
                case let (da?, db?): return da < db
                case (_?, nil): return true
                case (nil, _?): return false
                default: return (a.item.createdAt ?? "") > (b.item.createdAt ?? "")
                }
            }
    }

    private var nearbyItems: [(item: Item, distanceKm: Double?)] {
        Array(filteredItems.prefix(8))
    }

    var body: some View {
        ZStack {
            AppColors.canvas.ignoresSafeArea()

            VStack(spacing: 0) {
                // Header: Avatar + Nama + Lokasi GPS + Ikon Chat dengan Badge Merah
                HStack(spacing: 12) {
                    Button {
                        locationManager.requestLocation()
                    } label: {
                        HStack(spacing: 12) {
                            ZStack {
                                Circle()
                                    .fill(AppColors.brandGreen)
                                    .frame(width: 44, height: 44)
                                Text(initials(from: displayName))
                                    .font(AppFont.titleBold(15))
                                    .foregroundStyle(.white)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(displayName)
                                    .font(AppFont.titleBold(16))
                                    .foregroundStyle(AppColors.ink)
                                    .lineLimit(1)
                                HStack(spacing: 4) {
                                    if locationManager.isLocating {
                                        ProgressView()
                                            .scaleEffect(0.65)
                                    }
                                    Text(locationSubtitle)
                                        .font(AppFont.caption(12))
                                        .foregroundStyle(AppColors.mutedInk)
                                        .lineLimit(1)
                                }
                            }
                        }
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button(action: onChatClick) {
                        ZStack(alignment: .topTrailing) {
                            Image(systemName: "bubble.left")
                                .font(.system(size: 21, weight: .regular))
                                .foregroundStyle(AppColors.ink)
                                .frame(width: 40, height: 40)

                            if unreadChatCount > 0 {
                                Text(unreadChatCount > 9 ? "9+" : "\(unreadChatCount)")
                                    .font(AppFont.labelBold(10))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(AppColors.alertRed, in: Capsule())
                                    .overlay(Capsule().stroke(AppColors.canvas, lineWidth: 1.5))
                                    .offset(x: 2, y: 2)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.top, 10)
                .padding(.bottom, 12)

                // Pill Search Bar
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(AppColors.ink)
                    TextField("Cari barang...", text: $searchQuery)
                        .font(AppFont.body(15))
                        .foregroundStyle(AppColors.ink)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if !searchQuery.isEmpty {
                        Button {
                            searchQuery = ""
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(AppColors.mutedInk)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .frame(height: 48)
                .background(AppColors.surface, in: Capsule())
                .padding(.horizontal, 20)

                // Horizontal Category Pills
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filterPills, id: \.self) { pill in
                            let selected = selectedPill == pill
                            Button {
                                selectedPill = pill
                            } label: {
                                Text(pill)
                                    .font(selected ? AppFont.labelBold(13) : AppFont.caption(13))
                                    .foregroundStyle(selected ? AppColors.onPrimaryButton : AppColors.ink)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 9)
                                    .background(
                                        selected ? AppColors.primaryButton : AppColors.surface,
                                        in: Capsule()
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 14)
                }

                // Feed dengan Pull-to-Refresh
                ScrollView(showsIndicators: false) {
                    if isLoading && items.isEmpty {
                        VStack(spacing: 18) {
                            ForEach(0..<3, id: \.self) { _ in
                                RoundedRectangle(cornerRadius: 20, style: .continuous)
                                    .fill(AppColors.surface)
                                    .frame(height: 220)
                                    .redacted(reason: .placeholder)
                            }
                        }
                        .padding(.horizontal, 20)
                        .padding(.bottom, 110)
                    } else if let errorMessage, items.isEmpty {
                        FriendlyErrorCardView(
                            title: "Belum Bisa Memuat Data",
                            message: errorMessage,
                            onRetry: { Task { await refreshAll() } }
                        )
                        .padding(.horizontal, 20)
                        .padding(.top, 24)
                    } else if filteredItems.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "shippingbox")
                                .font(.system(size: 38))
                                .foregroundStyle(AppColors.mutedInk)
                            Text(selectedPill == "Sudah Didonasikan" ? "Belum ada barang yang selesai didonasikan" : "Belum ada barang yang sesuai")
                                .font(AppFont.titleBold(16))
                                .foregroundStyle(AppColors.ink)
                                .multilineTextAlignment(.center)
                            Text("Tarik ke bawah untuk menyegarkan atau ubah kategori filter.")
                                .font(AppFont.caption(13))
                                .foregroundStyle(AppColors.mutedInk)
                                .multilineTextAlignment(.center)
                        }
                        .padding(.horizontal, 32)
                        .padding(.top, 56)
                    } else {
                        VStack(alignment: .leading, spacing: 22) {
                            // Section 1: Di sekitarmu (Horizontal Carousel ala Dribbble)
                            VStack(alignment: .leading, spacing: 12) {
                                HStack {
                                    Text(selectedPill == "Sudah Didonasikan" ? "Baru didonasikan" : "Di sekitarmu")
                                        .font(AppFont.headline(21))
                                        .foregroundStyle(AppColors.ink)
                                    Spacer()
                                    Button(action: onOpenMap) {
                                        Image(systemName: "map")
                                            .font(.system(size: 18, weight: .regular))
                                            .foregroundStyle(AppColors.ink)
                                            .frame(width: 34, height: 34)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(.horizontal, 20)

                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 14) {
                                        ForEach(nearbyItems, id: \.item.id) { entry in
                                            NearbyItemCard(
                                                item: entry.item,
                                                distanceKm: entry.distanceKm,
                                                onTap: { onItemClick(entry.item.id) }
                                            )
                                        }
                                    }
                                    .padding(.horizontal, 20)
                                }
                            }

                            // Section 2: Rekomendasi untukmu (Vertical Feed)
                            VStack(alignment: .leading, spacing: 14) {
                                Text(selectedPill == "Sudah Didonasikan" ? "Riwayat donasi" : "Rekomendasi untukmu")
                                    .font(AppFont.headline(21))
                                    .foregroundStyle(AppColors.ink)
                                    .padding(.horizontal, 20)

                                LazyVStack(spacing: 20) {
                                    ForEach(filteredItems, id: \.item.id) { entry in
                                        RecommendedItemCard(
                                            item: entry.item,
                                            distanceKm: entry.distanceKm,
                                            onTap: { onItemClick(entry.item.id) }
                                        )
                                    }
                                }
                                .padding(.horizontal, 20)
                            }
                        }
                        .padding(.bottom, 110)
                    }
                }
                .refreshable {
                    await refreshAll()
                }
            }
        }
        .task {
            displayName = await ChatRepository.currentUserDisplayName()
            locationManager.requestLocation()
            await refreshAll()
        }
    }

    private var locationSubtitle: String {
        if let label = locationManager.areaLabel, !label.isEmpty { return label }
        if locationManager.coordinates != nil { return "Lokasi GPS aktif" }
        return "Ketuk untuk aktifkan lokasi"
    }

    private func initials(from name: String) -> String {
        let parts = name.split(separator: " ")
        let chars = parts.prefix(2).compactMap { $0.first }
        return chars.isEmpty ? "B" : String(chars).uppercased()
    }

    private func refreshAll() async {
        if items.isEmpty { isLoading = true }
        errorMessage = nil
        do {
            async let fetchedItems = ItemRepository.fetchItems()
            async let fetchedUnread = ChatRepository.fetchTotalUnreadCount()
            items = try await fetchedItems
            unreadChatCount = await fetchedUnread
        } catch {
            errorMessage = FriendlyError.format(error, fallback: "Gagal memuat daftar barang.")
        }
        isLoading = false
    }
}

private struct NearbyItemCard: View {
    let item: Item
    let distanceKm: Double?
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 8) {
                ZStack(alignment: .topLeading) {
                    AsyncImage(url: URL(string: item.photoUrl)) { phase in
                        switch phase {
                        case .success(let img):
                            img.resizable().scaledToFill()
                        default:
                            AppColors.surface
                        }
                    }
                    .frame(width: 214, height: 152)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                    StatusBadgeView(
                        isAvailable: item.isAvailable,
                        isPending: item.isPendingConfirmation,
                        label: item.statusLabel
                    )
                    .padding(10)
                }

                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(item.title)
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    if let distanceKm {
                        HStack(spacing: 2) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.system(size: 11))
                            Text(DistanceUtils.formatDistance(distanceKm))
                                .font(AppFont.caption(12))
                        }
                        .foregroundStyle(AppColors.mutedInk)
                    }
                }

                Text("\(item.category) · \(item.areaLabel)")
                    .font(AppFont.caption(12))
                    .foregroundStyle(AppColors.mutedInk)
                    .lineLimit(1)
            }
            .frame(width: 214)
        }
        .buttonStyle(.plain)
    }
}

private struct RecommendedItemCard: View {
    let item: Item
    let distanceKm: Double?
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 8) {
                ZStack(alignment: .topLeading) {
                    AsyncImage(url: URL(string: item.photoUrl)) { phase in
                        switch phase {
                        case .success(let img):
                            img.resizable().scaledToFill()
                        default:
                            AppColors.surface
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 196)
                    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))

                    StatusBadgeView(
                        isAvailable: item.isAvailable,
                        isPending: item.isPendingConfirmation,
                        label: item.statusLabel
                    )
                    .padding(12)
                }

                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(item.title)
                        .font(AppFont.titleBold(16))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1)
                    Spacer()
                    if let distanceKm {
                        HStack(spacing: 3) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.system(size: 12))
                            Text(DistanceUtils.formatDistance(distanceKm))
                                .font(AppFont.caption(12))
                        }
                        .foregroundStyle(AppColors.mutedInk)
                    }
                }

                Text("\(item.category) · \(item.areaLabel)")
                    .font(AppFont.caption(13))
                    .foregroundStyle(AppColors.mutedInk)
                    .lineLimit(1)

                if let claimer = item.claimedByName, !claimer.isEmpty, (item.isDonated || item.isPendingConfirmation) {
                    Text(item.isDonated ? "Diterima oleh \(claimer)" : "Diajukan oleh \(claimer)")
                        .font(AppFont.label(12))
                        .foregroundStyle(item.isDonated ? AppColors.brandGreen : AppColors.pendingFg)
                }
            }
        }
        .buttonStyle(.plain)
    }
}
