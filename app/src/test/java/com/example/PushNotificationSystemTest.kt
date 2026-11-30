package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.util.PushNotificationManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushNotificationSystemTest {

  private lateinit var context: Context
  private lateinit var database: ArshadDatabase
  private lateinit var repository: ArshadRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    context.getSharedPreferences("arshad_collection_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    context.getSharedPreferences("arshad_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()

    database = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = ArshadRepository(database, context)
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun notificationLogo_isUncroppedSquareWithDarkSafePaddingAndZeroWhiteCorners() {
    val largeIcon = PushNotificationManager.createUncroppedNotificationLogo(context, canvasSizePx = 256)
    assertNotNull("Expected uncropped official logo bitmap", largeIcon)
    val bmp = largeIcon!!
    assertEquals(256, bmp.width)
    assertEquals(256, bmp.height)

    // Verify all 4 outer corners are luxury obsidian dark (not white artifacts)
    val expectedBg = Color.rgb(17, 17, 17)
    assertEquals(expectedBg, bmp.getPixel(0, 0))
    assertEquals(expectedBg, bmp.getPixel(255, 0))
    assertEquals(expectedBg, bmp.getPixel(0, 255))
    assertEquals(expectedBg, bmp.getPixel(255, 255))

    // Verify safe padding strip (outer 12%) remains uniform obsidian dark so circular OEM masks won't crop the crest
    assertEquals(expectedBg, bmp.getPixel(10, 128))
    assertEquals(expectedBg, bmp.getPixel(245, 128))
  }

  @Test
  fun formatNotificationLargeIcon_preservesAspectRatioOfNonSquareSource() {
    val wideSource = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(212, 175, 55))
    }
    val formatted = PushNotificationManager.formatNotificationLargeIcon(wideSource, canvasSizePx = 256)
    assertEquals(256, formatted.width)
    assertEquals(256, formatted.height)

    // Horizontal edges of 70% box (~179px wide => x=39..217) stay centered while top/bottom reflect 2:1 height (~90px => y=83..173)
    val centerPixel = formatted.getPixel(128, 128)
    assertEquals(Color.rgb(212, 175, 55), centerPixel)
    val aboveVerticalBounds = formatted.getPixel(128, 50)
    assertEquals(Color.rgb(17, 17, 17), aboveVerticalBounds)
  }

  @Test
  fun dedupKeyTracker_preventsDuplicateDispatches() {
    val dedupKey = "notif_eid_sale_2026"
    assertFalse(PushNotificationManager.hasDedupKeyProcessed(context, dedupKey))
    PushNotificationManager.markDedupKeyProcessed(context, dedupKey)
    assertTrue(PushNotificationManager.hasDedupKeyProcessed(context, dedupKey))
  }

  @Test
  fun deviceId_persistsAcrossCallsForGuestAndCustomer() {
    val id1 = PushNotificationManager.getOrCreateDeviceId(context)
    val id2 = PushNotificationManager.getOrCreateDeviceId(context)
    assertTrue(id1.startsWith("ac_dev_"))
    assertEquals(id1, id2)
  }

  @Test
  fun repository_rejectsNonAdminBroadcastsAndPreventsDuplicatesForAdmin() = runBlocking {
    val guestUser: User? = null
    val customerUser = User(id = 2, uid = "cust_1", email = "c@example.com", username = "cust", role = "customer")
    val adminUser = User(id = 1, uid = "admin_1", email = "info@arshadcollection.store", username = "arshad_admin", role = "admin")

    val guestResult = repository.publishAdminNotification(
      title = "Flash Sale",
      message = "20% Off Everything",
      actingUser = guestUser
    )
    assertTrue(guestResult.isFailure)
    assertTrue(guestResult.exceptionOrNull() is SecurityException)

    val customerResult = repository.publishAdminNotification(
      title = "Flash Sale",
      message = "20% Off Everything",
      actingUser = customerUser
    )
    assertTrue(customerResult.isFailure)
    assertTrue(customerResult.exceptionOrNull() is SecurityException)

    val adminResult = repository.publishAdminNotification(
      title = "Eid Collection Live",
      message = "Explore new luxury kurtas with nationwide delivery.",
      type = "ANNOUNCEMENT",
      actingUser = adminUser
    )
    assertTrue(adminResult.isSuccess)
    val dispatch = adminResult.getOrThrow()

    // Admin's own device dedup key is marked processed so Realtime/FCM echoes do not duplicate
    assertTrue(PushNotificationManager.hasDedupKeyProcessed(context, dispatch.dedupKey))

    // Second identical insert by remoteId/dedupKey is rejected by Room deduplication
    val dupInsert = repository.insertNotification(
      title = "Eid Collection Live",
      message = "Explore new luxury kurtas with nationwide delivery.",
      type = "ANNOUNCEMENT",
      remoteId = dispatch.remoteId,
      dedupKey = dispatch.dedupKey
    )
    assertFalse(dupInsert)

    val allNotifs = repository.allNotifications.first()
    assertEquals(1, allNotifs.size)
    assertEquals(dispatch.remoteId, allNotifs.first().remoteId)
  }

  @Test
  fun supabaseClient_parsesRemoteNotificationPayloadCorrectly() {
    val client = SupabaseClient(SupabaseConfig(context))
    val json = JSONObject().apply {
      put("id", "uuid-12345")
      put("dedup_key", "notif_uuid-12345")
      put("title", "Winter Velvet Collection")
      put("message", "Up to 25% off festive wear!")
      put("type", "promo")
      put("action_link", "https://www.arshadcollection.store/winter")
      put("product_id", 42L)
      put("sender_device_id", "ac_dev_admin_999")
    }

    val parsed = client.parseNotificationFromJson(json)
    assertNotNull(parsed)
    assertEquals("uuid-12345", parsed!!.id)
    assertEquals("notif_uuid-12345", parsed.dedupKey)
    assertEquals("PROMO", parsed.type)
    assertEquals(42L, parsed.productId)
    assertEquals("https://www.arshadcollection.store/winter", parsed.actionLink)
    assertEquals("ac_dev_admin_999", parsed.senderDeviceId)
  }

  @Test
  fun manifest_containsFcmNotificationDefaultsAndChannelsInitializeCleanly() {
    val appInfo = context.packageManager.getApplicationInfo(
      context.packageName,
      PackageManager.GET_META_DATA
    )
    val meta = appInfo.metaData
    assertNotNull(meta)
    assertEquals(
      R.drawable.ic_notification_arrival,
      meta.getInt("com.google.firebase.messaging.default_notification_icon")
    )
    assertEquals(
      "arshad_announcements",
      meta.getString("com.google.firebase.messaging.default_notification_channel_id")
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      PushNotificationManager.initNotificationChannel(context)
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      assertNotNull(nm.getNotificationChannel(PushNotificationManager.CHANNEL_ID_NEW_PRODUCTS))
      assertNotNull(nm.getNotificationChannel(PushNotificationManager.CHANNEL_ID_PRODUCT_UPDATES))
      assertNotNull(nm.getNotificationChannel(PushNotificationManager.CHANNEL_ID_ANNOUNCEMENTS))
      assertNotNull(nm.getNotificationChannel(PushNotificationManager.CHANNEL_ID_ORDERS))
    }
  }
}
