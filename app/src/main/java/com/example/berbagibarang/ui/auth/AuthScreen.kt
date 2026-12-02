package com.example.berbagibarang.ui.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.berbagibarang.core.supabase
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
fun AuthScreen() {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var isLogin by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var wa by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }

    fun submit() {
        scope.launch {
            loading = true
            try {
                if (isLogin) {
                    supabase.auth.signInWith(Email) {
                        email = emailInput.trim()
                        password = passInput
                    }
                } else {
                    supabase.auth.signUpWith(Email) {
                        email = emailInput.trim()
                        password = passInput
                        data = buildJsonObject {
                            put("full_name", name.trim())
                            put("whatsapp", wa.trim())
                        }
                    }
                }
            } catch (e: Exception) {
                snackbar.showSnackbar(e.message ?: "Terjadi kesalahan")
            } finally {
                loading = false
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.padding(padding).padding(24.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(40.dp))
            Text(if (isLogin) "Masuk" else "Daftar", style = MaterialTheme.typography.headlineMedium)

            if (!isLogin) {
                OutlinedTextField(name, { name = it }, label = { Text("Nama lengkap") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    wa, { wa = it },
                    label = { Text("Nomor WhatsApp (contoh: 6281234567890)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            OutlinedTextField(
                emailInput, { emailInput = it },
                label = { Text("Email") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                passInput, { passInput = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = { submit() }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(if (isLogin) "Masuk" else "Daftar")
            }
            TextButton(onClick = { isLogin = !isLogin }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isLogin) "Belum punya akun? Daftar" else "Sudah punya akun? Masuk")
            }
        }
    }
}