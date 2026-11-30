package com.example

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiErrorType
import com.example.data.ai.AiResponseStatus
import com.example.data.ai.ChatMessage
import com.example.data.ai.ChatSender
import com.example.data.ai.GeminiAiService
import com.example.data.model.AppSettings
import com.example.data.model.Product
import com.example.ui.screens.AiAssistantDialogContent
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class AiAssistantStreamingAndRecoveryTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private val sampleProducts = listOf(
    Product(
      id = 101L,
      name = "Royal Gold Festive Suit",
      slug = "royal-gold-festive-suit",
      description = "Handcrafted embroidered festive 3-piece ensemble.",
      shortDescription = "Embroidered Festive Suit",
      categoryId = "festive_wear",
      sku = "AC-101",
      price = 6500.0,
      salePrice = 5499.0,
      stock = 12,
      sizes = listOf("S", "M", "L"),
      isActive = true
    ),
    Product(
      id = 102L,
      name = "Classic Black Silk Kurta",
      slug = "classic-black-silk-kurta",
      description = "Premium stitched black cotton-silk men's kurta.",
      shortDescription = "Men's Silk Kurta",
      categoryId = "mens_kurta",
      sku = "AC-102",
      price = 3800.0,
      stock = 8,
      sizes = listOf("M", "L", "XL"),
      isActive = true
    )
  )

  private val defaultSettings = AppSettings(
    whatsappNumber = "03413399629",
    defaultDeliveryFee = 200.0,
    freeDeliveryThreshold = 3000.0,
    isFreeDeliveryEnabled = true
  )

  private fun buildSseEvent(text: String, finishReason: String? = null, isThought: Boolean = false): String {
    val part = JSONObject().apply {
      put("text", text)
      if (isThought) put("thought", true)
    }
    val candidate = JSONObject().apply {
      put("content", JSONObject().apply {
        put("role", "model")
        put("parts", JSONArray().put(part))
      })
      if (finishReason != null) put("finishReason", finishReason)
    }
    val root = JSONObject().put("candidates", JSONArray().put(candidate))
    return "data: $root\n\n"
  }

  private fun createServiceWithInterceptor(
    key: String = "test-api-key",
    interceptor: Interceptor
  ): GeminiAiService {
    val client = OkHttpClient.Builder()
      .addInterceptor(interceptor)
      .build()
    return GeminiAiService(
      customHttpClient = client,
      baseUrlOverride = "https://mock.generativelanguage.local/v1beta",
      apiKeyProvider = { key }
    )
  }

  @Test
  fun sseStreaming_combinesDelayedChunksInOrder_hidesPartialTag_andExtractsProducts() = runBlocking {
    val service = createServiceWithInterceptor { chain ->
      val req = chain.request()
      assertTrue(req.url.toString().contains("streamGenerateContent"))
      assertTrue(req.url.toString().contains("alt=sse"))

      // Verify maxOutputTokens raised cleanly above 500
      val bodyBuffer = Buffer()
      req.body?.writeTo(bodyBuffer)
      val payload = JSONObject(bodyBuffer.readUtf8())
      assertEquals(4096, payload.getJSONObject("generationConfig").getInt("maxOutputTokens"))

      val pipedOut = PipedOutputStream()
      val pipedIn = PipedInputStream(pipedOut, 8192)
      Thread {
        try {
          pipedOut.write(buildSseEvent("Internal thought...", isThought = true).toByteArray())
          pipedOut.flush()
          pipedOut.write(buildSseEvent("Aap chat mein hi hamari collections explore kar sakte hain! [ID:").toByteArray())
          pipedOut.flush()
          Thread.sleep(60)
          pipedOut.write(buildSseEvent("101] ").toByteArray())
          pipedOut.flush()
          Thread.sleep(60)
          pipedOut.write(buildSseEvent("Yeh royal festive suit Eid ke liye best hai [ID:102].", finishReason = "STOP").toByteArray())
          pipedOut.flush()
        } finally {
          pipedOut.close()
        }
      }.start()

      val responseBody = object : okhttp3.ResponseBody() {
        override fun contentType() = "text/event-stream; charset=utf-8".toMediaType()
        override fun contentLength() = -1L
        override fun source(): BufferedSource = pipedIn.source().buffer()
      }

      Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(responseBody)
        .build()
    }

    val partialUpdates = mutableListOf<String>()
    val outcome = service.streamResponse(
      userPrompt = "Eid ke liye festive suit aur kurta dikhayein",
      chatHistory = emptyList(),
      allProducts = sampleProducts,
      settings = defaultSettings,
      onPartialText = { partialUpdates.add(it) }
    )

    assertTrue("Expected complete outcome", outcome.isComplete)
    assertEquals("STOP", outcome.finishReason)
    assertEquals(AiErrorType.NONE, outcome.errorType)
    assertFalse("Thought text must never appear", outcome.text.contains("Internal thought"))
    assertFalse("Partial [ID: tag must never flash during streaming", partialUpdates.any { it.contains("[ID:") })
    assertEquals(
      "Aap chat mein hi hamari collections explore kar sakte hain! Yeh royal festive suit Eid ke liye best hai.",
      outcome.text.replace("  ", " ").replace(" .", ".")
    )
    assertEquals(listOf(101L, 102L), outcome.recommendedProducts.map { it.id })
  }

  @Test
  fun maxTokensCutoff_automaticallyContinuesAndCompletesSentence() = runBlocking {
    val callCount = AtomicInteger(0)
    val service = createServiceWithInterceptor { chain ->
      val attempt = callCount.incrementAndGet()
      val req = chain.request()
      val ssePayload = if (attempt == 1) {
        buildSseEvent(
          "Aap chat mein hi hamari collections explore kar sakte hain! Yeh rahe humare kuch ",
          finishReason = "MAX_TOKENS"
        )
      } else {
        // Second continuation call must include the previously generated assistant turn
        val buf = Buffer()
        req.body?.writeTo(buf)
        val contents = JSONObject(buf.readUtf8()).getJSONArray("contents")
        val lastModelText = contents.getJSONObject(contents.length() - 2)
          .getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(lastModelText.contains("Yeh rahe humare kuch"))

        buildSseEvent(
          "best-selling embroidered festive suits [ID:101] jo cashmere-soft fabric aur cash on delivery ke sath 2-4 din mein mil jaate hain.",
          finishReason = "STOP"
        )
      }

      Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(ssePayload.toResponseBody("text/event-stream".toMediaType()))
        .build()
    }

    val outcome = service.streamResponse(
      userPrompt = "Hamari collection ki tafseel batayein",
      chatHistory = emptyList(),
      allProducts = sampleProducts,
      settings = defaultSettings
    )

    assertEquals(2, callCount.get())
    assertTrue("Continued response should finish completely", outcome.isComplete)
    assertEquals("STOP", outcome.finishReason)
    assertTrue(outcome.text.contains("Yeh rahe humare kuch best-selling embroidered festive suits"))
    assertTrue(outcome.text.endsWith("2-4 din mein mil jaate hain."))
    assertEquals(listOf(101L), outcome.recommendedProducts.map { it.id })
  }

  @Test
  fun streamInterruptedMidSentence_retriesThenPreservesPartialTextWithErrorAndRetry() = runBlocking {
    val callCount = AtomicInteger(0)
    val service = createServiceWithInterceptor { chain ->
      callCount.incrementAndGet()
      val req = chain.request()
      // Stream delivers half a sentence then drops with IOException mid-read
      val firstPart = buildSseEvent("Aap chat mein hi hamari collections ")
      val failingSource = object : ForwardingSource(Buffer().writeUtf8(firstPart)) {
        private var drainedFirst = false
        override fun read(sink: Buffer, byteCount: Long): Long {
          if (!drainedFirst) {
            drainedFirst = true
            return super.read(sink, byteCount)
          }
          throw IOException("Connection reset by peer mid-stream")
        }
      }
      val body = object : okhttp3.ResponseBody() {
        override fun contentType() = "text/event-stream".toMediaType()
        override fun contentLength() = -1L
        override fun source(): BufferedSource = failingSource.buffer()
      }
      Response.Builder()
        .request(req)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(body)
        .build()
    }

    val outcome = service.streamResponse(
      userPrompt = "Products batayein",
      chatHistory = emptyList(),
      allProducts = sampleProducts,
      settings = defaultSettings
    )

    assertTrue("Retries must run on transient stream drop", callCount.get() >= 2)
    assertFalse("Must NEVER mark interrupted response complete", outcome.isComplete)
    assertEquals(AiErrorType.STREAM_INTERRUPTED, outcome.errorType)
    assertTrue("Partial streamed text must be preserved", outcome.text.contains("Aap chat mein hi hamari collections"))
    assertTrue("Error notice should guide customer cleanly", outcome.userFriendlyErrorMessage.contains("Retry", ignoreCase = true))
  }

  @Test
  fun timeoutAndRateLimit_retryAndRecoverCleanly_orSurfaceFriendlyBilingualError() = runBlocking {
    // 1. Timeout on attempt 1 -> succeeds on attempt 2
    val timeoutAttempts = AtomicInteger(0)
    val recoverService = createServiceWithInterceptor { chain ->
      if (timeoutAttempts.incrementAndGet() == 1) {
        throw SocketTimeoutException("Slow mobile connection timeout")
      }
      val sse = buildSseEvent("Jee bilkul! Delivery Rs. 200 hai aur 2-4 din mein ho jati hai.", finishReason = "STOP")
      Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(sse.toResponseBody("text/event-stream".toMediaType()))
        .build()
    }

    val recovered = recoverService.streamResponse(
      userPrompt = "Delivery kitne din mein milti hai?",
      chatHistory = emptyList(),
      allProducts = sampleProducts,
      settings = defaultSettings
    )
    assertEquals(2, timeoutAttempts.get())
    assertTrue(recovered.isComplete)
    assertTrue(recovered.text.contains("2-4 din mein ho jati hai"))

    // 2. Persistent 429 rate limit -> returns RATE_LIMIT bilingual error without silent fake answer
    val rateLimitService = createServiceWithInterceptor { chain ->
      Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(429)
        .message("Too Many Requests")
        .body("{\"error\":{\"message\":\"Quota exceeded\"}}".toResponseBody("application/json".toMediaType()))
        .build()
    }
    val rateLimited = rateLimitService.streamResponse(
      userPrompt = "Help please",
      chatHistory = emptyList(),
      allProducts = sampleProducts,
      settings = defaultSettings
    )
    assertFalse(rateLimited.isComplete)
    assertEquals(AiErrorType.RATE_LIMIT, rateLimited.errorType)
    assertTrue(rateLimited.userFriendlyErrorMessage.contains("Rate limit", ignoreCase = true))
  }

  @Test
  fun conversationHistory_preservesMultiTurnContext_withoutDuplicatingPromptOrErrorTurns() {
    val service = GeminiAiService()
    val history = (1..8).flatMap { idx ->
      listOf(
        ChatMessage(id = "u$idx", sender = ChatSender.USER, text = "Question $idx"),
        ChatMessage(id = "a$idx", sender = ChatSender.ASSISTANT, text = "Complete answer $idx")
      )
    } + listOf(
      ChatMessage(
        id = "err_1",
        sender = ChatSender.ASSISTANT,
        text = "Connection failed",
        isError = true,
        status = AiResponseStatus.ERROR
      ),
      ChatMessage(id = "u_current", sender = ChatSender.USER, text = "Follow up price?")
    )

    val contents = service.buildContentsArray(history, "Follow up price?")
    val texts = (0 until contents.length()).map { i ->
      contents.getJSONObject(i).getString("role") + ":" +
        contents.getJSONObject(i).getJSONArray("parts").getJSONObject(0).getString("text")
    }

    assertTrue("All earlier conversation turns should be preserved (>6 messages)", contents.length() > 6)
    assertFalse("Error turns must be excluded from prompt context", texts.any { it.contains("Connection failed") })
    assertEquals(1, texts.count { it == "user:Follow up price?" })
    assertEquals("user:Follow up price?", texts.last())
  }

  private fun waitUntilIdleOnMain(condition: () -> Boolean, timeoutMs: Long = 6000) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition() && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      Thread.sleep(20)
    }
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
  }

  @Test
  fun viewModel_continuousQuestions_andRetry_preserveHistoryWithoutOverlapping() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ShopViewModel(app)
    val failFirstAttempt = AtomicInteger(0)

    viewModel.geminiAiService = createServiceWithInterceptor { chain ->
      val call = failFirstAttempt.incrementAndGet()
      val buf = Buffer()
      chain.request().body?.writeTo(buf)
      val promptJson = buf.readUtf8()

      // First question succeeds; second question fails on all retries, then succeeds when user clicks Retry
      if (promptJson.contains("Second question") && call in 2..4) {
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(503)
          .message("Service Unavailable")
          .body("{}".toResponseBody("application/json".toMediaType()))
          .build()
      } else {
        val reply = if (promptJson.contains("Second question")) {
          "Second complete answer delivered after retry."
        } else {
          "First complete answer about our festive wear."
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(buildSseEvent(reply, finishReason = "STOP").toResponseBody("text/event-stream".toMediaType()))
          .build()
      }
    }

    // Question 1
    viewModel.sendAiUserMessage("First question")
    waitUntilIdleOnMain({ !viewModel.isAiThinking.value })
    assertFalse(viewModel.isAiThinking.value)
    assertTrue(viewModel.aiMessages.value.any { it.text == "First complete answer about our festive wear." && !it.isIncomplete })

    // Question 2 (fails cleanly, surfaces retry option)
    viewModel.sendAiUserMessage("Second question")
    waitUntilIdleOnMain({ !viewModel.isAiThinking.value }, timeoutMs = 10_000)
    assertFalse(viewModel.isAiThinking.value)
    val failedMsg = viewModel.aiMessages.value.last()
    assertTrue(failedMsg.isIncomplete)
    assertTrue(failedMsg.canRetry)

    // Retry replaces only failed bubble and keeps entire conversation history
    viewModel.retryAiMessage(failedMsg)
    waitUntilIdleOnMain({ !viewModel.isAiThinking.value })
    assertFalse(viewModel.isAiThinking.value)

    val allTexts = viewModel.aiMessages.value.map { it.text }
    assertTrue(allTexts.contains("First question"))
    assertTrue(allTexts.contains("First complete answer about our festive wear."))
    assertEquals(1, allTexts.count { it == "Second question" })
    assertTrue(allTexts.contains("Second complete answer delivered after retry."))
    assertFalse(viewModel.aiMessages.value.last().isIncomplete)
  }

  @Test
  fun ui_displaysLongCompleteResponse_incompleteRetryBanner_andThinkingIndicator() {
    val longResponse = buildString {
      append("Assalam-o-Alaikum! Arshad Collection ke premium Eid catalogue ki mukammal tafseel:\n\n")
      repeat(8) { idx ->
        append("${idx + 1}. Royal Embroidered 3-Piece Lawn Suit with organza dupatta aur pure cotton trouser available in S, M, L.\n")
      }
      append("\nDelivery charges across Pakistan Rs. 200 hain aur order 2-4 business days mein mil jata hai.")
    }

    val incompleteMsg = ChatMessage(
      id = "inc_1",
      sender = ChatSender.ASSISTANT,
      text = "Aap chat mein hi hamari collections explore kar sakte hain! Yeh rahe humare kuch",
      status = AiResponseStatus.INCOMPLETE,
      isError = true,
      errorNotice = "Jawab aate waqt connection disconnect ho gaya. Complete karne ke liye Retry dabayein.",
      canRetry = true,
      retryPrompt = "Collections batayein"
    )

    val longCompletedMsg = ChatMessage(
      id = "long_1",
      sender = ChatSender.ASSISTANT,
      text = longResponse,
      recommendedProducts = sampleProducts,
      status = AiResponseStatus.COMPLETED
    )

    var retried = false
    var thinkingState by androidx.compose.runtime.mutableStateOf(true)
    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        AiAssistantDialogContent(
          messages = listOf(incompleteMsg, longCompletedMsg),
          isThinking = thinkingState,
          suggestedPrompts = emptyList(),
          whatsappNumber = "03413399629",
          onDismiss = {},
          onClearChat = {},
          onSendMessage = {},
          onProductClick = {},
          onRetryMessage = {
            if (it.id == "inc_1") retried = true
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_thinking_indicator").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_message_text_long_1").assertIsDisplayed()
    composeTestRule.onNodeWithText("Royal Gold Festive Suit").assertIsDisplayed()

    // Stop active generation so Retry button becomes interactive
    thinkingState = false
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_chat_messages").performScrollToIndex(0)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_incomplete_banner_inc_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_retry_button_inc_1").performClick()
    assertTrue("Clicking Retry Response must invoke onRetryMessage", retried)
  }
}
