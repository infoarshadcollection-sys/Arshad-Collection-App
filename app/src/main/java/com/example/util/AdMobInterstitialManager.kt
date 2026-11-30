package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks interstitial ad impressions to prevent showing excessive full-screen ads.
 * Default policy: at least 3 minutes between interstitials and at most 4 per 24 hours.
 */
class InterstitialFrequencyLimiter(
  private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
  private val windowMs: Long = DEFAULT_WINDOW_MS,
  private val maxAdsPerWindow: Int = DEFAULT_MAX_ADS_PER_WINDOW,
  private val timeProvider: () -> Long = { System.currentTimeMillis() },
  private val prefs: SharedPreferences? = null
) {
  private val memoryTimestamps = mutableListOf<Long>()

  @Synchronized
  fun canShowAd(): Boolean {
    val now = timeProvider()
    val recent = pruneAndLoadTimestamps(now)

    if (recent.size >= maxAdsPerWindow) {
      return false
    }
    val lastShown = recent.maxOrNull() ?: return true
    return (now - lastShown) >= minIntervalMs
  }

  @Synchronized
  fun recordAdShown() {
    val now = timeProvider()
    val recent = pruneAndLoadTimestamps(now)
    recent.add(now)
    saveTimestamps(recent)
  }

  @Synchronized
  fun reset() {
    memoryTimestamps.clear()
    prefs?.edit()?.remove(KEY_TIMESTAMPS)?.apply()
  }

  private fun pruneAndLoadTimestamps(now: Long): MutableList<Long> {
    val source = if (prefs != null) {
      val raw = prefs.getString(KEY_TIMESTAMPS, "").orEmpty()
      raw.split(",")
        .mapNotNull { it.trim().toLongOrNull() }
        .toMutableList()
    } else {
      memoryTimestamps
    }
    val cutoff = now - windowMs
    val pruned = source.filter { it in cutoff..now }.sorted().toMutableList()
    if (prefs == null) {
      memoryTimestamps.clear()
      memoryTimestamps.addAll(pruned)
    }
    return pruned
  }

  private fun saveTimestamps(timestamps: List<Long>) {
    if (prefs != null) {
      prefs.edit()
        .putString(KEY_TIMESTAMPS, timestamps.joinToString(","))
        .apply()
    } else {
      memoryTimestamps.clear()
      memoryTimestamps.addAll(timestamps)
    }
  }

  companion object {
    const val DEFAULT_MIN_INTERVAL_MS = 3L * 60L * 1000L // 3 minutes cooldown
    const val DEFAULT_WINDOW_MS = 24L * 60L * 60L * 1000L // 24 hours rolling window
    const val DEFAULT_MAX_ADS_PER_WINDOW = 4
    private const val KEY_TIMESTAMPS = "shown_timestamps"
  }
}

/**
 * Manages Google AdMob InterstitialAd loading, frequency capping, and display
 * exclusively after successful order confirmation.
 */
object AdMobInterstitialManager {
  private const val TAG = "AdMobInterstitial"
  private const val PREFS_NAME = "arshad_admob_interstitial_prefs"
  private const val FAILED_LOAD_RETRY_COOLDOWN_MS = 30_000L

  const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-2503424820673070/9182799870"

  private val mainHandler = Handler(Looper.getMainLooper())
  private val _isSdkInitialized = MutableStateFlow(false)
  val isSdkInitialized: StateFlow<Boolean> = _isSdkInitialized.asStateFlow()

  private var interstitialAd: InterstitialAd? = null
  private var isLoading: Boolean = false
  private var lastFailedLoadAtMs: Long = 0L
  private var frequencyLimiter: InterstitialFrequencyLimiter? = null
  private val handledOrderNumbers = mutableSetOf<String>()

  /**
   * Detects virtual Android emulators and cloud test sandboxes where AdMob's internal
   * Chromium WebView encounters sinkholed/proxied TLS certificates (net_error -200).
   */
  fun isEmulatorDevice(
    fingerprint: String = Build.FINGERPRINT.orEmpty(),
    model: String = Build.MODEL.orEmpty(),
    manufacturer: String = Build.MANUFACTURER.orEmpty(),
    brand: String = Build.BRAND.orEmpty(),
    device: String = Build.DEVICE.orEmpty(),
    product: String = Build.PRODUCT.orEmpty(),
    hardware: String = Build.HARDWARE.orEmpty()
  ): Boolean {
    return fingerprint.startsWith("generic", ignoreCase = true) ||
      fingerprint.startsWith("unknown", ignoreCase = true) ||
      fingerprint.contains("emulator", ignoreCase = true) ||
      model.contains("google_sdk", ignoreCase = true) ||
      model.contains("Emulator", ignoreCase = true) ||
      model.contains("Android SDK built for", ignoreCase = true) ||
      manufacturer.contains("Genymotion", ignoreCase = true) ||
      hardware.contains("goldfish", ignoreCase = true) ||
      hardware.contains("ranchu", ignoreCase = true) ||
      hardware.equals("cutf_cvm", ignoreCase = true) ||
      hardware.equals("robolectric", ignoreCase = true) ||
      product.contains("sdk_gphone", ignoreCase = true) ||
      product.contains("google_sdk", ignoreCase = true) ||
      product.contains("sdk_x86", ignoreCase = true) ||
      product.contains("vbox86p", ignoreCase = true) ||
      product.contains("emulator", ignoreCase = true) ||
      product.contains("simulator", ignoreCase = true) ||
      product.startsWith("cf_x86", ignoreCase = true) ||
      product.startsWith("cf_arm", ignoreCase = true) ||
      device.startsWith("vsoc_", ignoreCase = true) ||
      device.startsWith("emulator", ignoreCase = true) ||
      (brand.startsWith("generic", ignoreCase = true) && device.startsWith("generic", ignoreCase = true))
  }

  /**
   * Initializes Google Mobile Ads SDK on physical devices and updates [isSdkInitialized]
   * so banner and interstitial requests only start after SDK readiness.
   */
  fun initializeSdk(context: Context, onInitialized: () -> Unit = {}) {
    if (isEmulatorDevice()) {
      Log.d(TAG, "Skipping MobileAds WebView initialization on emulator sandbox.")
      return
    }
    try {
      MobileAds.initialize(context.applicationContext) {
        _isSdkInitialized.value = true
        onInitialized()
      }
    } catch (e: Throwable) {
      Log.w(TAG, "MobileAds initialization skipped due to runtime error: ${e.message}")
    }
  }

  private fun getLimiter(context: Context): InterstitialFrequencyLimiter {
    return frequencyLimiter ?: synchronized(this) {
      frequencyLimiter ?: InterstitialFrequencyLimiter(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      ).also { frequencyLimiter = it }
    }
  }

  /**
   * Silently preloads an InterstitialAd on the Main thread using applicationContext
   * to avoid Activity leaks and ensure an ad is ready when an order completes.
   */
  fun preload(context: Context) {
    if (isEmulatorDevice()) return
    val appContext = context.applicationContext
    runOnMainThread {
      if (interstitialAd != null || isLoading) return@runOnMainThread

      val now = System.currentTimeMillis()
      if (lastFailedLoadAtMs > 0L && (now - lastFailedLoadAtMs) < FAILED_LOAD_RETRY_COOLDOWN_MS) {
        return@runOnMainThread
      }

      isLoading = true
      val adRequest = AdRequest.Builder().build()

      InterstitialAd.load(
        appContext,
        INTERSTITIAL_AD_UNIT_ID,
        adRequest,
        object : InterstitialAdLoadCallback() {
          override fun onAdLoaded(ad: InterstitialAd) {
            isLoading = false
            lastFailedLoadAtMs = 0L
            interstitialAd = ad
            Log.d(TAG, "Order confirmation interstitial ad loaded.")
          }

          override fun onAdFailedToLoad(loadAdError: LoadAdError) {
            isLoading = false
            interstitialAd = null
            lastFailedLoadAtMs = System.currentTimeMillis()
            Log.w(TAG, "Interstitial ad failed to load (${loadAdError.code}): ${loadAdError.message}")
          }
        }
      )
    }
  }

  /**
   * Attempts to show the preloaded full-screen interstitial ad ONLY after an order
   * has been saved and confirmed. If not loaded, failed, already handled for this order,
   * or throttled by frequency limits, immediately invokes [onComplete] without delay.
   */
  fun showAfterOrderPlaced(
    activity: Activity,
    orderNumber: String,
    onComplete: () -> Unit = {}
  ) {
    if (orderNumber.isBlank()) {
      onComplete()
      return
    }

    val appContext = activity.applicationContext
    runOnMainThread {
      // Never show more than once for the same confirmed order
      if (!handledOrderNumbers.add(orderNumber)) {
        onComplete()
        return@runOnMainThread
      }

      if (activity.isFinishing || activity.isDestroyed) {
        onComplete()
        return@runOnMainThread
      }

      val limiter = getLimiter(appContext)
      if (!limiter.canShowAd()) {
        Log.d(TAG, "Skipping interstitial for $orderNumber due to frequency cap.")
        onComplete()
        return@runOnMainThread
      }

      val adToShow = interstitialAd
      if (adToShow == null) {
        Log.d(TAG, "Interstitial not ready for $orderNumber; continuing to order confirmation.")
        preload(appContext)
        onComplete()
        return@runOnMainThread
      }

      // InterstitialAd instances are single-use; clear reference immediately
      interstitialAd = null

      adToShow.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdShowedFullScreenContent() {
          limiter.recordAdShown()
        }

        override fun onAdDismissedFullScreenContent() {
          adToShow.fullScreenContentCallback = null
          preload(appContext)
          onComplete()
        }

        override fun onAdFailedToShowFullScreenContent(adError: AdError) {
          adToShow.fullScreenContentCallback = null
          Log.w(TAG, "Failed to show interstitial (${adError.code}): ${adError.message}")
          preload(appContext)
          onComplete()
        }
      }

      try {
        adToShow.show(activity)
      } catch (e: Exception) {
        Log.w(TAG, "Unable to show interstitial ad: ${e.message}")
        preload(appContext)
        onComplete()
      }
    }
  }

  private fun runOnMainThread(block: () -> Unit) {
    if (Looper.myLooper() == Looper.getMainLooper()) {
      block()
    } else {
      mainHandler.post(block)
    }
  }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}
