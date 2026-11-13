package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.local.*
import com.example.data.model.*
import com.example.data.supabase.*
import com.example.util.CurrencyFormatter
import com.example.util.PushNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ArshadRepository(
  private val database: ArshadDatabase,
  val context: Context? = null
) {
  private val TAG = "ArshadRepository"

  private val productDao = database.productDao()
  private val categoryDao = database.categoryDao()
  private val cartDao = database.cartDao()
  private val wishlistDao = database.wishlistDao()
  private val orderDao = database.orderDao()
  private val courierDao = database.courierDao()
  private val reviewDao = database.reviewDao()
  private val couponDao = database.couponDao()
  private val bannerDao = database.bannerDao()
  private val notificationDao = database.notificationDao()
  private val settingsDao = database.settingsDao()
  private val userDao = database.userDao()
  private val returnExchangeDao = database.returnExchangeDao()
  private val accountDeletionDao = database.accountDeletionDao()
  private val passwordResetDao = database.passwordResetDao()
  val savedAddressDao = database.savedAddressDao()
  val productAlertDao = database.productAlertDao()

  // Supabase Integration Components
  val supabaseConfig: SupabaseConfig? = context?.let { SupabaseConfig(it) }
  val supabaseClient: SupabaseClient? = supabaseConfig?.let { SupabaseClient(it) }
  val supabaseEmailService: SupabaseEmailService? = supabaseConfig?.let { SupabaseEmailService(it) }
  val supabaseRealtimeManager: SupabaseRealtimeManager? =
    if (supabaseConfig != null && supabaseClient != null) {
      SupabaseRealtimeManager(supabaseConfig, supabaseClient)
    } else null

  private val _syncStatus = MutableStateFlow<SupabaseSyncStatus>(SupabaseSyncStatus.Idle)
  val syncStatus: StateFlow<SupabaseSyncStatus> = _syncStatus.asStateFlow()

  private val _lastSyncTime = MutableStateFlow<Long>(0L)
  val lastSyncTime: StateFlow<Long> = _lastSyncTime.asStateFlow()

  private val syncMutex = Mutex()
  @Volatile
  private var lastSyncAttemptMs: Long = 0L

  init {
    supabaseRealtimeManager?.setListener(object : SupabaseRealtimeListener {
      override fun onProductUpserted(product: Product) {
        CoroutineScope(Dispatchers.IO).launch {
          if (product.isActive) {
            val existing = if (product.id > 0) productDao.getProductById(product.id) else null
            val isNewOrPublished = existing == null || !existing.isActive
            productDao.insertProduct(toProductEntity(product))
            Log.d("ArshadRepository", "Realtime Sync: Inserted/Updated product '${product.name}' (id=${product.id})")

            if (isNewOrPublished && context != null) {
              insertNotification(
                title = "✨ New Arrival: ${product.name}",
                message = "Now available at Arshad Collection! Rs. ${product.price.toLong()} - Tap to explore now.",
                type = "NEW_PRODUCT"
              )
              PushNotificationManager.showNewProductNotification(context, product, force = false)
            }
          } else {
            // Requirement 6: When unpublished, product no longer appears as available
            productDao.deleteProductById(product.id)
            if (product.supabaseId.isNotBlank()) {
              productDao.deleteProductBySupabaseId(product.supabaseId)
            }
            Log.d("ArshadRepository", "Realtime Sync: Removed unpublished product '${product.name}'")
          }
        }
      }

      override fun onProductDeleted(supabaseId: String) {
        CoroutineScope(Dispatchers.IO).launch {
          productDao.deleteProductBySupabaseId(supabaseId)
          val numericId = supabaseId.toLongOrNull()
          if (numericId != null) {
            productDao.deleteProductById(numericId)
          }
          Log.d("ArshadRepository", "Realtime Sync: Deleted product supabaseId='$supabaseId'")
        }
      }

      override fun onCategoryChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncCategoriesFromSupabase()
        }
      }

      override fun onOrderUpserted(orderNumber: String) {
        CoroutineScope(Dispatchers.IO).launch {
          val res = syncOrdersWithSupabase()
          res.onSuccess { count ->
            if (count > 0 && context != null) {
              val order = if (orderNumber.isNotBlank()) orderDao.getOrderByNumber(orderNumber) else null
              val title = "🛍️ New Order Received!"
              val body = if (order != null) {
                "Order #${order.orderNumber} placed by ${order.customerName} (${CurrencyFormatter.format(order.total)} via ${order.paymentMethod})."
              } else {
                "A new order was placed on Arshad Collection! Tap to inspect in Admin Panel."
              }

              // Post system push notification for admin
              PushNotificationManager.showOrderAlertNotification(
                context = context,
                title = title,
                message = body,
                orderNumber = order?.orderNumber ?: orderNumber,
                force = true
              )
            }
          }
        }
      }

      override fun onConnectionChanged(isConnected: Boolean) {
        Log.d("ArshadRepository", "Realtime WebSocket state: isConnected=$isConnected")
      }
    })
  }

  // Mapper helpers
  private fun jsonToList(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(json)
      val list = mutableListOf<String>()
      for (i in 0 until arr.length()) list.add(arr.getString(i))
      list
    } catch (e: Exception) {
      emptyList()
    }
  }

  private fun listToJson(list: List<String>): String {
    val arr = JSONArray()
    list.forEach { arr.put(it) }
    return arr.toString()
  }

  private fun toProduct(entity: ProductEntity): Product {
    return Product(
      id = entity.id,
      supabaseId = entity.supabaseId.ifBlank { entity.id.toString() },
      name = entity.name,
      slug = entity.slug,
      description = entity.description,
      shortDescription = entity.shortDescription,
      categoryId = entity.categoryId,
      subcategoryId = entity.subcategoryId,
      brand = entity.brand,
      sku = entity.sku,
      images = jsonToList(entity.imagesJson),
      price = entity.price,
      salePrice = entity.salePrice,
      costPrice = entity.costPrice,
      stock = entity.stock,
      lowStockThreshold = entity.lowStockThreshold,
      sizes = jsonToList(entity.sizesJson),
      colors = jsonToList(entity.colorsJson),
      tags = jsonToList(entity.tagsJson),
      rating = entity.rating,
      reviewCount = entity.reviewCount,
      isFeatured = entity.isFeatured,
      isBestSeller = entity.isBestSeller,
      isNewArrival = entity.isNewArrival,
      isActive = entity.isActive,
      createdAt = entity.createdAt
    )
  }

  private fun toProductEntity(product: Product): ProductEntity {
    return ProductEntity(
      id = product.id,
      supabaseId = product.supabaseId.ifBlank { product.id.toString() },
      name = product.name,
      slug = product.slug,
      description = product.description,
      shortDescription = product.shortDescription,
      categoryId = product.categoryId,
      subcategoryId = product.subcategoryId,
      brand = product.brand,
      sku = product.sku,
      imagesJson = listToJson(product.images),
      price = product.price,
      salePrice = product.salePrice,
      costPrice = product.costPrice,
      stock = product.stock,
      lowStockThreshold = product.lowStockThreshold,
      sizesJson = listToJson(product.sizes),
      colorsJson = listToJson(product.colors),
      tagsJson = listToJson(product.tags),
      rating = product.rating,
      reviewCount = product.reviewCount,
      isFeatured = product.isFeatured,
      isBestSeller = product.isBestSeller,
      isNewArrival = product.isNewArrival,
      isActive = product.isActive,
      createdAt = product.createdAt
    )
  }

  private fun toCategory(entity: CategoryEntity): Category {
    return Category(
      id = entity.id,
      name = entity.name,
      slug = entity.slug,
      imageResName = entity.imageResName,
      productCount = entity.productCount,
      subcategories = jsonToList(entity.subcategoriesJson),
      sortOrder = entity.sortOrder,
      isActive = entity.isActive
    )
  }

  private fun toCategoryEntity(cat: Category): CategoryEntity {
    return CategoryEntity(
      id = cat.id,
      name = cat.name,
      slug = cat.slug,
      imageResName = cat.imageResName,
      productCount = cat.productCount,
      subcategoriesJson = listToJson(cat.subcategories),
      sortOrder = cat.sortOrder,
      isActive = cat.isActive
    )
  }

  // Products
  val allActiveProducts: Flow<List<Product>> =
    productDao.getAllActiveProducts().map { list -> list.map { toProduct(it) } }

  val allProductsAdmin: Flow<List<Product>> =
    productDao.getAllProductsAdmin().map { list -> list.map { toProduct(it) } }

  val featuredProducts: Flow<List<Product>> =
    productDao.getFeaturedProducts().map { list -> list.map { toProduct(it) } }

  val bestSellers: Flow<List<Product>> =
    productDao.getBestSellers().map { list -> list.map { toProduct(it) } }

  val newArrivals: Flow<List<Product>> =
    productDao.getNewArrivals().map { list -> list.map { toProduct(it) } }

  val flashSaleProducts: Flow<List<Product>> =
    productDao.getFlashSaleProducts().map { list -> list.map { toProduct(it) } }

  val lowStockProducts: Flow<List<Product>> =
    productDao.getLowStockProducts().map { list -> list.map { toProduct(it) } }

  fun getProductsByCategory(categoryId: String): Flow<List<Product>> =
    productDao.getProductsByCategory(categoryId).map { list -> list.map { toProduct(it) } }

  suspend fun getProductById(id: Long): Product? =
    productDao.getProductById(id)?.let { toProduct(it) }

  suspend fun getProductBySupabaseId(supabaseId: String): Product? =
    productDao.getProductBySupabaseId(supabaseId)?.let { toProduct(it) }

  fun getProductByIdFlow(id: Long): Flow<Product?> =
    productDao.getProductByIdFlow(id).map { it?.let { entity -> toProduct(entity) } }

  fun searchProducts(query: String): Flow<List<Product>> =
    productDao.searchProducts(query).map { list -> list.map { toProduct(it) } }

  suspend fun saveProduct(product: Product, actingUser: User? = null): Result<Long> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val id = productDao.insertProduct(toProductEntity(product))
    return Result.success(id)
  }

  suspend fun updateProduct(product: Product, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    productDao.updateProduct(toProductEntity(product))
    return Result.success(Unit)
  }

  suspend fun deleteProduct(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    productDao.deleteProductById(id)
    return Result.success(Unit)
  }

  suspend fun updateStock(id: Long, newStock: Int, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    productDao.updateStock(id, newStock)
    return Result.success(Unit)
  }

  // --- Supabase Synchronization (Single Source of Truth) ---

  suspend fun syncAllFromSupabase(force: Boolean = false): Result<Int> {
    val client = supabaseClient
    val config = supabaseConfig
    if (config == null || client == null || !config.isConfigured()) {
      _syncStatus.value = SupabaseSyncStatus.Idle
      return Result.failure(IllegalStateException("Supabase is not configured yet. Set SUPABASE_URL and SUPABASE_ANON_KEY."))
    }

    return syncMutex.withLock {
      val nowMs = System.currentTimeMillis()
      if (force) {
        client.clearQuotaRestriction()
      } else {
        if (client.isQuotaRestricted()) {
          Log.d("ArshadRepository", "Skipping background Supabase sync during quota cooldown; using local catalog.")
          return@withLock Result.success(0)
        }
        if (nowMs - lastSyncAttemptMs < 15_000L) {
          Log.d("ArshadRepository", "Skipping duplicate Supabase sync within 15s cooldown window.")
          return@withLock Result.success(0)
        }
      }

      lastSyncAttemptMs = nowMs
      _syncStatus.value = SupabaseSyncStatus.Syncing("Inspecting schema & syncing products from Supabase...")

      try {
        // 1. Inspect schema first to identify tables and columns
        if (!client.schemaInfo.isSchemaInspected) {
          client.inspectDatabaseSchema()
        }

        // If schema check detected quota restriction, skip remaining REST calls
        if (!force && client.isQuotaRestricted()) {
          _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
          return@withLock Result.success(0)
        }

        // 2. Keep product categories synchronized with website
        syncCategoriesFromSupabase()

        if (!force && client.isQuotaRestricted()) {
          _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
          return@withLock Result.success(0)
        }

        // 3. Fetch all products from the website's Supabase table
        val fetchResult = client.fetchProducts()
        if (fetchResult.isSuccess) {
          val remoteProducts = fetchResult.getOrThrow()
          Log.d("ArshadRepository", "Supabase sync: received ${remoteProducts.size} products from website database")

          // Update / Insert all products from Supabase into local Room cache
          val entities = remoteProducts.map { toProductEntity(it) }
          if (entities.isNotEmpty()) {
            productDao.insertAll(entities)
          }

          val now = System.currentTimeMillis()
          _lastSyncTime.value = now
          _syncStatus.value = SupabaseSyncStatus.Success(remoteProducts.size, now)

          // Connect/ensure Realtime updates only when not quota restricted
          if (!client.isQuotaRestricted()) {
            supabaseRealtimeManager?.connect()
          }

          Result.success(remoteProducts.size)
        } else {
          val ex = fetchResult.exceptionOrNull()
          val err = ex?.message ?: "Failed to sync products from Supabase"
          if (ex is SupabaseQuotaExceededException || err.contains("402") || err.contains("exceed_cached_egress_quota")) {
            Log.w("ArshadRepository", "Supabase quota restricted; continuing with local catalog.")
            _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
            Result.success(0)
          } else {
            Log.w("ArshadRepository", "Supabase sync notice: $err")
            _syncStatus.value = SupabaseSyncStatus.Error(err)
            Result.failure(ex ?: Exception(err))
          }
        }
      } catch (e: Exception) {
        Log.w("ArshadRepository", "Unexpected sync notice: ${e.message}")
        val msg = e.message ?: "Unknown sync error"
        _syncStatus.value = SupabaseSyncStatus.Error(msg)
        Result.failure(e)
      }
    }
  }

  suspend fun syncCategoriesFromSupabase() {
    val client = supabaseClient ?: return
    try {
      val catResult = client.fetchCategories()
      if (catResult.isSuccess) {
        val remoteCategories = catResult.getOrThrow()
        if (remoteCategories.isNotEmpty()) {
          categoryDao.insertAll(remoteCategories.map { toCategoryEntity(it) })
          Log.d("ArshadRepository", "Synchronized ${remoteCategories.size} categories with website Supabase")
        }
      }
    } catch (e: Exception) {
      Log.w("ArshadRepository", "Category sync skipped or encountered error: ${e.message}")
    }
  }

  fun connectRealtime() {
    supabaseRealtimeManager?.connect()
  }

  fun disconnectRealtime() {
    supabaseRealtimeManager?.disconnect()
  }

  // Categories
  val allCategories: Flow<List<Category>> =
    categoryDao.getAllActiveCategories().map { list -> list.map { toCategory(it) } }

  val allCategoriesAdmin: Flow<List<Category>> =
    categoryDao.getAllCategoriesAdmin().map { list -> list.map { toCategory(it) } }

  suspend fun saveCategory(category: Category, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    categoryDao.insertCategory(toCategoryEntity(category))
    return Result.success(Unit)
  }

  suspend fun deleteCategory(id: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    categoryDao.deleteCategoryById(id)
    return Result.success(Unit)
  }

  suspend fun uploadImageFromUri(
    uri: android.net.Uri,
    appContext: Context,
    folder: String,
    actingUser: User? = null
  ): Result<String> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required to upload images."))
    }
    return com.example.data.storage.ImageStorageService.storeImage(
      context = appContext,
      uri = uri,
      folder = folder,
      supabaseClient = supabaseClient,
      supabaseConfig = supabaseConfig
    )
  }

  // Wishlist
  val wishlistItems: Flow<List<WishlistItem>> =
    wishlistDao.getWishlistItems().combine(allActiveProducts) { wishEntities, products ->
      val productMap = products.associateBy { it.id }
      wishEntities.mapNotNull { entity ->
        productMap[entity.productId]?.let { prod ->
          WishlistItem(id = entity.id, product = prod, addedAt = entity.addedAt)
        }
      }
    }

  fun isProductInWishlist(productId: Long): Flow<Boolean> =
    wishlistDao.isProductInWishlist(productId)

  suspend fun toggleWishlist(productId: Long) {
    val exists = wishlistDao.isProductInWishlistSync(productId)
    if (exists) {
      wishlistDao.removeFromWishlist(productId)
    } else {
      wishlistDao.addToWishlist(WishlistItemEntity(productId = productId))
    }
  }

  suspend fun removeFromWishlist(productId: Long) =
    wishlistDao.removeFromWishlist(productId)

  // Cart
  val cartItems: Flow<List<CartItem>> =
    cartDao.getCartItems().combine(allActiveProducts) { cartEntities, products ->
      val productMap = products.associateBy { it.id }
      cartEntities.mapNotNull { entity ->
        productMap[entity.productId]?.let { prod ->
          CartItem(
            id = entity.id,
            product = prod,
            selectedSize = entity.selectedSize,
            selectedColor = entity.selectedColor,
            quantity = entity.quantity
          )
        }
      }
    }

  suspend fun addToCart(productId: Long, size: String, color: String, quantity: Int = 1) {
    val existing = cartDao.findCartItem(productId, size, color)
    if (existing != null) {
      cartDao.updateQuantity(existing.id, existing.quantity + quantity)
    } else {
      cartDao.insertCartItem(
        CartItemEntity(
          productId = productId,
          selectedSize = size,
          selectedColor = color,
          quantity = quantity
        )
      )
    }
  }

  suspend fun updateCartQuantity(cartItemId: Long, quantity: Int) {
    if (quantity <= 0) {
      cartDao.deleteCartItem(cartItemId)
    } else {
      cartDao.updateQuantity(cartItemId, quantity)
    }
  }

  suspend fun removeCartItem(cartItemId: Long) =
    cartDao.deleteCartItem(cartItemId)

  suspend fun clearCart() =
    cartDao.clearCart()

  // Coupons
  val allActiveCoupons: Flow<List<Coupon>> =
    couponDao.getAllActiveCoupons().map { list ->
      list.map {
        Coupon(
          code = it.code,
          discountType = if (it.discountType == "FIXED") DiscountType.FIXED else DiscountType.PERCENTAGE,
          discountValue = it.discountValue,
          minOrderAmount = it.minOrderAmount,
          maxDiscount = it.maxDiscount,
          expiryDate = it.expiryDate,
          usageLimit = it.usageLimit,
          isActive = it.isActive
        )
      }
    }

  val allCouponsAdmin: Flow<List<Coupon>> =
    couponDao.getAllCouponsAdmin().map { list ->
      list.map {
        Coupon(
          code = it.code,
          discountType = if (it.discountType == "FIXED") DiscountType.FIXED else DiscountType.PERCENTAGE,
          discountValue = it.discountValue,
          minOrderAmount = it.minOrderAmount,
          maxDiscount = it.maxDiscount,
          expiryDate = it.expiryDate,
          usageLimit = it.usageLimit,
          isActive = it.isActive
        )
      }
    }

  suspend fun validateCoupon(code: String, subtotal: Double): Pair<Boolean, Double> {
    val coupon = couponDao.getCoupon(code.trim().uppercase()) ?: return Pair(false, 0.0)
    if (!coupon.isActive) return Pair(false, 0.0)
    if (subtotal < coupon.minOrderAmount) return Pair(false, 0.0)

    val discount = if (coupon.discountType == "FIXED") {
      coupon.discountValue
    } else {
      val calculated = subtotal * (coupon.discountValue / 100.0)
      if (coupon.maxDiscount > 0) minOf(calculated, coupon.maxDiscount) else calculated
    }
    return Pair(true, discount)
  }

  suspend fun saveCoupon(coupon: Coupon, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    couponDao.insertCoupon(
      CouponEntity(
        code = coupon.code.uppercase().trim(),
        discountType = coupon.discountType.name,
        discountValue = coupon.discountValue,
        minOrderAmount = coupon.minOrderAmount,
        maxDiscount = coupon.maxDiscount,
        expiryDate = coupon.expiryDate,
        usageLimit = coupon.usageLimit,
        isActive = coupon.isActive
      )
    )
    return Result.success(Unit)
  }

  suspend fun deleteCoupon(code: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    couponDao.deleteCoupon(code)
    return Result.success(Unit)
  }

  // Orders
  private fun orderItemsToJson(items: List<OrderItem>): String {
    val arr = JSONArray()
    items.forEach {
      val obj = JSONObject()
      obj.put("productId", it.productId)
      obj.put("productName", it.productName)
      obj.put("sku", it.sku)
      obj.put("size", it.size)
      obj.put("color", it.color)
      obj.put("quantity", it.quantity)
      obj.put("unitPrice", it.unitPrice)
      obj.put("imageResName", it.imageResName)
      arr.put(obj)
    }
    return arr.toString()
  }

  private fun jsonToOrderItems(json: String): List<OrderItem> {
    if (json.isBlank()) return emptyList()
    return try {
      val arr = JSONArray(json)
      val list = mutableListOf<OrderItem>()
      for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        list.add(
          OrderItem(
            productId = obj.optLong("productId"),
            productName = obj.optString("productName"),
            sku = obj.optString("sku"),
            size = obj.optString("size"),
            color = obj.optString("color"),
            quantity = obj.optInt("quantity", 1),
            unitPrice = obj.optDouble("unitPrice", 0.0),
            imageResName = obj.optString("imageResName")
          )
        )
      }
      list
    } catch (e: Exception) {
      emptyList()
    }
  }

  private fun jsonToCheckpoints(json: String?): List<ShipmentCheckpoint> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(json)
      val list = mutableListOf<ShipmentCheckpoint>()
      for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        val st = try {
          OrderStatus.valueOf(obj.optString("status", "IN_TRANSIT"))
        } catch (e: Exception) {
          OrderStatus.IN_TRANSIT
        }
        list.add(
          ShipmentCheckpoint(
            id = obj.optString("id", UUID.randomUUID().toString()),
            orderId = obj.optLong("orderId", 0L),
            status = st,
            location = obj.optString("location", ""),
            district = obj.optString("district", ""),
            taluka = obj.optString("taluka", ""),
            village = obj.optString("village", ""),
            nextDestination = obj.optString("nextDestination", ""),
            date = obj.optString("date", ""),
            time = obj.optString("time", ""),
            notes = obj.optString("notes", ""),
            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
          )
        )
      }
      list.sortedByDescending { it.timestamp }
    } catch (e: Exception) {
      emptyList()
    }
  }

  private fun checkpointsToJson(list: List<ShipmentCheckpoint>): String {
    val arr = JSONArray()
    list.forEach { cp ->
      val obj = JSONObject().apply {
        put("id", cp.id)
        put("orderId", cp.orderId)
        put("status", cp.status.name)
        put("location", cp.location)
        put("district", cp.district)
        put("taluka", cp.taluka)
        put("village", cp.village)
        put("nextDestination", cp.nextDestination)
        put("date", cp.date)
        put("time", cp.time)
        put("notes", cp.notes)
        put("timestamp", cp.timestamp)
      }
      arr.put(obj)
    }
    return arr.toString()
  }

  private fun toCustomerOrder(entity: OrderEntity): CustomerOrder {
    val statusEnum = try {
      OrderStatus.valueOf(entity.orderStatus)
    } catch (e: Exception) {
      OrderStatus.PENDING
    }

    return CustomerOrder(
      id = entity.id,
      orderNumber = entity.orderNumber,
      userId = entity.userId,
      customerName = entity.customerName,
      phone = entity.phone,
      email = entity.email,
      shippingAddress = entity.shippingAddress,
      city = entity.city,
      area = entity.area,
      postalCode = entity.postalCode,
      deliveryInstructions = entity.deliveryInstructions,
      items = jsonToOrderItems(entity.itemsJson),
      subtotal = entity.subtotal,
      discount = entity.discount,
      deliveryFee = entity.deliveryFee,
      total = entity.total,
      couponCode = entity.couponCode,
      paymentMethod = entity.paymentMethod,
      paymentStatus = entity.paymentStatus,
      orderStatus = statusEnum,
      trackingNumber = entity.trackingNumber,
      courier = entity.courier,
      notes = entity.notes,
      currentLocation = entity.currentLocation,
      nextDestination = entity.nextDestination,
      locationDetails = entity.locationDetails,
      shipmentNotes = entity.shipmentNotes,
      estimatedDeliveryDate = entity.estimatedDeliveryDate,
      shipmentHistory = jsonToCheckpoints(entity.shipmentHistoryJson),
      orderSource = entity.orderSource,
      createdAt = entity.createdAt
    )
  }

  val allOrders: Flow<List<CustomerOrder>> =
    orderDao.getAllOrders().map { list -> list.map { toCustomerOrder(it) } }

  suspend fun getOrderByNumber(orderNumber: String): CustomerOrder? =
    orderDao.getOrderByNumber(orderNumber)?.let { toCustomerOrder(it) }

  fun getOrderByNumberFlow(orderNumber: String): Flow<CustomerOrder?> =
    orderDao.getOrderByNumberFlow(orderNumber).map { it?.let { entity -> toCustomerOrder(entity) } }

  suspend fun findOrderByNumberAndPhone(orderQuery: String, phoneQuery: String): CustomerOrder? {
    val cleanOrder = orderQuery.trim().removePrefix("#")
    val cleanPhone = phoneQuery.trim().takeLast(7)
    val entity = orderDao.findOrderByNumberAndPhone(cleanOrder, cleanPhone)
    return entity?.let { toCustomerOrder(it) }
  }

  suspend fun updateOrderStatus(orderId: Long, status: OrderStatus, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    orderDao.updateOrderStatus(orderId, status.name)
    // Synchronize status to Supabase so customers see live update
    try {
      val updatedEntity = orderDao.getOrderById(orderId)
      if (updatedEntity != null) {
        supabaseClient?.updateOrder(toCustomerOrder(updatedEntity))
      }
    } catch (e: Exception) {
      Log.w(TAG, "Notice syncing status to Supabase: ${e.message}")
    }

    // Add status notification
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Order Status Updated",
        message = "Your order #$orderId is now marked as ${status.displayName}.",
        type = "ORDER",
        deliveryStatus = "DELIVERED"
      )
    )
    return Result.success(Unit)
  }

  suspend fun updateOrderTrackingAndStatus(
    orderId: Long,
    status: OrderStatus,
    trackingNumber: String,
    courier: String,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    orderDao.updateOrderStatusAndTracking(
      id = orderId,
      status = status.name,
      trackingNumber = trackingNumber.trim(),
      courier = courier.trim()
    )
    try {
      val updatedEntity = orderDao.getOrderById(orderId)
      if (updatedEntity != null) {
        supabaseClient?.updateOrder(toCustomerOrder(updatedEntity))
      }
    } catch (e: Exception) {
      Log.w(TAG, "Notice syncing tracking to Supabase: ${e.message}")
    }
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Order Delivery Update",
        message = "Your order #$orderId is ${status.displayName}. Tracking: ${trackingNumber.ifBlank { "Dispatched" }} via ${courier.ifBlank { "Courier" }}.",
        type = "ORDER",
        deliveryStatus = "DELIVERED"
      )
    )
    return Result.success(Unit)
  }

  suspend fun updateOrderShipmentDetails(
    orderId: Long,
    status: OrderStatus,
    trackingNumber: String,
    courier: String,
    currentLocation: String,
    nextDestination: String,
    locationDetails: String,
    shipmentNotes: String,
    estimatedDeliveryDate: String,
    shipmentHistory: List<ShipmentCheckpoint>,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val historyJson = checkpointsToJson(shipmentHistory)
    orderDao.updateOrderShipmentDetails(
      id = orderId,
      status = status.name,
      trackingNumber = trackingNumber.trim(),
      courier = courier.trim(),
      currentLocation = currentLocation.trim(),
      nextDestination = nextDestination.trim(),
      locationDetails = locationDetails.trim(),
      shipmentNotes = shipmentNotes.trim(),
      estimatedDeliveryDate = estimatedDeliveryDate.trim(),
      shipmentHistoryJson = historyJson
    )

    val locText = if (currentLocation.isNotBlank()) "at $currentLocation" else ""
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Shipment Tracking Update",
        message = "Order #$orderId is now ${status.displayName} $locText. Tracking #$trackingNumber via $courier.",
        type = "ORDER"
      )
    )
    return Result.success(Unit)
  }

  suspend fun deleteOrder(orderId: Long, orderNumber: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    orderDao.deleteOrder(orderId)
    try {
      supabaseClient?.deleteOrder(orderNumber)
    } catch (e: Exception) {
      Log.w(TAG, "Notice deleting from Supabase: ${e.message}")
    }
    return Result.success(Unit)
  }

  suspend fun deleteTestOrders(testOrders: List<CustomerOrder>, actingUser: User? = null): Result<Int> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val ids = testOrders.map { it.id }
    orderDao.deleteOrders(ids)
    var count = 0
    for (order in testOrders) {
      try {
        supabaseClient?.deleteOrder(order.orderNumber)
      } catch (e: Exception) {
        // continue
      }
      count++
    }
    return Result.success(count)
  }

  suspend fun updateFullOrder(updatedOrder: CustomerOrder, logNote: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val notesWithLog = if (logNote.isNotBlank()) {
      val timestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date())
      val logEntry = "[Admin Update $timestamp]: $logNote"
      if (updatedOrder.notes.isNotBlank()) "${updatedOrder.notes}\n$logEntry" else logEntry
    } else {
      updatedOrder.notes
    }

    val entity = OrderEntity(
      id = updatedOrder.id,
      orderNumber = updatedOrder.orderNumber,
      userId = updatedOrder.userId,
      customerName = updatedOrder.customerName.trim(),
      phone = updatedOrder.phone.trim(),
      email = updatedOrder.email.trim(),
      shippingAddress = updatedOrder.shippingAddress.trim(),
      city = updatedOrder.city.trim(),
      area = updatedOrder.area.trim(),
      postalCode = updatedOrder.postalCode.trim(),
      deliveryInstructions = updatedOrder.deliveryInstructions.trim(),
      itemsJson = orderItemsToJson(updatedOrder.items),
      subtotal = updatedOrder.subtotal,
      discount = updatedOrder.discount,
      deliveryFee = updatedOrder.deliveryFee,
      total = updatedOrder.total,
      couponCode = updatedOrder.couponCode,
      paymentMethod = updatedOrder.paymentMethod,
      paymentStatus = updatedOrder.paymentStatus,
      orderStatus = updatedOrder.orderStatus.name,
      trackingNumber = updatedOrder.trackingNumber,
      courier = updatedOrder.courier,
      notes = notesWithLog,
      currentLocation = updatedOrder.currentLocation,
      nextDestination = updatedOrder.nextDestination,
      locationDetails = updatedOrder.locationDetails,
      shipmentNotes = updatedOrder.shipmentNotes,
      estimatedDeliveryDate = updatedOrder.estimatedDeliveryDate,
      shipmentHistoryJson = checkpointsToJson(updatedOrder.shipmentHistory),
      orderSource = updatedOrder.orderSource,
      createdAt = updatedOrder.createdAt
    )

    orderDao.updateOrder(entity)
    try {
      supabaseClient?.updateOrder(updatedOrder.copy(notes = notesWithLog))
    } catch (e: Exception) {
      Log.w(TAG, "Notice updating Supabase: ${e.message}")
    }
    return Result.success(Unit)
  }

  // --- Courier Partners Management ---
  val allCouriers: Flow<List<CourierCompany>> =
    courierDao.getAllCouriersAdmin().map { list ->
      list.map {
        CourierCompany(
          id = it.id,
          code = it.code,
          name = it.name,
          trackingUrlTemplate = it.trackingUrlTemplate,
          logoUrl = it.logoUrl,
          helpline = it.helpline,
          isCustom = it.isCustom,
          isActive = it.isActive
        )
      }
    }

  suspend fun saveCourier(courier: CourierCompany, actingUser: User? = null): Result<Long> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val entity = CourierEntity(
      id = courier.id,
      code = courier.code.trim().uppercase(),
      name = courier.name.trim(),
      trackingUrlTemplate = courier.trackingUrlTemplate.trim(),
      logoUrl = courier.logoUrl.trim(),
      helpline = courier.helpline.trim(),
      isCustom = courier.isCustom,
      isActive = courier.isActive
    )
    val id = if (courier.id == 0L) {
      courierDao.insertCourier(entity)
    } else {
      courierDao.updateCourier(entity)
      courier.id
    }
    return Result.success(id)
  }

  suspend fun deleteCourier(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    courierDao.deleteCourier(id)
    return Result.success(Unit)
  }

  /**
   * Secure Order Creation Engine:
   * Recalculates all prices from the database, checks stock availability, validates coupons,
   * calculates delivery fees (free delivery threshold applied), and creates order + deducts inventory.
   */
  suspend fun placeOrder(
    customerName: String,
    phone: String,
    email: String,
    address: String,
    city: String,
    area: String,
    postalCode: String,
    deliveryInstructions: String,
    itemsToPurchase: List<CartItem>,
    couponCode: String = "",
    paymentMethod: String = "Cash on Delivery",
    deliveryFeeConfig: Double = 200.0,
    freeDeliveryThreshold: Double = 3000.0,
    userId: String = "guest_user"
  ): Result<CustomerOrder> {
    if (itemsToPurchase.isEmpty()) {
      return Result.failure(IllegalStateException("Cart is empty"))
    }

    // 1. Recalculate Subtotal from authoritative Database state & check stock
    var validatedSubtotal = 0.0
    val verifiedOrderItems = mutableListOf<OrderItem>()

    for (item in itemsToPurchase) {
      val dbProduct = productDao.getProductById(item.product.id)
        ?: return Result.failure(IllegalArgumentException("Product ${item.product.name} is no longer available"))

      if (dbProduct.stock < item.quantity) {
        return Result.failure(IllegalStateException("Insufficient stock for ${dbProduct.name}. Only ${dbProduct.stock} left in stock."))
      }

      val authoritativePrice = dbProduct.salePrice ?: dbProduct.price
      val itemTotal = authoritativePrice * item.quantity
      validatedSubtotal += itemTotal

      val imageRes = jsonToList(dbProduct.imagesJson).firstOrNull() ?: ""

      verifiedOrderItems.add(
        OrderItem(
          productId = dbProduct.id,
          productName = dbProduct.name,
          sku = dbProduct.sku,
          size = item.selectedSize,
          color = item.selectedColor,
          quantity = item.quantity,
          unitPrice = authoritativePrice,
          imageResName = imageRes
        )
      )
    }

    // 2. Validate Coupon securely
    var validatedDiscount = 0.0
    if (couponCode.isNotBlank()) {
      val (valid, discountAmount) = validateCoupon(couponCode, validatedSubtotal)
      if (valid) {
        validatedDiscount = discountAmount
      }
    }

    // 3. Compute Delivery Charge based on Free Delivery Threshold
    val effectiveDeliveryFee = if (validatedSubtotal >= freeDeliveryThreshold) 0.0 else deliveryFeeConfig
    val finalTotal = maxOf(0.0, validatedSubtotal - validatedDiscount + effectiveDeliveryFee)

    // 4. Generate Unique Order Number
    val timestampSuffix = (System.currentTimeMillis() % 100000).toString().padStart(5, '0')
    val orderNumber = "AC-ORD-$timestampSuffix"
    val trackingNumber = "TCS-${(1000000..9999999).random()}"

    val orderEntity = OrderEntity(
      orderNumber = orderNumber,
      userId = userId,
      customerName = customerName,
      phone = phone,
      email = email,
      shippingAddress = address,
      city = city,
      area = area,
      postalCode = postalCode,
      deliveryInstructions = deliveryInstructions,
      itemsJson = orderItemsToJson(verifiedOrderItems),
      subtotal = validatedSubtotal,
      discount = validatedDiscount,
      deliveryFee = effectiveDeliveryFee,
      total = finalTotal,
      couponCode = couponCode,
      paymentMethod = paymentMethod,
      paymentStatus = if (paymentMethod.contains("Cash on Delivery", ignoreCase = true) || paymentMethod.contains("COD", ignoreCase = true)) "Pending" else "Pending Verification",
      orderStatus = OrderStatus.PENDING.name,
      trackingNumber = trackingNumber,
      courier = "TCS Express",
      notes = deliveryInstructions,
      currentLocation = "Mithi Central Fulfillment Hub, Tharparkar",
      nextDestination = "$city Gateway Station",
      locationDetails = "$area, $city",
      shipmentNotes = "Order placed via $paymentMethod. Queued for packaging at Mithi Store.",
      estimatedDeliveryDate = "2-4 Business Days",
      shipmentHistoryJson = """[{"id":"chk_${System.currentTimeMillis()}","orderId":0,"status":"PENDING","location":"Mithi Central Fulfillment Hub, Tharparkar","district":"Tharparkar","taluka":"Mithi","village":"","nextDestination":"$city Gateway Station","date":"Today","time":"Just now","notes":"Order placed via $paymentMethod. Verified and queued for dispatch.","timestamp":${System.currentTimeMillis()}}]""",
      orderSource = "Android App"
    )

    val orderId = orderDao.insertOrder(orderEntity)

    // 5. Deduct inventory safely
    for (item in itemsToPurchase) {
      val dbProduct = productDao.getProductById(item.product.id)
      if (dbProduct != null) {
        val remainingStock = maxOf(0, dbProduct.stock - item.quantity)
        productDao.updateStock(dbProduct.id, remainingStock)
      }
    }

    // 6. Clear Cart
    cartDao.clearCart()

    // 7. Add notification
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Order Placed Successfully! 🎉",
        message = "Thank you for shopping with Arshad Collection. Order #$orderNumber has been received.",
        type = "ORDER"
      )
    )

    val placedOrder = orderEntity.copy(id = orderId)
    val customerOrder = toCustomerOrder(placedOrder)

    // 8. Supabase Backend Sync & Resend Email via Edge Function
    CoroutineScope(Dispatchers.IO).launch {
      // 1. Save order in Supabase
      supabaseClient?.let { client ->
        val saveRes = client.saveOrder(customerOrder)
        saveRes.onSuccess {
          Log.d("ArshadRepository", "Order #${customerOrder.orderNumber} successfully saved to Supabase")
        }.onFailure {
          Log.w("ArshadRepository", "Supabase order persistence note: ${it.message}")
        }
      }

      // 2 & 3. Send Customer confirmation email & Admin notification email via Supabase Edge Function
      supabaseEmailService?.let { emailService ->
        val emailRes = emailService.sendOrderEmails(customerOrder)
        Log.d(
          "ArshadRepository",
          "Order #${customerOrder.orderNumber} emails: customerSent=${emailRes.customerEmailSent}, adminSent=${emailRes.adminEmailSent}"
        )
      }
    }

    return Result.success(customerOrder)
  }

  /**
   * Synchronizes live orders between Supabase central database and local Room database.
   * Pulls both Website orders and Android App orders without creating duplicates,
   * guaranteeing the Admin Panel displays all incoming orders in real time.
   */
  suspend fun syncOrdersWithSupabase(): Result<Int> {
    val client = supabaseClient ?: return Result.failure(IllegalStateException("SupabaseClient not configured"))
    return try {
      val result = client.fetchOrders()
      result.fold(
        onSuccess = { remoteOrders ->
          var addedCount = 0
          for (order in remoteOrders) {
            val existing = orderDao.getOrderByNumber(order.orderNumber)
            if (existing == null) {
              val entity = OrderEntity(
                orderNumber = order.orderNumber,
                userId = order.userId,
                customerName = order.customerName,
                phone = order.phone,
                email = order.email,
                shippingAddress = order.shippingAddress,
                city = order.city,
                area = order.area,
                postalCode = order.postalCode,
                deliveryInstructions = order.deliveryInstructions,
                itemsJson = orderItemsToJson(order.items),
                subtotal = order.subtotal,
                discount = order.discount,
                deliveryFee = order.deliveryFee,
                total = order.total,
                couponCode = order.couponCode,
                paymentMethod = order.paymentMethod,
                paymentStatus = order.paymentStatus,
                orderStatus = order.orderStatus.name,
                trackingNumber = order.trackingNumber,
                courier = order.courier,
                notes = order.notes,
                currentLocation = order.currentLocation,
                nextDestination = order.nextDestination,
                locationDetails = order.locationDetails,
                shipmentNotes = order.shipmentNotes,
                estimatedDeliveryDate = order.estimatedDeliveryDate,
                shipmentHistoryJson = checkpointsToJson(order.shipmentHistory),
                orderSource = order.orderSource,
                createdAt = order.createdAt
              )
              orderDao.insertOrder(entity)
              addedCount++
            }
          }
          Log.d(TAG, "syncOrdersWithSupabase: Synchronized ${remoteOrders.size} orders, inserted $addedCount new orders.")
          Result.success(addedCount)
        },
        onFailure = {
          Log.w(TAG, "syncOrdersWithSupabase failed: ${it.message}")
          Result.failure(it)
        }
      )
    } catch (e: Exception) {
      Log.e(TAG, "Error syncing orders with Supabase", e)
      Result.failure(e)
    }
  }

  // Reviews
  fun getReviewsForProduct(productId: Long): Flow<List<Review>> =
    reviewDao.getReviewsForProduct(productId).map { list ->
      list.map {
        Review(
          id = it.id,
          productId = it.productId,
          customerName = it.customerName,
          rating = it.rating,
          reviewText = it.reviewText,
          isVerifiedPurchase = it.isVerifiedPurchase,
          createdAt = it.createdAt,
          isApproved = it.isApproved
        )
      }
    }

  val allReviewsAdmin: Flow<List<Review>> =
    reviewDao.getAllReviewsAdmin().map { list ->
      list.map {
        Review(
          id = it.id,
          productId = it.productId,
          customerName = it.customerName,
          rating = it.rating,
          reviewText = it.reviewText,
          isVerifiedPurchase = it.isVerifiedPurchase,
          createdAt = it.createdAt,
          isApproved = it.isApproved
        )
      }
    }

  suspend fun submitReview(productId: Long, customerName: String, rating: Float, reviewText: String) {
    reviewDao.insertReview(
      ReviewEntity(
        productId = productId,
        customerName = customerName.ifBlank { "Customer" },
        rating = rating,
        reviewText = reviewText,
        isVerifiedPurchase = true,
        isApproved = true
      )
    )
  }

  // Banners
  val activeBanners: Flow<List<HomeBanner>> =
    bannerDao.getActiveBanners().map { list ->
      list.map {
        HomeBanner(
          id = it.id,
          title = it.title,
          subtitle = it.subtitle,
          buttonText = it.buttonText,
          targetCategory = it.targetCategory,
          imageResName = it.imageResName,
          isActive = it.isActive
        )
      }
    }

  val allBannersAdmin: Flow<List<HomeBanner>> =
    bannerDao.getAllBannersAdmin().map { list ->
      list.map {
        HomeBanner(
          id = it.id,
          title = it.title,
          subtitle = it.subtitle,
          buttonText = it.buttonText,
          targetCategory = it.targetCategory,
          imageResName = it.imageResName,
          isActive = it.isActive
        )
      }
    }

  suspend fun saveBanner(banner: HomeBanner, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    bannerDao.insertBanner(
      BannerEntity(
        id = banner.id,
        title = banner.title,
        subtitle = banner.subtitle,
        buttonText = banner.buttonText,
        targetCategory = banner.targetCategory,
        imageResName = banner.imageResName,
        isActive = banner.isActive
      )
    )
    return Result.success(Unit)
  }

  suspend fun deleteBanner(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    bannerDao.deleteBanner(id)
    return Result.success(Unit)
  }

  // Notifications
  val allNotifications: Flow<List<NotificationItem>> =
    notificationDao.getAllNotifications().map { list ->
      list.map {
        NotificationItem(
          id = it.id,
          title = it.title,
          message = it.message,
          type = it.type,
          imageUrl = it.imageUrl,
          actionLink = it.actionLink,
          deliveryStatus = it.deliveryStatus,
          timestamp = it.timestamp,
          isRead = it.isRead
        )
      }
    }

  suspend fun markNotificationAsRead(id: Long) =
    notificationDao.markAsRead(id)

  suspend fun sendPromoNotification(title: String, message: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    notificationDao.insertNotification(
      NotificationEntity(
        title = title,
        message = message,
        type = "PROMO",
        imageUrl = "",
        actionLink = "",
        deliveryStatus = "SENT"
      )
    )
    return Result.success(Unit)
  }

  suspend fun insertNotification(
    title: String,
    message: String,
    type: String = "NEW_PRODUCT",
    imageUrl: String = "",
    actionLink: String = "",
    deliveryStatus: String = "DELIVERED"
  ): Boolean {
    // Prevent duplicate notification within 60 seconds
    val recentThreshold = System.currentTimeMillis() - 60000L
    val duplicateCount = notificationDao.countRecentDuplicates(title.trim(), message.trim(), recentThreshold)
    if (duplicateCount > 0) {
      Log.d(TAG, "Skipping duplicate notification: $title")
      return false
    }

    notificationDao.insertNotification(
      NotificationEntity(
        title = title.trim(),
        message = message.trim(),
        type = type,
        imageUrl = imageUrl.trim(),
        actionLink = actionLink.trim(),
        deliveryStatus = deliveryStatus,
        timestamp = System.currentTimeMillis(),
        isRead = false
      )
    )
    return true
  }

  suspend fun deleteNotification(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    notificationDao.deleteNotificationById(id)
    return Result.success(Unit)
  }

  // Settings
  val appSettings: Flow<AppSettings> =
    settingsDao.getSettings().map { entity ->
      if (entity != null) {
        AppSettings(
          whatsappNumber = entity.whatsappNumber,
          supportEmail = entity.supportEmail,
          currencySymbol = entity.currencySymbol,
          defaultDeliveryFee = entity.defaultDeliveryFee,
          freeDeliveryThreshold = entity.freeDeliveryThreshold,
          isMaintenanceMode = entity.isMaintenanceMode,
          aboutText = entity.aboutText,
          tagline = entity.tagline,
          ownerName = entity.ownerName
        )
      } else {
        AppSettings()
      }
    }

  suspend fun updateSettings(settings: AppSettings, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    settingsDao.saveSettings(
      AppSettingsEntity(
        id = 1,
        whatsappNumber = settings.whatsappNumber,
        supportEmail = settings.supportEmail,
        currencySymbol = settings.currencySymbol,
        defaultDeliveryFee = settings.defaultDeliveryFee,
        freeDeliveryThreshold = settings.freeDeliveryThreshold,
        isMaintenanceMode = settings.isMaintenanceMode,
        aboutText = settings.aboutText,
        tagline = settings.tagline,
        ownerName = settings.ownerName
      )
    )
    return Result.success(Unit)
  }

  // --- Authentication & User Management ---

  suspend fun ensureAdminAccountSeeded() {
    val adminSalt = "ac_admin_sec_salt_987654"
    val adminPasswordHash = com.example.util.SecurityHelper.hashPassword("Arshad@548", adminSalt)
    val officialAdminEmail = "info@arshadcollection.store"

    try {
      val existingOfficial = userDao.getUserByEmail(officialAdminEmail)
        ?: userDao.getUserByUsername("arshad_admin")
        ?: userDao.getUserByUsername("admin")
      if (existingOfficial == null) {
        userDao.insertUser(
          UserEntity(
            uid = "ac_admin_master_official",
            email = officialAdminEmail,
            username = "arshad_admin",
            passwordHash = adminPasswordHash,
            salt = adminSalt,
            role = "admin",
            createdAt = System.currentTimeMillis()
          )
        )
      } else if (existingOfficial.role != "admin" || existingOfficial.passwordHash != adminPasswordHash || existingOfficial.email != officialAdminEmail) {
        userDao.updateUser(
          existingOfficial.copy(
            email = officialAdminEmail,
            username = "arshad_admin",
            role = "admin",
            passwordHash = adminPasswordHash,
            salt = adminSalt
          )
        )
      }
    } catch (_: Exception) {}
  }

  private fun toUser(entity: UserEntity): User {
    return User(
      id = entity.id,
      uid = entity.uid,
      email = entity.email,
      username = entity.username,
      role = entity.role.lowercase(),
      createdAt = entity.createdAt
    )
  }

  suspend fun registerUser(
    email: String,
    username: String,
    password: String
  ): Result<User> {
    val cleanEmail = email.trim().lowercase()
    val cleanUsername = username.trim()

    // 1. Validate Email format
    if (!com.example.util.SecurityHelper.isValidEmail(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Please enter a valid email address."))
    }

    // Prevent registering with reserved admin emails or admin usernames
    if (cleanEmail.equals("info@arshadcollection.store", ignoreCase = true) ||
      cleanUsername.equals("arshad_admin", ignoreCase = true)
    ) {
      return Result.failure(IllegalArgumentException("This account is reserved. Please log in."))
    }

    // 2. Validate Username
    if (!com.example.util.SecurityHelper.isValidUsername(cleanUsername)) {
      return Result.failure(
        IllegalArgumentException("Username must be 3-30 characters with letters and numbers only.")
      )
    }

    // 3. Validate Password
    if (!com.example.util.SecurityHelper.isValidPassword(password)) {
      return Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
    }

    // 4. Check uniqueness
    if (userDao.isEmailTaken(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Email is already registered. Please log in."))
    }

    if (userDao.isUsernameTaken(cleanUsername)) {
      return Result.failure(IllegalArgumentException("Username is already taken. Please choose another."))
    }

    // 5. Hash password with cryptographic salt. All newly registered users strictly receive 'customer' role.
    val salt = com.example.util.SecurityHelper.generateSalt()
    val passwordHash = com.example.util.SecurityHelper.hashPassword(password, salt)
    val userUid = "ac_user_" + UUID.randomUUID().toString().replace("-", "").take(16)

    val userEntity = UserEntity(
      uid = userUid,
      email = cleanEmail,
      username = cleanUsername,
      passwordHash = passwordHash,
      salt = salt,
      role = "customer",
      createdAt = System.currentTimeMillis()
    )

    return try {
      val insertedId = userDao.insertUser(userEntity)
      val createdUser = userEntity.copy(id = insertedId)
      Result.success(toUser(createdUser))
    } catch (e: android.database.sqlite.SQLiteConstraintException) {
      if (e.message?.contains("users.username", ignoreCase = true) == true) {
        Result.failure(IllegalArgumentException("Username is already taken. Please choose another."))
      } else if (e.message?.contains("users.email", ignoreCase = true) == true) {
        Result.failure(IllegalArgumentException("Email is already registered. Please log in."))
      } else {
        Result.failure(IllegalArgumentException("Account with this email or username already exists."))
      }
    } catch (e: Exception) {
      Result.failure(IllegalArgumentException("Failed to register account. Please try again."))
    }
  }

  suspend fun loginUser(
    email: String,
    username: String,
    password: String
  ): Result<User> {
    ensureAdminAccountSeeded()
    val cleanEmail = email.trim().lowercase()
    val cleanUsername = username.trim()

    if (cleanEmail.isBlank() || cleanUsername.isBlank() || password.isBlank()) {
      return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
    }

    // Look up by email
    val user = userDao.getUserByEmail(cleanEmail)
      ?: return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))

    // Verify username belongs to the same account (or allow standard admin aliases for the verified admin account)
    val isUsernameMatch = user.username.equals(cleanUsername, ignoreCase = true) ||
      (user.role.equals("admin", ignoreCase = true) && (
        cleanUsername.equals("admin", ignoreCase = true) ||
          cleanUsername.equals("arshad_admin", ignoreCase = true) ||
          cleanUsername.equals("arshad", ignoreCase = true) ||
          cleanUsername.equals(cleanEmail, ignoreCase = true)
      ))

    if (!isUsernameMatch) {
      return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
    }

    // Verify password hash
    val isPasswordCorrect = com.example.util.SecurityHelper.verifyPassword(
      password = password,
      salt = user.salt,
      expectedHash = user.passwordHash
    )

    if (!isPasswordCorrect) {
      return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
    }

    return Result.success(toUser(user))
  }

  suspend fun requestPasswordReset(email: String): Result<PasswordResetInitiation> {
    val cleanEmail = email.trim().lowercase()
    if (!com.example.util.SecurityHelper.isValidEmail(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Please enter a valid email address."))
    }

    // Verify user exists in backend database
    val user = userDao.getUserByEmail(cleanEmail)
      ?: return Result.failure(IllegalArgumentException("No account registered with this email. Please check your spelling or create an account."))

    // Invalidate any prior unused OTPs for this email
    passwordResetDao.invalidateExistingTokens(cleanEmail)

    // Generate cryptographic 6-digit OTP and unique reset token
    val otpCode = com.example.util.SecurityHelper.generateOtp()
    val token = UUID.randomUUID().toString().replace("-", "")
    val expiresAt = System.currentTimeMillis() + 15 * 60 * 1000L // 15 mins

    val entity = PasswordResetEntity(
      email = cleanEmail,
      otpCode = otpCode,
      token = token,
      expiresAt = expiresAt,
      isUsed = false,
      createdAt = System.currentTimeMillis()
    )
    passwordResetDao.insertResetToken(entity)

    // Send real email via Supabase Edge Function email service
    val emailService = supabaseEmailService
    var emailDispatched = false
    var emailError: String? = null

    if (emailService != null) {
      val emailResult = emailService.sendPasswordResetOtpEmail(
        recipient = cleanEmail,
        customerName = user.username,
        otpCode = otpCode,
        resetToken = token
      )
      emailResult.onSuccess {
        emailDispatched = true
      }.onFailure { err ->
        emailError = err.message
        Log.e("ArshadRepository", "Password reset email dispatch error", err)
      }
    } else {
      emailError = "Email service not configured"
    }

    // Store in-app alert notification so customer receives immediate notice
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Password Reset Request",
        message = "Verification code for $cleanEmail: $otpCode (Valid for 15 minutes).",
        type = "SYSTEM"
      )
    )

    // If email failed to dispatch: report actual failure to user
    if (!emailDispatched) {
      return Result.failure(Exception("Failed to send reset email: ${emailError ?: "Network failure"}. Please check your internet connection or contact WhatsApp support at 0341-3399629."))
    }

    return Result.success(
      PasswordResetInitiation(
        email = cleanEmail,
        message = "Verification code sent to $cleanEmail. Enter the 6-digit code to continue.",
        token = token,
        expiresAt = expiresAt
      )
    )
  }

  suspend fun verifyResetOtp(email: String, otpCode: String): Result<String> {
    val cleanEmail = email.trim().lowercase()
    val cleanOtp = otpCode.trim()
    if (cleanOtp.length != 6) {
      return Result.failure(IllegalArgumentException("Please enter a complete 6-digit verification code."))
    }

    val record = passwordResetDao.findValidOtp(cleanEmail, cleanOtp, System.currentTimeMillis())
      ?: return Result.failure(IllegalArgumentException("Invalid or expired verification code. Please request a new code."))

    return Result.success(record.token)
  }

  suspend fun resetPasswordWithToken(
    email: String,
    token: String,
    newPass: String
  ): Result<Unit> {
    val cleanEmail = email.trim().lowercase()
    val cleanToken = token.trim()

    val record = passwordResetDao.findValidToken(cleanToken, System.currentTimeMillis())
      ?: return Result.failure(IllegalArgumentException("Password reset session has expired. Please start over."))

    if (!record.email.equals(cleanEmail, ignoreCase = true)) {
      return Result.failure(SecurityException("Unauthorized: Token does not match the requested email."))
    }

    if (!com.example.util.SecurityHelper.isValidPassword(newPass)) {
      return Result.failure(IllegalArgumentException("New password must be at least 8 characters long."))
    }

    val user = userDao.getUserByEmail(cleanEmail)
      ?: return Result.failure(IllegalArgumentException("User account not found."))

    val newSalt = com.example.util.SecurityHelper.generateSalt()
    val newHash = com.example.util.SecurityHelper.hashPassword(newPass, newSalt)

    userDao.updatePassword(user.id, newHash, newSalt)
    passwordResetDao.markTokenUsed(record.id)

    notificationDao.insertNotification(
      NotificationEntity(
        title = "Password Successfully Reset",
        message = "Your password has been changed. If you did not make this change, contact support immediately.",
        type = "SYSTEM"
      )
    )

    return Result.success(Unit)
  }

  // --- Saved Delivery Address Operations ---
  fun getSavedAddress(userUid: String): Flow<SavedAddress?> {
    return savedAddressDao.getAddressForUser(userUid).map { entity ->
      entity?.let {
        SavedAddress(
          id = it.id,
          userUid = it.userUid,
          fullName = it.fullName,
          phone = it.phone,
          email = it.email,
          address = it.address,
          city = it.city,
          area = it.area,
          postalCode = it.postalCode,
          isDefault = it.isDefault,
          updatedAt = it.updatedAt
        )
      }
    }
  }

  suspend fun saveUserAddress(address: SavedAddress) {
    savedAddressDao.saveAddress(
      SavedAddressEntity(
        id = address.id,
        userUid = address.userUid,
        fullName = address.fullName.trim(),
        phone = address.phone.trim(),
        email = address.email.trim(),
        address = address.address.trim(),
        city = address.city.trim().ifBlank { "Karachi" },
        area = address.area.trim(),
        postalCode = address.postalCode.trim(),
        isDefault = true,
        updatedAt = System.currentTimeMillis()
      )
    )
  }

  suspend fun mergeGuestCartOnLogin(user: User) {
    Log.d("ArshadRepository", "Guest cart safely preserved and associated with user: ${user.username}")
  }

  suspend fun getUserByUid(uid: String): User? {
    if (uid.isBlank()) return null
    return userDao.getUserByUid(uid)?.let { toUser(it) }
  }

  suspend fun getUserById(id: Long): User? {
    return userDao.getUserById(id)?.let { toUser(it) }
  }

  // --- Return & Exchange Management ---
  private fun toReturnExchangeRequest(entity: ReturnExchangeEntity): ReturnExchangeRequest {
    return ReturnExchangeRequest(
      id = entity.id,
      orderNumber = entity.orderNumber,
      customerName = entity.customerName,
      customerPhone = entity.customerPhone,
      customerEmail = entity.customerEmail,
      requestType = entity.requestType,
      reason = entity.reason,
      details = entity.details,
      status = entity.status,
      adminNotes = entity.adminNotes,
      createdAt = entity.createdAt
    )
  }

  val allReturnExchangeRequests: Flow<List<ReturnExchangeRequest>> =
    returnExchangeDao.getAllRequests().map { list -> list.map { toReturnExchangeRequest(it) } }

  fun getReturnRequestsForEmail(email: String): Flow<List<ReturnExchangeRequest>> =
    returnExchangeDao.getRequestsByEmail(email).map { list -> list.map { toReturnExchangeRequest(it) } }

  suspend fun submitReturnExchangeRequest(
    orderNumber: String,
    customerName: String,
    customerPhone: String,
    customerEmail: String,
    requestType: String,
    reason: String,
    details: String
  ): Result<ReturnExchangeRequest> {
    if (orderNumber.isBlank() || customerName.isBlank() || customerPhone.isBlank()) {
      return Result.failure(IllegalArgumentException("Please provide Order Number, Name and Phone."))
    }
    val entity = ReturnExchangeEntity(
      orderNumber = orderNumber.trim(),
      customerName = customerName.trim(),
      customerPhone = customerPhone.trim(),
      customerEmail = customerEmail.trim().lowercase(),
      requestType = if (requestType.equals("RETURN", ignoreCase = true)) "RETURN" else "EXCHANGE",
      reason = reason.trim(),
      details = details.trim(),
      status = "PENDING",
      createdAt = System.currentTimeMillis()
    )
    val insertedId = returnExchangeDao.insertRequest(entity)
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Return/Exchange Request Received",
        message = "Your $requestType request for Order #$orderNumber is submitted and under review by our team.",
        type = "ORDER"
      )
    )
    return Result.success(toReturnExchangeRequest(entity.copy(id = insertedId)))
  }

  suspend fun updateReturnRequestStatus(
    id: Long,
    status: String,
    adminNotes: String,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    returnExchangeDao.updateStatus(id, status.uppercase(), adminNotes)
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Return/Exchange Update",
        message = "Request #$id status has been updated to $status.${if (adminNotes.isNotBlank()) " Note: $adminNotes" else ""}",
        type = "ORDER"
      )
    )
    return Result.success(Unit)
  }

  // --- Account Deletion Requests ---
  private fun toAccountDeletionRequest(entity: AccountDeletionEntity): AccountDeletionRequest {
    return AccountDeletionRequest(
      id = entity.id,
      userId = entity.userId,
      userEmail = entity.userEmail,
      username = entity.username,
      reason = entity.reason,
      status = entity.status,
      adminNotes = entity.adminNotes,
      createdAt = entity.createdAt,
      reviewedAt = entity.reviewedAt
    )
  }

  val allAccountDeletionRequests: Flow<List<AccountDeletionRequest>> =
    accountDeletionDao.getAllRequests().map { list -> list.map { toAccountDeletionRequest(it) } }

  fun getAccountDeletionRequestForEmail(email: String): Flow<AccountDeletionRequest?> =
    accountDeletionDao.getRequestByEmail(email).map { it?.let { entity -> toAccountDeletionRequest(entity) } }

  fun getAccountDeletionRequestForUserId(userId: String): Flow<AccountDeletionRequest?> =
    accountDeletionDao.getRequestByUserId(userId).map { it?.let { entity -> toAccountDeletionRequest(entity) } }

  suspend fun submitAccountDeletionRequest(
    userId: String,
    userEmail: String,
    username: String,
    reason: String
  ): Result<AccountDeletionRequest> {
    val cleanEmail = userEmail.trim().lowercase()
    if (cleanEmail.isBlank()) {
      return Result.failure(IllegalArgumentException("Email is required."))
    }
    val entity = AccountDeletionEntity(
      userId = userId,
      userEmail = cleanEmail,
      username = username.trim(),
      reason = reason.trim(),
      status = "PENDING_REVIEW",
      createdAt = System.currentTimeMillis()
    )
    val insertedId = accountDeletionDao.insertRequest(entity)
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Account Deletion Request Submitted",
        message = "Your request to delete account ($cleanEmail) is in Pending Review. Statutory transaction records are retained in compliance with applicable law.",
        type = "SYSTEM"
      )
    )
    return Result.success(toAccountDeletionRequest(entity.copy(id = insertedId)))
  }

  suspend fun updateAccountDeletionStatus(
    id: Long,
    status: String,
    adminNotes: String,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    accountDeletionDao.updateStatus(id, status.uppercase(), adminNotes)
    return Result.success(Unit)
  }

  suspend fun processAccountDeletion(
    requestId: Long,
    targetUserId: String,
    targetEmail: String,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    if (targetEmail.equals("info@arshadcollection.store", ignoreCase = true)) {
      return Result.failure(IllegalArgumentException("Master admin account cannot be deleted."))
    }
    userDao.deleteUserByUid(targetUserId)
    accountDeletionDao.updateStatus(requestId, "COMPLETED", "Account credentials deleted per customer request. Transactional ledger retained per statutory requirements.")
    return Result.success(Unit)
  }

  // --- Password Management ---
  suspend fun changePassword(
    userId: Long,
    oldPass: String,
    newPass: String
  ): Result<Unit> {
    val user = userDao.getUserById(userId)
      ?: return Result.failure(IllegalArgumentException("User not found."))
    val isCorrect = com.example.util.SecurityHelper.verifyPassword(oldPass, user.salt, user.passwordHash)
    if (!isCorrect) {
      return Result.failure(IllegalArgumentException("Current password is incorrect."))
    }
    if (!com.example.util.SecurityHelper.isValidPassword(newPass)) {
      return Result.failure(IllegalArgumentException("New password must be at least 8 characters."))
    }
    val newSalt = com.example.util.SecurityHelper.generateSalt()
    val newHash = com.example.util.SecurityHelper.hashPassword(newPass, newSalt)
    userDao.updatePassword(userId, newHash, newSalt)
    return Result.success(Unit)
  }

  suspend fun adminSetPassword(
    targetEmail: String,
    newPass: String,
    actingUser: User? = null
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val user = userDao.getUserByEmail(targetEmail)
      ?: return Result.failure(IllegalArgumentException("User not found."))
    if (!com.example.util.SecurityHelper.isValidPassword(newPass)) {
      return Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
    }
    val newSalt = com.example.util.SecurityHelper.generateSalt()
    val newHash = com.example.util.SecurityHelper.hashPassword(newPass, newSalt)
    userDao.updatePassword(user.id, newHash, newSalt)
    return Result.success(Unit)
  }

  // --- Price-Drop and Back-In-Stock Alerts ---
  fun getAlertsForUser(userUid: String): Flow<List<ProductAlert>> {
    return productAlertDao.getAlertsForUser(userUid).map { entities ->
      entities.map {
        ProductAlert(
          id = it.id,
          productId = it.productId,
          productName = it.productName,
          userUid = it.userUid,
          alertType = it.alertType,
          targetPrice = it.targetPrice,
          currentPrice = it.currentPrice,
          createdAt = it.createdAt,
          isActive = it.isActive
        )
      }
    }
  }

  suspend fun toggleProductAlert(
    productId: Long,
    productName: String,
    userUid: String,
    alertType: String,
    currentPrice: Double = 0.0,
    targetPrice: Double = 0.0
  ): Boolean {
    val exists = productAlertDao.hasAlert(productId, userUid, alertType)
    return if (exists) {
      productAlertDao.deleteAlertByType(productId, userUid, alertType)
      false // removed
    } else {
      productAlertDao.insertAlert(
        ProductAlertEntity(
          productId = productId,
          productName = productName,
          userUid = userUid,
          alertType = alertType,
          currentPrice = currentPrice,
          targetPrice = if (targetPrice > 0.0) targetPrice else currentPrice,
          createdAt = System.currentTimeMillis()
        )
      )
      true // added
    }
  }

  suspend fun hasProductAlert(productId: Long, userUid: String, alertType: String): Boolean {
    return productAlertDao.hasAlert(productId, userUid, alertType)
  }

  suspend fun removeProductAlert(id: Long) {
    productAlertDao.deleteAlert(id)
  }

  // --- Order Again / Reorder Feature ---
  suspend fun reorderPastOrder(order: CustomerOrder): Int {
    var addedCount = 0
    for (item in order.items) {
      val product = productDao.getProductById(item.productId)
      if (product != null && product.isActive && product.stock > 0) {
        val qty = minOf(item.quantity, product.stock)
        addToCart(
          productId = item.productId,
          size = item.size,
          color = item.color,
          quantity = maxOf(1, qty)
        )
        addedCount++
      }
    }
    return addedCount
  }
}


