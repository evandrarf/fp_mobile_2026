package com.example.berbagibarang.ui.search

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.SimilarItem
import com.example.berbagibarang.data.VisualSearchRepository
import com.example.berbagibarang.data.Wishlist
import com.example.berbagibarang.data.WishlistMatch
import com.example.berbagibarang.services.DistanceUtils
import com.example.berbagibarang.services.GeminiEmbeddingService
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.UserCoordinates
import com.example.berbagibarang.ui.components.CategoryBadge
import com.example.berbagibarang.ui.components.FriendlyErrorCard
import com.example.berbagibarang.ui.components.SimilarityBadge
import com.example.berbagibarang.ui.components.StatusBadge
import com.example.berbagibarang.ui.components.categoryIcon
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.formatIsoDateIndonesian
import com.example.berbagibarang.ui.theme.BrandPrimary
import com.example.berbagibarang.ui.theme.BrandPrimaryDark
import com.example.berbagibarang.ui.theme.BrandSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val CATEGORY_ALL = "Semua"

private data class MatchStrictness(val label: String, val threshold: Double)

private val matchStrictnessOptions = listOf(
    MatchStrictness("Lebih Luas", 0.68),
    MatchStrictness("Seimbang", 0.72),
    MatchStrictness("Sangat Mirip", 0.78)
)

@Composable
fun VisualSearchScreen(
    onItemClick: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val locationService = remember(context) { LocationService(context) }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var userLocation by remember { mutableStateOf<UserCoordinates?>(null) }

    // State Tab 1: Cari dengan Foto (disimpan dengan rememberSaveable agar aman saat balik dari kamera/galeri)
    var queryPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var queryPhotoUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val queryPhotoFile = queryPhotoPath?.let { File(it) }
    val queryPhotoUri = queryPhotoUriString?.let { Uri.parse(it) }
    var queryText by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(CATEGORY_ALL) }
    var onlyAvailable by rememberSaveable { mutableStateOf(true) }
    var matchThreshold by rememberSaveable { mutableDoubleStateOf(0.72) }

    var isSearching by remember { mutableStateOf(false) }
    var searchStage by remember { mutableStateOf("") }
    var hasSearched by remember { mutableStateOf(false) }
    var detectedLabel by remember { mutableStateOf<String?>(null) }
    var detectedCategory by remember { mutableStateOf<String?>(null) }
    var searchResults by remember { mutableStateOf<List<SimilarItem>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }

    // State Tab 2: Smart Wishlist
    var wishlists by remember { mutableStateOf<List<Wishlist>>(emptyList()) }
    var wishlistMatches by remember { mutableStateOf<List<WishlistMatch>>(emptyList()) }
    var isLoadingWishlists by remember { mutableStateOf(false) }
    var wishlistError by remember { mutableStateOf<String?>(null) }
    var showAddWishlistDialog by remember { mutableStateOf(false) }
    var wishlistToDelete by remember { mutableStateOf<Wishlist?>(null) }

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    // ---------- Kamera & Galeri ----------
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val searchCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok && pendingCameraPath != null) {
            queryPhotoPath = pendingCameraPath
            queryPhotoUriString = null
        }
    }
    val searchGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            queryPhotoUriString = uri.toString()
            queryPhotoPath = null
        }
    }

    fun launchSearchCamera() {
        val file = File(context.cacheDir, "visual_query_${System.currentTimeMillis()}.jpg")
        pendingCameraPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        searchCameraLauncher.launch(uri)
    }

    // ---------- Muat Wishlist & Rekomendasi ----------
    fun loadWishlistsAndMatches() {
        scope.launch {
            isLoadingWishlists = true
            wishlistError = null
            try {
                wishlists = VisualSearchRepository.fetchMyWishlists()
                wishlistMatches = if (wishlists.isNotEmpty()) {
                    VisualSearchRepository.fetchWishlistMatches(matchThreshold = 0.72)
                } else {
                    emptyList()
                }
            } catch (e: Exception) {
                wishlistError = formatFriendlyError(e, "Gagal memuat Smart Wishlist.")
            } finally {
                isLoadingWishlists = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (locationService.hasLocationPermission()) {
            runCatching { locationService.getCurrentCoordinates() }
                .onSuccess { userLocation = it }
        }
        loadWishlistsAndMatches()
    }

    // ---------- Aksi Pencarian Pintar ----------
    fun runVisualSearch(overrideThreshold: Double? = null) {
        val hasPhoto = queryPhotoFile != null || queryPhotoUri != null
        val cleanText = queryText.trim()
        if (!hasPhoto && cleanText.isEmpty()) {
            showMessage("Ambil/pilih foto barang atau ketik kata pencarian dulu.")
            return
        }

        val activeThreshold = overrideThreshold ?: matchThreshold
        if (overrideThreshold != null) {
            matchThreshold = overrideThreshold
        }

        scope.launch {
            isSearching = true
            searchError = null
            hasSearched = true
            detectedLabel = null
            detectedCategory = null
            try {
                val imageBytes = if (hasPhoto) {
                    searchStage = "Menyiapkan foto..."
                    withContext(Dispatchers.Default) {
                        when {
                            queryPhotoFile != null -> ImageUtils.compress(queryPhotoFile!!, maxSide = 768, quality = 75)
                            queryPhotoUri != null -> ImageUtils.compressUri(context, queryPhotoUri!!, maxSide = 768, quality = 75)
                            else -> null
                        }
                    }
                } else null

                searchStage = if (imageBytes != null) "Mengenali barang dari foto..." else "Memahami pencarianmu..."
                val query = GeminiEmbeddingService.buildSearchQuery(
                    imageBytes = imageBytes,
                    text = cleanText.takeIf { it.isNotEmpty() }
                )
                detectedLabel = query.detectedItemName
                detectedCategory = query.detectedCategory

                searchStage = "Mencari barang paling cocok..."
                val categoryFilter = selectedCategory.takeIf { it != CATEGORY_ALL }
                searchResults = VisualSearchRepository.searchSimilarItems(
                    embedding = query.vector,
                    matchThreshold = activeThreshold,
                    matchCount = 20,
                    onlyAvailable = onlyAvailable,
                    filterCategory = categoryFilter
                )
            } catch (e: Exception) {
                searchResults = emptyList()
                searchError = formatFriendlyError(e, "Gagal melakukan pencarian barang.")
            } finally {
                isSearching = false
                searchStage = ""
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
        ) {
            // Modern Rounded Header + Segmented Pill Tabs
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp,
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.linearGradient(listOf(BrandPrimaryDark, BrandPrimary))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Cari Pintar",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Temukan barang serupa lewat foto atau wishlist",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (selectedTab == 1) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                IconButton(onClick = { loadWishlistsAndMatches() }) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Muat ulang",
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Pill Tab Switcher
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            SearchTabPill(
                                label = "Cari Foto",
                                icon = Icons.Default.ImageSearch,
                                selected = selectedTab == 0,
                                badgeCount = 0,
                                onClick = { selectedTab = 0 },
                                modifier = Modifier.weight(1f)
                            )
                            SearchTabPill(
                                label = "Wishlist",
                                icon = Icons.Default.Favorite,
                                selected = selectedTab == 1,
                                badgeCount = wishlistMatches.size,
                                onClick = {
                                    selectedTab = 1
                                    loadWishlistsAndMatches()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> VisualSearchTabContent(
                    queryPhotoModel = queryPhotoFile ?: queryPhotoUri,
                    queryText = queryText,
                    onQueryTextChange = { queryText = it },
                    selectedCategory = selectedCategory,
                    onCategoryChange = { selectedCategory = it },
                    onlyAvailable = onlyAvailable,
                    onToggleOnlyAvailable = { onlyAvailable = !onlyAvailable },
                    matchThreshold = matchThreshold,
                    onThresholdChange = { matchThreshold = it },
                    isSearching = isSearching,
                    searchStage = searchStage,
                    hasSearched = hasSearched,
                    detectedLabel = detectedLabel,
                    detectedCategory = detectedCategory,
                    searchResults = searchResults,
                    searchError = searchError,
                    userLocation = userLocation,
                    onTakePhoto = { launchSearchCamera() },
                    onPickGallery = { searchGalleryLauncher.launch("image/*") },
                    onClearPhoto = {
                        queryPhotoPath = null
                        queryPhotoUriString = null
                    },
                    onRunSearch = { runVisualSearch() },
                    onRetryRelaxed = { runVisualSearch(overrideThreshold = 0.68) },
                    onItemClick = onItemClick
                )

                1 -> SmartWishlistTabContent(
                    wishlists = wishlists,
                    matches = wishlistMatches,
                    isLoading = isLoadingWishlists,
                    errorMessage = wishlistError,
                    userLocation = userLocation,
                    onAddWishlistClick = { showAddWishlistDialog = true },
                    onRefresh = { loadWishlistsAndMatches() },
                    onDeleteWishlistClick = { wishlistToDelete = it },
                    onItemClick = onItemClick
                )
            }
        }
    }

    if (showAddWishlistDialog) {
        AddWishlistDialog(
            onDismiss = { showAddWishlistDialog = false },
            onCreated = { createdTitle ->
                showAddWishlistDialog = false
                showMessage("Wishlist \"$createdTitle\" berhasil disimpan!")
                loadWishlistsAndMatches()
            },
            onError = { err -> showMessage(err) }
        )
    }

    wishlistToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { wishlistToDelete = null },
            title = { Text("Hapus Wishlist") },
            text = { Text("Hapus \"${target.title}\" dari daftar Wishlist Anda?") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.id
                        wishlistToDelete = null
                        scope.launch {
                            try {
                                VisualSearchRepository.deleteWishlist(id)
                                showMessage("Wishlist dihapus.")
                                loadWishlistsAndMatches()
                            } catch (e: Exception) {
                                showMessage(formatFriendlyError(e, "Gagal menghapus wishlist."))
                            }
                        }
                    }
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { wishlistToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun SearchTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(11.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 2.dp else 0.dp
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BadgedBox(
                badge = {
                    if (badgeCount > 0) {
                        Badge { Text(badgeCount.toString()) }
                    }
                }
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VisualSearchTabContent(
    queryPhotoModel: Any?,
    queryText: String,
    onQueryTextChange: (String) -> Unit,
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    onlyAvailable: Boolean,
    onToggleOnlyAvailable: () -> Unit,
    matchThreshold: Double,
    onThresholdChange: (Double) -> Unit,
    isSearching: Boolean,
    searchStage: String,
    hasSearched: Boolean,
    detectedLabel: String?,
    detectedCategory: String?,
    searchResults: List<SimilarItem>,
    searchError: String?,
    userLocation: UserCoordinates?,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    onClearPhoto: () -> Unit,
    onRunSearch: () -> Unit,
    onRetryRelaxed: () -> Unit,
    onItemClick: (String) -> Unit
) {
    val filterCategories = remember { listOf(CATEGORY_ALL) + Item.CATEGORIES }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Kartu Input Foto & Deskripsi
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (queryPhotoModel != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(195.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            AsyncImage(
                                model = queryPhotoModel,
                                contentDescription = "Foto referensi pencarian",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .clickable { onClearPhoto() }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Hapus foto",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(18.dp)
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                                .padding(vertical = 18.dp, horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.CameraAlt,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Foto barang yang sedang kamu cari",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Atau ketik nama barang di kolom bawah",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onTakePhoto,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (queryPhotoModel == null) "Kamera" else "Foto Ulang")
                        }
                        OutlinedButton(
                            onClick = onPickGallery,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Galeri")
                        }
                    }

                    OutlinedTextField(
                        value = queryText,
                        onValueChange = onQueryTextChange,
                        placeholder = { Text("Ketik barang dicari (misal: kursi kayu, jaket)") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        trailingIcon = {
                            if (queryText.isNotEmpty()) {
                                IconButton(onClick = { onQueryTextChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Hapus teks")
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Filter Kategori & Tingkat Kemiripan
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filterCategories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { onCategoryChange(cat) },
                            label = { Text(cat) },
                            leadingIcon = {
                                Icon(
                                    imageVector = categoryIcon(cat),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                selectedLeadingIconColor = Color.White
                            )
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = onlyAvailable,
                        onClick = onToggleOnlyAvailable,
                        label = { Text("Hanya Tersedia") },
                        leadingIcon = if (onlyAvailable) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else null,
                        shape = RoundedCornerShape(999.dp)
                    )
                    matchStrictnessOptions.forEach { opt ->
                        FilterChip(
                            selected = matchThreshold == opt.threshold,
                            onClick = { onThresholdChange(opt.threshold) },
                            label = { Text(opt.label) },
                            shape = RoundedCornerShape(999.dp)
                        )
                    }
                }
            }
        }

        // Tombol Cari
        item {
            Button(
                onClick = onRunSearch,
                enabled = !isSearching && (queryPhotoModel != null || queryText.isNotBlank()),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(searchStage.ifBlank { "Mencari barang..." })
                } else {
                    Icon(Icons.Default.Search, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Cari Barang Serupa", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Chip Objek Terdeteksi dari Foto
        if (!detectedLabel.isNullOrBlank() && !isSearching) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = buildString {
                                append("Terdeteksi: ")
                                append(detectedLabel.replaceFirstChar { it.uppercase() })
                                if (!detectedCategory.isNullOrBlank()) {
                                    append(" • ")
                                    append(detectedCategory)
                                }
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // Error State
        if (searchError != null) {
            item {
                FriendlyErrorCard(
                    title = "Pencarian Belum Berhasil",
                    message = searchError,
                    onRetry = onRunSearch
                )
            }
        }

        // Hasil Pencarian
        if (hasSearched && !isSearching && searchError == null) {
            if (searchResults.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Belum ada barang yang cocok",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Coba pilih mode \"Lebih Luas\" atau simpan ke tab Wishlist agar kamu otomatis diberitahu saat barangnya tersedia.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (matchThreshold > 0.68) {
                                OutlinedButton(
                                    onClick = onRetryRelaxed,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Coba Pencarian Lebih Luas")
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "Ditemukan ${searchResults.size} barang paling cocok",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(searchResults, key = { it.id }) { item ->
                    val distanceKm = userLocation?.let { loc ->
                        DistanceUtils.calculateDistanceKm(loc.lat, loc.lng, item.latitude, item.longitude)
                    }
                    SimilarItemCard(
                        item = item,
                        distanceKm = distanceKm,
                        onClick = { onItemClick(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SimilarItemCard(
    item: SimilarItem,
    distanceKm: Double?,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .alpha(if (item.isAvailable) 1f else 0.8f),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = item.photoUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SimilarityBadge(percent = item.similarityPercent)
                    StatusBadge(isAvailable = item.isAvailable, label = item.statusLabel)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryBadge(category = item.category)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BrandSecondary
                    ) {
                        Text(
                            text = "GRATIS",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!item.description.isNullOrBlank()) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = item.areaLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (distanceKm != null) {
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.NearMe,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = DistanceUtils.formatDistance(distanceKm),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartWishlistTabContent(
    wishlists: List<Wishlist>,
    matches: List<WishlistMatch>,
    isLoading: Boolean,
    errorMessage: String?,
    userLocation: UserCoordinates?,
    onAddWishlistClick: () -> Unit,
    onRefresh: () -> Unit,
    onDeleteWishlistClick: (Wishlist) -> Unit,
    onItemClick: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Smart Wishlist",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Simpan foto atau nama barang yang sedang kamu butuhkan. Kami akan otomatis mencocokkannya dengan donasi yang tersedia.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onAddWishlistClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah Wishlist", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (isLoading && wishlists.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (errorMessage != null) {
            item {
                FriendlyErrorCard(
                    title = "Gagal Memuat Wishlist",
                    message = errorMessage,
                    onRetry = onRefresh
                )
            }
        } else {
            if (matches.isNotEmpty()) {
                item {
                    Text(
                        text = "Rekomendasi Cocok untuk Wishlist-mu (${matches.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(matches, key = { "${it.wishlistId}_${it.itemId}" }) { match ->
                    val distanceKm = userLocation?.let { loc ->
                        DistanceUtils.calculateDistanceKm(loc.lat, loc.lng, match.latitude, match.longitude)
                    }
                    WishlistMatchCard(
                        match = match,
                        distanceKm = distanceKm,
                        onClick = { onItemClick(match.itemId) }
                    )
                }

                item { HorizontalDivider() }
            }

            item {
                Text(
                    text = "Daftar Wishlist Saya (${wishlists.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            if (wishlists.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Belum ada Wishlist",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Tambahkan foto referensi atau nama barang yang sedang dicari agar langsung dicarikan otomatis.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(wishlists, key = { it.id }) { wishlist ->
                    val matchCount = matches.count { it.wishlistId == wishlist.id }
                    WishlistCard(
                        wishlist = wishlist,
                        matchCount = matchCount,
                        onDeleteClick = { onDeleteWishlistClick(wishlist) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WishlistMatchCard(
    match: WishlistMatch,
    distanceKm: Double?,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cocok dengan: ${match.wishlistTitle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                SimilarityBadge(percent = match.similarityPercent)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = match.photoUrl,
                    contentDescription = match.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = match.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    CategoryBadge(category = match.category)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (distanceKm != null) {
                                "${match.areaLabel} • ${DistanceUtils.formatDistance(distanceKm)}"
                            } else {
                                match.areaLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WishlistCard(
    wishlist: Wishlist,
    matchCount: Int,
    onDeleteClick: () -> Unit
) {
    val createdText = formatIsoDateIndonesian(wishlist.createdAt)
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!wishlist.photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = wishlist.photoUrl,
                    contentDescription = wishlist.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = wishlist.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!wishlist.notes.isNullOrBlank()) {
                    Text(
                        text = wishlist.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!wishlist.category.isNullOrBlank()) {
                        CategoryBadge(category = wishlist.category)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (matchCount > 0) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = if (matchCount > 0) "$matchCount barang cocok" else "Belum ada cocok",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (matchCount > 0) Color(0xFF15803D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (createdText != null) {
                    Text(
                        text = "Dibuat $createdText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Hapus wishlist",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun AddWishlistDialog(
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CATEGORY_ALL) }
    var photoFile by remember { mutableStateOf<File?>(null) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var pendingFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok) {
            photoFile = pendingFile
            photoUri = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            photoUri = uri
            photoFile = null
        }
    }

    val previewModel: Any? = photoFile ?: photoUri
    val categories = remember { listOf(CATEGORY_ALL) + Item.CATEGORIES }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Tambah Smart Wishlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tambahkan foto referensi dan/atau nama barang yang sedang kamu cari.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (previewModel != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp))
                    ) {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = "Foto wishlist",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .clickable {
                                    photoFile = null
                                    photoUri = null
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Hapus foto",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val file = File(context.cacheDir, "wishlist_${System.currentTimeMillis()}.jpg")
                            pendingFile = file
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            cameraLauncher.launch(uri)
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kamera")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Galeri")
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Barang yang dicari *") },
                    placeholder = { Text("Misal: Kursi belajar kayu") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Detail / warna / ukuran (opsional)") },
                    minLines = 2,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Kategori (opsional)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && title.isNotBlank(),
                onClick = {
                    scope.launch {
                        isSaving = true
                        try {
                            val photoBytes = withContext(Dispatchers.Default) {
                                when {
                                    photoFile != null -> ImageUtils.compress(photoFile!!, maxSide = 768, quality = 75)
                                    photoUri != null -> ImageUtils.compressUri(context, photoUri!!, maxSide = 768, quality = 75)
                                    else -> null
                                }
                            }
                            val categoryOrNull = selectedCategory.takeIf { it != CATEGORY_ALL }
                            val embedding = GeminiEmbeddingService.embedWishlist(
                                imageBytes = photoBytes,
                                title = title,
                                category = categoryOrNull,
                                notes = notes
                            )
                            VisualSearchRepository.createWishlist(
                                title = title,
                                notes = notes,
                                category = categoryOrNull,
                                photoBytes = photoBytes,
                                embedding = embedding
                            )
                            onCreated(title.trim())
                        } catch (e: Exception) {
                            onError(formatFriendlyError(e, "Gagal menyimpan wishlist."))
                        } finally {
                            isSaving = false
                        }
                    }
                }
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Menyimpan...")
                } else {
                    Text("Simpan")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Batal")
            }
        }
    )
}
