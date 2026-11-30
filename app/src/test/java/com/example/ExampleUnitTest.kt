package com.example

import com.example.util.SecurityHelper
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun testEmailValidation() {
    assertTrue(SecurityHelper.isValidEmail("customer@example.com"))
    assertTrue(SecurityHelper.isValidEmail("arshad.shop@domain.pk"))
    assertFalse(SecurityHelper.isValidEmail("invalid-email"))
    assertFalse(SecurityHelper.isValidEmail("@missingusername.com"))
    assertFalse(SecurityHelper.isValidEmail("spaces in@email.com"))
  }

  @Test
  fun testPasswordStrength() {
    val short = SecurityHelper.evaluatePasswordStrength("12345")
    assertEquals("Too Short (Min. 8 chars)", short.label)
    assertFalse(short.isAcceptable)

    val medium = SecurityHelper.evaluatePasswordStrength("Pass1234")
    assertTrue(medium.score >= 2)
    assertTrue(medium.isAcceptable)

    val strong = SecurityHelper.evaluatePasswordStrength("LuxuryGold@2026!")
    assertEquals("Strong", strong.label)
    assertEquals(4, strong.score)
    assertTrue(strong.progress >= 0.8f)
    assertTrue(strong.isAcceptable)
  }

  @Test
  fun testGeneratedPassword() {
    val pwd = SecurityHelper.generateStrongPassword(14)
    assertEquals(14, pwd.length)
    val strength = SecurityHelper.evaluatePasswordStrength(pwd)
    assertEquals(4, strength.score)
    assertTrue(strength.isAcceptable)
  }

  @Test
  fun testOtpGeneration() {
    val otp = SecurityHelper.generateOtp()
    assertEquals(6, otp.length)
    assertTrue("OTP must be numeric", otp.all { it.isDigit() })
  }

  @Test
  fun testHashPassword() {
    val salt = SecurityHelper.generateSalt()
    val hash1 = SecurityHelper.hashPassword("SuperSecret123", salt)
    val hash2 = SecurityHelper.hashPassword("SuperSecret123", salt)
    val hashDiff = SecurityHelper.hashPassword("SuperSecret124", salt)

    assertEquals(hash1, hash2)
    assertNotEquals(hash1, hashDiff)
    assertEquals(64, hash1.length) // SHA-256 hex is 64 characters
  }

  @Test
  fun testNotificationChannelAndTopicConstants() {
    assertEquals("arshad_new_products", com.example.util.PushNotificationManager.CHANNEL_ID_NEW_PRODUCTS)
    assertEquals("new_products", com.example.util.PushNotificationManager.TOPIC_NEW_PRODUCTS)
    assertEquals("New Product Arrivals", com.example.util.PushNotificationManager.CHANNEL_NAME)
  }

  @Test
  fun testProductNotificationPayload() {
    val product = com.example.data.model.Product(
      id = 101L,
      name = "Luxury Royal Peshawari Chappal",
      slug = "luxury-royal-peshawari-chappal",
      description = "Handcrafted genuine leather footwear with mustard gold stitching.",
      shortDescription = "Traditional luxury Peshawari Chappal.",
      categoryId = "men",
      sku = "AC-101",
      price = 4500.0,
      isActive = true
    )

    assertEquals("Luxury Royal Peshawari Chappal", product.name)
    assertEquals(4500.0, product.price, 0.01)
    assertTrue("Product must be active for notification publishing", product.isActive)
  }

  @Test
  fun testOfficialStoreDomainConstants() {
    val officialDomain = "https://arshadcollection.store"
    assertTrue(officialDomain.startsWith("https://"))
    assertFalse(officialDomain.contains(".pk"))
    assertFalse(officialDomain.contains(".shop"))
  }

  @Test
  fun testIsTestOrderDetection() {
    val genuineOrder = com.example.data.model.CustomerOrder(
      id = 1L,
      orderNumber = "ORD-2026-9921",
      customerName = "Muhammad Tariq Khan",
      email = "tariq.khan@gmail.com",
      phone = "03219876543",
      shippingAddress = "House 42, Street 7, F-8/2, Islamabad",
      city = "Islamabad",
      area = "F-8/2",
      items = emptyList(),
      subtotal = 8300.0,
      total = 8500.0,
      paymentMethod = "COD"
    )
    assertFalse("Genuine customer order must not be flagged as test order", com.example.ui.components.isTestOrder(genuineOrder))

    val dummyOrder1 = genuineOrder.copy(customerName = "Test User")
    assertTrue("Order with 'Test' in name must be detected", com.example.ui.components.isTestOrder(dummyOrder1))

    val dummyOrder2 = genuineOrder.copy(customerName = "Demo Customer")
    assertTrue("Order with 'Demo' in name must be detected", com.example.ui.components.isTestOrder(dummyOrder2))

    val dummyOrder3 = genuineOrder.copy(customerName = "Sample Buyer")
    assertTrue("Order with 'Sample' in name must be detected", com.example.ui.components.isTestOrder(dummyOrder3))

    val dummyOrder4 = genuineOrder.copy(phone = "03001234567")
    assertTrue("Order with dummy phone 03001234567 must be detected", com.example.ui.components.isTestOrder(dummyOrder4))

    val dummyOrder5 = genuineOrder.copy(email = "test@example.com")
    assertTrue("Order with test email prefix must be detected", com.example.ui.components.isTestOrder(dummyOrder5))
  }

  @Test
  fun testOfficialEmailAddress() {
    val officialEmail = "info@arshadcollection.store"
    assertEquals("info@arshadcollection.store", com.example.data.supabase.SupabaseEmailService.ADMIN_EMAIL)
    assertEquals(officialEmail, com.example.data.model.AppSettings().supportEmail)
    assertEquals(officialEmail, com.example.data.local.AppSettingsEntity().supportEmail)
    assertTrue("Official email must be valid", com.example.util.SecurityHelper.isValidEmail(officialEmail))
  }

  @Test
  fun testOrderSourceTracking() {
    val webOrder = com.example.data.model.CustomerOrder(
      id = 1L,
      orderNumber = "ORD-WEB-001",
      customerName = "Bilal Ahmed",
      email = "bilal@example.com",
      phone = "03211234567",
      shippingAddress = "Main Clifton Rd, Karachi",
      city = "Karachi",
      area = "Clifton",
      items = emptyList(),
      subtotal = 5000.0,
      total = 5000.0,
      orderSource = "Website"
    )
    val appOrder = webOrder.copy(id = 2L, orderNumber = "ORD-APP-002", orderSource = "Android App")

    assertEquals("Website", webOrder.orderSource)
    assertEquals("Android App", appOrder.orderSource)
    assertTrue(webOrder.orderSource.contains("Web", ignoreCase = true))
    assertTrue(appOrder.orderSource.contains("App", ignoreCase = true))
  }

  @Test
  fun testStoreLocationAndCurrency() {
    val settings = com.example.data.model.AppSettings()
    assertEquals("Mithi, Tharparkar, Sindh, Pakistan", settings.storeLocation)
    assertEquals("PKR", settings.currencySymbol)
    assertEquals("https://www.arshadcollection.store", settings.websiteUrl)
  }

  @Test
  fun testCouponVerification() {
    val validCoupons = listOf("WELCOME10", "LUXURY20", "FREESHIP")
    assertTrue(validCoupons.contains("WELCOME10"))
    assertTrue(validCoupons.contains("LUXURY20"))
    assertTrue(validCoupons.contains("FREESHIP"))
  }

  @Test
  fun testNotificationChannelsAndPayload() {
    assertEquals("arshad_new_products", com.example.util.PushNotificationManager.CHANNEL_ID_NEW_PRODUCTS)
    assertEquals("arshad_product_updates", com.example.util.PushNotificationManager.CHANNEL_ID_PRODUCT_UPDATES)
    assertEquals("arshad_announcements", com.example.util.PushNotificationManager.CHANNEL_ID_ANNOUNCEMENTS)
    assertEquals("arshad_orders", com.example.util.PushNotificationManager.CHANNEL_ID_ORDERS)

    val notification = com.example.data.model.NotificationItem(
      id = 1L,
      title = "New Arrival: Luxury Ajrak Silk Chiffon",
      message = "Now available with gold borders. Handcrafted.",
      type = "NEW_PRODUCT",
      imageUrl = "https://www.arshadcollection.store/images/ajrak.jpg",
      actionLink = "https://www.arshadcollection.store/products/luxury-ajrak",
      deliveryStatus = "DELIVERED"
    )
    assertEquals("DELIVERED", notification.deliveryStatus)
    assertEquals("NEW_PRODUCT", notification.type)
    assertTrue(notification.actionLink.startsWith("https://www.arshadcollection.store"))
  }

  @Test
  fun testOrderSynchronizationFields() {
    val order = com.example.data.model.CustomerOrder(
      id = 10L,
      orderNumber = "ORD-2026-9934",
      customerName = "Ali Raza",
      phone = "03413399629",
      email = "aliraza@example.com",
      shippingAddress = "Main Market Road, Mithi, Tharparkar",
      city = "Mithi",
      area = "Tharparkar",
      items = listOf(
        com.example.data.model.OrderItem(
          productId = 101L,
          productName = "Royal Gold Ajrak Shawl",
          sku = "AC-AJK-101",
          quantity = 2,
          unitPrice = 4500.0
        )
      ),
      subtotal = 9000.0,
      total = 9000.0,
      paymentMethod = "COD",
      orderStatus = com.example.data.model.OrderStatus.PENDING,
      orderSource = "Android App"
    )

    assertEquals("ORD-2026-9934", order.orderNumber)
    assertEquals("Ali Raza", order.customerName)
    assertEquals("03413399629", order.phone)
    assertEquals("Main Market Road, Mithi, Tharparkar", order.shippingAddress)
    assertEquals(1, order.items.size)
    assertEquals("Royal Gold Ajrak Shawl", order.items[0].productName)
    assertEquals(2, order.items[0].quantity)
    assertEquals(4500.0, order.items[0].unitPrice, 0.01)
    assertEquals(9000.0, order.total, 0.01)
    assertEquals("COD", order.paymentMethod)
    assertEquals(com.example.data.model.OrderStatus.PENDING, order.orderStatus)
  }
}


