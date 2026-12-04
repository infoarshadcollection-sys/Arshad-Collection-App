package com.example

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class SystemBarsVisibilityTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `mainActivity disables immersive fullscreen and keeps status and navigation bars visible across themes`() {
    composeRule.waitForIdle()

    val activity = composeRule.activity
    val window = activity.window
    val controller = WindowCompat.getInsetsController(window, window.decorView)

    // Root safe-area container is mounted inside MainActivity
    composeRule.onNodeWithTag("main_activity_safe_root").assertIsDisplayed()

    // Immersive full-screen flags must be disabled
    assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
    assertEquals(
      WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
      controller.systemBarsBehavior
    )

    // Default Website White & Gold light theme keeps dark status & navigation bar icons on white bars
    assertTrue(controller.isAppearanceLightStatusBars)
    assertTrue(controller.isAppearanceLightNavigationBars)

    // Switching to Dark Mode updates bar appearance to light (white) icons
    val viewModel = ViewModelProvider(activity)[ShopViewModel::class.java]
    composeRule.runOnUiThread {
      viewModel.setThemeMode("DARK")
    }
    composeRule.waitForIdle()
    assertFalse(controller.isAppearanceLightStatusBars)
    assertFalse(controller.isAppearanceLightNavigationBars)

    // Restore Website White & Gold (LIGHT) Mode and verify regaining focus clears any transient/fullscreen state
    composeRule.runOnUiThread {
      viewModel.setThemeMode("LIGHT")
      window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
      controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      activity.onWindowFocusChanged(true)
    }
    composeRule.waitForIdle()

    assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
    assertEquals(
      WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
      controller.systemBarsBehavior
    )
    assertTrue(controller.isAppearanceLightStatusBars)
    assertTrue(controller.isAppearanceLightNavigationBars)
  }
}
