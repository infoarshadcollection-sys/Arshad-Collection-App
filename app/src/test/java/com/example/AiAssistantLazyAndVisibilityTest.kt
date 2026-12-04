package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.GeminiAiService
import com.example.data.local.AuthSessionManager
import com.example.data.model.Product
import com.example.data.supabase.SupabaseConfig
import com.example.ui.screens.MainScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class AiAssistantLazyAndVisibilityTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    clearAllPrefs()
  }

  @After
  fun tearDown() {
    clearAllPrefs()
  }

  private fun clearAllPrefs() {
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences(AuthSessionManager.CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_session_crypto_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    SupabaseConfig(app).clearCredentials()
  }

  private fun waitUntilIdle(condition: () -> Boolean, timeoutMs: Long = 5000L) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition() && System.currentTimeMillis() < deadline) {
      ShadowLooper.idleMainLooper()
      Thread.sleep(20)
    }
    ShadowLooper.idleMainLooper()
  }

  private fun buildSseReply(text: String): String {
    val part = JSONObject().put("text", text)
    val candidate = JSONObject().apply {
      put("content", JSONObject().apply {
        put("role", "model")
        put("parts", JSONArray().put(part))
      })
      put("finishReason", "STOP")
    }
    val root = JSONObject().put("candidates", JSONArray().put(candidate))
    return "data: $root\n\n"
  }

  @Test
  fun floatingAiButton_shownOnlyOnHomeScreen_hiddenOnAllOtherTabsAndScreens() {
    val viewModel = ShopViewModel(app)
    viewModel.currentScreen.value = "main"
    viewModel.selectedTab.value = 0

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        MainScreen(viewModel = viewModel)
      }
    }
    composeRule.waitForIdle()

    // Visible on Home tab (selectedTab == 0)
    composeRule.onNodeWithTag("floating_ai_button").assertIsDisplayed()

    // Hidden on Categories (1), Search (2), Cart (3), Account (4)
    listOf(1, 2, 3, 4).forEach { tab ->
      composeRule.runOnUiThread { viewModel.selectedTab.value = tab }
      composeRule.waitForIdle()
      composeRule.onAllNodesWithTag("floating_ai_button").assertCountEquals(0)
    }

    // Back to Home -> visible again
    composeRule.runOnUiThread { viewModel.selectedTab.value = 0 }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("floating_ai_button").assertIsDisplayed()

    // Hidden on Login, Flash Sale, Checkout, Product Detail
    composeRule.runOnUiThread { viewModel.currentScreen.value = "login" }
    composeRule.waitForIdle()
    composeRule.onAllNodesWithTag("floating_ai_button").assertCountEquals(0)

    composeRule.runOnUiThread { viewModel.currentScreen.value = "flash_sale" }
    composeRule.waitForIdle()
    composeRule.onAllNodesWithTag("floating_ai_button").assertCountEquals(0)

    composeRule.runOnUiThread {
      viewModel.selectProduct(
        Product(
          id = 999L,
          name = "Test Festive Kurta",
          slug = "test-festive-kurta",
          description = "Cotton silk",
          shortDescription = "Kurta",
          categoryId = "mens_kurta",
          sku = "AC-999",
          price = 3500.0,
          stock = 5,
          isActive = true
        )
      )
    }
    composeRule.waitForIdle()
    composeRule.onAllNodesWithTag("floating_ai_button").assertCountEquals(0)
  }

  @Test
  fun aiService_doesNotInitializeInBackground_initializesOnceOnButtonTap() {
    val viewModel = ShopViewModel(app)
    val factoryInitCount = AtomicInteger(0)
    val apiCallCount = AtomicInteger(0)

    viewModel.geminiAiServiceFactory = {
      factoryInitCount.incrementAndGet()
      val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
          apiCallCount.incrementAndGet()
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(buildSseReply("Welcome reply").toResponseBody("text/event-stream".toMediaType()))
            .build()
        }
        .build()
      GeminiAiService(
        customHttpClient = client,
        baseUrlOverride = "https://mock.generativelanguage.local/v1beta",
        apiKeyProvider = { "test-key" }
      )
    }

    viewModel.currentScreen.value = "main"
    viewModel.selectedTab.value = 0

    // Before tapping AI button: zero initialization and zero API calls
    assertFalse("AI must NOT initialize on ViewModel creation", viewModel.isAiInitialized.value)
    assertEquals(0, factoryInitCount.get())
    assertEquals(0, apiCallCount.get())
    assertTrue(viewModel.aiMessages.value.isEmpty())

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        MainScreen(viewModel = viewModel)
      }
    }
    composeRule.waitForIdle()

    // Still uninitialized after rendering Home screen and switching tabs
    composeRule.runOnUiThread { viewModel.selectedTab.value = 2 }
    composeRule.waitForIdle()
    composeRule.runOnUiThread { viewModel.selectedTab.value = 0 }
    composeRule.waitForIdle()
    assertFalse("AI must NOT initialize in background", viewModel.isAiInitialized.value)
    assertEquals(0, factoryInitCount.get())
    assertEquals(0, apiCallCount.get())

    // Tap the AI button -> initializes once and opens dialog without making API calls
    composeRule.onNodeWithTag("floating_ai_button").performClick()
    composeRule.waitForIdle()
    assertTrue(viewModel.isAiInitialized.value)
    assertTrue(viewModel.isAiAssistantOpen.value)
    assertEquals(1, factoryInitCount.get())
    assertEquals(0, apiCallCount.get())
    assertEquals(1, viewModel.aiMessages.value.size)

    // Close and tap AI button again -> does NOT re-initialize or reload
    composeRule.runOnUiThread { viewModel.closeAiAssistant() }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("floating_ai_button").performClick()
    composeRule.waitForIdle()
    assertEquals(1, factoryInitCount.get())
    assertEquals(0, apiCallCount.get())
  }

  @Test
  fun sendAiUserMessage_preventsDuplicateAndRepeatedApiCalls() {
    val viewModel = ShopViewModel(app)
    val apiCallCount = AtomicInteger(0)

    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        apiCallCount.incrementAndGet()
        val buf = okio.Buffer()
        chain.request().body?.writeTo(buf)
        val reqBody = buf.readUtf8()
        Thread.sleep(150)
        val replyText = if (reqBody.contains("return policy")) {
          "We offer a 7-day hassle-free return policy."
        } else {
          "Delivery fee is Rs. 200 across Pakistan."
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(buildSseReply(replyText).toResponseBody("text/event-stream".toMediaType()))
          .build()
      }
      .build()

    viewModel.geminiAiService = GeminiAiService(
      customHttpClient = client,
      baseUrlOverride = "https://mock.generativelanguage.local/v1beta",
      apiKeyProvider = { "test-key" }
    )

    // Concurrent calls while request is already in-flight should only trigger 1 API call
    viewModel.sendAiUserMessage("What are delivery charges?")
    viewModel.sendAiUserMessage("What are delivery charges?")
    viewModel.sendAiUserMessage("Another question while thinking")
    waitUntilIdle({ !viewModel.isAiThinking.value })

    assertEquals(1, apiCallCount.get())

    // Immediate rapid duplicate tap is debounced (no duplicate bubble, no extra API call)
    val countAfterFirst = viewModel.aiMessages.value.size
    viewModel.sendAiUserMessage("What are delivery charges?")
    assertEquals(countAfterFirst, viewModel.aiMessages.value.size)
    assertEquals(1, apiCallCount.get())

    // Ask a different question -> triggers 2nd API call
    viewModel.sendAiUserMessage("What is your return policy?")
    waitUntilIdle({ !viewModel.isAiThinking.value })
    assertEquals(2, apiCallCount.get())

    // Repeating the earlier completed question in the same session reuses cached answer with ZERO extra API calls
    viewModel.sendAiUserMessage("What are delivery charges?")
    waitUntilIdle({ !viewModel.isAiThinking.value })
    assertEquals(2, apiCallCount.get())
    assertEquals(2, viewModel.aiMessages.value.count { it.text == "Delivery fee is Rs. 200 across Pakistan." })
  }
}
