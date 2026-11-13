package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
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

object PushNotificationManager {

  private const val TAG = "PushNotificationManager"
  const val CHANNEL_ID_NEW_PRODUCTS = "arshad_new_products"
  const val CHANNEL_NAME = "New Product Arrivals"
  const val CHANNEL_DESC = "Notifications for newly added and published luxury items at Arshad Collection"
  const val TOPIC_NEW_PRODUCTS = "new_products"

  const val CHANNEL_ID_PRODUCT_UPDATES = "arshad_product_updates"
  const val CHANNEL_NAME_PRODUCT_UPDATES = "Product Updates & Restocks"

  const val CHANNEL_ID_ANNOUNCEMENTS = "arshad_announcements"
  const val CHANNEL_NAME_ANNOUNCEMENTS = "Store Announcements & Offers"
  const val TOPIC_ANNOUNCEMENTS = "announcements"

  const val CHANNEL_ID_ORDERS = "arshad_orders"
  const val CHANNEL_NAME_ORDERS = "Order & Shipping Updates"

  /**
   * Initializes the Android Notification Channels (required for Android 8.0+ / API 26+).
   */
  fun initNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

      // 1. New Arrivals Channel
      if (notificationManager.getNotificationChannel(CHANNEL_ID_NEW_PRODUCTS) == null) {
        val channel = NotificationChannel(
          CHANNEL_ID_NEW_PRODUCTS,
          CHANNEL_NAME,
          NotificationManager.IMPORTANCE_HIGH
        ).apply {
          description = CHANNEL_DESC
          enableLights(true)
          lightColor = Color.parseColor("#D4AF37") // Luxury Gold
          enableVibration(true)
          vibrationPattern = longArrayOf(0, 250, 150, 250)
          setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
      }

      // 2. Product Updates Channel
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

      // 3. Announcements Channel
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

      // 4. Order & Admin Order Updates Channel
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
    val prefs = context.getSharedPreferences("arshad_collection_prefs", Context.MODE_PRIVATE)
    val userPreferenceEnabled = prefs.getBoolean("marketing_notifications", true)
    if (!userPreferenceEnabled) {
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

  /**
   * Subscribes or unsubscribes the device to/from Firebase Cloud Messaging "new_products" topic
   * according to user preference.
   */
  fun updateFcmSubscription(context: Context, enabled: Boolean) {
    try {
      if (FirebaseApp.getApps(context).isEmpty()) {
        FirebaseApp.initializeApp(context)
      }
      val fcm = FirebaseMessaging.getInstance()
      if (enabled) {
        fcm.subscribeToTopic(TOPIC_NEW_PRODUCTS)
          .addOnCompleteListener { task ->
            if (task.isSuccessful) {
              Log.d(TAG, "Successfully subscribed to FCM topic '$TOPIC_NEW_PRODUCTS'")
            } else {
              Log.w(TAG, "Failed to subscribe to FCM topic '$TOPIC_NEW_PRODUCTS'", task.exception)
            }
          }
      } else {
        fcm.unsubscribeFromTopic(TOPIC_NEW_PRODUCTS)
          .addOnCompleteListener { task ->
            if (task.isSuccessful) {
              Log.d(TAG, "Successfully unsubscribed from FCM topic '$TOPIC_NEW_PRODUCTS'")
            }
          }
      }
    } catch (e: Throwable) {
      Log.w(TAG, "FCM subscription update failed gracefully: ${e.message}")
    }
  }

  /**
   * Posts a real Android system push notification for a newly added or published product.
   */
  fun showNewProductNotification(
    context: Context,
    product: Product,
    force: Boolean = false
  ) {
    initNotificationChannel(context)

    if (!force && !areNotificationsEnabled(context)) {
      Log.d(TAG, "Push notification skipped: User has disabled notifications.")
      return
    }

    try {
      // Pending intent to open product details directly in MainActivity
      val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("navigate_to", "product_detail")
        putExtra("product_id", product.id)
        putExtra("product_supabase_id", product.supabaseId)
      }

      val pendingIntent = PendingIntent.getActivity(
        context,
        (product.id and 0xFFFF).toInt(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
      )

      val priceText = if (product.price > 0) "Rs. ${product.price.toLong()}" else "Exclusive Price"
      val title = "✨ New Arrival: ${product.name}"
      val summary = "Now available at Arshad Collection for $priceText! Tap to explore."

      val fullDescription = when {
        product.shortDescription.isNotBlank() -> product.shortDescription
        product.description.isNotBlank() -> product.description.take(160)
        else -> "Exclusive luxury design crafted with superior elegance and authentic Pakistani heritage."
      }

      val bigText = "$title\n\n$summary\n\n$fullDescription\n\nStyle • Quality • Trust"

      // Large Icon from app logo
      val largeIconBitmap = try {
        BitmapFactory.decodeResource(context.resources, R.drawable.arshad_official_logo)
      } catch (e: Throwable) {
        null
      }

      val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID_NEW_PRODUCTS)
        .setSmallIcon(R.drawable.ic_notification_arrival)
        .setColor(Color.parseColor("#D4AF37")) // Gold
        .setContentTitle(title)
        .setContentText(summary)
        .setStyle(
          NotificationCompat.BigTextStyle()
            .bigText(bigText)
            .setSummaryText("New Arrival Alert")
        )
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_PROMO)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setDefaults(NotificationCompat.DEFAULT_ALL)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)

      if (largeIconBitmap != null) {
        notificationBuilder.setLargeIcon(largeIconBitmap)
      }

      val notificationId = (product.id.toInt() and 0x7FFFFFFF) + 2000

      if (ActivityCompat.checkSelfPermission(
          context,
          Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
      ) {
        NotificationManagerCompat.from(context).notify(notificationId, notificationBuilder.build())
        Log.d(TAG, "Real push notification posted for product '${product.name}' (id=${product.id})")
      } else {
        Log.w(TAG, "POST_NOTIFICATIONS permission not granted; notification silenced.")
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to display new product notification", e)
    }
  }

  /**
   * Posts a push notification when an existing product is updated (restocked, price drop, design changes).
   */
  fun showProductUpdateNotification(
    context: Context,
    product: Product,
    updateDetails: String = "",
    force: Boolean = false
  ) {
    initNotificationChannel(context)
    if (!force && !areNotificationsEnabled(context)) return

    try {
      val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("navigate_to", "product_detail")
        putExtra("product_id", product.id)
        putExtra("product_supabase_id", product.supabaseId)
      }

      val pendingIntent = PendingIntent.getActivity(
        context,
        (product.id and 0xFFFF).toInt() + 100,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
      )

      val title = "🔄 Product Update: ${product.name}"
      val summary = updateDetails.ifBlank { "Updated details & stock now available at Arshad Collection. Rs. ${product.price.toLong()}" }

      val largeIconBitmap = try {
        BitmapFactory.decodeResource(context.resources, R.drawable.arshad_official_logo)
      } catch (_: Throwable) { null }

      val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID_PRODUCT_UPDATES)
        .setSmallIcon(R.drawable.ic_notification_arrival)
        .setColor(Color.parseColor("#D4AF37"))
        .setContentTitle(title)
        .setContentText(summary)
        .setStyle(NotificationCompat.BigTextStyle().bigText("$title\n\n$summary\n\nStyle • Quality • Trust"))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_PROMO)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)

      if (largeIconBitmap != null) notificationBuilder.setLargeIcon(largeIconBitmap)

      val notificationId = (product.id.toInt() and 0x7FFFFFFF) + 4000
      if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        NotificationManagerCompat.from(context).notify(notificationId, notificationBuilder.build())
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to display product update notification", e)
    }
  }

  /**
   * Posts an official admin announcement / promotional notification to all customers.
   */
  fun showAnnouncementNotification(
    context: Context,
    title: String,
    message: String,
    actionLink: String = "",
    force: Boolean = false
  ) {
    initNotificationChannel(context)
    if (!force && !areNotificationsEnabled(context)) return

    try {
      val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        if (actionLink.isNotBlank()) {
          putExtra("navigate_to", "announcement_link")
          putExtra("action_link", actionLink)
        }
      }

      val pendingIntent = PendingIntent.getActivity(
        context,
        (System.currentTimeMillis() and 0xFFFF).toInt(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
      )

      val largeIconBitmap = try {
        BitmapFactory.decodeResource(context.resources, R.drawable.arshad_official_logo)
      } catch (_: Throwable) { null }

      val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID_ANNOUNCEMENTS)
        .setSmallIcon(R.drawable.ic_notification_arrival)
        .setColor(Color.parseColor("#D4AF37"))
        .setContentTitle(title)
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText("$title\n\n$message\n\nArshad Collection™"))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)

      if (largeIconBitmap != null) notificationBuilder.setLargeIcon(largeIconBitmap)

      val notificationId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
      if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        NotificationManagerCompat.from(context).notify(notificationId, notificationBuilder.build())
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to display announcement notification", e)
    }
  }

  /**
   * Posts an order alert notification (for admin when new order arrives, or customer when status updates).
   */
  fun showOrderAlertNotification(
    context: Context,
    title: String,
    message: String,
    orderNumber: String,
    force: Boolean = false
  ) {
    initNotificationChannel(context)
    if (!force && !areNotificationsEnabled(context)) return

    try {
      val intent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("navigate_to", "order_detail")
        putExtra("order_number", orderNumber)
      }

      val pendingIntent = PendingIntent.getActivity(
        context,
        (orderNumber.hashCode() and 0xFFFF),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
      )

      val largeIconBitmap = try {
        BitmapFactory.decodeResource(context.resources, R.drawable.arshad_official_logo)
      } catch (_: Throwable) { null }

      val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID_ORDERS)
        .setSmallIcon(R.drawable.ic_notification_arrival)
        .setColor(Color.parseColor("#D4AF37"))
        .setContentTitle(title)
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText("$title\n\n$message"))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)

      if (largeIconBitmap != null) notificationBuilder.setLargeIcon(largeIconBitmap)

      val notificationId = (orderNumber.hashCode() and 0x7FFFFFFF)
      if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        NotificationManagerCompat.from(context).notify(notificationId, notificationBuilder.build())
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to display order notification", e)
    }
  }
}
