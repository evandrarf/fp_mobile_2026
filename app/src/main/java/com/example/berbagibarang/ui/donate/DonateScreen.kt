package com.example.berbagibarang.ui.donate

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.Item
import com.example.berbagibarang.data.NewItem
import com.example.berbagibarang.data.VisualSearchRepository
import com.example.berbagibarang.services.AmbientLightState
import com.example.berbagibarang.services.DepthSensorManager
import com.example.berbagibarang.services.DimensionMeasurement
import com.example.berbagibarang.services.GeminiEmbeddingService
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.LightSensorManager
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.PhotoBrightnessLevel
import com.example.berbagibarang.services.PhotoBrightnessReport
import com.example.berbagibarang.services.PlaceInfo
import com.example.berbagibarang.services.VisionAnalysis
import com.example.berbagibarang.ui.components.formatFriendlyError
import com.example.berbagibarang.ui.components.statusAvailableBg
import com.example.berbagibarang.ui.components.statusAvailableFg
import com.example.berbagibarang.ui.components.statusPendingBg
import com.example.berbagibarang.ui.components.statusPendingFg
import com.example.berbagibarang.ui.theme.BrandGreen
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
    val lifecycleOwner = LocalLifecycleOwner.current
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
    var isAutoFilling by remember { mutableStateOf(false) }
    var aiVisionResult by remember { mutableStateOf<VisionAnalysis?>(null) }
    var showAiBanner by remember { mutableStateOf(false) }
    val depthCapability = remember(context) { DepthSensorManager.detectCapability(context) }
    var showDimensionDialog by remember { mutableStateOf(false) }
    var measuredDimension by remember { mutableStateOf<DimensionMeasurement?>(null) }

    // Hardware Ambient Light Sensor (Sensor.TYPE_LIGHT) — otomatis re-register saat ON_RESUME (mis. balik dari Kamera)
    var ambientLight by remember { mutableStateOf(AmbientLightState(hasSensor = false)) }
    var photoBrightness by remember { mutableStateOf<PhotoBrightnessReport?>(null) }

    DisposableEffect(context, lifecycleOwner) {
        var unregister: (() -> Unit)? = null

        fun startSensor() {
            unregister?.invoke()
            unregister = LightSensorManager.observeAmbientLight(context) { state ->
                ambientLight = state
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startSensor()
                Lifecycle.Event.ON_PAUSE -> {
                    unregister?.invoke()
                    unregister = null
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startSensor()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister?.invoke()
            unregister = null
        }
    }

    LaunchedEffect(photoPath, photoUriString) {
        val file = photoFile
        val uri = photoUri
        photoBrightness = if (file != null || uri != null) {
            withContext(Dispatchers.Default) {
                runCatching {
                    when {
                        file != null -> LightSensorManager.analyzePhotoFile(file)
                        uri != null -> LightSensorManager.analyzePhotoUri(context, uri)
                        else -> null
                    }
                }.getOrNull()
            }
        } else {
            null
        }
    }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && pendingPath != null) {
            photoPath = pendingPath
            photoUriString = null
            aiVisionResult = null
            showAiBanner = false
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            photoUriString = uri.toString()
            photoPath = null
            aiVisionResult = null
            showAiBanner = false
        }
    }
    fun takePhoto() {
        val file = File(context.cacheDir, "donasi_${System.currentTimeMillis()}.jpg")
        pendingPath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    fun autoFillWithAi() {
        val file = photoFile
        val uri = photoUri
        if (file == null && uri == null) {
            toast("Ambil atau pilih foto barang terlebih dahulu.")
            return
        }
        if (!GeminiEmbeddingService.isConfigured()) {
            toast("Layanan AI belum dikonfigurasi. Periksa GEMINI_API_KEY.")
            return
        }
        scope.launch {
            isAutoFilling = true
            try {
                val bytes = withContext(Dispatchers.Default) {
                    if (file != null) ImageUtils.compress(file, maxSide = 768, quality = 75)
                    else ImageUtils.compressUri(context, uri!!, maxSide = 768, quality = 75)
                }
                val vision = GeminiEmbeddingService.analyzeImage(bytes)
                aiVisionResult = vision

                val suggestedTitle = vision.bestTitle()
                if (suggestedTitle.isNotBlank()) {
                    title = suggestedTitle
                }
                vision.category?.let { detectedCat ->
                    if (categories.any { it.equals(detectedCat, ignoreCase = true) }) {
                        category = categories.first { it.equals(detectedCat, ignoreCase = true) }
                    }
                }
                val suggestedDesc = vision.bestDescription()
                if (suggestedDesc.isNotBlank()) {
                    desc = suggestedDesc
                }
                showAiBanner = true
                toast("Form berhasil diisi otomatis oleh AI. Silakan koreksi bila perlu.")
            } catch (e: Exception) {
                toast(formatFriendlyError(e, "Gagal menganalisis foto dengan AI."))
            } finally {
                isAutoFilling = false
            }
        }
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
                            description = desc,
                            precomputedVision = aiVisionResult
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
                aiVisionResult = null; showAiBanner = false; measuredDimension = null; photoBrightness = null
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Donasi",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                val pillBg = if (ambientLight.isLowLight) statusPendingBg() else statusAvailableBg()
                val pillFg = if (ambientLight.isLowLight) statusPendingFg() else statusAvailableFg()
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (ambientLight.isLowLight) {
                                Icons.Outlined.NightsStay
                            } else {
                                Icons.Outlined.LightMode
                            },
                            contentDescription = null,
                            tint = pillFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = ambientLight.statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = pillFg
                        )
                    }
                }
            }

            // Auto-warning real-time dari Hardware Light Sensor saat pencahayaan sekitar redup (< 40 lux)
            AnimatedVisibility(visible = ambientLight.hasSensor && ambientLight.isLowLight) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = statusPendingBg(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NightsStay,
                            contentDescription = null,
                            tint = statusPendingFg(),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Pencahayaan Sekitar Redup (${ambientLight.luxRounded ?: 0} lux)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = statusPendingFg()
                            )
                            Text(
                                text = "Nyalakan lampu/flash atau pindah ke tempat lebih terang saat memotret agar kondisi barang & AI Auto-Fill lebih akurat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = statusPendingFg()
                            )
                        }
                    }
                }
            }

            // Photo Frame (langsung di atas canvas — tanpa card bersarang)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surface)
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
                        enabled = !loading && !isAutoFilling,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (previewModel == null) "Kamera" else "Foto Ulang")
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        enabled = !loading && !isAutoFilling,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Galeri")
                    }
                }

                // Auto-warning jika foto yang diambil/dipilih terdeteksi terlalu gelap atau agak redup
                val brightnessReport = photoBrightness
                AnimatedVisibility(visible = previewModel != null && brightnessReport?.shouldWarn == true) {
                    if (brightnessReport != null) {
                        val isTooDark = brightnessReport.level == PhotoBrightnessLevel.TOO_DARK
                        val warnBg = if (isTooDark) MaterialTheme.colorScheme.errorContainer else statusPendingBg()
                        val warnFg = if (isTooDark) MaterialTheme.colorScheme.onErrorContainer else statusPendingFg()
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = warnBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = warnFg,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = brightnessReport.warningTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = warnFg
                                    )
                                    Text(
                                        text = brightnessReport.warningMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = warnFg
                                    )
                                }
                                TextButton(
                                    onClick = { takePhoto() },
                                    enabled = !loading && !isAutoFilling
                                ) {
                                    Text(
                                        text = "Foto Ulang",
                                        fontWeight = FontWeight.Bold,
                                        color = warnFg
                                    )
                                }
                            }
                        }
                    }
                }

                // Tombol AI Auto-Fill muncul begitu foto dipilih/dipotret
                AnimatedVisibility(visible = previewModel != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { autoFillWithAi() },
                            enabled = !isAutoFilling && !loading,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            if (isAutoFilling) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(17.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "AI sedang mengenali barang...",
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (aiVisionResult == null) {
                                        "Isi Otomatis dengan AI"
                                    } else {
                                        "Analisis Ulang dengan AI"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val activeVision = aiVisionResult
                        if (showAiBanner && activeVision != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = statusAvailableBg(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = statusAvailableFg(),
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(18.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = buildString {
                                                append("Terdeteksi AI: ")
                                                append(activeVision.bestTitle().ifBlank { "Barang Donasi" })
                                                activeVision.category?.let { append(" · $it") }
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = statusAvailableFg()
                                        )
                                        if (activeVision.conditionHint.isNotBlank()) {
                                            Text(
                                                text = "Saran kondisi: ${activeVision.conditionHint}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = statusAvailableFg()
                                            )
                                        }
                                        Text(
                                            text = "Judul, kategori, dan deskripsi sudah diisi otomatis. Anda bisa langsung mengoreksi sebelum mengunggah.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusAvailableFg().copy(alpha = 0.85f)
                                        )
                                    }
                                    IconButton(
                                        onClick = { showAiBanner = false },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Tutup saran AI",
                                            tint = statusAvailableFg(),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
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
                    shape = RoundedCornerShape(14.dp),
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

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Deskripsi & dimensi",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusAvailableBg(),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = !loading) { showDimensionDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Straighten,
                                    contentDescription = null,
                                    tint = statusAvailableFg(),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (depthCapability.hasHardwareDepthSensor) "Ukur Depth/ToF" else "Catat Dimensi",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusAvailableFg()
                                )
                            }
                        }
                    }

                    val activeDim = measuredDimension
                    if (activeDim != null && activeDim.hasAnyValue) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = statusAvailableBg(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = activeDim.toDescriptionLine(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusAvailableFg(),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { measuredDimension = null },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hapus dimensi",
                                        tint = statusAvailableFg(),
                                        modifier = Modifier.size(15.dp)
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
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                    shape = RoundedCornerShape(14.dp),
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
                enabled = !loading && !isAutoFilling,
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

    if (showDimensionDialog) {
        DimensionInputDialog(
            initial = measuredDimension,
            depthBadge = depthCapability.badgeLabel,
            depthDescription = depthCapability.statusDescription,
            hasDepthSensor = depthCapability.hasHardwareDepthSensor,
            onDismiss = { showDimensionDialog = false },
            onApply = { result ->
                measuredDimension = result
                desc = DepthSensorManager.mergeIntoDescription(desc, result.toDescriptionLine())
                showDimensionDialog = false
                toast("Dimensi berhasil ditambahkan: ${result.formattedDimensions()}")
            }
        )
    }
}

@Composable
private fun DimensionInputDialog(
    initial: DimensionMeasurement?,
    depthBadge: String,
    depthDescription: String,
    hasDepthSensor: Boolean,
    onDismiss: () -> Unit,
    onApply: (DimensionMeasurement) -> Unit
) {
    var lengthText by remember { mutableStateOf(initial?.lengthCm?.toInt()?.toString().orEmpty()) }
    var widthText by remember { mutableStateOf(initial?.widthCm?.toInt()?.toString().orEmpty()) }
    var heightText by remember { mutableStateOf(initial?.heightCm?.toInt()?.toString().orEmpty()) }

    val parsedLength = lengthText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val parsedWidth = widthText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val parsedHeight = heightText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val hasAny = parsedLength != null || parsedWidth != null || parsedHeight != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dimensi Barang (cm)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (hasDepthSensor) statusAvailableBg() else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = depthBadge,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (hasDepthSensor) statusAvailableFg() else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = depthDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasDepthSensor) statusAvailableFg() else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lengthText,
                        onValueChange = { lengthText = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = { Text("P (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = { Text("L (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                        label = { Text("T (cm)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = hasAny,
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    onApply(
                        DimensionMeasurement(
                            lengthCm = parsedLength,
                            widthCm = parsedWidth,
                            heightCm = parsedHeight,
                            sourceLabel = if (hasDepthSensor) "Depth/ToF" else "Manual"
                        )
                    )
                }
            ) {
                Text("Pakai ke Deskripsi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
