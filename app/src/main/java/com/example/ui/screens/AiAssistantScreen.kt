package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.ai.ChatMessage
import com.example.data.ai.ChatSender
import com.example.data.model.Product
import com.example.ui.components.ArshadBrandLogo
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CurrencyFormatter
import com.example.util.WhatsAppHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FloatingAiAssistantButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val infiniteTransition = rememberInfiniteTransition(label = "pulse")
  val pulseScale by infiniteTransition.animateFloat(
    initialValue = 1f,
    targetValue = 1.05f,
    animationSpec = infiniteRepeatable(
      animation = tween(1500, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "scale"
  )

  Surface(
    onClick = onClick,
    modifier = modifier
      .padding(bottom = 12.dp, end = 16.dp)
      .graphicsLayer(scaleX = pulseScale, scaleY = pulseScale)
      .shadow(6.dp, RoundedCornerShape(20.dp))
      .testTag("floating_ai_button"),
    shape = RoundedCornerShape(20.dp),
    color = Color.Transparent
  ) {
    Box(
      modifier = Modifier
        .background(
          brush = Brush.horizontalGradient(
            colors = listOf(
              GoldPrimary,
              GoldDark,
              GoldLight
            )
          ),
          shape = RoundedCornerShape(20.dp)
        )
        .border(1.dp, GoldLight.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
        .padding(horizontal = 12.dp, vertical = 8.dp),
      contentAlignment = Alignment.Center
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Icon(
          imageVector = Icons.Default.AutoAwesome,
          contentDescription = "AI",
          tint = BlackMain,
          modifier = Modifier.size(16.dp)
        )
        Text(
          text = "AI",
          color = BlackMain,
          fontWeight = FontWeight.ExtraBold,
          fontSize = 13.sp,
          letterSpacing = 0.5.sp
        )
      }
    }
  }
}

@Composable
fun AiAssistantDialog(
  viewModel: ShopViewModel,
  onDismiss: () -> Unit,
  onProductClick: (Product) -> Unit
) {
  val messages by viewModel.aiMessages.collectAsState()
  val isThinking by viewModel.isAiThinking.collectAsState()
  val settings by viewModel.appSettings.collectAsState()
  val suggestedPrompts = viewModel.aiSuggestedPrompts

  // Handle hardware / gesture Back to close the assistant
  BackHandler(enabled = true) {
    onDismiss()
  }

  AiAssistantDialogContent(
    messages = messages,
    isThinking = isThinking,
    suggestedPrompts = suggestedPrompts,
    whatsappNumber = settings.whatsappNumber,
    onDismiss = onDismiss,
    onClearChat = { viewModel.clearAiChat() },
    onSendMessage = { viewModel.sendAiUserMessage(it) },
    onProductClick = onProductClick,
    onRetryMessage = { viewModel.retryAiMessage(it) }
  )
}

@Composable
fun AiAssistantDialogContent(
  messages: List<ChatMessage>,
  isThinking: Boolean,
  suggestedPrompts: List<String>,
  whatsappNumber: String,
  onDismiss: () -> Unit,
  onClearChat: () -> Unit,
  onSendMessage: (String) -> Unit,
  onProductClick: (Product) -> Unit,
  simulatedImeBottom: Dp = 0.dp,
  onRetryMessage: (ChatMessage) -> Unit = {}
) {
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val density = LocalDensity.current

  var textInput by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  // Track IME / software keyboard inset dynamically frame-by-frame
  val imeBottomPx = WindowInsets.ime.getBottom(density)
  val simulatedImePx = with(density) { simulatedImeBottom.roundToPx() }
  val isKeyboardOpen = imeBottomPx > 0 || simulatedImePx > 0

  val visibleMessages = remember(messages) {
    messages.filter { !(it.isStreaming && it.text.isBlank()) }
  }
  val totalChatItems = visibleMessages.size + (if (isThinking) 1 else 0)
  val lastMsg = visibleMessages.lastOrNull()
  val lastMsgId = lastMsg?.id ?: ""
  val lastMsgTextLen = lastMsg?.text?.length ?: 0
  val lastMsgStatus = lastMsg?.status

  // Smoothly scroll to the bottom anchor whenever a message arrives, streams new chunks, or completes
  LaunchedEffect(visibleMessages.size, lastMsgId, lastMsgTextLen, lastMsgStatus, isThinking) {
    if (totalChatItems > 0) {
      // +1 accounts for the bottom_anchor item so tall/streaming AI cards stay scrolled into view
      if (lastMsg?.isStreaming == true) {
        listState.scrollToItem(totalChatItems)
      } else {
        listState.animateScrollToItem(totalChatItems)
      }
    }
  }

  // Ensure latest message scrolls into view immediately when keyboard state flips open
  LaunchedEffect(isKeyboardOpen) {
    if (isKeyboardOpen && totalChatItems > 0) {
      listState.scrollToItem(totalChatItems)
    }
  }

  // Snap to the bottom anchor whenever the LazyColumn viewport shrinks (keyboard animation / height change)
  LaunchedEffect(listState) {
    var previousViewportHeight = 0
    snapshotFlow { listState.layoutInfo.viewportSize.height }
      .collect { currentHeight ->
        if (previousViewportHeight > 0 && currentHeight in 1 until previousViewportHeight) {
          val totalCount = listState.layoutInfo.totalItemsCount
          if (totalCount > 0) {
            listState.scrollToItem(totalCount - 1)
          }
        }
        if (currentHeight > 0) {
          previousViewportHeight = currentHeight
        }
      }
  }

  // Root overlay:
  // - statusBars padding keeps the top header fixed cleanly below the system status bar.
  // - navigationBars.union(ime) ensures bottom padding equals max(navBar, keyboard) with zero double-counting
  //   and resizes the Surface card itself cleanly above the keyboard without internal blank gaps.
  Box(modifier = Modifier.fillMaxSize()) {
    // Backdrop scrim: tapping outside the dialog dismisses keyboard and closes dialog
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.72f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null
        ) {
          keyboardController?.hide()
          onDismiss()
        }
    )

    // Inset-safe dialog viewport:
    // - statusBars padding keeps the top header fixed cleanly below the system status bar.
    // - navigationBars.union(ime) ensures bottom padding equals max(navBar, keyboard) with zero double-counting
    //   and resizes the Surface card itself cleanly above the keyboard without internal blank gaps.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.statusBars)
        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        .padding(bottom = simulatedImeBottom)
        .padding(horizontal = 10.dp, vertical = 6.dp),
      contentAlignment = Alignment.Center
    ) {
      Surface(
        modifier = Modifier
          .widthIn(max = 600.dp)
          .fillMaxSize()
          .pointerInput(Unit) {
            // Absorb taps inside the card without merging descendant semantics for TalkBack
            detectTapGestures { }
          },
        shape = RoundedCornerShape(20.dp),
        color = BlackSurface,
        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
        shadowElevation = 16.dp
      ) {
      Column(
        modifier = Modifier.fillMaxSize()
      ) {
        // 1. FIXED TOP HEADER (Never scrolls or shifts off-screen when keyboard opens)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackSurfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("ai_chat_header"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
          ) {
            ArshadBrandLogo(size = 40)

            Column {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Text(
                  text = "Arshad AI Assistant",
                  color = GoldPrimary,
                  fontWeight = FontWeight.Bold,
                  fontSize = 15.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF00E676))
                )
              }
              Text(
                text = "Stylist • 24/7 Support • Urdu / English",
                color = TextSecondaryDark,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(
              onClick = onClearChat,
              modifier = Modifier.size(48.dp)
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteSweep,
                contentDescription = "Clear Chat",
                tint = TextSecondaryDark,
                modifier = Modifier.size(20.dp)
              )
            }
            IconButton(
              onClick = {
                keyboardController?.hide()
                onDismiss()
              },
              modifier = Modifier.size(48.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        HorizontalDivider(color = BlackDivider)

        // 2. SCROLLABLE CHAT MESSAGES AREA (Dynamically resizes with weight(1f) when keyboard opens/closes)
        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .testTag("ai_chat_messages"),
          contentPadding = PaddingValues(vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          items(visibleMessages, key = { it.id }) { message ->
            ChatMessageBubble(
              message = message,
              onProductClick = {
                keyboardController?.hide()
                onDismiss()
                onProductClick(it)
              },
              onWhatsAppClick = {
                WhatsAppHelper.openWhatsApp(
                  context = context,
                  message = "Assalam-o-Alaikum Arshad Collection, I need assistance regarding customer support and product inquiries.",
                  phoneNumber = whatsappNumber
                )
              },
              onRetryClick = if (message.canRetry && !isThinking) {
                { onRetryMessage(message) }
              } else null
            )
          }

          if (isThinking) {
            item(key = "thinking_indicator") {
              AiThinkingIndicator(isStreaming = visibleMessages.lastOrNull()?.isStreaming == true)
            }
          }

          // Bottom anchor guarantees scrolling reaches the very bottom of tall messages
          item(key = "bottom_anchor") {
            Spacer(modifier = Modifier.height(1.dp))
          }
        }

        // 3. QUICK SUGGESTION PROMPTS ROW (Smoothly collapses when keyboard opens to maximize message space)
        AnimatedVisibility(
          visible = visibleMessages.size <= 2 && !isKeyboardOpen,
          enter = expandVertically(animationSpec = tween(180)) + fadeIn(animationSpec = tween(180)),
          exit = shrinkVertically(animationSpec = tween(150)) + fadeOut(animationSpec = tween(120))
        ) {
          Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(
              text = "SUGGESTED QUESTIONS:",
              color = TextSecondaryDark,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )
            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              items(suggestedPrompts) { prompt ->
                SuggestionChip(
                  enabled = !isThinking,
                  onClick = {
                    if (!isThinking) {
                      onSendMessage(prompt)
                      keyboardController?.hide()
                    }
                  },
                  label = {
                    Text(
                      text = prompt,
                      fontSize = 11.sp,
                      color = if (isThinking) TextSecondaryDark else Color.White
                    )
                  },
                  colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = BlackSurfaceVariant
                  ),
                  border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
                  shape = RoundedCornerShape(16.dp)
                )
              }
            }
          }
        }

        HorizontalDivider(color = BlackDivider)

        // 4. FIXED BOTTOM INPUT BAR (Always anchored above keyboard or system navigation bar)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackSurfaceVariant)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("ai_chat_input_bar"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          IconButton(
            onClick = {
              WhatsAppHelper.openWhatsApp(
                context = context,
                message = "Assalam-o-Alaikum Arshad Collection, I would like to inquire with customer support.",
                phoneNumber = whatsappNumber
              )
            },
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(Color(0xFF25D366).copy(alpha = 0.15f))
          ) {
            Icon(
              imageVector = Icons.Default.Chat,
              contentDescription = "WhatsApp Care",
              tint = Color(0xFF25D366),
              modifier = Modifier.size(20.dp)
            )
          }

          OutlinedTextField(
            value = textInput,
            onValueChange = { textInput = it },
            placeholder = {
              Text(
                text = "Type in English, Urdu or Roman Urdu...",
                color = TextSecondaryDark,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            },
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp, max = 100.dp)
              .testTag("ai_chat_input_field"),
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = BlackCard,
              unfocusedContainerColor = BlackCard,
              focusedBorderColor = GoldPrimary,
              unfocusedBorderColor = BlackCardBorder,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
              cursorColor = GoldPrimary
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
              onSend = {
                if (textInput.isNotBlank() && !isThinking) {
                  val q = textInput
                  textInput = ""
                  onSendMessage(q)
                }
              }
            )
          )

          IconButton(
            onClick = {
              if (textInput.isNotBlank() && !isThinking) {
                val q = textInput
                textInput = ""
                onSendMessage(q)
              }
            },
            enabled = textInput.isNotBlank() && !isThinking,
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(
                if (textInput.isNotBlank() && !isThinking) GoldPrimary else BlackCardBorder
              )
              .testTag("ai_chat_send_button")
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.Send,
              contentDescription = "Send",
              tint = if (textInput.isNotBlank() && !isThinking) BlackMain else TextSecondaryDark,
              modifier = Modifier.size(20.dp)
            )
          }
        }
      }
    }
  }
}
}

@Composable
fun ChatMessageBubble(
  message: ChatMessage,
  onProductClick: (Product) -> Unit,
  onWhatsAppClick: () -> Unit,
  onRetryClick: (() -> Unit)? = null
) {
  val isUser = message.sender == ChatSender.USER
  val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
  val formattedTime = remember(message.timestamp) { timeFormat.format(Date(message.timestamp)) }
  val borderColor = when {
    message.isIncomplete -> RedDiscount.copy(alpha = 0.7f)
    !isUser -> GoldPrimary.copy(alpha = 0.3f)
    else -> null
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
  ) {
    Row(
      verticalAlignment = Alignment.Bottom,
      horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
      modifier = Modifier.fillMaxWidth(if (isUser) 0.9f else 0.98f)
    ) {
      if (!isUser) {
        ArshadBrandLogo(size = 28)
        Spacer(modifier = Modifier.width(6.dp))
      }

      Surface(
        shape = RoundedCornerShape(
          topStart = 16.dp,
          topEnd = 16.dp,
          bottomStart = if (isUser) 16.dp else 4.dp,
          bottomEnd = if (isUser) 4.dp else 16.dp
        ),
        color = if (isUser) GoldPrimary else BlackSurfaceVariant,
        border = borderColor?.let { BorderStroke(1.dp, it) },
        tonalElevation = 2.dp,
        modifier = Modifier
          .widthIn(max = 460.dp)
          .testTag("chat_bubble_${message.id}")
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
          Text(
            text = message.text,
            color = if (isUser) BlackMain else Color.White,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            softWrap = true,
            fontWeight = if (isUser) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.testTag("chat_message_text_${message.id}")
          )

          // Incomplete / Error Status Banner & Retry Action
          if (!isUser && message.isIncomplete) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
              color = RedDiscount.copy(alpha = 0.14f),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.5f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_incomplete_banner_${message.id}")
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = "Incomplete Response",
                    tint = Color(0xFFFFB74D),
                    modifier = Modifier.size(16.dp)
                  )
                  Text(
                    text = if (message.status == com.example.data.ai.AiResponseStatus.INCOMPLETE) {
                      "Incomplete Response"
                    } else {
                      "Response Interrupted"
                    },
                    color = Color(0xFFFFB74D),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                  )
                }

                if (message.errorNotice.isNotBlank()) {
                  Text(
                    text = message.errorNotice,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                  )
                }

                if (message.canRetry && onRetryClick != null) {
                  OutlinedButton(
                    onClick = onRetryClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, GoldPrimary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                      .fillMaxWidth()
                      .heightIn(min = 48.dp)
                      .testTag("ai_retry_button_${message.id}")
                  ) {
                    Icon(
                      imageVector = Icons.Default.Refresh,
                      contentDescription = "Retry",
                      modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = "Retry Response",
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold
                    )
                  }
                }
              }
            }
          }

          // Recommended Products List
          if (message.recommendedProducts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "RECOMMENDED PRODUCTS:",
              color = if (isUser) BlackMain else GoldPrimary,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              message.recommendedProducts.forEach { product ->
                AiProductMiniCard(
                  product = product,
                  onClick = { onProductClick(product) }
                )
              }
            }
          }

          // WhatsApp direct action button if advised
          if (message.showWhatsAppButton) {
            Spacer(modifier = Modifier.height(10.dp))
            Button(
              onClick = onWhatsAppClick,
              colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF25D366),
                contentColor = Color.White
              ),
              shape = RoundedCornerShape(8.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Icon(
                imageVector = Icons.Default.Chat,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Chat on WhatsApp Care",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
            }
          }

          Spacer(modifier = Modifier.height(4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (!isUser && message.isStreaming) {
              Text(
                text = "Generating...",
                color = GoldPrimary,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
              )
              Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
              text = formattedTime,
              color = if (isUser) BlackMain.copy(alpha = 0.6f) else TextSecondaryDark,
              fontSize = 9.sp
            )
          }
        }
      }
    }
  }
}

@Composable
fun AiProductMiniCard(
  product: Product,
  onClick: () -> Unit
) {
  val context = LocalContext.current
  val firstImage = product.images.firstOrNull() ?: ""
  val imageResId = remember(firstImage) {
    if (firstImage.isNotBlank()) {
      context.resources.getIdentifier(firstImage, "drawable", context.packageName)
    } else 0
  }

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .clickable { onClick() },
    color = BlackCard,
    border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
    shape = RoundedCornerShape(8.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Box(
        modifier = Modifier
          .size(46.dp)
          .clip(RoundedCornerShape(6.dp))
          .background(BlackSurfaceVariant),
        contentAlignment = Alignment.Center
      ) {
        if (imageResId != 0) {
          AsyncImage(
            model = imageResId,
            contentDescription = product.name,
            modifier = Modifier.fillMaxSize()
          )
        } else {
          ArshadBrandLogo(size = 32)
        }
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = product.name,
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = CurrencyFormatter.format(product.currentPrice),
            color = GoldPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold
          )
          if (product.isInStock) {
            Text(
              text = "• In Stock",
              color = Color(0xFF00E676),
              fontSize = 10.sp
            )
          } else {
            Text(
              text = "• Out of Stock",
              color = RedDiscount,
              fontSize = 10.sp
            )
          }
        }
      }

      Icon(
        imageVector = Icons.Default.ChevronRight,
        contentDescription = "View",
        tint = GoldPrimary,
        modifier = Modifier.size(18.dp)
      )
    }
  }
}

@Composable
fun AiThinkingIndicator(isStreaming: Boolean = false) {
  val infiniteTransition = rememberInfiniteTransition(label = "dots")
  val dot1Alpha by infiniteTransition.animateFloat(
    initialValue = 0.2f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(animation = tween(600, delayMillis = 0), repeatMode = RepeatMode.Reverse),
    label = "dot1"
  )
  val dot2Alpha by infiniteTransition.animateFloat(
    initialValue = 0.2f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(animation = tween(600, delayMillis = 200), repeatMode = RepeatMode.Reverse),
    label = "dot2"
  )
  val dot3Alpha by infiniteTransition.animateFloat(
    initialValue = 0.2f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(animation = tween(600, delayMillis = 400), repeatMode = RepeatMode.Reverse),
    label = "dot3"
  )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    modifier = Modifier
      .padding(start = 8.dp, top = 4.dp)
      .testTag("ai_thinking_indicator")
  ) {
    Box(
      modifier = Modifier
        .size(24.dp)
        .clip(CircleShape)
        .background(GoldPrimary.copy(alpha = 0.2f)),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Default.AutoAwesome,
        contentDescription = null,
        tint = GoldPrimary,
        modifier = Modifier.size(14.dp)
      )
    }

    Surface(
      shape = RoundedCornerShape(12.dp),
      color = BlackSurfaceVariant,
      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.2f))
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = if (isStreaming) "AI Stylist is typing" else "AI Stylist is thinking",
          color = TextSecondaryDark,
          fontSize = 11.sp
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(GoldPrimary.copy(alpha = dot1Alpha)))
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(GoldPrimary.copy(alpha = dot2Alpha)))
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(GoldPrimary.copy(alpha = dot3Alpha)))
      }
    }
  }
}

private val previewMessages = listOf(
  ChatMessage(
    id = "p1",
    sender = ChatSender.ASSISTANT,
    text = "Assalam-o-Alaikum! Welcome to Arshad Collection. Ask me about Shalwar Kameez, Ajrak Shawls, or order tracking."
  ),
  ChatMessage(
    id = "p2",
    sender = ChatSender.USER,
    text = "Show me royal gold festive suits under Rs. 8,000"
  ),
  ChatMessage(
    id = "p3",
    sender = ChatSender.ASSISTANT,
    text = "Here are our best-selling handcrafted festive ensembles with cash on delivery across Pakistan."
  )
)

@Preview(name = "AI Chat - Default", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun AiAssistantDialogDefaultPreview() {
  ArshadCollectionTheme(darkTheme = true) {
    AiAssistantDialogContent(
      messages = previewMessages.take(2),
      isThinking = false,
      suggestedPrompts = listOf("New Arrivals", "Track My Order", "Festive Wear"),
      whatsappNumber = "03413399629",
      onDismiss = {},
      onClearChat = {},
      onSendMessage = {},
      onProductClick = {}
    )
  }
}

@Preview(name = "AI Chat - Mobile Keyboard Open", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun AiAssistantDialogKeyboardOpenPreview() {
  ArshadCollectionTheme(darkTheme = true) {
    Box(modifier = Modifier.fillMaxSize().background(BlackMain)) {
      AiAssistantDialogContent(
        messages = previewMessages,
        isThinking = false,
        suggestedPrompts = listOf("New Arrivals", "Track My Order"),
        whatsappNumber = "03413399629",
        onDismiss = {},
        onClearChat = {},
        onSendMessage = {},
        onProductClick = {},
        simulatedImeBottom = 300.dp
      )
      // Visual keyboard placeholder in Preview to verify spacing & alignment
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .height(300.dp)
          .background(Color(0xFF1F1F1F)),
        contentAlignment = Alignment.Center
      ) {
        Text("Simulated Mobile Keyboard", color = TextSecondaryDark, fontSize = 13.sp)
      }
    }
  }
}