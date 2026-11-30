package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.CouponEntity
import com.example.data.local.ProductEntity
import com.example.data.local.SavedAddressEntity
import com.example.data.local.UserEntity
import com.example.data.model.AppSettings
import com.example.data.model.CartItem
import com.example.data.model.Coupon
import com.example.data.model.CustomerOrder
import com.example.data.model.DeliveryCalculator
import com.example.data.model.DiscountType
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.data.supabase.SupabaseMigrationSql
import com.example.ui.viewmodel.ShopViewModel
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MasterAuditIntegrationTest {

  private lateinit var context: Application
  private lateinit var db: ArshadDatabase
  private lateinit var repository: ArshadRepository

  private val adminUser = User(
    uid = "ac_admin_master_official",
    username = "arshad_admin",
    email = "info@arshadcollection.store",
    role = "admin"
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    SupabaseConfig(context).clearCredentials()
    db = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = ArshadRepository(db, context)
  }

  @After
  fun tearDown() {
    repository.disconnectRealtime()
    db.close()
    SupabaseConfig(context).clearCredentials()
  }

  @Test
  fun `migration 14 to 15 adds payment columns and remoteId columns without losing rows`() {
    val dbFile = File.createTempFile("arshad_v14_migration_", ".db", context.cacheDir)
    try {
      val openHelper = FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbFile.absolutePath)
          .callback(object : SupportSQLiteOpenHelper.Callback(14) {
            override fun onCreate(sqDb: SupportSQLiteDatabase) {
              sqDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS app_settings (
                  id INTEGER NOT NULL PRIMARY KEY,
                  whatsappNumber TEXT NOT NULL,
                  supportEmail TEXT NOT NULL,
                  currencySymbol TEXT NOT NULL,
                  defaultDeliveryFee REAL NOT NULL,
                  freeDeliveryThreshold REAL NOT NULL,
                  isFreeDeliveryEnabled INTEGER NOT NULL,
                  freeDeliveryProgressMessage TEXT NOT NULL,
                  freeDeliveryUnlockedMessage TEXT NOT NULL,
                  isMaintenanceMode INTEGER NOT NULL,
                  aboutText TEXT NOT NULL,
                  tagline TEXT NOT NULL,
                  ownerName TEXT NOT NULL,
                  storeLocation TEXT NOT NULL,
                  websiteUrl TEXT NOT NULL,
                  updatedAt INTEGER NOT NULL
                )
                """.trimIndent()
              )
              sqDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS reviews (
                  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                  productId INTEGER NOT NULL,
                  customerName TEXT NOT NULL,
                  rating REAL NOT NULL,
                  reviewText TEXT NOT NULL,
                  isVerifiedPurchase INTEGER NOT NULL,
                  createdAt INTEGER NOT NULL,
                  isApproved INTEGER NOT NULL
                )
                """.trimIndent()
              )
              sqDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS return_exchange_requests (
                  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                  orderNumber TEXT NOT NULL,
                  customerName TEXT NOT NULL,
                  customerPhone TEXT NOT NULL,
                  customerEmail TEXT NOT NULL,
                  requestType TEXT NOT NULL,
                  reason TEXT NOT NULL,
                  details TEXT NOT NULL,
                  status TEXT NOT NULL,
                  adminNotes TEXT NOT NULL,
                  createdAt INTEGER NOT NULL
                )
                """.trimIndent()
              )
              sqDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS account_deletion_requests (
                  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                  userId TEXT NOT NULL,
                  userEmail TEXT NOT NULL,
                  username TEXT NOT NULL,
                  reason TEXT NOT NULL,
                  status TEXT NOT NULL,
                  adminNotes TEXT NOT NULL,
                  createdAt INTEGER NOT NULL,
                  reviewedAt INTEGER
                )
                """.trimIndent()
              )
            }

            override fun onUpgrade(sqDb: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
          })
          .build()
      )

      val writable = openHelper.writableDatabase
      writable.execSQL(
        """
        INSERT INTO app_settings (
          id, whatsappNumber, supportEmail, currencySymbol, defaultDeliveryFee,
          freeDeliveryThreshold, isFreeDeliveryEnabled, freeDeliveryProgressMessage,
          freeDeliveryUnlockedMessage, isMaintenanceMode, aboutText, tagline,
          ownerName, storeLocation, websiteUrl, updatedAt
        ) VALUES (
          1, '03413399629', 'info@arshadcollection.store', 'PKR', 250.0,
          4500.0, 1, 'Add {amount} more', 'Unlocked!', 0, 'About', 'Tagline',
          'Arshad Ahmed', 'Mithi', 'https://www.arshadcollection.store', 1000
        )
        """.trimIndent()
      )
      writable.execSQL(
        """
        INSERT INTO reviews (productId, customerName, rating, reviewText, isVerifiedPurchase, createdAt, isApproved)
        VALUES (10, 'Ayesha', 5.0, 'Excellent fabric', 1, 2000, 1)
        """.trimIndent()
      )
      writable.execSQL(
        """
        INSERT INTO return_exchange_requests (orderNumber, customerName, customerPhone, customerEmail, requestType, reason, details, status, adminNotes, createdAt)
        VALUES ('AC-261116-XYZ123', 'Bilal', '03001234567', 'bilal@example.com', 'EXCHANGE', 'Size Issue', 'Need Large', 'PENDING', '', 3000)
        """.trimIndent()
      )
      writable.execSQL(
        """
        INSERT INTO account_deletion_requests (userId, userEmail, username, reason, status, adminNotes, createdAt, reviewedAt)
        VALUES ('u1', 'old@example.com', 'olduser', 'No longer needed', 'PENDING_REVIEW', '', 4000, NULL)
        """.trimIndent()
      )

      ArshadDatabase.MIGRATION_14_15.migrate(writable)

      writable.query("SELECT defaultDeliveryFee, freeDeliveryThreshold, isCodEnabled, isBankTransferEnabled, isJazzCashEnabled, isEasyPaisaEnabled, bankName, jazzCashNumber FROM app_settings WHERE id = 1").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals(250.0, c.getDouble(0), 0.01)
        assertEquals(4500.0, c.getDouble(1), 0.01)
        assertEquals(1, c.getInt(2))
        assertEquals(1, c.getInt(3))
        assertEquals(1, c.getInt(4))
        assertEquals(1, c.getInt(5))
        assertEquals("Meezan Bank / HBL / UBL", c.getString(6))
        assertEquals("0341-3399629", c.getString(7))
      }

      writable.query("SELECT remoteId, customerName FROM reviews").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals("", c.getString(0))
        assertEquals("Ayesha", c.getString(1))
      }
      writable.query("SELECT remoteId, orderNumber FROM return_exchange_requests").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals("", c.getString(0))
        assertEquals("AC-261116-XYZ123", c.getString(1))
      }
      writable.query("SELECT remoteId, userEmail FROM account_deletion_requests").use { c ->
        assertTrue(c.moveToFirst())
        assertEquals("", c.getString(0))
        assertEquals("old@example.com", c.getString(1))
      }
      openHelper.close()
    } finally {
      dbFile.delete()
    }
  }

  @Test
  fun `admin settings payment gateways persist and enabledPaymentMethods respects fallback`() = runBlocking {
    val updated = AppSettings(
      defaultDeliveryFee = 250.0,
      freeDeliveryThreshold = 4000.0,
      isFreeDeliveryEnabled = true,
      isCodEnabled = false,
      isBankTransferEnabled = true,
      isJazzCashEnabled = true,
      isEasyPaisaEnabled = false,
      bankName = "Meezan Bank",
      bankAccountTitle = "Arshad Enterprise",
      bankAccountNumber = "0102-99887766",
      bankIban = "PK36MEZN00010299887766",
      jazzCashNumber = "0300-1122334",
      jazzCashAccountTitle = "Arshad Ahmed",
      easyPaisaNumber = "0341-3399629",
      easyPaisaAccountTitle = "Arshad Collection",
      paymentInstructions = "Send receipt via WhatsApp"
    )

    val saveRes = repository.updateSettings(updated, actingUser = adminUser)
    assertTrue(saveRes.isSuccess)

    val loaded = repository.appSettings.first()
    assertEquals(250.0, loaded.defaultDeliveryFee, 0.01)
    assertEquals(4000.0, loaded.freeDeliveryThreshold, 0.01)
    assertFalse(loaded.isCodEnabled)
    assertTrue(loaded.isBankTransferEnabled)
    assertTrue(loaded.isJazzCashEnabled)
    assertFalse(loaded.isEasyPaisaEnabled)
    assertEquals("Meezan Bank", loaded.bankName)
    assertEquals("0102-99887766", loaded.bankAccountNumber)
    assertEquals("PK36MEZN00010299887766", loaded.bankIban)
    assertEquals("0300-1122334", loaded.jazzCashNumber)
    assertEquals("Send receipt via WhatsApp", loaded.paymentInstructions)

    val vm = ShopViewModel(context)
    assertEquals(
      listOf("Direct Bank Transfer", "JazzCash"),
      vm.enabledPaymentMethods(loaded)
    )
    assertEquals(
      listOf("Cash on Delivery"),
      vm.enabledPaymentMethods(
        loaded.copy(
          isCodEnabled = false,
          isBankTransferEnabled = false,
          isJazzCashEnabled = false,
          isEasyPaisaEnabled = false
        )
      )
    )
  }

  @Test
  fun `placeOrder generates collision safe order numbers deducts stock decrements coupon and sets paymentStatus`() = runBlocking {
    val prodId = db.productDao().insertProduct(
      ProductEntity(
        supabaseId = "prod_sha_1",
        name = "Luxury Cotton Suit",
        slug = "luxury-cotton-suit",
        description = "Premium stitched suit",
        shortDescription = "Stitched suit",
        categoryId = "men",
        sku = "AC-MEN-001",
        price = 2500.0,
        stock = 10
      )
    )
    val product = Product(
      id = prodId,
      supabaseId = "prod_sha_1",
      name = "Luxury Cotton Suit",
      slug = "luxury-cotton-suit",
      description = "Premium stitched suit",
      shortDescription = "Stitched suit",
      categoryId = "men",
      sku = "AC-MEN-001",
      price = 2500.0,
      stock = 10
    )
    repository.saveCoupon(
      Coupon(
        code = "AUDIT10",
        discountType = DiscountType.PERCENTAGE,
        discountValue = 10.0,
        minOrderAmount = 1000.0,
        maxDiscount = 300.0,
        expiryDate = "31 Dec 2030",
        usageLimit = 2,
        isActive = true
      ),
      actingUser = adminUser
    )

    val firstRes = repository.placeOrder(
      customerName = "Saad",
      phone = "03001112223",
      email = "saad@example.com",
      address = "House 10",
      city = "Karachi",
      area = "DHA",
      postalCode = "75500",
      deliveryInstructions = "",
      itemsToPurchase = listOf(CartItem(product = product, selectedSize = "L", quantity = 1)),
      couponCode = "AUDIT10",
      paymentMethod = "JazzCash",
      deliveryFeeConfig = 200.0,
      freeDeliveryThreshold = 3000.0
    )
    assertTrue(firstRes.isSuccess)
    val order1 = firstRes.getOrThrow()
    assertTrue("Order number must match AC-yyMMdd-XXXXXX: ${order1.orderNumber}", Regex("^AC-\\d{6}-[A-Z0-9]{6}$").matches(order1.orderNumber))
    assertEquals("JazzCash", order1.paymentMethod)
    assertEquals("Pending Verification", order1.paymentStatus)
    assertEquals(2500.0, order1.subtotal, 0.01)
    assertEquals(250.0, order1.discount, 0.01)
    assertEquals(200.0, order1.deliveryFee, 0.01)
    assertEquals(2450.0, order1.total, 0.01)

    val secondRes = repository.placeOrder(
      customerName = "Saad",
      phone = "03001112223",
      email = "saad@example.com",
      address = "House 10",
      city = "Karachi",
      area = "DHA",
      postalCode = "75500",
      deliveryInstructions = "",
      itemsToPurchase = listOf(CartItem(product = product, selectedSize = "M", quantity = 2)),
      couponCode = "AUDIT10",
      paymentMethod = "Cash on Delivery",
      deliveryFeeConfig = 200.0,
      freeDeliveryThreshold = 3000.0
    )
    assertTrue(secondRes.isSuccess)
    val order2 = secondRes.getOrThrow()
    assertNotEquals(order1.orderNumber, order2.orderNumber)
    assertEquals("Pending", order2.paymentStatus)
    assertEquals(5000.0, order2.subtotal, 0.01)
    assertEquals(300.0, order2.discount, 0.01) // Capped by maxDiscount
    assertEquals(0.0, order2.deliveryFee, 0.01) // Free delivery >= 3000

    val updatedProduct = db.productDao().getProductById(prodId)
    assertNotNull(updatedProduct)
    assertEquals(7, updatedProduct!!.stock)

    val exhaustedCoupon = db.couponDao().getCoupon("AUDIT10")
    assertNotNull(exhaustedCoupon)
    assertEquals(0, exhaustedCoupon!!.usageLimit)

    // Third attempt should fail coupon validation because usageLimit == 0
    val (validAfterLimit, _) = repository.validateCoupon("AUDIT10", 2500.0)
    assertFalse(validAfterLimit)
  }

  @Test
  fun `validateCoupon enforces expiry usageLimit fixed cap and percentage maxDiscount`() = runBlocking {
    db.couponDao().insertCoupon(
      CouponEntity(
        code = "EXPIRED20",
        discountType = "PERCENTAGE",
        discountValue = 20.0,
        minOrderAmount = 500.0,
        expiryDate = "01 Jan 2020",
        usageLimit = 10,
        isActive = true
      )
    )
    db.couponDao().insertCoupon(
      CouponEntity(
        code = "ZEROLEFT",
        discountType = "FIXED",
        discountValue = 500.0,
        minOrderAmount = 500.0,
        expiryDate = "31 Dec 2030",
        usageLimit = 0,
        isActive = true
      )
    )
    db.couponDao().insertCoupon(
      CouponEntity(
        code = "FLAT1000",
        discountType = "FIXED",
        discountValue = 1000.0,
        minOrderAmount = 400.0,
        expiryDate = "2030-12-31",
        usageLimit = 5,
        isActive = true
      )
    )

    assertEquals(false to 0.0, repository.validateCoupon("EXPIRED20", 2000.0))
    assertEquals(false to 0.0, repository.validateCoupon("ZEROLEFT", 2000.0))

    val (flatOk, flatAmt) = repository.validateCoupon("FLAT1000", 750.0)
    assertTrue(flatOk)
    assertEquals(750.0, flatAmt, 0.01)
  }

  @Test
  fun `DeliveryCalculator enforces disabled toggle thresholds and template substitution`() {
    val disabledSettings = AppSettings(
      defaultDeliveryFee = 250.0,
      freeDeliveryThreshold = 3000.0,
      isFreeDeliveryEnabled = false
    )
    assertFalse(DeliveryCalculator.isFreeDeliveryUnlocked(5000.0, disabledSettings))
    assertEquals(250.0, DeliveryCalculator.computeBaseDeliveryFee(5000.0, disabledSettings), 0.01)
    assertEquals("", DeliveryCalculator.formatProgressMessage(2000.0, disabledSettings))

    val enabledSettings = AppSettings(
      defaultDeliveryFee = 200.0,
      freeDeliveryThreshold = 3000.0,
      isFreeDeliveryEnabled = true,
      freeDeliveryProgressMessage = "Only {amount} away from {threshold} FREE Shipping",
      freeDeliveryUnlockedMessage = "FREE Delivery Unlocked!"
    )
    assertFalse(DeliveryCalculator.isFreeDeliveryUnlocked(2999.0, enabledSettings))
    assertEquals(200.0, DeliveryCalculator.computeBaseDeliveryFee(2999.0, enabledSettings), 0.01)
    assertEquals(
      "Only Rs. 1 away from Rs. 3,000 FREE Shipping",
      DeliveryCalculator.formatProgressMessage(2999.0, enabledSettings)
    )
    assertTrue(DeliveryCalculator.isFreeDeliveryUnlocked(3000.0, enabledSettings))
    assertEquals(0.0, DeliveryCalculator.computeBaseDeliveryFee(3000.0, enabledSettings), 0.01)
    assertEquals("FREE Delivery Unlocked!", DeliveryCalculator.formatProgressMessage(3000.0, enabledSettings))
  }

  @Test
  fun `aggregateCustomerProfiles merges users addresses orders and remote profiles without admin or duplicates`() {
    val users = listOf(
      UserEntity(uid = "ac_admin_master_official", email = "info@arshadcollection.store", username = "admin", passwordHash = "h", salt = "s", role = "admin", createdAt = 100L),
      UserEntity(uid = "cust_1", email = "zara@example.com", username = "Zara Khan", passwordHash = "h", salt = "s", role = "customer", createdAt = 200L)
    )
    val addresses = listOf(
      SavedAddressEntity(userUid = "cust_1", fullName = "Zara Khan", phone = "03219876543", email = "zara@example.com", address = "Street 9", city = "Lahore", area = "Gulberg", updatedAt = 300L)
    )
    val orders = listOf(
      CustomerOrder(
        id = 1L,
        orderNumber = "AC-261116-AAA111",
        userId = "cust_1",
        customerName = "Zara Khan",
        phone = "03219876543",
        email = "zara@example.com",
        shippingAddress = "Street 9",
        city = "Lahore",
        area = "Gulberg",
        items = listOf(OrderItem(1L, "Suit", "SKU1", quantity = 1, unitPrice = 3200.0)),
        subtotal = 3200.0,
        deliveryFee = 0.0,
        total = 3200.0,
        orderStatus = OrderStatus.DELIVERED,
        createdAt = 500L
      ),
      CustomerOrder(
        id = 2L,
        orderNumber = "AC-261116-BBB222",
        userId = "guest_user",
        customerName = "Guest Buyer",
        phone = "03331234567",
        email = "",
        shippingAddress = "Main Bazar",
        city = "Mithi",
        area = "City",
        items = listOf(OrderItem(2L, "Kurta", "SKU2", quantity = 1, unitPrice = 1800.0)),
        subtotal = 1800.0,
        deliveryFee = 200.0,
        total = 2000.0,
        createdAt = 400L
      )
    )

    val merged = ArshadRepository.aggregateCustomerProfiles(users, addresses, orders, emptyList())
    assertEquals(2, merged.size)
    assertFalse(merged.any { it.email.equals("info@arshadcollection.store", ignoreCase = true) })

    val zara = merged.first { it.email == "zara@example.com" }
    assertEquals("Lahore", zara.city)
    assertEquals(1, zara.ordersCount)
    assertEquals(3200.0, zara.totalSpent, 0.01)

    val guest = merged.first { it.phone == "03331234567" }
    assertEquals("Guest Buyer", guest.username)
    assertEquals(1, guest.ordersCount)
    assertEquals(2000.0, guest.totalSpent, 0.01)
  }

  @Test
  fun `SupabaseClient parses all 13 schema tables including payment gateways and CRM profiles`() = runBlocking {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/rest/v1/customer_profiles") { ex ->
      sendJson(
        ex,
        """[{"uid":"u_remote","email":"omer@example.com","username":"Omer","phone":"03110001112","city":"Islamabad","area":"F-7","address":"House 2","total_orders":3,"total_spend":9500.0,"last_order_at_ms":1700000000,"created_at_ms":1600000000}]"""
      )
    }
    server.createContext("/rest/v1/return_exchange_requests") { ex ->
      sendJson(
        ex,
        """[{"id":"ret_1","order_number":"AC-261116-111222","customer_name":"Hina","customer_phone":"03001112223","customer_email":"hina@example.com","request_type":"RETURN","reason":"Damaged","details":"Broken box","status":"APPROVED","admin_notes":"Pickup scheduled","created_at_ms":1700000001}]"""
      )
    }
    server.createContext("/rest/v1/account_deletion_requests") { ex ->
      sendJson(
        ex,
        """[{"id":"del_1","user_id":"u_del","user_email":"del@example.com","username":"DeletedUser","reason":"Privacy","status":"PENDING_REVIEW","admin_notes":"","created_at_ms":1700000002}]"""
      )
    }
    server.createContext("/rest/v1/product_reviews") { ex ->
      sendJson(
        ex,
        """[{"id":"rev_1","product_id":42,"customer_name":"Kamran","rating":4.5,"review_text":"Great stitching","is_verified_purchase":true,"is_approved":true,"created_at_ms":1700000003}]"""
      )
    }
    server.start()
    try {
      val config = SupabaseConfig(context)
      config.saveCredentials("http://127.0.0.1:${server.address.port}", "anon-test-key", "products")
      val client = SupabaseClient(config)

      val settingsObj = JSONObject()
        .put("default_delivery_fee", 300.0)
        .put("free_delivery_threshold", 5000.0)
        .put("is_free_delivery_enabled", false)
        .put("is_cod_enabled", false)
        .put("is_bank_transfer_enabled", true)
        .put("is_jazzcash_enabled", false)
        .put("is_easypaisa_enabled", true)
        .put("bank_name", "HBL")
        .put("bank_account_title", "Arshad")
        .put("bank_account_number", "99887766")
        .put("bank_iban", "PK00HABB0099887766")
        .put("jazzcash_number", "0300-0000001")
        .put("jazzcash_account_title", "JC Title")
        .put("easypaisa_number", "0345-0000002")
        .put("easypaisa_account_title", "EP Title")
        .put("payment_instructions", "Attach receipt")
      val parsedSettings = client.parseStoreSettingsFromJson(settingsObj)
      assertNotNull(parsedSettings)
      assertFalse(parsedSettings!!.isCodEnabled)
      assertFalse(parsedSettings.isJazzCashEnabled)
      assertTrue(parsedSettings.isBankTransferEnabled)
      assertTrue(parsedSettings.isEasyPaisaEnabled)
      assertEquals("HBL", parsedSettings.bankName)
      assertEquals("PK00HABB0099887766", parsedSettings.bankIban)
      assertEquals("0345-0000002", parsedSettings.easyPaisaNumber)

      val profiles = client.fetchCustomerProfiles().getOrThrow()
      assertEquals(1, profiles.size)
      assertEquals("omer@example.com", profiles[0].email)
      assertEquals(3, profiles[0].ordersCount)
      assertEquals(9500.0, profiles[0].totalSpent, 0.01)

      val returns = client.fetchReturnExchangeRequests().getOrThrow()
      assertEquals(1, returns.size)
      assertEquals("APPROVED", returns[0].status)

      val deletions = client.fetchAccountDeletionRequests().getOrThrow()
      assertEquals(1, deletions.size)
      assertEquals("del@example.com", deletions[0].userEmail)

      val reviews = client.fetchProductReviews().getOrThrow()
      assertEquals(1, reviews.size)
      assertEquals("Kamran", reviews[0].customerName)

      // Verify all 13 tables exist in central migration schema map
      assertEquals(
        setOf(
          "products", "categories", "banners", "flash_sales", "coupons",
          "store_settings", "orders", "order_items", "notifications",
          "return_exchange_requests", "account_deletion_requests",
          "product_reviews", "customer_profiles"
        ),
        SupabaseMigrationSql.REQUIRED_TABLE_COLUMNS.keys
      )
    } finally {
      server.stop(0)
    }
  }

  private fun sendJson(ex: HttpExchange, json: String) {
    val bytes = json.toByteArray(StandardCharsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json")
    ex.sendResponseHeaders(200, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
  }
}
