package com.example.berbagibarang.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Composable
fun ProfileScreen() {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val user = supabase.auth.currentUserOrNull()
    val meta = user?.userMetadata

    var name by remember { mutableStateOf(meta?.get("full_name")?.jsonPrimitive?.contentOrNull ?: "") }
    var wa by remember { mutableStateOf(meta?.get("whatsapp")?.jsonPrimitive?.contentOrNull ?: "") }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.padding(padding).padding(24.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Profil", style = MaterialTheme.typography.headlineMedium)
            Text(user?.email ?: "")
            OutlinedTextField(name, { name = it }, label = { Text("Nama lengkap") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                wa, { wa = it },
                label = { Text("Nomor WhatsApp") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    scope.launch {
                        try {
                            supabase.auth.updateUser {
                                data = buildJsonObject {
                                    put("full_name", name.trim())
                                    put("whatsapp", wa.trim())
                                }
                            }
                            snackbar.showSnackbar("Profil disimpan")
                        } catch (e: Exception) {
                            snackbar.showSnackbar(e.message ?: "Gagal menyimpan")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Simpan") }
            OutlinedButton(
                onClick = { scope.launch { supabase.auth.signOut() } },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Keluar") }
        }
    }
}