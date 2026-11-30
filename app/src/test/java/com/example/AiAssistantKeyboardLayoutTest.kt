package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.ai.ChatMessage
import com.example.data.ai.ChatSender
import com.example.ui.screens.AiAssistantDialogContent
import com.example.ui.theme.ArshadCollectionTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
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
class AiAssistantKeyboardLayoutTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private fun sampleMessages(count: Int): List<ChatMessage> {
    return (1..count).map { index ->
      ChatMessage(
        id = "msg_$index",
        sender = if (index % 2 == 1) ChatSender.ASSISTANT else ChatSender.USER,
        text = if (index == count) {
          "Latest message #$index: Royal Gold Bridals start from PKR 12,500."
        } else {
          "Sample conversation message #$index about Arshad Collection luxury suits and delivery across Pakistan."
        }
      )
    }
  }

  @Test
  fun keyboardOpen_keepsHeaderFixed_resizesMessages_keepsInputAndLatestMessageVisible() {
    var imeBottom by mutableStateOf(0.dp)
    val messages = sampleMessages(12)

    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .testTag("root_container")
        ) {
          AiAssistantDialogContent(
            messages = messages,
            isThinking = false,
            suggestedPrompts = listOf("New Arrivals", "Track Order"),
            whatsappNumber = "03413399629",
            onDismiss = {},
            onClearChat = {},
            onSendMessage = {},
            onProductClick = {},
            simulatedImeBottom = imeBottom
          )
        }
      }
    }

    composeTestRule.waitForIdle()

    val rootBoundsClosed = composeTestRule.onNodeWithTag("root_container").getBoundsInRoot()
    val headerBoundsClosed = composeTestRule.onNodeWithTag("ai_chat_header").getBoundsInRoot()
    val messagesBoundsClosed = composeTestRule.onNodeWithTag("ai_chat_messages").getBoundsInRoot()
    val inputBoundsClosed = composeTestRule.onNodeWithTag("ai_chat_input_bar").getBoundsInRoot()

    composeTestRule.onNodeWithText("Latest message #12: Royal Gold Bridals start from PKR 12,500.")
      .assertIsDisplayed()

    // Open mobile keyboard (300.dp)
    imeBottom = 300.dp
    composeTestRule.waitForIdle()

    val headerBoundsOpen = composeTestRule.onNodeWithTag("ai_chat_header").getBoundsInRoot()
    val messagesBoundsOpen = composeTestRule.onNodeWithTag("ai_chat_messages").getBoundsInRoot()
    val inputBoundsOpen = composeTestRule.onNodeWithTag("ai_chat_input_bar").getBoundsInRoot()

    // 1. Header stays fixed at the exact same top position
    assertEquals(
      "Header top must stay fixed when keyboard opens",
      headerBoundsClosed.top.value,
      headerBoundsOpen.top.value,
      1.0f
    )

    // 2. Input bar sits completely above the 300.dp keyboard
    val keyboardTop = rootBoundsClosed.bottom - 300.dp
    assertTrue(
      "Input bar bottom (${inputBoundsOpen.bottom}) must be above keyboard top ($keyboardTop)",
      inputBoundsOpen.bottom <= keyboardTop
    )
    assertTrue(
      "Input bar must move up when keyboard opens",
      inputBoundsOpen.bottom < inputBoundsClosed.bottom - 200.dp
    )

    // 3. Messages area resizes smaller cleanly without overlap
    val closedMessagesHeight = messagesBoundsClosed.bottom - messagesBoundsClosed.top
    val openMessagesHeight = messagesBoundsOpen.bottom - messagesBoundsOpen.top
    assertTrue(
      "Messages height ($openMessagesHeight) must shrink when keyboard opens ($closedMessagesHeight)",
      openMessagesHeight < closedMessagesHeight
    )
    assertTrue(
      "Messages area must still have positive visible height",
      openMessagesHeight > 80.dp
    )
    assertTrue(
      "Header must not overlap messages area",
      headerBoundsOpen.bottom <= messagesBoundsOpen.top
    )
    assertTrue(
      "Messages area must not overlap input bar",
      messagesBoundsOpen.bottom <= inputBoundsOpen.top
    )

    // 4. Latest message remains visible when keyboard opens
    composeTestRule.onNodeWithTag("ai_chat_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_chat_input_bar").assertIsDisplayed()
    composeTestRule.onNodeWithText("Latest message #12: Royal Gold Bridals start from PKR 12,500.")
      .assertIsDisplayed()
  }

  @Test
  fun sendingMessage_withKeyboardOpen_autoScrollsToNewMessage() {
    var chatMessages by mutableStateOf(sampleMessages(10))

    composeTestRule.setContent {
      ArshadCollectionTheme(darkTheme = true) {
        AiAssistantDialogContent(
          messages = chatMessages,
          isThinking = false,
          suggestedPrompts = listOf("New Arrivals"),
          whatsappNumber = "03413399629",
          onDismiss = {},
          onClearChat = {},
          onSendMessage = { text ->
            chatMessages = chatMessages + ChatMessage(
              id = "msg_${chatMessages.size + 1}",
              sender = ChatSender.USER,
              text = text
            )
          },
          onProductClick = {},
          simulatedImeBottom = 300.dp
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ai_chat_input_field")
      .performTextInput("Do you have Ajrak shawls in stock?")
    composeTestRule.onNodeWithTag("ai_chat_send_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Do you have Ajrak shawls in stock?")
      .assertIsDisplayed()
  }
}
