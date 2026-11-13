package com.example.util

import android.util.Log
import com.example.data.local.ArshadDatabase
import com.example.data.local.NotificationEntity
import com.example.data.model.Product
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ArshadFirebaseMessagingService : FirebaseMessagingService() {

  companion object {
    private const val TAG = "ArshadFCMService"
  }

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    Log.d(TAG, "New FCM Registration Token received: $token")
    if (PushNotificationManager.areNotificationsEnabled(this)) {
      PushNotificationManager.updateFcmSubscription(this, true)
    }
  }

  override fun onMessageReceived(remoteMessage: RemoteMessage) {
    super.onMessageReceived(remoteMessage)
    Log.d(TAG, "FCM message received from: ${remoteMessage.from}")

    // Only display notifications if user has marketing / product notifications enabled
    if (!PushNotificationManager.areNotificationsEnabled(this)) {
      Log.d(TAG, "FCM message received but user has disabled notifications in settings.")
      return
    }

    val data = remoteMessage.data
    val notification = remoteMessage.notification

    val title = notification?.title ?: data["title"] ?: "✨ New Luxury Arrival"
    val body = notification?.body ?: data["body"] ?: "A new product has been published at Arshad Collection."

    val productId = data["product_id"]?.toLongOrNull() ?: System.currentTimeMillis()
    val productName = data["product_name"] ?: title.replace("✨ New Arrival:", "").trim()
    val productPrice = data["product_price"]?.toDoubleOrNull() ?: 0.0
    val productCategory = data["product_category"] ?: "general"
    val productDescription = data["product_description"] ?: body

    val product = Product(
      id = productId,
      name = productName,
      slug = productName.lowercase().replace(Regex("[^a-zA-Z0-9]+"), "-"),
      description = productDescription,
      shortDescription = body,
      categoryId = productCategory,
      sku = "AC-$productId",
      price = productPrice,
      isActive = true
    )

    // Trigger rich system push notification
    PushNotificationManager.showNewProductNotification(this, product, force = false)

    // Also persist in local Room notifications table
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val database = ArshadDatabase.getDatabase(applicationContext)
        database.notificationDao().insertNotification(
          NotificationEntity(
            title = title,
            message = body,
            type = "NEW_PRODUCT",
            timestamp = System.currentTimeMillis(),
            isRead = false
          )
        )
      } catch (e: Throwable) {
        Log.e(TAG, "Failed to persist FCM notification to Room database", e)
      }
    }
  }
}
