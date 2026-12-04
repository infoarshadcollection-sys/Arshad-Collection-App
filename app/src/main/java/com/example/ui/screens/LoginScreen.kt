package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ArshadBrandLogo
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.PasswordCredentialHelper
import com.example.util.SavedPasswordOutcome
import com.example.util.SecurityHelper
import com.example.util.connectAutofill

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LoginScreen(
  viewModel: ShopViewModel,
  onNavigateToRegister: () -> Unit,
  onLoginSuccess: () -> Unit,
  onContinueAsGuest: () -> Unit,
  prefilledEmail: String = ""
) {
  var email by remember(prefilledEmail) { mutableStateOf(prefilledEmail) }
  var password by remember { mutableStateOf("") }
  var isPasswordVisible by remember { mutableStateOf(false) }
  var clientError by remember { mutableStateOf<String?>(null) }

  val authLoading by viewModel.authLoading.collectAsState()
  val authError by viewModel.authError.collectAsState()
  val focusManager = LocalFocusManager.current
  val context = LocalContext.current

  // Offer saved credentials from Android / Google Password Manager automatically on launch
  LaunchedEffect(Unit) {
    if (prefilledEmail.isBlank() && email.isBlank() && password.isBlank()) {
      val saved = PasswordCredentialHelper.fetchSavedPassword(context)
      if (saved is SavedPasswordOutcome.Success) {
        email = saved.email
        password = saved.password
        clientError = null
        viewModel.clearAuthMessages()
        viewModel.login(
          email = saved.email,
          password = saved.password,
          onSuccess = onLoginSuccess
        )
      }
    }
  }

  fun handleLogin() {
    clientError = null
    viewModel.clearAuthMessages()

    val cleanEmail = email.trim()
    if (cleanEmail.isEmpty()) {
      clientError = "Please enter your email address."
      return
    }
    if (!SecurityHelper.isValidEmail(cleanEmail)) {
      clientError = "Please enter a valid email address."
      return
    }
    if (password.isEmpty()) {
      clientError = "Please enter your password."
      return
    }

    focusManager.clearFocus()
    val enteredPassword = password
    viewModel.login(
      email = cleanEmail,
      password = enteredPassword,
      onSuccess = {
        PasswordCredentialHelper.savePasswordAsync(context, cleanEmail, enteredPassword)
        onLoginSuccess()
      }
    )
  }

  val fieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GoldPrimary,
    unfocusedBorderColor = LightCardBorder,
    focusedTextColor = PureBlack,
    unfocusedTextColor = PureBlack,
    focusedContainerColor = PureWhite,
    unfocusedContainerColor = LightSurfaceVariant,
    focusedPlaceholderColor = TextMutedLight,
    unfocusedPlaceholderColor = TextMutedLight,
    cursorColor = GoldPrimary
  )

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(PureWhite)
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(GoldLight.copy(alpha = 0.28f), Color.Transparent),
            center = Offset(size.width * 0.5f, 0f),
            radius = size.width * 0.85f
          )
        )
      }
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .navigationBarsPadding()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 440.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Original Arshad Collection Logo
        ArshadBrandLogo(
          size = 80,
          modifier = Modifier.testTag("login_official_logo")
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = "Welcome Back",
          color = PureBlack,
          fontFamily = FontFamily.Serif,
          fontSize = 26.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.3.sp,
          textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
          text = "Sign in to continue shopping with Arshad Collection",
          color = TextSecondaryLight,
          fontSize = 14.sp,
          lineHeight = 20.sp,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Error Banner
        val displayError = clientError ?: authError
        AnimatedVisibility(
          visible = displayError != null,
          enter = fadeIn(),
          exit = fadeOut()
        ) {
          if (displayError != null) {
            Surface(
              color = RedDiscount.copy(alpha = 0.08f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.35f)),
              modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Icon(
                  imageVector = Icons.Filled.ErrorOutline,
                  contentDescription = null,
                  tint = RedDiscount,
                  modifier = Modifier.size(18.dp)
                )
                Text(
                  text = displayError,
                  color = RedDiscount,
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Medium
                )
              }
            }
          }
        }

        // Field 1: Email Address
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = "Email Address",
            color = PureBlack,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
          )
          OutlinedTextField(
            value = email,
            onValueChange = {
              email = it
              clientError = null
              if (authError != null) viewModel.clearAuthMessages()
            },
            placeholder = {
              Text(
                text = "you@example.com",
                fontSize = 14.sp
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Email,
                contentDescription = "Email Address",
                tint = GoldDark,
                modifier = Modifier.size(20.dp)
              )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Email,
              imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
              onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            colors = fieldColors,
            modifier = Modifier
              .fillMaxWidth()
              .connectAutofill(
                autofillTypes = listOf(AutofillType.EmailAddress, AutofillType.Username),
                onFill = { filled ->
                  email = filled.trim()
                  clientError = null
                }
              )
              .testTag("login_email_input")
          )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Field 2: Password
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = "Password",
            color = PureBlack,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
          )
          OutlinedTextField(
            value = password,
            onValueChange = {
              password = it
              clientError = null
              if (authError != null) viewModel.clearAuthMessages()
            },
            placeholder = {
              Text(
                text = "Enter your password",
                fontSize = 14.sp
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "Password",
                tint = GoldDark,
                modifier = Modifier.size(20.dp)
              )
            },
            trailingIcon = {
              IconButton(
                onClick = { isPasswordVisible = !isPasswordVisible },
                modifier = Modifier.testTag("login_toggle_password")
              ) {
                Icon(
                  imageVector = if (isPasswordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                  contentDescription = if (isPasswordVisible) "Hide password" else "Show password",
                  tint = TextSecondaryLight,
                  modifier = Modifier.size(20.dp)
                )
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            visualTransformation = if (isPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Password,
              imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
              onDone = { handleLogin() }
            ),
            colors = fieldColors,
            modifier = Modifier
              .fillMaxWidth()
              .connectAutofill(
                autofillTypes = listOf(AutofillType.Password),
                onFill = { filled ->
                  password = filled
                  clientError = null
                }
              )
              .testTag("login_password_input")
          )
        }

        // Forgot Password Link
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
          horizontalArrangement = Arrangement.End
        ) {
          Box(
            modifier = Modifier
              .defaultMinSize(minHeight = 48.dp)
              .clickable { viewModel.startForgotPasswordFlow(email.trim()) }
              .padding(horizontal = 4.dp, vertical = 10.dp)
              .testTag("login_forgot_password_button"),
            contentAlignment = Alignment.CenterEnd
          ) {
            Text(
              text = "Forgot Password?",
              color = GoldDark,
              fontSize = 13.sp,
              fontWeight = FontWeight.SemiBold
            )
          }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Primary Login CTA
        Button(
          onClick = { handleLogin() },
          enabled = !authLoading,
          colors = ButtonDefaults.buttonColors(
            containerColor = GoldPrimary,
            contentColor = PureBlack,
            disabledContainerColor = GoldPrimary.copy(alpha = 0.55f),
            disabledContentColor = PureBlack.copy(alpha = 0.65f)
          ),
          shape = RoundedCornerShape(14.dp),
          elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 2.dp,
            pressedElevation = 0.dp
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("login_submit_button")
        ) {
          if (authLoading) {
            CircularProgressIndicator(
              color = PureBlack,
              strokeWidth = 2.dp,
              modifier = Modifier.size(22.dp)
            )
          } else {
            Text(
              text = "Login",
              fontWeight = FontWeight.Bold,
              fontSize = 16.sp,
              letterSpacing = 0.4.sp
            )
          }
        }

        Spacer(modifier = Modifier.height(24.dp))

        HorizontalDivider(
          color = LightDivider,
          thickness = 1.dp,
          modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Create Account Link
        Row(
          modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onNavigateToRegister() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("login_to_register_button"),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Don't have an account? ",
            color = TextSecondaryLight,
            fontSize = 14.sp
          )
          Text(
            text = "Create Account",
            color = GoldDark,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Continue as Guest
        TextButton(
          onClick = {
            viewModel.continueAsGuest()
            onContinueAsGuest()
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag("login_guest_button")
        ) {
          Text(
            text = "Continue as Guest",
            color = TextSecondaryLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
      }
    }
  }
}
