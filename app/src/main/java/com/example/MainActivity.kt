package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.ui.screens.MainScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.AdMobInterstitialManager
import com.example.util.FirebaseTelemetryManager
import com.example.util.PushNotificationManager
import com.example.util.SpinAdMobInterstitialManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val shopViewModel: ShopViewModel by viewModels()

  private val requestPermissionLauncher = registerForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { isGranted ->
    shopViewModel.syncCurrentDevicePushRegistration()
    if (isGranted) {
      PushNotificationManager.updateFcmSubscription(
        this,
        shopViewModel.marketingNotifications.value
      )
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    applyNonImmersiveSystemBars(currentIsDarkTheme())

    // Initialize Google Mobile Ads SDK on a background thread on physical devices, then preload interstitials
    lifecycleScope.launch(Dispatchers.IO) {
      AdMobInterstitialManager.initializeSdk(this@MainActivity) {
        lifecycleScope.launch(Dispatchers.Main) {
          AdMobInterstitialManager.preload(applicationContext)
          SpinAdMobInterstitialManager.preload(applicationContext)
        }
      }
    }

    // Initialize telemetry-only Firebase services (Analytics, Crashlytics, Performance) when google-services.json is configured
    FirebaseTelemetryManager.initialize(this)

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

      LaunchedEffect(isDark) {
        applyNonImmersiveSystemBars(isDark)
      }

      ArshadCollectionTheme(darkTheme = isDark) {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background
        ) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
              .testTag("main_activity_safe_root")
          ) {
            MainScreen(viewModel = shopViewModel)
          }
        }
      }
    }
  }

  private fun currentIsDarkTheme(): Boolean {
    val mode = shopViewModel.appThemeMode.value
    val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
      Configuration.UI_MODE_NIGHT_YES
    return when (mode) {
      "LIGHT" -> false
      "DARK" -> true
      else -> systemDark
    }
  }

  private fun applyNonImmersiveSystemBars(isDark: Boolean) {
    val darkBarScrim = AndroidColor.parseColor("#0B0B0D")
    val lightBarScrim = AndroidColor.parseColor("#FFFFFF")
    val statusBarStyle = if (isDark) {
      SystemBarStyle.dark(darkBarScrim)
    } else {
      SystemBarStyle.light(lightBarScrim, darkBarScrim)
    }
    val navigationBarStyle = if (isDark) {
      SystemBarStyle.dark(darkBarScrim)
    } else {
      SystemBarStyle.light(lightBarScrim, darkBarScrim)
    }

    enableEdgeToEdge(
      statusBarStyle = statusBarStyle,
      navigationBarStyle = navigationBarStyle
    )

    window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      @Suppress("DEPRECATION")
      window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
    }

    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    controller.show(WindowInsetsCompat.Type.systemBars())
    controller.isAppearanceLightStatusBars = !isDark
    controller.isAppearanceLightNavigationBars = !isDark
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent == null) return

    val extras = intent.extras
    val remoteId = extras?.getString("notification_id")
      ?: extras?.getString("remote_id")
      ?: ""
    val dedupKey = extras?.getString("dedup_key") ?: ""
    val notifType = extras?.getString("type") ?: ""
    val notifTitle = extras?.getString("title") ?: ""
    val notifBody = extras?.getString("body") ?: extras?.getString("message") ?: ""
    val actionLink = extras?.getString("action_link") ?: ""
    val imageUrl = extras?.getString("image_url") ?: ""

    // Record notification in Room if app was launched from a background/closed FCM system tray tap
    if (notifTitle.isNotBlank() && notifBody.isNotBlank()) {
      shopViewModel.recordIncomingNotificationFromIntent(
        title = notifTitle,
        message = notifBody,
        type = notifType,
        remoteId = remoteId,
        dedupKey = dedupKey,
        actionLink = actionLink,
        imageUrl = imageUrl
      )
    }

    // Parse product_id safely whether supplied as Long extra (in-app) or String extra (FCM data payload)
    val productId = when (val rawProdId = extras?.get("product_id")) {
      is Long -> rawProdId
      is Int -> rawProdId.toLong()
      is String -> rawProdId.toLongOrNull() ?: 0L
      else -> intent.getLongExtra("product_id", 0L)
    }
    val supabaseId = extras?.getString("product_supabase_id") ?: ""
    val orderNumber = extras?.getString("order_number") ?: ""
    val navigateTo = extras?.getString("navigate_to")

    when {
      navigateTo == "product_detail" || productId > 0L || supabaseId.isNotBlank() -> {
        shopViewModel.openProductById(productId, supabaseId)
        return
      }
      navigateTo == "order_detail" || orderNumber.isNotBlank() -> {
        shopViewModel.openOrderByNumber(orderNumber)
        return
      }
      navigateTo == "announcement_link" || actionLink.isNotBlank() -> {
        shopViewModel.currentScreen.value = "main"
        shopViewModel.selectedTab.value = 4
        shopViewModel.openNotificationsInbox()
        if (actionLink.startsWith("http://") || actionLink.startsWith("https://")) {
          try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(actionLink)))
          } catch (_: Throwable) {}
        }
        return
      }
      navigateTo == "notifications" || remoteId.isNotBlank() || notifTitle.isNotBlank() -> {
        shopViewModel.currentScreen.value = "main"
        shopViewModel.selectedTab.value = 4
        shopViewModel.openNotificationsInbox()
        return
      }
    }

    // Check for Password Reset Deep Link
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
    applyNonImmersiveSystemBars(currentIsDarkTheme())
    shopViewModel.setForegroundActive(true)
    // Refresh catalog, promotions, settings & notification data whenever the app opens or comes back to foreground
    shopViewModel.refreshFromSupabase()
    if (shopViewModel.repository.supabaseClient?.isQuotaRestricted() != true) {
      shopViewModel.repository.connectRealtime()
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      applyNonImmersiveSystemBars(currentIsDarkTheme())
    }
  }

  override fun onStop() {
    super.onStop()
    shopViewModel.setForegroundActive(false)
    shopViewModel.repository.disconnectRealtime()
  }
}


