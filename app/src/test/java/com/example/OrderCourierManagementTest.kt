package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.OrderEntity
import com.example.data.local.ProductEntity
import com.example.data.model.CartItem
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.util.CourierTrackingUtils
import com.example.util.PdfInvoiceGenerator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrderCourierManagementTest {

  private lateinit var context: Context
  private lateinit var db: ArshadDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `courier presets and url resolution match requirements`() {
    assertEquals(listOf("TCS", "Leopards", "Pakistan Post", "Other"), CourierTrackingUtils.COURIER_PRESETS)
    assertEquals("TCS", CourierTrackingUtils.resolvePresetOption("TCS"))
    assertEquals("Leopards", CourierTrackingUtils.resolvePresetOption("Leopards Courier"))
    assertEquals("Pakistan Post", CourierTrackingUtils.resolvePresetOption("Pakistan Post"))
    assertEquals("Other", CourierTrackingUtils.resolvePresetOption("M&P Express"))

    assertEquals("TCS", CourierTrackingUtils.resolveFinalCourierName("TCS", ""))
    assertEquals("M&P Express", CourierTrackingUtils.resolveFinalCourierName("Other", "  M&P Express "))
    assertEquals("Other Courier", CourierTrackingUtils.resolveFinalCourierName("Other", "   "))

    assertEquals("https://www.tcsexpress.com/track/", CourierTrackingUtils.defaultTrackingUrlForPreset("TCS"))
    assertEquals("https://www.leopardscourier.com/leopards-tracking", CourierTrackingUtils.defaultTrackingUrlForPreset("Leopards"))
    assertEquals("https://ep.gov.pk/", CourierTrackingUtils.defaultTrackingUrlForPreset("Pakistan Post"))
    assertEquals("", CourierTrackingUtils.defaultTrackingUrlForPreset("Other"))
  }

  @Test
  fun `tracking url normalization enforces https and rejects unsafe schemes`() {
    assertEquals("https://www.tcsexpress.com/track/12345", CourierTrackingUtils.normalizeTrackingUrl("www.tcsexpress.com/track/12345"))
    assertEquals("https://ep.gov.pk/", CourierTrackingUtils.normalizeTrackingUrl("https://ep.gov.pk/"))
    assertEquals("http://example.com/track", CourierTrackingUtils.normalizeTrackingUrl("http://example.com/track"))
    assertEquals("", CourierTrackingUtils.normalizeTrackingUrl("javascript:alert(1)"))
    assertEquals("", CourierTrackingUtils.normalizeTrackingUrl("data:text/html,hi"))
    assertEquals("", CourierTrackingUtils.normalizeTrackingUrl("file:///etc/passwd"))
    assertTrue(CourierTrackingUtils.isValidTrackingUrl("www.tcsexpress.com/track/99"))
    assertFalse(CourierTrackingUtils.isValidTrackingUrl("not-a-url"))
  }

  @Test
  fun `openTrackingWebsite launches browser directly with official courier url`() {
    val launched = CourierTrackingUtils.openTrackingWebsite(context, "www.tcsexpress.com/track/778899")
    assertTrue(launched)

    val appShadow = Shadows.shadowOf(context as Application)
    val startedIntent = appShadow.nextStartedActivity
    assertNotNull("Expected direct ACTION_VIEW browser intent", startedIntent)
    assertEquals(Intent.ACTION_VIEW, startedIntent.action)
    assertEquals("https://www.tcsexpress.com/track/778899", startedIntent.dataString)
  }

  @Test
  fun `invoice generation and whatsapp summary include order id, courier details, and tracking url`() {
    val order = CustomerOrder(
      id = 55L,
      orderNumber = "AC-2026-5501",
      customerName = "Usman Tariq",
      phone = "03019998877",
      email = "usman@example.com",
      shippingAddress = "House 14, Block C, Gulberg",
      city = "Lahore",
      area = "Gulberg",
      items = listOf(
        OrderItem(
          productId = 10L,
          productName = "Embroidered Royal Kurta",
          sku = "AC-K-10",
          quantity = 1,
          unitPrice = 4200.0,
          size = "L",
          color = "Black"
        )
      ),
      subtotal = 4200.0,
      deliveryFee = 0.0,
      discount = 0.0,
      total = 4200.0,
      paymentMethod = "COD",
      orderStatus = OrderStatus.SHIPPED,
      courier = "Leopards",
      trackingNumber = "LEO-77441122",
      trackingUrl = "www.leopardscourier.com/leopards-tracking"
    )

    val bitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.WHITE)
    val canvas = Canvas(bitmap)
    PdfInvoiceGenerator.renderInvoiceToCanvas(canvas, order)
    // Top luxury header banner (y=10) should be painted dark black
    assertEquals(Color.rgb(20, 20, 20), bitmap.getPixel(20, 10))
    // Gold accent line (y=95) should be painted gold
    assertEquals(Color.rgb(212, 175, 55), bitmap.getPixel(20, 95))
    bitmap.recycle()

    val waInvoice = PdfInvoiceGenerator.buildWhatsAppInvoiceMessage(order)
    assertTrue(waInvoice.contains("*Order ID:* AC-2026-5501"))
    assertTrue(waInvoice.contains("*Courier Name:* Leopards"))
    assertTrue(waInvoice.contains("*Tracking ID:* LEO-77441122"))
    assertTrue(waInvoice.contains("https://www.leopardscourier.com/leopards-tracking"))
    assertFalse(waInvoice.contains("arshadcollection.store/track"))

    val courierShareMsg = CourierTrackingUtils.buildCustomerCourierShareMessage(order)
    assertTrue(courierShareMsg.contains("AC-2026-5501"))
    assertTrue(courierShareMsg.contains("Leopards"))
    assertTrue(courierShareMsg.contains("LEO-77441122"))
    assertTrue(courierShareMsg.contains("https://www.leopardscourier.com/leopards-tracking"))
  }

  @Test
  fun `migration 10 to 11 adds trackingUrl column without dropping existing orders`() {
    val dbName = "migration_test_orders.db"
    context.deleteDatabase(dbName)
    val factory = FrameworkSQLiteOpenHelperFactory()
    val callback = object : SupportSQLiteOpenHelper.Callback(10) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS orders (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            orderNumber TEXT NOT NULL,
            userId TEXT NOT NULL,
            customerName TEXT NOT NULL,
            phone TEXT NOT NULL,
            email TEXT NOT NULL,
            shippingAddress TEXT NOT NULL,
            city TEXT NOT NULL,
            area TEXT NOT NULL,
            deliveryInstructions TEXT NOT NULL,
            itemsJson TEXT NOT NULL,
            subtotal REAL NOT NULL,
            deliveryFee REAL NOT NULL,
            discount REAL NOT NULL,
            total REAL NOT NULL,
            paymentMethod TEXT NOT NULL,
            paymentStatus TEXT NOT NULL,
            orderStatus TEXT NOT NULL,
            trackingNumber TEXT NOT NULL,
            courier TEXT NOT NULL,
            notes TEXT NOT NULL,
            currentLocation TEXT NOT NULL,
            nextDestination TEXT NOT NULL,
            locationDetails TEXT NOT NULL,
            shipmentNotes TEXT NOT NULL,
            estimatedDeliveryDate TEXT NOT NULL,
            shipmentHistoryJson TEXT NOT NULL,
            orderSource TEXT NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
      }

      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    val helper = factory.create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(callback)
        .build()
    )
    val sqliteDb = helper.writableDatabase
    sqliteDb.execSQL(
      """
      INSERT INTO orders (
        orderNumber, userId, customerName, phone, email, shippingAddress, city, area,
        deliveryInstructions, itemsJson, subtotal, deliveryFee, discount, total,
        paymentMethod, paymentStatus, orderStatus, trackingNumber, courier, notes,
        currentLocation, nextDestination, locationDetails, shipmentNotes,
        estimatedDeliveryDate, shipmentHistoryJson, orderSource, createdAt
      ) VALUES (
        'ORD-LEGACY-101', 'u1', 'Ayesha Khan', '03331112233', 'ayesha@example.com',
        'Street 9', 'Karachi', 'DHA', '', '[]', 3500.0, 200.0, 0.0, 3700.0,
        'COD', 'Pending', 'CONFIRMED', 'TCS-9988', 'TCS', '', '', '', '', '', '', '[]', 'Android App', 1700000000000
      )
      """.trimIndent()
    )

    ArshadDatabase.MIGRATION_10_11.migrate(sqliteDb)

    sqliteDb.query("SELECT orderNumber, courier, trackingNumber, trackingUrl FROM orders").use { cursor ->
      assertTrue("Migrated order must still exist", cursor.moveToFirst())
      assertEquals("ORD-LEGACY-101", cursor.getString(0))
      assertEquals("TCS", cursor.getString(1))
      assertEquals("TCS-9988", cursor.getString(2))
      assertEquals("", cursor.getString(3))
    }

    helper.close()
    context.deleteDatabase(dbName)
  }

  @Test
  fun `repository enforces admin role for courier updates and preserves blank courier on new order`() = runTest {
    val repo = ArshadRepository(db, context)

    val customer = User(id = 2L, uid = "cust_1", email = "cust@example.com", username = "Customer", role = "customer")
    val admin = User(id = 1L, uid = "admin_1", email = "info@arshadcollection.store", username = "Admin", role = "admin")

    db.productDao().insertProduct(
      ProductEntity(
        id = 20L,
        name = "Silk Dupatta Suite",
        slug = "silk-dupatta-suite",
        description = "Premium silk",
        shortDescription = "Premium",
        categoryId = "women",
        sku = "AC-W-20",
        price = 5500.0,
        stock = 10
      )
    )

    val placed = repo.placeOrder(
      userId = customer.uid,
      customerName = "Zainab Malik",
      phone = "03005556677",
      email = "zainab@example.com",
      address = "Plot 12, Sector F-10",
      city = "Islamabad",
      area = "F-10",
      postalCode = "44000",
      deliveryInstructions = "",
      itemsToPurchase = listOf(
        CartItem(
          id = 1L,
          product = Product(
            id = 20L,
            name = "Silk Dupatta Suite",
            slug = "silk-dupatta-suite",
            description = "Premium silk",
            shortDescription = "Premium",
            categoryId = "women",
            sku = "AC-W-20",
            price = 5500.0,
            stock = 10
          ),
          quantity = 1,
          selectedSize = "M",
          selectedColor = "Gold"
        )
      )
    ).getOrThrow()

    assertEquals("", placed.courier)
    assertEquals("", placed.trackingNumber)
    assertEquals("", placed.trackingUrl)

    val unauthorized = repo.updateOrderCourierDetails(
      orderId = placed.id,
      courier = "TCS",
      trackingNumber = "TCS-112233",
      trackingUrl = "www.tcsexpress.com/track/",
      actingUser = customer
    )
    assertTrue("Non-admin must be rejected", unauthorized.isFailure)

    val authorized = repo.updateOrderCourierDetails(
      orderId = placed.id,
      courier = "TCS",
      trackingNumber = "TCS-112233",
      trackingUrl = "www.tcsexpress.com/track/",
      orderStatus = OrderStatus.SHIPPED,
      actingUser = admin
    ).getOrThrow()

    assertEquals("TCS", authorized.courier)
    assertEquals("TCS-112233", authorized.trackingNumber)
    assertEquals("https://www.tcsexpress.com/track/", authorized.trackingUrl)
    assertEquals(OrderStatus.SHIPPED, authorized.orderStatus)
  }
}
