package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ArshadDatabase
import com.example.data.model.*
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.RealtimeConnectionState
import com.example.data.supabase.SupabaseSyncStatus
import com.example.util.PushNotificationManager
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
  val isSupabaseConfigured = MutableStateFlow(repository.supabaseConfig?.isConfigured() == true)

  // Navigation / UI State
  val currentScreen = MutableStateFlow("splash") // splash, onboarding, login, register, forgot_password, main, product_detail, checkout, order_confirmation, order_detail, admin_portal
  val selectedTab = MutableStateFlow(0) // 0: Home, 1: Categories, 2: Search, 3: Cart, 4: Account

  // Auth & Session Persistence State
  private val sharedPrefs = application.getSharedPreferences("arshad_auth_prefs", android.content.Context.MODE_PRIVATE)
  val isOnboardingCompleted = MutableStateFlow(sharedPrefs.getBoolean("onboarding_completed", false))
  val marketingNotifications = MutableStateFlow(sharedPrefs.getBoolean("marketing_notifications", true))
  val orderSmsAlerts = MutableStateFlow(sharedPrefs.getBoolean("order_sms_alerts", true))
  val currentUser = MutableStateFlow<User?>(null)
  val isUserLoggedIn = MutableStateFlow(false)
  val authLoading = MutableStateFlow(false)
  val authError = MutableStateFlow<String?>(null)
  val authSuccessMessage = MutableStateFlow<String?>(null)

  init {
    // Ensure admin account is seeded and restore persistent session if available
    viewModelScope.launch {
      repository.ensureAdminAccountSeeded()
      val savedUid = sharedPrefs.getString("active_user_uid", null)
      val sessionExpiresAt = sharedPrefs.getLong("session_expires_at", 0L)

      if (!savedUid.isNullOrBlank()) {
        if (sessionExpiresAt > 0L && System.currentTimeMillis() > sessionExpiresAt) {
          // Session expired: cleanly clear stale tokens
          sharedPrefs.edit()
            .remove("active_user_uid")
            .remove("session_token")
            .remove("session_expires_at")
            .apply()
          currentUser.value = null
          isUserLoggedIn.value = false
        } else {
          val user = repository.getUserByUid(savedUid)
          if (user != null) {
            currentUser.value = user
            isUserLoggedIn.value = true
            // Slide session window (extend for 30 more days of continuous authenticated access)
            sharedPrefs.edit()
              .putLong("session_expires_at", System.currentTimeMillis() + 30L * 24 * 3600 * 1000L)
              .apply()

            // Pre-fill checkout form with customer info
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
          }
        }
      }
      // Trigger initial Supabase sync if configured
      if (repository.supabaseConfig?.isConfigured() == true) {
        repository.syncAllFromSupabase()
      }
    }
  }

  fun refreshFromSupabase(force: Boolean = false) {
    viewModelScope.launch {
      repository.syncAllFromSupabase(force)
    }
  }

  fun updateSupabaseConfig(url: String, anonKey: String, bucket: String = "products") {
    repository.supabaseConfig?.saveCredentials(url, anonKey, bucket)
    isSupabaseConfigured.value = repository.supabaseConfig?.isConfigured() == true
    viewModelScope.launch {
      repository.syncAllFromSupabase(force = true)
    }
  }

  // Catalog State
  val allProducts = repository.allActiveProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val allProductsAdmin = repository.allProductsAdmin.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val categories = repository.allCategories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val categoriesAdmin = repository.allCategoriesAdmin.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val banners = repository.activeBanners.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val featuredProducts = repository.featuredProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val bestSellers = repository.bestSellers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val newArrivals = repository.newArrivals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val flashSaleProducts = repository.flashSaleProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val lowStockProducts = repository.lowStockProducts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val appSettings = repository.appSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

  // Search & Filter State
  val searchQuery = MutableStateFlow("")
  val searchFilter = MutableStateFlow(FilterState())
  val sortOption = MutableStateFlow(SortOption.RELEVANCE)
  val recentSearches = MutableStateFlow(listOf("Shalwar Kameez", "Bedsheets", "Abaya", "Multani Pottery", "Smart Watch"))
  val popularSearches = listOf("Men's Kurta", "Embroidered Suit", "King Bed Sheet", "Curtains", "Crockery Set", "Gadgets")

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

  // Checkout State
  val checkoutForm = MutableStateFlow(CheckoutForm())
  val isPlacingOrder = MutableStateFlow(false)
  val orderPlacementError = MutableStateFlow<String?>(null)
  val lastPlacedOrder = MutableStateFlow<CustomerOrder?>(null)

  val cartSummary: StateFlow<CartSummary> = combine(
    cartItems,
    couponDiscount,
    appSettings,
    checkoutForm
  ) { items, discount, settings, form ->
    val subtotal = items.sumOf { it.itemTotal }
    val freeThreshold = settings.freeDeliveryThreshold
    val fee = if (subtotal >= freeThreshold || subtotal == 0.0) 0.0 else settings.defaultDeliveryFee
    val giftWrap = if (form.isGift && form.luxuryGiftWrap) 150.0 else 0.0
    val grandTotal = maxOf(0.0, subtotal - discount + fee + giftWrap)
    val needed = maxOf(0.0, freeThreshold - subtotal)
    val progress = (subtotal / freeThreshold).toFloat().coerceIn(0f, 1f)

    CartSummary(
      subtotal = subtotal,
      discount = discount,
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

  // Courier Partners State
  val allCouriers = repository.allCouriers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Admin State (Derived securely from the authenticated user's role)
  val isAdminLoggedIn: StateFlow<Boolean> = currentUser.map { user ->
    user?.role?.equals("admin", ignoreCase = true) == true
  }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
  val adminSelectedTab = MutableStateFlow(0) // 0: Dashboard, 1: Products, 2: Categories, 3: Orders, 4: Returns, 5: Deletions, 6: Inventory, 7: Coupons, 8: Settings

  // Return & Exchange Requests
  val allReturnRequests = repository.allReturnExchangeRequests.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val userReturnRequests: StateFlow<List<ReturnExchangeRequest>> = combine(allReturnRequests, currentUser) { allReqs, user ->
    if (user != null && user.email.isNotBlank()) {
      allReqs.filter { it.customerEmail.equals(user.email, ignoreCase = true) }
    } else {
      emptyList()
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Account Deletion Requests
  val allDeletionRequests = repository.allAccountDeletionRequests.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val userDeletionRequest: StateFlow<AccountDeletionRequest?> = combine(allDeletionRequests, currentUser) { allReqs, user ->
    if (user != null && user.email.isNotBlank()) {
      allReqs.firstOrNull { it.userEmail.equals(user.email, ignoreCase = true) || it.userId == user.uid }
    } else {
      null
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  // Recently Viewed Products
  val recentlyViewed = MutableStateFlow<List<Product>>(emptyList())

  // Notifications
  val notifications = repository.allNotifications.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // Flash Sale Timer
  val flashSaleSecondsLeft = MutableStateFlow(14 * 3600 + 45 * 60 + 22) // 14h 45m 22s

  init {
    // Initialize Notification Channels and FCM topic subscription
    PushNotificationManager.initNotificationChannel(application)
    PushNotificationManager.updateFcmSubscription(application, marketingNotifications.value)

    // Flash sale countdown loop
    viewModelScope.launch {
      while (true) {
        delay(1000)
        flashSaleSecondsLeft.value = maxOf(0, flashSaleSecondsLeft.value - 1)
      }
    }
  }

  fun selectProduct(product: Product) {
    selectedProduct.value = product
    selectedSize.value = product.sizes.firstOrNull() ?: ""
    selectedColor.value = product.colors.firstOrNull() ?: ""
    selectedQuantity.value = 1

    // Record in recently viewed
    val currentRecent = recentlyViewed.value.filter { it.id != product.id }
    recentlyViewed.value = listOf(product) + currentRecent.take(9)

    viewModelScope.launch {
      repository.getReviewsForProduct(product.id).collect { reviews ->
        productReviews.value = reviews
      }
    }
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
    }
  }

  fun applyCoupon(code: String) {
    viewModelScope.launch {
      couponErrorMessage.value = null
      val subtotal = cartSummary.value.subtotal
      val (valid, discount) = repository.validateCoupon(code, subtotal)
      if (valid) {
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

      isPlacingOrder.value = true
      orderPlacementError.value = null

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
        userId = currentUser.value?.uid ?: "guest_user"
      )

      isPlacingOrder.value = false

      result.onSuccess { order ->
        lastPlacedOrder.value = order
        currentScreen.value = "order_confirmation"
        appliedCouponCode.value = ""
        couponDiscount.value = 0.0
      }.onFailure { error ->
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

  fun performSearch(query: String) {
    searchQuery.value = query
    if (query.isNotBlank() && !recentSearches.value.contains(query)) {
      recentSearches.value = (listOf(query) + recentSearches.value).take(8)
    }
  }

  fun clearSearch() {
    searchQuery.value = ""
  }

  fun updateFilter(filter: FilterState) {
    searchFilter.value = filter
  }

  fun resetFilter() {
    searchFilter.value = FilterState()
  }

  // Admin Actions (Authorized against currentUser)
  fun adminUpdateOrderStatus(orderId: Long, newStatus: OrderStatus) {
    viewModelScope.launch {
      repository.updateOrderStatus(orderId, newStatus, currentUser.value)
    }
  }

  fun adminSaveProduct(product: Product) {
    viewModelScope.launch {
      if (product.id == 0L) {
        val result = repository.saveProduct(product, currentUser.value)
        result.onSuccess { newId ->
          if (product.isActive) {
            val published = product.copy(id = newId)
            broadcastNewProductArrival(published)
          }
        }
      } else {
        val previous = repository.getProductById(product.id)
        val result = repository.updateProduct(product, currentUser.value)
        result.onSuccess {
          if (product.isActive) {
            if (previous == null || !previous.isActive) {
              broadcastNewProductArrival(product)
            } else {
              // Product details / stock / price updated
              val details = when {
                product.salePrice != null && product.salePrice < product.price -> "Special Sale Price: Rs. ${product.salePrice.toLong()}"
                product.stock > (previous.stock) -> "Stock replenished: ${product.stock} units available"
                else -> "New styles & details updated"
              }
              broadcastProductUpdate(product, details)
            }
          }
        }
      }
    }
  }

  fun broadcastNewProductArrival(product: Product) {
    viewModelScope.launch {
      val priceText = if (product.price > 0) "Rs. ${product.price.toLong()}" else ""
      val title = "✨ New Arrival: ${product.name}"
      val message = "Now available at Arshad Collection! $priceText - Discover timeless luxury craftsmanship."
      val imageUrl = product.images.firstOrNull() ?: ""
      val actionLink = "https://www.arshadcollection.store/products/${product.slug.ifBlank { product.id }}"

      // Persist in Room so it appears in in-app alerts center for all users
      repository.insertNotification(
        title = title,
        message = message,
        type = "NEW_PRODUCT",
        imageUrl = imageUrl,
        actionLink = actionLink,
        deliveryStatus = "DELIVERED"
      )

      // Trigger real push notification
      if (marketingNotifications.value) {
        PushNotificationManager.showNewProductNotification(
          context = getApplication(),
          product = product,
          force = false
        )
      }
    }
  }

  fun broadcastProductUpdate(product: Product, updateDetails: String) {
    viewModelScope.launch {
      val title = "🔄 Updated: ${product.name}"
      val message = "$updateDetails. Tap to explore the latest collection at Arshad Collection."
      val imageUrl = product.images.firstOrNull() ?: ""
      val actionLink = "https://www.arshadcollection.store/products/${product.slug.ifBlank { product.id }}"

      repository.insertNotification(
        title = title,
        message = message,
        type = "PRODUCT_UPDATE",
        imageUrl = imageUrl,
        actionLink = actionLink,
        deliveryStatus = "DELIVERED"
      )

      if (marketingNotifications.value) {
        PushNotificationManager.showProductUpdateNotification(
          context = getApplication(),
          product = product,
          updateDetails = updateDetails
        )
      }
    }
  }

  fun broadcastAdminAnnouncement(
    title: String,
    message: String,
    actionLink: String = "",
    type: String = "ANNOUNCEMENT",
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      if (title.isBlank() || message.isBlank()) {
        onError("Please provide both a title and message")
        return@launch
      }
      try {
        val inserted = repository.insertNotification(
          title = title.trim(),
          message = message.trim(),
          type = type,
          imageUrl = "",
          actionLink = actionLink.trim(),
          deliveryStatus = "SENT"
        )
        if (!inserted) {
          onError("Duplicate notification detected. Please wait a minute before resending.")
          return@launch
        }
        PushNotificationManager.showAnnouncementNotification(
          context = getApplication(),
          title = title.trim(),
          message = message.trim()
        )
        onSuccess()
      } catch (e: Exception) {
        onError(e.message ?: "Failed to broadcast notification")
      }
    }
  }

  fun adminDeleteNotification(id: Long, onSuccess: () -> Unit = {}) {
    viewModelScope.launch {
      val res = repository.deleteNotification(id, currentUser.value)
      res.onSuccess { onSuccess() }
    }
  }

  fun openProductById(productId: Long, supabaseId: String = "") {
    viewModelScope.launch {
      val product = (if (productId > 0) repository.getProductById(productId) else null)
        ?: if (supabaseId.isNotBlank()) repository.getProductBySupabaseId(supabaseId) else null
      if (product != null) {
        selectProduct(product)
      } else {
        currentScreen.value = "home"
      }
    }
  }

  fun adminDeleteProduct(id: Long) {
    viewModelScope.launch {
      repository.deleteProduct(id, currentUser.value)
    }
  }

  fun adminUpdateStock(id: Long, newStock: Int) {
    viewModelScope.launch {
      repository.updateStock(id, newStock, currentUser.value)
    }
  }

  fun adminSaveCategory(category: Category) {
    viewModelScope.launch {
      repository.saveCategory(category, currentUser.value)
    }
  }

  fun adminDeleteCategory(id: String) {
    viewModelScope.launch {
      repository.deleteCategory(id, currentUser.value)
    }
  }

  fun adminSaveCoupon(coupon: Coupon) {
    viewModelScope.launch {
      repository.saveCoupon(coupon, currentUser.value)
    }
  }

  fun adminDeleteCoupon(code: String) {
    viewModelScope.launch {
      repository.deleteCoupon(code, currentUser.value)
    }
  }

  fun adminUpdateSettings(settings: AppSettings) {
    viewModelScope.launch {
      repository.updateSettings(settings, currentUser.value)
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
        details = details
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to submit request") }
    }
  }

  fun adminUpdateReturnStatus(
    requestId: Long,
    status: String,
    adminNotes: String,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.updateReturnRequestStatus(requestId, status, adminNotes, currentUser.value)
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to update return status") }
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

  fun adminUpdateDeletionStatus(
    requestId: Long,
    status: String,
    adminNotes: String,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.updateAccountDeletionStatus(requestId, status, adminNotes, currentUser.value)
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to update request") }
    }
  }

  fun adminProcessAccountDeletion(
    request: AccountDeletionRequest,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.processAccountDeletion(
        requestId = request.id,
        targetUserId = request.userId,
        targetEmail = request.userEmail,
        actingUser = currentUser.value
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to process deletion") }
    }
  }

  // --- Order Tracking & COD Management ---
  fun adminUpdateOrderTrackingAndStatus(
    orderId: Long,
    status: OrderStatus,
    trackingNumber: String,
    courier: String,
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.updateOrderTrackingAndStatus(
        orderId = orderId,
        status = status,
        trackingNumber = trackingNumber,
        courier = courier,
        actingUser = currentUser.value
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to update order tracking") }
    }
  }

  fun adminSaveCourier(courier: CourierCompany) {
    viewModelScope.launch {
      repository.saveCourier(courier, currentUser.value)
    }
  }

  fun adminDeleteCourier(id: Long) {
    viewModelScope.launch {
      repository.deleteCourier(id, currentUser.value)
    }
  }

  fun adminUpdateOrderShipmentDetails(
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
    onSuccess: () -> Unit = {},
    onError: (String) -> Unit = {}
  ) {
    viewModelScope.launch {
      val res = repository.updateOrderShipmentDetails(
        orderId = orderId,
        status = status,
        trackingNumber = trackingNumber,
        courier = courier,
        currentLocation = currentLocation,
        nextDestination = nextDestination,
        locationDetails = locationDetails,
        shipmentNotes = shipmentNotes,
        estimatedDeliveryDate = estimatedDeliveryDate,
        shipmentHistory = shipmentHistory,
        actingUser = currentUser.value
      )
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to update shipment details") }
    }
  }

  fun adminDeleteOrder(order: CustomerOrder, onComplete: (Boolean) -> Unit = {}) {
    viewModelScope.launch {
      val res = repository.deleteOrder(order.id, order.orderNumber, currentUser.value)
      onComplete(res.isSuccess)
    }
  }

  fun adminCleanTestOrders(testOrders: List<CustomerOrder>, onComplete: (Int) -> Unit = {}) {
    viewModelScope.launch {
      val res = repository.deleteTestOrders(testOrders, currentUser.value)
      onComplete(res.getOrDefault(0))
    }
  }

  fun adminUpdateFullOrder(updatedOrder: CustomerOrder, logNote: String, onComplete: (Boolean) -> Unit = {}) {
    viewModelScope.launch {
      val res = repository.updateFullOrder(updatedOrder, logNote, currentUser.value)
      onComplete(res.isSuccess)
    }
  }

  fun trackOrderByIdAndPhone(
    orderIdQuery: String,
    phoneQuery: String,
    onResult: (CustomerOrder?) -> Unit
  ) {
    viewModelScope.launch {
      val found = repository.findOrderByNumberAndPhone(orderIdQuery, phoneQuery)
      if (found != null) {
        selectedOrder.value = found
      }
      onResult(found)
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

  fun adminResetUserPassword(
    targetEmail: String,
    newPass: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
  ) {
    viewModelScope.launch {
      val res = repository.adminSetPassword(targetEmail, newPass, currentUser.value)
      res.onSuccess { onSuccess() }
        .onFailure { onError(it.message ?: "Failed to reset password.") }
    }
  }

  // --- Admin Image Upload Management ---
  val isUploadingImage = MutableStateFlow(false)
  val uploadMessage = MutableStateFlow<String?>(null)
  val uploadError = MutableStateFlow<String?>(null)

  fun uploadImage(
    uri: android.net.Uri,
    context: android.content.Context,
    folder: String,
    onSuccess: (String) -> Unit
  ) {
    viewModelScope.launch {
      isUploadingImage.value = true
      uploadMessage.value = "Uploading image..."
      uploadError.value = null
      val result = repository.uploadImageFromUri(uri, context, folder, currentUser.value)
      isUploadingImage.value = false
      if (result.isSuccess) {
        val url = result.getOrThrow()
        uploadMessage.value = "Image uploaded successfully!"
        onSuccess(url)
      } else {
        uploadError.value = result.exceptionOrNull()?.message ?: "Upload failed"
      }
    }
  }

  fun clearUploadStatus() {
    uploadMessage.value = null
    uploadError.value = null
    isUploadingImage.value = false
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
        val sessionToken = java.util.UUID.randomUUID().toString()
        sharedPrefs.edit()
          .putString("active_user_uid", user.uid)
          .putString("session_token", sessionToken)
          .putLong("session_expires_at", System.currentTimeMillis() + 30L * 24 * 3600 * 1000L)
          .putBoolean("onboarding_completed", true)
          .apply()

        isOnboardingCompleted.value = true
        currentUser.value = user
        isUserLoggedIn.value = true
        repository.mergeGuestCartOnLogin(user)

        checkoutForm.value = checkoutForm.value.copy(
          fullName = user.username,
          email = user.email
        )

        authSuccessMessage.value = "Account created successfully. Welcome to Arshad Collection!"
        currentScreen.value = "main"
        selectedTab.value = 0
        onSuccess()
      }.onFailure { error ->
        authError.value = error.message ?: "Failed to register account."
      }
    }
  }

  fun login(
    email: String,
    username: String,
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
        val sessionToken = java.util.UUID.randomUUID().toString()
        sharedPrefs.edit()
          .putString("active_user_uid", user.uid)
          .putString("session_token", sessionToken)
          .putLong("session_expires_at", System.currentTimeMillis() + 30L * 24 * 3600 * 1000L)
          .putBoolean("onboarding_completed", true)
          .apply()

        isOnboardingCompleted.value = true
        currentUser.value = user
        isUserLoggedIn.value = true
        repository.mergeGuestCartOnLogin(user)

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
        onSuccess()
      }.onFailure {
        // Enforce safe credential error without revealing internal state
        authError.value = "Email, username or password is incorrect."
      }
    }
  }

  fun logout() {
    sharedPrefs.edit()
      .remove("active_user_uid")
      .remove("session_token")
      .remove("session_expires_at")
      .apply()

    currentUser.value = null
    isUserLoggedIn.value = false
    authError.value = null
    authSuccessMessage.value = null
    currentScreen.value = "login"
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

  // --- AI Assistant State & Actions ---
  private val geminiAiService = com.example.data.ai.GeminiAiService()
  val isAiAssistantOpen = MutableStateFlow(false)
  val isAiThinking = MutableStateFlow(false)

  private val initialAiWelcomeMessage = com.example.data.ai.ChatMessage(
    sender = com.example.data.ai.ChatSender.ASSISTANT,
    text = "Assalam-o-Alaikum! 🌟 Welcome to **Arshad Collection**.\n\nI am your AI Personal Stylist & Shopping Assistant. Ask me anything about:\n• Product recommendations & festive styles\n• Sizing, prices & in-stock availability\n• Delivery times (2-4 business days) & 7-day returns\n• Order tracking & customer support\n\nHow can I help you today?"
  )

  val aiMessages = MutableStateFlow<List<com.example.data.ai.ChatMessage>>(listOf(initialAiWelcomeMessage))

  val aiSuggestedPrompts = listOf(
    "👗 Recommend festive wear under Rs. 4,000",
    "🚚 What are delivery charges & shipping times?",
    "🔄 How does the 7-day return policy work?",
    "👔 Best men's kurta for Eid & events",
    "📦 How can I track my order status?",
    "💬 Contact Arshad Collection on WhatsApp"
  )

  fun openAiAssistant() {
    isAiAssistantOpen.value = true
  }

  fun closeAiAssistant() {
    isAiAssistantOpen.value = false
  }

  fun clearAiChat() {
    aiMessages.value = listOf(initialAiWelcomeMessage)
  }

  fun sendAiUserMessage(userPrompt: String) {
    val prompt = userPrompt.trim()
    if (prompt.isBlank() || isAiThinking.value) return

    val userMsg = com.example.data.ai.ChatMessage(
      sender = com.example.data.ai.ChatSender.USER,
      text = prompt
    )

    aiMessages.value = aiMessages.value + userMsg
    isAiThinking.value = true

    viewModelScope.launch {
      try {
        val currentProducts = allProducts.value
        val currentSettings = appSettings.value
        val userOrders = customerOrders.value.filter { it.userId == currentUser.value?.uid }
        val name = currentUser.value?.username

        val (responseText, recommendedProducts) = geminiAiService.generateResponse(
          userPrompt = prompt,
          chatHistory = aiMessages.value,
          allProducts = currentProducts,
          settings = currentSettings,
          recentOrders = userOrders,
          customerName = name
        )

        val assistantMsg = com.example.data.ai.ChatMessage(
          sender = com.example.data.ai.ChatSender.ASSISTANT,
          text = responseText,
          recommendedProducts = recommendedProducts,
          showWhatsAppButton = responseText.contains("WhatsApp", ignoreCase = true) ||
            prompt.contains("whatsapp", ignoreCase = true) ||
            prompt.contains("contact", ignoreCase = true) ||
            prompt.contains("help", ignoreCase = true)
        )

        aiMessages.value = aiMessages.value + assistantMsg
      } catch (e: Exception) {
        val errorMsg = com.example.data.ai.ChatMessage(
          sender = com.example.data.ai.ChatSender.ASSISTANT,
          text = "I'm having a little trouble fetching the latest update right now. You can chat directly with our WhatsApp care team at 03413399629 for immediate assistance.",
          isError = true,
          showWhatsAppButton = true
        )
        aiMessages.value = aiMessages.value + errorMsg
      } finally {
        isAiThinking.value = false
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

  /**
   * Sends a test verification email through the Supabase Edge Function.
   */
  fun testSupabaseEmail(recipient: String = com.example.data.supabase.SupabaseEmailService.ADMIN_EMAIL, onResult: ((Boolean, String) -> Unit)? = null) {
    viewModelScope.launch {
      val emailService = repository.supabaseEmailService
      if (emailService != null) {
        val res = emailService.sendTestEmail(recipient)
        res.onSuccess { id ->
          onResult?.invoke(true, "Test email dispatched successfully! ID: $id")
        }.onFailure { err ->
          onResult?.invoke(false, err.message ?: "Failed to dispatch test email")
        }
      } else {
        onResult?.invoke(false, "Supabase email service is not configured")
      }
    }
  }

  // --- 1. Language Support (English, Urdu, Roman Urdu) ---
  val appLanguage: StateFlow<com.example.util.AppLanguage> = com.example.util.LocalizationManager.currentLanguage

  fun setLanguage(language: com.example.util.AppLanguage) {
    com.example.util.LocalizationManager.setLanguage(getApplication(), language)
  }

  // --- 2. Theme & Accessibility (Dark, Light, System, High Contrast) ---
  val appThemeMode = MutableStateFlow(sharedPrefs.getString("app_theme_mode", "DARK") ?: "DARK")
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
    PushNotificationManager.updateFcmSubscription(getApplication(), enabled)
  }

  fun setOrderSmsAlerts(enabled: Boolean) {
    orderSmsAlerts.value = enabled
    sharedPrefs.edit().putBoolean("order_sms_alerts", enabled).apply()
  }

  fun clearBrowsingAndSearchHistory() {
    recentlyViewed.value = emptyList()
    recentSearches.value = emptyList()
  }

  fun exportUserData(): String {
    val user = currentUser.value
    val orders = customerOrders.value
    return buildString {
      appendLine("=== ARSHAD COLLECTION - CUSTOMER DATA EXPORT ===")
      appendLine("Generated: ${java.util.Date()}")
      appendLine("Customer Name: ${user?.username ?: "Guest"}")
      appendLine("Email: ${user?.email ?: "N/A"}")
      appendLine("Member Role: ${user?.role ?: "CUSTOMER"}")
      appendLine("\n--- ORDER HISTORY (${orders.size} Orders) ---")
      orders.forEach { o ->
        appendLine("• Order #${o.orderNumber} | Date: ${java.util.Date(o.createdAt)} | Total: Rs. ${o.total} | Status: ${o.orderStatus.displayName} | Source: ${o.orderSource}")
        o.items.forEach { item ->
          appendLine("    - ${item.productName} (Qty: ${item.quantity}, Price: Rs. ${item.unitPrice})")
        }
      }
    }
  }
}


