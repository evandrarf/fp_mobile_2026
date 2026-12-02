package com.example.berbagibarang.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.RealtimeNotificationManager
import com.example.berbagibarang.ui.auth.AuthScreen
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
    val status by supabase.auth.sessionStatus.collectAsState()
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
                RealtimeNotificationManager.stop()
            }
            else -> Unit
        }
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
            RootDestination.MAIN -> MainShell()
            RootDestination.AUTH -> AuthScreen()
        }
    }
}
