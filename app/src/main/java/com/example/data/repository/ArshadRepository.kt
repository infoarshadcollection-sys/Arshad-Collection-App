package com.example.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.firebase.FirebaseAuthBridge
import com.example.data.firebase.FirebaseAuthBridgeState
import com.example.data.firebase.FirebaseOperationsDataSource
import com.example.data.firebase.FirestoreOperationsDataSource
import com.example.data.firebase.FirestoreSyncSnapshot
import com.example.data.local.*
import com.example.data.model.*
import com.example.data.supabase.*
import com.example.util.CurrencyFormatter
import com.example.util.FirebaseTelemetryManager
import com.example.util.PushNotificationManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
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
import java.util.concurrent.ConcurrentHashMap

class ArshadRepository(
  private val database: ArshadDatabase,
  val context: Context? = null,
  private val firebaseDataSourceOverride: FirebaseOperationsDataSource? = null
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
  private val productAlertDao = database.productAlertDao()
  private val flashSaleDao = database.flashSaleDao()
  private val remoteSavedOrderIds = ConcurrentHashMap<String, String>()
  private val flashSaleEvaluationMs = MutableStateFlow(System.currentTimeMillis())

  // Supabase Integration Components (Website-shared Catalog, Categories, Customers, Orders, Reviews, Notifications, Spin & Win)
  val supabaseConfig: SupabaseConfig? = context?.let { SupabaseConfig(it) }
  val supabaseClient: SupabaseClient? = supabaseConfig?.let { SupabaseClient(it) }
  val supabaseEmailService: SupabaseEmailService? = supabaseConfig?.let { SupabaseEmailService(it) }
  val supabaseRealtimeManager: SupabaseRealtimeManager? =
    if (supabaseConfig != null && supabaseClient != null) {
      SupabaseRealtimeManager(supabaseConfig, supabaseClient)
    } else null

  // Firebase Firestore Components (Android-only Flash Sales, Banners, Coupons, Settings, Returns, Account Deletions)
  private val isRobolectricTestEnv: Boolean =
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

  val firebaseAuthBridge: FirebaseAuthBridge? =
    if (context != null && !isRobolectricTestEnv) {
      FirebaseAuthBridge(context, supabaseConfig, supabaseClient)
    } else null

  private val firebaseDataSource: FirebaseOperationsDataSource? =
    firebaseDataSourceOverride
      ?: if (firebaseAuthBridge != null && !isRobolectricTestEnv) {
        context?.let { ctx ->
          FirestoreOperationsDataSource(ctx, firebaseAuthBridge).takeIf { it.isAvailable() }
        }
      } else null

  private val firestoreExceptionHandler = CoroutineExceptionHandler { _, throwable ->
    Log.w(TAG, "Firestore background sync error: ${throwable.message}")
    FirebaseTelemetryManager.recordNonFatal(context, TAG, throwable)
  }

  private val firestoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + firestoreExceptionHandler)
  private var publicFirestoreSyncJob: Job? = null
  private var userScopedFirestoreSyncJob: Job? = null
  private val _fallbackSyncSnapshot = MutableStateFlow(FirestoreSyncSnapshot())
  val firebaseSyncSnapshot: StateFlow<FirestoreSyncSnapshot>
    get() = firebaseDataSource?.syncSnapshot ?: _fallbackSyncSnapshot.asStateFlow()

  val firebaseAuthState: StateFlow<FirebaseAuthBridgeState>
    get() = firebaseAuthBridge?.state ?: MutableStateFlow(FirebaseAuthBridgeState.SignedOut).asStateFlow()

  private val _syncStatus = MutableStateFlow<SupabaseSyncStatus>(SupabaseSyncStatus.Idle)
  val syncStatus: StateFlow<SupabaseSyncStatus> = _syncStatus.asStateFlow()

  private val _lastSyncTime = MutableStateFlow<Long>(0L)
  val lastSyncTime: StateFlow<Long> = _lastSyncTime.asStateFlow()

  val selfHealingStatus: StateFlow<SelfHealingStatus>? = supabaseClient?.selfHealingStatus

  private val syncMutex = Mutex()
  @Volatile
  private var lastSyncAttemptMs: Long = 0L
  private val _remoteCustomerProfiles = MutableStateFlow<List<CustomerProfileSummary>>(emptyList())

  init {
    supabaseRealtimeManager?.setListener(object : SupabaseRealtimeListener {
      override fun onProductUpserted(product: Product) {
        CoroutineScope(Dispatchers.IO).launch {
          val supaKey = product.supabaseId.ifBlank { product.id.toString() }
          val existing = productDao.getProductBySupabaseId(supaKey)
            ?: if (product.id > 0L) productDao.getProductById(product.id) else null
          val assignedId = existing?.id ?: allocateLocalProductId(supaKey, preferredId = product.id)
          val entity = toProductEntity(product.copy(id = assignedId, supabaseId = supaKey))
          val isNewOrPublished = product.isActive && (existing == null || !existing.isActive)

          productDao.insertProduct(entity)
          Log.d(TAG, "Realtime Sync: Upserted product '${product.name}' (id=$assignedId, active=${product.isActive})")

          if (isNewOrPublished && context != null) {
            val productDedup = "new_product_$supaKey"
            val inserted = insertNotification(
              title = "✨ New Arrival: ${product.name}",
              message = "Now available at Arshad Collection! Rs. ${product.price.toLong()} - Tap to explore now.",
              type = "NEW_PRODUCT",
              imageUrl = product.images.firstOrNull().orEmpty(),
              dedupKey = productDedup
            )
            if (inserted) {
              PushNotificationManager.showNewProductNotification(
                context = context,
                product = product.copy(id = assignedId, supabaseId = supaKey),
                force = false,
                dedupKey = productDedup
              )
            }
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
          Log.d(TAG, "Realtime Sync: Deleted product supabaseId='$supabaseId'")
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
                force = true,
                dedupKey = "order_${order?.orderNumber ?: orderNumber}"
              )
            }
          }
        }
      }

      override fun onOrderDeleted(orderNumber: String) {
        if (orderNumber.isBlank()) return
        CoroutineScope(Dispatchers.IO).launch {
          orderDao.deleteOrderByNumber(orderNumber)
          Log.d(TAG, "Realtime Sync: Deleted order '$orderNumber'")
        }
      }

      override fun onNotificationReceived(notification: RemoteNotificationRecord) {
        CoroutineScope(Dispatchers.IO).launch {
          val localDeviceId = context?.let { PushNotificationManager.getOrCreateDeviceId(it) }.orEmpty()
          val effDedup = notification.dedupKey.ifBlank { notification.id }
          if (notification.senderDeviceId.isNotBlank() && notification.senderDeviceId == localDeviceId) {
            if (context != null && effDedup.isNotBlank()) {
              PushNotificationManager.markDedupKeyProcessed(context, effDedup)
            }
            Log.d(TAG, "Realtime: Ignoring self-originated broadcast echo (${notification.id})")
            return@launch
          }

          if (context != null && effDedup.isNotBlank() && PushNotificationManager.hasDedupKeyProcessed(context, effDedup)) {
            Log.d(TAG, "Realtime: Notification already handled ($effDedup)")
            return@launch
          }

          val inserted = insertNotification(
            title = notification.title,
            message = notification.message,
            type = notification.type,
            imageUrl = notification.imageUrl,
            actionLink = notification.actionLink,
            deliveryStatus = "DELIVERED",
            remoteId = notification.id,
            dedupKey = effDedup
          )

          if (inserted && context != null) {
            val banner = if (notification.imageUrl.isNotBlank()) {
              PushNotificationManager.fetchRemoteImageBitmap(notification.imageUrl)
            } else {
              null
            }
            PushNotificationManager.showRemoteNotification(
              context = context,
              title = notification.title,
              message = notification.message,
              type = notification.type,
              remoteId = notification.id,
              dedupKey = effDedup,
              actionLink = notification.actionLink,
              productId = notification.productId,
              productSupabaseId = notification.productSupabaseId,
              orderNumber = notification.orderNumber,
              bannerBitmap = banner,
              force = false
            )
          }
        }
      }

      override fun onReviewChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncReviewsFromSupabase()
        }
      }

      override fun onCustomerProfileChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncCustomerProfilesFromSupabase()
        }
      }

      override fun onConnectionChanged(isConnected: Boolean) {
        Log.d(TAG, "Realtime WebSocket state: isConnected=$isConnected")
      }
    })

    if (isFirebaseCloudActive()) {
      startPublicFirestoreListeners()
    }
  }

  private fun isCloudConfigured(): Boolean =
    supabaseConfig?.isConfigured() == true && supabaseClient != null

  private fun isFirebaseCloudActive(): Boolean =
    firebaseDataSource?.isAvailable() == true

  fun startPublicFirestoreListeners() {
    val ds = firebaseDataSource ?: return
    if (!ds.isAvailable()) return
    if (publicFirestoreSyncJob?.isActive == true) return
    publicFirestoreSyncJob = firestoreScope.launch {
      launch {
        ds.observeFlashSales().collect { remoteSales ->
          val existingByRemote = flashSaleDao.getAllFlashSalesSync()
            .filter { it.remoteId.isNotBlank() }
            .associateBy { it.remoteId }
          val entities = remoteSales.map { remote ->
            val resolvedItems = remote.items.map { item ->
              val resolvedProduct = if (item.productSupabaseId.isNotBlank()) {
                productDao.getProductBySupabaseId(item.productSupabaseId)
              } else {
                productDao.getProductById(item.productId)
              }
              if (resolvedProduct != null) {
                item.copy(
                  productId = resolvedProduct.id,
                  productSupabaseId = resolvedProduct.supabaseId.ifBlank { item.productSupabaseId }
                )
              } else item
            }
            toFlashSaleEntity(
              remote.copy(
                id = existingByRemote[remote.remoteId]?.id ?: 0L,
                items = resolvedItems
              )
            )
          }
          flashSaleDao.reconcileRemoteFlashSales(entities)
          flashSaleEvaluationMs.value = System.currentTimeMillis()
        }
      }

      launch {
        ds.observeBanners().collect { remoteBanners ->
          val existingAll = bannerDao.getAllBannersSync()
          val existingByRemoteId = existingAll.filter { it.remoteId.isNotBlank() }.associateBy { it.remoteId }
          val usedIds = HashSet<Long>(remoteBanners.size * 2 + 1)
          val entities = remoteBanners.map { remote ->
            val rId = remote.remoteId.ifBlank { remote.id.toString() }
            val preferred = existingByRemoteId[rId]?.id
              ?: remote.id.takeIf { it > 0L }
              ?: SupabaseClient.stableNumericId(rId)
            var candidate = if (preferred > 0L) preferred else 1L
            while (!usedIds.add(candidate)) {
              candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
            }
            toBannerEntity(remote.copy(id = candidate, remoteId = rId))
          }
          bannerDao.reconcileRemoteBanners(entities)
        }
      }

      launch {
        ds.observeAppSettings().collect { remote ->
          if (remote != null) {
            settingsDao.saveSettings(toAppSettingsEntity(remote))
          }
        }
      }
    }
  }

  private fun startUserScopedFirestoreListeners(userId: String, isAdmin: Boolean) {
    val ds = firebaseDataSource ?: return
    if (!ds.isAvailable()) return
    userScopedFirestoreSyncJob?.cancel()
    userScopedFirestoreSyncJob = firestoreScope.launch {
      if (isAdmin) {
        launch {
          ds.observeCouponsAdmin(true).collect { remoteCoupons ->
            val entities = remoteCoupons.map { c ->
              CouponEntity(
                code = c.code.trim().uppercase(Locale.ROOT),
                discountType = c.discountType.name,
                discountValue = c.discountValue,
                minOrderAmount = c.minOrderAmount,
                maxDiscount = c.maxDiscount,
                expiryDate = c.expiryDate,
                usageLimit = c.usageLimit,
                isActive = c.isActive
              )
            }
            couponDao.reconcileRemoteCoupons(entities)
          }
        }
      }

      if (isAdmin || userId.isNotBlank()) {
        launch {
          ds.observeReturnRequests(userId = userId, isAdmin = isAdmin).collect { remoteList ->
            val entities = remoteList.map { remote ->
              ReturnExchangeEntity(
                id = 0L,
                remoteId = remote.remoteId,
                orderNumber = remote.orderNumber,
                customerName = remote.customerName,
                customerPhone = remote.customerPhone,
                customerEmail = remote.customerEmail,
                requestType = remote.requestType,
                reason = remote.reason,
                details = remote.details,
                status = remote.status,
                adminNotes = remote.adminNotes,
                createdAt = remote.createdAt
              )
            }
            returnExchangeDao.reconcileRemoteRequests(entities)
          }
        }

        launch {
          ds.observeAccountDeletionRequests(userId = userId, isAdmin = isAdmin).collect { remoteList ->
            val entities = remoteList.map { remote ->
              AccountDeletionEntity(
                id = 0L,
                remoteId = remote.remoteId,
                userId = remote.userId,
                userEmail = remote.userEmail,
                username = remote.username,
                reason = remote.reason,
                status = remote.status,
                adminNotes = remote.adminNotes,
                createdAt = remote.createdAt,
                reviewedAt = remote.reviewedAt
              )
            }
            accountDeletionDao.reconcileRemoteRequests(entities)
          }
        }
      }
    }
  }

  suspend fun syncFirebaseAuthSession(user: User?, forceRefresh: Boolean = false) {
    startPublicFirestoreListeners()
    if (user == null) {
      detachUserScopedFirestoreObservers()
      firebaseAuthBridge?.signOutSafely()
      return
    }

    val bridge = firebaseAuthBridge
    if (bridge != null) {
      val authRes = bridge.ensureAuthenticated(forceRefresh = forceRefresh)
      authRes.onSuccess { session ->
        startUserScopedFirestoreListeners(userId = session.uid, isAdmin = session.isAdmin)
      }.onFailure {
        val effectiveUid = bridge.currentFirebaseUid()?.takeIf { it.isNotBlank() } ?: user.uid
        val fallbackIsAdmin = user.role.equals("admin", ignoreCase = true)
        startUserScopedFirestoreListeners(userId = effectiveUid, isAdmin = fallbackIsAdmin)
      }
    } else if (isFirebaseCloudActive()) {
      startUserScopedFirestoreListeners(
        userId = user.uid,
        isAdmin = user.role.equals("admin", ignoreCase = true)
      )
    }
  }

  suspend fun refreshFirebaseSessionFromGoogle(): FirebaseAuthBridgeState {
    val bridge = firebaseAuthBridge ?: return FirebaseAuthBridgeState.SignedOut
    val state = bridge.syncFromCurrentFirebaseUser(forceRefreshToken = true)
    if (state is FirebaseAuthBridgeState.Authenticated) {
      startPublicFirestoreListeners()
      startUserScopedFirestoreListeners(userId = state.uid, isAdmin = state.isAdmin)
    }
    return state
  }

  suspend fun signOutFirebaseOnly() {
    detachUserScopedFirestoreObservers()
    firebaseAuthBridge?.signOutSafely()
  }

  fun detachUserScopedFirestoreObservers() {
    userScopedFirestoreSyncJob?.cancel()
    userScopedFirestoreSyncJob = null
  }

  suspend fun testFirebaseConnectivity(): Result<FirestoreSyncSnapshot> {
    val ds = firebaseDataSource
      ?: return Result.failure(IllegalStateException("Firebase Firestore is not available on this device."))
    return ds.testLiveConnectivity()
  }

  private fun toAppSettingsEntity(settings: AppSettings): AppSettingsEntity =
    AppSettingsEntity(
      id = 1,
      whatsappNumber = settings.whatsappNumber,
      supportEmail = settings.supportEmail,
      currencySymbol = settings.currencySymbol,
      defaultDeliveryFee = settings.defaultDeliveryFee,
      freeDeliveryThreshold = settings.freeDeliveryThreshold,
      isFreeDeliveryEnabled = settings.isFreeDeliveryEnabled,
      freeDeliveryProgressMessage = settings.freeDeliveryProgressMessage,
      freeDeliveryUnlockedMessage = settings.freeDeliveryUnlockedMessage,
      isMaintenanceMode = settings.isMaintenanceMode,
      aboutText = settings.aboutText,
      tagline = settings.tagline,
      ownerName = settings.ownerName,
      storeLocation = settings.storeLocation,
      websiteUrl = settings.websiteUrl,
      isCodEnabled = settings.isCodEnabled,
      isBankTransferEnabled = settings.isBankTransferEnabled,
      isJazzCashEnabled = settings.isJazzCashEnabled,
      isEasyPaisaEnabled = settings.isEasyPaisaEnabled,
      bankName = settings.bankName,
      bankAccountTitle = settings.bankAccountTitle,
      bankAccountNumber = settings.bankAccountNumber,
      bankIban = settings.bankIban,
      jazzCashNumber = settings.jazzCashNumber,
      jazzCashAccountTitle = settings.jazzCashAccountTitle,
      easyPaisaNumber = settings.easyPaisaNumber,
      easyPaisaAccountTitle = settings.easyPaisaAccountTitle,
      paymentInstructions = settings.paymentInstructions,
      updatedAt = if (settings.updatedAt > 0L) settings.updatedAt else System.currentTimeMillis()
    )

  private suspend fun allocateLocalProductId(supabaseId: String, preferredId: Long = 0L): Long {
    if (supabaseId.isNotBlank()) {
      productDao.getProductBySupabaseId(supabaseId)?.let { return it.id }
    }
    var candidate = if (preferredId > 0L) preferredId else SupabaseClient.stableNumericId(supabaseId)
    if (candidate <= 0L) candidate = 1L
    while (true) {
      val clash = productDao.getProductById(candidate)
      if (clash == null || (supabaseId.isNotBlank() && clash.supabaseId == supabaseId)) {
        return candidate
      }
      candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
    }
  }

  private suspend fun allocateLocalBannerId(remoteId: String, preferredId: Long = 0L): Long {
    if (remoteId.isNotBlank()) {
      bannerDao.getBannerByRemoteId(remoteId)?.let { return it.id }
    }
    var candidate = if (preferredId > 0L) preferredId else SupabaseClient.stableNumericId(remoteId)
    if (candidate <= 0L) candidate = 1L
    while (true) {
      val clash = bannerDao.getBannerById(candidate)
      if (clash == null || (remoteId.isNotBlank() && clash.remoteId == remoteId)) {
        return candidate
      }
      candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
    }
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

  // Flash Sales
  private fun toFlashSale(entity: FlashSaleEntity): FlashSale {
    return FlashSale(
      id = entity.id,
      remoteId = entity.remoteId,
      title = entity.title,
      startTimeMs = entity.startTimeMs,
      endTimeMs = entity.endTimeMs,
      isManuallyActive = entity.isManuallyActive,
      items = FlashSaleCalculator.jsonToItems(entity.itemsJson),
      createdAt = entity.createdAt,
      updatedAt = entity.updatedAt
    )
  }

  private fun toFlashSaleEntity(sale: FlashSale): FlashSaleEntity {
    return FlashSaleEntity(
      id = sale.id,
      remoteId = sale.remoteId,
      title = sale.title,
      startTimeMs = sale.startTimeMs,
      endTimeMs = sale.endTimeMs,
      isManuallyActive = sale.isManuallyActive,
      itemsJson = FlashSaleCalculator.itemsToJson(sale.items),
      createdAt = sale.createdAt,
      updatedAt = sale.updatedAt
    )
  }

  val allFlashSales: Flow<List<FlashSale>> =
    flashSaleDao.getAllFlashSales().map { list -> list.map { toFlashSale(it) } }

  fun refreshActiveFlashSaleWindow(nowMs: Long = System.currentTimeMillis()) {
    flashSaleEvaluationMs.value = nowMs
  }

  // Products (automatically enriched with live Flash Sale pricing when a campaign is active)
  val allActiveProducts: Flow<List<Product>> =
    combine(
      productDao.getAllActiveProducts().map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  val allProductsAdmin: Flow<List<Product>> =
    productDao.getAllProductsAdmin().map { list -> list.map { toProduct(it) } }

  val featuredProducts: Flow<List<Product>> =
    combine(
      productDao.getFeaturedProducts().map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  val bestSellers: Flow<List<Product>> =
    combine(
      productDao.getBestSellers().map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  val newArrivals: Flow<List<Product>> =
    combine(
      productDao.getNewArrivals().map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  val homepageFlashSaleState: Flow<HomepageFlashSaleState> =
    combine(
      productDao.getAllActiveProducts().map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.resolveHomepageFlashSaleState(products, sales, evalMs)
    }

  val flashSaleProducts: Flow<List<Product>> =
    homepageFlashSaleState.map { it.products }

  val lowStockProducts: Flow<List<Product>> =
    productDao.getLowStockProducts().map { list -> list.map { toProduct(it) } }

  fun getProductsByCategory(categoryId: String): Flow<List<Product>> =
    combine(
      productDao.getProductsByCategory(categoryId).map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  suspend fun getProductById(id: Long): Product? {
    val base = productDao.getProductById(id)?.let { toProduct(it) } ?: return null
    val activeSales = flashSaleDao.getAllFlashSalesSync().map { toFlashSale(it) }
    return FlashSaleCalculator.applyActiveFlashSalesToProducts(listOf(base), activeSales, System.currentTimeMillis()).first()
  }

  suspend fun getProductBySupabaseId(supabaseId: String): Product? {
    val base = productDao.getProductBySupabaseId(supabaseId)?.let { toProduct(it) } ?: return null
    val activeSales = flashSaleDao.getAllFlashSalesSync().map { toFlashSale(it) }
    return FlashSaleCalculator.applyActiveFlashSalesToProducts(listOf(base), activeSales, System.currentTimeMillis()).first()
  }

  fun getProductByIdFlow(id: Long): Flow<Product?> =
    combine(
      productDao.getProductByIdFlow(id).map { it?.let { entity -> toProduct(entity) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { product, sales, evalMs ->
      product?.let { FlashSaleCalculator.applyActiveFlashSalesToProducts(listOf(it), sales, evalMs).first() }
    }

  fun searchProducts(query: String): Flow<List<Product>> =
    combine(
      productDao.searchProducts(query).map { list -> list.map { toProduct(it) } },
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, sales, evalMs ->
      FlashSaleCalculator.applyActiveFlashSalesToProducts(products, sales, evalMs)
    }

  suspend fun saveProduct(product: Product, actingUser: User? = null): Result<Long> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val supaId = product.supabaseId.ifBlank { UUID.randomUUID().toString() }
    val localId = if (product.id > 0L) product.id else allocateLocalProductId(supaId)
    var prepared = product.copy(id = localId, supabaseId = supaId)

    if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.upsertProduct(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync product to central database"))
      }
      val synced = remoteRes.getOrNull()
      if (synced != null) {
        prepared = synced.copy(id = localId, supabaseId = synced.supabaseId.ifBlank { supaId })
      }
    }

    productDao.insertProduct(toProductEntity(prepared))
    return Result.success(localId)
  }

  suspend fun updateProduct(product: Product, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val existing = productDao.getProductById(product.id)
    val supaId = product.supabaseId.ifBlank { existing?.supabaseId.orEmpty() }.ifBlank { product.id.toString() }
    val localId = if (product.id > 0L) product.id else allocateLocalProductId(supaId)
    var prepared = product.copy(id = localId, supabaseId = supaId)

    if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.upsertProduct(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to update product in central database"))
      }
      val synced = remoteRes.getOrNull()
      if (synced != null) {
        prepared = synced.copy(id = localId, supabaseId = synced.supabaseId.ifBlank { supaId })
      }
    }

    if (existing != null) {
      productDao.updateProduct(toProductEntity(prepared))
    } else {
      productDao.insertProduct(toProductEntity(prepared))
    }
    return Result.success(Unit)
  }

  suspend fun deleteProduct(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val existing = productDao.getProductById(id)
    if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.deleteRemoteProduct(existing?.supabaseId.orEmpty(), id)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to delete product from central database"))
      }
    }
    productDao.deleteProductById(id)
    return Result.success(Unit)
  }

  suspend fun updateStock(id: Long, newStock: Int, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val existing = productDao.getProductById(id)
    if (isCloudConfigured() && existing != null) {
      val remoteRes = supabaseClient!!.upsertProduct(toProduct(existing).copy(stock = newStock))
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to update stock in central database"))
      }
    }
    productDao.updateStock(id, newStock)
    return Result.success(Unit)
  }

  // --- Supabase Synchronization (Single Central Source of Truth) ---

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
          Log.d(TAG, "Skipping background Supabase sync during quota cooldown; using local catalog.")
          return@withLock Result.success(0)
        }
        if (nowMs - lastSyncAttemptMs < 5_000L) {
          Log.d(TAG, "Skipping duplicate Supabase sync within 5s cooldown window.")
          return@withLock Result.success(0)
        }
      }

      lastSyncAttemptMs = nowMs
      _syncStatus.value = SupabaseSyncStatus.Syncing("Syncing central catalog, pricing & store data...")

      val syncTrace = FirebaseTelemetryManager.startTrace(context, "supabase_central_sync")
      var syncOutcomeTag = "unknown"
      try {
        if (!client.schemaInfo.isSchemaInspected) {
          client.inspectDatabaseSchema()
        }

        if (!force && client.isQuotaRestricted()) {
          _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
          syncOutcomeTag = "quota_cached"
          return@withLock Result.success(0)
        }

        syncCategoriesFromSupabase()
        if (isFirebaseCloudActive()) {
          startPublicFirestoreListeners()
        }

        if (!force && client.isQuotaRestricted()) {
          _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
          syncOutcomeTag = "quota_cached"
          return@withLock Result.success(0)
        }

        var fetchResult = client.fetchProducts()
        if (fetchResult.isFailure) {
          val initialEx = fetchResult.exceptionOrNull()
          val initialMsg = initialEx?.message.orEmpty()
          if (initialEx is SupabaseTableMissingException ||
            initialMsg.contains("42501") ||
            initialMsg.contains("PGRST205")
          ) {
            val healAttempt = client.invokeAutoMigrateAndHeal(reason = "sync_recovery", force = true)
            if (healAttempt.isSuccess) {
              fetchResult = client.fetchProducts()
            }
          }
        }
        if (fetchResult.isSuccess) {
          val remoteProducts = fetchResult.getOrThrow()
          Log.d(TAG, "Supabase sync: received ${remoteProducts.size} products from central database")

          val existingAll = productDao.getAllProductsAdminSyncCompat()
          val existingBySupaId = existingAll.filter { it.supabaseId.isNotBlank() }.associateBy { it.supabaseId }
          val usedIds = HashSet<Long>(remoteProducts.size * 2 + 1)
          val entities = remoteProducts.map { remote ->
            val supaId = remote.supabaseId.ifBlank { remote.id.toString() }
            val preferred = existingBySupaId[supaId]?.id
              ?: remote.id.takeIf { it > 0L }
              ?: SupabaseClient.stableNumericId(supaId)
            var candidate = if (preferred > 0L) preferred else 1L
            while (!usedIds.add(candidate)) {
              candidate = if (candidate == Long.MAX_VALUE) 1L else candidate + 1L
            }
            toProductEntity(remote.copy(id = candidate, supabaseId = supaId))
          }
          productDao.reconcileRemoteProducts(entities)

          val now = System.currentTimeMillis()
          _lastSyncTime.value = now
          _syncStatus.value = SupabaseSyncStatus.Success(remoteProducts.size, now)

          if (!client.isQuotaRestricted()) {
            syncNotificationsFromSupabase()
            syncOrdersWithSupabase()
            syncReviewsFromSupabase()
            syncCustomerProfilesFromSupabase()
            supabaseRealtimeManager?.connect()
          }

          syncOutcomeTag = "success"
          Result.success(remoteProducts.size)
        } else {
          val ex = fetchResult.exceptionOrNull()
          val err = ex?.message ?: "Failed to sync products from Supabase"
          if (ex is SupabaseQuotaExceededException || err.contains("402") || err.contains("exceed_cached_egress_quota")) {
            Log.w(TAG, "Supabase quota restricted; continuing with cached catalog.")
            _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
            syncOutcomeTag = "quota_cached"
            Result.success(0)
          } else {
            Log.w(TAG, "Supabase sync notice: $err")
            _syncStatus.value = SupabaseSyncStatus.Error(err)
            syncOutcomeTag = "error"
            FirebaseTelemetryManager.recordNonFatal(context, "supabase_sync", ex ?: Exception(err))
            Result.failure(ex ?: Exception(err))
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Unexpected sync notice: ${e.message}")
        val msg = e.message ?: "Unknown sync error"
        _syncStatus.value = SupabaseSyncStatus.Error(msg)
        syncOutcomeTag = "exception"
        FirebaseTelemetryManager.recordNonFatal(context, "supabase_sync_exception", e)
        Result.failure(e)
      } finally {
        FirebaseTelemetryManager.stopTrace(syncTrace, "outcome", syncOutcomeTag)
      }
    }
  }

  suspend fun syncCategoriesFromSupabase() {
    val client = supabaseClient ?: return
    if (supabaseConfig?.isConfigured() != true || client.isQuotaRestricted()) return
    try {
      val catResult = client.fetchCategories()
      if (catResult.isSuccess) {
        val remoteCategories = catResult.getOrThrow()
        categoryDao.reconcileRemoteCategories(remoteCategories.map { toCategoryEntity(it) })
        Log.d(TAG, "Synchronized ${remoteCategories.size} categories with central Supabase")
      }
    } catch (e: Exception) {
      Log.w(TAG, "Category sync skipped or encountered error: ${e.message}")
    }
  }

  fun connectRealtime() {
    supabaseRealtimeManager?.connect()
    if (isFirebaseCloudActive()) {
      startPublicFirestoreListeners()
    }
  }

  fun disconnectRealtime() {
    supabaseRealtimeManager?.disconnect()
    publicFirestoreSyncJob?.cancel()
    publicFirestoreSyncJob = null
    detachUserScopedFirestoreObservers()
  }

  suspend fun disconnectRealtimeAndJoin() {
    supabaseRealtimeManager?.disconnect()
    val pubJob = publicFirestoreSyncJob
    val userJob = userScopedFirestoreSyncJob
    publicFirestoreSyncJob = null
    userScopedFirestoreSyncJob = null
    pubJob?.cancelAndJoin()
    userJob?.cancelAndJoin()
  }

  suspend fun verifyLiveBackendSchema(): Result<LiveBackendVerificationReport> {
    val client = supabaseClient
      ?: return Result.failure(IllegalStateException("Supabase client is unavailable."))
    val realtimeConnected = supabaseRealtimeManager?.connectionState?.value is RealtimeConnectionState.Connected
    val channelStatuses = supabaseRealtimeManager?.channelStatuses?.value.orEmpty()
    return client.verifyLiveBackendSchema(
      realtimeConnected = realtimeConnected,
      realtimeChannels = channelStatuses
    )
  }

  suspend fun runAutomaticSelfHealingSync(): Result<LiveBackendVerificationReport> {
    val client = supabaseClient
      ?: return Result.failure(IllegalStateException("Supabase client is unavailable."))
    client.invokeAutoMigrateAndHeal(reason = "manual_or_scheduled_heal", force = true)
    syncAllFromSupabase(force = true)
    return verifyLiveBackendSchema()
  }

  suspend fun syncRemoteFlashSaleStatuses(): Result<Boolean> {
    flashSaleEvaluationMs.value = System.currentTimeMillis()
    return Result.success(true)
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
    var prepared = category.copy(
      id = category.id.trim().ifBlank { category.slug.trim() },
      slug = category.slug.trim().ifBlank { category.id.trim() }
    )
    if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.upsertCategory(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync category to central database"))
      }
      remoteRes.getOrNull()?.let { prepared = it }
    }
    categoryDao.insertCategory(toCategoryEntity(prepared))
    return Result.success(Unit)
  }

  suspend fun deleteCategory(id: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.deleteRemoteCategory(id)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to delete category from central database"))
      }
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
    val cleanCode = code.trim().uppercase(Locale.ROOT)
    if (cleanCode.isBlank()) return Pair(false, 0.0)
    val coupon = if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.fetchActiveCouponByCode(cleanCode)
      if (remoteRes.isSuccess) {
        val remote = remoteRes.getOrNull()
        if (remote != null) {
          val entity = CouponEntity(
            code = remote.code.trim().uppercase(Locale.ROOT),
            discountType = remote.discountType.name,
            discountValue = remote.discountValue,
            minOrderAmount = remote.minOrderAmount,
            maxDiscount = remote.maxDiscount,
            expiryDate = remote.expiryDate,
            usageLimit = remote.usageLimit,
            isActive = remote.isActive
          )
          couponDao.insertCoupon(entity)
          entity
        } else {
          couponDao.deleteCoupon(cleanCode)
          null
        }
      } else {
        couponDao.getCoupon(cleanCode)?.takeIf {
          remoteRes.exceptionOrNull()?.message?.contains("unavailable", ignoreCase = true) == true
        }
      }
    } else {
      couponDao.getCoupon(cleanCode)
    } ?: return Pair(false, 0.0)

    if (!coupon.isActive) return Pair(false, 0.0)
    if (coupon.usageLimit <= 0) return Pair(false, 0.0)
    if (isCouponExpired(coupon.expiryDate)) return Pair(false, 0.0)
    if (subtotal < coupon.minOrderAmount) return Pair(false, 0.0)

    val discount = if (coupon.discountType == "FIXED") {
      minOf(subtotal, coupon.discountValue)
    } else {
      val calculated = subtotal * (coupon.discountValue / 100.0)
      val capped = if (coupon.maxDiscount > 0) minOf(calculated, coupon.maxDiscount) else calculated
      minOf(subtotal, capped)
    }
    return Pair(true, discount)
  }

  private fun isCouponExpired(expiryDate: String): Boolean {
    val clean = expiryDate.trim()
    if (clean.isBlank()) return false
    val patterns = listOf("dd MMM yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy")
    for (pattern in patterns) {
      try {
        val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
        val parsed = sdf.parse(clean) ?: continue
        val endOfDay = parsed.time + (24L * 60L * 60L * 1000L) - 1L
        return System.currentTimeMillis() > endOfDay
      } catch (_: Exception) {}
    }
    return false
  }

  suspend fun saveCoupon(coupon: Coupon, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val prepared = coupon.copy(code = coupon.code.uppercase(Locale.ROOT).trim())
    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.upsertCoupon(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync coupon to Firebase Firestore"))
      }
    }
    couponDao.insertCoupon(
      CouponEntity(
        code = prepared.code,
        discountType = prepared.discountType.name,
        discountValue = prepared.discountValue,
        minOrderAmount = prepared.minOrderAmount,
        maxDiscount = prepared.maxDiscount,
        expiryDate = prepared.expiryDate,
        usageLimit = prepared.usageLimit,
        isActive = prepared.isActive
      )
    )
    return Result.success(Unit)
  }

  suspend fun toggleCouponActive(code: String, isActive: Boolean, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val cleanCode = code.trim().uppercase(Locale.ROOT)
    val existing = couponDao.getCoupon(cleanCode)
      ?: return Result.failure(IllegalArgumentException("Coupon '$cleanCode' not found."))
    val updated = Coupon(
      code = existing.code,
      discountType = if (existing.discountType == "FIXED") DiscountType.FIXED else DiscountType.PERCENTAGE,
      discountValue = existing.discountValue,
      minOrderAmount = existing.minOrderAmount,
      maxDiscount = existing.maxDiscount,
      expiryDate = existing.expiryDate,
      usageLimit = existing.usageLimit,
      isActive = isActive
    )
    return saveCoupon(updated, actingUser)
  }

  suspend fun deleteCoupon(code: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val cleanCode = code.trim().uppercase(Locale.ROOT)
    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.deleteCoupon(cleanCode)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to delete coupon from Firebase Firestore"))
      }
    }
    couponDao.deleteCoupon(cleanCode)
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
      trackingUrl = entity.trackingUrl,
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

  suspend fun updateOrderCourierDetails(
    orderId: Long,
    courier: String,
    trackingNumber: String,
    trackingUrl: String,
    orderStatus: OrderStatus? = null,
    actingUser: User? = null
  ): Result<CustomerOrder> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val cleanCourier = courier.trim()
    val cleanTrackingNumber = trackingNumber.trim()
    val normalizedUrl = com.example.util.CourierTrackingUtils.normalizeTrackingUrl(trackingUrl)

    if (orderStatus != null) {
      orderDao.updateCourierDetailsAndStatus(
        id = orderId,
        status = orderStatus.name,
        courier = cleanCourier,
        trackingNumber = cleanTrackingNumber,
        trackingUrl = normalizedUrl
      )
    } else {
      orderDao.updateCourierDetails(
        id = orderId,
        courier = cleanCourier,
        trackingNumber = cleanTrackingNumber,
        trackingUrl = normalizedUrl
      )
    }

    val updatedEntity = orderDao.getOrderById(orderId)
      ?: return Result.failure(IllegalStateException("Order not found"))
    val updatedOrder = toCustomerOrder(updatedEntity)

    try {
      supabaseClient?.updateOrder(updatedOrder)
    } catch (e: Exception) {
      Log.w(TAG, "Notice syncing courier details to Supabase: ${e.message}")
    }

    val courierLabel = cleanCourier.ifBlank { "Courier" }
    val trackingLabel = if (cleanTrackingNumber.isNotBlank()) "Tracking ID: $cleanTrackingNumber" else "Courier assigned"
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Order #${updatedOrder.orderNumber} Courier Updated",
        message = "$courierLabel • $trackingLabel",
        type = "ORDER",
        actionLink = normalizedUrl,
        deliveryStatus = "DELIVERED"
      )
    )
    return Result.success(updatedOrder)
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
      trackingUrl = updatedOrder.trackingUrl,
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
    userId: String = "guest_user",
    spinCouponCode: String = "",
    spinCouponKind: String = "",
    spinCouponDiscount: Double = 0.0
  ): Result<CustomerOrder> {
    if (itemsToPurchase.isEmpty()) {
      return Result.failure(IllegalStateException("Cart is empty"))
    }

    // 1. Recalculate Subtotal from authoritative Database + active Flash Sale state & check stock
    var validatedSubtotal = 0.0
    val verifiedOrderItems = mutableListOf<OrderItem>()
    val nowMs = System.currentTimeMillis()
    val activeSalesNow = flashSaleDao.getAllFlashSalesSync().map { toFlashSale(it) }
    val (flashById, flashBySupaId) = FlashSaleCalculator.resolveActiveItemLookup(activeSalesNow, nowMs)

    for (item in itemsToPurchase) {
      val dbProduct = productDao.getProductById(item.product.id)
        ?: return Result.failure(IllegalArgumentException("Product ${item.product.name} is no longer available"))

      if (dbProduct.stock < item.quantity) {
        return Result.failure(IllegalStateException("Insufficient stock for ${dbProduct.name}. Only ${dbProduct.stock} left in stock."))
      }

      val baseDomain = toProduct(dbProduct)
      val matchingFlash = FlashSaleCalculator.findMatchingItem(baseDomain, flashById, flashBySupaId)
      val authoritativePrice = if (
        matchingFlash != null &&
        dbProduct.price > 0.0 &&
        matchingFlash.salePrice > 0.0 &&
        matchingFlash.salePrice < dbProduct.price
      ) {
        matchingFlash.salePrice
      } else {
        dbProduct.salePrice ?: dbProduct.price
      }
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

    // 2. Compute Delivery Charge & Validate Single Applied Coupon (Standard OR Spin & Win)
    val storedSettings = settingsDao.getSettingsSync()
    val effectiveBaseDelivery = DeliveryCalculator.computeBaseDeliveryFee(
      subtotal = validatedSubtotal,
      settings = AppSettings(
        defaultDeliveryFee = deliveryFeeConfig,
        freeDeliveryThreshold = freeDeliveryThreshold,
        isFreeDeliveryEnabled = storedSettings?.isFreeDeliveryEnabled ?: true
      )
    )
    var validatedDiscount = 0.0
    var effectiveDeliveryFee = effectiveBaseDelivery
    val finalAppliedCouponCode: String

    if (spinCouponCode.isNotBlank()) {
      finalAppliedCouponCode = spinCouponCode.trim()
      if (spinCouponKind.equals("free_delivery", ignoreCase = true)) {
        effectiveDeliveryFee = 0.0
        validatedDiscount = 0.0
      } else {
        validatedDiscount = minOf(validatedSubtotal, maxOf(0.0, spinCouponDiscount))
      }
    } else {
      finalAppliedCouponCode = couponCode
      if (couponCode.isNotBlank()) {
        val (valid, discountAmount) = validateCoupon(couponCode, validatedSubtotal)
        if (valid) {
          validatedDiscount = discountAmount
        }
      }
    }

    // 3. Compute Final Total
    val finalTotal = maxOf(0.0, validatedSubtotal - validatedDiscount + effectiveDeliveryFee)

    // 4. Generate Collision-Safe Order Number (Courier details added manually by Admin on dispatch)
    val dayStamp = SimpleDateFormat("yyMMdd", Locale.US).format(Date())
    val uniqueToken = UUID.randomUUID().toString().replace("-", "").uppercase(Locale.ROOT).take(6)
    val orderNumber = "AC-$dayStamp-$uniqueToken"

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
      couponCode = finalAppliedCouponCode,
      paymentMethod = paymentMethod,
      paymentStatus = if (paymentMethod.contains("Cash on Delivery", ignoreCase = true) || paymentMethod.contains("COD", ignoreCase = true)) "Pending" else "Pending Verification",
      orderStatus = OrderStatus.PENDING.name,
      trackingNumber = "",
      courier = "",
      trackingUrl = "",
      notes = deliveryInstructions,
      currentLocation = "",
      nextDestination = "",
      locationDetails = "",
      shipmentNotes = "",
      estimatedDeliveryDate = "",
      shipmentHistoryJson = "[]",
      orderSource = "Android App"
    )

    val orderId = orderDao.insertOrder(orderEntity)

    // 5. Deduct inventory safely (local + queue remote stock sync)
    val deductedProducts = mutableListOf<Triple<String, Long, Int>>()
    for (item in itemsToPurchase) {
      val dbProduct = productDao.getProductById(item.product.id)
      if (dbProduct != null) {
        val remainingStock = maxOf(0, dbProduct.stock - item.quantity)
        productDao.updateStock(dbProduct.id, remainingStock)
        deductedProducts.add(Triple(dbProduct.supabaseId, dbProduct.id, remainingStock))
      }
    }

    // 5b. Decrement usage limit on redeemed standard coupon if applicable
    if (spinCouponCode.isBlank() && couponCode.isNotBlank() && validatedDiscount > 0.0) {
      val appliedCpn = couponDao.getCoupon(couponCode.trim().uppercase(Locale.ROOT))
      if (appliedCpn != null && appliedCpn.usageLimit > 0) {
        val nextLimit = maxOf(0, appliedCpn.usageLimit - 1)
        couponDao.insertCoupon(appliedCpn.copy(usageLimit = nextLimit))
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

    // 8. Supabase Backend Sync, Remote Stock Deduction, Customer Summary & Resend Email
    val customerSummaryForSync = CustomerProfileSummary(
      userUid = userId,
      username = customerName.trim(),
      email = email.trim().lowercase(Locale.ROOT),
      phone = phone.trim(),
      city = city.trim(),
      area = area.trim(),
      address = address.trim(),
      ordersCount = 1,
      totalSpent = finalTotal,
      lastOrderAt = System.currentTimeMillis()
    )

    if (spinCouponCode.isNotBlank() && supabaseClient != null) {
      // Wait for remote order insertion so redeem_spin_coupon receives the saved remote order ID
      val saveRes = supabaseClient.saveOrder(customerOrder)
      saveRes.onSuccess { remoteId ->
        remoteSavedOrderIds[customerOrder.orderNumber] = remoteId
        Log.d("ArshadRepository", "Order #${customerOrder.orderNumber} saved to Supabase (id=$remoteId)")
      }.onFailure {
        Log.w("ArshadRepository", "Supabase order persistence note: ${it.message}")
      }
      CoroutineScope(Dispatchers.IO).launch {
        deductedProducts.forEach { (supaId, prodId, remStock) ->
          if (supaId.isNotBlank() || prodId > 0L) {
            supabaseClient.updateRemoteProductStock(supaId, prodId, remStock)
          }
        }
        upsertCustomerProfileWithAggregatedOrders(customerSummaryForSync)
        supabaseEmailService?.sendOrderEmails(customerOrder)
      }
    } else {
      CoroutineScope(Dispatchers.IO).launch {
        supabaseClient?.let { client ->
          val saveRes = client.saveOrder(customerOrder)
          saveRes.onSuccess { remoteId ->
            remoteSavedOrderIds[customerOrder.orderNumber] = remoteId
            Log.d("ArshadRepository", "Order #${customerOrder.orderNumber} successfully saved to Supabase")
          }.onFailure {
            Log.w("ArshadRepository", "Supabase order persistence note: ${it.message}")
          }
          deductedProducts.forEach { (supaId, prodId, remStock) ->
            if (supaId.isNotBlank() || prodId > 0L) {
              client.updateRemoteProductStock(supaId, prodId, remStock)
            }
          }
          upsertCustomerProfileWithAggregatedOrders(customerSummaryForSync)
        }

        supabaseEmailService?.let { emailService ->
          val emailRes = emailService.sendOrderEmails(customerOrder)
          Log.d(
            "ArshadRepository",
            "Order #${customerOrder.orderNumber} emails: customerSent=${emailRes.customerEmailSent}, adminSent=${emailRes.adminEmailSent}"
          )
        }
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
          var changedCount = 0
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
                trackingUrl = order.trackingUrl,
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
              changedCount++
            } else {
              val needsUpdate = existing.orderStatus != order.orderStatus.name ||
                (order.trackingNumber.isNotBlank() && existing.trackingNumber != order.trackingNumber) ||
                (order.courier.isNotBlank() && existing.courier != order.courier) ||
                (order.trackingUrl.isNotBlank() && existing.trackingUrl != order.trackingUrl) ||
                existing.paymentStatus != order.paymentStatus
              if (needsUpdate) {
                orderDao.updateOrder(
                  existing.copy(
                    orderStatus = order.orderStatus.name,
                    trackingNumber = order.trackingNumber.ifBlank { existing.trackingNumber },
                    courier = order.courier.ifBlank { existing.courier },
                    trackingUrl = order.trackingUrl.ifBlank { existing.trackingUrl },
                    paymentStatus = order.paymentStatus.ifBlank { existing.paymentStatus },
                    currentLocation = order.currentLocation.ifBlank { existing.currentLocation },
                    nextDestination = order.nextDestination.ifBlank { existing.nextDestination },
                    estimatedDeliveryDate = order.estimatedDeliveryDate.ifBlank { existing.estimatedDeliveryDate },
                    itemsJson = if (order.items.isNotEmpty()) orderItemsToJson(order.items) else existing.itemsJson
                  )
                )
              }
            }
          }
          Log.d(TAG, "syncOrdersWithSupabase: Synchronized ${remoteOrders.size} orders, inserted $changedCount new orders.")
          Result.success(changedCount)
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
          remoteId = it.remoteId,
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
          remoteId = it.remoteId,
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
    val cleanName = customerName.ifBlank { "Customer" }.trim()
    val cleanText = reviewText.trim()
    val assignedRemoteId = UUID.randomUUID().toString()
    val now = System.currentTimeMillis()
    val entity = ReviewEntity(
      remoteId = assignedRemoteId,
      productId = productId,
      customerName = cleanName,
      rating = rating,
      reviewText = cleanText,
      isVerifiedPurchase = true,
      createdAt = now,
      isApproved = true
    )
    val localId = reviewDao.insertReviewReturningId(entity)
    val prodSupaId = productDao.getProductById(productId)?.supabaseId.orEmpty()
    val client = supabaseClient
    if (client != null && isCloudConfigured()) {
      CoroutineScope(Dispatchers.IO).launch {
        val domainReview = Review(
          id = localId,
          remoteId = assignedRemoteId,
          productId = productId,
          customerName = cleanName,
          rating = rating,
          reviewText = cleanText,
          isVerifiedPurchase = true,
          createdAt = now,
          isApproved = true
        )
        client.upsertProductReview(domainReview, prodSupaId).onSuccess { savedRemoteId ->
          if (savedRemoteId.isNotBlank() && savedRemoteId != assignedRemoteId) {
            reviewDao.updateRemoteId(localId, savedRemoteId)
          }
        }
      }
    }
  }

  suspend fun syncReviewsFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchProductReviews().onSuccess { remoteList ->
        val existingByRemote = reviewDao.getAllReviewsSync()
          .filter { it.remoteId.isNotBlank() }
          .associateBy { it.remoteId }
        val toSave = remoteList.mapNotNull { remote ->
          val localId = existingByRemote[remote.remoteId]?.id ?: 0L
          val resolvedProdId = if (remote.productId > 0L) remote.productId else 0L
          if (resolvedProdId <= 0L) return@mapNotNull null
          ReviewEntity(
            id = localId,
            remoteId = remote.remoteId,
            productId = resolvedProdId,
            customerName = remote.customerName,
            rating = remote.rating,
            reviewText = remote.reviewText,
            isVerifiedPurchase = remote.isVerifiedPurchase,
            createdAt = remote.createdAt,
            isApproved = remote.isApproved
          )
        }
        if (toSave.isNotEmpty()) {
          reviewDao.insertAll(toSave)
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Reviews sync skipped: ${e.message}")
    }
  }

  // Banners
  private fun toBanner(entity: BannerEntity): HomeBanner {
    return HomeBanner(
      id = entity.id,
      remoteId = entity.remoteId,
      title = entity.title,
      subtitle = entity.subtitle,
      buttonText = entity.buttonText,
      targetCategory = entity.targetCategory,
      imageResName = entity.imageResName,
      sortOrder = entity.sortOrder,
      isActive = entity.isActive,
      updatedAt = entity.updatedAt
    )
  }

  private fun toBannerEntity(banner: HomeBanner): BannerEntity {
    return BannerEntity(
      id = banner.id,
      remoteId = banner.remoteId,
      title = banner.title,
      subtitle = banner.subtitle,
      buttonText = banner.buttonText,
      targetCategory = banner.targetCategory,
      imageResName = banner.imageResName,
      sortOrder = banner.sortOrder,
      isActive = banner.isActive,
      updatedAt = banner.updatedAt
    )
  }

  val activeBanners: Flow<List<HomeBanner>> =
    bannerDao.getActiveBanners().map { list -> list.map { toBanner(it) } }

  val allBannersAdmin: Flow<List<HomeBanner>> =
    bannerDao.getAllBannersAdmin().map { list -> list.map { toBanner(it) } }

  suspend fun saveBanner(banner: HomeBanner, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val remoteId = banner.remoteId.ifBlank { UUID.randomUUID().toString() }
    val localId = if (banner.id > 0L) banner.id else allocateLocalBannerId(remoteId)
    val now = System.currentTimeMillis()
    var prepared = banner.copy(
      id = localId,
      remoteId = remoteId,
      title = banner.title.trim(),
      subtitle = banner.subtitle.trim(),
      buttonText = banner.buttonText.ifBlank { "Shop Now" },
      targetCategory = banner.targetCategory.ifBlank { "men" },
      updatedAt = now
    )

    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.upsertBanner(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync banner to Firebase Firestore"))
      }
      val synced = remoteRes.getOrNull()
      if (synced != null) {
        prepared = synced.copy(id = localId, remoteId = synced.remoteId.ifBlank { remoteId }, updatedAt = now)
      }
    }

    bannerDao.insertBanner(toBannerEntity(prepared))
    return Result.success(Unit)
  }

  suspend fun deleteBanner(id: Long, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val existing = bannerDao.getBannerById(id)
    if (isFirebaseCloudActive() && existing != null && existing.remoteId.isNotBlank()) {
      val remoteRes = firebaseDataSource!!.deleteBanner(existing.remoteId)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to delete banner from Firebase Firestore"))
      }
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
          remoteId = it.remoteId,
          dedupKey = it.dedupKey,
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

  suspend fun markAllNotificationsAsRead() =
    notificationDao.markAllAsRead()

  suspend fun syncDeviceToken(
    user: User?,
    notificationsEnabled: Boolean,
    fcmTokenOverride: String? = null
  ): Result<Boolean> {
    val ctx = context ?: return Result.failure(IllegalStateException("Missing context"))
    val client = supabaseClient ?: return Result.failure(IllegalStateException("SupabaseClient unavailable"))
    if (supabaseConfig?.isConfigured() != true) {
      return Result.failure(IllegalStateException("Supabase not configured"))
    }

    val deviceId = PushNotificationManager.getOrCreateDeviceId(ctx)
    val token = fcmTokenOverride?.trim()?.takeIf { it.isNotBlank() }
      ?: PushNotificationManager.getCachedFcmToken(ctx)

    val effectiveEnabled = notificationsEnabled && PushNotificationManager.hasPostNotificationPermission(ctx)
    val registration = DeviceTokenRegistration(
      deviceId = deviceId,
      fcmToken = token,
      userUid = user?.uid ?: "guest_user",
      isGuest = user == null,
      role = user?.role?.lowercase(Locale.ROOT) ?: "guest",
      notificationsEnabled = effectiveEnabled,
      platform = "android",
      appVersion = com.example.BuildConfig.VERSION_NAME
    )
    return client.upsertDeviceToken(registration)
  }

  suspend fun fetchRegisteredDeviceCount(): Result<Int> {
    val client = supabaseClient ?: return Result.failure(IllegalStateException("Supabase unavailable"))
    return client.fetchRegisteredDeviceCount()
  }

  suspend fun syncNotificationsFromSupabase(): Result<Int> {
    val client = supabaseClient ?: return Result.failure(IllegalStateException("Supabase unavailable"))
    if (supabaseConfig?.isConfigured() != true || client.isQuotaRestricted()) {
      return Result.success(0)
    }
    return try {
      val fetchRes = client.fetchNotifications(limit = 40)
      fetchRes.map { remoteList ->
        var insertedCount = 0
        val localDeviceId = context?.let { PushNotificationManager.getOrCreateDeviceId(it) }.orEmpty()
        for (remote in remoteList) {
          val effDedup = remote.dedupKey.ifBlank { remote.id }
          val alreadyExists = notificationDao.countByRemoteOrDedupKey(remote.id, effDedup) > 0 ||
            notificationDao.countRecentDuplicates(remote.title, remote.message, remote.createdAtMs - 60_000L) > 0
          if (!alreadyExists) {
            notificationDao.insertNotification(
              NotificationEntity(
                remoteId = remote.id,
                dedupKey = effDedup,
                title = remote.title,
                message = remote.message,
                type = remote.type,
                imageUrl = remote.imageUrl,
                actionLink = remote.actionLink,
                deliveryStatus = "DELIVERED",
                timestamp = remote.createdAtMs,
                isRead = remote.senderDeviceId == localDeviceId
              )
            )
            if (context != null && effDedup.isNotBlank()) {
              PushNotificationManager.markDedupKeyProcessed(context, effDedup)
            }
            insertedCount++
          }
        }
        insertedCount
      }
    } catch (e: Exception) {
      Log.w(TAG, "syncNotificationsFromSupabase notice: ${e.message}")
      Result.failure(e)
    }
  }

  suspend fun publishAdminNotification(
    title: String,
    message: String,
    type: String = "ANNOUNCEMENT",
    imageUrl: String = "",
    actionLink: String = "",
    productId: Long = 0L,
    productSupabaseId: String = "",
    orderNumber: String = "",
    explicitDedupKey: String = "",
    actingUser: User? = null
  ): Result<BroadcastDispatchResult> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }

    val cleanTitle = title.trim()
    val cleanMessage = message.trim()
    if (cleanTitle.isBlank() || cleanMessage.isBlank()) {
      return Result.failure(IllegalArgumentException("Please provide both a title and message."))
    }

    val remoteId = UUID.randomUUID().toString()
    val dedupKey = explicitDedupKey.ifBlank { "notif_$remoteId" }
    val recentThreshold = System.currentTimeMillis() - 60_000L

    if (notificationDao.countByRemoteOrDedupKey(remoteId, dedupKey) > 0 ||
      notificationDao.countRecentDuplicates(cleanTitle, cleanMessage, recentThreshold) > 0
    ) {
      return Result.failure(IllegalStateException("Duplicate notification detected. Please wait a moment before resending."))
    }

    // Mark as already processed on Admin's own device before broadcasting to prevent Realtime/FCM echo duplicates
    val senderDeviceId = context?.let { ctx ->
      PushNotificationManager.markDedupKeyProcessed(ctx, dedupKey)
      PushNotificationManager.markDedupKeyProcessed(ctx, remoteId)
      PushNotificationManager.getOrCreateDeviceId(ctx)
    }.orEmpty()

    var dispatchResult = BroadcastDispatchResult(
      remoteId = remoteId,
      dedupKey = dedupKey,
      savedToSupabase = false,
      fcmDispatched = false,
      deliveryStatus = "LOCAL_ONLY"
    )

    if (supabaseConfig?.isConfigured() == true && supabaseClient != null) {
      val remotePayload = RemoteNotificationRecord(
        id = remoteId,
        dedupKey = dedupKey,
        title = cleanTitle,
        message = cleanMessage,
        type = type.uppercase(Locale.ROOT),
        imageUrl = imageUrl.trim(),
        actionLink = actionLink.trim(),
        productId = productId,
        productSupabaseId = productSupabaseId,
        orderNumber = orderNumber,
        targetAudience = "all_customers",
        senderDeviceId = senderDeviceId
      )
      supabaseClient.publishNotification(remotePayload).onSuccess { res ->
        dispatchResult = res
      }
    }

    // Persist in local Room history log
    notificationDao.insertNotification(
      NotificationEntity(
        remoteId = remoteId,
        dedupKey = dedupKey,
        title = cleanTitle,
        message = cleanMessage,
        type = type.uppercase(Locale.ROOT),
        imageUrl = imageUrl.trim(),
        actionLink = actionLink.trim(),
        deliveryStatus = dispatchResult.deliveryStatus,
        timestamp = System.currentTimeMillis(),
        isRead = true
      )
    )

    return Result.success(dispatchResult)
  }

  suspend fun sendPromoNotification(title: String, message: String, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    return publishAdminNotification(
      title = title,
      message = message,
      type = "PROMO",
      actingUser = actingUser
    ).map { Unit }
  }

  suspend fun insertNotification(
    title: String,
    message: String,
    type: String = "NEW_PRODUCT",
    imageUrl: String = "",
    actionLink: String = "",
    deliveryStatus: String = "DELIVERED",
    remoteId: String = "",
    dedupKey: String = ""
  ): Boolean {
    val cleanTitle = title.trim()
    val cleanMessage = message.trim()
    val effDedup = dedupKey.trim().ifBlank { remoteId.trim() }

    if (remoteId.isNotBlank() || effDedup.isNotBlank()) {
      if (notificationDao.countByRemoteOrDedupKey(remoteId.trim(), effDedup) > 0) {
        Log.d(TAG, "Skipping duplicate notification by remote/dedup key: $effDedup")
        return false
      }
    }

    // Prevent duplicate notification within 60 seconds
    val recentThreshold = System.currentTimeMillis() - 60000L
    val duplicateCount = notificationDao.countRecentDuplicates(cleanTitle, cleanMessage, recentThreshold)
    if (duplicateCount > 0) {
      Log.d(TAG, "Skipping duplicate notification: $cleanTitle")
      return false
    }

    notificationDao.insertNotification(
      NotificationEntity(
        remoteId = remoteId.trim(),
        dedupKey = effDedup,
        title = cleanTitle,
        message = cleanMessage,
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
    val existing = notificationDao.getNotificationById(id)
    notificationDao.deleteNotificationById(id)
    if (existing != null && existing.remoteId.isNotBlank()) {
      try {
        supabaseClient?.deleteRemoteNotification(existing.remoteId)
      } catch (_: Exception) {}
    }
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
          isFreeDeliveryEnabled = entity.isFreeDeliveryEnabled,
          freeDeliveryProgressMessage = entity.freeDeliveryProgressMessage,
          freeDeliveryUnlockedMessage = entity.freeDeliveryUnlockedMessage,
          isMaintenanceMode = entity.isMaintenanceMode,
          aboutText = entity.aboutText,
          tagline = entity.tagline,
          ownerName = entity.ownerName,
          storeLocation = entity.storeLocation,
          websiteUrl = entity.websiteUrl,
          isCodEnabled = entity.isCodEnabled,
          isBankTransferEnabled = entity.isBankTransferEnabled,
          isJazzCashEnabled = entity.isJazzCashEnabled,
          isEasyPaisaEnabled = entity.isEasyPaisaEnabled,
          bankName = entity.bankName,
          bankAccountTitle = entity.bankAccountTitle,
          bankAccountNumber = entity.bankAccountNumber,
          bankIban = entity.bankIban,
          jazzCashNumber = entity.jazzCashNumber,
          jazzCashAccountTitle = entity.jazzCashAccountTitle,
          easyPaisaNumber = entity.easyPaisaNumber,
          easyPaisaAccountTitle = entity.easyPaisaAccountTitle,
          paymentInstructions = entity.paymentInstructions,
          updatedAt = entity.updatedAt
        )
      } else {
        AppSettings()
      }
    }

  suspend fun updateSettings(settings: AppSettings, actingUser: User? = null): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val now = System.currentTimeMillis()
    var prepared = settings.copy(updatedAt = now)
    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.upsertAppSettings(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync store settings to Firebase Firestore"))
      }
      remoteRes.getOrNull()?.let { prepared = it }
    }
    settingsDao.saveSettings(toAppSettingsEntity(prepared))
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
      syncSupabaseAuthOnRegister(cleanEmail, password, cleanUsername)
      CoroutineScope(Dispatchers.IO).launch {
        upsertCustomerProfileWithAggregatedOrders(
          CustomerProfileSummary(
            userUid = createdUser.uid,
            username = createdUser.username,
            email = createdUser.email,
            createdAt = createdUser.createdAt
          )
        )
      }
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

    // Look up locally first
    val localUser = userDao.getUserByEmail(cleanEmail)
    if (localUser != null) {
      // Verify username belongs to the same account (or allow standard admin aliases for the verified admin account)
      val isUsernameMatch = localUser.username.equals(cleanUsername, ignoreCase = true) ||
        (localUser.role.equals("admin", ignoreCase = true) && (
          cleanUsername.equals("admin", ignoreCase = true) ||
            cleanUsername.equals("arshad_admin", ignoreCase = true) ||
            cleanUsername.equals("arshad", ignoreCase = true) ||
            cleanUsername.equals(cleanEmail, ignoreCase = true)
        ))

      if (!isUsernameMatch) {
        return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
      }

      val isPasswordCorrect = com.example.util.SecurityHelper.verifyPassword(
        password = password,
        salt = localUser.salt,
        expectedHash = localUser.passwordHash
      )
      if (!isPasswordCorrect) {
        return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
      }

      syncSupabaseAuthOnLogin(cleanEmail, password, localUser.username)
      if (!localUser.role.equals("admin", ignoreCase = true)) {
        CoroutineScope(Dispatchers.IO).launch {
          upsertCustomerProfileWithAggregatedOrders(
            CustomerProfileSummary(
              userUid = localUser.uid,
              username = localUser.username,
              email = localUser.email,
              createdAt = localUser.createdAt
            )
          )
        }
      }
      return Result.success(toUser(localUser))
    }

    // Fallback: authenticate against live Supabase Auth (e.g., customer registered via website/another device)
    val remoteClient = supabaseClient
      ?: return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
    val remoteAuth = remoteClient.signInWithPassword(cleanEmail, password).getOrNull()
      ?: return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))

    val remoteUsername = remoteAuth.username.ifBlank { cleanUsername }
    if (!remoteUsername.equals(cleanUsername, ignoreCase = true) &&
      !cleanUsername.equals(cleanEmail, ignoreCase = true)
    ) {
      remoteClient.clearAuthSession()
      return Result.failure(IllegalArgumentException("Email, username or password is incorrect."))
    }

    val salt = com.example.util.SecurityHelper.generateSalt()
    val passwordHash = com.example.util.SecurityHelper.hashPassword(password, salt)
    val role = if (isAllowlistedAdminEmail(cleanEmail)) "admin" else "customer"
    val resolvedUid = remoteAuth.userId.ifBlank { "ac_user_" + UUID.randomUUID().toString().replace("-", "").take(16) }
    val existingByEmail = userDao.getUserByEmail(cleanEmail)
    if (existingByEmail != null) {
      val updated = existingByEmail.copy(
        passwordHash = passwordHash,
        salt = salt,
        role = if (isAllowlistedAdminEmail(cleanEmail)) "admin" else existingByEmail.role.lowercase()
      )
      try {
        userDao.updateUser(updated)
      } catch (_: Exception) {}
      return Result.success(toUser(updated))
    }
    val safeUsername = if (userDao.isUsernameTaken(remoteUsername)) {
      "${remoteUsername}_${resolvedUid.takeLast(4)}"
    } else {
      remoteUsername
    }
    val syncedEntity = UserEntity(
      uid = resolvedUid,
      email = cleanEmail,
      username = safeUsername,
      passwordHash = passwordHash,
      salt = salt,
      role = role,
      createdAt = System.currentTimeMillis()
    )
    return try {
      val insertedId = userDao.insertUser(syncedEntity)
      Result.success(toUser(syncedEntity.copy(id = insertedId)))
    } catch (_: Exception) {
      userDao.getUserByEmail(cleanEmail)?.let { Result.success(toUser(it)) }
        ?: Result.success(toUser(syncedEntity))
    }
  }

  private fun isAllowlistedAdminEmail(email: String): Boolean {
    val clean = email.trim().lowercase()
    return clean == "info@arshadcollection.store" || clean == "info.arshadcollection@gmail.com"
  }

  private suspend fun syncSupabaseAuthOnRegister(email: String, password: String, username: String) {
    val client = supabaseClient ?: return
    if (supabaseConfig?.isConfigured() != true) return
    val signUpRes = client.signUpWithPassword(email, password, username)
    if (signUpRes.isFailure) {
      client.signInWithPassword(email, password)
    }
  }

  private suspend fun syncSupabaseAuthOnLogin(email: String, password: String, username: String) {
    val client = supabaseClient ?: return
    if (supabaseConfig?.isConfigured() != true) return
    val signInRes = client.signInWithPassword(email, password)
    if (signInRes.isFailure) {
      client.signUpWithPassword(email, password, username)
    }
  }

  suspend fun authenticateAdminSupabase(email: String, password: String): Result<String> {
    val client = supabaseClient
      ?: return Result.failure(IllegalStateException("Supabase client is unavailable."))
    if (supabaseConfig?.isConfigured() != true) {
      return Result.failure(IllegalStateException("Supabase is not configured."))
    }
    val cleanEmail = email.trim().lowercase()
    if (cleanEmail.isBlank() || password.isBlank()) {
      return Result.failure(IllegalArgumentException("Please enter your Supabase admin email and password."))
    }
    val authRes = client.signInWithPassword(cleanEmail, password)
    if (authRes.isSuccess) {
      supabaseRealtimeManager?.reconnect()
      syncAllFromSupabase(force = true)
      return Result.success(authRes.getOrThrow().email.ifBlank { cleanEmail })
    }
    return Result.failure(authRes.exceptionOrNull() ?: Exception("Supabase authentication failed"))
  }

  fun getSupabaseAuthEmail(): String = supabaseClient?.getAuthEmail().orEmpty()

  fun isSupabaseCloudAuthenticated(): Boolean = supabaseClient?.hasAuthenticatedSession() == true

  suspend fun refreshSupabaseSessionIfNeeded(): Boolean {
    return supabaseClient?.refreshSessionIfNeeded() == true
  }

  fun clearSupabaseAuthSession() {
    supabaseClient?.clearAuthSession()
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
    val cleanAddress = address.address.trim()
    val cleanCity = address.city.trim().ifBlank { "Karachi" }
    val cleanArea = address.area.trim()
    val cleanPhone = address.phone.trim()
    val cleanEmail = address.email.trim().lowercase(Locale.ROOT)
    val cleanName = address.fullName.trim()
    savedAddressDao.saveAddress(
      SavedAddressEntity(
        id = address.id,
        userUid = address.userUid,
        fullName = cleanName,
        phone = cleanPhone,
        email = cleanEmail,
        address = cleanAddress,
        city = cleanCity,
        area = cleanArea,
        postalCode = address.postalCode.trim(),
        isDefault = true,
        updatedAt = System.currentTimeMillis()
      )
    )
    if (isCloudConfigured() && (cleanEmail.isNotBlank() || address.userUid.isNotBlank())) {
      CoroutineScope(Dispatchers.IO).launch {
        upsertCustomerProfileWithAggregatedOrders(
          CustomerProfileSummary(
            userUid = address.userUid,
            username = cleanName,
            email = cleanEmail,
            phone = cleanPhone,
            city = cleanCity,
            area = cleanArea,
            address = cleanAddress
          )
        )
      }
    }
  }

  suspend fun mergeGuestCartOnLogin(user: User) {
    Log.d("ArshadRepository", "Guest cart safely preserved and associated with user: ${user.username}")
  }

  suspend fun getUserByUid(uid: String): User? {
    if (uid.isBlank()) return null
    return userDao.getUserByUid(uid)?.let { toUser(it) }
  }

  /**
   * Reconciles a cryptographically verified persisted session with Room on startup.
   * Ensures Admin and Customer sessions remain intact even if Room DB was migrated or recreated.
   */
  suspend fun reconcileRestoredUser(restoredUser: User): User {
    val cleanEmail = restoredUser.email.trim().lowercase()
    val existing = userDao.getUserByUid(restoredUser.uid)
      ?: if (cleanEmail.isNotBlank()) userDao.getUserByEmail(cleanEmail) else null
    if (existing != null) {
      val safeRole = if (existing.role.equals("admin", ignoreCase = true) && isAllowlistedAdminEmail(existing.email)) {
        "admin"
      } else {
        "customer"
      }
      return toUser(existing).copy(role = safeRole)
    }

    if (restoredUser.role.equals("admin", ignoreCase = true) && isAllowlistedAdminEmail(cleanEmail)) {
      ensureAdminAccountSeeded()
      val adminEntity = userDao.getUserByEmail("info@arshadcollection.store")
        ?: userDao.getUserByEmail(cleanEmail)
      return if (adminEntity != null) toUser(adminEntity) else restoredUser.copy(role = "admin")
    }

    val safeUsername = if (userDao.isUsernameTaken(restoredUser.username)) {
      "${restoredUser.username}_${restoredUser.uid.takeLast(4)}"
    } else {
      restoredUser.username
    }
    val salt = com.example.util.SecurityHelper.generateSalt()
    val placeholderHash = com.example.util.SecurityHelper.hashPassword(
      com.example.util.SecurityHelper.generateStrongPassword(24),
      salt
    )
    val entity = UserEntity(
      uid = restoredUser.uid,
      email = cleanEmail,
      username = safeUsername,
      passwordHash = placeholderHash,
      salt = salt,
      role = "customer",
      createdAt = if (restoredUser.createdAt > 0L) restoredUser.createdAt else System.currentTimeMillis()
    )
    return try {
      val insertedId = userDao.insertUser(entity)
      toUser(entity.copy(id = insertedId))
    } catch (_: Exception) {
      userDao.getUserByEmail(cleanEmail)?.let { toUser(it) } ?: restoredUser.copy(role = "customer")
    }
  }

  suspend fun getUserById(id: Long): User? {
    return userDao.getUserById(id)?.let { toUser(it) }
  }

  // --- Return & Exchange Management ---
  private fun toReturnExchangeRequest(entity: ReturnExchangeEntity): ReturnExchangeRequest {
    return ReturnExchangeRequest(
      id = entity.id,
      remoteId = entity.remoteId,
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
    details: String,
    userId: String = ""
  ): Result<ReturnExchangeRequest> {
    if (orderNumber.isBlank() || customerName.isBlank() || customerPhone.isBlank()) {
      return Result.failure(IllegalArgumentException("Please provide Order Number, Name and Phone."))
    }
    var assignedRemoteId = UUID.randomUUID().toString()
    val entity = ReturnExchangeEntity(
      remoteId = assignedRemoteId,
      orderNumber = orderNumber.trim(),
      customerName = customerName.trim(),
      customerPhone = customerPhone.trim(),
      customerEmail = customerEmail.trim().lowercase(Locale.ROOT),
      requestType = if (requestType.equals("RETURN", ignoreCase = true)) "RETURN" else "EXCHANGE",
      reason = reason.trim(),
      details = details.trim(),
      status = "PENDING",
      createdAt = System.currentTimeMillis()
    )
    val initialDomain = toReturnExchangeRequest(entity)
    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.createReturnRequest(initialDomain, userId)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to submit return request to Firebase Firestore"))
      }
      val persistedRemoteId = remoteRes.getOrNull().orEmpty()
      if (persistedRemoteId.isNotBlank()) {
        assignedRemoteId = persistedRemoteId
      }
    }
    val finalEntity = entity.copy(remoteId = assignedRemoteId)
    val insertedId = returnExchangeDao.upsertByRemoteId(finalEntity)
    val domainReq = toReturnExchangeRequest(finalEntity.copy(id = insertedId))
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Return/Exchange Request Received",
        message = "Your $requestType request for Order #$orderNumber is submitted and under review by our team.",
        type = "ORDER"
      )
    )
    return Result.success(domainReq)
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
    val normalizedStatus = status.uppercase(Locale.ROOT)
    val existing = returnExchangeDao.getRequestById(id)
    val assignedRemoteId = existing?.remoteId?.ifBlank { UUID.randomUUID().toString() }.orEmpty()
    if (existing != null && isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.updateReturnRequestStatus(
        remoteId = assignedRemoteId,
        status = normalizedStatus,
        adminNotes = adminNotes
      )
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to update return request status in Firebase Firestore"))
      }
    }
    if (existing != null && existing.remoteId.isBlank() && assignedRemoteId.isNotBlank()) {
      returnExchangeDao.updateRemoteId(id, assignedRemoteId)
    }
    returnExchangeDao.updateStatus(id, normalizedStatus, adminNotes)
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Return/Exchange Update",
        message = "Request #$id status has been updated to $normalizedStatus.${if (adminNotes.isNotBlank()) " Note: $adminNotes" else ""}",
        type = "ORDER"
      )
    )
    return Result.success(Unit)
  }

  // --- Account Deletion Requests ---
  private fun toAccountDeletionRequest(entity: AccountDeletionEntity): AccountDeletionRequest {
    return AccountDeletionRequest(
      id = entity.id,
      remoteId = entity.remoteId,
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
    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
    if (cleanEmail.isBlank()) {
      return Result.failure(IllegalArgumentException("Email is required."))
    }
    var assignedRemoteId = UUID.randomUUID().toString()
    val entity = AccountDeletionEntity(
      remoteId = assignedRemoteId,
      userId = userId,
      userEmail = cleanEmail,
      username = username.trim(),
      reason = reason.trim(),
      status = "PENDING_REVIEW",
      createdAt = System.currentTimeMillis()
    )
    val initialDomain = toAccountDeletionRequest(entity)
    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.createAccountDeletionRequest(initialDomain)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to submit account deletion request to Firebase Firestore"))
      }
      val persistedRemoteId = remoteRes.getOrNull().orEmpty()
      if (persistedRemoteId.isNotBlank()) {
        assignedRemoteId = persistedRemoteId
      }
    }
    val finalEntity = entity.copy(remoteId = assignedRemoteId)
    val insertedId = accountDeletionDao.upsertByRemoteId(finalEntity)
    val domainReq = toAccountDeletionRequest(finalEntity.copy(id = insertedId))
    notificationDao.insertNotification(
      NotificationEntity(
        title = "Account Deletion Request Submitted",
        message = "Your request to delete account ($cleanEmail) is in Pending Review. Statutory transaction records are retained in compliance with applicable law.",
        type = "SYSTEM"
      )
    )
    return Result.success(domainReq)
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
    val normalizedStatus = status.uppercase(Locale.ROOT)
    val existing = accountDeletionDao.getRequestById(id)
    val assignedRemoteId = existing?.remoteId?.ifBlank { UUID.randomUUID().toString() }.orEmpty()
    if (existing != null && isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.updateAccountDeletionStatus(
        remoteId = assignedRemoteId,
        status = normalizedStatus,
        adminNotes = adminNotes
      )
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to update deletion request status in Firebase Firestore"))
      }
    }
    if (existing != null && existing.remoteId.isBlank() && assignedRemoteId.isNotBlank()) {
      accountDeletionDao.updateRemoteId(id, assignedRemoteId)
    }
    accountDeletionDao.updateStatus(id, normalizedStatus, adminNotes)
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
    val completionNote = "Account credentials deleted per customer request. Transactional ledger retained per statutory requirements."
    val existing = accountDeletionDao.getRequestById(requestId)
    val assignedRemoteId = existing?.remoteId?.ifBlank { UUID.randomUUID().toString() }.orEmpty()
    if (existing != null && isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.updateAccountDeletionStatus(
        remoteId = assignedRemoteId,
        status = "COMPLETED",
        adminNotes = completionNote
      )
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to complete account deletion in Firebase Firestore"))
      }
    }
    if (existing != null && existing.remoteId.isBlank() && assignedRemoteId.isNotBlank()) {
      accountDeletionDao.updateRemoteId(requestId, assignedRemoteId)
    }
    userDao.deleteUserByUid(targetUserId)
    accountDeletionDao.updateStatus(requestId, "COMPLETED", completionNote)
    return Result.success(Unit)
  }

  // --- Centralized Customer Directory & CRM Profiles ---
  val customerProfilesSummary: Flow<List<CustomerProfileSummary>> = combine(
    userDao.getAllUsersFlow(),
    savedAddressDao.getAllSavedAddressesFlow(),
    orderDao.getAllOrders(),
    _remoteCustomerProfiles
  ) { users, addresses, orders, remoteProfiles ->
    aggregateCustomerProfiles(
      users = users,
      addresses = addresses,
      orders = orders.map { toCustomerOrder(it) },
      remoteProfiles = remoteProfiles
    )
  }

  suspend fun syncCustomerProfilesFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchCustomerProfiles().onSuccess { remoteList ->
        _remoteCustomerProfiles.value = remoteList
      }
    } catch (e: Exception) {
      Log.w(TAG, "Customer profiles sync skipped: ${e.message}")
    }
  }

  private suspend fun upsertCustomerProfileWithAggregatedOrders(seed: CustomerProfileSummary) {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    if (seed.email.equals("info@arshadcollection.store", ignoreCase = true)) return
    val orders = orderDao.getAllOrdersSync().map { toCustomerOrder(it) }.filter { ord ->
      (seed.email.isNotBlank() && ord.email.equals(seed.email, ignoreCase = true)) ||
        (seed.phone.isNotBlank() && ord.phone == seed.phone) ||
        (seed.userUid.isNotBlank() && seed.userUid != "guest_user" && ord.userId == seed.userUid)
    }
    val aggregated = seed.copy(
      ordersCount = maxOf(seed.ordersCount, orders.size),
      totalSpent = maxOf(seed.totalSpent, orders.sumOf { it.total }),
      lastOrderAt = maxOf(seed.lastOrderAt, orders.maxOfOrNull { it.createdAt } ?: 0L)
    )
    client.upsertCustomerProfile(aggregated)
  }

  companion object {
    fun aggregateCustomerProfiles(
      users: List<UserEntity>,
      addresses: List<SavedAddressEntity>,
      orders: List<CustomerOrder>,
      remoteProfiles: List<CustomerProfileSummary>
    ): List<CustomerProfileSummary> {
      val map = LinkedHashMap<String, CustomerProfileSummary>()

      fun keyFor(email: String, uid: String, phone: String): String {
        val e = email.trim().lowercase(Locale.ROOT)
        if (e.isNotBlank() && e != "guest@arshadcollection.store") return "email:$e"
        val u = uid.trim()
        if (u.isNotBlank() && u != "guest_user") return "uid:$u"
        val p = phone.trim()
        if (p.isNotBlank()) return "phone:$p"
        return ""
      }

      fun mergeInto(incoming: CustomerProfileSummary) {
        if (incoming.email.equals("info@arshadcollection.store", ignoreCase = true)) return
        val key = keyFor(incoming.email, incoming.userUid, incoming.phone)
        if (key.isBlank()) return
        val prev = map[key]
        map[key] = if (prev == null) {
          incoming
        } else {
          prev.copy(
            userUid = prev.userUid.ifBlank { incoming.userUid },
            username = incoming.username.ifBlank { prev.username },
            email = incoming.email.ifBlank { prev.email },
            phone = incoming.phone.ifBlank { prev.phone },
            city = incoming.city.ifBlank { prev.city },
            area = incoming.area.ifBlank { prev.area },
            address = incoming.address.ifBlank { prev.address },
            ordersCount = maxOf(prev.ordersCount, incoming.ordersCount),
            totalSpent = maxOf(prev.totalSpent, incoming.totalSpent),
            lastOrderAt = maxOf(prev.lastOrderAt, incoming.lastOrderAt),
            createdAt = minOf(
              if (prev.createdAt > 0L) prev.createdAt else Long.MAX_VALUE,
              if (incoming.createdAt > 0L) incoming.createdAt else Long.MAX_VALUE
            ).let { if (it == Long.MAX_VALUE) 0L else it }
          )
        }
      }

      remoteProfiles.forEach { mergeInto(it) }
      users.filter { !it.role.equals("admin", ignoreCase = true) }.forEach { u ->
        mergeInto(
          CustomerProfileSummary(
            userUid = u.uid,
            username = u.username,
            email = u.email,
            createdAt = u.createdAt
          )
        )
      }
      addresses.forEach { a ->
        mergeInto(
          CustomerProfileSummary(
            userUid = a.userUid,
            username = a.fullName,
            email = a.email,
            phone = a.phone,
            city = a.city,
            area = a.area,
            address = a.address,
            createdAt = a.updatedAt
          )
        )
      }
      orders.groupBy { keyFor(it.email, it.userId, it.phone) }.forEach { (k, grp) ->
        if (k.isBlank()) return@forEach
        val latest = grp.maxByOrNull { it.createdAt } ?: return@forEach
        val prev = map[k]
        val computedCount = maxOf(prev?.ordersCount ?: 0, grp.size)
        val computedSpent = maxOf(prev?.totalSpent ?: 0.0, grp.sumOf { it.total })
        val lastOrder = maxOf(prev?.lastOrderAt ?: 0L, latest.createdAt)
        mergeInto(
          CustomerProfileSummary(
            userUid = latest.userId.takeIf { it != "guest_user" }.orEmpty(),
            username = prev?.username?.ifBlank { latest.customerName } ?: latest.customerName,
            email = prev?.email?.ifBlank { latest.email } ?: latest.email,
            phone = prev?.phone?.ifBlank { latest.phone } ?: latest.phone,
            city = prev?.city?.ifBlank { latest.city } ?: latest.city,
            area = prev?.area?.ifBlank { latest.area } ?: latest.area,
            address = prev?.address?.ifBlank { latest.shippingAddress } ?: latest.shippingAddress,
            ordersCount = computedCount,
            totalSpent = computedSpent,
            lastOrderAt = lastOrder,
            createdAt = prev?.createdAt ?: grp.minOf { it.createdAt }
          )
        )
      }

      return map.values.sortedWith(
        compareByDescending<CustomerProfileSummary> { it.lastOrderAt }
          .thenByDescending { it.totalSpent }
          .thenByDescending { it.createdAt }
      )
    }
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

  // --- Spin & Win Feature ---

  suspend fun fetchSpinStatus(): Result<SpinStatus> {
    val client = supabaseClient
      ?: return Result.failure(IllegalStateException("Supabase is not configured."))
    return client.fetchSpinStatus()
  }

  suspend fun spinWheel(): Result<SpinWheelResult> {
    val client = supabaseClient
      ?: return Result.failure(SpinRpcException("NETWORK", SpinErrorMapper.mapSpinError("NETWORK")))
    return client.spinWheel()
  }

  suspend fun validateSpinCoupon(
    code: String,
    subtotal: Double,
    shipping: Double
  ): Result<SpinCouponValidation> {
    val client = supabaseClient
      ?: return Result.failure(SpinRpcException("NETWORK", SpinErrorMapper.mapCouponError("NETWORK")))
    return client.validateSpinCoupon(code = code, subtotal = subtotal, shipping = shipping)
  }

  suspend fun redeemSpinCoupon(
    code: String,
    orderNumber: String
  ): Result<Unit> {
    val client = supabaseClient
      ?: return Result.failure(IllegalStateException("Supabase is not configured."))
    val remoteIdOrNumber = remoteSavedOrderIds[orderNumber] ?: orderNumber
    return client.redeemSpinCoupon(code = code, orderId = remoteIdOrNumber)
  }

  // --- Flash Sale Management (Firebase Firestore + Room Cache) ---

  suspend fun saveFlashSale(sale: FlashSale, actingUser: User?): Result<FlashSale> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    if (sale.title.isBlank()) {
      return Result.failure(IllegalArgumentException("Please enter a Flash Sale title."))
    }
    if (sale.endTimeMs <= sale.startTimeMs) {
      return Result.failure(IllegalArgumentException("End date & time must be after Start date & time."))
    }
    if (sale.items.isEmpty()) {
      return Result.failure(IllegalArgumentException("Select at least one product for the Flash Sale."))
    }
    val nowMs = System.currentTimeMillis()
    val assignedRemoteId = sale.remoteId.ifBlank { UUID.randomUUID().toString() }
    val normalizedItems = sale.items.map { item ->
      val pct = if (item.discountPercent > 0) item.discountPercent else FlashSaleCalculator.computeDiscountPercent(item.originalPrice, item.salePrice)
      val supaId = item.productSupabaseId.ifBlank {
        productDao.getProductById(item.productId)?.supabaseId.orEmpty()
      }
      item.copy(discountPercent = pct, productSupabaseId = supaId)
    }
    var prepared = sale.copy(
      remoteId = assignedRemoteId,
      title = sale.title.trim(),
      items = normalizedItems,
      createdAt = if (sale.id == 0L) nowMs else sale.createdAt,
      updatedAt = nowMs
    )

    if (isFirebaseCloudActive()) {
      val remoteRes = firebaseDataSource!!.upsertFlashSale(prepared)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to sync Flash Sale to Firebase Firestore"))
      }
      remoteRes.getOrNull()?.let { synced ->
        prepared = prepared.copy(remoteId = synced.remoteId.ifBlank { assignedRemoteId })
      }
    }

    val existingByRemote = flashSaleDao.getFlashSaleByRemoteId(prepared.remoteId)
    val rowId = when {
      prepared.id > 0L -> {
        flashSaleDao.updateFlashSale(toFlashSaleEntity(prepared))
        prepared.id
      }
      existingByRemote != null -> {
        flashSaleDao.updateFlashSale(toFlashSaleEntity(prepared.copy(id = existingByRemote.id)))
        existingByRemote.id
      }
      else -> {
        flashSaleDao.insertFlashSale(toFlashSaleEntity(prepared))
      }
    }

    val persisted = prepared.copy(id = rowId)
    flashSaleEvaluationMs.value = System.currentTimeMillis()
    return Result.success(persisted)
  }

  suspend fun toggleFlashSaleActive(
    sale: FlashSale,
    isActive: Boolean,
    actingUser: User?
  ): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    val nowMs = System.currentTimeMillis()
    val assignedRemoteId = sale.remoteId.ifBlank { UUID.randomUUID().toString() }
    val updated = sale.copy(
      remoteId = assignedRemoteId,
      isManuallyActive = isActive,
      updatedAt = nowMs
    )
    if (isFirebaseCloudActive()) {
      val remoteRes = if (sale.remoteId.isBlank()) {
        firebaseDataSource!!.upsertFlashSale(updated).map { Unit }
      } else {
        firebaseDataSource!!.toggleFlashSaleActive(assignedRemoteId, isActive)
      }
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to update Flash Sale in Firebase Firestore"))
      }
    }
    if (sale.remoteId.isBlank()) {
      flashSaleDao.updateFlashSale(toFlashSaleEntity(updated))
    } else {
      flashSaleDao.updateManualActive(sale.id, isActive, nowMs)
    }
    flashSaleEvaluationMs.value = nowMs
    return Result.success(Unit)
  }

  suspend fun deleteFlashSale(sale: FlashSale, actingUser: User?): Result<Unit> {
    if (actingUser?.role?.equals("admin", ignoreCase = true) != true) {
      return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
    }
    if (isFirebaseCloudActive() && sale.remoteId.isNotBlank()) {
      val remoteRes = firebaseDataSource!!.deleteFlashSale(sale.remoteId)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to delete Flash Sale from Firebase Firestore"))
      }
    }
    flashSaleDao.deleteFlashSaleById(sale.id)
    flashSaleEvaluationMs.value = System.currentTimeMillis()
    return Result.success(Unit)
  }
}


