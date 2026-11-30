package com.example

import android.app.Activity
import com.example.util.AdMobInterstitialManager
import com.example.util.InterstitialFrequencyLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdMobInterstitialTest {

  @Test
  fun interstitialUnitId_isSeparateFromBannerUnitId() {
    val bannerId = "ca-app-pub-2503424820673070/9507910575"
    assertEquals(
      "ca-app-pub-2503424820673070/9182799870",
      AdMobInterstitialManager.INTERSTITIAL_AD_UNIT_ID
    )
    assertNotEquals(bannerId, AdMobInterstitialManager.INTERSTITIAL_AD_UNIT_ID)
  }

  @Test
  fun frequencyLimiter_enforcesCooldownAndDailyCap() {
    var nowMs = 1_000_000L
    val limiter = InterstitialFrequencyLimiter(
      minIntervalMs = 180_000L, // 3 minutes
      windowMs = 86_400_000L,   // 24 hours
      maxAdsPerWindow = 4,
      timeProvider = { nowMs }
    )

    // First order can show ad
    assertTrue(limiter.canShowAd())
    limiter.recordAdShown()

    // Immediately / 1 minute later -> blocked by 3-min cooldown
    nowMs += 60_000L
    assertFalse(limiter.canShowAd())

    // After 3 minutes -> allowed again (#2)
    nowMs += 120_000L
    assertTrue(limiter.canShowAd())
    limiter.recordAdShown()

    // #3 and #4 after cooldowns
    nowMs += 180_000L
    assertTrue(limiter.canShowAd())
    limiter.recordAdShown()

    nowMs += 180_000L
    assertTrue(limiter.canShowAd())
    limiter.recordAdShown()

    // 5th ad within 24 hours -> blocked even after cooldown
    nowMs += 300_000L
    assertFalse(limiter.canShowAd())

    // After 24 hours pass -> window resets
    nowMs += 86_400_000L
    assertTrue(limiter.canShowAd())
  }

  @Test
  fun showAfterOrderPlaced_continuesImmediatelyWhenNotLoaded_andNeverDuplicatesSameOrder() {
    val activity: Activity = Robolectric.buildActivity(Activity::class.java).create().get()
    var completions = 0

    // Blank order number returns immediately
    AdMobInterstitialManager.showAfterOrderPlaced(activity, "") {
      completions++
    }
    assertEquals(1, completions)

    // Unloaded ad returns immediately to order confirmation
    AdMobInterstitialManager.showAfterOrderPlaced(activity, "AC-ORD-TEST-001") {
      completions++
    }
    assertEquals(2, completions)

    // Duplicate call for same orderNumber also returns immediately without re-attempting
    AdMobInterstitialManager.showAfterOrderPlaced(activity, "AC-ORD-TEST-001") {
      completions++
    }
    assertEquals(3, completions)
  }

  @Test
  fun isEmulatorDevice_identifiesVirtualEmulatorsWithoutAffectingRealDevices() {
    assertTrue(
      AdMobInterstitialManager.isEmulatorDevice(
        fingerprint = "google/sdk_gphone64_x86_64/emu64x:15/AP3A.240905.015.A2/123456:userdebug/dev-keys",
        model = "sdk_gphone64_x86_64",
        manufacturer = "Google",
        brand = "google",
        device = "emu64x",
        product = "sdk_gphone64_x86_64",
        hardware = "ranchu"
      )
    )
    assertTrue(
      AdMobInterstitialManager.isEmulatorDevice(
        fingerprint = "google/cf_x86_64_phone/vsoc_x86_64:14/test-keys",
        model = "Cuttlefish x86_64 phone",
        manufacturer = "Google",
        brand = "google",
        device = "vsoc_x86_64",
        product = "cf_x86_64_phone",
        hardware = "cutf_cvm"
      )
    )
    assertFalse(
      AdMobInterstitialManager.isEmulatorDevice(
        fingerprint = "samsung/dm1qxxx/dm1q:14/UP1A.231005.007/S911BXXU3BWJM:user/release-keys",
        model = "SM-S911B",
        manufacturer = "samsung",
        brand = "samsung",
        device = "dm1q",
        product = "dm1qxxx",
        hardware = "qcom"
      )
    )
    assertFalse(
      AdMobInterstitialManager.isEmulatorDevice(
        fingerprint = "google/panther/panther:15/AP3A.241005.015/12345678:user/release-keys",
        model = "Pixel 7",
        manufacturer = "Google",
        brand = "google",
        device = "panther",
        product = "panther",
        hardware = "panther"
      )
    )
  }
}
