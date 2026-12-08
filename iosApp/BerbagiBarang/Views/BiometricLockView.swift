import SwiftUI

struct BiometricLockView: View {
    @ObservedObject private var biometricAuth = BiometricAuthManager.shared
    @State private var errorMessage: String?
    @State private var isAuthenticating = false

    var body: some View {
        ZStack {
            AppColors.canvas.ignoresSafeArea()

            VStack(spacing: 18) {
                Spacer()

                ZStack {
                    Circle()
                        .fill(AppColors.brandGreen.opacity(0.14))
                        .frame(width: 92, height: 92)
                        .overlay(
                            Circle()
                                .stroke(AppColors.brandGreen.opacity(0.35), lineWidth: 1.5)
                        )
                    Image(systemName: biometricAuth.biometrySystemImage)
                        .font(.system(size: 42, weight: .medium))
                        .foregroundStyle(AppColors.brandGreen)
                }

                Text("BerbagiBarang Terkunci")
                    .font(AppFont.display(24))
                    .foregroundStyle(AppColors.ink)
                    .multilineTextAlignment(.center)

                Text("Verifikasi \(biometricAuth.biometryDisplayName) atau kode sandi perangkat untuk mengakses akun, donasi, dan obrolan Anda.")
                    .font(AppFont.body(14))
                    .foregroundStyle(AppColors.mutedInk)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 12)

                if let errorMessage {
                    Text(errorMessage)
                        .font(AppFont.caption(13))
                        .foregroundStyle(AppColors.alertRed)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .frame(maxWidth: .infinity)
                        .background(AppColors.alertRed.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }

                Button {
                    Task { await triggerUnlock() }
                } label: {
                    HStack(spacing: 8) {
                        if isAuthenticating {
                            ProgressView().tint(AppColors.onPrimaryButton)
                        } else {
                            Image(systemName: biometricAuth.biometrySystemImage)
                                .font(.system(size: 18, weight: .semibold))
                        }
                        Text("Buka dengan \(biometricAuth.biometryDisplayName)")
                            .font(AppFont.titleBold(15))
                    }
                    .foregroundStyle(AppColors.onPrimaryButton)
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .background(AppColors.primaryButton, in: Capsule())
                }
                .disabled(isAuthenticating)
                .buttonStyle(.plain)
                .padding(.top, 6)

                Spacer()

                Button {
                    Task {
                        biometricAuth.unlock()
                        NotificationService.shared.stopListening()
                        try? await SupabaseManager.client.auth.signOut()
                    }
                } label: {
                    Text("Keluar dari akun")
                        .font(AppFont.titleBold(14))
                        .foregroundStyle(AppColors.alertRed)
                        .padding(.vertical, 10)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 20)
        }
        .task {
            await triggerUnlock()
        }
    }

    private func triggerUnlock() async {
        guard !isAuthenticating else { return }
        isAuthenticating = true
        errorMessage = nil
        defer { isAuthenticating = false }

        let result = await biometricAuth.authenticate(
            reason: "Buka kunci aplikasi BerbagiBarang"
        )
        switch result {
        case .success:
            biometricAuth.unlock()
        case .failure(.cancelled):
            errorMessage = "Verifikasi dibatalkan. Ketuk tombol di bawah untuk mencoba lagi."
        case .failure(.message(let msg)):
            errorMessage = msg
        }
    }
}
