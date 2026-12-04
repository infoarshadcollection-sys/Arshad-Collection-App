package com.example.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
  @Query("SELECT * FROM products WHERE isActive = 1 ORDER BY id DESC")
  fun getAllActiveProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products ORDER BY id DESC")
  fun getAllProductsAdmin(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products ORDER BY id DESC")
  suspend fun getAllProductsAdminSyncCompat(): List<ProductEntity>

  @Query("SELECT * FROM products WHERE id = :id")
  suspend fun getProductById(id: Long): ProductEntity?

  @Query("SELECT * FROM products WHERE id = :id")
  fun getProductByIdFlow(id: Long): Flow<ProductEntity?>

  @Query("SELECT * FROM products WHERE categoryId = :categoryId AND isActive = 1")
  fun getProductsByCategory(categoryId: String): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE isFeatured = 1 AND isActive = 1")
  fun getFeaturedProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE isBestSeller = 1 AND isActive = 1")
  fun getBestSellers(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE isNewArrival = 1 AND isActive = 1")
  fun getNewArrivals(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE salePrice IS NOT NULL AND salePrice < price AND isActive = 1")
  fun getFlashSaleProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE stock <= lowStockThreshold AND isActive = 1")
  fun getLowStockProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE (name LIKE '%' || :query || '%' OR description LIKE '%' || :query || '%' OR brand LIKE '%' || :query || '%' OR sku LIKE '%' || :query || '%') AND isActive = 1")
  fun searchProducts(query: String): Flow<List<ProductEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertProduct(product: ProductEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(products: List<ProductEntity>)

  @Update
  suspend fun updateProduct(product: ProductEntity)

  @Query("UPDATE products SET stock = :newStock WHERE id = :id")
  suspend fun updateStock(id: Long, newStock: Int)

  @Query("UPDATE products SET rating = :rating, reviewCount = :reviewCount WHERE id = :id")
  suspend fun updateRatingAndReviewCount(id: Long, rating: Float, reviewCount: Int)

  @Delete
  suspend fun deleteProduct(product: ProductEntity)

  @Query("DELETE FROM products WHERE id = :id")
  suspend fun deleteProductById(id: Long)

  @Query("SELECT * FROM products WHERE supabaseId = :supabaseId LIMIT 1")
  suspend fun getProductBySupabaseId(supabaseId: String): ProductEntity?

  @Query("DELETE FROM products WHERE supabaseId = :supabaseId")
  suspend fun deleteProductBySupabaseId(supabaseId: String)

  @Query("DELETE FROM products WHERE slug = 'active-noise-cancelling-wireless-pro-earbuds' OR slug = 'arshad-luxury-edition-amoled-smart-watch' OR categoryId = 'gadgets' OR categoryId = 'sports' OR name LIKE '%Earbuds%' OR name LIKE '%Smart Watch%'")
  suspend fun purgeFakeAndUnrelatedProducts(): Int

  @Query("DELETE FROM products")
  suspend fun clearAllProducts()

  @Transaction
  suspend fun reconcileRemoteProducts(remoteEntities: List<ProductEntity>) {
    val remoteIds = remoteEntities.map { it.id }.toSet()
    val remoteSupaIds = remoteEntities.map { it.supabaseId }.filter { it.isNotBlank() }.toSet()
    val existing = getAllProductsAdminSyncCompat()
    existing.forEach { local ->
      val matchesId = local.id in remoteIds
      val matchesSupa = local.supabaseId.isNotBlank() && local.supabaseId in remoteSupaIds
      if (!matchesId || (!matchesSupa && local.supabaseId.isNotBlank())) {
        deleteProductById(local.id)
      }
    }
    if (remoteEntities.isNotEmpty()) {
      insertAll(remoteEntities)
    }
  }
}

@Dao
interface CategoryDao {
  @Query("SELECT * FROM categories WHERE isActive = 1 ORDER BY sortOrder ASC")
  fun getAllActiveCategories(): Flow<List<CategoryEntity>>

  @Query("SELECT * FROM categories ORDER BY sortOrder ASC")
  fun getAllCategoriesAdmin(): Flow<List<CategoryEntity>>

  @Query("SELECT * FROM categories WHERE id = :id")
  suspend fun getCategoryById(id: String): CategoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCategory(category: CategoryEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(categories: List<CategoryEntity>)

  @Update
  suspend fun updateCategory(category: CategoryEntity)

  @Query("DELETE FROM categories WHERE id = :id")
  suspend fun deleteCategoryById(id: String)

  @Query("DELETE FROM categories WHERE id IN ('gadgets', 'sports')")
  suspend fun purgeUnwantedCategories(): Int

  @Query("SELECT * FROM categories ORDER BY sortOrder ASC")
  suspend fun getAllCategoriesSync(): List<CategoryEntity>

  @Query("DELETE FROM categories")
  suspend fun clearAllCategories()

  @Transaction
  suspend fun reconcileRemoteCategories(remoteEntities: List<CategoryEntity>) {
    val remoteIds = remoteEntities.map { it.id }.toSet()
    val existing = getAllCategoriesSync()
    existing.forEach { local ->
      if (local.id !in remoteIds) {
        deleteCategoryById(local.id)
      }
    }
    if (remoteEntities.isNotEmpty()) {
      insertAll(remoteEntities)
    }
  }
}

@Dao
interface CartDao {
  @Query("SELECT * FROM cart_items ORDER BY addedAt DESC")
  fun getCartItems(): Flow<List<CartItemEntity>>

  @Query("SELECT * FROM cart_items ORDER BY addedAt DESC")
  suspend fun getCartItemsSync(): List<CartItemEntity>

  @Query("SELECT * FROM cart_items WHERE id = :id LIMIT 1")
  suspend fun getCartItemById(id: Long): CartItemEntity?

  @Query("SELECT * FROM cart_items WHERE productId = :productId AND selectedSize = :size AND selectedColor = :color LIMIT 1")
  suspend fun findCartItem(productId: Long, size: String, color: String): CartItemEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCartItem(item: CartItemEntity)

  @Update
  suspend fun updateCartItem(item: CartItemEntity)

  @Query("UPDATE cart_items SET quantity = :quantity WHERE id = :id")
  suspend fun updateQuantity(id: Long, quantity: Int)

  @Query("DELETE FROM cart_items WHERE id = :id")
  suspend fun deleteCartItem(id: Long)

  @Query("DELETE FROM cart_items")
  suspend fun clearCart()
}

@Dao
interface WishlistDao {
  @Query("SELECT * FROM wishlist_items ORDER BY addedAt DESC")
  fun getWishlistItems(): Flow<List<WishlistItemEntity>>

  @Query("SELECT * FROM wishlist_items ORDER BY addedAt DESC")
  suspend fun getWishlistItemsSync(): List<WishlistItemEntity>

  @Query("SELECT EXISTS(SELECT 1 FROM wishlist_items WHERE productId = :productId)")
  fun isProductInWishlist(productId: Long): Flow<Boolean>

  @Query("SELECT EXISTS(SELECT 1 FROM wishlist_items WHERE productId = :productId)")
  suspend fun isProductInWishlistSync(productId: Long): Boolean

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun addToWishlist(item: WishlistItemEntity)

  @Query("DELETE FROM wishlist_items WHERE productId = :productId")
  suspend fun removeFromWishlist(productId: Long)
}

@Dao
interface OrderDao {
  @Query("SELECT * FROM orders ORDER BY createdAt DESC")
  fun getAllOrders(): Flow<List<OrderEntity>>

  @Query("SELECT * FROM orders WHERE id = :id")
  suspend fun getOrderById(id: Long): OrderEntity?

  @Query("SELECT * FROM orders WHERE orderNumber = :orderNumber LIMIT 1")
  suspend fun getOrderByNumber(orderNumber: String): OrderEntity?

  @Query("SELECT * FROM orders WHERE orderNumber = :orderNumber LIMIT 1")
  fun getOrderByNumberFlow(orderNumber: String): Flow<OrderEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertOrder(order: OrderEntity): Long

  @Update
  suspend fun updateOrder(order: OrderEntity)

  @Query("UPDATE orders SET orderStatus = :status WHERE id = :id")
  suspend fun updateOrderStatus(id: Long, status: String)

  @Query("UPDATE orders SET trackingNumber = :trackingNumber, courier = :courier WHERE id = :id")
  suspend fun updateTracking(id: Long, trackingNumber: String, courier: String)

  @Query("UPDATE orders SET orderStatus = :status, trackingNumber = :trackingNumber, courier = :courier WHERE id = :id")
  suspend fun updateOrderStatusAndTracking(id: Long, status: String, trackingNumber: String, courier: String)

  @Query("UPDATE orders SET courier = :courier, trackingNumber = :trackingNumber, trackingUrl = :trackingUrl WHERE id = :id")
  suspend fun updateCourierDetails(id: Long, courier: String, trackingNumber: String, trackingUrl: String)

  @Query("UPDATE orders SET orderStatus = :status, courier = :courier, trackingNumber = :trackingNumber, trackingUrl = :trackingUrl WHERE id = :id")
  suspend fun updateCourierDetailsAndStatus(id: Long, status: String, courier: String, trackingNumber: String, trackingUrl: String)

  @Query("UPDATE orders SET orderStatus = :status, trackingNumber = :trackingNumber, courier = :courier, currentLocation = :currentLocation, nextDestination = :nextDestination, locationDetails = :locationDetails, shipmentNotes = :shipmentNotes, estimatedDeliveryDate = :estimatedDeliveryDate, shipmentHistoryJson = :shipmentHistoryJson WHERE id = :id")
  suspend fun updateOrderShipmentDetails(
    id: Long,
    status: String,
    trackingNumber: String,
    courier: String,
    currentLocation: String,
    nextDestination: String,
    locationDetails: String,
    shipmentNotes: String,
    estimatedDeliveryDate: String,
    shipmentHistoryJson: String
  )

  @Query("SELECT * FROM orders WHERE (orderNumber = :orderNumber OR orderNumber = 'AC-ORD-' || :orderNumber OR trackingNumber = :orderNumber) AND phone LIKE '%' || :phoneSuffix LIMIT 1")
  suspend fun findOrderByNumberAndPhone(orderNumber: String, phoneSuffix: String): OrderEntity?

  @Query("SELECT COUNT(*) FROM orders")
  fun getOrderCount(): Flow<Int>

  @Query("DELETE FROM orders WHERE id = :id")
  suspend fun deleteOrder(id: Long)

  @Query("SELECT * FROM orders ORDER BY createdAt DESC")
  suspend fun getAllOrdersSync(): List<OrderEntity>

  @Query("DELETE FROM orders WHERE orderNumber = :orderNumber")
  suspend fun deleteOrderByNumber(orderNumber: String)

  @Query("DELETE FROM orders WHERE id IN (:ids)")
  suspend fun deleteOrders(ids: List<Long>)
}

@Dao
interface CourierDao {
  @Query("SELECT * FROM couriers WHERE isActive = 1 ORDER BY id ASC")
  fun getAllActiveCouriers(): Flow<List<CourierEntity>>

  @Query("SELECT * FROM couriers ORDER BY id ASC")
  fun getAllCouriersAdmin(): Flow<List<CourierEntity>>

  @Query("SELECT * FROM couriers WHERE id = :id")
  suspend fun getCourierById(id: Long): CourierEntity?

  @Query("SELECT * FROM couriers WHERE code = :code LIMIT 1")
  suspend fun getCourierByCode(code: String): CourierEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCourier(courier: CourierEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(couriers: List<CourierEntity>)

  @Update
  suspend fun updateCourier(courier: CourierEntity)

  @Query("DELETE FROM couriers WHERE id = :id")
  suspend fun deleteCourier(id: Long)

  @Query("SELECT COUNT(*) FROM couriers")
  suspend fun getCourierCount(): Int
}

@Dao
interface ReviewDao {
  @Query("SELECT * FROM reviews WHERE productId = :productId AND isApproved = 1 ORDER BY createdAt DESC")
  fun getReviewsForProduct(productId: Long): Flow<List<ReviewEntity>>

  @Query("SELECT * FROM reviews WHERE productId = :productId AND isApproved = 1 ORDER BY createdAt DESC")
  suspend fun getReviewsForProductSync(productId: Long): List<ReviewEntity>

  @Query("SELECT * FROM reviews WHERE isApproved = 1 ORDER BY createdAt DESC")
  fun getAllApprovedReviewsFlow(): Flow<List<ReviewEntity>>

  @Query("SELECT * FROM reviews ORDER BY createdAt DESC")
  fun getAllReviewsAdmin(): Flow<List<ReviewEntity>>

  @Query("SELECT * FROM reviews ORDER BY createdAt DESC")
  suspend fun getAllReviewsSync(): List<ReviewEntity>

  @Query("SELECT * FROM reviews WHERE id = :id LIMIT 1")
  suspend fun getReviewById(id: Long): ReviewEntity?

  @Query("SELECT * FROM reviews WHERE remoteId = :remoteId LIMIT 1")
  suspend fun getReviewByRemoteId(remoteId: String): ReviewEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReview(review: ReviewEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReviewReturningId(review: ReviewEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(reviews: List<ReviewEntity>)

  @Query("UPDATE reviews SET isApproved = :approved WHERE id = :id")
  suspend fun updateReviewApproval(id: Long, approved: Boolean)

  @Query("UPDATE reviews SET remoteId = :remoteId WHERE id = :id")
  suspend fun updateRemoteId(id: Long, remoteId: String)

  @Query("DELETE FROM reviews WHERE id = :id")
  suspend fun deleteReview(id: Long)
}

@Dao
interface CouponDao {
  @Query("SELECT * FROM coupons WHERE isActive = 1")
  fun getAllActiveCoupons(): Flow<List<CouponEntity>>

  @Query("SELECT * FROM coupons ORDER BY code ASC")
  fun getAllCouponsAdmin(): Flow<List<CouponEntity>>

  @Query("SELECT * FROM coupons WHERE code = :code AND isActive = 1 LIMIT 1")
  suspend fun getCoupon(code: String): CouponEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCoupon(coupon: CouponEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(coupons: List<CouponEntity>)

  @Update
  suspend fun updateCoupon(coupon: CouponEntity)

  @Query("SELECT * FROM coupons ORDER BY code ASC")
  suspend fun getAllCouponsSync(): List<CouponEntity>

  @Query("DELETE FROM coupons WHERE code = :code")
  suspend fun deleteCoupon(code: String)

  @Transaction
  suspend fun reconcileRemoteCoupons(remoteEntities: List<CouponEntity>) {
    val remoteCodes = remoteEntities.map { it.code.uppercase() }.toSet()
    val existing = getAllCouponsSync()
    existing.forEach { local ->
      if (local.code.uppercase() !in remoteCodes) {
        deleteCoupon(local.code)
      }
    }
    if (remoteEntities.isNotEmpty()) {
      insertAll(remoteEntities)
    }
  }
}

@Dao
interface BannerDao {
  @Query("SELECT * FROM banners WHERE isActive = 1 ORDER BY sortOrder ASC, id ASC")
  fun getActiveBanners(): Flow<List<BannerEntity>>

  @Query("SELECT * FROM banners ORDER BY sortOrder ASC, id ASC")
  fun getAllBannersAdmin(): Flow<List<BannerEntity>>

  @Query("SELECT * FROM banners ORDER BY sortOrder ASC, id ASC")
  suspend fun getAllBannersSync(): List<BannerEntity>

  @Query("SELECT * FROM banners WHERE id = :id LIMIT 1")
  suspend fun getBannerById(id: Long): BannerEntity?

  @Query("SELECT * FROM banners WHERE remoteId = :remoteId LIMIT 1")
  suspend fun getBannerByRemoteId(remoteId: String): BannerEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBanner(banner: BannerEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(banners: List<BannerEntity>)

  @Update
  suspend fun updateBanner(banner: BannerEntity)

  @Query("DELETE FROM banners WHERE id = :id")
  suspend fun deleteBanner(id: Long)

  @Query("DELETE FROM banners WHERE remoteId = :remoteId")
  suspend fun deleteBannerByRemoteId(remoteId: String)

  @Transaction
  suspend fun reconcileRemoteBanners(remoteEntities: List<BannerEntity>) {
    val remoteIds = remoteEntities.map { it.remoteId }.filter { it.isNotBlank() }.toSet()
    val remoteRowIds = remoteEntities.map { it.id }.filter { it > 0L }.toSet()
    val existing = getAllBannersSync()
    existing.forEach { local ->
      val keepByRemote = local.remoteId.isNotBlank() && local.remoteId in remoteIds
      val keepById = local.id > 0L && local.id in remoteRowIds && local.remoteId.isBlank()
      if (!keepByRemote && !keepById) {
        deleteBanner(local.id)
      }
    }
    if (remoteEntities.isNotEmpty()) {
      insertAll(remoteEntities)
    }
  }
}

@Dao
interface NotificationDao {
  @Query("SELECT * FROM notifications ORDER BY timestamp DESC")
  fun getAllNotifications(): Flow<List<NotificationEntity>>

  @Query("SELECT * FROM notifications WHERE id = :id LIMIT 1")
  suspend fun getNotificationById(id: Long): NotificationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNotification(notification: NotificationEntity): Long

  @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
  suspend fun markAsRead(id: Long)

  @Query("UPDATE notifications SET isRead = 1")
  suspend fun markAllAsRead()

  @Query("SELECT COUNT(*) FROM notifications WHERE title = :title AND message = :message AND timestamp > :recentThreshold")
  suspend fun countRecentDuplicates(title: String, message: String, recentThreshold: Long): Int

  @Query("SELECT COUNT(*) FROM notifications WHERE (:remoteId != '' AND remoteId = :remoteId) OR (:dedupKey != '' AND dedupKey = :dedupKey)")
  suspend fun countByRemoteOrDedupKey(remoteId: String, dedupKey: String): Int

  @Query("DELETE FROM notifications WHERE id = :id")
  suspend fun deleteNotificationById(id: Long)

  @Query("DELETE FROM notifications")
  suspend fun clearAll()
}

@Dao
interface SettingsDao {
  @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
  fun getSettings(): Flow<AppSettingsEntity?>

  @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
  suspend fun getSettingsSync(): AppSettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveSettings(settings: AppSettingsEntity)
}

@Dao
interface UserDao {
  @Query("SELECT * FROM users WHERE LOWER(TRIM(email)) = LOWER(TRIM(:email)) LIMIT 1")
  suspend fun getUserByEmail(email: String): UserEntity?

  @Query("SELECT * FROM users WHERE LOWER(TRIM(username)) = LOWER(TRIM(:username)) LIMIT 1")
  suspend fun getUserByUsername(username: String): UserEntity?

  @Query("SELECT * FROM users WHERE uid = :uid LIMIT 1")
  suspend fun getUserByUid(uid: String): UserEntity?

  @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
  suspend fun getUserById(id: Long): UserEntity?

  @Query("SELECT EXISTS(SELECT 1 FROM users WHERE LOWER(TRIM(email)) = LOWER(TRIM(:email)))")
  suspend fun isEmailTaken(email: String): Boolean

  @Query("SELECT EXISTS(SELECT 1 FROM users WHERE LOWER(TRIM(username)) = LOWER(TRIM(:username)))")
  suspend fun isUsernameTaken(username: String): Boolean

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertUser(user: UserEntity): Long

  @Update
  suspend fun updateUser(user: UserEntity)

  @Query("UPDATE users SET passwordHash = :passwordHash, salt = :salt WHERE id = :userId")
  suspend fun updatePassword(userId: Long, passwordHash: String, salt: String)

  @Query("DELETE FROM users WHERE id = :userId")
  suspend fun deleteUserById(userId: Long)

  @Query("DELETE FROM users WHERE uid = :uid")
  suspend fun deleteUserByUid(uid: String)

  @Query("SELECT COUNT(*) FROM users")
  suspend fun getUserCount(): Int

  @Query("SELECT * FROM users ORDER BY createdAt DESC")
  fun getAllUsersFlow(): Flow<List<UserEntity>>

  @Query("SELECT * FROM users ORDER BY createdAt DESC")
  suspend fun getAllUsersSync(): List<UserEntity>
}

@Dao
interface ReturnExchangeDao {
  @Query("SELECT * FROM return_exchange_requests ORDER BY createdAt DESC")
  fun getAllRequests(): Flow<List<ReturnExchangeEntity>>

  @Query("SELECT * FROM return_exchange_requests ORDER BY createdAt DESC")
  suspend fun getAllRequestsSync(): List<ReturnExchangeEntity>

  @Query("SELECT * FROM return_exchange_requests WHERE id = :id LIMIT 1")
  suspend fun getRequestById(id: Long): ReturnExchangeEntity?

  @Query("SELECT * FROM return_exchange_requests WHERE remoteId = :remoteId LIMIT 1")
  suspend fun getRequestByRemoteId(remoteId: String): ReturnExchangeEntity?

  @Query("SELECT * FROM return_exchange_requests WHERE LOWER(TRIM(customerEmail)) = LOWER(TRIM(:email)) ORDER BY createdAt DESC")
  fun getRequestsByEmail(email: String): Flow<List<ReturnExchangeEntity>>

  @Query("SELECT * FROM return_exchange_requests WHERE orderNumber = :orderNumber ORDER BY createdAt DESC")
  fun getRequestsByOrderNumber(orderNumber: String): Flow<List<ReturnExchangeEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertRequest(request: ReturnExchangeEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(requests: List<ReturnExchangeEntity>)

  @Update
  suspend fun updateRequest(request: ReturnExchangeEntity)

  @Query("UPDATE return_exchange_requests SET status = :status, adminNotes = :adminNotes WHERE id = :id")
  suspend fun updateStatus(id: Long, status: String, adminNotes: String)

  @Query("UPDATE return_exchange_requests SET remoteId = :remoteId WHERE id = :id")
  suspend fun updateRemoteId(id: Long, remoteId: String)

  @Query("DELETE FROM return_exchange_requests WHERE id = :id")
  suspend fun deleteRequest(id: Long)

  @Transaction
  suspend fun upsertByRemoteId(entity: ReturnExchangeEntity): Long {
    if (entity.remoteId.isNotBlank()) {
      val existing = getRequestByRemoteId(entity.remoteId)
      if (existing != null) {
        updateRequest(entity.copy(id = existing.id))
        return existing.id
      }
    }
    return insertRequest(entity)
  }

  @Transaction
  suspend fun reconcileRemoteRequests(remoteEntities: List<ReturnExchangeEntity>) {
    val remoteIds = remoteEntities.map { it.remoteId }.filter { it.isNotBlank() }.toSet()
    val existing = getAllRequestsSync()
    val seenRemoteIds = HashSet<String>()
    val matchedIdByRemote = HashMap<String, Long>()
    existing.forEach { local ->
      val rId = local.remoteId
      if (rId.isNotBlank()) {
        if (rId !in remoteIds || !seenRemoteIds.add(rId)) {
          deleteRequest(local.id)
        } else {
          matchedIdByRemote[rId] = local.id
        }
      }
    }
    if (remoteEntities.isNotEmpty()) {
      val resolved = remoteEntities.map { entity ->
        val matchedId = matchedIdByRemote[entity.remoteId]
        if (matchedId != null && matchedId > 0L) entity.copy(id = matchedId) else entity
      }
      insertAll(resolved)
    }
  }
}

@Dao
interface AccountDeletionDao {
  @Query("SELECT * FROM account_deletion_requests ORDER BY createdAt DESC")
  fun getAllRequests(): Flow<List<AccountDeletionEntity>>

  @Query("SELECT * FROM account_deletion_requests ORDER BY createdAt DESC")
  suspend fun getAllRequestsSync(): List<AccountDeletionEntity>

  @Query("SELECT * FROM account_deletion_requests WHERE id = :id LIMIT 1")
  suspend fun getRequestById(id: Long): AccountDeletionEntity?

  @Query("SELECT * FROM account_deletion_requests WHERE remoteId = :remoteId LIMIT 1")
  suspend fun getRequestByRemoteId(remoteId: String): AccountDeletionEntity?

  @Query("SELECT * FROM account_deletion_requests WHERE LOWER(TRIM(userEmail)) = LOWER(TRIM(:email)) ORDER BY createdAt DESC LIMIT 1")
  fun getRequestByEmail(email: String): Flow<AccountDeletionEntity?>

  @Query("SELECT * FROM account_deletion_requests WHERE userId = :userId ORDER BY createdAt DESC LIMIT 1")
  fun getRequestByUserId(userId: String): Flow<AccountDeletionEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertRequest(request: AccountDeletionEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(requests: List<AccountDeletionEntity>)

  @Update
  suspend fun updateRequest(request: AccountDeletionEntity)

  @Query("UPDATE account_deletion_requests SET status = :status, adminNotes = :adminNotes, reviewedAt = :reviewedAt WHERE id = :id")
  suspend fun updateStatus(id: Long, status: String, adminNotes: String, reviewedAt: Long = System.currentTimeMillis())

  @Query("UPDATE account_deletion_requests SET remoteId = :remoteId WHERE id = :id")
  suspend fun updateRemoteId(id: Long, remoteId: String)

  @Query("DELETE FROM account_deletion_requests WHERE id = :id")
  suspend fun deleteRequest(id: Long)

  @Transaction
  suspend fun upsertByRemoteId(entity: AccountDeletionEntity): Long {
    if (entity.remoteId.isNotBlank()) {
      val existing = getRequestByRemoteId(entity.remoteId)
      if (existing != null) {
        updateRequest(entity.copy(id = existing.id))
        return existing.id
      }
    }
    return insertRequest(entity)
  }

  @Transaction
  suspend fun reconcileRemoteRequests(remoteEntities: List<AccountDeletionEntity>) {
    val remoteIds = remoteEntities.map { it.remoteId }.filter { it.isNotBlank() }.toSet()
    val existing = getAllRequestsSync()
    val seenRemoteIds = HashSet<String>()
    val matchedIdByRemote = HashMap<String, Long>()
    existing.forEach { local ->
      val rId = local.remoteId
      if (rId.isNotBlank()) {
        if (rId !in remoteIds || !seenRemoteIds.add(rId)) {
          deleteRequest(local.id)
        } else {
          matchedIdByRemote[rId] = local.id
        }
      }
    }
    if (remoteEntities.isNotEmpty()) {
      val resolved = remoteEntities.map { entity ->
        val matchedId = matchedIdByRemote[entity.remoteId]
        if (matchedId != null && matchedId > 0L) entity.copy(id = matchedId) else entity
      }
      insertAll(resolved)
    }
  }
}

@Dao
interface PasswordResetDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertResetToken(entity: PasswordResetEntity): Long

  @Query("SELECT * FROM password_resets WHERE LOWER(TRIM(email)) = LOWER(TRIM(:email)) AND otpCode = :otpCode AND isUsed = 0 AND expiresAt > :currentTime ORDER BY createdAt DESC LIMIT 1")
  suspend fun findValidOtp(email: String, otpCode: String, currentTime: Long = System.currentTimeMillis()): PasswordResetEntity?

  @Query("SELECT * FROM password_resets WHERE token = :token AND isUsed = 0 AND expiresAt > :currentTime LIMIT 1")
  suspend fun findValidToken(token: String, currentTime: Long = System.currentTimeMillis()): PasswordResetEntity?

  @Query("UPDATE password_resets SET isUsed = 1 WHERE id = :id")
  suspend fun markTokenUsed(id: Long)

  @Query("UPDATE password_resets SET isUsed = 1 WHERE LOWER(TRIM(email)) = LOWER(TRIM(:email))")
  suspend fun invalidateExistingTokens(email: String)
}

@Dao
interface SavedAddressDao {
  @Query("SELECT * FROM saved_addresses WHERE userUid = :userUid ORDER BY updatedAt DESC LIMIT 1")
  fun getAddressForUser(userUid: String): Flow<SavedAddressEntity?>

  @Query("SELECT * FROM saved_addresses WHERE userUid = :userUid ORDER BY updatedAt DESC LIMIT 1")
  suspend fun getAddressForUserSync(userUid: String): SavedAddressEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveAddress(address: SavedAddressEntity): Long

  @Query("SELECT * FROM saved_addresses ORDER BY updatedAt DESC")
  fun getAllSavedAddressesFlow(): Flow<List<SavedAddressEntity>>

  @Query("SELECT * FROM saved_addresses ORDER BY updatedAt DESC")
  suspend fun getAllSavedAddressesSync(): List<SavedAddressEntity>

  @Query("DELETE FROM saved_addresses WHERE userUid = :userUid")
  suspend fun deleteAddress(userUid: String)
}

@Dao
interface ProductAlertDao {
  @Query("SELECT * FROM product_alerts WHERE userUid = :userUid ORDER BY createdAt DESC")
  fun getAlertsForUser(userUid: String): Flow<List<ProductAlertEntity>>

  @Query("SELECT * FROM product_alerts WHERE userUid = :userUid ORDER BY createdAt DESC")
  suspend fun getAlertsForUserSync(userUid: String): List<ProductAlertEntity>

  @Query("SELECT * FROM product_alerts ORDER BY createdAt DESC")
  fun getAllAlerts(): Flow<List<ProductAlertEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAlert(alert: ProductAlertEntity): Long

  @Query("DELETE FROM product_alerts WHERE id = :id")
  suspend fun deleteAlert(id: Long)

  @Query("DELETE FROM product_alerts WHERE productId = :productId AND userUid = :userUid AND alertType = :alertType")
  suspend fun deleteAlertByType(productId: Long, userUid: String, alertType: String)

  @Query("SELECT EXISTS(SELECT 1 FROM product_alerts WHERE productId = :productId AND userUid = :userUid AND alertType = :alertType)")
  suspend fun hasAlert(productId: Long, userUid: String, alertType: String): Boolean
}

@Dao
interface FlashSaleDao {
  @Query("SELECT * FROM flash_sales ORDER BY updatedAt DESC, id DESC")
  fun getAllFlashSales(): Flow<List<FlashSaleEntity>>

  @Query("SELECT * FROM flash_sales ORDER BY updatedAt DESC, id DESC")
  suspend fun getAllFlashSalesSync(): List<FlashSaleEntity>

  @Query("SELECT * FROM flash_sales WHERE id = :id LIMIT 1")
  suspend fun getFlashSaleById(id: Long): FlashSaleEntity?

  @Query("SELECT * FROM flash_sales WHERE remoteId = :remoteId LIMIT 1")
  suspend fun getFlashSaleByRemoteId(remoteId: String): FlashSaleEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFlashSale(sale: FlashSaleEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(sales: List<FlashSaleEntity>)

  @Update
  suspend fun updateFlashSale(sale: FlashSaleEntity)

  @Query("UPDATE flash_sales SET isManuallyActive = :active, updatedAt = :updatedAt WHERE id = :id")
  suspend fun updateManualActive(id: Long, active: Boolean, updatedAt: Long = System.currentTimeMillis())

  @Query("DELETE FROM flash_sales WHERE id = :id")
  suspend fun deleteFlashSaleById(id: Long)

  @Query("DELETE FROM flash_sales WHERE remoteId = :remoteId")
  suspend fun deleteFlashSaleByRemoteId(remoteId: String)

  @Query("SELECT COUNT(*) FROM flash_sales")
  suspend fun getFlashSaleCount(): Int

  @Transaction
  suspend fun reconcileRemoteFlashSales(remoteEntities: List<FlashSaleEntity>) {
    val remoteIds = remoteEntities.map { it.remoteId }.filter { it.isNotBlank() }.toSet()
    val existing = getAllFlashSalesSync()
    existing.forEach { local ->
      if (local.remoteId.isBlank() || local.remoteId !in remoteIds) {
        deleteFlashSaleById(local.id)
      }
    }
    if (remoteEntities.isNotEmpty()) {
      insertAll(remoteEntities)
    }
  }
}
