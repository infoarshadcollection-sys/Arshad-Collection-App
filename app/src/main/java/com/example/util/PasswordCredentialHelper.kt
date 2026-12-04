package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

sealed class SavedPasswordOutcome {
  data class Success(
    val email: String,
    val password: String
  ) : SavedPasswordOutcome()

  data object Cancelled : SavedPasswordOutcome()
  data object Unavailable : SavedPasswordOutcome()
}

/**
 * Integrates Jetpack Credential Manager (Google Password Manager) and Android Autofill
 * for customer Email & Password login and account registration.
 */
object PasswordCredentialHelper {
  private const val TAG = "PasswordCredHelper"

  tailrec fun findActivity(context: Context?): Activity? = when (context) {
    null -> null
    is Activity -> context
    is ContextWrapper -> findActivity(context.baseContext)
    else -> null
  }

  private fun isRobolectricEnvironment(): Boolean {
    return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
  }

  /**
   * Queries Credential Manager / Google Password Manager for saved email & password credentials.
   */
  suspend fun fetchSavedPassword(context: Context): SavedPasswordOutcome {
    if (isRobolectricEnvironment()) return SavedPasswordOutcome.Unavailable
    val activity = findActivity(context) ?: return SavedPasswordOutcome.Unavailable

    return try {
      val request = GetCredentialRequest.Builder()
        .addCredentialOption(GetPasswordOption())
        .build()

      val response = CredentialManager.create(activity).getCredential(
        context = activity,
        request = request
      )

      val passwordCred = response.credential as? PasswordCredential
      if (passwordCred != null && passwordCred.id.isNotBlank() && passwordCred.password.isNotBlank()) {
        SavedPasswordOutcome.Success(
          email = passwordCred.id.trim(),
          password = passwordCred.password
        )
      } else {
        SavedPasswordOutcome.Unavailable
      }
    } catch (_: NoCredentialException) {
      SavedPasswordOutcome.Unavailable
    } catch (_: GetCredentialCancellationException) {
      SavedPasswordOutcome.Cancelled
    } catch (e: CancellationException) {
      throw e
    } catch (e: GetCredentialException) {
      Log.d(TAG, "Credential Manager password lookup skipped: ${e.message}")
      SavedPasswordOutcome.Unavailable
    } catch (e: Throwable) {
      Log.w(TAG, "Unexpected password lookup issue: ${e.message}")
      SavedPasswordOutcome.Unavailable
    }
  }

  /**
   * Prompts Android / Google Password Manager to save or update the customer's email and password.
   * Uses the Activity lifecycleScope when available so navigation after auth never cancels the save sheet.
   */
  fun savePasswordAsync(context: Context, email: String, password: String) {
    if (isRobolectricEnvironment()) return
    val cleanEmail = email.trim()
    if (cleanEmail.isBlank() || password.isBlank()) return

    val activity = findActivity(context) ?: return
    val scope = (activity as? LifecycleOwner)?.lifecycleScope
      ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    scope.launch {
      try {
        val request = CreatePasswordRequest(
          id = cleanEmail,
          password = password
        )
        CredentialManager.create(activity).createCredential(
          context = activity,
          request = request
        )
      } catch (_: CreateCredentialCancellationException) {
        // User chose "Not now"
      } catch (e: CancellationException) {
        throw e
      } catch (e: CreateCredentialException) {
        Log.d(TAG, "Save password skipped: ${e.message}")
      } catch (e: Throwable) {
        Log.w(TAG, "Unexpected save password issue: ${e.message}")
      }
    }
  }
}

/**
 * Connects a Jetpack Compose text field to the Android Autofill framework (Google Password Manager,
 * inline keyboard suggestions, and autofill dropdowns).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.connectAutofill(
  autofillTypes: List<AutofillType>,
  onFill: (String) -> Unit
): Modifier {
  val currentOnFill by rememberUpdatedState(onFill)
  val autofill = LocalAutofill.current
  val autofillTree = LocalAutofillTree.current

  val autofillNode = remember(autofillTypes) {
    AutofillNode(
      autofillTypes = autofillTypes,
      onFill = { value -> currentOnFill(value) }
    )
  }

  DisposableEffect(autofillNode) {
    autofillTree += autofillNode
    onDispose {
      autofill?.cancelAutofillForNode(autofillNode)
    }
  }

  return this
    .onGloballyPositioned { coordinates ->
      autofillNode.boundingBox = coordinates.boundsInWindow()
    }
    .onFocusChanged { focusState ->
      if (autofill != null) {
        if (focusState.isFocused) {
          autofill.requestAutofillForNode(autofillNode)
        } else {
          autofill.cancelAutofillForNode(autofillNode)
        }
      }
    }
}
