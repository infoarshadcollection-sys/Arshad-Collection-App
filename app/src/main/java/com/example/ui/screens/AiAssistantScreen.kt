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
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current

  var textInput by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  // Track IME / software keyboard open status
  val imeInsets = WindowInsets.ime
  val density = androidx.compose.ui.platform.LocalDensity.current
  val isKeyboardOpen = imeInsets.getBottom(density) > 0

  // Handle hardware / gesture Back to close the assistant
  BackHandler(enabled = true) {
    onDismiss()
  }

  // Auto-scroll to bottom when new messages arrive, AI is thinking, or keyboard opens
  LaunchedEffect(messages.size, isThinking, isKeyboardOpen) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.size - 1)
    }
  }

  // Root overlay: NO ime padding here, so the dialog header never moves up
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black.copy(alpha = 0.72f))
      .clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null
      ) {
        onDismiss()
      }
      .windowInsetsPadding(WindowInsets.statusBars)
      .windowInsetsPadding(WindowInsets.navigationBars)
      .padding(horizontal = 10.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null
        ) {
          // Absorb taps inside the card so clicks don't dismiss the dialog
        },
      shape = RoundedCornerShape(20.dp),
      color = BlackSurface,
      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
      shadowElevation = 16.dp
    ) {
      // IME padding is applied HERE, so only the inner content moves up with the keyboard
      Column(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.ime)
      ) {
        // 1. FIXED TOP HEADER
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackSurfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            ArshadBrandLogo(size = 40)

            Column {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Arshad AI Assistant",
                  color = GoldPrimary,
                  fontWeight = FontWeight.Bold,
                  fontSize = 15.sp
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
                fontSize = 11.sp
              )
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
              onClick = { viewModel.clearAiChat() },
              modifier = Modifier.size(36.dp)
            ) {
              Icon(
                imageVector = Icons.Outlined.DeleteSweep,
                contentDescription = "Clear Chat",
                tint = TextSecondaryDark,
                modifier = Modifier.size(20.dp)
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(36.dp)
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

        // 2. SCROLLABLE CHAT MESSAGES AREA (takes remaining height, shrinks with keyboard)
        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          items(messages, key = { it.id }) { message ->
            ChatMessageBubble(
              message = message,
              onProductClick = {
                onDismiss()
                onProductClick(it)
              },
              onWhatsAppClick = {
                WhatsAppHelper.openWhatsApp(
                  context = context,
                  message = "Assalam-o-Alaikum Arshad Collection, I need assistance regarding customer support and product inquiries.",
                  phoneNumber = settings.whatsappNumber
                )
              }
            )
          }

          if (isThinking) {
            item {
              AiThinkingIndicator()
            }
          }
        }

        // 3. QUICK SUGGESTION PROMPTS ROW (only at the start, when keyboard is closed)
        if (messages.size <= 2 && !isKeyboardOpen) {
          Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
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
                  onClick = {
                    viewModel.sendAiUserMessage(prompt)
                    keyboardController?.hide()
                  },
                  label = {
                    Text(
                      text = prompt,
                      fontSize = 11.sp,
                      color = Color.White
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

        // 4. FIXED BOTTOM INPUT BAR (always visible above keyboard)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackSurfaceVariant)
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          IconButton(
            onClick = {
              WhatsAppHelper.openWhatsApp(
                context = context,
                message = "Assalam-o-Alaikum Arshad Collection, I would like to inquire with customer support.",
                phoneNumber = settings.whatsappNumber
              )
            },
            modifier = Modifier
              .size(40.dp)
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
              .heightIn(min = 46.dp, max = 100.dp),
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
                  viewModel.sendAiUserMessage(q)
                  keyboardController?.hide()
                }
              }
            )
          )

          IconButton(
            onClick = {
              if (textInput.isNotBlank() && !isThinking) {
                val q = textInput
                textInput = ""
                viewModel.sendAiUserMessage(q)
                keyboardController?.hide()
              }
            },
            enabled = textInput.isNotBlank() && !isThinking,
            modifier = Modifier
              .size(42.dp)
              .clip(CircleShape)
              .background(
                if (textInput.isNotBlank() && !isThinking) GoldPrimary else BlackCardBorder
              )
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