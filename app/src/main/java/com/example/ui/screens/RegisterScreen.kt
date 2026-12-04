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
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.example.util.SecurityHelper
import com.example.util.connectAutofill

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RegisterScreen(
  viewModel: ShopViewModel,
  onNavigateToLogin: () -> Unit,
  onRegisterSuccess: () -> Unit,
  onContinueAsGuest: () -> Unit
) {
  var fullName by remember { mutableStateOf("") }
  var email by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var isPasswordVisible by remember { mutableStateOf(false) }
  var clientError by remember { mutableStateOf<String?>(null) }

  val authLoading by viewModel.authLoading.collectAsState()
  val authError by viewModel.authError.collectAsState()
  val focusManager = LocalFocusManager.current
  val context = LocalContext.current

  fun handleRegister() {
    clientError = null
    viewModel.clearAuthMessages()

    val trimmedName = fullName.trim().replace(Regex("\\s+"), " ")
    val trimmedEmail = email.trim()

    if (trimmedName.isEmpty()) {
      clientError = "Please enter your full name."
      return
    }
    if (!SecurityHelper.isValidFullName(trimmedName)) {
      clientError = "Please enter your full name (at least 2 characters)."
      return
    }

    if (trimmedEmail.isEmpty()) {
      clientError = "Please enter your email address."
      return
    }
    if (!SecurityHelper.isValidEmail(trimmedEmail)) {
      clientError = "Please enter a valid email address."
      return
    }

    if (password.isEmpty()) {
      clientError = "Please enter a password."
      return
    }
    if (!SecurityHelper.isValidPassword(password)) {
      clientError = "Password must be at least 8 characters long."
      return
    }

    focusManager.clearFocus()
    val enteredPassword = password
    viewModel.register(
      email = trimmedEmail,
      username = trimmedName,
      password = enteredPassword,
      onSuccess = {
        PasswordCredentialHelper.savePasswordAsync(context, trimmedEmail, enteredPassword)
        onRegisterSuccess()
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
          modifier = Modifier.testTag("register_official_logo")
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
          text = "Create Account",
          color = PureBlack,
          fontFamily = FontFamily.Serif,
          fontSize = 26.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 0.3.sp,
          textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
          text = "Create your Arshad Collection account in seconds",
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

        // Field 1: Full Name
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = "Full Name",
            color = PureBlack,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
          )
          OutlinedTextField(
            value = fullName,
            onValueChange = {
              fullName = it
              clientError = null
              if (authError != null) viewModel.clearAuthMessages()
            },
            placeholder = {
              Text(
                text = "Enter your full name",
                fontSize = 14.sp
              )
            },
            leadingIcon = {
              Icon(
                imageVector = Icons.Outlined.Person,
                contentDescription = "Full Name",
                tint = GoldDark,
                modifier = Modifier.size(20.dp)
              )
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(
              capitalization = KeyboardCapitalization.Words,
              keyboardType = KeyboardType.Text,
              imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
              onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            colors = fieldColors,
            modifier = Modifier
              .fillMaxWidth()
              .connectAutofill(
                autofillTypes = listOf(AutofillType.PersonFullName),
                onFill = { filled ->
                  fullName = filled.trim()
                  clientError = null
                }
              )
              .testTag("register_fullname_input")
          )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Field 2: Email Address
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
                autofillTypes = listOf(AutofillType.EmailAddress, AutofillType.NewUsername),
                onFill = { filled ->
                  email = filled.trim()
                  clientError = null
                }
              )
              .testTag("register_email_input")
          )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Field 3: Password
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
                text = "Minimum 8 characters",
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
                modifier = Modifier.testTag("register_toggle_password")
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
              onDone = { handleRegister() }
            ),
            colors = fieldColors,
            modifier = Modifier
              .fillMaxWidth()
              .connectAutofill(
                autofillTypes = listOf(AutofillType.NewPassword, AutofillType.Password),
                onFill = { filled ->
                  password = filled
                  clientError = null
                }
              )
              .testTag("register_password_input")
          )
          Text(
            text = "Use at least 8 characters",
            color = TextMutedLight,
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp)
          )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Primary Create Account CTA
        Button(
          onClick = { handleRegister() },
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
            .testTag("register_create_account_button")
        ) {
          if (authLoading) {
            CircularProgressIndicator(
              color = PureBlack,
              strokeWidth = 2.dp,
              modifier = Modifier.size(22.dp)
            )
          } else {
            Text(
              text = "Create Account",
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

        // Already have an account? Login
        Row(
          modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onNavigateToLogin() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("register_to_login_button"),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Already have an account? ",
            color = TextSecondaryLight,
            fontSize = 14.sp
          )
          Text(
            text = "Login",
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
            .testTag("register_guest_button")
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
