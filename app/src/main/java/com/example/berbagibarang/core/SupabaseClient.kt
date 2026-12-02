package com.example.berbagibarang.core

import com.example.berbagibarang.BuildConfig
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.ExternalAuthAction
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

val supabase = createSupabaseClient(
    supabaseUrl = BuildConfig.SUPABASE_URL,
    supabaseKey = BuildConfig.SUPABASE_ANON_KEY
) {
    install(Auth) {
        scheme = "berbagibarang"
        host = "login-callback"
        defaultExternalAuthAction = ExternalAuthAction.CustomTabs()
        flowType = FlowType.PKCE
    }
    install(Postgrest)
    install(Storage)
    install(Realtime)
}
