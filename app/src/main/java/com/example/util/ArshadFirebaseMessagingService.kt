package com.example.util

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.local.ArshadDatabase
import com.example.data.local.NotificationEntity
import com.example.data.supabase.DeviceTokenRegistration
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

class ArshadFirebaseMessagingService : FirebaseMessagingService() {

  companion object {
    private const val TAG = "ArshadFCMService"
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    Log.d(TAG, "New FCM Registration Token received (len=${token.length})")
    PushNotificationManager.cacheFcmToken(applicationContext, token)

    val notificationsEnabled = PushNotificationManager.isMarketingPreferenceEnabled(applicationContext)
    PushNotificationManager.updateFcmSubscription(applicationContext, notificationsEnabled)

    serviceScope.launch {
      try {
        val supabaseConfig = SupabaseConfig(applicationContext)
        if (!supabaseConfig.isConfigured()) return@launch

        val authPrefs = applicationContext.getSharedPreferences("arshad_auth_prefs", Context.MODE_PRIVATE)
        val activeUid = authPrefs.getString("active_user_uid", null).orEmpty()
        val database = ArshadDatabase.getDatabase(applicationContext)
        val user = if (activeUid.isNotBlank()) database.userDao().getUserByUid(activeUid) else null

        val registration = DeviceTokenRegistration(
          deviceId = PushNotificationManager.getOrCreateDeviceId(applicationContext),
          fcmToken = token,
          userUid = user?.uid ?: "guest_user",
          isGuest = user == null,
          role = user?.role?.lowercase(Locale.ROOT) ?: "guest",
          notificationsEnabled = notificationsEnabled && PushNotificationManager.hasPostNotificationPermission(applicationContext),
          platform = "android",
          appVersion = BuildConfig.VERSION_NAME
        )

        SupabaseClient(supabaseConfig).upsertDeviceToken(registration)
      } catch (e: Throwable) {
        Log.w(TAG, "Background token sync failed gracefully: ${e.message}")
      }
    }
  }

  override fun onMessageReceived(remoteMessage: RemoteMessage) {
    super.onMessageReceived(remoteMessage)
    Log.d(TAG, "FCM message received from=${remoteMessage.from}")

    val data = remoteMessage.data
    val notification = remoteMessage.notification

    val remoteId = (data["notification_id"] ?: data["remote_id"] ?: data["id"] ?: "").trim()
    val senderDeviceId = (data["sender_device_id"] ?: "").trim()
    val localDeviceId = PushNotificationManager.getOrCreateDeviceId(applicationContext)

    val type = (data["type"] ?: "ANNOUNCEMENT").trim().uppercase(Locale.ROOT)
    val title = (notification?.title ?: data["title"] ?: data["product_name"] ?: "Arshad Collection").trim()
    val body = (notification?.body ?: data["body"] ?: data["message"] ?: "").trim()

    if (title.isBlank() || body.isBlank()) {
      Log.d(TAG, "Ignoring empty FCM payload")
      return
    }

    val actionLink = (data["action_link"] ?: "").trim()
    val imageUrl = (data["image_url"] ?: notification?.imageUrl?.toString() ?: "").trim()
    val productId = data["product_id"]?.toLongOrNull() ?: 0L
    val productSupabaseId = (data["product_supabase_id"] ?: "").trim()
    val orderNumber = (data["order_number"] ?: "").trim()
    val dedupKey = (data["dedup_key"] ?: "").ifBlank {
      when {
        remoteId.isNotBlank() -> "notif_$remoteId"
        productId > 0L -> "$type:$productId:${title.hashCode()}"
        orderNumber.isNotBlank() -> "$type:$orderNumber:${title.hashCode()}"
        else -> "$type:${title.hashCode()}:${body.hashCode()}"
      }
    }.trim()

    // Prevent duplicate echo back onto the Admin device that sent this broadcast
    if (senderDeviceId.isNotBlank() && senderDeviceId == localDeviceId) {
      Log.d(TAG, "Skipping self-originated FCM broadcast echo (dedup=$dedupKey)")
      PushNotificationManager.markDedupKeyProcessed(applicationContext, dedupKey)
      return
    }

    if (PushNotificationManager.hasDedupKeyProcessed(applicationContext, dedupKey)) {
      Log.d(TAG, "Skipping already-processed FCM notification (dedup=$dedupKey)")
      return
    }

    serviceScope.launch {
      try {
        val database = ArshadDatabase.getDatabase(applicationContext)
        val dao = database.notificationDao()

        val alreadyByKey = dao.countByRemoteOrDedupKey(remoteId, dedupKey) > 0
        val recentDup = dao.countRecentDuplicates(title, body, System.currentTimeMillis() - 60_000L) > 0

        if (!alreadyByKey && !recentDup) {
          dao.insertNotification(
            NotificationEntity(
              remoteId = remoteId,
              dedupKey = dedupKey,
              title = title,
              message = body,
              type = type,
              imageUrl = imageUrl,
              actionLink = actionLink,
              deliveryStatus = "DELIVERED",
              timestamp = System.currentTimeMillis(),
              isRead = false
            )
          )
        } else {
          Log.d(TAG, "Duplicate Room notification prevented for '$title' (dedup=$dedupKey)")
          PushNotificationManager.markDedupKeyProcessed(applicationContext, dedupKey)
          return@launch
        }

        val bannerBitmap = if (imageUrl.isNotBlank()) {
          PushNotificationManager.fetchRemoteImageBitmap(imageUrl)
        } else {
          null
        }

        PushNotificationManager.showRemoteNotification(
          context = applicationContext,
          title = title,
          message = body,
          type = type,
          remoteId = remoteId,
          dedupKey = dedupKey,
          actionLink = actionLink,
          productId = productId,
          productSupabaseId = productSupabaseId,
          orderNumber = orderNumber,
          bannerBitmap = bannerBitmap,
          force = false
        )
      } catch (e: Throwable) {
        Log.e(TAG, "Failed handling FCM notification message", e)
      }
    }
  }
}
