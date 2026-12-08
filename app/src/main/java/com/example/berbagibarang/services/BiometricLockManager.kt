package com.example.berbagibarang.services

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BiometricAvailability {
    AVAILABLE,
    NONE_ENROLLED,
    UNAVAILABLE
}

/**
 * Mengelola keamanan Biometrik Android (Sidik Jari, Face Unlock, + fallback PIN/Pola perangkat).
 * Menggunakan jeda 15 detik di background agar transisi sementara ke Kamera / Galeri tidak memicu kunci ulang.
 */
object BiometricLockManager {
    private const val PREFS_NAME = "berbagibarang_security"
    private const val KEY_ENABLED = "biometric_lock_enabled"
    private const val BACKGROUND_LOCK_GRACE_MS = 15_000L

    // BIOMETRIC_WEAK | DEVICE_CREDENTIAL didukung resmi di API 24-35 pada androidx.biometric:1.1.0
    private const val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    private var initialized = false
    private var backgroundedAtMs: Long? = null

    private val _isEnabled = MutableStateFlow(false)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        _isEnabled.value = enabled
        _isLocked.value = enabled
        initialized = true
    }

    fun checkAvailability(context: Context): BiometricAvailability {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(ALLOWED_AUTHENTICATORS)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
            else -> BiometricAvailability.UNAVAILABLE
        }
    }

    fun availabilityHint(context: Context): String = when (checkAvailability(context)) {
        BiometricAvailability.AVAILABLE ->
            "Lindungi akses aplikasi dengan sidik jari, wajah, atau PIN perangkat."
        BiometricAvailability.NONE_ENROLLED ->
            "Belum ada sidik jari, pengenalan wajah, atau kunci layar terdaftar di perangkat ini."
        BiometricAvailability.UNAVAILABLE ->
            "Perangkat ini tidak mendukung autentikasi biometrik atau kunci layar."
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        _isEnabled.value = enabled
        if (!enabled) {
            _isLocked.value = false
            backgroundedAtMs = null
        }
    }

    fun lockNow() {
        if (_isEnabled.value) {
            _isLocked.value = true
        }
    }

    fun unlock() {
        _isLocked.value = false
        backgroundedAtMs = null
    }

    fun onAppBackgrounded() {
        if (_isEnabled.value) {
            backgroundedAtMs = SystemClock.elapsedRealtime()
        }
    }

    fun onAppForegrounded(isAuthenticated: Boolean) {
        if (!isAuthenticated || !_isEnabled.value) return
        val stoppedAt = backgroundedAtMs ?: return
        val elapsed = SystemClock.elapsedRealtime() - stoppedAt
        backgroundedAtMs = null
        if (elapsed >= BACKGROUND_LOCK_GRACE_MS) {
            _isLocked.value = true
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onCancel: () -> Unit = {}
    ) {
        val availability = checkAvailability(activity)
        if (availability != BiometricAvailability.AVAILABLE) {
            onError(availabilityHint(activity))
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED -> onCancel()

                    BiometricPrompt.ERROR_LOCKOUT,
                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
                        onError("Terlalu banyak percobaan gagal. Coba lagi beberapa saat lagi.")

                    else -> onError(errString.toString().ifBlank { "Verifikasi biometrik gagal." })
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // Sistem sudah menampilkan feedback gagal langsung di dialog biometrik
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .build()

        runCatching {
            prompt.authenticate(promptInfo)
        }.onFailure { err ->
            onError(err.message ?: "Tidak dapat membuka dialog biometrik.")
        }
    }
}

fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? FragmentActivity
}
