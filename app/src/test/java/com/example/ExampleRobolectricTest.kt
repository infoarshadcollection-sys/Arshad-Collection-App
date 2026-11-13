package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Arshad Collection", appName)
  }

  @Test
  fun `notification channel is created on context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.util.PushNotificationManager.initNotificationChannel(context)
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val channel = manager.getNotificationChannel(com.example.util.PushNotificationManager.CHANNEL_ID_NEW_PRODUCTS)
    org.junit.Assert.assertNotNull("Notification channel must be created", channel)
    assertEquals("New Product Arrivals", channel.name)
  }
}
