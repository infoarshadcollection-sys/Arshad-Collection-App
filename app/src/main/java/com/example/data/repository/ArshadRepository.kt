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
  private val courierDao = database.courierDao()
  private val remoteSavedOrderIds = ConcurrentHashMap<String, String>()
  private val flashSaleEvaluationMs = MutableStateFlow(System.currentTimeMillis())
  @Volatile
  private var activeCustomerUid: String = ""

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

  private val syncMutex = Mutex()
  @Volatile
  private var lastSyncAttemptMs: Long = 0L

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

      override fun onBannerChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncBannersFromSupabase()
        }
      }

      override fun onFlashSaleChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncFlashSalesFromSupabase()
        }
      }

      override fun onCouponChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncCouponsFromSupabase()
        }
      }

      override fun onSettingsChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncStoreSettingsFromSupabase()
        }
      }

      override fun onCourierChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          syncCouriersFromSupabase()
        }
      }

      override fun onReturnExchangeChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          if (supabaseClient?.hasAuthenticatedSession() == true) {
            syncReturnExchangeFromSupabase()
          }
        }
      }

      override fun onAccountDeletionChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          if (supabaseClient?.hasAuthenticatedSession() == true) {
            syncAccountDeletionsFromSupabase()
          }
        }
      }

      override fun onCartChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          if (supabaseClient?.hasAuthenticatedSession() == true) {
            syncUserCartFromSupabase()
          }
        }
      }

      override fun onWishlistChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          if (supabaseClient?.hasAuthenticatedSession() == true) {
            syncUserWishlistFromSupabase()
          }
        }
      }

      override fun onSavedAddressChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          val uid = activeCustomerUid
          if (supabaseClient?.hasAuthenticatedSession() == true && uid.isNotBlank()) {
            syncUserAddressFromSupabase(uid)
          }
        }
      }

      override fun onProductAlertChanged() {
        CoroutineScope(Dispatchers.IO).launch {
          val uid = activeCustomerUid
          if (supabaseClient?.hasAuthenticatedSession() == true && uid.isNotBlank()) {
            syncUserAlertsFromSupabase(uid)
          }
        }
      }

      override fun onOrderUpserted(orderNumber: String) {
        CoroutineScope(Dispatchers.IO).launch {
          if (supabaseClient?.hasAuthenticatedSession() == true) {
            syncOrdersWithSupabase()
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
        // Customer-only app does not maintain an admin CRM customer directory.
      }

      override fun onConnectionChanged(isConnected: Boolean) {
        Log.d(TAG, "Realtime WebSocket state: isConnected=$isConnected")
      }
    })

    if (isFirebaseFallbackActive()) {
      startPublicFirestoreListeners()
    }
  }

  private fun isCloudConfigured(): Boolean =
    supabaseConfig?.isConfigured() == true && supabaseClient != null

  private fun isFirebaseCloudActive(): Boolean =
    firebaseDataSource?.isAvailable() == true

  private fun isFirebaseFallbackActive(): Boolean =
    !isCloudConfigured() && isFirebaseCloudActive()

  private fun resolveSupabaseUserId(fallbackUid: String = ""): String =
    supabaseClient?.getAuthUserId()?.takeIf { it.isNotBlank() }
      ?: fallbackUid.takeIf { it.isNotBlank() && it != "guest_user" }.orEmpty()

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

  private fun startUserScopedFirestoreListeners(userId: String) {
    val ds = firebaseDataSource ?: return
    if (!ds.isAvailable()) return
    userScopedFirestoreSyncJob?.cancel()
    if (userId.isBlank()) return
    userScopedFirestoreSyncJob = firestoreScope.launch {
      launch {
        ds.observeReturnRequests(userId = userId).collect { remoteList ->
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
        ds.observeAccountDeletionRequests(userId = userId).collect { remoteList ->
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

  suspend fun syncFirebaseAuthSession(user: User?, forceRefresh: Boolean = false) {
    activeCustomerUid = user?.uid.orEmpty()
    if (!isFirebaseFallbackActive()) {
      if (user == null) {
        detachUserScopedFirestoreObservers()
        firebaseAuthBridge?.signOutSafely()
      }
      return
    }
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
        startUserScopedFirestoreListeners(userId = session.uid)
      }.onFailure {
        val effectiveUid = bridge.currentFirebaseUid()?.takeIf { it.isNotBlank() } ?: user.uid
        startUserScopedFirestoreListeners(userId = effectiveUid)
      }
    } else if (isFirebaseCloudActive()) {
      startUserScopedFirestoreListeners(userId = user.uid)
    }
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

  private val approvedReviewsFlow: Flow<List<ReviewEntity>> =
    reviewDao.getAllApprovedReviewsFlow()

  private fun applyAccurateRatings(
    products: List<Product>,
    approvedReviews: List<ReviewEntity>
  ): List<Product> {
    val grouped = approvedReviews.groupBy { it.productId }
    return products.map { p ->
      val prodReviews = grouped[p.id]
      if (!prodReviews.isNullOrEmpty()) {
        val avg = (prodReviews.sumOf { it.rating.toDouble() } / prodReviews.size).toFloat()
        val rounded = kotlin.math.round(avg * 10f) / 10f
        p.copy(rating = rounded, reviewCount = prodReviews.size)
      } else if (p.reviewCount <= 0 || p.rating <= 0f) {
        p.copy(rating = 0f, reviewCount = 0)
      } else {
        p
      }
    }
  }

  // Products (automatically enriched with live Flash Sale pricing and accurate customer ratings)
  val allActiveProducts: Flow<List<Product>> =
    combine(
      productDao.getAllActiveProducts().map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
    }

  val featuredProducts: Flow<List<Product>> =
    combine(
      productDao.getFeaturedProducts().map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
    }

  val bestSellers: Flow<List<Product>> =
    combine(
      productDao.getBestSellers().map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
    }

  val newArrivals: Flow<List<Product>> =
    combine(
      productDao.getNewArrivals().map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
    }

  val homepageFlashSaleState: Flow<HomepageFlashSaleState> =
    combine(
      productDao.getAllActiveProducts().map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.resolveHomepageFlashSaleState(rated, sales, evalMs)
    }

  val flashSaleProducts: Flow<List<Product>> =
    homepageFlashSaleState.map { it.products }

  fun getProductsByCategory(categoryId: String): Flow<List<Product>> =
    combine(
      productDao.getProductsByCategory(categoryId).map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
    }

  suspend fun getProductById(id: Long): Product? {
    val base = productDao.getProductById(id)?.let { toProduct(it) } ?: return null
    val prodReviews = reviewDao.getReviewsForProductSync(base.id)
    val rated = applyAccurateRatings(listOf(base), prodReviews)
    val activeSales = flashSaleDao.getAllFlashSalesSync().map { toFlashSale(it) }
    return FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, activeSales, System.currentTimeMillis()).first()
  }

  suspend fun getProductBySupabaseId(supabaseId: String): Product? {
    val base = productDao.getProductBySupabaseId(supabaseId)?.let { toProduct(it) } ?: return null
    val prodReviews = reviewDao.getReviewsForProductSync(base.id)
    val rated = applyAccurateRatings(listOf(base), prodReviews)
    val activeSales = flashSaleDao.getAllFlashSalesSync().map { toFlashSale(it) }
    return FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, activeSales, System.currentTimeMillis()).first()
  }

  fun getProductByIdFlow(id: Long): Flow<Product?> =
    combine(
      productDao.getProductByIdFlow(id).map { it?.let { entity -> toProduct(entity) } },
      reviewDao.getReviewsForProduct(id),
      allFlashSales,
      flashSaleEvaluationMs
    ) { product, reviews, sales, evalMs ->
      product?.let {
        val rated = applyAccurateRatings(listOf(it), reviews)
        FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs).first()
      }
    }

  fun searchProducts(query: String): Flow<List<Product>> =
    combine(
      productDao.searchProducts(query).map { list -> list.map { toProduct(it) } },
      approvedReviewsFlow,
      allFlashSales,
      flashSaleEvaluationMs
    ) { products, reviews, sales, evalMs ->
      val rated = applyAccurateRatings(products, reviews)
      FlashSaleCalculator.applyActiveFlashSalesToProducts(rated, sales, evalMs)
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
        if (isFirebaseFallbackActive()) {
          startPublicFirestoreListeners()
        }

        if (!force && client.isQuotaRestricted()) {
          _syncStatus.value = SupabaseSyncStatus.Error("Cloud quota reached — using local offline catalog")
          syncOutcomeTag = "quota_cached"
          return@withLock Result.success(0)
        }

        val fetchResult = client.fetchProducts()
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
            syncBannersFromSupabase()
            syncFlashSalesFromSupabase()
            syncCouponsFromSupabase()
            syncStoreSettingsFromSupabase()
            syncCouriersFromSupabase()
            syncNotificationsFromSupabase()
            syncReviewsFromSupabase()
            if (client.hasAuthenticatedSession()) {
              syncOrdersWithSupabase()
              syncReturnExchangeFromSupabase()
              syncAccountDeletionsFromSupabase()
              syncUserDataFromSupabase(activeCustomerUid)
            }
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

  suspend fun syncBannersFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchBanners().onSuccess { remoteBanners ->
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
    } catch (e: Exception) {
      Log.w(TAG, "Banner sync skipped: ${e.message}")
    }
  }

  suspend fun syncFlashSalesFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchFlashSales().onSuccess { remoteSales ->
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
    } catch (e: Exception) {
      Log.w(TAG, "Flash sale sync skipped: ${e.message}")
    }
  }

  suspend fun syncCouponsFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchCoupons().onSuccess { remoteCoupons ->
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
    } catch (e: Exception) {
      Log.w(TAG, "Coupon sync skipped: ${e.message}")
    }
  }

  suspend fun syncStoreSettingsFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchStoreSettings().onSuccess { remote ->
        if (remote != null) {
          settingsDao.saveSettings(toAppSettingsEntity(remote))
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Store settings sync skipped: ${e.message}")
    }
  }

  suspend fun syncCouriersFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted()) return
    try {
      client.fetchCouriers().onSuccess { remoteCouriers ->
        for (remote in remoteCouriers) {
          val existing = courierDao.getCourierByCode(remote.code)
          val entity = CourierEntity(
            id = existing?.id ?: 0L,
            code = remote.code,
            name = remote.name,
            trackingUrlTemplate = remote.trackingUrlTemplate,
            logoUrl = remote.logoUrl,
            helpline = remote.helpline,
            isCustom = remote.isCustom,
            isActive = remote.isActive
          )
          if (existing != null) {
            courierDao.updateCourier(entity)
          } else {
            courierDao.insertCourier(entity)
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Couriers sync skipped: ${e.message}")
    }
  }

  suspend fun syncReturnExchangeFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    try {
      client.fetchReturnExchangeRequests().onSuccess { remoteList ->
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
    } catch (e: Exception) {
      Log.w(TAG, "Return/exchange sync skipped: ${e.message}")
    }
  }

  suspend fun syncAccountDeletionsFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    try {
      client.fetchAccountDeletionRequests().onSuccess { remoteList ->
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
    } catch (e: Exception) {
      Log.w(TAG, "Account deletion sync skipped: ${e.message}")
    }
  }

  suspend fun syncUserCartFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    if (supaUid.isBlank()) return
    try {
      client.fetchCartItems(supaUid).onSuccess { remoteItems ->
        val resolved = remoteItems.mapNotNull { remote ->
          val prod = (if (remote.productId.isNotBlank()) productDao.getProductBySupabaseId(remote.productId) else null)
            ?: if (remote.productNumericId > 0L) productDao.getProductById(remote.productNumericId) else null
          prod?.let {
            val maxStock = it.stock.takeIf { s -> s > 0 } ?: Int.MAX_VALUE
            CartItemEntity(
              productId = it.id,
              selectedSize = remote.selectedSize,
              selectedColor = remote.selectedColor,
              quantity = minOf(maxStock, maxOf(1, remote.quantity)),
              addedAt = remote.addedAtMs
            )
          }
        }
        cartDao.clearCart()
        resolved.forEach { cartDao.insertCartItem(it) }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Cart sync skipped: ${e.message}")
    }
  }

  suspend fun syncUserWishlistFromSupabase() {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    if (supaUid.isBlank()) return
    try {
      client.fetchWishlistItems(supaUid).onSuccess { remoteItems ->
        val desiredProductIds = remoteItems.mapNotNull { remote ->
          val prod = (if (remote.productId.isNotBlank()) productDao.getProductBySupabaseId(remote.productId) else null)
            ?: if (remote.productNumericId > 0L) productDao.getProductById(remote.productNumericId) else null
          prod?.let { it.id to remote.addedAtMs }
        }.toMap()
        val existing = wishlistDao.getWishlistItemsSync()
        existing.forEach { local ->
          if (local.productId !in desiredProductIds) {
            wishlistDao.removeFromWishlist(local.productId)
          }
        }
        desiredProductIds.forEach { (pid, addedAt) ->
          if (!wishlistDao.isProductInWishlistSync(pid)) {
            wishlistDao.addToWishlist(WishlistItemEntity(productId = pid, addedAt = addedAt))
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Wishlist sync skipped: ${e.message}")
    }
  }

  suspend fun syncUserAddressFromSupabase(localUserUid: String) {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    val supaUid = resolveSupabaseUserId(localUserUid)
    val effectiveLocalUid = localUserUid.takeIf { it.isNotBlank() && it != "guest_user" } ?: supaUid
    if (supaUid.isBlank() || effectiveLocalUid.isBlank()) return
    try {
      client.fetchSavedAddress(supaUid).onSuccess { remote ->
        if (remote != null) {
          val existing = savedAddressDao.getAddressForUserSync(effectiveLocalUid)
          if (existing == null || remote.updatedAt >= existing.updatedAt) {
            savedAddressDao.saveAddress(
              SavedAddressEntity(
                id = existing?.id ?: 0L,
                userUid = effectiveLocalUid,
                fullName = remote.fullName,
                phone = remote.phone,
                email = remote.email,
                address = remote.address,
                city = remote.city.ifBlank { "Karachi" },
                area = remote.area,
                postalCode = remote.postalCode,
                isDefault = remote.isDefault,
                updatedAt = remote.updatedAt
              )
            )
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Saved address sync skipped: ${e.message}")
    }
  }

  suspend fun syncUserAlertsFromSupabase(localUserUid: String) {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
    val supaUid = resolveSupabaseUserId(localUserUid)
    val effectiveLocalUid = localUserUid.takeIf { it.isNotBlank() && it != "guest_user" } ?: supaUid
    if (supaUid.isBlank() || effectiveLocalUid.isBlank()) return
    try {
      client.fetchProductAlerts(supaUid).onSuccess { remoteAlerts ->
        for (remote in remoteAlerts) {
          val prod = productDao.getProductById(remote.productId) ?: continue
          if (!productAlertDao.hasAlert(prod.id, effectiveLocalUid, remote.alertType)) {
            productAlertDao.insertAlert(
              ProductAlertEntity(
                productId = prod.id,
                productName = remote.productName.ifBlank { prod.name },
                userUid = effectiveLocalUid,
                alertType = remote.alertType,
                targetPrice = remote.targetPrice,
                currentPrice = remote.currentPrice,
                createdAt = remote.createdAt,
                isActive = remote.isActive
              )
            )
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Product alerts sync skipped: ${e.message}")
    }
  }

  suspend fun syncUserDataFromSupabase(localUserUid: String = activeCustomerUid) {
    if (localUserUid.isNotBlank() && localUserUid != "guest_user") {
      activeCustomerUid = localUserUid
    }
    if (!isCloudConfigured() || supabaseClient?.hasAuthenticatedSession() != true) return
    syncUserCartFromSupabase()
    syncUserWishlistFromSupabase()
    syncUserAddressFromSupabase(localUserUid)
    syncUserAlertsFromSupabase(localUserUid)
  }

  fun connectRealtime() {
    supabaseRealtimeManager?.connect()
    if (isFirebaseFallbackActive()) {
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

  // Categories
  val allCategories: Flow<List<Category>> =
    categoryDao.getAllActiveCategories().map { list -> list.map { toCategory(it) } }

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
    val now = System.currentTimeMillis()
    if (exists) {
      wishlistDao.removeFromWishlist(productId)
    } else {
      wishlistDao.addToWishlist(WishlistItemEntity(productId = productId, addedAt = now))
    }
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      val prodSupaId = productDao.getProductById(productId)?.supabaseId.orEmpty().ifBlank { productId.toString() }
      CoroutineScope(Dispatchers.IO).launch {
        if (exists) {
          client.deleteRemoteWishlistItem(supaUid, prodSupaId)
        } else {
          client.upsertWishlistItem(supaUid, prodSupaId, productId, now)
        }
      }
    }
  }

  suspend fun removeFromWishlist(productId: Long) {
    wishlistDao.removeFromWishlist(productId)
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      val prodSupaId = productDao.getProductById(productId)?.supabaseId.orEmpty().ifBlank { productId.toString() }
      CoroutineScope(Dispatchers.IO).launch {
        client.deleteRemoteWishlistItem(supaUid, prodSupaId)
      }
    }
  }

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
    val safeQty = maxOf(1, quantity)
    val dbProduct = productDao.getProductById(productId)
    val maxStock = dbProduct?.stock?.takeIf { it > 0 } ?: Int.MAX_VALUE
    val existing = cartDao.findCartItem(productId, size, color)
    val finalQty = if (existing != null) {
      val updatedQty = minOf(maxStock, existing.quantity + safeQty)
      cartDao.updateQuantity(existing.id, updatedQty)
      updatedQty
    } else {
      val initialQty = minOf(maxStock, safeQty)
      cartDao.insertCartItem(
        CartItemEntity(
          productId = productId,
          selectedSize = size,
          selectedColor = color,
          quantity = initialQty
        )
      )
      initialQty
    }
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      val prodSupaId = dbProduct?.supabaseId.orEmpty().ifBlank { productId.toString() }
      CoroutineScope(Dispatchers.IO).launch {
        client.upsertCartItem(supaUid, prodSupaId, productId, size, color, finalQty)
      }
    }
  }

  suspend fun updateCartQuantity(cartItemId: Long, quantity: Int) {
    val existingItem = cartDao.getCartItemById(cartItemId)
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    val prodSupaId = existingItem?.let {
      productDao.getProductById(it.productId)?.supabaseId.orEmpty().ifBlank { it.productId.toString() }
    }.orEmpty()
    if (quantity <= 0) {
      cartDao.deleteCartItem(cartItemId)
      if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank() && existingItem != null) {
        CoroutineScope(Dispatchers.IO).launch {
          client.deleteRemoteCartItem(supaUid, prodSupaId, existingItem.selectedSize, existingItem.selectedColor)
        }
      }
    } else {
      val maxStock = existingItem?.let { item ->
        productDao.getProductById(item.productId)?.stock?.takeIf { it > 0 }
      } ?: Int.MAX_VALUE
      val clamped = minOf(maxStock, quantity)
      cartDao.updateQuantity(cartItemId, clamped)
      if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank() && existingItem != null) {
        CoroutineScope(Dispatchers.IO).launch {
          client.upsertCartItem(supaUid, prodSupaId, existingItem.productId, existingItem.selectedSize, existingItem.selectedColor, clamped)
        }
      }
    }
  }

  suspend fun removeCartItem(cartItemId: Long) {
    val existingItem = cartDao.getCartItemById(cartItemId)
    cartDao.deleteCartItem(cartItemId)
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank() && existingItem != null) {
      val prodSupaId = productDao.getProductById(existingItem.productId)?.supabaseId.orEmpty().ifBlank { existingItem.productId.toString() }
      CoroutineScope(Dispatchers.IO).launch {
        client.deleteRemoteCartItem(supaUid, prodSupaId, existingItem.selectedSize, existingItem.selectedColor)
      }
    }
  }

  suspend fun clearCart() {
    cartDao.clearCart()
    val supaUid = resolveSupabaseUserId(activeCustomerUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      CoroutineScope(Dispatchers.IO).launch {
        client.clearRemoteCart(supaUid)
      }
    }
  }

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


  suspend fun validateCoupon(code: String, subtotal: Double): Pair<Boolean, Double> {
    val cleanCode = code.trim().uppercase(Locale.ROOT)
    if (cleanCode.isBlank()) return Pair(false, 0.0)
    val rawCoupon: CouponEntity? = if (isCloudConfigured()) {
      val remoteRes = supabaseClient!!.fetchActiveCouponByCode(cleanCode)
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
        couponDao.getCoupon(cleanCode)
      }
    } else if (isFirebaseFallbackActive()) {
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
    }
    val coupon = rawCoupon ?: return Pair(false, 0.0)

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
    data class DeductedProductSync(val supabaseId: String, val productId: Long, val remainingStock: Int, val quantity: Int)
    val deductedProducts = mutableListOf<DeductedProductSync>()
    for (item in itemsToPurchase) {
      val dbProduct = productDao.getProductById(item.product.id)
      if (dbProduct != null) {
        val remainingStock = maxOf(0, dbProduct.stock - item.quantity)
        productDao.updateStock(dbProduct.id, remainingStock)
        deductedProducts.add(DeductedProductSync(dbProduct.supabaseId, dbProduct.id, remainingStock, item.quantity))
      }
    }

    // 5b. Decrement usage limit on redeemed standard coupon if applicable
    val redeemedStandardCoupon = spinCouponCode.isBlank() && couponCode.isNotBlank() && validatedDiscount > 0.0
    if (redeemedStandardCoupon) {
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

    // 8. Supabase Backend Sync, Remote Stock Deduction, Coupon Usage, Cart Clear, Customer Summary & Resend Email
    val supaUid = resolveSupabaseUserId(userId)
    val customerSummaryForSync = CustomerProfileSummary(
      userUid = supaUid.ifBlank { userId },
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
        deductedProducts.forEach { d ->
          if (d.supabaseId.isNotBlank() || d.productId > 0L) {
            val rpcRes = supabaseClient.deductProductStockSafe(d.supabaseId.ifBlank { d.productId.toString() }, d.quantity)
            if (rpcRes.isFailure) {
              supabaseClient.updateRemoteProductStock(d.supabaseId, d.productId, d.remainingStock)
            }
          }
        }
        if (supabaseClient.hasAuthenticatedSession() && supaUid.isNotBlank()) {
          supabaseClient.clearRemoteCart(supaUid)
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
          deductedProducts.forEach { d ->
            if (d.supabaseId.isNotBlank() || d.productId > 0L) {
              val rpcRes = client.deductProductStockSafe(d.supabaseId.ifBlank { d.productId.toString() }, d.quantity)
              if (rpcRes.isFailure) {
                client.updateRemoteProductStock(d.supabaseId, d.productId, d.remainingStock)
              }
            }
          }
          if (redeemedStandardCoupon) {
            client.decrementCouponUsage(couponCode)
          }
          if (client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
            client.clearRemoteCart(supaUid)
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
   * Synchronizes the signed-in customer's live orders between Supabase and local Room database,
   * pulling status and courier tracking updates from the web store without duplicates.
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


  suspend fun submitReview(productId: Long, customerName: String, rating: Float, reviewText: String) {
    val cleanName = customerName.ifBlank { "Customer" }.trim()
    val cleanText = reviewText.trim()
    val safeRating = rating.coerceIn(1f, 5f)
    val assignedRemoteId = UUID.randomUUID().toString()
    val now = System.currentTimeMillis()
    val entity = ReviewEntity(
      remoteId = assignedRemoteId,
      productId = productId,
      customerName = cleanName,
      rating = safeRating,
      reviewText = cleanText,
      isVerifiedPurchase = true,
      createdAt = now,
      isApproved = true
    )
    val localId = reviewDao.insertReviewReturningId(entity)
    val approved = reviewDao.getReviewsForProductSync(productId)
    if (approved.isNotEmpty()) {
      val avg = (approved.sumOf { it.rating.toDouble() } / approved.size).toFloat()
      val roundedAvg = kotlin.math.round(avg * 10f) / 10f
      productDao.updateRatingAndReviewCount(productId, roundedAvg, approved.size)
    }
    val prodSupaId = productDao.getProductById(productId)?.supabaseId.orEmpty()
    val client = supabaseClient
    if (client != null && isCloudConfigured()) {
      CoroutineScope(Dispatchers.IO).launch {
        val domainReview = Review(
          id = localId,
          remoteId = assignedRemoteId,
          productId = productId,
          customerName = cleanName,
          rating = safeRating,
          reviewText = cleanText,
          isVerifiedPurchase = true,
          createdAt = now,
          isApproved = true,
          productSupabaseId = prodSupaId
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
          val resolvedBySupa = remote.productSupabaseId
            .takeIf { it.isNotBlank() }
            ?.let { productDao.getProductBySupabaseId(it)?.id }
          val resolvedProdId = resolvedBySupa
            ?: remote.productId.takeIf { it > 0L }
            ?: 0L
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
          toSave.map { it.productId }.distinct().forEach { pid ->
            val approved = reviewDao.getReviewsForProductSync(pid)
            if (approved.isNotEmpty()) {
              val avg = (approved.sumOf { it.rating.toDouble() } / approved.size).toFloat()
              val roundedAvg = kotlin.math.round(avg * 10f) / 10f
              productDao.updateRatingAndReviewCount(pid, roundedAvg, approved.size)
            }
          }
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
      role = if (user == null) "guest" else "customer",
      notificationsEnabled = effectiveEnabled,
      platform = "android",
      appVersion = com.example.BuildConfig.VERSION_NAME
    )
    return client.upsertDeviceToken(registration)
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

  // --- Authentication & User Management ---

  private fun toUser(entity: UserEntity): User {
    return User(
      id = entity.id,
      uid = entity.uid,
      email = entity.email,
      username = entity.username,
      role = "customer",
      createdAt = entity.createdAt
    )
  }

  suspend fun registerUser(
    email: String,
    username: String,
    password: String
  ): Result<User> {
    val cleanEmail = email.trim().lowercase()
    val cleanFullName = username.trim().replace(Regex("\\s+"), " ")

    // 1. Validate Email format
    if (!com.example.util.SecurityHelper.isValidEmail(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Please enter a valid email address."))
    }

    // Prevent registering with reserved admin emails or admin usernames
    if (cleanEmail.equals("info@arshadcollection.store", ignoreCase = true) ||
      cleanFullName.equals("arshad_admin", ignoreCase = true)
    ) {
      return Result.failure(IllegalArgumentException("This account is reserved. Please log in."))
    }

    // 2. Validate Full Name
    if (!com.example.util.SecurityHelper.isValidFullName(cleanFullName)) {
      return Result.failure(
        IllegalArgumentException("Please enter your full name (at least 2 characters).")
      )
    }

    // 3. Validate Password
    if (!com.example.util.SecurityHelper.isValidPassword(password)) {
      return Result.failure(IllegalArgumentException("Password must be at least 8 characters."))
    }

    // 4. Check email uniqueness
    if (userDao.isEmailTaken(cleanEmail)) {
      return Result.failure(IllegalArgumentException("Email is already registered. Please log in."))
    }

    // 5. Hash password with cryptographic salt. All newly registered users strictly receive 'customer' role.
    val salt = com.example.util.SecurityHelper.generateSalt()
    val passwordHash = com.example.util.SecurityHelper.hashPassword(password, salt)
    val userUid = "ac_user_" + UUID.randomUUID().toString().replace("-", "").take(16)
    val storedDisplayName = if (userDao.isUsernameTaken(cleanFullName)) {
      "${cleanFullName} #${userUid.takeLast(4)}"
    } else {
      cleanFullName
    }

    val userEntity = UserEntity(
      uid = userUid,
      email = cleanEmail,
      username = storedDisplayName,
      passwordHash = passwordHash,
      salt = salt,
      role = "customer",
      createdAt = System.currentTimeMillis()
    )

    return try {
      val insertedId = userDao.insertUser(userEntity)
      val createdUser = userEntity.copy(id = insertedId)
      syncSupabaseAuthOnRegister(cleanEmail, password, cleanFullName)
      CoroutineScope(Dispatchers.IO).launch {
        upsertCustomerProfileWithAggregatedOrders(
          CustomerProfileSummary(
            userUid = createdUser.uid,
            username = cleanFullName,
            email = createdUser.email,
            createdAt = createdUser.createdAt
          )
        )
      }
      Result.success(toUser(createdUser))
    } catch (e: android.database.sqlite.SQLiteConstraintException) {
      if (e.message?.contains("users.email", ignoreCase = true) == true) {
        Result.failure(IllegalArgumentException("Email is already registered. Please log in."))
      } else {
        Result.failure(IllegalArgumentException("Account with this email already exists."))
      }
    } catch (e: Exception) {
      Result.failure(IllegalArgumentException("Failed to register account. Please try again."))
    }
  }

  suspend fun loginUser(
    email: String,
    username: String = "",
    password: String
  ): Result<User> {
    val cleanEmail = email.trim().lowercase()
    val cleanUsername = username.trim()

    if (cleanEmail.isBlank() || password.isBlank()) {
      return Result.failure(IllegalArgumentException("Email or password is incorrect."))
    }

    // Look up locally first
    val localUser = userDao.getUserByEmail(cleanEmail)
    if (localUser != null) {
      if (cleanUsername.isNotBlank() && !localUser.username.equals(cleanUsername, ignoreCase = true)) {
        return Result.failure(IllegalArgumentException("Email or password is incorrect."))
      }

      val isPasswordCorrect = com.example.util.SecurityHelper.verifyPassword(
        password = password,
        salt = localUser.salt,
        expectedHash = localUser.passwordHash
      )
      if (!isPasswordCorrect) {
        return Result.failure(IllegalArgumentException("Email or password is incorrect."))
      }

      syncSupabaseAuthOnLogin(cleanEmail, password, localUser.username)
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
      return Result.success(toUser(localUser))
    }

    // Fallback: authenticate against live Supabase Auth (e.g., customer registered via website/another device)
    val remoteClient = supabaseClient
      ?: return Result.failure(IllegalArgumentException("Email or password is incorrect."))
    val remoteAuth = remoteClient.signInWithPassword(cleanEmail, password).getOrNull()
      ?: return Result.failure(IllegalArgumentException("Email or password is incorrect."))

    val remoteUsername = remoteAuth.username.ifBlank {
      cleanUsername.ifBlank { cleanEmail.substringBefore("@").ifBlank { "Customer" } }
    }
    if (cleanUsername.isNotBlank() &&
      !remoteUsername.equals(cleanUsername, ignoreCase = true) &&
      !cleanUsername.equals(cleanEmail, ignoreCase = true)
    ) {
      remoteClient.clearAuthSession()
      return Result.failure(IllegalArgumentException("Email or password is incorrect."))
    }

    val salt = com.example.util.SecurityHelper.generateSalt()
    val passwordHash = com.example.util.SecurityHelper.hashPassword(password, salt)
    val resolvedUid = remoteAuth.userId.ifBlank { "ac_user_" + UUID.randomUUID().toString().replace("-", "").take(16) }
    val existingByEmail = userDao.getUserByEmail(cleanEmail)
    if (existingByEmail != null) {
      val updated = existingByEmail.copy(
        passwordHash = passwordHash,
        salt = salt,
        role = "customer"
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
      role = "customer",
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

  fun getSupabaseAuthEmail(): String = supabaseClient?.getAuthEmail().orEmpty()

  fun isSupabaseCloudAuthenticated(): Boolean = supabaseClient?.hasAuthenticatedSession() == true

  suspend fun refreshSupabaseSessionIfNeeded(): Boolean {
    return supabaseClient?.refreshSessionIfNeeded() == true
  }

  fun clearSupabaseAuthSession() {
    activeCustomerUid = ""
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
    val now = System.currentTimeMillis()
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
        updatedAt = now
      )
    )
    val supaUid = resolveSupabaseUserId(address.userUid)
    val client = supabaseClient
    if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      CoroutineScope(Dispatchers.IO).launch {
        client.upsertSavedAddress(
          address.copy(
            userUid = supaUid,
            fullName = cleanName,
            phone = cleanPhone,
            email = cleanEmail,
            address = cleanAddress,
            city = cleanCity,
            area = cleanArea,
            updatedAt = now
          )
        )
        upsertCustomerProfileWithAggregatedOrders(
          CustomerProfileSummary(
            userUid = supaUid,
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
    activeCustomerUid = user.uid
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || !client.hasAuthenticatedSession()) {
      Log.d("ArshadRepository", "Guest cart preserved locally for user: ${user.username}")
      return
    }
    val supaUid = resolveSupabaseUserId(user.uid)
    if (supaUid.isNotBlank()) {
      // 1. Push any pre-login local cart & wishlist items to Supabase first
      val localCart = cartDao.getCartItemsSync()
      localCart.forEach { item ->
        val prodSupaId = productDao.getProductById(item.productId)?.supabaseId.orEmpty().ifBlank { item.productId.toString() }
        client.upsertCartItem(supaUid, prodSupaId, item.productId, item.selectedSize, item.selectedColor, item.quantity, item.addedAt)
      }
      val localWishlist = wishlistDao.getWishlistItemsSync()
      localWishlist.forEach { item ->
        val prodSupaId = productDao.getProductById(item.productId)?.supabaseId.orEmpty().ifBlank { item.productId.toString() }
        client.upsertWishlistItem(supaUid, prodSupaId, item.productId, item.addedAt)
      }
      // 2. Pull unified cloud customer state (cart, wishlist, address, alerts, orders, returns, deletion requests)
      syncUserDataFromSupabase(user.uid)
    }
    syncOrdersWithSupabase()
    syncReturnExchangeFromSupabase()
    syncAccountDeletionsFromSupabase()
    Log.d("ArshadRepository", "Merged guest cart & synchronized cloud customer data for: ${user.username}")
  }

  suspend fun getUserByUid(uid: String): User? {
    if (uid.isBlank()) return null
    return userDao.getUserByUid(uid)?.let { toUser(it) }
  }

  /**
   * Reconciles a cryptographically verified persisted customer session with Room on startup.
   */
  suspend fun reconcileRestoredUser(restoredUser: User): User {
    val cleanEmail = restoredUser.email.trim().lowercase()
    val existing = userDao.getUserByUid(restoredUser.uid)
      ?: if (cleanEmail.isNotBlank()) userDao.getUserByEmail(cleanEmail) else null
    if (existing != null) {
      return toUser(existing).copy(role = "customer")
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
    if (isCloudConfigured() && supabaseClient?.isQuotaRestricted() != true) {
      val resolvedUid = resolveSupabaseUserId(userId)
      val remoteRes = supabaseClient!!.upsertReturnExchangeRequest(initialDomain, resolvedUid)
      if (remoteRes.isFailure) {
        return Result.failure(remoteRes.exceptionOrNull() ?: Exception("Failed to submit return request to Supabase"))
      }
      val persistedRemoteId = remoteRes.getOrNull().orEmpty()
      if (persistedRemoteId.isNotBlank()) {
        assignedRemoteId = persistedRemoteId
      }
    } else if (isFirebaseFallbackActive()) {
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
    if (isCloudConfigured() && supabaseClient?.isQuotaRestricted() != true) {
      val resolvedUid = resolveSupabaseUserId(userId)
      val supaRes = supabaseClient!!.upsertAccountDeletionRequest(
        initialDomain.copy(userId = resolvedUid.ifBlank { userId })
      )
      if (supaRes.isFailure) {
        return Result.failure(supaRes.exceptionOrNull() ?: Exception("Failed to submit account deletion request to Supabase"))
      }
      val supaRemoteId = supaRes.getOrNull().orEmpty()
      if (supaRemoteId.isNotBlank()) {
        assignedRemoteId = supaRemoteId
      }
    } else if (isFirebaseFallbackActive()) {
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

  private suspend fun upsertCustomerProfileWithAggregatedOrders(seed: CustomerProfileSummary) {
    val client = supabaseClient ?: return
    if (!isCloudConfigured() || client.isQuotaRestricted() || !client.hasAuthenticatedSession()) return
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
    val supaUid = resolveSupabaseUserId(userUid)
    val client = supabaseClient
    val prodSupaId = productDao.getProductById(productId)?.supabaseId.orEmpty().ifBlank { productId.toString() }
    return if (exists) {
      productAlertDao.deleteAlertByType(productId, userUid, alertType)
      if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
        CoroutineScope(Dispatchers.IO).launch {
          client.deleteRemoteProductAlert(supaUid, prodSupaId, alertType)
        }
      }
      false // removed
    } else {
      val now = System.currentTimeMillis()
      val effectiveTarget = if (targetPrice > 0.0) targetPrice else currentPrice
      val localId = productAlertDao.insertAlert(
        ProductAlertEntity(
          productId = productId,
          productName = productName,
          userUid = userUid,
          alertType = alertType,
          currentPrice = currentPrice,
          targetPrice = effectiveTarget,
          createdAt = now
        )
      )
      if (isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
        val alert = ProductAlert(
          id = localId,
          productId = productId,
          productName = productName,
          userUid = supaUid,
          alertType = alertType,
          targetPrice = effectiveTarget,
          currentPrice = currentPrice,
          createdAt = now,
          isActive = true
        )
        CoroutineScope(Dispatchers.IO).launch {
          client.upsertProductAlert(alert, prodSupaId)
        }
      }
      true // added
    }
  }

  suspend fun hasProductAlert(productId: Long, userUid: String, alertType: String): Boolean {
    return productAlertDao.hasAlert(productId, userUid, alertType)
  }

  suspend fun removeProductAlert(id: Long) {
    val existing = productAlertDao.getAlertsForUserSync(activeCustomerUid).find { it.id == id }
    productAlertDao.deleteAlert(id)
    val supaUid = resolveSupabaseUserId(existing?.userUid ?: activeCustomerUid)
    val client = supabaseClient
    if (existing != null && isCloudConfigured() && client != null && client.hasAuthenticatedSession() && supaUid.isNotBlank()) {
      val prodSupaId = productDao.getProductById(existing.productId)?.supabaseId.orEmpty().ifBlank { existing.productId.toString() }
      CoroutineScope(Dispatchers.IO).launch {
        client.deleteRemoteProductAlert(supaUid, prodSupaId, existing.alertType)
      }
    }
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

}


