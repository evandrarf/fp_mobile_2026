import Supabase
import SwiftUI

struct ProfileView: View {
    let onOpenChats: () -> Void

    @State private var email = ""
    @State private var fullName = ""
    @State private var totalDonations = 0
    @State private var availableDonations = 0
    @State private var completedDonations = 0
    @State private var totalWishlists = 0
    @State private var unreadChatCount = 0
    @State private var isSaving = false
    @State private var showLogoutAlert = false
    @State private var toastMessage: String?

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

                    // Stats Grid
                    HStack(spacing: 10) {
                        statTile(value: "\(totalDonations)", label: "Donasi")
                        statTile(value: "\(availableDonations)", label: "Tersedia")
                        statTile(value: "\(completedDonations)", label: "Selesai")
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
        .task {
            await loadProfile()
        }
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

        async let items = try? ItemRepository.fetchItems()
        async let wishlists = try? VisualSearchRepository.fetchMyWishlists()
        async let unread = ChatRepository.fetchTotalUnreadCount()

        if let allItems = await items {
            let mine = allItems.filter { $0.donorId.lowercased() == uid }
            totalDonations = mine.count
            availableDonations = mine.filter(\.isAvailable).count
            completedDonations = mine.filter(\.isDonated).count
        }
        if let wl = await wishlists { totalWishlists = wl.count }
        unreadChatCount = await unread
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
