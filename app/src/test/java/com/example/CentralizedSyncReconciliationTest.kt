package com.example

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.DatabaseInitializer
import com.example.data.model.AppSettings
import com.example.data.model.Category
import com.example.data.model.Coupon
import com.example.data.model.CustomerOrder
import com.example.data.model.DeliveryCalculator
import com.example.data.model.DiscountType
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleItem
import com.example.data.model.FlashSaleStatus
import com.example.data.model.HomeBanner
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseConfig
import com.example.data.supabase.SupabaseMigrationSql
import com.example.data.supabase.SupabaseTableMissingException
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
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
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class CentralizedSyncReconciliationTest {

  private lateinit var context: Application
  private lateinit var adminDb: ArshadDatabase
  private lateinit var customerDb: ArshadDatabase
  private lateinit var adminRepo: ArshadRepository
  private lateinit var customerRepo: ArshadRepository
  private lateinit var sharedFirebase: FakeFirebaseOperationsDataSource
  private lateinit var server: HttpServer
  private var baseUrl: String = ""

  private val adminUser = User(
    uid = "ac_admin_master_official",
    username = "arshad_admin",
    email = "info@arshadcollection.store",
    role = "admin"
  )

  private val remoteProducts = ConcurrentHashMap<String, JSONObject>()
  private val remoteCategories = ConcurrentHashMap<String, JSONObject>()
  private val remoteBanners = ConcurrentHashMap<String, JSONObject>()
  private val remoteCoupons = ConcurrentHashMap<String, JSONObject>()
  private val remoteFlashSales = ConcurrentHashMap<String, JSONObject>()
  private val remoteOrders = ConcurrentHashMap<String, JSONObject>()
  private var remoteSettings: JSONObject? = null
  private var remoteSiteSettings: JSONObject? = null
  private val forcedErrorCode = AtomicInteger(0)
  @Volatile
  private var simulateMissingFlashSalesTable: Boolean = false
  @Volatile
  private var simulateLegacyBannersSchema: Boolean = false
  @Volatile
  private var simulateBannersRls42501: Boolean = false
  @Volatile
  private var simulatePublishableOpenApi401: Boolean = false
  @Volatile
  private var simulateMissingStoreSettingsUseSiteSettings: Boolean = false
  @Volatile
  private var simulateLegacyProductsDiscountPriceOnly: Boolean = false
  @Volatile
  private var simulateLegacyOrdersSchema: Boolean = false
  @Volatile
  private var enableAutoMigrateEdgeFunction: Boolean = false

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    SupabaseConfig(context).clearCredentials()

    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    registerRoutes(server)
    server.start()
    baseUrl = "http://127.0.0.1:${server.address.port}"

    SupabaseConfig(context).saveCredentials(
      url = baseUrl,
      anonKey = "test-anon-key-central-sync",
      bucket = "products"
    )

    adminDb = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    customerDb = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()

    sharedFirebase = FakeFirebaseOperationsDataSource()
    adminRepo = ArshadRepository(adminDb, context, firebaseDataSourceOverride = sharedFirebase)
    customerRepo = ArshadRepository(customerDb, context, firebaseDataSourceOverride = sharedFirebase)
    runBlocking {
      adminRepo.syncFirebaseAuthSession(adminUser)
      customerRepo.syncFirebaseAuthSession(
        User(uid = "cust-sync-1", username = "Customer", email = "cust@example.com", role = "customer")
      )
    }
  }

  @After
  fun tearDown() {
    runBlocking {
      adminRepo.disconnectRealtimeAndJoin()
      customerRepo.disconnectRealtimeAndJoin()
    }
    adminDb.close()
    customerDb.close()
    SupabaseConfig(context).clearCredentials()
    server.stop(0)
  }

  private fun registerRoutes(httpServer: HttpServer) {
    httpServer.createContext("/rest/v1/") { ex ->
      val path = ex.requestURI.path
      val forced = forcedErrorCode.get()
      if (forced > 0 && path != "/rest/v1/") {
        val msg = if (forced == 402) {
          """{"message":"exceed_cached_egress_quota"}"""
        } else {
          """{"message":"Simulated central error $forced"}"""
        }
        sendJson(ex, forced, msg)
        return@createContext
      }

      when {
        path == "/rest/v1/" || path == "/rest/v1" -> {
          if (simulatePublishableOpenApi401) {
            sendJson(ex, 401, """{"message":"Secret API key required"}""")
            return@createContext
          }
          fun propsFor(table: String): JSONObject {
            val props = JSONObject()
            SupabaseMigrationSql.REQUIRED_TABLE_COLUMNS[table].orEmpty().forEach { col ->
              props.put(col, JSONObject())
            }
            return JSONObject().put("properties", props)
          }
          val defs = JSONObject()
            .put("products", propsFor("products"))
            .put("categories", propsFor("categories"))
            .put("banners", propsFor("banners"))
            .put("coupons", propsFor("coupons"))
            .put("store_settings", propsFor("store_settings"))
            .put("orders", propsFor("orders"))
            .put("order_items", propsFor("order_items"))
            .put("notifications", propsFor("notifications"))
            .put("return_exchange_requests", propsFor("return_exchange_requests"))
            .put("account_deletion_requests", propsFor("account_deletion_requests"))
            .put("product_reviews", propsFor("product_reviews"))
            .put("customer_profiles", propsFor("customer_profiles"))
          if (!simulateMissingFlashSalesTable) {
            defs.put("flash_sales", propsFor("flash_sales"))
          }
          val schema = JSONObject().put("definitions", defs)
          sendJson(ex, 200, schema.toString())
        }

        path == "/rest/v1/products" -> {
          if (simulateLegacyProductsDiscountPriceOnly && ex.requestMethod.equals("POST", ignoreCase = true)) {
            val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val obj = JSONObject(body)
            if (obj.has("sale_price")) {
              sendJson(
                ex,
                400,
                """{"code":"PGRST204","message":"Could not find the 'sale_price' column of 'products' in the schema cache"}"""
              )
              return@createContext
            }
            val key = obj.optString("id").trim()
            remoteProducts[key] = obj
            sendJson(ex, 200, JSONArray().put(obj).toString())
          } else {
            handleCollection(ex, remoteProducts, keyField = "id")
          }
        }
        path == "/rest/v1/categories" -> handleCollection(ex, remoteCategories, keyField = "id")
        path == "/rest/v1/banners" -> {
          val rawQuery = ex.requestURI.rawQuery.orEmpty()
          if (simulateLegacyBannersSchema && ex.requestMethod.equals("GET", ignoreCase = true) && rawQuery.contains("select=") && !rawQuery.contains("select=*")) {
            val decodedSelect = Uri.decode(rawQuery)
            when {
              decodedSelect.contains("button_text") -> sendJson(
                ex,
                400,
                """{"code":"PGRST204","message":"Could not find the 'button_text' column of 'banners' in the schema cache"}"""
              )
              decodedSelect.contains("sort_order") -> sendJson(
                ex,
                400,
                """{"code":"PGRST204","message":"Could not find the 'sort_order' column of 'banners' in the schema cache"}"""
              )
              else -> handleCollection(ex, remoteBanners, keyField = "id")
            }
          } else if (simulateBannersRls42501 && !ex.requestMethod.equals("GET", ignoreCase = true)) {
            sendJson(
              ex,
              403,
              """{"code":"42501","details":null,"hint":null,"message":"new row violates row-level security policy for table \"banners\""}"""
            )
          } else if (simulateLegacyBannersSchema && ex.requestMethod.equals("POST", ignoreCase = true)) {
            val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val obj = JSONObject(body)
            when {
              obj.has("button_text") -> sendJson(
                ex,
                400,
                """{"code":"PGRST204","details":null,"hint":null,"message":"Could not find the 'button_text' column of 'banners' in the schema cache"}"""
              )
              obj.has("sort_order") -> sendJson(
                ex,
                400,
                """{"code":"PGRST204","details":null,"hint":null,"message":"Could not find the 'sort_order' column of 'banners' in the schema cache"}"""
              )
              else -> {
                val key = obj.optString("id").trim()
                remoteBanners[key] = obj
                sendJson(ex, 200, JSONArray().put(obj).toString())
              }
            }
          } else {
            handleCollection(ex, remoteBanners, keyField = "id")
          }
        }
        path == "/rest/v1/coupons" -> handleCollection(ex, remoteCoupons, keyField = "code")
        path == "/rest/v1/flash_sales" -> {
          if (simulateMissingFlashSalesTable) {
            sendJson(
              ex,
              404,
              """{"code":"PGRST205","details":null,"hint":null,"message":"Could not find the table 'public.flash_sales' in the schema cache"}"""
            )
          } else {
            handleCollection(ex, remoteFlashSales, keyField = "id")
          }
        }
        path == "/rest/v1/store_settings" -> {
          if (simulateMissingStoreSettingsUseSiteSettings) {
            sendJson(
              ex,
              404,
              """{"code":"PGRST205","message":"Could not find the table 'public.store_settings' in the schema cache"}"""
            )
          } else {
            handleSettings(ex)
          }
        }
        path == "/rest/v1/site_settings" -> {
          val arr = JSONArray()
          remoteSiteSettings?.let { arr.put(it) }
          sendJson(ex, 200, arr.toString())
        }
        path == "/rest/v1/orders" -> {
          val preReadBody = if (ex.requestMethod.equals("POST", ignoreCase = true) || ex.requestMethod.equals("PATCH", ignoreCase = true)) {
            ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
          } else {
            null
          }
          if (simulateLegacyOrdersSchema && preReadBody != null) {
            val obj = JSONObject(preReadBody)
            val legacyUnsupported = listOf("shipment_history_json", "items_json", "location_details")
            val missing = legacyUnsupported.firstOrNull { obj.has(it) }
            if (missing != null) {
              sendJson(
                ex,
                400,
                """{"code":"PGRST204","message":"Could not find the '$missing' column of 'orders' in the schema cache"}"""
              )
              return@createContext
            }
          }
          handleCollection(ex, remoteOrders, keyField = "order_number", preReadBody = preReadBody)
        }
        path == "/rest/v1/order_items" -> sendJson(ex, 200, "[]")
        path == "/rest/v1/notifications" -> sendJson(ex, 200, "[]")
        path == "/rest/v1/return_exchange_requests" -> sendJson(ex, 200, "[]")
        path == "/rest/v1/account_deletion_requests" -> sendJson(ex, 200, "[]")
        path == "/rest/v1/product_reviews" -> sendJson(ex, 200, "[]")
        path == "/rest/v1/customer_profiles" -> sendJson(ex, 200, "[]")
        else -> sendJson(ex, 404, """{"code":"PGRST205","message":"Table not found: $path"}""")
      }
    }

    httpServer.createContext("/functions/v1/auto-migrate-sync") { ex ->
      if (!enableAutoMigrateEdgeFunction) {
        sendJson(ex, 404, """{"message":"Function not found"}""")
        return@createContext
      }
      val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
      val reqJson = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
      val action = reqJson.optString("action", "auto_heal")

      if (action == "auto_heal" || action == "heal") {
        simulateMissingFlashSalesTable = false
        simulateLegacyBannersSchema = false
        simulateBannersRls42501 = false
      }

      val nowMs = System.currentTimeMillis()
      var updatedStatuses = 0
      remoteFlashSales.values.forEach { saleObj ->
        val manual = saleObj.optBoolean("is_manually_active", true)
        val startMs = saleObj.optLong("start_time_ms", 0L)
        val endMs = saleObj.optLong("end_time_ms", 0L)
        val computed = when {
          !manual -> "paused"
          nowMs < startMs -> "upcoming"
          nowMs > endMs -> "expired"
          else -> "active"
        }
        if (saleObj.optString("status") != computed) {
          saleObj.put("status", computed)
          updatedStatuses++
        }
      }

      val resp = JSONObject()
        .put("ok", true)
        .put("migrated", true)
        .put("schema_reloaded", true)
        .put("updated_flash_sales", updatedStatuses)
        .put("message", "Automatic server migration & status sync completed ($action)")
      sendJson(ex, 200, resp.toString())
    }
  }

  private fun handleCollection(
    ex: HttpExchange,
    store: ConcurrentHashMap<String, JSONObject>,
    keyField: String,
    preReadBody: String? = null
  ) {
    when (ex.requestMethod.uppercase()) {
      "GET" -> {
        val arr = JSONArray()
        store.values.forEach { arr.put(it) }
        sendJson(ex, 200, arr.toString())
      }

      "POST" -> {
        val body = preReadBody ?: ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
        val obj = JSONObject(body)
        val key = obj.optString(keyField).trim()
        if (key.isBlank()) {
          sendJson(ex, 400, """{"message":"Missing $keyField"}""")
          return
        }
        store[key] = obj
        sendJson(ex, 200, JSONArray().put(obj).toString())
      }

      "PATCH" -> {
        val body = preReadBody ?: ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
        val patchObj = JSONObject(body)
        val target = parseEqQueryParam(ex.requestURI.rawQuery.orEmpty(), keyField)
        if (target != null) {
          val existing = store[target] ?: JSONObject().put(keyField, target)
          val keys = patchObj.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            existing.put(k, patchObj.get(k))
          }
          store[target] = existing
          sendJson(ex, 200, JSONArray().put(existing).toString())
        } else {
          sendJson(ex, 200, "[]")
        }
      }

      "DELETE" -> {
        val query = ex.requestURI.rawQuery.orEmpty()
        val target = parseEqQueryParam(query, keyField)
        if (target != null) {
          store.remove(target)
        }
        sendJson(ex, 200, "[]")
      }

      else -> sendJson(ex, 405, """{"message":"Method not allowed"}""")
    }
  }

  private fun handleSettings(ex: HttpExchange) {
    when (ex.requestMethod.uppercase()) {
      "GET" -> {
        val arr = JSONArray()
        remoteSettings?.let { arr.put(it) }
        sendJson(ex, 200, arr.toString())
      }

      "POST" -> {
        val body = ex.requestBody.readBytes().toString(StandardCharsets.UTF_8)
        remoteSettings = JSONObject(body)
        sendJson(ex, 200, JSONArray().put(remoteSettings).toString())
      }

      else -> sendJson(ex, 405, """{"message":"Method not allowed"}""")
    }
  }

  private fun parseEqQueryParam(rawQuery: String, field: String): String? {
    val prefix = "$field=eq."
    for (part in rawQuery.split("&")) {
      if (part.startsWith(prefix)) {
        return Uri.decode(part.removePrefix(prefix))
      }
    }
    return null
  }

  private fun sendJson(ex: HttpExchange, status: Int, json: String) {
    val bytes = json.toByteArray(StandardCharsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json")
    ex.sendResponseHeaders(status, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
  }

  @Test
  fun freshDatabaseInitialization_seedsNoDemoCatalogBannersCouponsFlashSalesOrOrders() = runBlocking {
    val freshDb = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      DatabaseInitializer.seedDatabase(freshDb)

      assertEquals(0, freshDb.productDao().getAllProductsAdminSyncCompat().size)
      assertEquals(0, freshDb.categoryDao().getAllCategoriesSync().size)
      assertEquals(0, freshDb.bannerDao().getAllBannersSync().size)
      assertEquals(0, freshDb.couponDao().getAllCouponsAdmin().first().size)
      assertEquals(0, freshDb.flashSaleDao().getAllFlashSalesSync().size)
      assertEquals(0, freshDb.orderDao().getAllOrders().first().size)

      // Essential infrastructure records still exist cleanly
      assertNotNull(freshDb.userDao().getUserByUsername("arshad_admin"))
      assertTrue(freshDb.courierDao().getCourierCount() > 0)
      assertNotNull(freshDb.settingsDao().getSettingsSync())
    } finally {
      freshDb.close()
    }
  }

  @Test
  fun adminCrudWritesTwoWayToCentralSupabase_andSyncsIdenticallyToCustomerDevice() = runBlocking {
    // 1. Admin creates a category, banner, coupon, 2 new products (id = 0L -> no PK collision), flash sale, and delivery settings
    val categoryRes = adminRepo.saveCategory(
      Category(
        id = "festive",
        name = "Festive Edit",
        slug = "festive",
        imageResName = "https://cdn.example.com/festive.jpg",
        sortOrder = 1,
        isActive = true
      ),
      adminUser
    )
    assertTrue(categoryRes.isSuccess)

    val prod1Res = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-royal-kurta",
        name = "Royal Cotton Kurta",
        slug = "royal-cotton-kurta",
        description = "Handcrafted cotton",
        shortDescription = "Premium cotton kurta",
        categoryId = "festive",
        sku = "AC-101",
        images = listOf("https://cdn.example.com/kurta.jpg"),
        price = 5000.0,
        stock = 20,
        isFeatured = true,
        isActive = true
      ),
      adminUser
    )
    assertTrue(prod1Res.isSuccess)
    val adminProd1Id = prod1Res.getOrThrow()

    val prod2Res = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-draft-shawl",
        name = "Unreleased Shawl Draft",
        slug = "unreleased-shawl-draft",
        description = "Draft item",
        shortDescription = "Draft",
        categoryId = "festive",
        sku = "AC-102",
        images = emptyList(),
        price = 8000.0,
        stock = 5,
        isActive = false
      ),
      adminUser
    )
    assertTrue(prod2Res.isSuccess)
    val adminProd2Id = prod2Res.getOrThrow()
    assertTrue("Multiple newly created products must receive distinct Room IDs", adminProd1Id != adminProd2Id)

    val bannerRes = adminRepo.saveBanner(
      HomeBanner(
        id = 0L,
        remoteId = "banner-eid-1",
        title = "Eid Luxe Arrivals",
        subtitle = "Shop Festive Edit",
        buttonText = "Explore",
        targetCategory = "festive",
        imageResName = "https://cdn.example.com/banner.jpg",
        sortOrder = 1,
        isActive = true
      ),
      adminUser
    )
    assertTrue(bannerRes.isSuccess)

    val couponRes = adminRepo.saveCoupon(
      Coupon(
        code = "EID20",
        discountType = DiscountType.PERCENTAGE,
        discountValue = 20.0,
        minOrderAmount = 2000.0,
        maxDiscount = 1500.0,
        expiryDate = "31 Dec 2026",
        usageLimit = 100,
        isActive = true
      ),
      adminUser
    )
    assertTrue(couponRes.isSuccess)

    val now = System.currentTimeMillis()
    val flashSaleRes = adminRepo.saveFlashSale(
      FlashSale(
        remoteId = "flash-eid-1",
        title = "Eid Midnight Flash",
        startTimeMs = now - 60_000L,
        endTimeMs = now + 3_600_000L,
        isManuallyActive = true,
        items = listOf(
          FlashSaleItem(
            productId = adminProd1Id,
            productSupabaseId = "prod-royal-kurta",
            productName = "Royal Cotton Kurta",
            originalPrice = 5000.0,
            discountPercent = 30,
            salePrice = 3500.0
          )
        )
      ),
      adminUser
    )
    assertTrue(flashSaleRes.isSuccess)

    val settingsRes = adminRepo.updateSettings(
      AppSettings(
        whatsappNumber = "03413399629",
        supportEmail = "info@arshadcollection.store",
        currencySymbol = "PKR",
        defaultDeliveryFee = 250.0,
        freeDeliveryThreshold = 4500.0,
        isFreeDeliveryEnabled = true,
        freeDeliveryProgressMessage = "Spend {amount} more for FREE Delivery!",
        freeDeliveryUnlockedMessage = "FREE Delivery Unlocked!"
      ),
      adminUser
    )
    assertTrue(settingsRes.isSuccess)

    // 2. Customer device syncs Products & Categories from Supabase + Banners, Flash Sales & Settings from Firebase Firestore
    val customerSync = customerRepo.syncAllFromSupabase(force = true)
    assertTrue("Customer sync should succeed: ${customerSync.exceptionOrNull()}", customerSync.isSuccess)
    assertEquals(2, customerSync.getOrThrow())

    val deadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < deadline &&
      (customerRepo.activeBanners.first().isEmpty() ||
        customerRepo.allFlashSales.first().isEmpty() ||
        customerRepo.appSettings.first().freeDeliveryThreshold != 4500.0)
    ) {
      kotlinx.coroutines.delay(30L)
    }

    // Active catalog exposes ONLY published products with live Flash Sale pricing resolved by supabaseId
    val customerActive = customerRepo.allActiveProducts.first()
    assertEquals(1, customerActive.size)
    assertEquals("Royal Cotton Kurta", customerActive[0].name)
    assertEquals(3500.0, customerActive[0].currentPrice, 0.01)

    // Admin view on any synced device still mirrors both published and draft records
    val syncedAdminProducts = customerRepo.allProductsAdmin.first()
    assertEquals(2, syncedAdminProducts.size)

    val syncedCategories = customerRepo.allCategories.first()
    assertEquals(1, syncedCategories.size)
    assertEquals("Festive Edit", syncedCategories[0].name)

    val syncedBanners = customerRepo.activeBanners.first()
    assertEquals(1, syncedBanners.size)
    assertEquals("Eid Luxe Arrivals", syncedBanners[0].title)

    val (couponValid, couponDiscount) = customerRepo.validateCoupon("EID20", 3000.0)
    assertTrue(couponValid)
    assertEquals(600.0, couponDiscount, 0.01)

    val syncedSettings = customerRepo.appSettings.first()
    assertEquals(4500.0, syncedSettings.freeDeliveryThreshold, 0.01)
    assertEquals(250.0, syncedSettings.defaultDeliveryFee, 0.01)
    assertEquals("Spend {amount} more for FREE Delivery!", syncedSettings.freeDeliveryProgressMessage)
    assertTrue(syncedSettings.isFreeDeliveryEnabled)
  }

  @Test
  fun websiteDirectEditsAndDeletesOnSupabase_reconcileAcrossDevicesWithoutLeftovers() = runBlocking {
    // Seed initial remote state from "Website" (Products & Categories live on Supabase)
    remoteCategories["women"] = JSONObject()
      .put("id", "women")
      .put("name", "Women Luxury")
      .put("slug", "women")
      .put("sort_order", 1)
      .put("is_active", true)

    remoteProducts["web-prod-1"] = JSONObject()
      .put("id", "web-prod-1")
      .put("name", "Embroidered Lawn 3PC")
      .put("slug", "embroidered-lawn-3pc")
      .put("category_id", "women")
      .put("price", 6000.0)
      .put("stock", 15)
      .put("is_active", true)

    remoteProducts["web-prod-2"] = JSONObject()
      .put("id", "web-prod-2")
      .put("name", "Temporary Scarf")
      .put("slug", "temporary-scarf")
      .put("category_id", "women")
      .put("price", 1200.0)
      .put("stock", 10)
      .put("is_active", true)

    // Seed Android-only Banner, Coupon & Settings in Firebase Firestore
    sharedFirebase.upsertBanner(
      HomeBanner(
        remoteId = "app-banner-1",
        title = "Android App Summer Hero",
        subtitle = "Fresh Arrivals",
        buttonText = "Shop Now",
        targetCategory = "women",
        imageResName = "https://cdn.example.com/app-banner.jpg",
        isActive = true
      )
    )
    sharedFirebase.upsertCoupon(
      Coupon(code = "APP10", discountType = DiscountType.PERCENTAGE, discountValue = 10.0, isActive = true)
    )
    sharedFirebase.upsertAppSettings(
      AppSettings(defaultDeliveryFee = 300.0, freeDeliveryThreshold = 3000.0, isFreeDeliveryEnabled = false)
    )

    // First sync onto Customer device
    assertTrue(customerRepo.syncAllFromSupabase(force = true).isSuccess)
    assertEquals(2, customerRepo.allActiveProducts.first().size)
    val syncDeadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < syncDeadline &&
      (customerRepo.activeBanners.first().isEmpty() || customerRepo.appSettings.first().isFreeDeliveryEnabled)
    ) {
      kotlinx.coroutines.delay(30L)
    }
    assertEquals(1, customerRepo.activeBanners.first().size)

    // Website updates web-prod-1 price & deletes web-prod-2 on Supabase (without affecting Firebase collections)
    remoteProducts["web-prod-1"]!!.put("price", 5400.0).put("name", "Embroidered Lawn 3PC (Updated)")
    remoteProducts.remove("web-prod-2")

    // Re-sync reconciles Website catalog additions/updates/deletions cleanly while preserving Android-only Firestore state
    assertTrue(customerRepo.syncAllFromSupabase(force = true).isSuccess)

    val reconciledProducts = customerRepo.allActiveProducts.first()
    assertEquals(1, reconciledProducts.size)
    assertEquals("Embroidered Lawn 3PC (Updated)", reconciledProducts[0].name)
    assertEquals(5400.0, reconciledProducts[0].price, 0.01)

    // Deleting Banner & Coupon on Firebase reconciles immediately to Customer device
    sharedFirebase.removeRemoteBannerDirectly("app-banner-1")
    sharedFirebase.removeRemoteCouponDirectly("APP10")
    val delDeadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < delDeadline && customerRepo.activeBanners.first().isNotEmpty()) {
      kotlinx.coroutines.delay(30L)
    }
    assertEquals(0, customerRepo.activeBanners.first().size)
    assertFalse(customerRepo.validateCoupon("APP10", 5000.0).first)

    val updatedSettings = customerRepo.appSettings.first()
    assertFalse(updatedSettings.isFreeDeliveryEnabled)
    assertEquals(300.0, updatedSettings.defaultDeliveryFee, 0.01)
    assertEquals(
      300.0,
      DeliveryCalculator.computeBaseDeliveryFee(subtotal = 10_000.0, settings = updatedSettings),
      0.01
    )
  }

  @Test
  fun serverErrorDuringSync_preservesExistingLocalCatalogCache() = runBlocking {
    remoteCategories["men"] = JSONObject()
      .put("id", "men")
      .put("name", "Men's Wear")
      .put("slug", "men")
      .put("is_active", true)

    remoteProducts["cached-1"] = JSONObject()
      .put("id", "cached-1")
      .put("name", "Boski Kameez Shalwar")
      .put("slug", "boski-kameez-shalwar")
      .put("category_id", "men")
      .put("price", 9500.0)
      .put("stock", 12)
      .put("is_active", true)

    assertTrue(customerRepo.syncAllFromSupabase(force = true).isSuccess)
    assertEquals(1, customerRepo.allActiveProducts.first().size)

    // Simulate central backend outage (HTTP 500)
    forcedErrorCode.set(500)
    val failedSync = customerRepo.syncAllFromSupabase(force = true)
    assertTrue(failedSync.isFailure)

    // Previously synced local catalog & category cache MUST remain intact
    val cachedProducts = customerRepo.allActiveProducts.first()
    assertEquals(1, cachedProducts.size)
    assertEquals("Boski Kameez Shalwar", cachedProducts[0].name)
    assertEquals(1, customerRepo.allCategories.first().size)

    // Simulate cached egress quota exceedance (HTTP 402)
    forcedErrorCode.set(402)
    customerRepo.syncAllFromSupabase(force = true)
    assertEquals(1, customerRepo.allActiveProducts.first().size)
  }

  @Test
  fun flashSalesAreExclusiveToFirebaseFirestore_andTwoCustomerDevicesConvergeInRealtime() = runBlocking {
    val now = System.currentTimeMillis()
    val prodId = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-bridal-1",
        name = "Bridal Gharara",
        slug = "bridal-gharara",
        description = "Luxury embroidered bridal gharara",
        shortDescription = "Bridal Gharara",
        categoryId = "women",
        sku = "AC-BG-01",
        price = 12000.0,
        stock = 5,
        isActive = true
      ),
      adminUser
    ).getOrThrow()

    // Even if Supabase flash_sales is missing, Android Flash Sales save directly to Firebase Firestore cleanly
    simulateMissingFlashSalesTable = true
    val savedFlash = adminRepo.saveFlashSale(
      FlashSale(
        remoteId = "fs-1",
        title = "Weekend Flash",
        startTimeMs = now - 60_000L,
        endTimeMs = now + 3_600_000L,
        isManuallyActive = true,
        items = listOf(
          FlashSaleItem(
            productId = prodId,
            productSupabaseId = "prod-bridal-1",
            productName = "Bridal Gharara",
            originalPrice = 12000.0,
            discountPercent = 25,
            salePrice = 9000.0
          )
        )
      ),
      adminUser
    )
    assertTrue("Flash Sale must persist via Firebase Firestore without touching Supabase: ${savedFlash.exceptionOrNull()}", savedFlash.isSuccess)
    assertTrue("Supabase flash_sales table must remain untouched", remoteFlashSales.isEmpty())

    // Two separate customer devices sync catalog from Supabase and observe Flash Sale from Firebase
    val device2Db = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    val device2Repo = ArshadRepository(device2Db, context, firebaseDataSourceOverride = sharedFirebase)
    try {
      assertTrue(customerRepo.syncAllFromSupabase(force = true).isSuccess)
      assertTrue(device2Repo.syncAllFromSupabase(force = true).isSuccess)

      val deadline = System.currentTimeMillis() + 3000L
      while (System.currentTimeMillis() < deadline &&
        (customerRepo.allFlashSales.first().isEmpty() || device2Repo.allFlashSales.first().isEmpty())
      ) {
        kotlinx.coroutines.delay(30L)
      }

      val dev1Products = customerRepo.allActiveProducts.first()
      val dev2Products = device2Repo.allActiveProducts.first()
      assertEquals(1, dev1Products.size)
      assertEquals(1, dev2Products.size)
      assertEquals(dev1Products[0].name, dev2Products[0].name)
      assertEquals(9000.0, dev1Products[0].currentPrice, 0.01)
      assertEquals(9000.0, dev2Products[0].currentPrice, 0.01)
    } finally {
      device2Repo.disconnectRealtimeAndJoin()
      device2Db.close()
    }
  }

  @Test
  fun bannersCouponsAndSettingsWriteOnlyToFirebase_withoutTouchingWebsiteSupabaseTables() = runBlocking {
    val saveBannerRes = adminRepo.saveBanner(
      HomeBanner(
        remoteId = "banner-fb-only",
        title = "Android App Exclusive Banner",
        subtitle = "Up to 25% OFF",
        buttonText = "Shop Collection",
        targetCategory = "women",
        imageResName = "https://cdn.arshadcollection.store/banners/eid.jpg",
        sortOrder = 2,
        isActive = true
      ),
      adminUser
    )
    assertTrue(saveBannerRes.isSuccess)
    assertTrue("Website Supabase banners table must NOT be modified by Android admin", remoteBanners.isEmpty())

    val saveCouponRes = adminRepo.saveCoupon(
      Coupon(code = "ANDROID500", discountType = DiscountType.FIXED, discountValue = 500.0, isActive = true),
      adminUser
    )
    assertTrue(saveCouponRes.isSuccess)
    assertTrue("Website Supabase coupons table must NOT be modified by Android admin", remoteCoupons.isEmpty())

    val saveSettingsRes = adminRepo.updateSettings(
      AppSettings(defaultDeliveryFee = 220.0, freeDeliveryThreshold = 5000.0, isFreeDeliveryEnabled = true),
      adminUser
    )
    assertTrue(saveSettingsRes.isSuccess)
    assertTrue("Website Supabase store_settings table must NOT be modified by Android admin", remoteSettings == null)

    val deadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < deadline && customerRepo.activeBanners.first().isEmpty()) {
      kotlinx.coroutines.delay(30L)
    }
    assertEquals(1, customerRepo.activeBanners.first().size)
    assertEquals("Android App Exclusive Banner", customerRepo.activeBanners.first()[0].title)
  }

  @Test
  fun automaticFlashSaleStatusTransitions_upcomingActiveExpiredAndPaused() = runBlocking {
    val prodId = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-window-test",
        name = "Chiffon Formal Dress",
        slug = "chiffon-formal-dress",
        description = "Luxury chiffon",
        shortDescription = "Chiffon",
        categoryId = "women",
        sku = "AC-CF-01",
        price = 8_000.0,
        stock = 10,
        isActive = true
      ),
      adminUser
    ).getOrThrow()

    val base = System.currentTimeMillis() - 120_000L
    val sale = FlashSale(
      remoteId = "flash-window-1",
      title = "Timed Status Sale",
      startTimeMs = base + 10_000L,
      endTimeMs = base + 50_000L,
      isManuallyActive = true,
      items = listOf(
        FlashSaleItem(
          productId = prodId,
          productSupabaseId = "prod-window-test",
          productName = "Chiffon Formal Dress",
          originalPrice = 8_000.0,
          discountPercent = 25,
          salePrice = 6_000.0
        )
      )
    )
    assertTrue(adminRepo.saveFlashSale(sale, adminUser).isSuccess)

    // 1. Before start -> UPCOMING, regular price applies
    assertEquals(FlashSaleStatus.UPCOMING, sale.statusAt(base))
    adminRepo.refreshActiveFlashSaleWindow(base)
    assertEquals(8_000.0, adminRepo.allActiveProducts.first().first().currentPrice, 0.01)

    // 2. Inside window -> ACTIVE, Flash Sale price applies
    assertEquals(FlashSaleStatus.ACTIVE, sale.statusAt(base + 20_000L))
    adminRepo.refreshActiveFlashSaleWindow(base + 20_000L)
    assertEquals(6_000.0, adminRepo.allActiveProducts.first().first().currentPrice, 0.01)

    // 3. Past endTimeMs -> EXPIRED, automatically reverts to regular price
    assertEquals(FlashSaleStatus.EXPIRED, sale.statusAt(base + 60_000L))
    adminRepo.refreshActiveFlashSaleWindow(base + 60_000L)
    assertEquals(8_000.0, adminRepo.allActiveProducts.first().first().currentPrice, 0.01)
  }

  @Test
  fun publishableKeyOpenApi401_fallsBackToPostgrestColumnProbesAndDetectsMissingFlashSalesAndBannerColumns() = runBlocking {
    // Reproduces live production sb_publishable_* HTTP 401 on /rest/v1/ OpenAPI spec
    simulatePublishableOpenApi401 = true
    simulateMissingFlashSalesTable = true
    simulateLegacyBannersSchema = true
    enableAutoMigrateEdgeFunction = false

    val report = adminRepo.verifyLiveBackendSchema().getOrThrow()
    assertTrue("REST tables should still verify as reachable when OpenAPI returns publishable 401", report.openApiReachable)
    assertEquals("", report.openApiError)
    assertTrue(report.migrationRequired)

    val flashResult = report.tableResults.first { it.tableName == "flash_sales" }
    assertFalse(flashResult.existsInSchemaCache)
    assertEquals("PGRST205", flashResult.errorCode)

    val bannerResult = report.tableResults.first { it.tableName == "banners" }
    assertTrue(bannerResult.existsInSchemaCache)
    assertTrue(
      "Missing button_text column must be detected even under sb_publishable_* OpenAPI 401",
      "button_text" in bannerResult.missingColumns
    )
    assertTrue(
      "Missing sort_order column must be detected even under sb_publishable_* OpenAPI 401",
      "sort_order" in bannerResult.missingColumns
    )
  }

  @Test
  fun crossPlatformSchemaAliases_salePriceSiteSettingsAndOrderPatchPgrst204() = runBlocking {
    // 1. Product upsert falls back from sale_price -> discount_price cleanly
    simulateLegacyProductsDiscountPriceOnly = true
    val savedProductId = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-alias-1",
        name = "Lawn 3PC Printed Suit",
        slug = "lawn-3pc-printed-suit",
        description = "Summer lawn",
        shortDescription = "3PC Lawn",
        categoryId = "women",
        sku = "AC-LN-01",
        price = 4_500.0,
        salePrice = 3_600.0,
        stock = 12,
        isActive = true
      ),
      adminUser
    ).getOrThrow()
    assertTrue(savedProductId > 0L)
    assertEquals(3_600.0, remoteProducts["prod-alias-1"]!!.optDouble("discount_price"), 0.01)

    // 2. Settings fetch falls back cleanly to website site_settings when store_settings is missing
    simulateMissingStoreSettingsUseSiteSettings = true
    remoteSiteSettings = JSONObject()
      .put("key", "general")
      .put(
        "value",
        JSONObject()
          .put("whatsapp", "03001234567")
          .put("email", "support@arshadcollection.store")
          .put("tagline", "Crafted Elegance")
      )
    val fetchedSettings = adminRepo.supabaseClient!!.fetchStoreSettings().getOrThrow()
    assertNotNull(fetchedSettings)
    assertEquals("03001234567", fetchedSettings!!.whatsappNumber)
    assertEquals("Crafted Elegance", fetchedSettings.tagline)

    // 3. Order save & update self-heal incremental PGRST204 column differences
    simulateLegacyOrdersSchema = true
    val testOrder = CustomerOrder(
      orderNumber = "AC-261118-TEST01",
      customerName = "Amina Tariq",
      phone = "03009998877",
      email = "amina@example.com",
      shippingAddress = "House 12, Block B",
      city = "Karachi",
      area = "Clifton",
      items = listOf(OrderItem(productId = savedProductId, productName = "Lawn 3PC Printed Suit", sku = "AC-LN-01", quantity = 1, unitPrice = 3_600.0)),
      subtotal = 3_600.0,
      deliveryFee = 200.0,
      total = 3_800.0,
      orderStatus = OrderStatus.PENDING
    )
    val saveOrderRes = adminRepo.supabaseClient!!.saveOrder(testOrder)
    assertTrue("saveOrder should self-heal incremental PGRST204: ${saveOrderRes.exceptionOrNull()?.message}", saveOrderRes.isSuccess)
    assertNotNull(remoteOrders["AC-261118-TEST01"])

    val patchOrderRes = adminRepo.supabaseClient!!.updateOrder(
      testOrder.copy(orderStatus = OrderStatus.SHIPPED, courier = "TCS", trackingNumber = "TCS-998811")
    )
    assertTrue("updateOrder should self-heal incremental PGRST204 via PATCH: ${patchOrderRes.exceptionOrNull()?.message}", patchOrderRes.isSuccess)
    assertEquals("shipped", remoteOrders["AC-261118-TEST01"]?.optString("status"))
    assertEquals("TCS-998811", remoteOrders["AC-261118-TEST01"]?.optString("tracking_number"))
  }

  @Test
  fun publishableKeyOpenApi401_preservesAllProductAndCategoryColumnsOnSave() = runBlocking {
    // Regression test: when /rest/v1/ returns 401 (sb_publishable_*), probeSchemaViaPostgrestBlocking
    // must NOT cache a partial column list that strips valid website-synced columns on save.
    simulatePublishableOpenApi401 = true

    val schemaReport = adminRepo.verifyLiveBackendSchema().getOrThrow()
    assertTrue(schemaReport.openApiReachable)

    val catRes = adminRepo.saveCategory(
      Category(
        id = "luxury-lawn",
        name = "Luxury Lawn",
        slug = "luxury-lawn",
        imageResName = "https://cdn.example.com/luxury-lawn.jpg",
        subcategories = listOf("3PC Unstitched", "2PC Pret"),
        sortOrder = 4,
        isActive = true
      ),
      adminUser
    )
    assertTrue(catRes.isSuccess)
    val storedCat = remoteCategories["luxury-lawn"]
    assertNotNull(storedCat)
    assertTrue(
      "subcategories must not be stripped under sb_publishable_* 401 fallback",
      storedCat!!.has("subcategories")
    )

    val prodRes = adminRepo.saveProduct(
      Product(
        id = 0L,
        supabaseId = "prod-publishable-full",
        name = "Maharani Chiffon 3PC",
        slug = "maharani-chiffon-3pc",
        description = "Hand-embellished pure crinkle chiffon 3-piece ensemble.",
        shortDescription = "Pure crinkle chiffon",
        categoryId = "luxury-lawn",
        sku = "AC-MC-401",
        sizes = listOf("S", "M", "L"),
        colors = listOf("Emerald", "Gold"),
        price = 14_500.0,
        salePrice = 11_900.0,
        stock = 9,
        isFeatured = true,
        isActive = true
      ),
      adminUser
    )
    assertTrue(prodRes.isSuccess)
    val storedProd = remoteProducts["prod-publishable-full"]
    assertNotNull(storedProd)
    assertEquals("Hand-embellished pure crinkle chiffon 3-piece ensemble.", storedProd!!.optString("description"))
    assertEquals("Pure crinkle chiffon", storedProd.optString("short_description"))
    assertEquals("AC-MC-401", storedProd.optString("sku"))
    assertEquals(11_900.0, storedProd.optDouble("sale_price"), 0.01)
    assertTrue(storedProd.optBoolean("is_featured"))
    assertTrue(storedProd.has("sizes"))
    assertTrue(storedProd.has("colors"))
  }

  @Test
  fun migrationSqlScripts_preserveWebsiteProductsCategoriesPoliciesAndSafeOrderSchema() {
    val repoRoot = generateSequence(java.io.File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
      .firstOrNull { dir -> java.io.File(dir, "supabase/migrations").isDirectory }
    assertNotNull("Workspace root containing supabase/migrations should be discoverable", repoRoot)

    val scripts = listOf(
      "SupabaseMigrationSql.CENTRAL_SYNC_SQL" to SupabaseMigrationSql.CENTRAL_SYNC_SQL,
      "20261116_central_catalog_sync.sql" to java.io.File(repoRoot, "supabase/migrations/20261116_central_catalog_sync.sql").readText(),
      "20261118_repair_flash_sales_banners_and_functions.sql" to java.io.File(repoRoot, "supabase/migrations/20261118_repair_flash_sales_banners_and_functions.sql").readText(),
      "auto-migrate-sync/index.ts" to java.io.File(repoRoot, "supabase/functions/auto-migrate-sync/index.ts").readText()
    )

    scripts.forEach { (name, sql) ->
      assertFalse(
        "$name must NEVER bulk-drop existing website RLS policies on products or categories",
        sql.contains("tablename IN ('products', 'categories')") ||
          sql.contains("tablename IN ('products','categories')")
      )
      assertFalse(
        "$name must NOT declare order_items.order_id BIGINT REFERENCES public.orders(id)",
        sql.contains("BIGINT REFERENCES public.orders(id)")
      )
      assertTrue(
        "$name must guard ALTER PUBLICATION supabase_realtime for puballtables=FALSE",
        sql.contains("puballtables = FALSE")
      )
      assertTrue(
        "$name must define flash_sales table to eliminate PGRST205",
        sql.contains("CREATE TABLE IF NOT EXISTS public.flash_sales")
      )
      assertTrue(
        "$name must reload PostgREST schema cache",
        sql.contains("NOTIFY pgrst, 'reload schema'")
      )
    }
  }

  @Test
  fun firebaseTelemetryManager_detectsConfiguredGoogleServicesJsonAndInitializesSafely() {
    com.example.util.FirebaseTelemetryManager.initialize(context)
    val status = com.example.util.FirebaseTelemetryManager.getStatus(context)
    assertTrue("Provisioned app with google-services.json should report isFirebaseConfigured=true", status.isFirebaseConfigured)

    val sampleProduct = Product(
      id = 42L,
      supabaseId = "prod-fb-test",
      name = "Telemetry Velvet Shawl",
      slug = "telemetry-velvet-shawl",
      description = "Handcrafted velvet shawl",
      shortDescription = "Velvet shawl",
      categoryId = "women",
      sku = "AC-FB-01",
      price = 7_500.0,
      stock = 4,
      isActive = true
    )

    val trace = com.example.util.FirebaseTelemetryManager.startTrace(context, "test_sync_trace")
    com.example.util.FirebaseTelemetryManager.logScreenView(context, "home")
    com.example.util.FirebaseTelemetryManager.logProductView(context, sampleProduct)
    com.example.util.FirebaseTelemetryManager.logAddToCart(context, sampleProduct, 2)
    com.example.util.FirebaseTelemetryManager.logBeginCheckout(context, 15_000.0, 2)
    com.example.util.FirebaseTelemetryManager.logPurchase(context, "AC-TEST-99", 15_000.0)
    com.example.util.FirebaseTelemetryManager.logSearch(context, "velvet shawl")
    com.example.util.FirebaseTelemetryManager.recordNonFatal(context, "test_tag", IllegalStateException("non-fatal check"))
    com.example.util.FirebaseTelemetryManager.stopTrace(trace, "outcome", "success")
  }

  @Test
  fun edgeFunctionsEnforceIndependentAuthWhenVerifyJwtIsFalse() {
    val repoRoot = generateSequence(java.io.File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
      .firstOrNull { dir -> java.io.File(dir, "supabase/functions").isDirectory }
    assertNotNull(repoRoot)

    val autoMigrateTs = java.io.File(repoRoot, "supabase/functions/auto-migrate-sync/index.ts").readText()
    assertTrue(autoMigrateTs.contains("verifyAdminAuth(req, supabaseAdmin, serviceRoleKey, allowDeploySecret)"))
    assertTrue(autoMigrateTs.contains("AUTO_MIGRATE_DEPLOY_SECRET"))
    assertTrue(autoMigrateTs.contains("supabaseAdmin.auth.getUser(token)"))
    assertTrue(autoMigrateTs.contains("constantTimeEqual"))

    val pushTs = java.io.File(repoRoot, "supabase/functions/send-push-notification/index.ts").readText()
    assertTrue(pushTs.contains("authorizePushDispatch(req, supabase, serviceRoleKey)"))
    assertTrue(pushTs.contains("AUTO_MIGRATE_DEPLOY_SECRET"))
    assertTrue(pushTs.contains("supabaseAdmin.auth.getUser(token)"))
    assertTrue(pushTs.contains("constantTimeEqual"))

    val bridgeTs = java.io.File(repoRoot, "supabase/functions/firebase-auth-bridge/index.ts").readText()
    assertTrue(bridgeTs.contains("supabaseAdmin.auth.getUser(token)"))
    assertTrue(bridgeTs.contains("FIREBASE_SERVICE_ACCOUNT_JSON"))
    assertTrue(bridgeTs.contains("isAdmin"))

    val workflowYml = java.io.File(repoRoot, ".github/workflows/supabase-deploy.yml").readText()
    assertTrue(workflowYml.contains("mqpssfovovuhfkqhytpg"))
    assertTrue(workflowYml.contains("supabase db push"))
    assertTrue(workflowYml.contains("auto-migrate-sync"))
    assertTrue(workflowYml.contains("send-push-notification"))
    assertTrue(workflowYml.contains("x-deploy-secret"))
  }
}
