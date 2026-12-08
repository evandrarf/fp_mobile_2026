package com.example.berbagibarang.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.BiometricLockManager
import com.example.berbagibarang.services.RealtimeNotificationManager
import com.example.berbagibarang.ui.auth.AuthScreen
import com.example.berbagibarang.ui.auth.BiometricLockScreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.delay

private enum class RootDestination {
    SPLASH,
    MAIN,
    AUTH
}

@Composable
fun AppRoot() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val status by supabase.auth.sessionStatus.collectAsState()
    val biometricEnabled by BiometricLockManager.isEnabled.collectAsState()
    val biometricLocked by BiometricLockManager.isLocked.collectAsState()
    var hasAuthenticatedSession by rememberSaveable { mutableStateOf(false) }
    var splashMinTimeDone by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!splashMinTimeDone) {
            delay(950)
            splashMinTimeDone = true
        }
    }

    LaunchedEffect(status) {
        when (status) {
            is SessionStatus.Authenticated -> hasAuthenticatedSession = true
            is SessionStatus.NotAuthenticated -> {
                hasAuthenticatedSession = false
                BiometricLockManager.unlock()
                RealtimeNotificationManager.stop()
            }
            else -> Unit
        }
    }

    // Kunci otomatis saat kembali dari background >= 15 detik (aman dari transisi sementara ke Kamera/Galeri)
    DisposableEffect(lifecycleOwner, hasAuthenticatedSession) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> BiometricLockManager.onAppBackgrounded()
                Lifecycle.Event.ON_START -> BiometricLockManager.onAppForegrounded(hasAuthenticatedSession)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val destination = when {
        !splashMinTimeDone -> RootDestination.SPLASH

        // Pertahankan MainShell saat sesi hanya sedang refresh/resume (mis. selesai dari kamera/galeri)
        status is SessionStatus.Authenticated ||
            (hasAuthenticatedSession && status !is SessionStatus.NotAuthenticated) -> RootDestination.MAIN

        status is SessionStatus.NotAuthenticated -> RootDestination.AUTH

        else -> RootDestination.SPLASH
    }

    Crossfade(
        targetState = destination,
        animationSpec = tween(durationMillis = 320),
        label = "root_transition"
    ) { target ->
        when (target) {
            RootDestination.SPLASH -> SplashScreen()
            RootDestination.MAIN -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    MainShell()
                    AnimatedVisibility(
                        visible = biometricEnabled && biometricLocked,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(220))
                    ) {
                        BiometricLockScreen(
                            onUnlocked = { BiometricLockManager.unlock() }
                        )
                    }
                }
            }
            RootDestination.AUTH -> AuthScreen()
        }
    }
}
