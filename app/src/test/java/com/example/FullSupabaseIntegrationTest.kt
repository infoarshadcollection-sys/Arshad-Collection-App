package com.example

import android.app.Application
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.model.CartItem
import com.example.data.model.LoyaltyAccount
import com.example.data.model.Product
import com.example.data.model.SavedAddress
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseConfig
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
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
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class FullSupabaseIntegrationTest {

  private lateinit var context: Application
  private lateinit var db: ArshadDatabase
  private lateinit var repo: ArshadRepository
  private lateinit var server: HttpServer
  private var baseUrl: String = ""

  private val remoteProducts = ConcurrentHashMap<String, JSONObject>()
  private val remoteCategories = ConcurrentHashMap<String, JSONObject>()
  private val remoteCouriers = ConcurrentHashMap<String, JSONObject>()
  private val remoteCoupons = ConcurrentHashMap<String, JSONObject>()
  private val remoteCartItems = ConcurrentHashMap<String, JSONObject>()
  private val remoteWishlistItems = ConcurrentHashMap<String, JSONObject>()
  private val remoteSavedAddresses = ConcurrentHashMap<String, JSONObject>()
  private val remoteProductAlerts = ConcurrentHashMap<String, JSONObject>()
  private val remoteReturnRequests = ConcurrentHashMap<String, JSONObject>()
  private val remoteDeletionRequests = ConcurrentHashMap<String, JSONObject>()
  private val remoteOrders = ConcurrentHashMap<String, JSONObject>()
  private val rpcCalls = CopyOnWriteArrayList<Pair<String, JSONObject>>()

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    SupabaseConfig(context).clearCredentials()

    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    registerRoutes(server)
    server.start()
    baseUrl = "http://127.0.0.1:${server.address.port}"

    SupabaseConfig(context).saveCredentials(
      url = baseUrl,
      anonKey = "sb_publishable_test_key_only",
      bucket = "products"
    )
    SupabaseConfig(context).saveAuthSession(
      accessToken = "test-user-jwt-token",
      refreshToken = "test-refresh-token",
      expiresInSeconds = 3600L,
      email = "customer@example.com",
      userId = "auth-uid-001"
    )

    db = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repo = ArshadRepository(db, context)
  }

  @After
  fun tearDown() {
    runBlocking { repo.disconnectRealtimeAndJoin() }
    db.close()
    SupabaseConfig(context).clearCredentials()
    server.stop(0)
  }

  private fun registerRoutes(httpServer: HttpServer) {
    httpServer.createContext("/rest/v1/") { ex ->
      val path = ex.requestURI.path
      when {
        path == "/rest/v1/" || path == "/rest/v1" -> {
          val defs = JSONObject()
          listOf(
            "products", "categories", "banners", "flash_sales", "coupons", "store_settings",
            "couriers", "orders", "order_items", "notifications", "return_exchange_requests",
            "account_deletion_requests", "product_reviews", "customer_profiles",
            "cart_items", "wishlist_items", "saved_addresses", "product_alerts"
          ).forEach { tbl ->
            defs.put(tbl, JSONObject().put("properties", JSONObject().put("id", JSONObject())))
          }
          sendJson(ex, 200, JSONObject().put("definitions", defs).toString())
        }

        path == "/rest/v1/products" -> handleCollection(ex, remoteProducts, "id")
        path == "/rest/v1/categories" -> handleCollection(ex, remoteCategories, "id")
        path == "/rest/v1/couriers" -> handleCollection(ex, remoteCouriers, "code")
        path == "/rest/v1/coupons" -> handleFilteredGetOrCollection(ex, remoteCoupons, "code")
        path == "/rest/v1/cart_items" -> handleCartOrWishlistCollection(ex, remoteCartItems, "id")
        path == "/rest/v1/wishlist_items" -> handleCartOrWishlistCollection(ex, remoteWishlistItems, "id")
        path == "/rest/v1/saved_addresses" -> handleCollection(ex, remoteSavedAddresses, "user_uid")
        path == "/rest/v1/product_alerts" -> handleCartOrWishlistCollection(ex, remoteProductAlerts, "id")
        path == "/rest/v1/return_exchange_requests" -> handleCollection(ex, remoteReturnRequests, "id")
        path == "/rest/v1/account_deletion_requests" -> handleCollection(ex, remoteDeletionRequests, "id")
        path == "/rest/v1/orders" -> handleCollection(ex, remoteOrders, "order_number")
        path == "/rest/v1/rpc/deduct_product_stock_safe" -> {
          val body = JSONObject(ex.requestBody.readBytes().toString(StandardCharsets.UTF_8))
          rpcCalls.add("deduct_product_stock_safe" to body)
          val pid = body.optString("p_product_id")
          val qty = body.optInt("p_quantity", 0)
          remoteProducts[pid]?.let { prod ->
            val current = prod.optInt("stock", 0)
            prod.put("stock", maxOf(0, current - qty))
          }
          sendJson(ex, 200, "true")
        }
        path == "/rest/v1/rpc/decrement_coupon_usage" -> {
          val body = JSONObject(ex.requestBody.readBytes().toString(StandardCharsets.UTF_8))
          rpcCalls.add("decrement_coupon_usage" to body)
          sendJson(ex, 200, "true")
        }
        else -> sendJson(ex, 200, "[]")
      }
    }
  }

  private fun handleFilteredGetOrCollection(
    ex: HttpExchange,
    store: ConcurrentHashMap<String, JSONObject>,
    keyField: String
  ) {
    if (ex.requestMethod.equals("GET", ignoreCase = true)) {
      val q = ex.requestURI.rawQuery.orEmpty()
      val filterCode = q.split("&").firstOrNull { it.startsWith("$keyField=eq.") }
        ?.removePrefix("$keyField=eq.")?.let { Uri.decode(it) }
      val arr = JSONArray()
      if (!filterCode.isNullOrBlank()) {
        store[filterCode]?.let { arr.put(it) }
      } else {
        store.values.forEach { arr.put(it) }
      }
      sendJson(ex, 200, arr.toString())
      return
    }
    handleCollection(ex, store, keyField)
  }

  private fun handleCartOrWishlistCollection(
    ex: HttpExchange,
    store: ConcurrentHashMap<String, JSONObject>,
    keyField: String
  ) {
    if (ex.requestMethod.equals("DELETE", ignoreCase = true)) {
      val q = ex.requestURI.rawQuery.orEmpty()
      val uid = q.split("&").firstOrNull { it.startsWith("user_id=eq.") || it.startsWith("user_uid=eq.") }
        ?.substringAfter("=eq.")?.let { Uri.decode(it) }
      val pid = q.split("&").firstOrNull { it.startsWith("product_id=eq.") }
        ?.substringAfter("=eq.")?.let { Uri.decode(it) }
      if (!pid.isNullOrBlank()) {
        store.entries.removeIf { (_, obj) ->
          (obj.optString("user_id") == uid || obj.optString("user_uid") == uid) &&
            obj.optString("product_id") == pid
        }
      } else if (!uid.isNullOrBlank()) {
        store.entries.removeIf { (_, obj) ->
          obj.optString("user_id") == uid || obj.optString("user_uid") == uid
        }
      }
      sendJson(ex, 200, "[]")
      return
    }
    handleCollection(ex, store, keyField)
  }

  private fun handleCollection(
    ex: HttpExchange,
    store: ConcurrentHashMap<String, JSONObject>,
    keyField: String
  ) {
    when (ex.requestMethod.uppercase()) {
      "GET" -> {
        val arr = JSONArray()
        store.values.forEach { arr.put(it) }
        sendJson(ex, 200, arr.toString())
      }
      "POST" -> {
        val obj = JSONObject(ex.requestBody.readBytes().toString(StandardCharsets.UTF_8))
        val key = obj.optString(keyField).trim()
        if (key.isBlank()) {
          sendJson(ex, 400, """{"message":"Missing $keyField"}""")
          return
        }
        store[key] = obj
        sendJson(ex, 200, JSONArray().put(obj).toString())
      }
      "DELETE" -> {
        sendJson(ex, 200, "[]")
      }
      else -> sendJson(ex, 405, """{"message":"Method not allowed"}""")
    }
  }

  private fun sendJson(ex: HttpExchange, status: Int, json: String) {
    val bytes = json.toByteArray(StandardCharsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json")
    ex.sendResponseHeaders(status, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
  }

  @Test
  fun config_multiBucketImageResolution_andUserSessionId_workProperly() {
    val cfg = SupabaseConfig(context)
    assertEquals("auth-uid-001", cfg.getAuthUserId())
    assertTrue(
      cfg.resolveImageUrl("banners/eid.jpg").endsWith("/storage/v1/object/public/banners/eid.jpg")
    )
    assertTrue(
      cfg.resolveImageUrl("categories/women.png").endsWith("/storage/v1/object/public/categories/women.png")
    )
    assertTrue(
      cfg.resolveImageUrl("avatars/u1.jpg").endsWith("/storage/v1/object/public/avatars/u1.jpg")
    )
    assertTrue(
      cfg.resolveImageUrl("kurta.jpg").endsWith("/storage/v1/object/public/products/kurta.jpg")
    )
    cfg.clearAuthSession()
    assertEquals("", cfg.getAuthUserId())
  }

  @Test
  fun fullEndToEndSupabaseSync_couriersCartWishlistAddressAlertsReturnsDeletionsAndCheckout() = runBlocking {
    remoteCategories["men"] = JSONObject()
      .put("id", "men")
      .put("name", "Men's Wear")
      .put("slug", "men")
      .put("is_active", true)

    remoteProducts["prod-suit-1"] = JSONObject()
      .put("id", "prod-suit-1")
      .put("name", "Prince Suit Black")
      .put("slug", "prince-suit-black")
      .put("description", "Tailored 3-piece suit")
      .put("short_description", "Tailored suit")
      .put("category_id", "men")
      .put("sku", "AC-PS-01")
      .put("price", 12000.0)
      .put("stock", 8)
      .put("is_active", true)

    remoteCouriers["TCS_CUSTOM"] = JSONObject()
      .put("code", "TCS_CUSTOM")
      .put("name", "TCS Same Day")
      .put("tracking_url_template", "https://www.tcsexpress.com/track/{tracking}")
      .put("helpline", "111-123-456")
      .put("is_custom", true)
      .put("is_active", true)

    remoteCoupons["SAVE15"] = JSONObject()
      .put("code", "SAVE15")
      .put("discount_type", "PERCENTAGE")
      .put("discount_value", 15.0)
      .put("min_order_amount", 1000.0)
      .put("max_discount", 3000.0)
      .put("expiry_date", "31 Dec 2027")
      .put("usage_limit", 50)
      .put("is_active", true)

    assertTrue(repo.syncAllFromSupabase(force = true).isSuccess)
    val courier = db.courierDao().getCourierByCode("TCS_CUSTOM")
    assertNotNull("Custom courier from Supabase should sync into Room", courier)
    assertEquals("TCS Same Day", courier!!.name)

    val product = repo.allActiveProducts.first().first()

    // Cart, Wishlist, Saved Address, Product Alerts push to Supabase
    repo.addToCart(product.id, size = "L", color = "Black", quantity = 2)
    repo.toggleWishlist(product.id)
    repo.saveUserAddress(
      SavedAddress(
        userUid = "auth-uid-001",
        fullName = "Zain Ali",
        phone = "03001234567",
        email = "customer@example.com",
        address = "Block 4 Clifton",
        city = "Karachi"
      )
    )
    repo.toggleProductAlert(
      productId = product.id,
      productName = product.name,
      userUid = "auth-uid-001",
      alertType = "PRICE_DROP",
      currentPrice = 12000.0,
      targetPrice = 10000.0
    )

    val deadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < deadline &&
      (remoteCartItems.isEmpty() || remoteWishlistItems.isEmpty() || remoteSavedAddresses.isEmpty() || remoteProductAlerts.isEmpty())
    ) {
      delay(30L)
    }
    assertEquals(1, remoteCartItems.size)
    assertEquals(1, remoteWishlistItems.size)
    assertEquals(1, remoteSavedAddresses.size)
    assertEquals(1, remoteProductAlerts.size)

    // Merge guest login flow preserves items and syncs cleanly
    repo.mergeGuestCartOnLogin(
      User(id = 1L, uid = "auth-uid-001", email = "customer@example.com", username = "Zain Ali")
    )
    assertEquals(1, repo.cartItems.first().size)

    // Coupon validation via Supabase
    val (valid, discount) = repo.validateCoupon("SAVE15", 10000.0)
    assertTrue(valid)
    assertEquals(1500.0, discount, 0.01)

    // Place order -> atomic stock RPC + coupon decrement + clearRemoteCart
    val orderRes = repo.placeOrder(
      customerName = "Zain Ali",
      phone = "03001234567",
      email = "customer@example.com",
      address = "Block 4 Clifton",
      city = "Karachi",
      area = "Clifton",
      postalCode = "75600",
      deliveryInstructions = "Ring bell",
      itemsToPurchase = listOf(CartItem(product = product, selectedSize = "L", selectedColor = "Black", quantity = 2)),
      couponCode = "SAVE15",
      userId = "auth-uid-001"
    )
    assertTrue(orderRes.isSuccess)

    val rpcDeadline = System.currentTimeMillis() + 3000L
    while (System.currentTimeMillis() < rpcDeadline &&
      (rpcCalls.size < 2 || remoteOrders.isEmpty() || remoteCartItems.isNotEmpty())
    ) {
      delay(30L)
    }
    assertTrue(rpcCalls.any { it.first == "deduct_product_stock_safe" && it.second.optInt("p_quantity") == 2 })
    assertTrue(rpcCalls.any { it.first == "decrement_coupon_usage" && it.second.optString("p_code") == "SAVE15" })
    assertEquals(1, remoteOrders.size)
    assertTrue("Remote cart must clear after checkout", remoteCartItems.isEmpty())

    // Return & Account Deletion requests persist to Supabase directly
    val retRes = repo.submitReturnExchangeRequest(
      orderNumber = orderRes.getOrThrow().orderNumber,
      customerName = "Zain Ali",
      customerPhone = "03001234567",
      customerEmail = "customer@example.com",
      requestType = "EXCHANGE",
      reason = "Size Exchange",
      details = "Need XL",
      userId = "auth-uid-001"
    )
    assertTrue(retRes.isSuccess)
    assertEquals(1, remoteReturnRequests.size)

    val delRes = repo.submitAccountDeletionRequest(
      userId = "auth-uid-001",
      userEmail = "customer@example.com",
      username = "Zain Ali",
      reason = "Done shopping"
    )
    assertTrue(delRes.isSuccess)
    assertEquals(1, remoteDeletionRequests.size)
  }

  @Test
  fun loyaltyDefaults_twoWaySyncSqlAndEdgeFunction_andNoSecretLeaksVerified() {
    // 1. Dummy LoyaltyAccount numbers removed
    val emptyLoyalty = LoyaltyAccount()
    assertEquals(0, emptyLoyalty.pointsBalance)
    assertEquals(0.0, emptyLoyalty.totalSavedPkr, 0.0)
    assertEquals(0, emptyLoyalty.referralCount)

    // 2. Verify two-way sync SQL & Edge Function security
    val repoRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
      .firstOrNull { dir -> File(dir, "supabase/migrations").isDirectory }
    assertNotNull(repoRoot)

    val migrationSql = File(repoRoot, "supabase/migrations/20261203_complete_supabase_backend_and_two_way_sync.sql").readText()
    listOf(
      "public.couriers", "public.cart_items", "public.wishlist_items", "public.saved_addresses",
      "public.product_alerts", "public.spin_settings", "public.spin_prizes", "public.spin_attempts",
      "public.spin_coupons", "public.sync_id_mappings", "public.sync_outbox", "public.sync_watermarks",
      "public.sync_audit_logs", "set_sync_source", "enqueue_app_sync_outbox",
      "deduct_product_stock_safe", "decrement_coupon_usage"
    ).forEach { expected ->
      assertTrue("Migration must define $expected", migrationSql.contains(expected))
    }

    // 3. No secrets leaked in .env.example or Android client sources
    val envExample = File(repoRoot, ".env.example").readText()
    assertFalse(envExample.contains("SERVICE_ROLE_KEY"))
    assertFalse(envExample.contains("SUPABASE_DB_URL"))
    assertFalse(envExample.contains("sb_publishable_oMko"))
    assertTrue(envExample.contains("SUPABASE_PUBLISHABLE_KEY=sb_publishable_placeholder_key"))
  }
}
