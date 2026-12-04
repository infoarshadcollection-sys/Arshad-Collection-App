package com.example

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.bindArshadNativeAdAssets
import com.example.ui.components.createArshadNativeAdView
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.AdMobNativeAdManager
import com.example.util.NativeAdLoadHandle
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class AdMobNativeAdTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun nativeAdUnitIds_andManifestApplicationId_areConfiguredCorrectly() {
    assertEquals(
      "ca-app-pub-2503424820673070/2430435091",
      AdMobNativeAdManager.PROD_NATIVE_AD_UNIT_ID
    )
    assertEquals(
      "ca-app-pub-3940256099942544/2247696110",
      AdMobNativeAdManager.TEST_NATIVE_AD_UNIT_ID
    )
    // Debug builds must select the Google TEST Native Advanced Ad Unit ID
    assertEquals(
      AdMobNativeAdManager.TEST_NATIVE_AD_UNIT_ID,
      AdMobNativeAdManager.resolveAdUnitId(isDebug = true)
    )
    // Release builds must select the production Native Advanced Ad Unit ID
    assertEquals(
      AdMobNativeAdManager.PROD_NATIVE_AD_UNIT_ID,
      AdMobNativeAdManager.resolveAdUnitId(isDebug = false)
    )
    // Default parameter uses BuildConfig.DEBUG
    assertEquals(
      if (BuildConfig.DEBUG) AdMobNativeAdManager.TEST_NATIVE_AD_UNIT_ID else AdMobNativeAdManager.PROD_NATIVE_AD_UNIT_ID,
      AdMobNativeAdManager.resolveAdUnitId()
    )

    val app = ApplicationProvider.getApplicationContext<Application>()
    @Suppress("DEPRECATION")
    val appInfo = app.packageManager.getApplicationInfo(
      app.packageName,
      PackageManager.GET_META_DATA
    )
    val admobAppId = appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID")
    assertEquals("ca-app-pub-2503424820673070~2260985101", admobAppId)
  }

  @Test
  fun loadNativeAd_failsGracefullyWithoutCrashing_whenUnavailableOrCancelled() {
    val app = ApplicationProvider.getApplicationContext<Application>()

    var emulatorFailure: String? = null
    AdMobNativeAdManager.loadNativeAd(
      context = app,
      isSdkReadyOverride = true,
      isEmulatorOverride = true,
      onLoaded = { fail("Should not succeed on emulator sandbox") },
      onFailed = { emulatorFailure = it }
    )
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue(!emulatorFailure.isNullOrBlank())

    var uninitializedFailure: String? = null
    AdMobNativeAdManager.loadNativeAd(
      context = app,
      isSdkReadyOverride = false,
      isEmulatorOverride = false,
      onLoaded = { fail("Should not succeed before MobileAds initialization") },
      onFailed = { uninitializedFailure = it }
    )
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue(!uninitializedFailure.isNullOrBlank())

    var blankUnitFailure: String? = null
    AdMobNativeAdManager.loadNativeAd(
      context = app,
      adUnitId = "",
      isSdkReadyOverride = true,
      isEmulatorOverride = false,
      onLoaded = { fail("Should not succeed with blank ad unit ID") },
      onFailed = { blankUnitFailure = it }
    )
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue(!blankUnitFailure.isNullOrBlank())

    val activity: Activity = Robolectric.buildActivity(Activity::class.java).create().destroy().get()
    var destroyedActivityFailure: String? = null
    AdMobNativeAdManager.loadNativeAd(
      context = activity,
      isSdkReadyOverride = true,
      isEmulatorOverride = false,
      onLoaded = { fail("Should not load on destroyed Activity") },
      onFailed = { destroyedActivityFailure = it }
    )
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue(!destroyedActivityFailure.isNullOrBlank())

    val handle = NativeAdLoadHandle()
    handle.cancelAndDestroy()
    assertTrue(handle.isCancelled)
  }

  @Test
  fun arshadNativeAdView_displaysBadgeHeadlineBodyIconCta_andHidesMissingOptionalAssets() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val nativeAdView = createArshadNativeAdView(
      context = app,
      surfaceColor = Color.WHITE,
      headlineColor = Color.BLACK,
      bodyColor = Color.DKGRAY,
      ctaBackgroundColor = 0xFFC49A45.toInt(),
      ctaTextColor = Color.BLACK,
      badgeBackgroundColor = 0xFFFAF5EA.toInt(),
      badgeTextColor = 0xFF9E792C.toInt(),
      badgeStrokeColor = 0xFFC49A45.toInt(),
      iconBackgroundColor = 0xFFF7F6F2.toInt()
    )

    val badge = nativeAdView.findViewWithTag<TextView>("native_ad_badge")
    assertNotNull(badge)
    assertEquals("Ad", badge.text.toString())

    bindArshadNativeAdAssets(
      nativeAdView = nativeAdView,
      headline = "Luxury Festive Lawn Collection",
      body = "Discover handcrafted 3-piece ensembles with nationwide delivery.",
      iconDrawable = ColorDrawable(0xFFC49A45.toInt()),
      callToAction = "Shop Now"
    )

    val headlineView = nativeAdView.headlineView as TextView
    val bodyView = nativeAdView.bodyView as TextView
    val iconView = nativeAdView.iconView as ImageView
    val ctaButton = nativeAdView.callToActionView as Button

    assertEquals("Luxury Festive Lawn Collection", headlineView.text.toString())
    assertEquals(View.VISIBLE, bodyView.visibility)
    assertEquals("Discover handcrafted 3-piece ensembles with nationwide delivery.", bodyView.text.toString())
    assertEquals(View.VISIBLE, iconView.visibility)
    assertEquals(View.VISIBLE, ctaButton.visibility)
    assertEquals("Shop Now", ctaButton.text.toString())

    // Optional missing assets collapse cleanly without blank space
    bindArshadNativeAdAssets(
      nativeAdView = nativeAdView,
      headline = "Minimal Headline",
      body = null,
      iconDrawable = null,
      callToAction = null
    )
    assertEquals(View.GONE, bodyView.visibility)
    assertEquals(View.GONE, iconView.visibility)
    assertEquals(View.GONE, ctaButton.visibility)
  }

  @Test
  fun homeScreen_hidesNativeAdContainer_whenNoAdIsLoaded() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ShopViewModel(app)

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        HomeScreen(
          viewModel = viewModel,
          onProductClick = {},
          onCategoryClick = {},
          onViewAllClick = {},
          nativeAdOverride = null
        )
      }
    }
    composeRule.waitForIdle()

    // Ad container must be completely hidden when not loaded / failed
    composeRule.onAllNodesWithTag("home_native_ad_card").assertCountEquals(0)
  }
}
