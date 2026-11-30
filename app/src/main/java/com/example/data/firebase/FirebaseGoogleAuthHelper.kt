package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.util.FirebaseTelemetryManager
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.Locale

sealed class GoogleSignInOutcome {
  data class Success(
    val uid: String,
    val email: String,
    val isAdmin: Boolean
  ) : GoogleSignInOutcome()

  data object Cancelled : GoogleSignInOutcome()
  data object NoSavedCredential : GoogleSignInOutcome()
  data class Failure(val message: String) : GoogleSignInOutcome()
}

/**
 * Credential Manager + Firebase Auth Google Sign-In helper.
 * Works directly without requiring the Supabase `firebase-auth-bridge` Edge Function.
 */
object FirebaseGoogleAuthHelper {
  private const val TAG = "FirebaseGoogleAuth"

  val ADMIN_EMAIL_ALLOWLIST: Set<String> = setOf(
    "info@arshadcollection.store",
    "info.arshadcollection@gmail.com"
  )

  fun isAuthorizedAdminEmail(email: String?): Boolean {
    val normalized = email?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return normalized.isNotBlank() && normalized in ADMIN_EMAIL_ALLOWLIST
  }

  tailrec fun findActivity(context: Context?): Activity? = when (context) {
    null -> null
    is Activity -> context
    is ContextWrapper -> findActivity(context.baseContext)
    else -> null
  }

  private fun resolveWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotBlank() }
  }

  /**
   * Silent 1-tap auto sign-in for returning Google-authorized accounts.
   */
  suspend fun attemptAutoSignIn(context: Context): GoogleSignInOutcome {
    if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) {
      return GoogleSignInOutcome.Failure("Firebase is not configured on this build.")
    }
    val activity = findActivity(context)
      ?: return GoogleSignInOutcome.NoSavedCredential
    val webClientId = resolveWebClientId(context)
      ?: return GoogleSignInOutcome.Failure("Google Web Client ID is missing in Firebase config.")

    return try {
      val option = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(webClientId)
        .setAutoSelectEnabled(true)
        .build()
      val request = GetCredentialRequest.Builder()
        .addCredentialOption(option)
        .build()

      val response = CredentialManager.create(activity).getCredential(activity, request)
      signInWithGoogleCredential(response.credential)
    } catch (e: NoCredentialException) {
      Log.d(TAG, "No previously authorized Google credential found for silent sign-in.")
      GoogleSignInOutcome.NoSavedCredential
    } catch (e: GetCredentialCancellationException) {
      Log.d(TAG, "Silent Google Sign-In dismissed by user.")
      GoogleSignInOutcome.Cancelled
    } catch (e: CancellationException) {
      throw e
    } catch (e: GetCredentialException) {
      Log.d(TAG, "Silent Google Sign-In skipped: ${e.message}")
      GoogleSignInOutcome.NoSavedCredential
    } catch (e: Exception) {
      Log.w(TAG, "Silent Google Sign-In failed: ${e.message}")
      GoogleSignInOutcome.NoSavedCredential
    }
  }

  /**
   * Explicit Google Sign-In bottom sheet flow via Credential Manager.
   */
  suspend fun signInWithGoogle(context: Context): GoogleSignInOutcome {
    if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) {
      return GoogleSignInOutcome.Failure("Firebase is not configured on this build (google-services.json missing).")
    }
    val activity = findActivity(context)
      ?: return GoogleSignInOutcome.Failure("Unable to launch Google Sign-In outside an active screen.")
    val webClientId = resolveWebClientId(context)
      ?: return GoogleSignInOutcome.Failure("Google Web Client ID is missing in google-services.json.")

    return try {
      val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
      val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

      val response = CredentialManager.create(activity).getCredential(activity, request)
      signInWithGoogleCredential(response.credential)
    } catch (e: GetCredentialCancellationException) {
      Log.w(TAG, "User cancelled Google Sign-In: ${e.message}")
      GoogleSignInOutcome.Cancelled
    } catch (e: NoCredentialException) {
      Log.w(TAG, "No Google account available on device: ${e.message}")
      GoogleSignInOutcome.Failure("No Google account found on this device. Please sign into a Google account in device Settings.")
    } catch (e: CancellationException) {
      throw e
    } catch (e: GetCredentialException) {
      Log.e(TAG, "Credential Manager error: ${e.message}", e)
      GoogleSignInOutcome.Failure(e.message ?: "Google Sign-In failed on this device.")
    } catch (e: Exception) {
      Log.e(TAG, "Unexpected Firebase Google Sign-In error: ${e.message}", e)
      GoogleSignInOutcome.Failure(e.message ?: "Unable to sign in with Google.")
    }
  }

  private suspend fun signInWithGoogleCredential(credential: androidx.credentials.Credential): GoogleSignInOutcome {
    if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
      return GoogleSignInOutcome.Failure("Unsupported credential type returned by Google Sign-In.")
    }
    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
    val idToken = googleCredential.idToken
    if (idToken.isBlank()) {
      return GoogleSignInOutcome.Failure("Google Sign-In did not return an ID token.")
    }

    val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
    val authResult = FirebaseAuth.getInstance().signInWithCredential(firebaseCred).awaitResult()
    val fbUser = authResult.user
      ?: FirebaseAuth.getInstance().currentUser
      ?: return GoogleSignInOutcome.Failure("Firebase Authentication did not return a signed-in user.")

    val tokenResult = fbUser.getIdToken(true).awaitResult()
    val claimsIsAdmin = (tokenResult.claims["isAdmin"] as? Boolean) == true
    val verifiedEmailIsAdmin = fbUser.isEmailVerified && isAuthorizedAdminEmail(fbUser.email)
    val effectiveEmail = fbUser.email.orEmpty()
    val isAdmin = claimsIsAdmin || verifiedEmailIsAdmin

    Log.d(TAG, "Firebase Google Sign-In succeeded: uid=${fbUser.uid}, isAdmin=$isAdmin")
    return GoogleSignInOutcome.Success(
      uid = fbUser.uid,
      email = effectiveEmail,
      isAdmin = isAdmin
    )
  }

  suspend fun clearCredentialStateSafely(context: Context) {
    withContext(NonCancellable) {
      try {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Throwable) {
        Log.w(TAG, "clearCredentialState skipped: ${e.message}")
      }
    }
  }
}
