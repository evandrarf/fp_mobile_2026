package com.example.berbagibarang.ui.donate

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.data.NewItem
import com.example.berbagibarang.services.ImageUtils
import com.example.berbagibarang.services.LocationService
import com.example.berbagibarang.services.PlaceInfo
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

private val categories = listOf("Pakaian", "Elektronik", "Buku", "Perabot", "Lainnya")

@Composable
fun DonateScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val locationService = remember { LocationService(context) }

    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(categories.first()) }
    var photoFile by remember { mutableStateOf<File?>(null) }
    var place by remember { mutableStateOf<PlaceInfo?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    // ---------- Kamera ----------
    var pendingFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) photoFile = pendingFile
    }
    fun takePhoto() {
        val file = File(context.cacheDir, "donasi_${System.currentTimeMillis()}.jpg")
        pendingFile = file
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraLauncher.launch(uri)
    }

    // ---------- GPS ----------
    fun fetchLocation() {
        scope.launch {
            try { place = locationService.getCurrentPlace() }
            catch (e: Exception) { toast(e.message ?: "Gagal mengambil lokasi") }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) fetchLocation() else toast("Izin lokasi ditolak")
    }

    // ---------- Upload + simpan ----------
    fun submit() {
        val file = photoFile
        val p = place
        if (file == null || p == null || title.isBlank()) {
            toast("Lengkapi foto, nama barang, dan lokasi dulu.")
            return
        }
        scope.launch {
            loading = true
            try {
                val user = supabase.auth.currentUserOrNull() ?: error("Belum login")
                val bytes = withContext(Dispatchers.Default) { ImageUtils.compress(file) }

                val path = "${user.id}/${System.currentTimeMillis()}.jpg"
                val bucket = supabase.storage.from("item-photos")
                bucket.upload(path, bytes)
                val photoUrl = bucket.publicUrl(path)

                val wa = user.userMetadata?.get("whatsapp")?.jsonPrimitive?.contentOrNull
                supabase.from("items").insert(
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
                        donorWhatsapp = wa
                    )
                )
                toast("Donasi berhasil diunggah!")
                photoFile = null; place = null; title = ""; desc = ""
            } catch (e: Exception) {
                toast("Gagal: ${e.message}")
            } finally {
                loading = false
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Donasikan Barang", style = MaterialTheme.typography.headlineSmall)

            Box(
                Modifier.fillMaxWidth().height(220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { takePhoto() },
                contentAlignment = Alignment.Center
            ) {
                if (photoFile == null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null)
                        Text("Ketuk untuk foto barang")
                    }
                } else {
                    AsyncImage(
                        model = photoFile,
                        contentDescription = "Foto barang",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            OutlinedTextField(title, { title = it }, label = { Text("Nama barang") }, modifier = Modifier.fillMaxWidth())

            Text("Kategori", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { c ->
                    FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                }
            }

            OutlinedTextField(desc, { desc = it }, label = { Text("Deskripsi") }, minLines = 3, modifier = Modifier.fillMaxWidth())

            OutlinedButton(
                onClick = {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(place?.label?.ifBlank { "Lokasi didapat (nama area tidak terbaca)" } ?: "Ambil lokasi saya")
            }

            Button(onClick = { submit() }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text("Unggah Donasi")
            }
        }
    }
}