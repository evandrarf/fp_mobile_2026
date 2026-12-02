package com.example.berbagibarang.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.berbagibarang.ui.theme.AlertRed
import com.example.berbagibarang.ui.theme.BrandGreen
import com.example.berbagibarang.ui.theme.BrandGreenContainer
import com.example.berbagibarang.ui.theme.BrandGreenOnContainer
import com.example.berbagibarang.ui.theme.DarkPendingAmberBg
import com.example.berbagibarang.ui.theme.DarkPendingAmberFg
import com.example.berbagibarang.ui.theme.PendingAmberBg
import com.example.berbagibarang.ui.theme.PendingAmberFg
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

val StatusAvailableBg = BrandGreenContainer
val StatusAvailableFg = BrandGreenOnContainer
val StatusAvailableDot = BrandGreen
val StatusPendingBg = PendingAmberBg
val StatusPendingFg = PendingAmberFg
val StatusPendingDot = Color(0xFFF59E0B)
val StatusDonatedBg = Color(0xFFE5E5EA)
val StatusDonatedFg = Color(0xFF6E6E73)
val StatusDonatedDot = Color(0xFF8E8E93)
val UnreadRed = AlertRed
val WhatsAppGreen = BrandGreen

@Composable
fun statusAvailableBg(): Color = MaterialTheme.colorScheme.secondaryContainer

@Composable
fun statusAvailableFg(): Color = MaterialTheme.colorScheme.onSecondaryContainer

@Composable
fun statusPendingBg(): Color = if (isSystemInDarkTheme()) DarkPendingAmberBg else PendingAmberBg

@Composable
fun statusPendingFg(): Color = if (isSystemInDarkTheme()) DarkPendingAmberFg else PendingAmberFg

fun categoryIcon(category: String): ImageVector = when (category.trim().lowercase()) {
    "semua" -> Icons.Default.Apps
    "pakaian" -> Icons.Default.Checkroom
    "elektronik" -> Icons.Default.Devices
    "buku" -> Icons.AutoMirrored.Filled.MenuBook
    "perabot" -> Icons.Default.Chair
    else -> Icons.Default.Category
}

fun formatFriendlyError(error: Throwable?, fallback: String = "Terjadi kesalahan. Silakan coba lagi."): String {
    val raw = error?.message.orEmpty()
    if (raw.isBlank()) return fallback
    val lower = raw.lowercase()
    return when {
        "pgrst205" in lower || "could not find the table" in lower ->
            "Data belum siap di server. Mohon coba beberapa saat lagi."
        "pgrst202" in lower || "could not find the function" in lower ->
            "Fitur ini belum aktif di server. Mohon coba beberapa saat lagi."
        "invalid login credentials" in lower ->
            "Email atau password salah. Periksa kembali akun Anda."
        "email not confirmed" in lower ->
            "Email belum dikonfirmasi. Cek kotak masuk email Anda."
        "user already registered" in lower ->
            "Email ini sudah terdaftar. Silakan masuk."
        "provider is not enabled" in lower || "unsupported provider" in lower ->
            "Login Google belum diaktifkan di konfigurasi server."
        "unable to resolve host" in lower || "failed to connect" in lower || "timeout" in lower ->
            "Tidak dapat terhubung ke server. Periksa koneksi internet Anda."
        "row-level security" in lower || "42501" in lower ->
            "Anda tidak memiliki izin untuk aksi ini."
        else -> {
            val sanitized = raw
                .substringBefore("\nURL:")
                .substringBefore("URL:")
                .substringBefore("Headers:")
                .trim()
            if (sanitized.isBlank()) fallback else sanitized.take(180)
        }
    }
}

/**
 * Pill badge solid ala Dribbble (#24A841 untuk Tersedia, amber untuk Menunggu, netral untuk Selesai).
 */
@Composable
fun StatusBadge(
    isAvailable: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    isPending: Boolean = label.contains("Menunggu", ignoreCase = true)
) {
    val bg = when {
        isPending -> Color(0xFFD97706)
        isAvailable -> BrandGreen
        else -> Color(0xFF3A3A3C)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun CategoryBadge(
    category: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Text(
            text = category,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun SimilarityBadge(
    percent: Int,
    modifier: Modifier = Modifier
) {
    val bg = when {
        percent >= 78 -> BrandGreen
        percent >= 72 -> Color(0xFF000000)
        else -> Color(0xFFD97706)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = "$percent% Cocok",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun ShimmerDonationCard(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translate by transition.animateFloat(
        initialValue = 0f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerOffset"
    )
    val baseShimmer = MaterialTheme.colorScheme.surface
    val highlightShimmer = MaterialTheme.colorScheme.outlineVariant
    val shimmerColors = listOf(
        baseShimmer,
        highlightShimmer,
        baseShimmer
    )
    val brush = Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(translate - 300f, 0f),
        end = Offset(translate, 220f)
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(brush)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(brush)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.25f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(brush)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth(0.4f)
                .height(13.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(brush)
        )
    }
}

@Composable
fun FriendlyErrorCard(
    title: String,
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("Coba Lagi")
                }
            }
        }
    }
}

fun formatIsoDateIndonesian(rawIso: String?): String? {
    if (rawIso.isNullOrBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        try {
            val parser = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = parser.parse(rawIso) ?: continue
            val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
            return formatter.format(parsed)
        } catch (_: Exception) {
            // Coba format berikutnya
        }
    }
    return rawIso.take(10)
}
