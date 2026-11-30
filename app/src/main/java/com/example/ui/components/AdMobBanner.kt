package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.BlackMain
import com.example.util.AdMobInterstitialManager
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

@Composable
fun AdMobBanner(
  adUnitId: String = "ca-app-pub-2503424820673070/9507910575",
  modifier: Modifier = Modifier
) {
  val isEmulator = remember { AdMobInterstitialManager.isEmulatorDevice() }
  val isSdkInitialized by AdMobInterstitialManager.isSdkInitialized.collectAsState()
  if (isEmulator || !isSdkInitialized) return

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var adFailed by remember { mutableStateOf(false) }

  BoxWithConstraints(
    modifier = modifier
      .fillMaxWidth()
      .then(if (adFailed) Modifier.height(0.dp) else Modifier.wrapContentHeight())
      .background(BlackMain)
      .testTag("admob_banner_ad"),
    contentAlignment = Alignment.Center
  ) {
    val adWidthDp = maxWidth.value.toInt().coerceAtLeast(320)

    val adView = remember(adUnitId, adWidthDp) {
      AdView(context).apply {
        this.adUnitId = adUnitId
        setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp))
        adListener = object : AdListener() {
          override fun onAdLoaded() {
            adFailed = false
          }

          override fun onAdFailedToLoad(error: LoadAdError) {
            adFailed = true
          }
        }
        loadAd(AdRequest.Builder().build())
      }
    }

    DisposableEffect(lifecycleOwner, adView) {
      val observer = LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_RESUME -> adView.resume()
          Lifecycle.Event.ON_PAUSE -> adView.pause()
          else -> Unit
        }
      }
      lifecycleOwner.lifecycle.addObserver(observer)
      onDispose {
        lifecycleOwner.lifecycle.removeObserver(observer)
        adView.destroy()
      }
    }

    if (!adFailed) {
      AndroidView(
        factory = { adView },
        modifier = Modifier
          .fillMaxWidth()
          .wrapContentHeight()
      )
    }
  }
}
