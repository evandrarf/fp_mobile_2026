import Foundation
import LocalAuthentication

enum BiometricAuthError: LocalizedError {
    case cancelled
    case message(String)

    var errorDescription: String? {
        switch self {
        case .cancelled:
            return "Verifikasi dibatalkan."
        case .message(let text):
            return text
        }
    }
}

/// Mengelola keamanan Biometrik iOS (Face ID, Touch ID, + fallback Kode Sandi perangkat).
/// Menggunakan jeda 15 detik di background agar transisi sementara ke Kamera / Galeri tidak memicu kunci ulang.
@MainActor
final class BiometricAuthManager: ObservableObject {
    static let shared = BiometricAuthManager()

    private static let enabledKey = "biometric_lock_enabled"
    private static let backgroundGraceSeconds: TimeInterval = 15

    @Published private(set) var isEnabled: Bool
    @Published private(set) var isLocked: Bool
    @Published private(set) var isAvailable: Bool = false
    @Published private(set) var biometryType: LABiometryType = .none

    private var backgroundedAt: Date?

    private init() {
        let saved = UserDefaults.standard.bool(forKey: Self.enabledKey)
        self.isEnabled = saved
        self.isLocked = saved
        refreshAvailability()
    }

    var biometryDisplayName: String {
        switch biometryType {
        case .faceID:
            return "Face ID"
        case .touchID:
            return "Touch ID"
        case .opticID:
            return "Optic ID"
        default:
            return "Kode Sandi Perangkat"
        }
    }

    var biometrySystemImage: String {
        switch biometryType {
        case .faceID:
            return "faceid"
        case .touchID:
            return "touchid"
        case .opticID:
            return "opticid"
        default:
            return "lock.shield"
        }
    }

    var availabilityHint: String {
        if isAvailable {
            return "Lindungi akses aplikasi dengan \(biometryDisplayName) atau kode sandi perangkat."
        }
        return "Perangkat belum mengaktifkan Face ID, Touch ID, atau kode sandi layar."
    }

    func refreshAvailability() {
        let context = LAContext()
        var error: NSError?
        let canAuth = context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error)
        self.isAvailable = canAuth
        self.biometryType = context.biometryType
    }

    func setEnabled(_ enabled: Bool) {
        UserDefaults.standard.set(enabled, forKey: Self.enabledKey)
        isEnabled = enabled
        if !enabled {
            isLocked = false
            backgroundedAt = nil
        }
    }

    func lockNow() {
        if isEnabled {
            isLocked = true
        }
    }

    func unlock() {
        isLocked = false
        backgroundedAt = nil
    }

    func onAppBackgrounded() {
        if isEnabled {
            backgroundedAt = Date()
        }
    }

    func onAppForegrounded(isAuthenticated: Bool) {
        refreshAvailability()
        guard isAuthenticated, isEnabled, let stoppedAt = backgroundedAt else { return }
        let elapsed = Date().timeIntervalSince(stoppedAt)
        backgroundedAt = nil
        if elapsed >= Self.backgroundGraceSeconds {
            isLocked = true
        }
    }

    func authenticate(reason: String) async -> Result<Void, BiometricAuthError> {
        let context = LAContext()
        context.localizedCancelTitle = "Batal"

        var evalError: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &evalError) else {
            self.isAvailable = false
            return .failure(.message(availabilityHint))
        }
        self.isAvailable = true
        self.biometryType = context.biometryType

        do {
            let ok = try await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)
            return ok ? .success(()) : .failure(.message("Verifikasi gagal. Coba lagi."))
        } catch let laError as LAError {
            switch laError.code {
            case .userCancel, .appCancel, .systemCancel:
                return .failure(.cancelled)
            case .biometryLockout:
                return .failure(.message("Terlalu banyak percobaan gagal. Gunakan kode sandi perangkat."))
            case .biometryNotEnrolled, .passcodeNotSet:
                return .failure(.message("Belum ada biometrik atau kode sandi yang terdaftar di perangkat ini."))
            case .biometryNotAvailable:
                return .failure(.message("Akses \(biometryDisplayName) tidak diizinkan. Aktifkan di Pengaturan iOS."))
            default:
                return .failure(.message("Verifikasi biometrik gagal. Silakan coba lagi."))
            }
        } catch {
            return .failure(.message(error.localizedDescription))
        }
    }
}
