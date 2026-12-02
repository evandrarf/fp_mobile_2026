import Supabase
import SwiftUI

@main
struct BerbagiBarangApp: App {
    @StateObject private var authState = AuthStateModel()

    var body: some Scene {
        WindowGroup {
            Group {
                if authState.isInitializing {
                    ZStack {
                        AppColors.canvas.ignoresSafeArea()
                        ProgressView()
                    }
                } else if let uid = authState.userId {
                    MainShellView(userId: uid)
                } else {
                    AuthView()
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
