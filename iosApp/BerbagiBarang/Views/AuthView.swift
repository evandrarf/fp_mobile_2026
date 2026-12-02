import Supabase
import SwiftUI

struct AuthView: View {
    @State private var isLogin = true
    @State private var fullName = ""
    @State private var email = ""
    @State private var password = ""
    @State private var showPassword = false
    @State private var isLoading = false
    @State private var isGoogleLoading = false
    @State private var toastMessage: String?

    var body: some View {
        ZStack(alignment: .bottom) {
            AppColors.canvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    Spacer().frame(height: 36)

                    // Editorial Header
                    VStack(alignment: .leading, spacing: 6) {
                        Text("BerbagiBarang")
                            .font(AppFont.display(30))
                            .foregroundStyle(AppColors.brandGreen)
                        Text(isLogin ? "Masuk ke akun Anda" : "Buat akun baru")
                            .font(AppFont.headline(22))
                            .foregroundStyle(AppColors.ink)
                    }

                    // Segmented Pill Switcher (Masuk / Daftar)
                    HStack(spacing: 4) {
                        modePill("Masuk", active: isLogin) { isLogin = true }
                        modePill("Daftar", active: !isLogin) { isLogin = false }
                    }
                    .padding(4)
                    .background(AppColors.surface, in: Capsule())
                    .overlay(Capsule().stroke(AppColors.hairline, lineWidth: 1))

                    // Google Sign-In with Authentic 4-Color Logo
                    Button {
                        Task { await signInWithGoogle() }
                    } label: {
                        HStack(spacing: 10) {
                            if isGoogleLoading {
                                ProgressView()
                                Text("Membuka Google...")
                            } else {
                                GoogleLogoMark(size: 20)
                                Text("Lanjutkan dengan Google")
                            }
                        }
                        .font(AppFont.bodyMedium(15))
                        .foregroundStyle(AppColors.ink)
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(AppColors.surface, in: Capsule())
                        .overlay(Capsule().stroke(AppColors.outline, lineWidth: 1))
                    }
                    .disabled(isLoading || isGoogleLoading)
                    .buttonStyle(.plain)

                    // Divider
                    HStack(spacing: 12) {
                        Rectangle().fill(AppColors.hairline).frame(height: 1)
                        Text("atau")
                            .font(AppFont.caption(12))
                            .foregroundStyle(AppColors.mutedInk)
                        Rectangle().fill(AppColors.hairline).frame(height: 1)
                    }

                    if !isLogin {
                        authField(placeholder: "Nama lengkap", text: $fullName)
                    }

                    authField(placeholder: "Email", text: $email, keyboard: .emailAddress)

                    // Password Field
                    HStack {
                        Group {
                            if showPassword {
                                TextField("Password", text: $password)
                            } else {
                                SecureField("Password", text: $password)
                            }
                        }
                        .font(AppFont.body(15))
                        .foregroundStyle(AppColors.ink)
                        .textInputAutocapitalization(.never)

                        Button { showPassword.toggle() } label: {
                            Image(systemName: showPassword ? "eye.slash" : "eye")
                                .foregroundStyle(AppColors.mutedInk)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 16)
                    .frame(height: 52)
                    .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))

                    Button {
                        Task { await submitEmailAuth() }
                    } label: {
                        HStack(spacing: 8) {
                            if isLoading { ProgressView().tint(AppColors.onPrimaryButton) }
                            Text(isLogin ? "Masuk" : "Buat Akun")
                        }
                        .font(AppFont.titleBold(15))
                        .foregroundStyle(AppColors.onPrimaryButton)
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(AppColors.primaryButton, in: Capsule())
                    }
                    .disabled(isLoading || isGoogleLoading)
                    .padding(.top, 4)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 40)
            }

            if let toastMessage {
                ToastBannerView(message: toastMessage)
                    .padding(.bottom, 24)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
    }

    private func modePill(_ title: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(active ? AppFont.labelBold(14) : AppFont.bodyMedium(14))
                .foregroundStyle(active ? AppColors.onPrimaryButton : AppColors.mutedInk)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .background(active ? AppColors.primaryButton : Color.clear, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func authField(placeholder: String, text: Binding<String>, keyboard: UIKeyboardType = .default) -> some View {
        TextField(placeholder, text: text)
            .font(AppFont.body(15))
            .foregroundStyle(AppColors.ink)
            .keyboardType(keyboard)
            .textInputAutocapitalization(keyboard == .emailAddress ? .never : .words)
            .autocorrectionDisabled(keyboard == .emailAddress)
            .padding(.horizontal, 16)
            .frame(height: 52)
            .background(AppColors.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(AppColors.hairline, lineWidth: 1))
    }

    private func signInWithGoogle() async {
        isGoogleLoading = true
        defer { isGoogleLoading = false }
        do {
            try await SupabaseManager.client.auth.signInWithOAuth(
                provider: .google,
                redirectTo: AppConfig.oauthRedirectURL
            )
        } catch {
            showToast(FriendlyError.format(error, fallback: "Login Google dibatalkan atau gagal."))
        }
    }

    private func submitEmailAuth() async {
        let cleanEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanEmail.isEmpty, password.count >= 6 else {
            showToast("Masukkan email valid dan password minimal 6 karakter.")
            return
        }
        isLoading = true
        defer { isLoading = false }
        do {
            if isLogin {
                try await SupabaseManager.client.auth.signIn(email: cleanEmail, password: password)
            } else {
                let cleanName = fullName.trimmingCharacters(in: .whitespacesAndNewlines)
                try await SupabaseManager.client.auth.signUp(
                    email: cleanEmail,
                    password: password,
                    data: cleanName.isEmpty ? nil : ["full_name": .string(cleanName)]
                )
                showToast("Akun berhasil dibuat! Silakan masuk jika perlu konfirmasi email.")
            }
        } catch {
            showToast(FriendlyError.format(error))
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
