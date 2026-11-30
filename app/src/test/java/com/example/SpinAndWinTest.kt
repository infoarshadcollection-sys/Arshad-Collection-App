package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CartItem
import com.example.data.model.Product
import com.example.data.model.SpinCouponValidation
import com.example.data.model.SpinErrorMapper
import com.example.data.model.SpinStatus
import com.example.data.model.SpinWheelGeometry
import com.example.data.model.SpinWheelResult
import com.example.ui.screens.FloatingAiAssistantButton
import com.example.ui.screens.FloatingSpinAndWinButton
import com.example.ui.screens.SpinAndWinPopupContent
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.AdMobInterstitialManager
import com.example.util.SpinAdMobInterstitialManager
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class SpinAndWinTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun spinWheelGeometry_hasExactSixSegmentsClockwiseAndLandsAccurately() {
    val expectedLabels = listOf("5% OFF", "10% OFF", "15% OFF", "20% OFF", "FREE DELIVERY", "RETRY")
    assertEquals(expectedLabels, SpinWheelGeometry.segments.map { it.label })

    assertEquals(0, SpinWheelGeometry.resolveSegmentIndex("5% OFF", "percent"))
    assertEquals(1, SpinWheelGeometry.resolveSegmentIndex("10% OFF", "percent"))
    assertEquals(2, SpinWheelGeometry.resolveSegmentIndex("15% OFF", "percent"))
    assertEquals(3, SpinWheelGeometry.resolveSegmentIndex("20% OFF", "percent"))
    assertEquals(4, SpinWheelGeometry.resolveSegmentIndex("FREE DELIVERY", "free_delivery"))
    assertEquals(5, SpinWheelGeometry.resolveSegmentIndex("RETRY", "retry"))

    val startingAngles = listOf(0f, 37f, 180f, 755f, 1490f)
    for (start in startingAngles) {
      for (targetIdx in 0 until SpinWheelGeometry.SEGMENT_COUNT) {
        val targetRotation = SpinWheelGeometry.computeTargetRotation(
          currentRotation = start,
          segmentIndex = targetIdx,
          extraFullTurns = 6
        )
        assertTrue(
          "Rotation must spin multiple clockwise turns",
          targetRotation - start >= 6f * 360f
        )
        assertEquals(
          "Pointer must land inside segment $targetIdx from start $start",
          targetIdx,
          SpinWheelGeometry.segmentIndexAtTop(targetRotation)
        )
      }
    }
  }

  @Test
  fun spinWheelGeometry_formatsCountdownsAndIsoTimestamps() {
    assertEquals("23:59:59", SpinWheelGeometry.formatCountdownHhMmSs(86_399_000L))
    assertEquals("00:00:00", SpinWheelGeometry.formatCountdownHhMmSs(-500L))
    val parsed = SpinWheelGeometry.parseIsoTimestampMillis("2026-11-16T12:30:00Z")
    assertTrue("ISO timestamp must parse to positive epoch millis", parsed != null && parsed > 0L)
  }

  @Test
  fun spinErrorMapper_mapsAllSpinAndCouponErrors() {
    assertTrue(SpinErrorMapper.mapSpinError("LOGIN_REQUIRED").contains("log in", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("COOLDOWN:2 hours").contains("2 hours", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("SPIN_DISABLED").contains("paused", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("CAMPAIGN_NOT_STARTED").contains("started", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("CAMPAIGN_ENDED").contains("ended", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("ACCOUNT_TOO_NEW").contains("new", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapSpinError("UnknownHostException: host").contains("offline", ignoreCase = true))

    assertTrue(SpinErrorMapper.mapCouponError("COUPON_INVALID").contains("Invalid", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapCouponError("COUPON_USED").contains("already been used", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapCouponError("COUPON_EXPIRED").contains("expired", ignoreCase = true))
    assertTrue(SpinErrorMapper.mapCouponError("COUPON_MIN_ORDER:3000").contains("3000", ignoreCase = true))
  }

  @Test
  fun spinAdMobManager_usesTestIdInDebug_prodIdInRelease_andFallsBackImmediatelyWithoutDailyCap() {
    assertEquals(
      "ca-app-pub-3940256099942544/1033173712",
      SpinAdMobInterstitialManager.resolveAdUnitId(isDebugBuild = true)
    )
    assertEquals(
      "ca-app-pub-2503424820673070/2488012556",
      SpinAdMobInterstitialManager.resolveAdUnitId(isDebugBuild = false)
    )
    assertNotEquals(
      AdMobInterstitialManager.INTERSTITIAL_AD_UNIT_ID,
      SpinAdMobInterstitialManager.PROD_SPIN_INTERSTITIAL_AD_UNIT_ID
    )

    val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).create().get()
    var completedCount = 0
    // Verify multiple spins (>= 5) never hit a custom daily cap and reveal reward immediately when unavailable
    for (i in 1..6) {
      SpinAdMobInterstitialManager.showAfterSuccessfulSpin(
        activity = activity,
        spinId = "spin-cap-test-$i"
      ) {
        completedCount++
      }
    }
    assertEquals(6, completedCount)

    // Null activity also invokes onComplete immediately so reward is never blocked
    SpinAdMobInterstitialManager.showAfterSuccessfulSpin(
      activity = null,
      spinId = "spin-null-activity"
    ) {
      completedCount++
    }
    assertEquals(7, completedCount)
  }

  @Test
  fun spinPopup_openFinishAndClose_updatesStateCleanly() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ShopViewModel(app)

    vm.openSpinPopup()
    assertTrue(vm.isSpinPopupOpen.value)
    assertNull(vm.spinResult.value)

    val result = SpinWheelResult(
      spinId = "spin-1",
      resultKind = "retry",
      label = "RETRY"
    )
    vm.onSpinAnimationFinished(result)
    assertFalse(vm.isSpinAnimating.value)
    assertEquals(result, vm.spinResult.value)

    vm.closeSpinPopup()
    assertFalse(vm.isSpinPopupOpen.value)
    assertNull(vm.spinResult.value)
  }

  @Test
  fun spinCouponCheckout_freeDeliveryAndPercentExclusivityAndCartSummary() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = ShopViewModel(app)

    val testProduct = Product(
      id = 1L,
      name = "Royal Silk Suit",
      slug = "royal-silk-suit",
      description = "Handcrafted luxury silk suit",
      shortDescription = "Luxury silk suit",
      categoryId = "women",
      sku = "AC-SILK-01",
      price = 1500.0
    )

    // Verify itemTotal calculation with valid Product
    assertEquals(3000.0, CartItem(product = testProduct, quantity = 2).itemTotal, 0.01)

    val db = com.example.data.local.ArshadDatabase.getDatabase(app)
    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
      db.couponDao().insertCoupon(
        com.example.data.local.CouponEntity(
          code = "WELCOME10",
          discountType = "PERCENTAGE",
          discountValue = 10.0,
          minOrderAmount = 500.0,
          isActive = true
        )
      )
      db.productDao().insertProduct(
        com.example.data.local.ProductEntity(
          id = 1L,
          name = "Royal Silk Suit",
          slug = "royal-silk-suit",
          description = "Handcrafted luxury silk suit",
          shortDescription = "Luxury silk suit",
          categoryId = "women",
          sku = "AC-SILK-01",
          price = 1500.0
        )
      )
      vm.repository.clearCart()
      vm.repository.addToCart(productId = 1L, size = "M", color = "Gold", quantity = 1)
    }

    val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
      vm.cartSummary.collect {}
    }
    try {
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        vm.cartSummary.value.subtotal == 1500.0
      }

      // 1. Free delivery Spin coupon removes delivery fee only; product price stays 1500.0
      vm.appliedSpinCoupon.value = SpinCouponValidation(
        code = "SPINFREE",
        kind = "free_delivery",
        discount = 200.0
      )
      composeTestRule.waitUntil(timeoutMillis = 3_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        vm.cartSummary.value.deliveryFee == 0.0 && vm.cartSummary.value.grandTotal == 1500.0
      }
      assertEquals(1500.0, vm.cartSummary.value.subtotal, 0.01)
      assertEquals(0.0, vm.cartSummary.value.discount, 0.01)
      assertEquals(0.0, vm.cartSummary.value.deliveryFee, 0.01)
      assertEquals(1500.0, vm.cartSummary.value.grandTotal, 0.01)

      // 2. Percent Spin coupon reduces product subtotal only; shipping remains 200.0 (since 1500 < 3000)
      vm.appliedSpinCoupon.value = SpinCouponValidation(
        code = "SPIN10",
        kind = "percent",
        discount = 150.0
      )
      composeTestRule.waitUntil(timeoutMillis = 3_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        vm.cartSummary.value.discount == 150.0
      }
      assertEquals(1500.0, vm.cartSummary.value.subtotal, 0.01)
      assertEquals(150.0, vm.cartSummary.value.discount, 0.01)
      assertEquals(200.0, vm.cartSummary.value.deliveryFee, 0.01)
      assertEquals(1550.0, vm.cartSummary.value.grandTotal, 0.01)

      // 3. Applying standard coupon clears Spin coupon (one coupon per order)
      vm.applyCoupon("WELCOME10")
      composeTestRule.waitUntil(timeoutMillis = 3_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        vm.appliedCouponCode.value == "WELCOME10"
      }
      assertNull(vm.appliedSpinCoupon.value)
      assertEquals("WELCOME10", vm.appliedCouponCode.value)
    } finally {
      collectJob.cancel()
    }
  }

  @Test
  fun floatingSpinAndAiButtons_doNotOverlapOnPhoneWidth() {
    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        Box(modifier = Modifier.width(360.dp).fillMaxSize()) {
          FloatingSpinAndWinButton(
            onClick = {},
            modifier = Modifier.align(Alignment.BottomStart)
          )
          FloatingAiAssistantButton(
            onClick = {},
            modifier = Modifier.align(Alignment.BottomEnd)
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val spinNode = composeTestRule.onNodeWithTag("floating_spin_button")
    val aiNode = composeTestRule.onNodeWithTag("floating_ai_button")
    spinNode.assertIsDisplayed()
    aiNode.assertIsDisplayed()

    val spinBounds = spinNode.getBoundsInRoot()
    val aiBounds = aiNode.getBoundsInRoot()
    assertTrue(
      "Spin button (${spinBounds.right}) must sit strictly to the left of AI button (${aiBounds.left})",
      spinBounds.right < aiBounds.left
    )
  }

  @Test
  fun spinPopupUi_loggedOutShowsLoginButtonAndDisablesSpinNow() {
    var loginClicked = false
    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        SpinAndWinPopupContent(
          isLoggedIn = false,
          spinStatus = SpinStatus(enabled = true, showOnHomepage = true, canSpin = true),
          isLoading = false,
          isSpinning = false,
          wheelRotationDegrees = 0f,
          pointerFlickDegrees = 0f,
          spinResult = null,
          spinError = null,
          countdownText = "",
          isMuted = false,
          onToggleMute = {},
          onSpinClick = {},
          onLoginClick = { loginClicked = true },
          onCloseClick = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Spin & Win").assertIsDisplayed()
    composeTestRule.onNodeWithText("One spin every 24 hours.").assertIsDisplayed()
    composeTestRule.onNodeWithTag("spin_now_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("spin_login_button").assertIsEnabled().performClick()
    assertTrue(loginClicked)
  }

  @Test
  fun spinPopupUi_winAndRetryResultsRenderProperly() {
    val winResult = SpinWheelResult(
      spinId = "sp-1",
      resultKind = "percent",
      label = "15% OFF",
      couponCode = "SPIN15-ARSHAD",
      couponExpiresAt = "2026-11-20T23:59:59Z"
    )
    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        SpinAndWinPopupContent(
          isLoggedIn = true,
          spinStatus = SpinStatus(enabled = true, showOnHomepage = true, canSpin = false),
          isLoading = false,
          isSpinning = false,
          wheelRotationDegrees = 2190f,
          pointerFlickDegrees = 0f,
          spinResult = winResult,
          spinError = null,
          countdownText = "23:59:10",
          isMuted = false,
          onToggleMute = {},
          onSpinClick = {},
          onLoginClick = {},
          onCloseClick = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("You won 15% OFF").assertIsDisplayed()
    composeTestRule.onNodeWithText("SPIN15-ARSHAD").assertIsDisplayed()
    composeTestRule.onNodeWithText("Next spin in 23:59:10").assertIsDisplayed()
    composeTestRule.onNodeWithTag("spin_copy_coupon_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("spin_result_close_button").assertIsDisplayed()
  }

  @Test
  fun spinPopupUi_retryResultShowsFriendlyMessageWithoutCoupon() {
    val retryResult = SpinWheelResult(
      spinId = "sp-2",
      resultKind = "retry",
      label = "RETRY",
      couponCode = null
    )
    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        SpinAndWinPopupContent(
          isLoggedIn = true,
          spinStatus = SpinStatus(enabled = true, showOnHomepage = true, canSpin = false),
          isLoading = false,
          isSpinning = false,
          wheelRotationDegrees = 2190f,
          pointerFlickDegrees = 0f,
          spinResult = retryResult,
          spinError = null,
          countdownText = "23:59:58",
          isMuted = true,
          onToggleMute = {},
          onSpinClick = {},
          onLoginClick = {},
          onCloseClick = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("spin_result_retry_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("No reward this time. Try again in 24 hours.").assertIsDisplayed()
    composeTestRule.onNodeWithTag("spin_copy_coupon_button").assertDoesNotExist()
  }
}
