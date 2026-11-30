package com.example.data.ai

import com.example.data.model.Product
import java.util.UUID

enum class ChatSender {
  USER,
  ASSISTANT,
  SYSTEM
}

enum class AiResponseStatus {
  STREAMING,
  COMPLETED,
  INCOMPLETE,
  ERROR
}

enum class AiErrorType {
  NONE,
  NETWORK_OFFLINE,
  TIMEOUT,
  RATE_LIMIT,
  SERVER_ERROR,
  API_ERROR,
  STREAM_INTERRUPTED,
  TOKEN_LIMIT_REACHED,
  EMPTY_RESPONSE
}

data class ChatMessage(
  val id: String = UUID.randomUUID().toString(),
  val sender: ChatSender,
  val text: String,
  val timestamp: Long = System.currentTimeMillis(),
  val recommendedProducts: List<Product> = emptyList(),
  val isError: Boolean = false,
  val showWhatsAppButton: Boolean = false,
  val status: AiResponseStatus = AiResponseStatus.COMPLETED,
  val errorType: AiErrorType = AiErrorType.NONE,
  val errorNotice: String = "",
  val finishReason: String = "",
  val canRetry: Boolean = false,
  val retryPrompt: String = ""
) {
  val isStreaming: Boolean
    get() = status == AiResponseStatus.STREAMING

  val isIncomplete: Boolean
    get() = status == AiResponseStatus.INCOMPLETE || status == AiResponseStatus.ERROR
}
