package com.example.berbagibarang.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.ui.auth.AuthScreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus

@Composable
fun AppRoot() {
    val status by supabase.auth.sessionStatus.collectAsState()
    when (status) {
        is SessionStatus.Authenticated -> MainShell()
        is SessionStatus.NotAuthenticated -> AuthScreen()
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}