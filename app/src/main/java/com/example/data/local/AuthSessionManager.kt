package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.model.User
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Persists authenticated Admin and Customer login sessions separately with cryptographic
 * HMAC-SHA256 integrity verification and synchronous disk commits so sessions survive
 * app close and device restarts until the user explicitly taps Sign Out.
 */
class AuthSessionManager(context: Context) {

  private val appContext = context.applicationContext

  private val authIndexPrefs: SharedPreferences =
    appContext.getSharedPreferences(AUTH_INDEX_PREFS, Context.MODE_PRIVATE)
  private val adminSessionPrefs: SharedPreferences =
    appContext.getSharedPreferences(ADMIN_SESSION_PREFS, Context.MODE_PRIVATE)
  private val customerSessionPrefs: SharedPreferences =
    appContext.getSharedPreferences(CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE)
  private val cryptoFallbackPrefs: SharedPreferences =
    appContext.getSharedPreferences(CRYPTO_FALLBACK_PREFS, Context.MODE_PRIVATE)

  data class RestoredSession(
    val user: User,
    val sessionToken: String,
    val loggedInAt: Long
  )

  companion object {
    const val AUTH_INDEX_PREFS = "arshad_auth_prefs"
    const val ADMIN_SESSION_PREFS = "arshad_admin_session_prefs"
    const val CUSTOMER_SESSION_PREFS = "arshad_customer_session_prefs"
    private const val CRYPTO_FALLBACK_PREFS = "arshad_session_crypto_prefs"

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "arshad_session_hmac_v1"
    private const val KEY_FALLBACK_SECRET = "hmac_secret_b64"

    const val KEY_ACTIVE_UID = "active_user_uid"
    const val KEY_ACTIVE_ROLE = "active_session_role"
    const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    const val KEY_GUEST_MODE = "guest_mode"
    private const val KEY_LEGACY_TOKEN = "session_token"
    private const val KEY_LEGACY_EXPIRES = "session_expires_at"

    private const val KEY_UID = "uid"
    private const val KEY_EMAIL = "email"
    private const val KEY_USERNAME = "username"
    private const val KEY_ROLE = "role"
    private const val KEY_SESSION_TOKEN = "session_token"
    private const val KEY_CREATED_AT = "created_at"
    private const val KEY_LOGGED_IN_AT = "logged_in_at"
    private const val KEY_SIGNATURE = "hmac_signature"

    fun isAllowlistedAdminEmail(email: String): Boolean {
      val clean = email.trim().lowercase()
      return clean == "info@arshadcollection.store" || clean == "info.arshadcollection@gmail.com"
    }
  }

  /**
   * Saves the authenticated user's session synchronously (commit) into the role-isolated
   * Admin or Customer session store. Returns the generated session token.
   */
  fun saveSession(user: User): String {
    val cleanEmail = user.email.trim().lowercase()
    val effectiveRole = if (
      user.role.equals("admin", ignoreCase = true) && isAllowlistedAdminEmail(cleanEmail)
    ) {
      "admin"
    } else {
      "customer"
    }

    val tokenBytes = ByteArray(32)
    SecureRandom().nextBytes(tokenBytes)
    val sessionToken = Base64.encodeToString(tokenBytes, Base64.NO_WRAP)
    val now = System.currentTimeMillis()
    val payload = canonicalPayload(
      uid = user.uid,
      email = cleanEmail,
      username = user.username,
      role = effectiveRole,
      sessionToken = sessionToken
    )
    val signature = computeHmac(payload)

    val targetPrefs = prefsForRole(effectiveRole)
    targetPrefs.edit()
      .putString(KEY_UID, user.uid)
      .putString(KEY_EMAIL, cleanEmail)
      .putString(KEY_USERNAME, user.username)
      .putString(KEY_ROLE, effectiveRole)
      .putString(KEY_SESSION_TOKEN, sessionToken)
      .putLong(KEY_CREATED_AT, user.createdAt)
      .putLong(KEY_LOGGED_IN_AT, now)
      .putString(KEY_SIGNATURE, signature)
      .commit()

    authIndexPrefs.edit()
      .putString(KEY_ACTIVE_ROLE, effectiveRole)
      .putString(KEY_ACTIVE_UID, user.uid)
      .putString(KEY_LEGACY_TOKEN, sessionToken)
      .remove(KEY_LEGACY_EXPIRES)
      .putBoolean(KEY_ONBOARDING_COMPLETED, true)
      .putBoolean(KEY_GUEST_MODE, false)
      .commit()

    return sessionToken
  }

  /**
   * Restores the active authenticated session (Admin or Customer) from its isolated store.
   * Sessions do not auto-expire on app close or device reboot; only explicit logout clears them.
   */
  fun restoreActiveSession(): RestoredSession? {
    val activeRole = authIndexPrefs.getString(KEY_ACTIVE_ROLE, null)?.trim()?.lowercase()
    if (activeRole == "admin") {
      return readVerifiedSession(adminSessionPrefs, expectedRole = "admin")
    }
    if (activeRole == "customer") {
      return readVerifiedSession(customerSessionPrefs, expectedRole = "customer")
    }
    return null
  }

  /**
   * Returns a verified Admin session if stored and valid, strictly isolated from Customer state.
   */
  fun restoreAdminSession(): RestoredSession? {
    return readVerifiedSession(adminSessionPrefs, expectedRole = "admin")
  }

  /**
   * Returns a verified Customer session if stored and valid, strictly isolated from Admin state.
   */
  fun restoreCustomerSession(): RestoredSession? {
    return readVerifiedSession(customerSessionPrefs, expectedRole = "customer")
  }

  /**
   * Reads legacy `active_user_uid` for seamless migration of installs logged in prior to this update.
   */
  fun getLegacyActiveUid(): String? {
    if (!authIndexPrefs.getString(KEY_ACTIVE_ROLE, null).isNullOrBlank()) return null
    return authIndexPrefs.getString(KEY_ACTIVE_UID, null)?.takeIf { it.isNotBlank() }
  }

  /**
   * Clears ONLY on explicit user Logout action.
   */
  fun clearActiveSession() {
    val activeRole = authIndexPrefs.getString(KEY_ACTIVE_ROLE, null)?.trim()?.lowercase()
    when (activeRole) {
      "admin" -> adminSessionPrefs.edit().clear().commit()
      "customer" -> customerSessionPrefs.edit().clear().commit()
      else -> {
        adminSessionPrefs.edit().clear().commit()
        customerSessionPrefs.edit().clear().commit()
      }
    }

    authIndexPrefs.edit()
      .remove(KEY_ACTIVE_ROLE)
      .remove(KEY_ACTIVE_UID)
      .remove(KEY_LEGACY_TOKEN)
      .remove(KEY_LEGACY_EXPIRES)
      .commit()
  }

  fun clearAdminSession() {
    adminSessionPrefs.edit().clear().commit()
    if (authIndexPrefs.getString(KEY_ACTIVE_ROLE, null).equals("admin", ignoreCase = true)) {
      authIndexPrefs.edit()
        .remove(KEY_ACTIVE_ROLE)
        .remove(KEY_ACTIVE_UID)
        .remove(KEY_LEGACY_TOKEN)
        .remove(KEY_LEGACY_EXPIRES)
        .commit()
    }
  }

  fun clearCustomerSession() {
    customerSessionPrefs.edit().clear().commit()
    if (authIndexPrefs.getString(KEY_ACTIVE_ROLE, null).equals("customer", ignoreCase = true)) {
      authIndexPrefs.edit()
        .remove(KEY_ACTIVE_ROLE)
        .remove(KEY_ACTIVE_UID)
        .remove(KEY_LEGACY_TOKEN)
        .remove(KEY_LEGACY_EXPIRES)
        .commit()
    }
  }

  private fun prefsForRole(role: String): SharedPreferences {
    return if (role == "admin") adminSessionPrefs else customerSessionPrefs
  }

  private fun readVerifiedSession(
    prefs: SharedPreferences,
    expectedRole: String
  ): RestoredSession? {
    val uid = prefs.getString(KEY_UID, null)?.trim().orEmpty()
    val email = prefs.getString(KEY_EMAIL, null)?.trim()?.lowercase().orEmpty()
    val username = prefs.getString(KEY_USERNAME, null)?.trim().orEmpty()
    val role = prefs.getString(KEY_ROLE, null)?.trim()?.lowercase().orEmpty()
    val sessionToken = prefs.getString(KEY_SESSION_TOKEN, null)?.trim().orEmpty()
    val signature = prefs.getString(KEY_SIGNATURE, null)?.trim().orEmpty()
    val createdAt = prefs.getLong(KEY_CREATED_AT, 0L)
    val loggedInAt = prefs.getLong(KEY_LOGGED_IN_AT, 0L)

    if (uid.isBlank() || email.isBlank() || username.isBlank() || sessionToken.isBlank() || signature.isBlank()) {
      return null
    }
    if (role != expectedRole) {
      return null
    }
    if (expectedRole == "admin" && !isAllowlistedAdminEmail(email)) {
      return null
    }

    val payload = canonicalPayload(
      uid = uid,
      email = email,
      username = username,
      role = role,
      sessionToken = sessionToken
    )
    if (!verifyHmac(payload, signature)) {
      return null
    }

    return RestoredSession(
      user = User(
        id = 0L,
        uid = uid,
        email = email,
        username = username,
        role = role,
        createdAt = if (createdAt > 0L) createdAt else System.currentTimeMillis()
      ),
      sessionToken = sessionToken,
      loggedInAt = loggedInAt
    )
  }

  private fun canonicalPayload(
    uid: String,
    email: String,
    username: String,
    role: String,
    sessionToken: String
  ): String {
    return "$uid|$email|$username|$role|$sessionToken"
  }

  private fun computeHmac(payload: String): String {
    val key = getOrCreateHmacKey()
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(key)
    val raw = mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
    return Base64.encodeToString(raw, Base64.NO_WRAP)
  }

  private fun verifyHmac(payload: String, storedSignature: String): Boolean {
    return try {
      val expected = Base64.decode(computeHmac(payload), Base64.NO_WRAP)
      val actual = Base64.decode(storedSignature, Base64.NO_WRAP)
      MessageDigest.isEqual(expected, actual)
    } catch (_: Throwable) {
      false
    }
  }

  @Synchronized
  private fun getOrCreateHmacKey(): SecretKey {
    try {
      val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
      keyStore.load(null)
      val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
      if (existing != null) return existing

      val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE_PROVIDER)
      val spec = KeyGenParameterSpec.Builder(
        KEYSTORE_ALIAS,
        KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
      ).build()
      keyGenerator.init(spec)
      return keyGenerator.generateKey()
    } catch (_: Throwable) {
      // Fallback for JVM/Robolectric test environments without AndroidKeyStore provider
      val existingB64 = cryptoFallbackPrefs.getString(KEY_FALLBACK_SECRET, null)
      val secretBytes = if (!existingB64.isNullOrBlank()) {
        Base64.decode(existingB64, Base64.NO_WRAP)
      } else {
        ByteArray(32).also { bytes ->
          SecureRandom().nextBytes(bytes)
          cryptoFallbackPrefs.edit()
            .putString(KEY_FALLBACK_SECRET, Base64.encodeToString(bytes, Base64.NO_WRAP))
            .commit()
        }
      }
      return SecretKeySpec(secretBytes, "HmacSHA256")
    }
  }
}
