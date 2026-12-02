package com.example.berbagibarang.services

import android.util.Log
import com.example.berbagibarang.core.supabase
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object FcmTokenManager {
    private const val TAG = "FcmTokenManager"

    @Serializable
    private data class UpsertFcmTokenParams(
        @SerialName("p_token") val token: String,
        @SerialName("p_platform") val platform: String = "android"
    )

    @Serializable
    private data class DeleteFcmTokenParams(
        @SerialName("p_token") val token: String
    )

    /** Mengambil token FCM perangkat saat ini dan menyimpannya ke Supabase untuk pengguna aktif. */
    suspend fun syncCurrentToken() {
        if (supabase.auth.currentUserOrNull() == null) return
        val token = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        if (token.isNullOrBlank()) return
        saveTokenForCurrentUser(token)
    }

    /** Menyimpan token FCM tertentu ke tabel user_fcm_tokens lewat RPC aman (mendukung ganti akun di 1 HP). */
    suspend fun saveTokenForCurrentUser(token: String) {
        if (token.isBlank()) return
        if (supabase.auth.currentUserOrNull() == null) return
        runCatching {
            supabase.postgrest.rpc(
                function = "upsert_fcm_token",
                parameters = UpsertFcmTokenParams(token = token, platform = "android")
            )
        }.onFailure { err ->
            Log.w(TAG, "Gagal sinkronisasi token FCM: ${err.message}")
        }
    }

    /** Menghapus token perangkat saat logout agar akun lama tidak lagi menerima push di HP ini. */
    suspend fun unregisterCurrentToken() {
        if (supabase.auth.currentUserOrNull() == null) return
        val token = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
        if (token.isNullOrBlank()) return
        runCatching {
            supabase.postgrest.rpc(
                function = "delete_fcm_token",
                parameters = DeleteFcmTokenParams(token = token)
            )
        }.onFailure { err ->
            Log.w(TAG, "Gagal menghapus token FCM: ${err.message}")
        }
    }
}
