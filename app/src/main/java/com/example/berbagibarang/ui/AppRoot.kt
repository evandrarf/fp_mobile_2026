package com.example.berbagibarang.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.RealtimeNotificationManager
import com.example.berbagibarang.ui.auth.AuthScreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus

@Composable
fun AppRoot() {
    val status by supabase.auth.sessionStatus.collectAsState()
    var hasAuthenticatedSession by rememberSaveable { mutableStateOf(false) }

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

    when {
        // Pertahankan MainShell saat sesi hanya sedang refresh/resume (mis. selesai dari kamera/galeri)
        status is SessionStatus.Authenticated ||
            (hasAuthenticatedSession && status !is SessionStatus.NotAuthenticated) -> MainShell()

        status is SessionStatus.NotAuthenticated -> AuthScreen()

        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}
