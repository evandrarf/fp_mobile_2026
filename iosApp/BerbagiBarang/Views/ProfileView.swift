import Supabase
import SwiftUI

struct ProfileView: View {
    let onOpenChats: () -> Void
    let onItemClick: (String) -> Void

    @ObservedObject private var biometricAuth = BiometricAuthManager.shared
    @State private var isTogglingBiometric = false

    @State private var email = ""
    @State private var fullName = ""
    @State private var myDonations: [Item] = []
    @State private var myClaims: [Item] = []
    @State private var totalWishlists = 0
    @State private var unreadChatCount = 0
    @State private var selectedItemTab = 0 // 0 = Donasi Saya, 1 = Klaim Saya
    @State private var isLoadingItems = true
    @State private var isSaving = false
    @State private var showLogoutAlert = false
    @State private var toastMessage: String?

    private var pendingDonorConfirmCount: Int {
        myDonations.filter(\.isPendingConfirmation).count
    }

    private var pendingClaimCount: Int {
        myClaims.filter(\.isPendingConfirmation).count
    }

    private var activeList: [Item] {
        selectedItemTab == 0 ? myDonations : myClaims
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Profil")
                        .font(AppFont.display(26))
                        .foregroundStyle(AppColors.ink)
                        .padding(.top, 8)

                    // Profile Header Card
                    HStack(spacing: 14) {
                        ZStack {
                            Circle()
                                .fill(AppColors.brandGreen)
                                .frame(width: 58, height: 58)
                            Text(initials(from: fullName.isEmpty ? email : fullName))
                                .font(AppFont.display(20))
                                .foregroundStyle(.white)
                        }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(fullName.isEmpty ? "Pengguna BerbagiBarang" : fullName)
                                .font(AppFont.titleBold(17))
                                .foregroundStyle(AppColors.ink)
                            Text(email)
                                .font(AppFont.caption(13))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                        Spacer()
                    }
                    .padding(16)
                    .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))

                    // Stats Grid (tapping Donasi / Klaim switches tab)
                    HStack(spacing: 10) {
                        Button { selectedItemTab = 0 } label: {
                            statTile(value: "\(myDonations.count)", label: "Donasi")
                        }
                        .buttonStyle(.plain)

                        Button { selectedItemTab = 1 } label: {
                            statTile(value: "\(myClaims.count)", label: "Klaim")
                        }
                        .buttonStyle(.plain)

                        statTile(value: "\(totalWishlists)", label: "Wishlist")
                    }

                    // Daftar Obrolan Shortcut
                    Button(action: onOpenChats) {
                        HStack(spacing: 12) {
                            Image(systemName: "bubble.left.and.bubble.right.fill")
                                .font(.system(size: 18))
                                .foregroundStyle(AppColors.brandGreen)
                            Text("Daftar Obrolan")
                                .font(AppFont.titleBold(15))
                                .foregroundStyle(AppColors.ink)
                            Spacer()
                            if unreadChatCount > 0 {
                                Text(unreadChatCount > 99 ? "99+" : "\(unreadChatCount)")
                                    .font(AppFont.labelBold(11))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(AppColors.alertRed, in: Capsule())
                            }
                            Image(systemName: "chevron.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(AppColors.mutedInk)
                        }
                        .padding(16)
                        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    // Aktivitas Barang: Donasi Saya & Klaim Saya
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Aktivitas Barang")
                            .font(AppFont.titleBold(16))
                            .foregroundStyle(AppColors.ink)

                        HStack(spacing: 4) {
                            activityTabPill(
                                title: "Donasi Saya (\(myDonations.count))",
                                badge: pendingDonorConfirmCount,
                                active: selectedItemTab == 0
                            ) { selectedItemTab = 0 }
                            activityTabPill(
                                title: "Klaim Saya (\(myClaims.count))",
                                badge: pendingClaimCount,
                                active: selectedItemTab == 1
                            ) { selectedItemTab = 1 }
                        }
                        .padding(4)
                        .background(AppColors.surface, in: Capsule())
                        .overlay(Capsule().stroke(AppColors.hairline, lineWidth: 1))

                        if isLoadingItems && activeList.isEmpty {
                            HStack {
                                Spacer()
                                ProgressView().padding(.vertical, 24)
                                Spacer()
                            }
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        } else if activeList.isEmpty {
                            VStack(spacing: 6) {
                                Image(systemName: selectedItemTab == 0 ? "shippingbox" : "checkmark.shield")
                                    .font(.system(size: 26))
                                    .foregroundStyle(AppColors.mutedInk)
                                Text(selectedItemTab == 0 ? "Belum ada barang yang didonasikan" : "Belum ada pengajuan klaim")
                                    .font(AppFont.titleBold(14))
                                    .foregroundStyle(AppColors.ink)
                                Text(selectedItemTab == 0
                                     ? "Unggah barang layak pakai di tab Donasi untuk mulai berbagi."
                                     : "Barang yang kamu ajukan klaim atau terima akan muncul di sini.")
                                    .font(AppFont.caption(12))
                                    .foregroundStyle(AppColors.mutedInk)
                                    .multilineTextAlignment(.center)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.horizontal, 20)
                            .padding(.vertical, 24)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        } else {
                            VStack(spacing: 10) {
                                ForEach(activeList) { item in
                                    Button {
                                        onItemClick(item.id)
                                    } label: {
                                        profileItemRow(item: item, isDonationTab: selectedItemTab == 0)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }

                    // Keamanan Biometrik (Face ID / Touch ID / Kode Sandi)
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Keamanan")
                            .font(AppFont.titleBold(16))
                            .foregroundStyle(AppColors.ink)

                        VStack(spacing: 12) {
                            HStack(spacing: 12) {
                                ZStack {
                                    Circle()
                                        .fill(AppColors.brandGreen.opacity(0.14))
                                        .frame(width: 40, height: 40)
                                    Image(systemName: biometricAuth.biometrySystemImage)
                                        .font(.system(size: 18, weight: .semibold))
                                        .foregroundStyle(AppColors.brandGreen)
                                }

                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Kunci Biometrik (\(biometricAuth.biometryDisplayName))")
                                        .font(AppFont.titleBold(14))
                                        .foregroundStyle(AppColors.ink)
                                    Text(biometricAuth.availabilityHint)
                                        .font(AppFont.caption(12))
                                        .foregroundStyle(AppColors.mutedInk)
                                }

                                Spacer(minLength: 8)

                                Toggle("", isOn: Binding(
                                    get: { biometricAuth.isEnabled },
                                    set: { newValue in
                                        Task { await handleBiometricToggle(newValue) }
                                    }
                                ))
                                .labelsHidden()
                                .tint(AppColors.brandGreen)
                                .disabled(isTogglingBiometric || (!biometricAuth.isAvailable && !biometricAuth.isEnabled))
                            }

                            if biometricAuth.isEnabled {
                                Button {
                                    biometricAuth.lockNow()
                                } label: {
                                    HStack(spacing: 8) {
                                        Image(systemName: "lock")
                                            .font(.system(size: 14, weight: .semibold))
                                        Text("Kunci Aplikasi Sekarang")
                                            .font(AppFont.labelBold(13))
                                    }
                                    .foregroundStyle(AppColors.ink)
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 44)
                                    .background(AppColors.surfaceElevated, in: Capsule())
                                    .overlay(Capsule().stroke(AppColors.outline, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(16)
                        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }

                    // Edit Display Name
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Nama tampilan")
                            .font(AppFont.label(13))
                            .foregroundStyle(AppColors.mutedInk)
                        TextField("Nama lengkap Anda", text: $fullName)
                            .font(AppFont.body(15))
                            .foregroundStyle(AppColors.ink)
                            .padding(.horizontal, 14)
                            .frame(height: 48)
                            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))

                        Button {
                            Task { await updateProfileName() }
                        } label: {
                            HStack {
                                if isSaving { ProgressView().tint(AppColors.onPrimaryButton) }
                                Text(isSaving ? "Menyimpan..." : "Simpan Nama")
                            }
                            .font(AppFont.titleBold(14))
                            .foregroundStyle(AppColors.onPrimaryButton)
                            .frame(maxWidth: .infinity)
                            .frame(height: 48)
                            .background(AppColors.primaryButton, in: Capsule())
                        }
                        .disabled(isSaving)
                    }

                    // Sign Out Button
                    Button {
                        showLogoutAlert = true
                    } label: {
                        Text("Keluar dari akun")
                            .font(AppFont.titleBold(14))
                            .foregroundStyle(AppColors.alertRed)
                            .padding(.vertical, 8)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 110)
            }
            .refreshable {
                await loadProfile()
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 96)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .alert("Keluar dari akun?", isPresented: $showLogoutAlert) {
            Button("Keluar", role: .destructive) {
                Task {
                    NotificationService.shared.stopListening()
                    try? await SupabaseManager.client.auth.signOut()
                }
            }
            Button("Batal", role: .cancel) {}
        } message: {
            Text("Anda harus masuk kembali untuk mendonasikan barang atau membuka obrolan.")
        }
        .onAppear {
            biometricAuth.refreshAvailability()
            Task { await loadProfile() }
        }
    }

    private func activityTabPill(title: String, badge: Int, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                Text(title)
                    .font(active ? AppFont.labelBold(12) : AppFont.caption(12))
                    .foregroundStyle(active ? AppColors.onPrimaryButton : AppColors.mutedInk)
                    .lineLimit(1)
                if badge > 0 {
                    Text("\(badge)")
                        .font(AppFont.labelBold(10))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 1)
                        .background(AppColors.pendingAmber, in: Capsule())
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(active ? AppColors.primaryButton : Color.clear, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func profileItemRow(item: Item, isDonationTab: Bool) -> some View {
        let claimer = item.claimedByName?.trimmingCharacters(in: .whitespacesAndNewlines)
        let hintText: String? = {
            if isDonationTab && item.isPendingConfirmation {
                return "Diajukan oleh \(claimer?.isEmpty == false ? claimer! : "penerima") • Ketuk untuk konfirmasi"
            }
            if isDonationTab && item.isDonated, let claimer, !claimer.isEmpty {
                return "Diterima oleh \(claimer)"
            }
            if isDonationTab && item.isAvailable {
                return "Ketuk untuk kelola, edit, atau hapus"
            }
            if !isDonationTab && item.isPendingConfirmation {
                return "Menunggu konfirmasi serah terima dari pendonasi"
            }
            if !isDonationTab && item.isDonated {
                return "Serah terima selesai dikonfirmasi"
            }
            return nil
        }()

        return HStack(spacing: 12) {
            AsyncImage(url: URL(string: item.photoUrl)) { phase in
                if case .success(let img) = phase {
                    img.resizable().scaledToFill()
                } else {
                    AppColors.surfaceElevated
                }
            }
            .frame(width: 66, height: 66)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(item.title)
                        .font(AppFont.titleBold(14))
                        .foregroundStyle(AppColors.ink)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    StatusBadgeView(
                        isAvailable: item.isAvailable,
                        isPending: item.isPendingConfirmation,
                        label: item.isDonated ? "Selesai" : (item.isPendingConfirmation ? "Menunggu" : "Tersedia")
                    )
                }

                Text("\(item.category) · \(item.areaLabel)")
                    .font(AppFont.caption(12))
                    .foregroundStyle(AppColors.mutedInk)
                    .lineLimit(1)

                if let hintText {
                    Text(hintText)
                        .font(item.isPendingConfirmation ? AppFont.labelBold(11) : AppFont.caption(11))
                        .foregroundStyle(item.isPendingConfirmation ? AppColors.pendingFg : (item.isDonated ? AppColors.availableFg : AppColors.mutedInk))
                        .lineLimit(1)
                }
            }

            Image(systemName: "chevron.right")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(AppColors.mutedInk)
        }
        .padding(12)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(item.isPendingConfirmation ? AppColors.pendingAmber.opacity(0.55) : Color.clear, lineWidth: 1)
        )
    }

    private func statTile(value: String, label: String) -> some View {
        VStack(spacing: 4) {
            Text(value)
                .font(AppFont.display(20))
                .foregroundStyle(AppColors.ink)
            Text(label)
                .font(AppFont.caption(11))
                .foregroundStyle(AppColors.mutedInk)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 14)
        .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private func initials(from s: String) -> String {
        let parts = s.split(separator: " ")
        let chars = parts.prefix(2).compactMap { $0.first }
        return chars.isEmpty ? "B" : String(chars).uppercased()
    }

    private func loadProfile() async {
        guard let session = try? await SupabaseManager.client.auth.session else { return }
        let uid = session.user.id.uuidString.lowercased()
        email = session.user.email ?? ""
        fullName = await ChatRepository.currentUserDisplayName()

        async let donations = try? ItemRepository.fetchItemsByDonor(uid)
        async let claims = try? ItemRepository.fetchItemsClaimedBy(uid)
        async let wishlists = try? VisualSearchRepository.fetchMyWishlists()
        async let unread = ChatRepository.fetchTotalUnreadCount()

        if let fetchedDonations = await donations { myDonations = fetchedDonations }
        if let fetchedClaims = await claims { myClaims = fetchedClaims }
        if let wl = await wishlists { totalWishlists = wl.count }
        unreadChatCount = await unread
        isLoadingItems = false
    }

    private func handleBiometricToggle(_ targetEnabled: Bool) async {
        guard !isTogglingBiometric else { return }
        isTogglingBiometric = true
        defer { isTogglingBiometric = false }

        if targetEnabled && !biometricAuth.isAvailable {
            showToast(biometricAuth.availabilityHint)
            return
        }

        let reason = targetEnabled
            ? "Aktifkan kunci \(biometricAuth.biometryDisplayName) untuk BerbagiBarang"
            : "Nonaktifkan kunci \(biometricAuth.biometryDisplayName) untuk BerbagiBarang"

        let result = await biometricAuth.authenticate(reason: reason)
        switch result {
        case .success:
            biometricAuth.setEnabled(targetEnabled)
            showToast(targetEnabled ? "Kunci biometrik berhasil diaktifkan." : "Kunci biometrik dinonaktifkan.")
        case .failure(.cancelled):
            break
        case .failure(.message(let msg)):
            showToast(msg)
        }
    }

    private func updateProfileName() async {
        let clean = fullName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else {
            showToast("Nama tidak boleh kosong.")
            return
        }
        isSaving = true
        defer { isSaving = false }
        do {
            try await SupabaseManager.client.auth.update(
                user: UserAttributes(data: ["full_name": .string(clean)])
            )
            showToast("Nama profil berhasil diperbarui!")
        } catch {
            showToast(FriendlyError.format(error, fallback: "Gagal memperbarui profil."))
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
