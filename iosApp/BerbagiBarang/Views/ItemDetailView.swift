import MapKit
import SwiftUI

struct ItemDetailView: View {
    let itemId: String
    let onOpenChatRoom: (String) -> Void
    let onOpenChatList: () -> Void

    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var locationManager = LocationManager.shared

    @State private var item: Item?
    @State private var currentUid: String?
    @State private var isLoading = true
    @State private var errorMessage: String?
    @State private var isOpeningChat = false
    @State private var isUpdatingClaim = false
    @State private var toastMessage: String?
    @State private var pendingDialogAction: ClaimDialogAction?

    private enum ClaimDialogAction: Identifiable {
        case requestClaim, confirmDonor, cancelClaim
        var id: Int { hashValue }
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            if isLoading && item == nil {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let errorMessage, item == nil {
                FriendlyErrorCardView(
                    title: "Gagal Memuat Detail",
                    message: errorMessage,
                    onRetry: { Task { await loadItem() } }
                )
                .padding(24)
            } else if let currentItem = item {
                let isOwnItem = currentItem.donorId.lowercased() == currentUid
                let isCurrentClaimer = currentItem.claimedBy?.lowercased() == currentUid && currentUid != nil
                let distanceKm = locationManager.coordinates.map {
                    DistanceUtils.calculateDistanceKm(lat1: $0.lat, lng1: $0.lng, lat2: currentItem.latitude, lng2: currentItem.longitude)
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 16) {
                        // Rounded Hero Photo + Floating Back Button
                        ZStack(alignment: .topLeading) {
                            AsyncImage(url: URL(string: currentItem.photoUrl)) { phase in
                                if case .success(let img) = phase {
                                    img.resizable().scaledToFill()
                                } else {
                                    AppColors.surface
                                }
                            }
                            .frame(maxWidth: .infinity)
                            .frame(height: 290)
                            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))

                            Button { dismiss() } label: {
                                Image(systemName: "chevron.left")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(AppColors.ink)
                                    .frame(width: 42, height: 42)
                                    .background(AppColors.surface.opacity(0.94), in: Circle())
                                    .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
                            }
                            .padding(12)
                        }

                        // Title + Gratis + Area
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(alignment: .firstTextBaseline) {
                                Text(currentItem.title)
                                    .font(AppFont.display(23))
                                    .foregroundStyle(AppColors.ink)
                                Spacer(minLength: 8)
                                Text("Gratis")
                                    .font(AppFont.titleBold(16))
                                    .foregroundStyle(AppColors.brandGreen)
                            }
                            HStack(spacing: 4) {
                                Image(systemName: "mappin.and.ellipse")
                                    .font(.system(size: 13))
                                Text(currentItem.areaLabel)
                                    .font(AppFont.caption(13))
                            }
                            .foregroundStyle(AppColors.mutedInk)
                        }

                        // 3 Spec Tiles (Kategori, Status, Jarak)
                        HStack(spacing: 10) {
                            specTile(label: "Kategori", value: currentItem.category)
                            specTile(label: "Status", value: currentItem.statusLabel)
                            specTile(
                                label: "Jarak",
                                value: distanceKm.map { DistanceUtils.formatDistance($0) } ?? "GPS"
                            )
                        }

                        if let desc = currentItem.description, !desc.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Text(desc)
                                .font(AppFont.body(15))
                                .foregroundStyle(AppColors.ink)
                                .lineSpacing(4)
                        }

                        // Mini Apple Map + Navigasi Button
                        Map(initialPosition: .region(
                            MKCoordinateRegion(
                                center: CLLocationCoordinate2D(latitude: currentItem.latitude, longitude: currentItem.longitude),
                                span: MKCoordinateSpan(latitudeDelta: 0.008, longitudeDelta: 0.008)
                            )
                        )) {
                            Marker(currentItem.title, coordinate: CLLocationCoordinate2D(latitude: currentItem.latitude, longitude: currentItem.longitude))
                                .tint(AppColors.brandGreen)
                        }
                        .frame(height: 170)
                        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .allowsHitTesting(false)

                        Button {
                            openMaps(lat: currentItem.latitude, lng: currentItem.longitude, title: currentItem.title)
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: "arrow.triangle.turn.up.right.diamond.fill")
                                Text("Navigasi ke Apple Maps")
                            }
                            .font(AppFont.bodyMedium(14))
                            .foregroundStyle(AppColors.ink)
                            .frame(maxWidth: .infinity)
                            .frame(height: 50)
                            .background(AppColors.surface, in: Capsule())
                        }
                        .buttonStyle(.plain)

                        // Two-Way Handover Verification Card
                        twoWayVerificationCard(item: currentItem)

                        // Primary CTAs
                        VStack(spacing: 10) {
                            if isOwnItem {
                                Button(action: onOpenChatList) {
                                    HStack(spacing: 8) {
                                        Image(systemName: "bubble.left.and.bubble.right.fill")
                                        Text("Buka Daftar Obrolan Peminat")
                                    }
                                    .font(AppFont.titleBold(15))
                                    .foregroundStyle(AppColors.onPrimaryButton)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 54)
                                    .background(AppColors.primaryButton, in: Capsule())
                                }
                            } else {
                                Button {
                                    Task { await openOrCreateChat(for: currentItem) }
                                } label: {
                                    HStack(spacing: 8) {
                                        if isOpeningChat {
                                            ProgressView().tint(AppColors.onPrimaryButton)
                                        } else {
                                            Image(systemName: "bubble.left.fill")
                                        }
                                        Text(isOpeningChat ? "Membuka Obrolan..." : "Chat Donatur")
                                    }
                                    .font(AppFont.titleBold(15))
                                    .foregroundStyle(AppColors.onPrimaryButton)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 54)
                                    .background(AppColors.primaryButton, in: Capsule())
                                }
                                .disabled(isOpeningChat)
                            }

                            // Two-Way Claim Actions
                            if currentItem.isAvailable && !isOwnItem {
                                Button {
                                    pendingDialogAction = .requestClaim
                                } label: {
                                    HStack(spacing: 8) {
                                        if isUpdatingClaim {
                                            ProgressView()
                                        } else {
                                            Image(systemName: "checkmark.shield.fill")
                                        }
                                        Text("Ajukan & Konfirmasi Klaim")
                                    }
                                    .font(AppFont.titleBold(15))
                                    .foregroundStyle(AppColors.ink)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 52)
                                    .background(AppColors.surface, in: Capsule())
                                    .overlay(Capsule().stroke(AppColors.outline, lineWidth: 1))
                                }
                                .disabled(isUpdatingClaim)
                            } else if currentItem.isPendingConfirmation {
                                let claimerLabel = (currentItem.claimedByName?.isEmpty == false) ? currentItem.claimedByName! : "Penerima"
                                if isOwnItem {
                                    Button {
                                        pendingDialogAction = .confirmDonor
                                    } label: {
                                        HStack(spacing: 8) {
                                            Image(systemName: "checkmark.circle.fill")
                                            Text("Konfirmasi Serah Terima ke \(claimerLabel)")
                                        }
                                        .font(AppFont.titleBold(14))
                                        .foregroundStyle(.white)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 54)
                                        .background(AppColors.brandGreen, in: Capsule())
                                    }
                                    .disabled(isUpdatingClaim)

                                    Button {
                                        pendingDialogAction = .cancelClaim
                                    } label: {
                                        HStack(spacing: 8) {
                                            Image(systemName: "xmark.circle")
                                            Text("Tolak / Batalkan Klaim")
                                        }
                                        .font(AppFont.bodyMedium(14))
                                        .foregroundStyle(AppColors.alertRed)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 48)
                                        .overlay(Capsule().stroke(AppColors.alertRed.opacity(0.6), lineWidth: 1))
                                    }
                                    .disabled(isUpdatingClaim)
                                } else if isCurrentClaimer {
                                    Button {
                                        pendingDialogAction = .cancelClaim
                                    } label: {
                                        HStack(spacing: 8) {
                                            Image(systemName: "xmark.circle")
                                            Text("Batalkan Pengajuan Klaim")
                                        }
                                        .font(AppFont.bodyMedium(14))
                                        .foregroundStyle(AppColors.alertRed)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 48)
                                        .overlay(Capsule().stroke(AppColors.alertRed.opacity(0.6), lineWidth: 1))
                                    }
                                    .disabled(isUpdatingClaim)
                                } else {
                                    Text("Barang ini sedang dalam proses konfirmasi klaim oleh \(claimerLabel).")
                                        .font(AppFont.caption(13))
                                        .foregroundStyle(AppColors.pendingFg)
                                        .padding(14)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .background(AppColors.pendingBg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .padding(.bottom, 32)
                }
                .refreshable {
                    await loadItem()
                }
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 20)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .alert(item: $pendingDialogAction) { action in
            switch action {
            case .requestClaim:
                return Alert(
                    title: Text("Ajukan Klaim Barang?"),
                    message: Text("Status akan menunggu konfirmasi dari pendonasi hingga serah terima selesai."),
                    primaryButton: .default(Text("Ajukan Klaim")) { Task { await executeClaimAction(action) } },
                    secondaryButton: .cancel(Text("Batal"))
                )
            case .confirmDonor:
                return Alert(
                    title: Text("Konfirmasi Serah Terima?"),
                    message: Text("Barang akan ditandai sebagai Sudah Didonasikan dan nama penerima akan ditampilkan."),
                    primaryButton: .default(Text("Ya, Konfirmasi")) { Task { await executeClaimAction(action) } },
                    secondaryButton: .cancel(Text("Batal"))
                )
            case .cancelClaim:
                return Alert(
                    title: Text("Batalkan Klaim?"),
                    message: Text("Pengajuan klaim akan dibatalkan dan barang kembali tersedia untuk pengguna lain."),
                    primaryButton: .destructive(Text("Ya, Batalkan")) { Task { await executeClaimAction(action) } },
                    secondaryButton: .cancel(Text("Kembali"))
                )
            }
        }
        .task {
            currentUid = await ChatRepository.currentUserId()
            locationManager.requestLocation()
            await loadItem()
        }
    }

    private func specTile(label: String, value: String) -> some View {
        VStack(spacing: 4) {
            Text(label)
                .font(AppFont.caption(12))
                .foregroundStyle(AppColors.mutedInk)
            Text(value)
                .font(AppFont.labelBold(13))
                .foregroundStyle(AppColors.ink)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 14)
        .padding(.horizontal, 8)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func twoWayVerificationCard(item: Item) -> some View {
        let recipientName = item.claimedByName?.trimmingCharacters(in: .whitespacesAndNewlines)
        let donatedAtFormatted = IndonesianDateFormatter.formatDateTime(item.donatedAt)

        return VStack(alignment: .leading, spacing: 12) {
            Text("Verifikasi Serah Terima 2 Sisi")
                .font(AppFont.titleBold(15))
                .foregroundStyle(AppColors.ink)

            verificationStepRow(
                done: item.recipientConfirmed || item.isDonated,
                title: "Konfirmasi Penerima",
                subtitle: (recipientName?.isEmpty == false && (item.recipientConfirmed || item.isDonated))
                    ? "Terkonfirmasi oleh \(recipientName!)"
                    : (item.isDonated ? "Penerima terkonfirmasi" : "Belum ada pengajuan klaim")
            )

            verificationStepRow(
                done: item.donorConfirmed || item.isDonated,
                title: "Konfirmasi Pendonasi",
                subtitle: (item.donorConfirmed || item.isDonated)
                    ? (donatedAtFormatted.map { "Disetujui pada \($0)" } ?? "Serah terima disetujui pendonasi")
                    : (item.isPendingConfirmation ? "Menunggu persetujuan pendonasi" : "Menunggu pengajuan penerima")
            )

            if let recipientName, !recipientName.isEmpty {
                let bg = item.isDonated ? AppColors.availableBg : AppColors.pendingBg
                let fg = item.isDonated ? AppColors.availableFg : AppColors.pendingFg
                HStack(spacing: 8) {
                    Image(systemName: "person.fill")
                        .font(.system(size: 14))
                    Text(item.isDonated ? "Diterima oleh: \(recipientName)" : "Calon penerima: \(recipientName)")
                        .font(AppFont.labelBold(13))
                }
                .foregroundStyle(fg)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(bg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
        }
        .padding(16)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }

    private func verificationStepRow(done: Bool, title: String, subtitle: String) -> some View {
        HStack(spacing: 10) {
            ZStack {
                Circle()
                    .fill(done ? AppColors.availableBg : AppColors.canvas)
                    .frame(width: 28, height: 28)
                Image(systemName: done ? "checkmark.circle.fill" : "hourglass")
                    .font(.system(size: 14))
                    .foregroundStyle(done ? AppColors.brandGreen : AppColors.mutedInk)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(AppFont.labelBold(13))
                    .foregroundStyle(AppColors.ink)
                Text(subtitle)
                    .font(AppFont.caption(12))
                    .foregroundStyle(AppColors.mutedInk)
            }
        }
    }

    private func loadItem() async {
        if item == nil { isLoading = true }
        errorMessage = nil
        do {
            item = try await ItemRepository.fetchItemById(itemId)
            if item == nil { errorMessage = "Barang tidak ditemukan." }
        } catch {
            errorMessage = FriendlyError.format(error, fallback: "Gagal memuat detail barang.")
        }
        isLoading = false
    }

    private func openOrCreateChat(for item: Item) async {
        isOpeningChat = true
        defer { isOpeningChat = false }
        do {
            let room = try await ChatRepository.getOrCreateRoom(item: item)
            onOpenChatRoom(room.id)
        } catch {
            showToast(FriendlyError.format(error))
        }
    }

    private func executeClaimAction(_ action: ClaimDialogAction) async {
        isUpdatingClaim = true
        defer { isUpdatingClaim = false }
        do {
            switch action {
            case .requestClaim:
                item = try await ItemRepository.requestClaimItem(itemId)
                showToast("Pengajuan klaim terkirim! Menunggu konfirmasi pendonasi.")
            case .confirmDonor:
                item = try await ItemRepository.confirmHandoverByDonor(itemId)
                showToast("Serah terima berhasil dikonfirmasi!")
            case .cancelClaim:
                item = try await ItemRepository.cancelClaimItem(itemId)
                showToast("Klaim dibatalkan. Barang kembali tersedia.")
            }
        } catch {
            showToast(FriendlyError.format(error))
        }
    }

    private func openMaps(lat: Double, lng: Double, title: String) {
        let mapItem = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng)))
        mapItem.name = title
        mapItem.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving])
    }

    private func showToast(_ msg: String) {
        withAnimation { toastMessage = msg }
        Task {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            withAnimation { toastMessage = nil }
        }
    }
}
