import Supabase
import SwiftUI

@main
struct BerbagiBarangApp: App {
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var authState = AuthStateModel()
    @ObservedObject private var biometricAuth = BiometricAuthManager.shared
    @State private var splashMinTimeDone = false

    private var showSplash: Bool {
        !splashMinTimeDone || authState.isInitializing
    }

    var body: some Scene {
        WindowGroup {
            ZStack {
                if showSplash {
                    SplashView()
                        .transition(.opacity)
                } else if let uid = authState.userId {
                    ZStack {
                        MainShellView(userId: uid)
                        if biometricAuth.isEnabled && biometricAuth.isLocked {
                            BiometricLockView()
                                .transition(.opacity)
                        }
                    }
                    .animation(.easeInOut(duration: 0.22), value: biometricAuth.isLocked)
                    .transition(.opacity)
                } else {
                    AuthView()
                        .transition(.opacity)
                }
            }
            .animation(.easeInOut(duration: 0.32), value: showSplash)
            .animation(.easeInOut(duration: 0.25), value: authState.userId)
            .task {
                if !splashMinTimeDone {
                    try? await Task.sleep(nanoseconds: 950_000_000)
                    splashMinTimeDone = true
                }
            }
            .onChange(of: scenePhase) { _, phase in
                switch phase {
                case .background:
                    biometricAuth.onAppBackgrounded()
                case .active:
                    biometricAuth.onAppForegrounded(isAuthenticated: authState.userId != nil)
                default:
                    break
                }
            }
            .onOpenURL { url in
                SupabaseManager.client.handle(url)
            }
        }
    }
}

@MainActor
final class AuthStateModel: ObservableObject {
    @Published var userId: String?
    @Published var isInitializing = true

    private var authTask: Task<Void, Never>?

    init() {
        authTask = Task {
            if let session = try? await SupabaseManager.client.auth.session {
                self.userId = session.user.id.uuidString.lowercased()
            }
            self.isInitializing = false

            for await (event, session) in SupabaseManager.client.auth.authStateChanges {
                switch event {
                case .signedIn, .initialSession, .tokenRefreshed, .userUpdated:
                    if let session {
                        self.userId = session.user.id.uuidString.lowercased()
                    }
                case .signedOut:
                    self.userId = nil
                    BiometricAuthManager.shared.unlock()
                    NotificationService.shared.stopListening()
                default:
                    break
                }
            }
        }
    }

    deinit {
        authTask?.cancel()
    }
}
