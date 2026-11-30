package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.util.FirebaseTelemetryManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class FirebaseAuthBridgeState {
  data object SignedOut : FirebaseAuthBridgeState()
  data object Authenticating : FirebaseAuthBridgeState()
  data class Authenticated(
    val uid: String,
    val email: String,
    val isAdmin: Boolean,
    val expiresAtMs: Long,
    val authProvider: String = "CUSTOM_TOKEN"
  ) : FirebaseAuthBridgeState()
  data class Error(
    val message: String,
    val isBridgeMissingConfig: Boolean = false,
    val needsGoogleSignIn: Boolean = false
  ) : FirebaseAuthBridgeState()
}

/**
 * Coordinates Firebase Authentication via either:
 * 1) Active Firebase Auth session (Google Sign-In via Credential Manager OR cached Custom Token)
 * 2) Server-side `firebase-auth-bridge` Supabase Edge Function when deployed
 *
 * Never stores service account credentials or mints tokens on the device.
 */
class FirebaseAuthBridge(
  private val context: Context,
  private val supabaseConfig: SupabaseConfig?,
  private val supabaseClient: SupabaseClient?
) {
  companion object {
    private const val TAG = "FirebaseAuthBridge"
    private const val PROVIDER_GOOGLE = "GOOGLE"
    private const val PROVIDER_CUSTOM_TOKEN = "CUSTOM_TOKEN"
  }

  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

  private val _state = MutableStateFlow<FirebaseAuthBridgeState>(FirebaseAuthBridgeState.SignedOut)
  val state: StateFlow<FirebaseAuthBridgeState> = _state.asStateFlow()

  fun currentFirebaseUid(): String? {
    if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) return null
    return try {
      FirebaseAuth.getInstance().currentUser?.uid
    } catch (_: Throwable) {
      null
    }
  }

  fun currentFirebaseEmail(): String? {
    if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) return null
    return try {
      FirebaseAuth.getInstance().currentUser?.email
    } catch (_: Throwable) {
      null
    }
  }

  private suspend fun hydrateFromFirebaseUser(
    fbUser: FirebaseUser,
    forceRefreshToken: Boolean
  ): FirebaseAuthBridgeState.Authenticated {
    val tokenResult = fbUser.getIdToken(forceRefreshToken).awaitResult()
    val hasGoogleProvider = fbUser.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
    val claimAdmin = (tokenResult.claims["isAdmin"] as? Boolean) == true
    val verifiedEmailAdmin = fbUser.isEmailVerified && FirebaseGoogleAuthHelper.isAuthorizedAdminEmail(fbUser.email)
    val expiresAtMs = if (tokenResult.expirationTimestamp > 0L) {
      // GetTokenResult#expirationTimestamp is in seconds since epoch if < 10^12, else ms
      if (tokenResult.expirationTimestamp < 1_000_000_000_000L) {
        tokenResult.expirationTimestamp * 1000L
      } else {
        tokenResult.expirationTimestamp
      }
    } else {
      System.currentTimeMillis() + 3_600_000L
    }
    return FirebaseAuthBridgeState.Authenticated(
      uid = fbUser.uid,
      email = fbUser.email.orEmpty(),
      isAdmin = claimAdmin || verifiedEmailAdmin,
      expiresAtMs = expiresAtMs,
      authProvider = if (hasGoogleProvider) PROVIDER_GOOGLE else PROVIDER_CUSTOM_TOKEN
    )
  }

  /**
   * Immediately updates bridge state after interactive or silent Google Sign-In completes.
   */
  suspend fun syncFromCurrentFirebaseUser(forceRefreshToken: Boolean = true): FirebaseAuthBridgeState =
    withContext(Dispatchers.IO) {
      if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) {
        val err = FirebaseAuthBridgeState.Error(
          message = "Firebase is not configured on this build (google-services.json unavailable).",
          isBridgeMissingConfig = true
        )
        _state.value = err
        return@withContext err
      }
      val fbUser = try {
        FirebaseAuth.getInstance().currentUser
      } catch (_: Throwable) {
        null
      } ?: run {
        _state.value = FirebaseAuthBridgeState.SignedOut
        return@withContext FirebaseAuthBridgeState.SignedOut
      }

      return@withContext try {
        val authed = hydrateFromFirebaseUser(fbUser, forceRefreshToken = forceRefreshToken)
        _state.value = authed
        authed
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val err = FirebaseAuthBridgeState.Error(
          message = e.message ?: "Unable to verify Firebase Google session.",
          needsGoogleSignIn = true
        )
        _state.value = err
        err
      }
    }

  /**
   * Ensures FirebaseAuth holds a live, non-expired session (Google Sign-In OR Custom Token from Edge Function).
   */
  suspend fun ensureAuthenticated(forceRefresh: Boolean = false): Result<FirebaseAuthBridgeState.Authenticated> =
    withContext(Dispatchers.IO) {
      if (!FirebaseTelemetryManager.isFirebaseAvailable(context)) {
        val err = "Firebase is not configured on this build (google-services.json unavailable)."
        _state.value = FirebaseAuthBridgeState.Error(err, isBridgeMissingConfig = true)
        return@withContext Result.failure(IllegalStateException(err))
      }

      val existingState = _state.value as? FirebaseAuthBridgeState.Authenticated
      val currentFbUser = try {
        FirebaseAuth.getInstance().currentUser
      } catch (_: Throwable) {
        null
      }

      if (currentFbUser != null) {
        val hasGoogleProvider = currentFbUser.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        // Reuse valid cached session quickly when not forcing refresh
        if (!forceRefresh &&
          existingState != null &&
          currentFbUser.uid == existingState.uid &&
          System.currentTimeMillis() < (existingState.expiresAtMs - 60_000L)
        ) {
          return@withContext Result.success(existingState)
        }

        // If signed in with Google (direct Firebase Auth) OR not forcing custom-token re-exchange,
        // hydrate directly from Firebase Auth without hitting Supabase firebase-auth-bridge.
        if (hasGoogleProvider || !forceRefresh) {
          try {
            val authed = hydrateFromFirebaseUser(currentFbUser, forceRefreshToken = forceRefresh)
            _state.value = authed
            return@withContext Result.success(authed)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.w(TAG, "Direct Firebase token refresh failed, will evaluate bridge fallback: ${e.message}")
            if (hasGoogleProvider) {
              val err = e.message ?: "Google Firebase session expired. Please sign in with Google again."
              _state.value = FirebaseAuthBridgeState.Error(err, needsGoogleSignIn = true)
              return@withContext Result.failure(IllegalStateException(err))
            }
          }
        }
      }

      val config = supabaseConfig
      val client = supabaseClient
      if (config == null || client == null || !config.isConfigured()) {
        val err = "Tap 'Sign in with Google' to authorize Firebase Cloud sync on this device."
        _state.value = FirebaseAuthBridgeState.Error(err, isBridgeMissingConfig = true, needsGoogleSignIn = true)
        return@withContext Result.failure(IllegalStateException(err))
      }

      val accessToken = client.getActiveUserAccessToken()
      if (accessToken.isNullOrBlank()) {
        val err = "Sign in with Google or your store account to authorize Firebase Cloud writes."
        _state.value = FirebaseAuthBridgeState.Error(err, needsGoogleSignIn = true)
        return@withContext Result.failure(SecurityException(err))
      }

      _state.value = FirebaseAuthBridgeState.Authenticating
      try {
        val url = "${config.getSupabaseUrl().trimEnd('/')}/functions/v1/firebase-auth-bridge"
        val req = Request.Builder()
          .url(url)
          .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", config.getAnonKey())
          .addHeader("Authorization", "Bearer $accessToken")
          .build()

        val responseJson = httpClient.newCall(req).execute().use { resp ->
          val rawBody = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            val parsedErr = runCatching { JSONObject(rawBody) }.getOrNull()
            val code = parsedErr?.optString("code").orEmpty()
            val missingBridge = resp.code == 404 || resp.code == 503 || code == "FIREBASE_BRIDGE_NOT_CONFIGURED"
            val msg = when {
              resp.code == 404 ->
                "Tap 'Sign in with Google' to authorize Firebase Cloud writes directly (Edge Function 'firebase-auth-bridge' is not deployed on Supabase)."
              resp.code == 503 || code == "FIREBASE_BRIDGE_NOT_CONFIGURED" ->
                "Tap 'Sign in with Google' to authorize Firebase Cloud writes directly."
              resp.code == 401 ->
                parsedErr?.optString("error").orEmpty().ifBlank {
                  "Supabase session expired. Tap 'Sign in with Google' or sign in again."
                }
              else ->
                parsedErr?.optString("error").orEmpty().ifBlank {
                  "Firebase Auth Bridge HTTP ${resp.code}: $rawBody"
                }
            }
            _state.value = FirebaseAuthBridgeState.Error(
              message = msg,
              isBridgeMissingConfig = missingBridge,
              needsGoogleSignIn = true
            )
            return@withContext Result.failure(IllegalStateException(msg))
          }
          JSONObject(rawBody)
        }

        val customToken = responseJson.optString("customToken").trim()
        val uid = responseJson.optString("uid").trim()
        val email = responseJson.optString("email").trim()
        val isAdmin = responseJson.optBoolean("isAdmin", false)
        val expiresAtMs = responseJson.optLong("expiresAtMs", System.currentTimeMillis() + 3_600_000L)

        if (customToken.isBlank() || uid.isBlank()) {
          val msg = "Invalid Firebase token returned from firebase-auth-bridge. Please sign in with Google."
          _state.value = FirebaseAuthBridgeState.Error(msg, needsGoogleSignIn = true)
          return@withContext Result.failure(IllegalStateException(msg))
        }

        FirebaseAuth.getInstance().signInWithCustomToken(customToken).awaitResult()
        // Force refresh ID token so custom claims (`isAdmin`) are immediately stamped for Firestore rules
        FirebaseAuth.getInstance().currentUser?.getIdToken(true)?.awaitResult()

        val authed = FirebaseAuthBridgeState.Authenticated(
          uid = uid,
          email = email,
          isAdmin = isAdmin,
          expiresAtMs = expiresAtMs,
          authProvider = PROVIDER_CUSTOM_TOKEN
        )
        _state.value = authed
        Log.d(TAG, "Authenticated Firebase custom token for uid=$uid (isAdmin=$isAdmin)")
        Result.success(authed)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val msg = e.message ?: "Failed to initialize Firebase Cloud session. Try signing in with Google."
        Log.w(TAG, "Firebase auth bridge failed: $msg")
        _state.value = FirebaseAuthBridgeState.Error(msg, needsGoogleSignIn = true)
        Result.failure(e)
      }
    }

  suspend fun signOutSafely() {
    withContext(NonCancellable) {
      _state.value = FirebaseAuthBridgeState.SignedOut
      if (FirebaseTelemetryManager.isFirebaseAvailable(context)) {
        try {
          FirebaseAuth.getInstance().signOut()
        } catch (e: Throwable) {
          Log.w(TAG, "FirebaseAuth signOut skipped: ${e.message}")
        }
      }
      FirebaseGoogleAuthHelper.clearCredentialStateSafely(context)
    }
  }
}
