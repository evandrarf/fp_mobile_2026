package com.example.berbagibarang

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.example.berbagibarang.core.supabase
import com.example.berbagibarang.services.BiometricLockManager
import com.example.berbagibarang.services.NotificationHelper
import com.example.berbagibarang.ui.AppRoot
import com.example.berbagibarang.ui.theme.BerbagiBarangTheme
import io.github.jan.supabase.auth.handleDeeplinks

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        BiometricLockManager.init(applicationContext)
        NotificationHelper.ensureChannels(this)
        NotificationHelper.handleNotificationIntent(intent)
        supabase.handleDeeplinks(intent)
        setContent {
            BerbagiBarangTheme { AppRoot() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        NotificationHelper.handleNotificationIntent(intent)
        supabase.handleDeeplinks(intent)
    }
}
