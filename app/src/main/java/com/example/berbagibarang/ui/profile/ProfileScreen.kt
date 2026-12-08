package com.example.berbagibarang.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.ChatRepository
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.ItemRepository
import com.example.berbagibarang.data.VisualSearchRepository
import com.example.berbagibarang.services.BiometricAvailability
import com.example.berbagibarang.services.BiometricLockManager
import com.example.berbagibarang.services.FcmTokenManager
import com.example.berbagibarang.services.findFragmentActivity
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.UnreadRed
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.statusAvailableFg
import com.example.berbagibarang.ui.components.statusPendingFg
import com.example.berbagibarang.ui.theme.BrandGreen
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onOpenChats: () -> Unit = {},
    onItemClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    val user = supabase.auth.currentUserOrNull()
    val meta = user?.userMetadata

    val biometricEnabled by BiometricLockManager.isEnabled.collectAsState()
    val biometricAvailability = remember(context) { BiometricLockManager.checkAvailability(context) }
    val biometricHint = remember(context) { BiometricLockManager.availabilityHint(context) }

    val initialName = meta?.get("full_name")?.jsonPrimitive?.contentOrNull
        ?: meta?.get("name")?.jsonPrimitive?.contentOrNull
        ?: ""
    val avatarUrl = meta?.get("avatar_url")?.jsonPrimitive?.contentOrNull
        ?: meta?.get("picture")?.jsonPrimitive?.contentOrNull

    var name by remember { mutableStateOf(initialName) }
    var saving by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    var myDonations by remember { mutableStateOf<List<Item>>(emptyList()) }
    var myClaims by remember { mutableStateOf<List<Item>>(emptyList()) }
    var myWishlistCount by remember { mutableIntStateOf(0) }
    var unreadChatCount by remember { mutableIntStateOf(0) }
    var selectedItemTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Donasi Saya, 1 = Klaim Saya
    var isLoadingItems by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasLoadedOnce by remember { mutableStateOf(false) }

    fun loadProfileData(showRefreshIndicator: Boolean = false) {
        val uid = user?.id ?: return
        scope.launch {
            if (showRefreshIndicator) isRefreshing = true
            else if (!hasLoadedOnce) isLoadingItems = true

            try {
                runCatching { ItemRepository.fetchItemsByDonor(uid) }
                    .onSuccess { myDonations = it }
                runCatching { ItemRepository.fetchItemsClaimedBy(uid) }
                    .onSuccess { myClaims = it }
                runCatching { VisualSearchRepository.fetchMyWishlists().size }
                    .onSuccess { myWishlistCount = it }
                runCatching { ChatRepository.fetchTotalUnreadCount() }
                    .onSuccess { unreadChatCount = it }
            } finally {
                isLoadingItems = false
                isRefreshing = false
                hasLoadedOnce = true
            }
        }
    }

    LaunchedEffect(user?.id) {
        loadProfileData(showRefreshIndicator = false)
    }

    // Muat ulang otomatis saat kembali dari ItemDetailScreen (mis. setelah edit, hapus, atau konfirmasi klaim)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasLoadedOnce) {
                loadProfileData(showRefreshIndicator = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pendingDonorConfirmCount = remember(myDonations) {
        myDonations.count { it.isPendingConfirmation }
    }
    val pendingClaimCount = remember(myClaims) {
        myClaims.count { it.isPendingConfirmation }
    }

    val initials = remember(name, user?.email) {
        val source = name.ifBlank { user?.email.orEmpty() }.trim()
        source.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "BB" }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface
    )

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.padding(bottom = 84.dp)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { loadProfileData(showRefreshIndicator = true) },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = "Profil",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                // Profile Header Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        if (!avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = "Foto profil",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = BrandGreen,
                                modifier = Modifier.size(58.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = initials,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = name.ifBlank { "Pengguna" },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = user?.email.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Summary Strip (Donasi | Klaim | Wishlist)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProfileStatCell(
                            count = myDonations.size,
                            label = "Donasi",
                            onClick = { selectedItemTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        ProfileStatCell(
                            count = myClaims.size,
                            label = "Klaim",
                            onClick = { selectedItemTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        ProfileStatCell(
                            count = myWishlistCount,
                            label = "Wishlist",
                            onClick = null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Daftar Obrolan Shortcut
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenChats)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Chat,
                                contentDescription = null,
                                tint = BrandGreen
                            )
                            Text(
                                text = "Daftar Obrolan",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (unreadChatCount > 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = UnreadRed
                                ) {
                                    Text(
                                        text = if (unreadChatCount > 99) "99+" else unreadChatCount.toString(),
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Seksi Pengelolaan Barang: Tab "Donasi Saya" & "Klaim Saya"
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Aktivitas Barang",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            ProfileActivityTabPill(
                                label = "Donasi Saya (${myDonations.size})",
                                badgeCount = pendingDonorConfirmCount,
                                selected = selectedItemTab == 0,
                                onClick = { selectedItemTab = 0 },
                                modifier = Modifier.weight(1f)
                            )
                            ProfileActivityTabPill(
                                label = "Klaim Saya (${myClaims.size})",
                                badgeCount = pendingClaimCount,
                                selected = selectedItemTab == 1,
                                onClick = { selectedItemTab = 1 },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    val activeList = if (selectedItemTab == 0) myDonations else myClaims
                    when {
                        isLoadingItems && activeList.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }

                        activeList.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (selectedItemTab == 0) {
                                            Icons.Outlined.Inventory2
                                        } else {
                                            Icons.Outlined.VerifiedUser
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = if (selectedItemTab == 0) {
                                            "Belum ada barang yang didonasikan"
                                        } else {
                                            "Belum ada pengajuan klaim"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = if (selectedItemTab == 0) {
                                            "Unggah barang layak pakai di tab Donasi untuk mulai berbagi."
                                        } else {
                                            "Barang yang kamu ajukan klaim atau terima akan muncul di sini."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                activeList.forEach { item ->
                                    ProfileItemRowCard(
                                        item = item,
                                        isDonationTab = selectedItemTab == 0,
                                        onClick = { onItemClick(item.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Keamanan Biometrik (Opsi Aktifkan/Nonaktifkan + Kunci Sekarang)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Keamanan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = BrandGreen.copy(alpha = 0.14f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Fingerprint,
                                            contentDescription = null,
                                            tint = BrandGreen,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Kunci Biometrik",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = biometricHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Switch(
                                    checked = biometricEnabled,
                                    enabled = biometricAvailability == BiometricAvailability.AVAILABLE || biometricEnabled,
                                    onCheckedChange = { targetEnabled ->
                                        val activity = context.findFragmentActivity()
                                        if (activity == null) {
                                            scope.launch {
                                                snackbar.showSnackbar("Tidak dapat memulai verifikasi biometrik.")
                                            }
                                            return@Switch
                                        }
                                        if (targetEnabled && biometricAvailability != BiometricAvailability.AVAILABLE) {
                                            scope.launch { snackbar.showSnackbar(biometricHint) }
                                            return@Switch
                                        }
                                        BiometricLockManager.authenticate(
                                            activity = activity,
                                            title = if (targetEnabled) "Aktifkan Kunci Biometrik" else "Nonaktifkan Kunci Biometrik",
                                            subtitle = if (targetEnabled) {
                                                "Verifikasi identitas untuk mengaktifkan kunci aplikasi"
                                            } else {
                                                "Verifikasi identitas untuk menonaktifkan kunci aplikasi"
                                            },
                                            onSuccess = {
                                                BiometricLockManager.setEnabled(context, targetEnabled)
                                                scope.launch {
                                                    snackbar.showSnackbar(
                                                        if (targetEnabled) "Kunci biometrik berhasil diaktifkan."
                                                        else "Kunci biometrik dinonaktifkan."
                                                    )
                                                }
                                            },
                                            onError = { msg ->
                                                scope.launch { snackbar.showSnackbar(msg) }
                                            }
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = BrandGreen
                                    )
                                )
                            }

                            if (biometricEnabled) {
                                OutlinedButton(
                                    onClick = { BiometricLockManager.lockNow() },
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Kunci Aplikasi Sekarang", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Edit Nama Tampilan
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Ubah Nama",
                        style = MaterialTheme.typography.titleSmall
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama lengkap") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                saving = true
                                try {
                                    supabase.auth.updateUser {
                                        data = buildJsonObject {
                                            put("full_name", name.trim())
                                        }
                                    }
                                    snackbar.showSnackbar("Profil disimpan.")
                                } catch (e: Exception) {
                                    snackbar.showSnackbar(formatFriendlyError(e, "Gagal menyimpan profil."))
                                } finally {
                                    saving = false
                                }
                            }
                        },
                        enabled = !saving,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("Simpan", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                TextButton(
                    onClick = { showLogoutDialog = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text("Keluar dari akun", fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(104.dp))
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Keluar dari akun?") },
            text = { Text("Anda harus masuk kembali untuk mendonasikan barang atau membuka obrolan.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        scope.launch {
                            FcmTokenManager.unregisterCurrentToken()
                            supabase.auth.signOut()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Keluar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun ProfileStatCell(
    count: Int,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileActivityTabPill(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeCount > 0) {
                Spacer(Modifier.width(5.dp))
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFD97706)
                ) {
                    Text(
                        text = badgeCount.toString(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileItemRowCard(
    item: Item,
    isDonationTab: Boolean,
    onClick: () -> Unit
) {
    val claimerName = item.claimedByName?.takeIf { it.isNotBlank() }
    val statusHint: Pair<String, Color>? = when {
        isDonationTab && item.isPendingConfirmation ->
            "Diajukan oleh ${claimerName ?: "penerima"} • Ketuk untuk konfirmasi" to statusPendingFg()
        isDonationTab && item.isDonated && claimerName != null ->
            "Diterima oleh $claimerName" to statusAvailableFg()
        isDonationTab && item.isAvailable ->
            "Ketuk untuk kelola, edit, atau hapus" to MaterialTheme.colorScheme.onSurfaceVariant
        !isDonationTab && item.isPendingConfirmation ->
            "Menunggu konfirmasi serah terima dari pendonasi" to statusPendingFg()
        !isDonationTab && item.isDonated ->
            "Serah terima selesai dikonfirmasi" to statusAvailableFg()
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = if (item.isPendingConfirmation) {
            BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.5f))
        } else {
            null
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AsyncImage(
                model = item.photoUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(66.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusBadge(
                        isAvailable = item.isAvailable,
                        label = when {
                            item.isDonated -> "Selesai"
                            item.isPendingConfirmation -> "Menunggu"
                            else -> "Tersedia"
                        },
                        isPending = item.isPendingConfirmation
                    )
                }

                Text(
                    text = "${item.category} · ${item.areaLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (statusHint != null) {
                    Text(
                        text = statusHint.first,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (item.isPendingConfirmation) FontWeight.SemiBold else FontWeight.Normal,
                        color = statusHint.second,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Lihat detail",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
