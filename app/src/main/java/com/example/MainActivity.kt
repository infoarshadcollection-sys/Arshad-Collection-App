package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.ui.screens.MainScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.PushNotificationManager
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val shopViewModel: ShopViewModel by viewModels()

  private val requestPermissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { isGranted ->
    if (isGranted) {
      PushNotificationManager.updateFcmSubscription(
        this,
        shopViewModel.marketingNotifications.value
      )
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    // Initialize Google Mobile Ads SDK on a background thread
    lifecycleScope.launch(Dispatchers.IO) {
      MobileAds.initialize(this@MainActivity) {}
    }

    // Initialize notification channels
    PushNotificationManager.initNotificationChannel(this)

    // Request runtime POST_NOTIFICATIONS permission on Android 13+ (API 33+)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(
          this,
          Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED
      ) {
        requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }

    handleIntent(intent)
    setContent {
      val appThemeMode by shopViewModel.appThemeMode.collectAsState()
      val systemDark = isSystemInDarkTheme()
      val isDark = when (appThemeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> systemDark
      }

      ArshadCollectionTheme(darkTheme = isDark) {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background
        ) {
          MainScreen(viewModel = shopViewModel)
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent == null) return

    // 1. Check for Push Notification click (New Arrival)
    val navigateTo = intent.getStringExtra("navigate_to")
    if (navigateTo == "product_detail") {
      val productId = intent.getLongExtra("product_id", 0L)
      val supabaseId = intent.getStringExtra("product_supabase_id") ?: ""
      shopViewModel.openProductById(productId, supabaseId)
      return
    }

    // 2. Check for Password Reset Deep Link
    val data = intent.data ?: return
    if (data.scheme == "arshadcollection" && data.host == "reset-password") {
      val email = data.getQueryParameter("email") ?: ""
      val token = data.getQueryParameter("token") ?: ""
      if (token.isNotBlank()) {
        shopViewModel.startForgotPasswordFlow(email)
        shopViewModel.forgotPasswordToken.value = token
        shopViewModel.forgotPasswordStep.value = 3
      } else {
        shopViewModel.startForgotPasswordFlow(email)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    // Refresh product data whenever the app opens or comes back to foreground
    shopViewModel.refreshFromSupabase()
    if (shopViewModel.repository.supabaseClient?.isQuotaRestricted() != true) {
      shopViewModel.repository.connectRealtime()
    }
  }
}


