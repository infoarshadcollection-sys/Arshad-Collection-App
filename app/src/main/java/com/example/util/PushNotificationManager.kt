package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.Product
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

object PushNotificationManager {

  private const val TAG = "PushNotificationManager"
  private const val PREFS_NAME = "arshad_collection_prefs"
  private const val AUTH_PREFS_NAME = "arshad_auth_prefs"
  private const val KEY_DEVICE_ID = "arshad_device_uuid"
  private const val KEY_FCM_TOKEN = "fcm_token"
  private const val KEY_PROCESSED_DEDUP_KEYS = "processed_notification_dedup_keys"
  private const val MAX_STORED_DEDUP_KEYS = 80

  const val CHANNEL_ID_NEW_PRODUCTS = "arshad_new_products"
  const val CHANNEL_NAME = "New Product Arrivals"
  const val CHANNEL_DESC = "Notifications for newly added and published luxury items at Arshad Collection"

  const val CHANNEL_ID_PRODUCT_UPDATES = "arshad_product_updates"
  const val CHANNEL_NAME_PRODUCT_UPDATES = "Product Updates & Restocks"

  const val CHANNEL_ID_ANNOUNCEMENTS = "arshad_announcements"
  const val CHANNEL_NAME_ANNOUNCEMENTS = "Store Announcements & Offers"

  const val CHANNEL_ID_ORDERS = "arshad_orders"
  const val CHANNEL_NAME_ORDERS = "Order & Shipping Updates"

  const val TOPIC_NEW_PRODUCTS = "new_products"
  const val TOPIC_PRODUCT_UPDATES = "product_updates"
  const val TOPIC_ANNOUNCEMENTS = "announcements"
  const val TOPIC_ALL_CUSTOMERS = "all_customers"

  val ALL_CUSTOMER_TOPICS = listOf(
    TOPIC_NEW_PRODUCTS,
    TOPIC_PRODUCT_UPDATES,
    TOPIC_ANNOUNCEMENTS,
    TOPIC_ALL_CUSTOMERS
  )

  private val imageHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(6, TimeUnit.SECONDS)
      .build()
  }

  /**
   * Generates or returns a persistent random installation UUID so both logged-in customers
   * and guest users have a stable device registration ID without exposing PII.
   */
  fun getOrCreateDeviceId(context: Context): String {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
    if (!existing.isNullOrBlank()) return existing
    val created = "ac_dev_${UUID.randomUUID().toString().replace("-", "")}"
    prefs.edit().putString(KEY_DEVICE_ID, created).apply()
    return created
  }

  fun cacheFcmToken(context: Context, token: String) {
    if (token.isBlank()) return
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_FCM_TOKEN, token.trim())
      .apply()
  }

  fun getCachedFcmToken(context: Context): String {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_FCM_TOKEN, "")
      .orEmpty()
      .trim()
  }

  fun isMarketingPreferenceEnabled(context: Context): Boolean {
    val authPrefs = context.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
    if (authPrefs.contains("marketing_notifications")) {
      return authPrefs.getBoolean("marketing_notifications", true)
    }
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean("marketing_notifications", true)
  }

  fun syncPreferenceFlag(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean("marketing_notifications", enabled)
      .apply()
    context.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean("marketing_notifications", enabled)
      .apply()
  }

  /**
   * Thread-safe duplicate check backed by SharedPreferences to prevent the same notification
   * from firing multiple times across FCM, Supabase Realtime, and intent launches.
   */
  @Synchronized
  fun hasDedupKeyProcessed(context: Context, dedupKey: String): Boolean {
    val clean = dedupKey.trim()
    if (clean.isBlank()) return false
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_PROCESSED_DEDUP_KEYS, "")
      .orEmpty()
    if (raw.isBlank()) return false
    return raw.split("\n").any { it == clean }
  }

  @Synchronized
  fun markDedupKeyProcessed(context: Context, dedupKey: String) {
    val clean = dedupKey.trim()
    if (clean.isBlank()) return
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_PROCESSED_DEDUP_KEYS, "")
      .orEmpty()
      .split("\n")
      .filter { it.isNotBlank() && it != clean }
      .toMutableList()
    existing.add(0, clean)
    val bounded = existing.take(MAX_STORED_DEDUP_KEYS).joinToString("\n")
    prefs.edit().putString(KEY_PROCESSED_DEDUP_KEYS, bounded).apply()
  }

  /**
   * Initializes the Android Notification Channels (required for Android 8.0+ / API 26+).
   */
  fun initNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

      if (notificationManager.getNotificationChannel(CHANNEL_ID_NEW_PRODUCTS) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID_NEW_PRODUCTS,
          CHANNEL_NAME,
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = CHANNEL_DESC
          enableLights(true)
          lightColor = Color.parseColor("#D4AF37")
          enableVibration(true)
          vibrationPattern = longArrayOf(0, 250, 150, 250)
          setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
      }

      if (notificationManager.getNotificationChannel(CHANNEL_ID_PRODUCT_UPDATES) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID_PRODUCT_UPDATES,
          CHANNEL_NAME_PRODUCT_UPDATES,
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = "Alerts when existing luxury products are updated, restocked, or price-dropped"
          enableLights(true)
          lightColor = Color.parseColor("#D4AF37")
          enableVibration(true)
          setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
      }

      if (notificationManager.getNotificationChannel(CHANNEL_ID_ANNOUNCEMENTS) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID_ANNOUNCEMENTS,
          CHANNEL_NAME_ANNOUNCEMENTS,
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = "Official promotional alerts, festive sale announcements, and store news"
          enableLights(true)
          lightColor = Color.parseColor("#D4AF37")
          enableVibration(true)
          setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
      }

      if (notificationManager.getNotificationChannel(CHANNEL_ID_ORDERS) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID_ORDERS,
          CHANNEL_NAME_ORDERS,
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = "Instant alerts for new customer orders, shipping updates, and delivery status"
          enableLights(true)
          lightColor = Color.parseColor("#D4AF37")
          enableVibration(true)
          setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
      }
    }
  }

  /**
   * Checks if user has enabled notifications in preferences and if app has permission.
   */
  fun areNotificationsEnabled(context: Context): Boolean {
    if (!isMarketingPreferenceEnabled(context)) {
      return false
    }

    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
      return false
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val hasPermission = ActivityCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
      if (!hasPermission) {
        return false
      }
    }

    return true
  }

  fun hasPostNotificationPermission(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
      return false
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ActivityCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  /**
   * Subscribes or unsubscribes the device across all customer FCM broadcast topics
   * and fetches the active FCM registration token safely when Firebase is configured.
   */
  fun updateFcmSubscription(
    context: Context,
    enabled: Boolean,
    onTokenReady: ((String) -> Unit)? = null
  ) {
    syncPreferenceFlag(context, enabled)
    try {
      val app = if (FirebaseApp.getApps(context).isEmpty()) {
        FirebaseApp.initializeApp(context)
      } else {
        FirebaseApp.getInstance()
      }
      if (app == null) {
        Log.d(TAG, "FirebaseApp not initialized yet (add app/google-services.json for FCM push).")
        val cached = getCachedFcmToken(context)
        if (cached.isNotBlank()) onTokenReady?.invoke(cached)
        return
      }

      val fcm = FirebaseMessaging.getInstance()
      ALL_CUSTOMER_TOPICS.forEach { topic ->
        val task = if (enabled) fcm.subscribeToTopic(topic) else fcm.unsubscribeFromTopic(topic)
        task.addOnCompleteListener { result ->
          if (result.isSuccessful) {
            Log.d(TAG, "FCM topic '$topic' ${if (enabled) "subscribed" else "unsubscribed"}")
          } else {
            Log.w(TAG, "FCM topic '$topic' update failed", result.exception)
          }
        }
      }

      fcm.token.addOnCompleteListener { tokenTask ->
        if (tokenTask.isSuccessful) {
          val token = tokenTask.result.orEmpty().trim()
          if (token.isNotBlank()) {
            cacheFcmToken(context, token)
            onTokenReady?.invoke(token)
          }
        } else {
          Log.w(TAG, "Unable to fetch FCM token yet: ${tokenTask.exception?.message}")
          val cached = getCachedFcmToken(context)
          if (cached.isNotBlank()) onTokenReady?.invoke(cached)
        }
      }
    } catch (e: Throwable) {
      Log.w(TAG, "FCM subscription update skipped gracefully: ${e.message}")
      val cached = getCachedFcmToken(context)
      if (cached.isNotBlank()) onTokenReady?.invoke(cached)
    }
  }

  /**
   * Creates an uncropped, aspect-ratio-preserved square large icon from `R.drawable.arshad_official_logo`.
   * Adds circular-safe padding (~70% inset) onto a luxury dark canvas (#111111) and clips out the
   * source image's outer white corners so OEM circular/squircle notification masks never crop or
   * distort the Arshad Collection logo or gold border.
   */
  fun createUncroppedNotificationLogo(context: Context, canvasSizePx: Int = 256): Bitmap? {
    return try {
      val source = BitmapFactory.decodeResource(context.resources, R.drawable.arshad_official_logo)
        ?: return null
      val formatted = formatNotificationLargeIcon(source, canvasSizePx)
      if (formatted !== source && !source.isRecycled) {
        source.recycle()
      }
      formatted
    } catch (e: Throwable) {
      Log.w(TAG, "Could not create uncropped notification logo: ${e.message}")
      null
    }
  }

  fun formatNotificationLargeIcon(source: Bitmap, canvasSizePx: Int = 256): Bitmap {
    val safeSize = canvasSizePx.coerceAtLeast(64)
    val output = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)

    // Seamless luxury obsidian dark background matching the crest interior
    canvas.drawColor(Color.rgb(17, 17, 17))

    val srcW = source.width.coerceAtLeast(1)
    val srcH = source.height.coerceAtLeast(1)

    // 70% fits strictly inside an inscribed circle (1 / sqrt(2) ≈ 0.707) with safe margin
    val maxDrawDim = safeSize * 0.70f
    val uniformScale = minOf(maxDrawDim / srcW.toFloat(), maxDrawDim / srcH.toFloat())
    val drawW = srcW * uniformScale
    val drawH = srcH * uniformScale

    val left = (safeSize - drawW) / 2f
    val top = (safeSize - drawH) / 2f
    val destRect = RectF(left, top, left + drawW, top + drawH)

    // Clip to the rounded-squircle silhouette of arshad_official_logo.png (~21.5% corner radius)
    // so white outer corners from the PNG asset are completely masked out.
    val cornerRadius = minOf(drawW, drawH) * 0.215f
    val clipPath = Path().apply {
      addRoundRect(destRect, cornerRadius, cornerRadius, Path.Direction.CW)
    }

    canvas.save()
    canvas.clipPath(clipPath)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val srcRect = Rect(0, 0, srcW, srcH)
    canvas.drawBitmap(source, srcRect, destRect, paint)
    canvas.restore()

    return output
  }

  /**
   * Downloads an optional remote notification banner image on a background thread with short timeout.
   */
  fun fetchRemoteImageBitmap(imageUrl: String?): Bitmap? {
    val cleanUrl = imageUrl?.trim().orEmpty()
    if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return null
    return try {
      val req = Request.Builder().url(cleanUrl).get().build()
      imageHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val bytes = resp.body?.bytes() ?: return null
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > 1024) {
          sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
      }
    } catch (e: Throwable) {
      Log.w(TAG, "Optional notification image download skipped: ${e.message}")
      null
    }
  }

  /**
   * Unified entry point for displaying any notification payload (foreground FCM, Realtime, or local trigger)
   * with deduplication, deep-link PendingIntent, uncropped official logo, and optional BigPicture banner.
   */
  fun showRemoteNotification(
    context: Context,
    title: String,
    message: String,
    type: String = "ANNOUNCEMENT",
    remoteId: String = "",
    dedupKey: String = "",
    actionLink: String = "",
    productId: Long = 0L,
    productSupabaseId: String = "",
    orderNumber: String = "",
    bannerBitmap: Bitmap? = null,
    force: Boolean = false
  ) {
    initNotificationChannel(context)

    val effectiveDedup = dedupKey.ifBlank { remoteId }
    if (effectiveDedup.isNotBlank() && hasDedupKeyProcessed(context, effectiveDedup)) {
      Log.d(TAG, "Skipping duplicate system notification for key='$effectiveDedup'")
      return
    }

    if (!force && !areNotificationsEnabled(context)) {
      Log.d(TAG, "Push notification silenced by user settings or missing permission.")
      return
    }

    val normalizedType = type.uppercase(Locale.ROOT)
    val channelId = when (normalizedType) {
      "NEW_PRODUCT" -> CHANNEL_ID_NEW_PRODUCTS
      "PRODUCT_UPDATE" -> CHANNEL_ID_PRODUCT_UPDATES
      "ORDER" -> CHANNEL_ID_ORDERS
      else -> CHANNEL_ID_ANNOUNCEMENTS
    }

    val navTarget = when {
      productId > 0L || productSupabaseId.isNotBlank() ||
        normalizedType == "NEW_PRODUCT" || normalizedType == "PRODUCT_UPDATE" -> "product_detail"
      orderNumber.isNotBlank() || normalizedType == "ORDER" -> "order_detail"
      actionLink.isNotBlank() -> "announcement_link"
      else -> "notifications"
    }

    val intent = Intent(context, MainActivity::class.java).apply {
      action = Intent.ACTION_VIEW
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
      putExtra("navigate_to", navTarget)
      putExtra("type", normalizedType)
      putExtra("title", title)
      putExtra("body", message)
      if (remoteId.isNotBlank()) putExtra("notification_id", remoteId)
      if (effectiveDedup.isNotBlank()) putExtra("dedup_key", effectiveDedup)
      if (actionLink.isNotBlank()) putExtra("action_link", actionLink)
      if (productId > 0L) putExtra("product_id", productId)
      if (productSupabaseId.isNotBlank()) putExtra("product_supabase_id", productSupabaseId)
      if (orderNumber.isNotBlank()) putExtra("order_number", orderNumber)
    }

    val stableNotifId = computeStableNotificationId(
      effectiveDedup = effectiveDedup,
      type = normalizedType,
      productId = productId,
      orderNumber = orderNumber,
      title = title,
      message = message
    )

    try {
      val pendingIntent = PendingIntent.getActivity(
        context,
        stableNotifId and 0xFFFF,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )

      val largeIconBitmap = createUncroppedNotificationLogo(context)
      val category = when (normalizedType) {
        "ORDER" -> NotificationCompat.CATEGORY_STATUS
        "NEW_PRODUCT", "PRODUCT_UPDATE", "PROMO" -> NotificationCompat.CATEGORY_PROMO
        else -> NotificationCompat.CATEGORY_MESSAGE
      }

      val builder = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_notification_arrival)
        .setColor(Color.parseColor("#D4AF37"))
        .setContentTitle(title)
        .setContentText(message)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(category)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setDefaults(NotificationCompat.DEFAULT_ALL)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)

      if (largeIconBitmap != null) {
        builder.setLargeIcon(largeIconBitmap)
      }

      if (bannerBitmap != null) {
        builder.setStyle(
          NotificationCompat.BigPictureStyle()
            .bigPicture(bannerBitmap)
            .bigLargeIcon(null as Bitmap?)
            .setBigContentTitle(title)
            .setSummaryText(message)
        )
      } else {
        builder.setStyle(
          NotificationCompat.BigTextStyle()
            .bigText("$title\n\n$message\n\nArshad Collection • Style • Quality • Trust")
        )
      }

      if (hasPostNotificationPermission(context)) {
        NotificationManagerCompat.from(context).notify(stableNotifId, builder.build())
        if (effectiveDedup.isNotBlank()) {
          markDedupKeyProcessed(context, effectiveDedup)
        }
        Log.d(TAG, "Posted notification id=$stableNotifId type=$normalizedType title='$title'")
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to display notification", e)
    }
  }

  private fun computeStableNotificationId(
    effectiveDedup: String,
    type: String,
    productId: Long,
    orderNumber: String,
    title: String,
    message: String
  ): Int {
    val key = when {
      effectiveDedup.isNotBlank() -> effectiveDedup
      productId > 0L -> "$type:$productId"
      orderNumber.isNotBlank() -> "$type:$orderNumber"
      else -> "$type:$title:$message"
    }
    val hash = key.hashCode() and 0x7FFFFFFF
    return if (hash == 0) 1001 else hash
  }

  /**
   * Posts a real Android system push notification for a newly added or published product.
   */
  fun showNewProductNotification(
    context: Context,
    product: Product,
    force: Boolean = false,
    dedupKey: String = ""
  ) {
    val priceText = if (product.price > 0) "Rs. ${product.price.toLong()}" else "Exclusive Price"
    val title = "✨ New Arrival: ${product.name}"
    val summary = when {
      product.shortDescription.isNotBlank() -> "$priceText — ${product.shortDescription}"
      else -> "Now available at Arshad Collection for $priceText! Tap to explore."
    }
    showRemoteNotification(
      context = context,
      title = title,
      message = summary,
      type = "NEW_PRODUCT",
      dedupKey = dedupKey.ifBlank { "new_product_${product.supabaseId.ifBlank { product.id.toString() }}" },
      productId = product.id,
      productSupabaseId = product.supabaseId,
      force = force
    )
  }

  /**
   * Posts a push notification when an existing product is updated (restocked, price drop, design changes).
   */
  fun showProductUpdateNotification(
    context: Context,
    product: Product,
    updateDetails: String = "",
    force: Boolean = false,
    dedupKey: String = ""
  ) {
    val title = "🔄 Product Update: ${product.name}"
    val summary = updateDetails.ifBlank {
      "Updated details & stock now available at Arshad Collection. Rs. ${product.price.toLong()}"
    }
    showRemoteNotification(
      context = context,
      title = title,
      message = summary,
      type = "PRODUCT_UPDATE",
      dedupKey = dedupKey,
      productId = product.id,
      productSupabaseId = product.supabaseId,
      force = force
    )
  }

  /**
   * Posts an official admin announcement / promotional notification to all customers.
   */
  fun showAnnouncementNotification(
    context: Context,
    title: String,
    message: String,
    actionLink: String = "",
    force: Boolean = false,
    dedupKey: String = ""
  ) {
    showRemoteNotification(
      context = context,
      title = title,
      message = message,
      type = "ANNOUNCEMENT",
      dedupKey = dedupKey,
      actionLink = actionLink,
      force = force
    )
  }

  /**
   * Posts an order alert notification (for admin when new order arrives, or customer when status updates).
   */
  fun showOrderAlertNotification(
    context: Context,
    title: String,
    message: String,
    orderNumber: String,
    force: Boolean = false,
    dedupKey: String = ""
  ) {
    showRemoteNotification(
      context = context,
      title = title,
      message = message,
      type = "ORDER",
      dedupKey = dedupKey.ifBlank { "order_$orderNumber" },
      orderNumber = orderNumber,
      force = force
    )
  }
}
