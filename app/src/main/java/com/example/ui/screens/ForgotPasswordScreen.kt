package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.util.SecurityHelper
import kotlinx.coroutines.delay

@Composable
fun ForgotPasswordScreen(
  viewModel: ShopViewModel,
  onNavigateToLogin: (prefilledEmail: String) -> Unit
) {
  val step by viewModel.forgotPasswordStep.collectAsState()
  val registeredEmail by viewModel.forgotPasswordEmail.collectAsState()
  val isLoading by viewModel.forgotPasswordLoading.collectAsState()
  val errorMessage by viewModel.forgotPasswordError.collectAsState()
  val successMsg by viewModel.forgotPasswordSuccessMsg.collectAsState()

  var inputEmail by remember { mutableStateOf(registeredEmail) }
  var otpCode by remember { mutableStateOf("") }
  var newPassword by remember { mutableStateOf("") }
  var confirmPassword by remember { mutableStateOf("") }
  var isNewPasswordVisible by remember { mutableStateOf(false) }
  var isConfirmPasswordVisible by remember { mutableStateOf(false) }
  var clientError by remember { mutableStateOf<String?>(null) }

  // Resend Countdown Timer
  var resendTimer by remember { mutableStateOf(60) }
  var canResend by remember { mutableStateOf(false) }

  val focusManager = LocalFocusManager.current

  LaunchedEffect(step) {
    if (step == 2) {
      resendTimer = 60
      canResend = false
      while (resendTimer > 0) {
        delay(1000)
        resendTimer--
      }
      canResend = true
    }
  }

  // Handle hardware / gesture back
  BackHandler {
    when (step) {
      2 -> viewModel.forgotPasswordStep.value = 1
      3 -> viewModel.forgotPasswordStep.value = 2
      else -> {
        viewModel.resetForgotPasswordFlow()
        onNavigateToLogin(inputEmail)
      }
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(PureWhite)
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      Spacer(modifier = Modifier.height(10.dp))

      // Official Arshad Collection Logo
      ArshadBrandLogo(size = 96, modifier = Modifier.testTag("forgot_password_logo"))

      Spacer(modifier = Modifier.height(16.dp))

      Text(
        text = "Password Recovery",
        color = PureBlack,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp
      )

      Text(
        text = "Arshad Collection™ Account Security",
        color = GoldDark,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
      )

      // Step Progress Indicator
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 480.dp)
          .padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
      ) {
        StepDot(stepNumber = 1, currentStep = step, label = "Email")
        StepLine(isActive = step >= 2)
        StepDot(stepNumber = 2, currentStep = step, label = "Verify")
        StepLine(isActive = step >= 3)
        StepDot(stepNumber = 3, currentStep = step, label = "Reset")
      }

      // Main Card Container
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 480.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(18.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          // Error Display Banner
          val displayError = clientError ?: errorMessage
          AnimatedVisibility(
            visible = displayError != null,
            enter = fadeIn(),
            exit = fadeOut()
          ) {
            if (displayError != null) {
              Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(
                  1.dp,
                  MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                  )
                  Text(
                    text = displayError,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                  )
                }
              }
            }
          }

          // STEP 1: Enter Registered Email
          if (step == 1) {
            Text(
              text = "Enter your registered email address. We will verify your account and send a 6-digit verification code to your email inbox.",
              color = TextSecondaryLight,
              fontSize = 13.sp,
              lineHeight = 18.sp
            )

            OutlinedTextField(
              value = inputEmail,
              onValueChange = {
                inputEmail = it
                clientError = null
              },
              label = { Text("Registered Email Address") },
              placeholder = { Text("name@example.com") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Email,
                  contentDescription = "Email",
                  tint = GoldPrimary
                )
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done
              ),
              keyboardActions = KeyboardActions(
                onDone = {
                  val clean = inputEmail.trim()
                  if (clean.isBlank() || !SecurityHelper.isValidEmail(clean)) {
                    clientError = "Please enter a valid email address."
                    return@KeyboardActions
                  }
                  focusManager.clearFocus()
                  viewModel.submitForgotPasswordEmail(clean)
                }
              ),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                unfocusedBorderColor = LightCardBorder,
                focusedLabelColor = GoldDark,
                unfocusedLabelColor = TextSecondaryLight,
                focusedTextColor = PureBlack,
                unfocusedTextColor = PureBlack,
                focusedContainerColor = PureWhite,
                unfocusedContainerColor = PureWhite,
                cursorColor = GoldPrimary
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_password_email_field")
            )

            Button(
              onClick = {
                val clean = inputEmail.trim()
                if (clean.isBlank() || !SecurityHelper.isValidEmail(clean)) {
                  clientError = "Please enter a valid email address."
                  return@Button
                }
                focusManager.clearFocus()
                viewModel.submitForgotPasswordEmail(clean)
              },
              enabled = !isLoading,
              colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = PureBlack,
                disabledContainerColor = GoldPrimary.copy(alpha = 0.5f)
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("forgot_password_send_otp_button")
            ) {
              if (isLoading) {
                CircularProgressIndicator(
                  color = PureBlack,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(22.dp)
                )
              } else {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(imageVector = Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                  Text("Send Verification Code", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
              }
            }
          }

          // STEP 2: Enter 6-Digit OTP
          if (step == 2) {
            Surface(
              color = LightGoldTint,
              shape = RoundedCornerShape(10.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "Code sent to: $registeredEmail",
                  color = GoldDark,
                  fontWeight = FontWeight.SemiBold,
                  fontSize = 13.sp
                )
                Text(
                  text = "Please check your inbox (and spam folder). Code is valid for 15 minutes.",
                  color = TextSecondaryLight,
                  fontSize = 12.sp
                )
              }
            }

            OutlinedTextField(
              value = otpCode,
              onValueChange = {
                val filtered = it.filter { ch -> ch.isDigit() }.take(6)
                otpCode = filtered
                clientError = null
              },
              label = { Text("6-Digit Verification Code") },
              placeholder = { Text("Enter 6 digits (e.g. 123456)") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Pin,
                  contentDescription = "OTP",
                  tint = GoldPrimary
                )
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done
              ),
              keyboardActions = KeyboardActions(
                onDone = {
                  if (otpCode.length != 6) {
                    clientError = "Please enter all 6 digits of the verification code."
                    return@KeyboardActions
                  }
                  focusManager.clearFocus()
                  viewModel.submitResetOtp(otpCode)
                }
              ),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                unfocusedBorderColor = LightCardBorder,
                focusedLabelColor = GoldDark,
                unfocusedLabelColor = TextSecondaryLight,
                focusedTextColor = PureBlack,
                unfocusedTextColor = PureBlack,
                focusedContainerColor = PureWhite,
                unfocusedContainerColor = PureWhite,
                cursorColor = GoldPrimary
              ),
              textStyle = LocalTextStyle.current.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 18.sp,
                letterSpacing = 4.sp,
                fontWeight = FontWeight.Bold
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_password_otp_field")
            )

            // Resend Code Row
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "Change Email",
                color = TextSecondaryLight,
                fontSize = 12.sp,
                modifier = Modifier.clickable {
                  viewModel.forgotPasswordStep.value = 1
                }
              )

              if (canResend) {
                Text(
                  text = "Resend Code",
                  color = GoldDark,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.clickable {
                    viewModel.submitForgotPasswordEmail(registeredEmail)
                    resendTimer = 60
                    canResend = false
                  }
                )
              } else {
                Text(
                  text = "Resend in ${resendTimer}s",
                  color = TextMutedLight,
                  fontSize = 12.sp
                )
              }
            }

            Button(
              onClick = {
                if (otpCode.length != 6) {
                  clientError = "Please enter all 6 digits of the verification code."
                  return@Button
                }
                focusManager.clearFocus()
                viewModel.submitResetOtp(otpCode)
              },
              enabled = !isLoading && otpCode.length == 6,
              colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = PureBlack,
                disabledContainerColor = GoldPrimary.copy(alpha = 0.5f)
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("forgot_password_verify_button")
            ) {
              if (isLoading) {
                CircularProgressIndicator(
                  color = PureBlack,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(22.dp)
                )
              } else {
                Text("Verify Code", fontWeight = FontWeight.Bold, fontSize = 14.sp)
              }
            }
          }

          // STEP 3: Create New Password
          if (step == 3) {
            val strength = remember(newPassword) {
              SecurityHelper.evaluatePasswordStrength(newPassword)
            }

            Text(
              text = "Create a new strong password for your account.",
              color = TextSecondaryLight,
              fontSize = 13.sp
            )

            // New Password Field
            OutlinedTextField(
              value = newPassword,
              onValueChange = {
                newPassword = it
                clientError = null
              },
              label = { Text("New Password (Min. 8 chars)") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Lock,
                  contentDescription = "New Password",
                  tint = GoldPrimary
                )
              },
              trailingIcon = {
                IconButton(onClick = { isNewPasswordVisible = !isNewPasswordVisible }) {
                  Icon(
                    imageVector = if (isNewPasswordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = null,
                    tint = GoldPrimary
                  )
                }
              },
              singleLine = true,
              visualTransformation = if (isNewPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next
              ),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                unfocusedBorderColor = LightCardBorder,
                focusedLabelColor = GoldDark,
                unfocusedLabelColor = TextSecondaryLight,
                focusedTextColor = PureBlack,
                unfocusedTextColor = PureBlack,
                focusedContainerColor = PureWhite,
                unfocusedContainerColor = PureWhite,
                cursorColor = GoldPrimary
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_password_new_pass_field")
            )

            // Password Strength Meter
            if (newPassword.isNotEmpty()) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Text(
                    text = "Password Strength: ${strength.label}",
                    fontSize = 11.sp,
                    color = when (strength.score) {
                      1 -> RedDiscount
                      2 -> Color(0xFFD97706)
                      3 -> GoldDark
                      else -> Color(0xFF059669)
                    },
                    fontWeight = FontWeight.SemiBold
                  )
                  Text(
                    text = "${(strength.progress * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = TextSecondaryLight
                  )
                }
                LinearProgressIndicator(
                  progress = { strength.progress },
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                  color = when (strength.score) {
                    1 -> RedDiscount
                    2 -> Color(0xFFD97706)
                    3 -> GoldPrimary
                    else -> Color(0xFF059669)
                  },
                  trackColor = LightDivider
                )
              }
            }

            // Suggest Strong Password Button
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End
            ) {
              TextButton(
                onClick = {
                  val generated = SecurityHelper.generateStrongPassword(12)
                  newPassword = generated
                  confirmPassword = generated
                  isNewPasswordVisible = true
                  isConfirmPasswordVisible = true
                }
              ) {
                Icon(
                  imageVector = Icons.Default.AutoAwesome,
                  contentDescription = null,
                  tint = GoldPrimary,
                  modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Suggest Strong Password", color = GoldDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
              }
            }

            // Confirm Password Field
            OutlinedTextField(
              value = confirmPassword,
              onValueChange = {
                confirmPassword = it
                clientError = null
              },
              label = { Text("Confirm New Password") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.LockClock,
                  contentDescription = "Confirm Password",
                  tint = GoldPrimary
                )
              },
              trailingIcon = {
                IconButton(onClick = { isConfirmPasswordVisible = !isConfirmPasswordVisible }) {
                  Icon(
                    imageVector = if (isConfirmPasswordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = null,
                    tint = GoldPrimary
                  )
                }
              },
              singleLine = true,
              visualTransformation = if (isConfirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
              ),
              keyboardActions = KeyboardActions(
                onDone = {
                  if (newPassword.length < 8) {
                    clientError = "New password must be at least 8 characters long."
                    return@KeyboardActions
                  }
                  if (newPassword != confirmPassword) {
                    clientError = "Passwords do not match. Please verify."
                    return@KeyboardActions
                  }
                  focusManager.clearFocus()
                  viewModel.submitNewPassword(newPassword)
                }
              ),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                unfocusedBorderColor = LightCardBorder,
                focusedLabelColor = GoldDark,
                unfocusedLabelColor = TextSecondaryLight,
                focusedTextColor = PureBlack,
                unfocusedTextColor = PureBlack,
                focusedContainerColor = PureWhite,
                unfocusedContainerColor = PureWhite,
                cursorColor = GoldPrimary
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_password_confirm_pass_field")
            )

            Button(
              onClick = {
                if (newPassword.length < 8) {
                  clientError = "New password must be at least 8 characters long."
                  return@Button
                }
                if (newPassword != confirmPassword) {
                  clientError = "Passwords do not match. Please verify."
                  return@Button
                }
                focusManager.clearFocus()
                viewModel.submitNewPassword(newPassword)
              },
              enabled = !isLoading,
              colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = PureBlack,
                disabledContainerColor = GoldPrimary.copy(alpha = 0.5f)
              ),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("forgot_password_submit_new_pass_button")
            ) {
              if (isLoading) {
                CircularProgressIndicator(
                  color = PureBlack,
                  strokeWidth = 2.dp,
                  modifier = Modifier.size(22.dp)
                )
              } else {
                Text("Update Password", fontWeight = FontWeight.Bold, fontSize = 14.sp)
              }
            }
          }

          // STEP 4: Success Screen
          if (step == 4) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(64.dp)
                  .clip(CircleShape)
                  .background(Color(0xFFECFDF5))
                  .border(2.dp, Color(0xFF10B981), CircleShape),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Filled.Check,
                  contentDescription = "Success",
                  tint = Color(0xFF059669),
                  modifier = Modifier.size(36.dp)
                )
              }

              Text(
                text = "Password Reset Complete!",
                color = PureBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
              )

              Text(
                text = "Your password has been successfully updated. You can now log into your Arshad Collection account with your new credentials.",
                color = TextSecondaryLight,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
              )

              Button(
                onClick = {
                  viewModel.resetForgotPasswordFlow()
                  onNavigateToLogin(registeredEmail)
                },
                colors = ButtonDefaults.buttonColors(
                  containerColor = GoldPrimary,
                  contentColor = PureBlack
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(50.dp)
                  .testTag("forgot_password_back_to_login_button")
              ) {
                Text("Proceed to Login", fontWeight = FontWeight.Bold, fontSize = 14.sp)
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(20.dp))

      // Back to Login Link
      if (step != 4) {
        Row(
          modifier = Modifier.clickable {
            viewModel.resetForgotPasswordFlow()
            onNavigateToLogin(inputEmail)
          },
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.ArrowBack,
            contentDescription = null,
            tint = GoldDark,
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Back to Login",
            color = GoldDark,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
private fun StepDot(stepNumber: Int, currentStep: Int, label: String) {
  val isCompleted = currentStep > stepNumber
  val isCurrent = currentStep == stepNumber

  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(
      modifier = Modifier
        .size(28.dp)
        .clip(CircleShape)
        .background(
          when {
            isCompleted -> Color(0xFF059669)
            isCurrent -> GoldPrimary
            else -> LightSurfaceVariant
          }
        )
        .border(
          1.dp,
          when {
            isCompleted -> Color(0xFF059669)
            isCurrent -> GoldPrimary
            else -> LightCardBorder
          },
          CircleShape
        ),
      contentAlignment = Alignment.Center
    ) {
      if (isCompleted) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
      } else {
        Text(
          text = stepNumber.toString(),
          color = PureBlack,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
      }
    }
    Text(
      text = label,
      color = if (isCurrent || isCompleted) PureBlack else TextMutedLight,
      fontSize = 10.sp,
      fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
    )
  }
}

@Composable
private fun StepLine(isActive: Boolean) {
  Box(
    modifier = Modifier
      .width(36.dp)
      .height(2.dp)
      .padding(horizontal = 4.dp)
      .background(if (isActive) GoldPrimary else LightDivider)
  )
}
