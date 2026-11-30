package com.example.data.firebase

import com.example.data.model.AccountDeletionRequest
import com.example.data.model.AppSettings
import com.example.data.model.Coupon
import com.example.data.model.FlashSale
import com.example.data.model.HomeBanner
import com.example.data.model.ReturnExchangeRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction for the 6 Android-only modules backed by Firebase Firestore:
 * 1. Returns & Exchanges
 * 2. Account Deletions
 * 3. Flash Sales
 * 4. Homepage Banners
 * 5. Coupons (Admin Discount Coupons)
 * 6. App-Specific Store Settings
 */
interface FirebaseOperationsDataSource {
  val syncSnapshot: StateFlow<FirestoreSyncSnapshot>

  fun isAvailable(): Boolean

  // Realtime observation streams
  fun observeFlashSales(): Flow<List<FlashSale>>
  fun observeBanners(): Flow<List<HomeBanner>>
  fun observeCouponsAdmin(isAdmin: Boolean): Flow<List<Coupon>>
  fun observeAppSettings(): Flow<AppSettings?>
  fun observeReturnRequests(userId: String, isAdmin: Boolean): Flow<List<ReturnExchangeRequest>>
  fun observeAccountDeletionRequests(userId: String, isAdmin: Boolean): Flow<List<AccountDeletionRequest>>

  // Flash Sales CRUD
  suspend fun upsertFlashSale(sale: FlashSale): Result<FlashSale>
  suspend fun toggleFlashSaleActive(remoteId: String, isActive: Boolean): Result<Unit>
  suspend fun deleteFlashSale(remoteId: String): Result<Unit>

  // Banners CRUD
  suspend fun upsertBanner(banner: HomeBanner): Result<HomeBanner>
  suspend fun deleteBanner(remoteId: String): Result<Unit>

  // Coupons CRUD & Lookup
  suspend fun upsertCoupon(coupon: Coupon): Result<Unit>
  suspend fun toggleCouponActive(code: String, isActive: Boolean): Result<Unit>
  suspend fun deleteCoupon(code: String): Result<Unit>
  suspend fun fetchActiveCouponByCode(code: String): Result<Coupon?>

  // App Store Settings
  suspend fun upsertAppSettings(settings: AppSettings): Result<AppSettings>

  // Returns & Exchanges
  suspend fun createReturnRequest(req: ReturnExchangeRequest, userId: String): Result<String>
  suspend fun updateReturnRequestStatus(remoteId: String, status: String, adminNotes: String): Result<Unit>

  // Account Deletions
  suspend fun createAccountDeletionRequest(req: AccountDeletionRequest): Result<String>
  suspend fun updateAccountDeletionStatus(remoteId: String, status: String, adminNotes: String): Result<Unit>

  // Live connectivity verification
  suspend fun testLiveConnectivity(): Result<FirestoreSyncSnapshot>
}
