package com.example.util

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Dedicated InterstitialAd manager exclusively for Spin & Win.
 * - No custom daily/cooldown ad cap: attempts an interstitial after every successful spin,
 *   following Google AdMob interstitial policy (natural break after spin completes, preloaded ahead of time).
 * - Never blocks or delays the reward: if no preloaded ad is ready, invokes [onComplete] immediately
 *   so the reward appears without delay while preloading the next ad in the background.
 * - Uses Google's official TEST interstitial unit ID during debug builds and
 *   the dedicated Spin production unit ID in release builds.
 */
object SpinAdMobInterstitialManager {
  private const val TAG = "SpinAdMobInterstitial"
  private const val FAILED_LOAD_RETRY_COOLDOWN_MS = 30_000L

  const val PROD_SPIN_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-2503424820673070/2488012556"
  const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

  fun resolveAdUnitId(isDebugBuild: Boolean = BuildConfig.DEBUG): String {
    return if (isDebugBuild) TEST_INTERSTITIAL_AD_UNIT_ID else PROD_SPIN_INTERSTITIAL_AD_UNIT_ID
  }

  private val mainHandler = Handler(Looper.getMainLooper())
  private var interstitialAd: InterstitialAd? = null
  private var isLoading: Boolean = false
  private var lastFailedLoadAtMs: Long = 0L
  private val handledSpinIds = mutableSetOf<String>()

  /**
   * Silently preloads the next Spin & Win InterstitialAd on the Main thread using applicationContext
   * so an ad is ready immediately when a successful spin finishes.
   */
  fun preload(context: Context) {
    if (AdMobInterstitialManager.isEmulatorDevice()) return
    val appContext = context.applicationContext

    runOnMainThread {
      if (interstitialAd != null || isLoading) return@runOnMainThread
      val now = System.currentTimeMillis()
      if (lastFailedLoadAtMs > 0L && (now - lastFailedLoadAtMs) < FAILED_LOAD_RETRY_COOLDOWN_MS) {
        return@runOnMainThread
      }

      isLoading = true
      val adRequest = AdRequest.Builder().build()

      try {
        InterstitialAd.load(
          appContext,
          resolveAdUnitId(),
          adRequest,
          object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) {
              isLoading = false
              lastFailedLoadAtMs = 0L
              interstitialAd = ad
              Log.d(TAG, "Spin & Win interstitial ad preloaded.")
            }

            override fun onAdFailedToLoad(loadAdError: LoadAdError) {
              isLoading = false
              interstitialAd = null
              lastFailedLoadAtMs = System.currentTimeMillis()
              Log.w(TAG, "Spin & Win interstitial failed to load (${loadAdError.code}): ${loadAdError.message}")
            }
          }
        )
      } catch (e: Throwable) {
        isLoading = false
        interstitialAd = null
        lastFailedLoadAtMs = System.currentTimeMillis()
        Log.w(TAG, "Spin & Win interstitial preload skipped: ${e.message}")
      }
    }
  }

  /**
   * Attempts to show a preloaded InterstitialAd right after a successful spin finishes.
   * - Never interrupts before or during the wheel spin, and never triggers on failed spins.
   * - If no preloaded ad is available (or activity is unavailable / emulator), immediately triggers
   *   [onComplete] so the reward is displayed at once, and preloads the next ad in the background.
   */
  fun showAfterSuccessfulSpin(
    activity: Activity?,
    spinId: String = "",
    onComplete: () -> Unit = {}
  ) {
    val cleanSpinId = spinId.trim()
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
      onComplete()
      return
    }
    if (AdMobInterstitialManager.isEmulatorDevice()) {
      onComplete()
      return
    }

    val appContext = activity.applicationContext
    runOnMainThread {
      if (cleanSpinId.isNotEmpty() && !handledSpinIds.add(cleanSpinId)) {
        onComplete()
        return@runOnMainThread
      }

      val adToShow = interstitialAd
      if (adToShow == null) {
        Log.d(TAG, "Spin interstitial not ready; showing reward immediately and preloading next ad.")
        preload(appContext)
        onComplete()
        return@runOnMainThread
      }

      // Single-use InterstitialAd: clear reference before presenting
      interstitialAd = null
      adToShow.fullScreenContentCallback = object : FullScreenContentCallback() {
        override fun onAdShowedFullScreenContent() {
          Log.d(TAG, "Spin & Win interstitial shown.")
        }

        override fun onAdDismissedFullScreenContent() {
          adToShow.fullScreenContentCallback = null
          preload(appContext)
          onComplete()
        }

        override fun onAdFailedToShowFullScreenContent(adError: AdError) {
          adToShow.fullScreenContentCallback = null
          Log.w(TAG, "Spin interstitial failed to show (${adError.code}): ${adError.message}")
          preload(appContext)
          onComplete()
        }
      }

      try {
        adToShow.show(activity)
      } catch (e: Throwable) {
        Log.w(TAG, "Unable to show spin interstitial: ${e.message}")
        adToShow.fullScreenContentCallback = null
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
