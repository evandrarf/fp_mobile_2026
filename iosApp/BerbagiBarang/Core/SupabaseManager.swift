import Foundation
import Supabase

enum SupabaseManager {
    static let client = SupabaseClient(
        supabaseURL: AppConfig.supabaseURL,
        supabaseKey: AppConfig.supabaseAnonKey,
        options: SupabaseClientOptions(
            auth: .init(
                redirectToURL: AppConfig.oauthRedirectURL,
                flowType: .pkce,
                autoRefreshToken: true
            )
        )
    )
}
