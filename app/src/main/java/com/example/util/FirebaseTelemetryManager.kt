package com.example.util

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.Product
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.perf.FirebasePerformance
import com.google.firebase.perf.metrics.Trace

data class FirebaseServicesStatus(
  val isFirebaseConfigured: Boolean = false,
  val pushNotificationsActive: Boolean = false,
  val analyticsEnabled: Boolean = false,
  val crashlyticsEnabled: Boolean = false,
  val performanceMonitoringEnabled: Boolean = false
)

/**
 * Telemetry-only Firebase coordinator for Push Notifications (FCM), Analytics, Crashlytics,
 * and Performance Monitoring. Supabase remains the sole source of truth for all business data.
 *
 * Gracefully no-ops when `app/google-services.json` is not present (such as local unit tests
 * or unprovisioned preview builds) so the app never throws Firebase initialization exceptions.
 */
object FirebaseTelemetryManager {
  private const val TAG = "FirebaseTelemetry"

  @Volatile
  private var initialized = false

  fun isFirebaseAvailable(context: Context): Boolean {
    return try {
      if (FirebaseApp.getApps(context).isNotEmpty()) {
        true
      } else {
        FirebaseApp.initializeApp(context) != null
      }
    } catch (_: Throwable) {
      false
    }
  }

  fun initialize(context: Context) {
    if (initialized) return
    val appCtx = context.applicationContext ?: context
    if (!isFirebaseAvailable(appCtx)) {
      Log.d(TAG, "FirebaseApp unavailable (missing app/google-services.json); telemetry inactive.")
      return
    }
    try {
      FirebaseAnalytics.getInstance(appCtx).setAnalyticsCollectionEnabled(true)
    } catch (e: Throwable) {
      Log.w(TAG, "Firebase Analytics init skipped: ${e.message}")
    }
    try {
      FirebaseCrashlytics.getInstance().apply {
        setCrashlyticsCollectionEnabled(true)
        setCustomKey("app_version", BuildConfig.VERSION_NAME)
        setCustomKey("data_backend", "supabase")
      }
    } catch (e: Throwable) {
      Log.w(TAG, "Firebase Crashlytics init skipped: ${e.message}")
    }
    try {
      FirebasePerformance.getInstance().isPerformanceCollectionEnabled = true
    } catch (e: Throwable) {
      Log.w(TAG, "Firebase Performance init skipped: ${e.message}")
    }
    initialized = true
  }

  fun getStatus(context: Context): FirebaseServicesStatus {
    val configured = isFirebaseAvailable(context)
    if (!configured) return FirebaseServicesStatus()
    return FirebaseServicesStatus(
      isFirebaseConfigured = true,
      pushNotificationsActive = PushNotificationManager.getCachedFcmToken(context).isNotBlank() ||
        PushNotificationManager.areNotificationsEnabled(context),
      analyticsEnabled = true,
      crashlyticsEnabled = true,
      performanceMonitoringEnabled = true
    )
  }

  fun logScreenView(context: Context, screenName: String) {
    if (!isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName.take(80))
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
    } catch (_: Throwable) {}
  }

  fun logProductView(context: Context, product: Product) {
    if (!isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putString(FirebaseAnalytics.Param.ITEM_ID, product.supabaseId.ifBlank { product.id.toString() })
        putString(FirebaseAnalytics.Param.ITEM_NAME, product.name.take(80))
        putString(FirebaseAnalytics.Param.ITEM_CATEGORY, product.categoryId.take(40))
        putDouble(FirebaseAnalytics.Param.PRICE, product.currentPrice)
        putString(FirebaseAnalytics.Param.CURRENCY, "PKR")
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.VIEW_ITEM, bundle)
    } catch (_: Throwable) {}
  }

  fun logAddToCart(context: Context, product: Product, quantity: Int) {
    if (!isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putString(FirebaseAnalytics.Param.ITEM_ID, product.supabaseId.ifBlank { product.id.toString() })
        putString(FirebaseAnalytics.Param.ITEM_NAME, product.name.take(80))
        putDouble(FirebaseAnalytics.Param.VALUE, product.currentPrice * quantity.coerceAtLeast(1))
        putString(FirebaseAnalytics.Param.CURRENCY, "PKR")
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.ADD_TO_CART, bundle)
    } catch (_: Throwable) {}
  }

  fun logBeginCheckout(context: Context, totalAmount: Double, itemCount: Int) {
    if (!isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putDouble(FirebaseAnalytics.Param.VALUE, totalAmount)
        putString(FirebaseAnalytics.Param.CURRENCY, "PKR")
        putLong("item_count", itemCount.toLong())
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.BEGIN_CHECKOUT, bundle)
    } catch (_: Throwable) {}
  }

  fun logPurchase(context: Context, orderNumber: String, totalAmount: Double) {
    if (!isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putString(FirebaseAnalytics.Param.TRANSACTION_ID, orderNumber.take(64))
        putDouble(FirebaseAnalytics.Param.VALUE, totalAmount)
        putString(FirebaseAnalytics.Param.CURRENCY, "PKR")
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.PURCHASE, bundle)
    } catch (_: Throwable) {}
  }

  fun logSearch(context: Context, query: String) {
    val clean = query.trim()
    if (clean.isBlank() || !isFirebaseAvailable(context)) return
    try {
      val bundle = Bundle().apply {
        putString(FirebaseAnalytics.Param.SEARCH_TERM, clean.take(80))
      }
      FirebaseAnalytics.getInstance(context).logEvent(FirebaseAnalytics.Event.SEARCH, bundle)
    } catch (_: Throwable) {}
  }

  fun startTrace(context: Context?, traceName: String): Trace? {
    val ctx = context ?: return null
    if (!isFirebaseAvailable(ctx)) return null
    return try {
      FirebasePerformance.getInstance().newTrace(traceName.take(96)).apply { start() }
    } catch (_: Throwable) {
      null
    }
  }

  fun stopTrace(trace: Trace?, attributeKey: String? = null, attributeValue: String? = null) {
    if (trace == null) return
    try {
      if (!attributeKey.isNullOrBlank() && !attributeValue.isNullOrBlank()) {
        trace.putAttribute(attributeKey.take(40), attributeValue.take(100))
      }
      trace.stop()
    } catch (_: Throwable) {}
  }

  fun recordNonFatal(context: Context?, tag: String, throwable: Throwable) {
    val ctx = context ?: return
    if (!isFirebaseAvailable(ctx)) return
    try {
      FirebaseCrashlytics.getInstance().apply {
        log("[$tag] ${throwable.message.orEmpty().take(240)}")
        recordException(throwable)
      }
    } catch (_: Throwable) {}
  }
}
