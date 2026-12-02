package com.example.berbagibarang.ui.donate

import android.Manifest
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.NewItem
import com.example.berbagibarang.data.VisualSearchRepository
import com.example.berbagibarang.services.GeminiEmbeddingService
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.PlaceInfo
import com.example.berbagibarang.ui.components.statusAvailableFg
import com.example.berbagibarang.ui.components.formatFriendlyError
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

private val categories = Item.CATEGORIES

@Composable
fun DonateScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val locationService = remember { LocationService(context) }

    var title by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var photoUriString by rememberSaveable { mutableStateOf<String?>(null) }
    val photoFile = photoPath?.let { File(it) }
    val photoUri = photoUriString?.let { Uri.parse(it) }
    var place by remember { mutableStateOf<PlaceInfo?>(null) }
    var fetchingLocation by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loadingStage by remember { mutableStateOf("") }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && pendingPath != null) {
            photoPath = pendingPath
            photoUriString = null
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            photoUriString = uri.toString()
            photoPath = null
        }
    }
    fun takePhoto() {
        val file = File(context.cacheDir, "donasi_${System.currentTimeMillis()}.jpg")
        pendingPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    fun fetchLocation() {
        scope.launch {
            fetchingLocation = true
            try { place = locationService.getCurrentPlace() }
            catch (e: Exception) { toast(formatFriendlyError(e, "Gagal mengambil lokasi")) }
            finally { fetchingLocation = false }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) fetchLocation() else toast("Izin lokasi ditolak")
    }

    fun submit() {
        val file = photoFile
        val uri = photoUri
        val p = place
        if ((file == null && uri == null) || p == null || title.isBlank()) {
            toast("Lengkapi foto, nama barang, dan lokasi terlebih dahulu.")
            return
        }
        scope.launch {
            loading = true
            loadingStage = "Mengunggah foto..."
            try {
                val user = supabase.auth.currentUserOrNull() ?: error("Belum login")
                val bytes = withContext(Dispatchers.Default) {
                    if (file != null) ImageUtils.compress(file)
                    else ImageUtils.compressUri(context, uri!!)
                }

                val path = "${user.id}/${System.currentTimeMillis()}.jpg"
                val bucket = supabase.storage.from("item-photos")
                bucket.upload(path, bytes)
                val photoUrl = bucket.publicUrl(path)

                var embeddingVector: String? = null
                if (GeminiEmbeddingService.isConfigured()) {
                    loadingStage = "Memproses foto barang..."
                    runCatching {
                        val vector = GeminiEmbeddingService.embedDonationItem(
                            imageBytes = bytes,
                            title = title,
                            category = category,
                            description = desc
                        )
                        GeminiEmbeddingService.toPgVectorString(vector)
                    }.onSuccess { literal ->
                        embeddingVector = literal
                    }
                }

                loadingStage = "Menyimpan donasi..."
                val wa = user.userMetadata?.get("whatsapp")?.jsonPrimitive?.contentOrNull
                val createdItem = supabase.from("items").insert(
                    NewItem(
                        title = title.trim(),
                        description = desc.trim(),
                        category = category,
                        photoUrl = photoUrl,
                        latitude = p.lat,
                        longitude = p.lng,
                        kelurahan = p.kelurahan,
                        kecamatan = p.kecamatan,
                        donorId = user.id,
                        donorWhatsapp = wa,
                        embedding = embeddingVector
                    )
                ) {
                    select(
                        Columns.list(
                            "id", "title", "description", "category", "photo_url",
                            "latitude", "longitude", "kelurahan", "kecamatan",
                            "donor_id", "donor_whatsapp", "status", "created_at"
                        )
                    )
                }.decodeSingleOrNull<Item>()

                val successMessage = when {
                    embeddingVector != null && createdItem != null -> {
                        val matchedWishlists = VisualSearchRepository.countMatchingWishlistsForItem(createdItem.id)
                        if (matchedWishlists > 0) {
                            "Donasi berhasil diunggah. Ada $matchedWishlists orang mencari barang serupa."
                        } else {
                            "Donasi berhasil diunggah."
                        }
                    }
                    else -> "Donasi berhasil diunggah."
                }

                toast(successMessage)
                photoPath = null; photoUriString = null; place = null; title = ""; desc = ""
            } catch (e: Exception) {
                toast(formatFriendlyError(e, "Gagal mengunggah donasi."))
            } finally {
                loading = false
                loadingStage = ""
            }
        }
    }

    val previewModel: Any? = photoFile ?: photoUri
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = padding.calculateBottomPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Donasi",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // Photo Frame (langsung di atas canvas — tanpa card bersarang)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(216.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { takePhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    if (previewModel == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Tambah foto barang",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = "Foto barang",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { takePhoto() },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (previewModel == null) "Kamera" else "Foto Ulang")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeri")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Detail fields langsung di canvas
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nama barang") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Kategori",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { c ->
                            val selected = category == c
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { category = c }
                            ) {
                                Text(
                                    text = c,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Deskripsi kondisi") },
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Lokasi pengambilan
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (place != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = statusAvailableFg(),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = place!!.label.ifBlank { "Koordinat GPS tersimpan" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    enabled = !fetchingLocation && !loading,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    if (fetchingLocation) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Mendeteksi lokasi...")
                    } else {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (place == null) "Ambil Lokasi Pengambilan" else "Perbarui Lokasi")
                    }
                }
            }

            Button(
                onClick = { submit() },
                enabled = !loading,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(loadingStage.ifBlank { "Mengunggah..." })
                } else {
                    Text(
                        text = "Unggah Donasi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(104.dp))
        }
    }
}
