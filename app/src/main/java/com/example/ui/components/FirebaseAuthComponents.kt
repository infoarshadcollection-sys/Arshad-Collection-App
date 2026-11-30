package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.FirebaseAuthBridgeState
import com.example.data.firebase.FirebaseGoogleAuthHelper
import com.example.data.firebase.GoogleSignInOutcome
import com.example.ui.theme.*
import kotlinx.coroutines.launch

/**
 * Reusable 1-tap Credential Manager Google Sign-In prompt for Firebase Firestore authorization.
 * Unlocks direct Firestore reads/writes when `firebase-auth-bridge` is offline or unauthenticated.
 */
@Composable
fun FirebaseGoogleAuthBanner(
  firebaseAuthState: FirebaseAuthBridgeState,
  requireAdminPrivileges: Boolean,
  onAuthCompleted: () -> Unit,
  onSignOutFirebase: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  buttonTestTag: String = "firebase_google_authorize_button",
  compact: Boolean = false
) {
  val authed = firebaseAuthState as? FirebaseAuthBridgeState.Authenticated
  val isSatisfied = authed != null && (!requireAdminPrivileges || authed.isAdmin)

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isSigningIn by remember { mutableStateOf(false) }
  var localMessage by remember { mutableStateOf<String?>(null) }

  if (isSatisfied && compact) {
    return
  }

  val containerColor = if (isSatisfied) Color(0xFF132B1B) else Color(0xFF1D180C)
  val borderColor = if (isSatisfied) GreenStock.copy(alpha = 0.5f) else GoldPrimary.copy(alpha = 0.6f)
  val titleColor = if (isSatisfied) Color(0xFF8CF49C) else GoldPrimary

  val statusSummary = when {
    isSatisfied ->
      "Firebase Cloud verified via Google (${authed!!.email.ifBlank { authed.uid }})."
    authed != null && requireAdminPrivileges && !authed.isAdmin ->
      "Signed into Firebase as ${authed.email.ifBlank { authed.uid }}, which is not in the Store Admin allowlist (${FirebaseGoogleAuthHelper.ADMIN_EMAIL_ALLOWLIST.joinToString(", ")}). Switch Google account to unlock Admin writes."
    requireAdminPrivileges ->
      "Authorize Firebase Cloud with your Google Admin account to save Flash Sales, Banners, Coupons, Store Settings & Requests."
    else ->
      "Verify with Google to securely submit and sync your requests with Firebase Cloud."
  }

  Surface(
    color = containerColor,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, borderColor),
    modifier = modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = if (isSatisfied) Icons.Default.VerifiedUser else Icons.Default.AccountCircle,
          contentDescription = "Firebase Google Authorization",
          tint = titleColor,
          modifier = Modifier.size(18.dp)
        )
        Text(
          text = if (isSatisfied) "Firebase Cloud Authorized" else "Google Firebase Authorization",
          color = titleColor,
          fontWeight = FontWeight.Bold,
          fontSize = 13.sp,
          modifier = Modifier.weight(1f)
        )
      }

      Text(
        text = statusSummary,
        color = if (isSatisfied) Color(0xFFD6F7DC) else Color.White.copy(alpha = 0.88f),
        fontSize = 11.sp,
        lineHeight = 16.sp
      )

      if (!localMessage.isNullOrBlank()) {
        Text(
          text = localMessage.orEmpty(),
          color = OrangeWarning,
          fontSize = 11.sp
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        if (!isSatisfied) {
          Button(
            onClick = {
              if (isSigningIn) return@Button
              localMessage = null
              isSigningIn = true
              scope.launch {
                val outcome = FirebaseGoogleAuthHelper.signInWithGoogle(context)
                isSigningIn = false
                when (outcome) {
                  is GoogleSignInOutcome.Success -> {
                    onAuthCompleted()
                    if (requireAdminPrivileges && !outcome.isAdmin) {
                      localMessage =
                        "Signed in as ${outcome.email}, which does not have Admin write permission."
                    }
                  }
                  GoogleSignInOutcome.Cancelled -> {
                    localMessage = "Google sign-in cancelled. Tap again whenever you're ready."
                  }
                  GoogleSignInOutcome.NoSavedCredential -> {
                    localMessage = "No Google account found on this device."
                  }
                  is GoogleSignInOutcome.Failure -> {
                    localMessage = outcome.message
                  }
                }
              }
            },
            enabled = !isSigningIn,
            colors = ButtonDefaults.buttonColors(
              containerColor = GoldPrimary,
              contentColor = BlackMain
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag(buttonTestTag)
          ) {
            if (isSigningIn) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = BlackMain,
                strokeWidth = 2.dp
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Signing in...", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            } else {
              Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = "Sign in with Google icon",
                modifier = Modifier.size(18.dp)
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (authed != null && requireAdminPrivileges) "Switch Google Account" else "Sign in with Google",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
              )
            }
          }
        }

        if (authed != null && onSignOutFirebase != null) {
          OutlinedButton(
            onClick = onSignOutFirebase,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            border = BorderStroke(1.dp, BlackCardBorder),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("${buttonTestTag}_signout")
          ) {
            Icon(
              imageVector = Icons.Outlined.Logout,
              contentDescription = "Disconnect Google Firebase session",
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Disconnect", fontSize = 12.sp)
          }
        }
      }
    }
  }
}
