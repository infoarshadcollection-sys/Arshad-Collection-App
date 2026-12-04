package com.example.data.supabase

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig

class SupabaseConfig(context: Context) {

  private val prefs: SharedPreferences =
    context.getSharedPreferences("arshad_supabase_config", Context.MODE_PRIVATE)

  companion object {
    private const val KEY_URL = "supabase_url"
    private const val KEY_ANON_KEY = "supabase_anon_key"
    private const val KEY_STORAGE_BUCKET = "supabase_storage_bucket"
    private const val KEY_AUTH_ACCESS_TOKEN = "supabase_auth_access_token"
    private const val KEY_AUTH_REFRESH_TOKEN = "supabase_auth_refresh_token"
    private const val KEY_AUTH_EXPIRES_AT_MS = "supabase_auth_expires_at_ms"
    private const val KEY_AUTH_EMAIL = "supabase_auth_email"
    private const val KEY_AUTH_USER_ID = "supabase_auth_user_id"
    const val DEFAULT_STORAGE_BUCKET = "products"
  }

  fun getSupabaseUrl(): String {
    val saved = prefs.getString(KEY_URL, null)
    if (!saved.isNullOrBlank()) return cleanUrl(saved)

    // Fallback to BuildConfig generated from .env / .env.example
    return try {
      val buildUrl = BuildConfig.SUPABASE_URL
      if (buildUrl.isNotBlank() && !buildUrl.contains("your-project.supabase.co")) {
        cleanUrl(buildUrl)
      } else {
        saved ?: ""
      }
    } catch (e: Throwable) {
      saved ?: ""
    }
  }

  fun getAnonKey(): String {
    val saved = prefs.getString(KEY_ANON_KEY, null)
    if (!saved.isNullOrBlank()) return saved.trim()

    val publishableKey = try {
      BuildConfig.SUPABASE_PUBLISHABLE_KEY
    } catch (_: Throwable) {
      ""
    }
    if (publishableKey.isNotBlank() && !publishableKey.contains("placeholder", ignoreCase = true)) {
      return publishableKey.trim()
    }

    return try {
      val buildKey = BuildConfig.SUPABASE_ANON_KEY
      if (buildKey.isNotBlank() && !buildKey.contains("placeholder", ignoreCase = true)) {
        buildKey.trim()
      } else {
        saved ?: ""
      }
    } catch (e: Throwable) {
      saved ?: ""
    }
  }

  fun getStorageBucket(): String {
    return prefs.getString(KEY_STORAGE_BUCKET, DEFAULT_STORAGE_BUCKET) ?: DEFAULT_STORAGE_BUCKET
  }

  fun saveAuthSession(
    accessToken: String,
    refreshToken: String,
    expiresInSeconds: Long,
    email: String = "",
    userId: String = ""
  ) {
    val expiresAtMs = System.currentTimeMillis() + (expiresInSeconds.coerceAtLeast(60L) * 1000L)
    val editor = prefs.edit()
      .putString(KEY_AUTH_ACCESS_TOKEN, accessToken.trim())
      .putString(KEY_AUTH_REFRESH_TOKEN, refreshToken.trim())
      .putLong(KEY_AUTH_EXPIRES_AT_MS, expiresAtMs)
    if (email.isNotBlank()) {
      editor.putString(KEY_AUTH_EMAIL, email.trim().lowercase())
    }
    if (userId.isNotBlank()) {
      editor.putString(KEY_AUTH_USER_ID, userId.trim())
    }
    editor.commit()
  }

  fun getAuthAccessToken(): String = prefs.getString(KEY_AUTH_ACCESS_TOKEN, "")?.trim().orEmpty()

  fun getAuthRefreshToken(): String = prefs.getString(KEY_AUTH_REFRESH_TOKEN, "")?.trim().orEmpty()

  fun getAuthExpiresAtMs(): Long = prefs.getLong(KEY_AUTH_EXPIRES_AT_MS, 0L)

  fun getAuthEmail(): String = prefs.getString(KEY_AUTH_EMAIL, "")?.trim().orEmpty()

  fun getAuthUserId(): String = prefs.getString(KEY_AUTH_USER_ID, "")?.trim().orEmpty()

  fun hasValidAuthToken(nowMs: Long = System.currentTimeMillis()): Boolean {
    val token = getAuthAccessToken()
    val expiresAt = getAuthExpiresAtMs()
    return token.isNotBlank() && (expiresAt == 0L || nowMs < (expiresAt - 30_000L))
  }

  fun hasAuthenticatedSession(): Boolean = hasValidAuthToken() || getAuthRefreshToken().isNotBlank()

  fun clearAuthSession() {
    prefs.edit()
      .remove(KEY_AUTH_ACCESS_TOKEN)
      .remove(KEY_AUTH_REFRESH_TOKEN)
      .remove(KEY_AUTH_EXPIRES_AT_MS)
      .remove(KEY_AUTH_EMAIL)
      .remove(KEY_AUTH_USER_ID)
      .commit()
  }

  fun isConfigured(): Boolean {
    val url = getSupabaseUrl()
    val key = getAnonKey()
    return url.isNotBlank() &&
      url.startsWith("http") &&
      key.isNotBlank() &&
      !url.contains("your-project.supabase.co") &&
      !key.contains("placeholder", ignoreCase = true)
  }

  fun saveCredentials(url: String, anonKey: String, bucket: String = DEFAULT_STORAGE_BUCKET) {
    prefs.edit()
      .putString(KEY_URL, cleanUrl(url.trim()))
      .putString(KEY_ANON_KEY, anonKey.trim())
      .putString(KEY_STORAGE_BUCKET, bucket.trim().ifBlank { DEFAULT_STORAGE_BUCKET })
      .apply()
  }

  fun clearCredentials() {
    prefs.edit().clear().apply()
  }

  fun resolveImageUrl(rawImage: String): String {
    val trimmed = rawImage.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
      return trimmed
    }
    // If it's a relative path in Supabase Storage
    val baseUrl = getSupabaseUrl()
    if (baseUrl.isBlank()) return trimmed
    val cleanPath = trimmed.trimStart('/')
    val knownBucketPrefixes = listOf(
      "banners/",
      "categories/",
      "avatars/",
      "return-proofs/",
      "products/",
      "product-images/"
    )
    return if (knownBucketPrefixes.any { cleanPath.startsWith(it, ignoreCase = true) }) {
      "$baseUrl/storage/v1/object/public/$cleanPath"
    } else {
      val bucket = getStorageBucket()
      "$baseUrl/storage/v1/object/public/$bucket/$cleanPath"
    }
  }

  private fun cleanUrl(url: String): String {
    var cleaned = url.trim()
    if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
      cleaned = "https://$cleaned"
    }
    return cleaned.trimEnd('/')
  }
}
