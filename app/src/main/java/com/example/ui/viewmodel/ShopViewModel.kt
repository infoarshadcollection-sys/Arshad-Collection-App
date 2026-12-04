package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.FirebaseAuthBridgeState
import com.example.data.firebase.FirestoreSyncSnapshot
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.model.*
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.RealtimeConnectionState
import com.example.data.supabase.SupabaseSyncStatus
import com.example.util.FirebaseServicesStatus
import com.example.util.FirebaseTelemetryManager
import com.example.util.PushNotificationManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class SortOption(val displayName: String) {
  RELEVANCE("Relevance"),
  NEWEST("Newest Arrivals"),
  PRICE_LOW_HIGH("Price: Low to High"),
  PRICE_HIGH_LOW("Price: High to Low"),
  BEST_RATED("Best Rated"),
  MOST_POPULAR("Most Popular")
}

data class FilterState(
  val selectedCategoryId: String? = null,
  val minPrice: Double = 0.0,
  val maxPrice: Double = 25000.0,
  val inStockOnly: Boolean = false,
  val selectedSize: String? = null,
  val selectedColor: String? = null,
  val minRating: Float = 0.0f,
  val discountOnly: Boolean = false
)

data class CartSummary(
  val subtotal: Double = 0.0,
  val discount: Double = 0.0,
  val deliveryFee: Double = 200.0,
  val giftWrapFee: Double = 0.0,
  val grandTotal: Double = 0.0,
  val freeDeliveryThreshold: Double = 3000.0,
  val amountNeededForFreeDelivery: Double = 0.0,
  val freeDeliveryProgress: Float = 0f
)

data class CheckoutForm(
  val fullName: String = "",
  val phone: String = "",
  val email: String = "",
  val address: String = "",
  val city: String = "Karachi",
  val area: String = "",
  val postalCode: String = "",
  val deliveryInstructions: String = "",
  val deliveryMethod: String = "Standard Courier (2-4 Days)",
  val paymentMethod: String = "Cash on Delivery",
  // Gift Shopping Features
  val isGift: Boolean = false,
  val giftRecipientName: String = "",
  val giftMessage: String = "",
  val luxuryGiftWrap: Boolean = false,
  val hidePricesOnPackingSlip: Boolean = false
)

class ShopViewModel(application: Application) : AndroidViewModel(application) {

  private val database = ArshadDatabase.getDatabase(application)
  val repository = ArshadRepository(database, application)

  // Supabase Sync States
  val syncStatus: StateFlow<SupabaseSyncStatus> = repository.syncStatus
  val lastSyncTime: StateFlow<Long> = repository.lastSyncTime
  val realtimeState: StateFlow<RealtimeConnectionState> =
    repository.supabaseRealtimeManager?.connectionState ?: MutableStateFlow(RealtimeConnectionState.Disconnected)
  val realtimeChannels: StateFlow<Map<String, String>> =
    repository.supabaseRealtimeManager?.channelStatuses ?: MutableStateFlow(emptyMap())
  val isSupabaseConfigured = MutableStateFlow(repository.supabaseConfig?.isConfigured() == true)
  val supabaseAuthEmail = MutableStateFlow(repository.getSupabaseAuthEmail())
  val isSupabaseSessionAuthenticated = MutableStateFlow(repository.isSupabaseCloudAuthenticated())

  // Firebase Firestore (Android-Only Operations) States
  val firebaseSyncSnapshot: StateFlow<FirestoreSyncSnapshot> = repository.firebaseSyncSnapshot
  val firebaseAuthState: StateFlow<FirebaseAuthBridgeState> = repository.firebaseAuthState
  val isTestingFirebase = MutableStateFlow(false)
  val firebaseTestResultMessage = MutableStateFlow<String?>(null)

  fun testFirebaseConnectivity() {
    if (isTestingFirebase.value) return
    viewModelScope.launch {
      isTestingFirebase.value = true
      firebaseTestResultMessage.value = null
      repository.syncFirebaseAuthSession(currentUser.value, forceRefresh = false)
      repository.testFirebaseConnectivity()
        .onSuccess { snap ->
          firebaseTestResultMessage.value =
            "✓ Firebase Firestore (${snap.databaseId}) connected: ${snap.flashSalesCount} Flash Sales, ${snap.bannersCount} Banners, ${snap.couponsCount} Coupons."
        }
        .onFailure { err ->
          firebaseTestResultMessage.value = err.message ?: "Firebase Firestore connection check failed."
        }
      isTestingFirebase.value = false
    }
  }

  // Navigation / UI State
  val currentScreen = MutableStateFlow("splash") // splash, onboarding, login, register, forgot_password, main, product_detail, checkout, order_confirmation, order_detail
  val selectedTab = MutableStateFlow(0) // 0: Home, 1: Categories, 2: Search, 3: Cart, 4: Account

  // Auth & Session Persistence State (Synchronously restored from role-isolated AuthSessionManager)
  private val sharedPrefs = application.getSharedPreferences("arshad_auth_prefs", android.content.Context.MODE_PRIVATE)
  private val sessionManager = AuthSessionManager(application)
  private val initialRestoredSession = sessionManager.restoreActiveSession()
  val isOnboardingCompleted = MutableStateFlow(
    sharedPrefs.getBoolean("onboarding_completed", false) || initialRestoredSession != null
  )
  val marketingNotifications = MutableStateFlow(sharedPrefs.getBoolean("marketing_notifications", true))
  val orderSmsAlerts = MutableStateFlow(sharedPrefs.getBoolean("order_sms_alerts", true))
  val currentUser = MutableStateFlow<User?>(initialRestoredSession?.user)
  val isUserLoggedIn = MutableStateFlow(initialRestoredSession != null)
  val authLoading = MutableStateFlow(false)
  val authError = MutableStateFlow<String?>(null)
  val authSuccessMessage = MutableStateFlow<String?>(null)

  @Volatile
  private var isForegroundActive: Boolean = true

  fun setForegroundActive(active: Boolean) {
    isForegroundActive = active
  }

  init {
    // Reconcile persistent customer session with Room & Supabase on startup
    viewModelScope.launch {
      val persisted = initialRestoredSession
      var resolvedUser = persisted?.user

      if (resolvedUser != null) {
        resolvedUser = repository.reconcileRestoredUser(resolvedUser)
        if (resolvedUser.uid != persisted!!.user.uid || resolvedUser.id != persisted.user.id) {
          sessionManager.saveSession(resolvedUser)
        }
        currentUser.value = resolvedUser
        isUserLoggedIn.value = true
        isOnboardingCompleted.value = true
      } else {
        val legacyUid = sessionManager.getLegacyActiveUid()
        if (!legacyUid.isNullOrBlank()) {
          val legacyUser = repository.getUserByUid(legacyUid)
          if (legacyUser != null) {
            sessionManager.saveSession(legacyUser)
            currentUser.value = legacyUser
            isUserLoggedIn.value = true
            isOnboardingCompleted.value = true
            resolvedUser = legacyUser
          }
        }
      }

      if (resolvedUser != null) {
        val savedAddr = repository.savedAddressDao.getAddressForUserSync(resolvedUser.uid)
        if (savedAddr != null) {
          checkoutForm.value = checkoutForm.value.copy(
            fullName = savedAddr.fullName,
            phone = savedAddr.phone,
            email = savedAddr.email,
            address = savedAddr.address,
            city = savedAddr.city,
            area = savedAddr.area,
            postalCode = savedAddr.postalCode
          )
        } else {
          checkoutForm.value = checkoutForm.value.copy(
            fullName = resolvedUser.username,
            email = resolvedUser.email
          )
        }
      }

      if (repository.refreshSupabaseSessionIfNeeded()) {
        supabaseAuthEmail.value = repository.getSupabaseAuthEmail()
        isSupabaseSessionAuthenticated.value = repository.isSupabaseCloudAuthenticated()
      }

      // Trigger initial Supabase & Firebase fallback sync + push device registration (guest or logged-in user)
      syncCurrentDevicePushRegistration()
      launch {
        repository.syncFirebaseAuthSession(currentUser.value)
      }
      if (repository.supabaseConfig?.isConfigured() == true) {
        repository.syncAllFromSupabase()
        if (resolvedUser != null && repository.isSupabaseCloudAuthenticated()) {
          repository.syncUserDataFromSupabase(resolvedUser.uid)
          repository.savedAddressDao.getAddressForUserSync(resolvedUser.uid)?.let { syncedAddr ->
            checkoutForm.value = checkoutForm.value.copy(
              fullName = syncedAddr.fullName,
              phone = syncedAddr.phone,
              email = syncedAddr.email,
              address = syncedAddr.address,
              city = syncedAddr.city,
              area = syncedAddr.area,
              postalCode = syncedAddr.postalCode
            )
          }
        }
        refreshSpinStatus()
      }
    }
  }

  fun syncCurrentDevicePushRegistration() {
    val app = getApplication<Application>()
    val enabled = marketingNotifications.value
    val user = currentUser.value
    PushNotificationManager.updateFcmSubscription(app, enabled) { freshToken ->
      viewModelScope.launch {
        repository.syncDeviceToken(user, enabled, freshToken)
      }
    }
    viewModelScope.launch {
      repository.syncDeviceToken(user, enabled)
    }
  }

  fun refreshFromSupabase(force: Boolean = false) {
    viewModelScope.launch {
      repository.syncAllFromSupabase(force)
      val user = currentUser.value
      if (user != null && repository.isSupabaseCloudAuthenticated()) {
        repository.syncUserDataFromSupabase(user.uid)
      }
      syncCurrentDevicePushRegistration()
    }
  }

  // Catalog State
  val allProducts = repository.allActiveProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val categories = repository.allCategories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val banners = repository.activeBanners.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val featuredProducts = repository.featuredProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val bestSellers = repository.bestSellers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val newArrivals = repository.newArrivals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val allFlashSales = repository.allFlashSales.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val homepageFlashSaleState = repository.homepageFlashSaleState.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomepageFlashSaleState())
  val flashSaleProducts = repository.flashSaleProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val appSettings = repository.appSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
  val activeCoupons = repository.allActiveCoupons.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  fun enabledPaymentMethods(settings: AppSettings = appSettings.value): List<String> {
    val methods = mutableListOf<String>()
    if (settings.isCodEnabled) methods.add("Cash on Delivery")
    if (settings.isBankTransferEnabled) methods.add("Direct Bank Transfer")
    if (settings.isJazzCashEnabled) methods.add("JazzCash")
    if (settings.isEasyPaisaEnabled) methods.add("EasyPaisa")
    if (methods.isEmpty()) methods.add("Cash on Delivery")
    return methods
  }

  // Search & Filter State
  private val recentSearchesPrefsKey = "recent_searches_history_v1"

  private fun loadPersistedRecentSearches(): List<String> {
    val raw = sharedPrefs.getString(recentSearchesPrefsKey, null)?.trim().orEmpty()
    if (raw.isBlank()) return emptyList()
    return try {
      val array = org.json.JSONArray(raw)
      buildList<String> {
        for (i in 0 until array.length()) {
          val term = array.optString(i).trim()
          if (term.isNotBlank() && none { it.equals(term, ignoreCase = true) }) {
            add(term)
          }
        }
      }.take(8)
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun persistRecentSearches(terms: List<String>) {
    val array = org.json.JSONArray()
    terms.forEach { array.put(it) }
    sharedPrefs.edit().putString(recentSearchesPrefsKey, array.toString()).apply()
  }

  val searchQuery = MutableStateFlow("")
  val searchFilter = MutableStateFlow(FilterState())
  val sortOption = MutableStateFlow(SortOption.RELEVANCE)
  val recentSearches = MutableStateFlow(loadPersistedRecentSearches())
  val popularSearches = listOf("Men's Kurta", "Embroidered Suit", "King Bed Sheet", "Curtains", "Crockery Set", "3-Piece Suit")

  val filteredProducts: StateFlow<List<Product>> = combine(
    allProducts,
    searchQuery,
    searchFilter,
    sortOption
  ) { products, query, filter, sort ->
    var result = products.filter { product ->
      val matchesQuery = query.isBlank() ||
          product.name.contains(query, ignoreCase = true) ||
          product.description.contains(query, ignoreCase = true) ||
          product.brand.contains(query, ignoreCase = true) ||
          product.sku.contains(query, ignoreCase = true) ||
          product.tags.any { it.contains(query, ignoreCase = true) }

      val matchesCategory = filter.selectedCategoryId == null || product.categoryId == filter.selectedCategoryId
      val matchesPrice = product.currentPrice in filter.minPrice..filter.maxPrice
      val matchesStock = !filter.inStockOnly || product.isInStock
      val matchesRating = product.rating >= filter.minRating
      val matchesDiscount = !filter.discountOnly || product.discountPercent > 0
      val matchesSize = filter.selectedSize == null || product.sizes.contains(filter.selectedSize)
      val matchesColor = filter.selectedColor == null || product.colors.contains(filter.selectedColor)

      matchesQuery && matchesCategory && matchesPrice && matchesStock && matchesRating && matchesDiscount && matchesSize && matchesColor
    }

    result = when (sort) {
      SortOption.RELEVANCE -> result
      SortOption.NEWEST -> result.sortedByDescending { it.createdAt }
      SortOption.PRICE_LOW_HIGH -> result.sortedBy { it.currentPrice }
      SortOption.PRICE_HIGH_LOW -> result.sortedByDescending { it.currentPrice }
      SortOption.BEST_RATED -> result.sortedByDescending { it.rating }
      SortOption.MOST_POPULAR -> result.sortedByDescending { it.reviewCount }
    }
    result
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Wishlist
  val wishlistItems = repository.wishlistItems.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Cart & Pricing
  val cartItems = repository.cartItems.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val appliedCouponCode = MutableStateFlow("")
  val couponDiscount = MutableStateFlow(0.0)
  val couponErrorMessage = MutableStateFlow<String?>(null)

  // Spin & Win Checkout Coupon State
  val appliedSpinCoupon = MutableStateFlow<SpinCouponValidation?>(null)
  private val spinCouponValidatedSubtotal = MutableStateFlow<Double?>(null)
  val spinCouponInput = MutableStateFlow("")
  val isSpinCouponValidating = MutableStateFlow(false)
  val spinCouponErrorMessage = MutableStateFlow<String?>(null)
  val spinRedeemWarningMessage = MutableStateFlow<String?>(null)

  // Checkout State
  val checkoutForm = MutableStateFlow(CheckoutForm())
  val isPlacingOrder = MutableStateFlow(false)
  val orderPlacementError = MutableStateFlow<String?>(null)
  val lastPlacedOrder = MutableStateFlow<CustomerOrder?>(null)

  val cartSummary: StateFlow<CartSummary> = combine(
    cartItems,
    couponDiscount,
    appSettings,
    checkoutForm,
    appliedSpinCoupon
  ) { items, discount, settings, form, spinCoupon ->
    val subtotal = items.sumOf { it.itemTotal }
    val freeThreshold = settings.freeDeliveryThreshold
    val baseFee = DeliveryCalculator.computeBaseDeliveryFee(subtotal, settings)
    val giftWrap = if (form.isGift && form.luxuryGiftWrap) 150.0 else 0.0

    val effectiveDiscount = when {
      spinCoupon != null && !spinCoupon.isFreeDelivery -> minOf(subtotal, maxOf(0.0, spinCoupon.discount))
      spinCoupon == null -> discount
      else -> 0.0
    }
    val fee = when {
      spinCoupon != null && spinCoupon.isFreeDelivery -> maxOf(0.0, baseFee - maxOf(spinCoupon.discount, baseFee))
      else -> baseFee
    }
    val grandTotal = maxOf(0.0, subtotal - effectiveDiscount + fee + giftWrap)
    val needed = DeliveryCalculator.amountRemainingForFreeDelivery(subtotal, settings)
    val progress = DeliveryCalculator.progressFraction(subtotal, settings)

    CartSummary(
      subtotal = subtotal,
      discount = effectiveDiscount,
      deliveryFee = fee,
      giftWrapFee = giftWrap,
      grandTotal = grandTotal,
      freeDeliveryThreshold = freeThreshold,
      amountNeededForFreeDelivery = needed,
      freeDeliveryProgress = progress
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CartSummary())

  // Selected Product Detail State
  val selectedProduct = MutableStateFlow<Product?>(null)
  val selectedSize = MutableStateFlow("")
  val selectedColor = MutableStateFlow("")
  val selectedQuantity = MutableStateFlow(1)
  val productReviews = MutableStateFlow<List<Review>>(emptyList())

  // Orders State
  val customerOrders = repository.allOrders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val selectedOrder = MutableStateFlow<CustomerOrder?>(null)

  // Return & Exchange Requests
  val userReturnRequests: StateFlow<List<ReturnExchangeRequest>> = combine(
    repository.allReturnExchangeRequests,
    currentUser,
    firebaseAuthState
  ) { allReqs, user, fbState ->
    val fbEmail = (fbState as? FirebaseAuthBridgeState.Authenticated)?.email.orEmpty()
    val userEmail = user?.email.orEmpty()
    if (userEmail.isNotBlank() || fbEmail.isNotBlank()) {
      allReqs.filter {
        (userEmail.isNotBlank() && it.customerEmail.equals(userEmail, ignoreCase = true)) ||
          (fbEmail.isNotBlank() && it.customerEmail.equals(fbEmail, ignoreCase = true))
      }
    } else {
      emptyList()
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Account Deletion Requests
  val userDeletionRequest: StateFlow<AccountDeletionRequest?> = combine(
    repository.allAccountDeletionRequests,
    currentUser,
    firebaseAuthState
  ) { allReqs, user, fbState ->
    val fbAuthed = fbState as? FirebaseAuthBridgeState.Authenticated
    val userEmail = user?.email.orEmpty()
    val fbEmail = fbAuthed?.email.orEmpty()
    val fbUid = fbAuthed?.uid.orEmpty()
    if (user != null || fbAuthed != null) {
      allReqs.firstOrNull {
        (userEmail.isNotBlank() && it.userEmail.equals(userEmail, ignoreCase = true)) ||
          (fbEmail.isNotBlank() && it.userEmail.equals(fbEmail, ignoreCase = true)) ||
          (user != null && it.userId == user.uid) ||
          (fbUid.isNotBlank() && it.userId == fbUid)
      }
    } else {
      null
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  // Recently Viewed Products
  val recentlyViewed = MutableStateFlow<List<Product>>(emptyList())

  // Notifications
  val notifications = repository.allNotifications.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val showNotificationsInbox = MutableStateFlow(false)

  fun openNotificationsInbox() {
    showNotificationsInbox.value = true
    viewModelScope.launch {
      repository.markAllNotificationsAsRead()
    }
  }

  fun closeNotificationsInbox() {
    showNotificationsInbox.value = false
  }

  // Flash Sale Timer & Live Evaluation Clock
  val flashSaleSecondsLeft = MutableStateFlow(0)
  val flashSaleNowMs = MutableStateFlow(System.currentTimeMillis())

  init {
    // Initialize Notification Channels
    PushNotificationManager.initNotificationChannel(application)
    PushNotificationManager.syncPreferenceFlag(application, marketingNotifications.value)

    // Keep countdown synchronized immediately when Flash Sale campaigns change
    viewModelScope.launch {
      homepageFlashSaleState.collect { state ->
        flashSaleSecondsLeft.value = state.remainingSeconds.toInt().coerceAtLeast(0)
      }
    }

    // Keep checkout payment method aligned with enabled payment gateways in AppSettings
    viewModelScope.launch {
      appSettings.collect { settings ->
        val enabled = enabledPaymentMethods(settings)
        val current = checkoutForm.value.paymentMethod
        if (current !in enabled) {
          checkoutForm.value = checkoutForm.value.copy(paymentMethod = enabled.first())
        }
      }
    }

    // Flash sale auto-start / auto-expiry & Spin cooldown countdown loop
    viewModelScope.launch {
      var lastLiveSignature = ""
      while (true) {
        delay(1000)
        val nowMs = System.currentTimeMillis()
        flashSaleNowMs.value = nowMs
        val salesSnapshot = allFlashSales.value
        val liveSignature = salesSnapshot
          .filter { it.statusAt(nowMs) == FlashSaleStatus.ACTIVE }
          .joinToString(",") { "${it.id}:${it.updatedAt}" }
        if (liveSignature != lastLiveSignature) {
          lastLiveSignature = liveSignature
          repository.refreshActiveFlashSaleWindow(nowMs)
        }
        val primaryActive = salesSnapshot
          .filter { it.isLiveAt(nowMs) }
          .minByOrNull { it.endTimeMs }
        flashSaleSecondsLeft.value = primaryActive?.remainingSecondsAt(nowMs)?.toInt()?.coerceAtLeast(0) ?: 0
        updateSpinCountdownTick()
      }
    }

    // Periodic foreground central catalog & promotions auto-refresh every 45 seconds
    viewModelScope.launch {
      while (true) {
        delay(10 * 60_000L) // sync once every 10 minutes
        if (isForegroundActive && repository.supabaseConfig?.isConfigured() == true) {
          repository.syncAllFromSupabase(force = false)
        }
      }
    }

    // Automatically remove applied Spin & Win coupon if cart subtotal changes
    viewModelScope.launch {
      cartItems.collect { items ->
        val applied = appliedSpinCoupon.value
        val expectedSubtotal = spinCouponValidatedSubtotal.value
        if (applied != null && expectedSubtotal != null) {
          val newSubtotal = items.sumOf { it.itemTotal }
          if (kotlin.math.abs(newSubtotal - expectedSubtotal) > 0.01) {
            appliedSpinCoupon.value = null
            spinCouponValidatedSubtotal.value = null
            spinCouponErrorMessage.value = if (newSubtotal > 0.0) {
              "Cart subtotal changed. Please re-apply your Spin & Win coupon."
            } else {
              null
            }
          }
        }
      }
    }
  }

  private var reviewsCollectionJob: Job? = null

  fun selectProduct(product: Product) {
    selectedProduct.value = product
    selectedSize.value = product.sizes.firstOrNull() ?: ""
    selectedColor.value = product.colors.firstOrNull() ?: ""
    selectedQuantity.value = 1

    // Record in recently viewed
    val currentRecent = recentlyViewed.value.filter { it.id != product.id }
    recentlyViewed.value = listOf(product) + currentRecent.take(9)

    reviewsCollectionJob?.cancel()
    reviewsCollectionJob = viewModelScope.launch {
      repository.getReviewsForProduct(product.id).collect { reviews ->
        productReviews.value = reviews
      }
    }
    FirebaseTelemetryManager.logProductView(getApplication(), product)
    currentScreen.value = "product_detail"
  }

  fun toggleWishlist(productId: Long) {
    viewModelScope.launch {
      repository.toggleWishlist(productId)
    }
  }

  fun addToCart(product: Product, size: String = "", color: String = "", quantity: Int = 1) {
    viewModelScope.launch {
      val finalSize = if (size.isNotBlank()) size else product.sizes.firstOrNull() ?: ""
      val finalColor = if (color.isNotBlank()) color else product.colors.firstOrNull() ?: ""
      repository.addToCart(product.id, finalSize, finalColor, quantity)
      FirebaseTelemetryManager.logAddToCart(getApplication(), product, quantity)
    }
  }

  fun updateCartItemQuantity(cartItemId: Long, newQty: Int) {
    viewModelScope.launch {
      repository.updateCartQuantity(cartItemId, newQty)
    }
  }

  fun removeCartItem(cartItemId: Long) {
    viewModelScope.launch {
      repository.removeCartItem(cartItemId)
    }
  }

  fun clearCart() {
    viewModelScope.launch {
      repository.clearCart()
      couponDiscount.value = 0.0
      appliedCouponCode.value = ""
      removeSpinCoupon()
    }
  }

  fun applyCoupon(code: String) {
    viewModelScope.launch {
      couponErrorMessage.value = null
      val subtotal = cartSummary.value.subtotal
      val (valid, discount) = repository.validateCoupon(code, subtotal)
      if (valid) {
        // Keep only one coupon active at a time
        removeSpinCoupon()
        appliedCouponCode.value = code.uppercase().trim()
        couponDiscount.value = discount
      } else {
        couponErrorMessage.value = "Invalid or expired coupon code, or minimum amount not met."
      }
    }
  }

  fun removeCoupon() {
    appliedCouponCode.value = ""
    couponDiscount.value = 0.0
    couponErrorMessage.value = null
  }

  fun applySpinCoupon(code: String) {
    val cleanCode = code.trim()
    if (cleanCode.isBlank()) {
      spinCouponErrorMessage.value = "Please enter a Spin & Win coupon code."
      return
    }
    if (!isUserLoggedIn.value) {
      spinCouponErrorMessage.value = "Please log in to apply a Spin & Win coupon."
      return
    }
    if (isSpinCouponValidating.value) return

    viewModelScope.launch {
      isSpinCouponValidating.value = true
      spinCouponErrorMessage.value = null

      val items = cartItems.value
      val subtotal = items.sumOf { it.itemTotal }
      val settings = appSettings.value
      val baseShipping = DeliveryCalculator.computeBaseDeliveryFee(subtotal, settings)

      val res = repository.validateSpinCoupon(
        code = cleanCode,
        subtotal = subtotal,
        shipping = baseShipping
      )
      isSpinCouponValidating.value = false

      res.onSuccess { validation ->
        // Single coupon rule: clear any existing standard voucher before applying spin coupon
        removeCoupon()
        appliedSpinCoupon.value = validation
        spinCouponValidatedSubtotal.value = subtotal
        spinCouponInput.value = validation.code
        spinCouponErrorMessage.value = null
      }.onFailure { err ->
        spinCouponErrorMessage.value = err.message ?: SpinErrorMapper.mapCouponError("COUPON_INVALID")
      }
    }
  }

  fun removeSpinCoupon() {
    appliedSpinCoupon.value = null
    spinCouponValidatedSubtotal.value = null
    spinCouponErrorMessage.value = null
  }

  fun submitReview(productId: Long, customerName: String, rating: Float, reviewText: String) {
    viewModelScope.launch {
      repository.submitReview(productId, customerName, rating, reviewText)
    }
  }

  fun placeOrder() {
    viewModelScope.launch {
      val form = checkoutForm.value
      if (form.fullName.isBlank() || form.phone.isBlank() || form.address.isBlank() || form.city.isBlank()) {
        orderPlacementError.value = "Please complete all mandatory contact & delivery fields."
        return@launch
      }

      val items = cartItems.value
      if (items.isEmpty()) {
        orderPlacementError.value = "Your cart is empty."
        return@launch
      }

      val spinCouponToRedeem = appliedSpinCoupon.value

      isPlacingOrder.value = true
      orderPlacementError.value = null
      spinRedeemWarningMessage.value = null

      val estimatedTotal = items.sumOf { it.itemTotal }
      FirebaseTelemetryManager.logBeginCheckout(
        context = getApplication(),
        totalAmount = estimatedTotal,
        itemCount = items.sumOf { it.quantity }
      )

      val giftNotes = if (form.isGift) {
        val wrapText = if (form.luxuryGiftWrap) "Gold Luxury Wrapping (+Rs.150)" else "Standard Packaging"
        val recipient = form.giftRecipientName.ifBlank { form.fullName }
        val slipText = if (form.hidePricesOnPackingSlip) "Hide Prices on Slip: YES" else "Show Prices: YES"
        " [GIFT ORDER: For $recipient | Message: '${form.giftMessage}' | $wrapText | $slipText]"
      } else ""
      val combinedInstructions = (form.deliveryInstructions + giftNotes).trim()

      val result = repository.placeOrder(
        customerName = form.fullName.ifBlank { currentUser.value?.username ?: "" },
        phone = form.phone,
        email = form.email.ifBlank { currentUser.value?.email ?: "" },
        address = form.address,
        city = form.city,
        area = form.area,
        postalCode = form.postalCode,
        deliveryInstructions = combinedInstructions,
        itemsToPurchase = items,
        couponCode = appliedCouponCode.value,
        paymentMethod = form.paymentMethod,
        deliveryFeeConfig = appSettings.value.defaultDeliveryFee,
        freeDeliveryThreshold = appSettings.value.freeDeliveryThreshold,
        userId = currentUser.value?.uid ?: "guest_user",
        spinCouponCode = spinCouponToRedeem?.code.orEmpty(),
        spinCouponKind = spinCouponToRedeem?.kind.orEmpty(),
        spinCouponDiscount = spinCouponToRedeem?.discount ?: 0.0
      )

      result.onSuccess { order ->
        // Clear applied coupons before navigating to order confirmation
        appliedCouponCode.value = ""
        couponDiscount.value = 0.0
        appliedSpinCoupon.value = null
        spinCouponValidatedSubtotal.value = null
        spinCouponInput.value = ""
        spinCouponErrorMessage.value = null

        FirebaseTelemetryManager.logPurchase(
          context = getApplication(),
          orderNumber = order.orderNumber,
          totalAmount = order.total
        )

        lastPlacedOrder.value = order
        currentScreen.value = "order_confirmation"
        isPlacingOrder.value = false

        // Only after order is saved, redeem the Spin & Win coupon in Supabase.
        // If redeem fails, warn user to contact support without undoing the order.
        if (spinCouponToRedeem != null) {
          val redeemRes = repository.redeemSpinCoupon(
            code = spinCouponToRedeem.code,
            orderNumber = order.orderNumber
          )
          redeemRes.onFailure {
            spinRedeemWarningMessage.value =
              "Order #${order.orderNumber} is confirmed, but coupon '${spinCouponToRedeem.code}' could not be finalized automatically. Please contact support."
          }
        }
      }.onFailure { error ->
        isPlacingOrder.value = false
        orderPlacementError.value = error.message ?: "Failed to place order. Please try again."
      }
    }
  }

  fun syncLiveOrders(onComplete: ((Boolean, String) -> Unit)? = null) {
    viewModelScope.launch {
      val res = repository.syncOrdersWithSupabase()
      res.onSuccess { count ->
        onComplete?.invoke(true, "Synchronized $count new orders from Supabase.")
      }.onFailure { err ->
        onComplete?.invoke(false, err.message ?: "Sync failed.")
      }
    }
  }

  fun selectOrder(order: CustomerOrder) {
    selectedOrder.value = order
    currentScreen.value = "order_detail"
  }

  fun updateSearchQuery(query: String) {
    searchQuery.value = query
  }

  fun saveRecentSearch(query: String) {
    val normalized = query.trim()
    if (normalized.isBlank()) return
    val updated = (listOf(normalized) + recentSearches.value.filterNot { it.equals(normalized, ignoreCase = true) }).take(8)
    if (updated != recentSearches.value) {
      recentSearches.value = updated
      persistRecentSearches(updated)
    }
  }

  fun clearRecentSearches() {
    recentSearches.value = emptyList()
    sharedPrefs.edit().remove(recentSearchesPrefsKey).apply()
  }

  fun performSearch(query: String) {
    searchQuery.value = query
    saveRecentSearch(query)
    if (query.isNotBlank()) {
      FirebaseTelemetryManager.logSearch(getApplication(), query.trim())
    }
  }

  fun getFirebaseServicesStatus(): FirebaseServicesStatus =
    FirebaseTelemetryManager.getStatus(getApplication())

  fun clearSearch() {
    searchQuery.value = ""
  }

  fun updateFilter(filter: FilterState) {
    searchFilter.value = filter
  }

  fun resetFilter() {
    searchFilter.value = FilterState()
  }



  fun openProductById(productId: Long, supabaseId: String = "") {
    viewModelScope.launch {
      val product = (if (productId > 0) repository.getProductById(productId) else null)
        ?: if (supabaseId.isNotBlank()) repository.getProductBySupabaseId(supabaseId) else null
      if (product != null) {
        selectProduct(product)
      } else {
        currentScreen.value = "main"
      }
    }
  }

  fun openOrderByNumber(orderNumber: String) {
    viewModelScope.launch {
      val order = if (orderNumber.isNotBlank()) repository.getOrderByNumber(orderNumber) else null
      if (order != null) {
        selectedOrder.value = order
        currentScreen.value = "order_detail"
      } else {
        currentScreen.value = "orders"
      }
    }
  }

  fun recordIncomingNotificationFromIntent(
    title: String,
    message: String,
    type: String,
    remoteId: String,
    dedupKey: String,
    actionLink: String,
    imageUrl: String = ""
  ) {
    if (title.isBlank() || message.isBlank()) return
    val effDedup = dedupKey.ifBlank { remoteId }
    viewModelScope.launch {
      if (effDedup.isNotBlank()) {
        PushNotificationManager.markDedupKeyProcessed(getApplication(), effDedup)
      }
      repository.insertNotification(
        title = title,
        message = message,
        type = type.ifBlank { "ANNOUNCEMENT" },
        imageUrl = imageUrl,
        actionLink = actionLink,
        deliveryStatus = "DELIVERED",
        remoteId = remoteId,
        dedupKey = effDedup
      )
    }
  }



  // --- Return & Exchange Methods ---
  fun submitReturnExchangeRequest(
    orderNumber: String,
    customerName: String,
    customerPhone: String,
    customerEmail: String,
    requestType: String,
    reason: String,
    details: String,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.submitReturnExchangeRequest(
        orderNumber = orderNumber,
        customerName = customerName,
        customerPhone = customerPhone,
        customerEmail = customerEmail,
        requestType = requestType,
        reason = reason,
        details = details,
        userId = currentUser.value?.uid.orEmpty()
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to submit request") }
    }
  }



  // --- Account Deletion Methods ---
  fun submitAccountDeletionRequest(
    reason: String,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    val user = currentUser.value
    if (user == null || user.email.isBlank()) {
      onError("Please log in to submit an account deletion request.")
      return
    }
    viewModelScope.launch {
      val res = repository.submitAccountDeletionRequest(
        userId = user.uid,
        userEmail = user.email,
        username = user.username,
        reason = reason
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to submit deletion request") }
    }
  }



  // --- Password Management ---
  fun changeUserPassword(
    oldPass: String,
    newPass: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
  ) {
    val user = currentUser.value
    if (user == null) {
      onError("User not authenticated.")
      return
    }
    viewModelScope.launch {
      val res = repository.changePassword(user.id, oldPass, newPass)
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to change password.") }
    }
  }



  // --- Customer Authentication & Session Management Actions ---

  fun setOnboardingCompleted() {
    sharedPrefs.edit().putBoolean("onboarding_completed", true).apply()
    isOnboardingCompleted.value = true
  }

  fun continueAsGuest() {
    sharedPrefs.edit()
      .putBoolean("onboarding_completed", true)
      .putBoolean("guest_mode", true)
      .apply()
    isOnboardingCompleted.value = true
    currentScreen.value = "main"
    selectedTab.value = 0
    syncCurrentDevicePushRegistration()
  }

  fun register(
    email: String,
    username: String,
    password: String,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      authLoading.value = true
      authError.value = null
      authSuccessMessage.value = null

      val result = repository.registerUser(email, username, password)
      authLoading.value = false

      result.onSuccess { user ->
        sessionManager.saveSession(user)

        isOnboardingCompleted.value = true
        currentUser.value = user
        isUserLoggedIn.value = true
        supabaseAuthEmail.value = repository.getSupabaseAuthEmail()
        isSupabaseSessionAuthenticated.value = repository.isSupabaseCloudAuthenticated()
        repository.mergeGuestCartOnLogin(user)
        launch { repository.syncFirebaseAuthSession(user, forceRefresh = true) }
        syncCurrentDevicePushRegistration()

        checkoutForm.value = checkoutForm.value.copy(
          fullName = user.username,
          email = user.email
        )

        authSuccessMessage.value = "Account created successfully. Welcome to Arshad Collection!"
        currentScreen.value = "main"
        selectedTab.value = 0
        refreshSpinStatus()
        onSuccess()
      }.onFailure { error ->
        authError.value = error.message ?: "Failed to register account."
      }
    }
  }

  fun login(
    email: String,
    username: String = "",
    password: String,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      authLoading.value = true
      authError.value = null
      authSuccessMessage.value = null

      val result = repository.loginUser(email, username, password)
      authLoading.value = false

      result.onSuccess { user ->
        sessionManager.saveSession(user)

        isOnboardingCompleted.value = true
        currentUser.value = user
        isUserLoggedIn.value = true
        supabaseAuthEmail.value = repository.getSupabaseAuthEmail()
        isSupabaseSessionAuthenticated.value = repository.isSupabaseCloudAuthenticated()
        repository.mergeGuestCartOnLogin(user)
        launch { repository.syncFirebaseAuthSession(user, forceRefresh = true) }
        syncCurrentDevicePushRegistration()

        // Pre-fill checkout form with user details and saved address
        val savedAddr = repository.savedAddressDao.getAddressForUserSync(user.uid)
        if (savedAddr != null) {
          checkoutForm.value = checkoutForm.value.copy(
            fullName = savedAddr.fullName,
            phone = savedAddr.phone,
            email = savedAddr.email,
            address = savedAddr.address,
            city = savedAddr.city,
            area = savedAddr.area,
            postalCode = savedAddr.postalCode
          )
        } else {
          checkoutForm.value = checkoutForm.value.copy(
            fullName = user.username,
            email = user.email
          )
        }

        authSuccessMessage.value = "Welcome back, ${user.username}!"
        currentScreen.value = "main"
        selectedTab.value = 0
        refreshSpinStatus()
        onSuccess()
      }.onFailure {
        // Enforce safe credential error without revealing internal state
        authError.value = "Email or password is incorrect."
      }
    }
  }

  fun logout() {
    sessionManager.clearActiveSession()
    repository.clearSupabaseAuthSession()
    supabaseAuthEmail.value = ""
    isSupabaseSessionAuthenticated.value = false

    currentUser.value = null
    isUserLoggedIn.value = false
    authError.value = null
    authSuccessMessage.value = null
    removeSpinCoupon()
    currentScreen.value = "login"
    viewModelScope.launch { repository.syncFirebaseAuthSession(null) }
    syncCurrentDevicePushRegistration()
    refreshSpinStatus()
  }

  fun clearAuthMessages() {
    authError.value = null
    authSuccessMessage.value = null
  }

  // --- Multi-Step Forgot Password Flow ---
  val forgotPasswordStep = MutableStateFlow(1) // 1: Email, 2: OTP, 3: New Password, 4: Success
  val forgotPasswordEmail = MutableStateFlow("")
  val forgotPasswordToken = MutableStateFlow("")
  val forgotPasswordLoading = MutableStateFlow(false)
  val forgotPasswordError = MutableStateFlow<String?>(null)
  val forgotPasswordSuccessMsg = MutableStateFlow<String?>(null)

  fun startForgotPasswordFlow(initialEmail: String = "") {
    forgotPasswordStep.value = 1
    forgotPasswordEmail.value = initialEmail.trim()
    forgotPasswordToken.value = ""
    forgotPasswordLoading.value = false
    forgotPasswordError.value = null
    forgotPasswordSuccessMsg.value = null
    currentScreen.value = "forgot_password"
  }

  fun submitForgotPasswordEmail(
    email: String,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      forgotPasswordLoading.value = true
      forgotPasswordError.value = null
      val result = repository.requestPasswordReset(email)
      forgotPasswordLoading.value = false

      result.onSuccess { initiation ->
        forgotPasswordEmail.value = initiation.email
        forgotPasswordToken.value = initiation.token
        forgotPasswordSuccessMsg.value = initiation.message
        forgotPasswordStep.value = 2
        onSuccess()
      }.onFailure { err ->
        forgotPasswordError.value = err.message ?: "Failed to initiate password recovery."
      }
    }
  }

  fun submitResetOtp(
    otpCode: String,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      forgotPasswordLoading.value = true
      forgotPasswordError.value = null
      val result = repository.verifyResetOtp(forgotPasswordEmail.value, otpCode)
      forgotPasswordLoading.value = false

      result.onSuccess { verifiedToken ->
        forgotPasswordToken.value = verifiedToken
        forgotPasswordStep.value = 3
        onSuccess()
      }.onFailure { err ->
        forgotPasswordError.value = err.message ?: "Invalid or expired verification code."
      }
    }
  }

  fun submitNewPassword(
    newPass: String,
    onSuccess: () -> Unit = {}
  ) {
    viewModelScope.launch {
      forgotPasswordLoading.value = true
      forgotPasswordError.value = null
      val result = repository.resetPasswordWithToken(
        email = forgotPasswordEmail.value,
        token = forgotPasswordToken.value,
        newPass = newPass
      )
      forgotPasswordLoading.value = false

      result.onSuccess {
        forgotPasswordStep.value = 4
        authSuccessMessage.value = "Password successfully reset! You can now log in."
        onSuccess()
      }.onFailure { err ->
        forgotPasswordError.value = err.message ?: "Failed to reset password."
      }
    }
  }

  fun resetForgotPasswordFlow() {
    forgotPasswordStep.value = 1
    forgotPasswordEmail.value = ""
    forgotPasswordToken.value = ""
    forgotPasswordLoading.value = false
    forgotPasswordError.value = null
    forgotPasswordSuccessMsg.value = null
  }

  // --- Saved Delivery Address State & Actions ---
  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  val userSavedAddress: StateFlow<SavedAddress?> = currentUser.flatMapLatest { user ->
    if (user != null) {
      repository.getSavedAddress(user.uid)
    } else {
      flowOf(null)
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  fun saveCustomerAddress(
    fullName: String,
    phone: String,
    email: String,
    address: String,
    city: String,
    area: String,
    postalCode: String,
    onSuccess: () -> Unit = {}
  ) {
    val uid = currentUser.value?.uid ?: "guest_user"
    viewModelScope.launch {
      repository.saveUserAddress(
        SavedAddress(
          userUid = uid,
          fullName = fullName,
          phone = phone,
          email = email,
          address = address,
          city = city,
          area = area,
          postalCode = postalCode
        )
      )
      // Also update current active checkout form
      checkoutForm.value = checkoutForm.value.copy(
        fullName = fullName,
        phone = phone,
        email = email,
        address = address,
        city = city,
        area = area,
        postalCode = postalCode
      )
      onSuccess()
    }
  }

  // --- AI Assistant State & Actions (Lazy, On-Demand Initialization) ---
  internal var geminiAiServiceFactory: () -> com.example.data.ai.GeminiAiService = {
    com.example.data.ai.GeminiAiService()
  }
  private var _geminiAiService: com.example.data.ai.GeminiAiService? = null
  internal var geminiAiService: com.example.data.ai.GeminiAiService
    get() = ensureAiInitialized()
    set(value) {
      synchronized(this) {
        _geminiAiService = value
        isAiInitialized.value = true
        aiResponseCache.clear()
        if (aiMessages.value.isEmpty()) {
          aiMessages.value = listOf(createInitialAiWelcomeMessage())
        }
      }
    }

  val isAiInitialized = MutableStateFlow(false)
  private var activeAiJob: kotlinx.coroutines.Job? = null
  private var aiRequestSeq: Long = 0L
  private var lastSubmittedPrompt: String = ""
  private var lastSubmittedAtMs: Long = 0L
  private val aiResponseCache = LinkedHashMap<String, com.example.data.ai.AiGenerationOutcome>()

  val isAiAssistantOpen = MutableStateFlow(false)
  val isAiThinking = MutableStateFlow(false)

  private fun createInitialAiWelcomeMessage() = com.example.data.ai.ChatMessage(
    sender = com.example.data.ai.ChatSender.ASSISTANT,
    text = "Assalam-o-Alaikum! 🌟 Welcome to **Arshad Collection**.\n\nI am your AI Personal Stylist & Shopping Assistant. Ask me anything about:\n• Product recommendations & festive styles\n• Sizing, prices & in-stock availability\n• Delivery times (2-4 business days) & 7-day returns\n• Order tracking & customer support\n\nHow can I help you today?"
  )

  val aiMessages = MutableStateFlow<List<com.example.data.ai.ChatMessage>>(emptyList())

  val aiSuggestedPrompts = listOf(
    "👗 Recommend festive wear under Rs. 4,000",
    "🚚 What are delivery charges & shipping times?",
    "🔄 How does the 7-day return policy work?",
    "👔 Best men's kurta for Eid & events",
    "📦 How can I track my order status?",
    "💬 Contact Arshad Collection on WhatsApp"
  )

  @Synchronized
  fun ensureAiInitialized(): com.example.data.ai.GeminiAiService {
    val existing = _geminiAiService
    if (existing != null) {
      if (!isAiInitialized.value) {
        isAiInitialized.value = true
      }
      if (aiMessages.value.isEmpty()) {
        aiMessages.value = listOf(createInitialAiWelcomeMessage())
      }
      return existing
    }
    val created = geminiAiServiceFactory()
    _geminiAiService = created
    isAiInitialized.value = true
    if (aiMessages.value.isEmpty()) {
      aiMessages.value = listOf(createInitialAiWelcomeMessage())
    }
    return created
  }

  fun openAiAssistant() {
    ensureAiInitialized()
    isAiAssistantOpen.value = true
  }

  fun closeAiAssistant() {
    isAiAssistantOpen.value = false
  }

  fun clearAiChat() {
    aiRequestSeq++
    activeAiJob?.cancel()
    activeAiJob = null
    isAiThinking.value = false
    lastSubmittedPrompt = ""
    lastSubmittedAtMs = 0L
    aiResponseCache.clear()
    aiMessages.value = if (isAiInitialized.value) {
      listOf(createInitialAiWelcomeMessage())
    } else {
      emptyList()
    }
  }

  private fun buildAiCacheKey(prompt: String): String {
    val settings = appSettings.value
    val userUid = currentUser.value?.uid.orEmpty()
    val userOrderCount = customerOrders.value.count { it.userId == userUid }
    return buildString {
      append(prompt.trim().lowercase())
      append('|')
      append(allProducts.value.size)
      append('|')
      append(settings.defaultDeliveryFee)
      append('|')
      append(settings.freeDeliveryThreshold)
      append('|')
      append(settings.whatsappNumber)
      append('|')
      append(userUid)
      append('|')
      append(userOrderCount)
    }
  }

  fun sendAiUserMessage(userPrompt: String) {
    val prompt = userPrompt.trim()
    if (prompt.isBlank() || isAiThinking.value || activeAiJob?.isActive == true) return

    ensureAiInitialized()

    val now = System.currentTimeMillis()
    val lastAssistantMsg = aiMessages.value.lastOrNull { it.sender == com.example.data.ai.ChatSender.ASSISTANT }
    if (prompt.equals(lastSubmittedPrompt, ignoreCase = true) &&
      (now - lastSubmittedAtMs) < 1500L &&
      lastAssistantMsg?.isError != true
    ) {
      return
    }
    lastSubmittedPrompt = prompt
    lastSubmittedAtMs = now

    val cacheKey = buildAiCacheKey(prompt)
    val cachedOutcome = aiResponseCache[cacheKey]
    if (cachedOutcome != null && cachedOutcome.isComplete) {
      val userMsg = com.example.data.ai.ChatMessage(
        sender = com.example.data.ai.ChatSender.USER,
        text = prompt
      )
      val cachedAssistantMsg = com.example.data.ai.ChatMessage(
        sender = com.example.data.ai.ChatSender.ASSISTANT,
        text = cachedOutcome.text,
        recommendedProducts = cachedOutcome.recommendedProducts,
        isError = false,
        showWhatsAppButton = cachedOutcome.text.contains("WhatsApp", ignoreCase = true) ||
          prompt.contains("whatsapp", ignoreCase = true) ||
          prompt.contains("contact", ignoreCase = true) ||
          prompt.contains("help", ignoreCase = true),
        status = com.example.data.ai.AiResponseStatus.COMPLETED,
        errorType = com.example.data.ai.AiErrorType.NONE,
        finishReason = cachedOutcome.finishReason,
        canRetry = false,
        retryPrompt = prompt
      )
      aiMessages.value = aiMessages.value + userMsg + cachedAssistantMsg
      return
    }

    val historyBeforePrompt = aiMessages.value
    val userMsg = com.example.data.ai.ChatMessage(
      sender = com.example.data.ai.ChatSender.USER,
      text = prompt
    )

    aiMessages.value = historyBeforePrompt + userMsg
    launchAiGeneration(prompt = prompt, historyBeforePrompt = historyBeforePrompt, cacheKey = cacheKey)
  }

  fun retryAiMessage(failedMessage: com.example.data.ai.ChatMessage) {
    if (isAiThinking.value || activeAiJob?.isActive == true) return
    ensureAiInitialized()

    val currentList = aiMessages.value
    val failedIdx = currentList.indexOfFirst { it.id == failedMessage.id }
    val promptToRetry = failedMessage.retryPrompt.ifBlank {
      val searchRange = if (failedIdx > 0) currentList.subList(0, failedIdx) else currentList
      searchRange.lastOrNull { it.sender == com.example.data.ai.ChatSender.USER }?.text.orEmpty()
    }.trim()

    if (promptToRetry.isBlank()) return

    val cacheKey = buildAiCacheKey(promptToRetry)
    aiResponseCache.remove(cacheKey)

    val historyWithoutFailed = if (failedIdx >= 0) {
      currentList.filterIndexed { index, _ -> index != failedIdx }
    } else {
      currentList
    }
    val historyBeforePrompt = if (
      historyWithoutFailed.lastOrNull()?.sender == com.example.data.ai.ChatSender.USER &&
      historyWithoutFailed.lastOrNull()?.text?.trim() == promptToRetry
    ) {
      historyWithoutFailed.dropLast(1)
    } else {
      historyWithoutFailed
    }

    aiMessages.value = historyWithoutFailed
    launchAiGeneration(prompt = promptToRetry, historyBeforePrompt = historyBeforePrompt, cacheKey = cacheKey)
  }

  private fun launchAiGeneration(
    prompt: String,
    historyBeforePrompt: List<com.example.data.ai.ChatMessage>,
    cacheKey: String
  ) {
    val requestId = ++aiRequestSeq
    val assistantMsgId = java.util.UUID.randomUUID().toString()
    val whatsappSupportNumber = appSettings.value.whatsappNumber.ifBlank { "03413399629" }

    val streamingPlaceholder = com.example.data.ai.ChatMessage(
      id = assistantMsgId,
      sender = com.example.data.ai.ChatSender.ASSISTANT,
      text = "",
      status = com.example.data.ai.AiResponseStatus.STREAMING,
      retryPrompt = prompt
    )
    aiMessages.update { it + streamingPlaceholder }
    isAiThinking.value = true

    activeAiJob = viewModelScope.launch {
      try {
        val currentProducts = allProducts.value
        val currentSettings = appSettings.value
        val userOrders = customerOrders.value.filter { it.userId == currentUser.value?.uid }
        val name = currentUser.value?.username

        val outcome = geminiAiService.streamResponse(
          userPrompt = prompt,
          chatHistory = historyBeforePrompt,
          allProducts = currentProducts,
          settings = currentSettings,
          recentOrders = userOrders,
          customerName = name,
          onPartialText = { partialText ->
            if (requestId == aiRequestSeq) {
              aiMessages.update { list ->
                list.map { msg ->
                  if (msg.id == assistantMsgId) {
                    msg.copy(
                      text = partialText,
                      status = com.example.data.ai.AiResponseStatus.STREAMING
                    )
                  } else msg
                }
              }
            }
          }
        )

        if (requestId != aiRequestSeq) return@launch

        if (outcome.isComplete) {
          aiResponseCache[cacheKey] = outcome
          val finalAssistantMsg = com.example.data.ai.ChatMessage(
            id = assistantMsgId,
            sender = com.example.data.ai.ChatSender.ASSISTANT,
            text = outcome.text,
            recommendedProducts = outcome.recommendedProducts,
            isError = false,
            showWhatsAppButton = outcome.text.contains("WhatsApp", ignoreCase = true) ||
              prompt.contains("whatsapp", ignoreCase = true) ||
              prompt.contains("contact", ignoreCase = true) ||
              prompt.contains("help", ignoreCase = true),
            status = com.example.data.ai.AiResponseStatus.COMPLETED,
            errorType = com.example.data.ai.AiErrorType.NONE,
            finishReason = outcome.finishReason,
            canRetry = false,
            retryPrompt = prompt
          )
          aiMessages.update { list ->
            list.map { if (it.id == assistantMsgId) finalAssistantMsg else it }
          }
        } else {
          // Never mark an incomplete or interrupted response as successfully completed.
          val hasPartial = outcome.text.isNotBlank()
          val incompleteStatus = if (hasPartial) {
            com.example.data.ai.AiResponseStatus.INCOMPLETE
          } else {
            com.example.data.ai.AiResponseStatus.ERROR
          }
          val displayBody = if (hasPartial) {
            outcome.text
          } else {
            outcome.userFriendlyErrorMessage.ifBlank {
              "Jawab receive karne mein masla aaya. Baraye meherbani Retry dabayein ya WhatsApp ($whatsappSupportNumber) par rabta karein."
            }
          }
          val noticeText = if (hasPartial) outcome.userFriendlyErrorMessage else ""

          val incompleteAssistantMsg = com.example.data.ai.ChatMessage(
            id = assistantMsgId,
            sender = com.example.data.ai.ChatSender.ASSISTANT,
            text = displayBody,
            recommendedProducts = outcome.recommendedProducts,
            isError = true,
            showWhatsAppButton = true,
            status = incompleteStatus,
            errorType = outcome.errorType,
            errorNotice = noticeText,
            finishReason = outcome.finishReason,
            canRetry = true,
            retryPrompt = prompt
          )
          aiMessages.update { list ->
            list.map { if (it.id == assistantMsgId) incompleteAssistantMsg else it }
          }
        }
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (requestId == aiRequestSeq) {
          aiMessages.update { list ->
            list.map { msg ->
              if (msg.id == assistantMsgId) {
                val hasPartial = msg.text.isNotBlank()
                msg.copy(
                  text = if (hasPartial) {
                    msg.text
                  } else {
                    "Internet ya server ki wajah se jawab mukammal nahi ho saka. Baraye meherbani Retry dabayein ya WhatsApp Care ($whatsappSupportNumber) se rabta karein."
                  },
                  isError = true,
                  showWhatsAppButton = true,
                  status = if (hasPartial) {
                    com.example.data.ai.AiResponseStatus.INCOMPLETE
                  } else {
                    com.example.data.ai.AiResponseStatus.ERROR
                  },
                  errorType = com.example.data.ai.AiErrorType.STREAM_INTERRUPTED,
                  errorNotice = if (hasPartial) {
                    "Jawab aate waqt connection disconnect ho gaya. Complete karne ke liye Retry dabayein."
                  } else {
                    ""
                  },
                  canRetry = true,
                  retryPrompt = prompt
                )
              } else msg
            }
          }
        }
      } finally {
        if (requestId == aiRequestSeq) {
          isAiThinking.value = false
        }
      }
    }
  }

  /**
   * Manually trigger sending/resending order confirmation and admin alert emails.
   */
  fun resendOrderEmails(order: CustomerOrder, onResult: ((com.example.data.supabase.OrderEmailResult) -> Unit)? = null) {
    viewModelScope.launch {
      val emailService = repository.supabaseEmailService
      if (emailService != null) {
        val result = emailService.sendOrderEmails(order)
        onResult?.invoke(result)
      } else {
        onResult?.invoke(com.example.data.supabase.OrderEmailResult(customerEmailError = "Email service not initialized"))
      }
    }
  }



  // --- 1. Language Support (English, Urdu, Roman Urdu) ---
  val appLanguage: StateFlow<com.example.util.AppLanguage> = com.example.util.LocalizationManager.currentLanguage

  fun setLanguage(language: com.example.util.AppLanguage) {
    com.example.util.LocalizationManager.setLanguage(getApplication(), language)
  }

  // --- 2. Theme & Accessibility (Dark, Light, System, High Contrast) ---
  val appThemeMode = MutableStateFlow(sharedPrefs.getString("app_theme_mode", "LIGHT") ?: "LIGHT")
  val isHighContrast = MutableStateFlow(sharedPrefs.getBoolean("high_contrast", false))

  fun setThemeMode(mode: String) {
    appThemeMode.value = mode
    sharedPrefs.edit().putString("app_theme_mode", mode).apply()
  }

  fun toggleHighContrast() {
    val newVal = !isHighContrast.value
    isHighContrast.value = newVal
    sharedPrefs.edit().putBoolean("high_contrast", newVal).apply()
  }

  // --- 3. Product Comparison (Up to 4 products) ---
  val compareProducts = MutableStateFlow<List<Product>>(emptyList())
  var isCompareModalOpen = MutableStateFlow(false)

  fun toggleCompareProduct(product: Product): Boolean {
    val current = compareProducts.value
    return if (current.any { it.id == product.id }) {
      compareProducts.value = current.filter { it.id != product.id }
      false
    } else {
      if (current.size >= 4) {
        compareProducts.value = current.drop(1) + product
      } else {
        compareProducts.value = current + product
      }
      true
    }
  }

  fun removeFromCompare(productId: Long) {
    compareProducts.value = compareProducts.value.filter { it.id != productId }
  }

  fun clearCompare() {
    compareProducts.value = emptyList()
  }

  // --- 4. Price-Drop & Back-In-Stock Alerts ---
  val userAlerts = MutableStateFlow<List<ProductAlert>>(emptyList())

  fun loadUserAlerts() {
    viewModelScope.launch {
      val uid = currentUser.value?.uid ?: "guest_user"
      repository.getAlertsForUser(uid).collect { alerts ->
        userAlerts.value = alerts
      }
    }
  }

  fun toggleAlert(product: Product, alertType: String, onResult: (Boolean) -> Unit) {
    viewModelScope.launch {
      val uid = currentUser.value?.uid ?: "guest_user"
      val added = repository.toggleProductAlert(
        productId = product.id,
        productName = product.name,
        userUid = uid,
        alertType = alertType,
        currentPrice = product.currentPrice
      )
      loadUserAlerts()
      onResult(added)
    }
  }

  fun removeAlert(alertId: Long) {
    viewModelScope.launch {
      repository.removeProductAlert(alertId)
      loadUserAlerts()
    }
  }

  // --- 5. Order Again / Reorder Past Order ---
  fun reorderPastOrder(order: CustomerOrder, onResult: (Int) -> Unit) {
    viewModelScope.launch {
      val count = repository.reorderPastOrder(order)
      onResult(count)
    }
  }

  // --- 6. PDF Invoices ---
  fun generateAndShareInvoice(context: android.content.Context, order: CustomerOrder) {
    com.example.util.PdfInvoiceGenerator.generateAndShareInvoice(context, order, appSettings.value)
  }

  // --- 8. Privacy Controls & Data Rights ---
  fun setMarketingNotifications(enabled: Boolean) {
    marketingNotifications.value = enabled
    sharedPrefs.edit().putBoolean("marketing_notifications", enabled).apply()
    syncCurrentDevicePushRegistration()
  }

  fun setOrderSmsAlerts(enabled: Boolean) {
    orderSmsAlerts.value = enabled
    sharedPrefs.edit().putBoolean("order_sms_alerts", enabled).apply()
  }

  fun clearBrowsingAndSearchHistory() {
    recentlyViewed.value = emptyList()
    clearRecentSearches()
  }

  fun exportUserData(): String {
    val user = currentUser.value
    val orders = customerOrders.value
    return buildString {
      appendLine("=== ARSHAD COLLECTION - CUSTOMER DATA EXPORT ===")
      appendLine("Generated: ${java.util.Date()}")
      appendLine("Customer Name: ${user?.username ?: "Guest"}")
      appendLine("Email: ${user?.email ?: "N/A"}")
      appendLine("Member Role: CUSTOMER")
      appendLine("\n--- ORDER HISTORY (${orders.size} Orders) ---")
      orders.forEach { o ->
        appendLine("• Order #${o.orderNumber} | Date: ${java.util.Date(o.createdAt)} | Total: Rs. ${o.total} | Status: ${o.orderStatus.displayName} | Source: ${o.orderSource}")
        o.items.forEach { item ->
          appendLine("    - ${item.productName} (Qty: ${item.quantity}, Price: Rs. ${item.unitPrice})")
        }
      }
    }
  }

  // --- 9. Spin & Win Feature ---
  val spinStatus = MutableStateFlow(SpinStatus())
  val isSpinPopupOpen = MutableStateFlow(false)
  val isSpinLoading = MutableStateFlow(false)
  val isSpinAnimating = MutableStateFlow(false)
  val pendingSpinAnimationResult = MutableStateFlow<SpinWheelResult?>(null)
  val spinResult = MutableStateFlow<SpinWheelResult?>(null)
  val spinErrorMessage = MutableStateFlow<String?>(null)
  val isSpinMuted = MutableStateFlow(sharedPrefs.getBoolean("spin_muted", false))
  val spinCountdownText = MutableStateFlow("")

  fun refreshSpinStatus() {
    viewModelScope.launch {
      repository.fetchSpinStatus().onSuccess { status ->
        spinStatus.value = status
        updateSpinCountdownTick()
      }
    }
  }

  fun openSpinPopup() {
    spinErrorMessage.value = null
    spinResult.value = null
    pendingSpinAnimationResult.value = null
    isSpinAnimating.value = false
    isSpinPopupOpen.value = true
    refreshSpinStatus()
  }

  fun closeSpinPopup() {
    isSpinPopupOpen.value = false
    isSpinLoading.value = false
    isSpinAnimating.value = false
    pendingSpinAnimationResult.value = null
    spinResult.value = null
    spinErrorMessage.value = null
  }

  fun openLoginFromSpin() {
    isSpinPopupOpen.value = false
    isSpinLoading.value = false
    isSpinAnimating.value = false
    pendingSpinAnimationResult.value = null
    spinResult.value = null
    spinErrorMessage.value = null
    currentScreen.value = "login"
  }

  fun toggleSpinMute() {
    val next = !isSpinMuted.value
    isSpinMuted.value = next
    sharedPrefs.edit().putBoolean("spin_muted", next).apply()
  }

  fun requestSpinWheel() {
    if (!isUserLoggedIn.value) {
      spinErrorMessage.value = SpinErrorMapper.mapSpinError("LOGIN_REQUIRED")
      return
    }
    if (isSpinLoading.value || isSpinAnimating.value) return

    viewModelScope.launch {
      isSpinLoading.value = true
      spinErrorMessage.value = null
      spinResult.value = null

      val res = repository.spinWheel()
      isSpinLoading.value = false

      res.onSuccess { result ->
        spinStatus.value = spinStatus.value.copy(
          canSpin = false,
          nextSpinAt = result.nextSpinAt ?: spinStatus.value.nextSpinAt
        )
        updateSpinCountdownTick()
        isSpinAnimating.value = true
        pendingSpinAnimationResult.value = result
      }.onFailure { err ->
        spinErrorMessage.value = err.message ?: SpinErrorMapper.mapSpinError(null)
        refreshSpinStatus()
      }
    }
  }

  fun onSpinAnimationFinished(result: SpinWheelResult) {
    pendingSpinAnimationResult.value = null
    isSpinAnimating.value = false
    spinResult.value = result
    updateSpinCountdownTick()
  }

  private fun updateSpinCountdownTick() {
    val status = spinStatus.value
    val targetMs = SpinWheelGeometry.parseIsoTimestampMillis(status.nextSpinAt)
    if (targetMs == null) {
      spinCountdownText.value = ""
      return
    }
    val remaining = targetMs - System.currentTimeMillis()
    if (remaining <= 0L) {
      spinCountdownText.value = ""
      if (!status.canSpin && !isSpinAnimating.value && status.enabled) {
        spinStatus.value = status.copy(canSpin = true)
      }
    } else {
      spinCountdownText.value = SpinWheelGeometry.formatCountdownHhMmSs(remaining)
    }
  }
}


