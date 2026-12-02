import Supabase
import SwiftUI

@main
struct BerbagiBarangApp: App {
    @StateObject private var authState = AuthStateModel()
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
                    MainShellView(userId: uid)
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
