package com.example.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions

/**
 * Lifecycle handle for an in-flight or completed [NativeAd] request.
 * Calling [cancelAndDestroy] guarantees any late-arriving or active [NativeAd]
 * is destroyed immediately so no Activity or WebView memory leaks occur.
 */
class NativeAdLoadHandle {
  @Volatile
  var isCancelled: Boolean = false
    private set

  @Volatile
  private var attachedAd: NativeAd? = null

  private val mainHandler = Handler(Looper.getMainLooper())

  /** Attaches a loaded [NativeAd] or destroys it immediately if already cancelled. */
  fun attachOrDestroyIfCancelled(ad: NativeAd): Boolean {
    if (isCancelled) {
      destroyAdSafely(ad)
      return false
    }
    attachedAd?.let { previous ->
      if (previous !== ad) {
        destroyAdSafely(previous)
      }
    }
    attachedAd = ad
    return true
  }

  /** Cancels pending delivery and destroys any attached [NativeAd]. */
  fun cancelAndDestroy() {
    isCancelled = true
    val adToDestroy = attachedAd
    attachedAd = null
    if (adToDestroy != null) {
      destroyAdSafely(adToDestroy)
    }
  }

  private fun destroyAdSafely(ad: NativeAd) {
    val action = {
      try {
        ad.destroy()
      } catch (_: Throwable) {
        // Ignore teardown errors if WebView/GMS context is already gone
      }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) {
      action()
    } else {
      mainHandler.post(action)
    }
  }
}

/**
 * Modular Google AdMob Native Advanced Ad loader & lifecycle helper for Arshad Collection.
 *
 * - Automatically selects Google's TEST Native Advanced Ad Unit ID in debug builds
 *   and the production Native Advanced Ad Unit ID in release builds via [BuildConfig.DEBUG].
 * - Enforces Main-thread disposal and graceful failure handling (no crashes, hides ad slot).
 */
object AdMobNativeAdManager {
  private const val TAG = "AdMobNativeAd"

  /** Production Native Advanced Ad Unit ID for Arshad Collection (release builds). */
  const val PROD_NATIVE_AD_UNIT_ID = "ca-app-pub-2503424820673070/2430435091"

  /**
   * Google Mobile Ads official TEST Native Advanced Ad Unit ID (debug builds only).
   * Note: The test ID is strictly for development and testing; clicking real/live ads
   * during development or testing violates Google AdMob policy and can lead to account suspension.
   */
  const val TEST_NATIVE_AD_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"

  /**
   * Selects the Native Advanced Ad Unit ID based on build type.
   * Accepts [isDebug] (defaulting to [BuildConfig.DEBUG]) so unit tests can verify both branches.
   */
  fun resolveAdUnitId(isDebug: Boolean = BuildConfig.DEBUG): String {
    return if (isDebug) TEST_NATIVE_AD_UNIT_ID else PROD_NATIVE_AD_UNIT_ID
  }

  private val mainHandler = Handler(Looper.getMainLooper())

  /**
   * Loads a single AdMob [NativeAd] asynchronously.
   *
   * @param context Context used to construct [AdLoader] (prefers Activity context if valid,
   * falls back cleanly to applicationContext).
   * @param adUnitId AdMob Native Advanced Ad Unit ID (defaults to [resolveAdUnitId]).
   * @param isSdkReadyOverride Optional override for deterministic unit testing.
   * @param isEmulatorOverride Optional override for deterministic unit testing.
   * @param onLoaded Invoked on the Main thread with the loaded [NativeAd] if not cancelled.
   * @param onFailed Invoked on the Main thread when loading fails or is skipped; callers should hide the ad space.
   */
  fun loadNativeAd(
    context: Context,
    adUnitId: String = resolveAdUnitId(),
    isSdkReadyOverride: Boolean? = null,
    isEmulatorOverride: Boolean? = null,
    onLoaded: (NativeAd) -> Unit,
    onFailed: (String) -> Unit = {}
  ): NativeAdLoadHandle {
    val handle = NativeAdLoadHandle()

    val isEmulator = isEmulatorOverride ?: AdMobInterstitialManager.isEmulatorDevice()
    if (isEmulator) {
      dispatchFailure(handle, "Emulator sandbox detected; skipping NativeAd load.", onFailed)
      return handle
    }

    val isSdkReady = isSdkReadyOverride ?: AdMobInterstitialManager.isSdkInitialized.value
    if (!isSdkReady) {
      dispatchFailure(handle, "MobileAds SDK not initialized yet.", onFailed)
      return handle
    }

    if (adUnitId.isBlank()) {
      dispatchFailure(handle, "Native Ad Unit ID is blank.", onFailed)
      return handle
    }

    val activity = context.findActivity()
    if (activity != null && (activity.isFinishing || activity.isDestroyed)) {
      dispatchFailure(handle, "Host Activity is finishing or destroyed.", onFailed)
      return handle
    }

    val loaderContext = context.applicationContext ?: context
    try {
      val adOptions = NativeAdOptions.Builder()
        .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
        .build()

      val adLoader = AdLoader.Builder(loaderContext, adUnitId)
        .forNativeAd { nativeAd ->
          val hostUnavailable = activity != null && (activity.isFinishing || activity.isDestroyed)
          if (hostUnavailable || handle.isCancelled) {
            try {
              nativeAd.destroy()
            } catch (_: Throwable) {
            }
            return@forNativeAd
          }

          runOnMainThread {
            if (handle.attachOrDestroyIfCancelled(nativeAd)) {
              Log.d(TAG, "NativeAd loaded successfully for unit: $adUnitId")
              onLoaded(nativeAd)
            }
          }
        }
        .withAdListener(object : AdListener() {
          override fun onAdFailedToLoad(loadAdError: LoadAdError) {
            Log.w(TAG, "NativeAd failed to load (${loadAdError.code}): ${loadAdError.message}")
            dispatchFailure(handle, loadAdError.message, onFailed)
          }
        })
        .withNativeAdOptions(adOptions)
        .build()

      adLoader.loadAd(AdRequest.Builder().build())
    } catch (e: Throwable) {
      Log.w(TAG, "NativeAd request failed gracefully: ${e.message}")
      dispatchFailure(handle, e.message ?: "Unknown AdMob error", onFailed)
    }

    return handle
  }

  private fun dispatchFailure(
    handle: NativeAdLoadHandle,
    reason: String,
    onFailed: (String) -> Unit
  ) {
    runOnMainThread {
      if (!handle.isCancelled) {
        onFailed(reason)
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
