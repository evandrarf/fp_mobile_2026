package com.example.berbagibarang.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.BiometricLockManager
import com.example.berbagibarang.services.FcmTokenManager
import com.example.berbagibarang.services.findFragmentActivity
import com.example.berbagibarang.ui.theme.BrandGreen
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun BiometricLockScreen(
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Cegah tombol Back berinteraksi dengan layar di bawah saat aplikasi terkunci
    BackHandler(enabled = true) {}

    fun triggerPrompt() {
        val activity = context.findFragmentActivity()
        if (activity == null) {
            errorMessage = "Tidak dapat membuka dialog biometrik pada layar ini."
            return
        }
        errorMessage = null
        BiometricLockManager.authenticate(
            activity = activity,
            title = "Buka BerbagiBarang",
            subtitle = "Gunakan sidik jari, wajah, atau PIN perangkat untuk melanjutkan",
            onSuccess = { onUnlocked() },
            onError = { msg -> errorMessage = msg },
            onCancel = {
                errorMessage = "Verifikasi dibatalkan. Ketuk tombol di bawah untuk mencoba lagi."
            }
        )
    }

    LaunchedEffect(Unit) {
        triggerPrompt()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = BrandGreen.copy(alpha = 0.14f),
                border = BorderStroke(1.5.dp, BrandGreen.copy(alpha = 0.35f)),
                modifier = Modifier.size(92.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = "Keamanan Biometrik",
                        tint = BrandGreen,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = "BerbagiBarang Terkunci",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Verifikasi sidik jari, pengenalan wajah, atau PIN perangkat Anda untuk mengakses akun, donasi, dan obrolan.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = { triggerPrompt() },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Buka dengan Biometrik",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        TextButton(
            onClick = {
                scope.launch {
                    BiometricLockManager.unlock()
                    FcmTokenManager.unregisterCurrentToken()
                    supabase.auth.signOut()
                }
            },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Text("Keluar dari akun", fontWeight = FontWeight.SemiBold)
        }
    }
}
