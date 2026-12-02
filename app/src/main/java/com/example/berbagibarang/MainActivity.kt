package com.example.berbagibarang

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.berbagibarang.ui.AppRoot
import com.example.berbagibarang.ui.theme.BerbagiBarangTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BerbagiBarangTheme { AppRoot() }
        }
    }
}