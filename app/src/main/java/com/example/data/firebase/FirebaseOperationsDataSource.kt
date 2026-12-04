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
  fun observeAppSettings(): Flow<AppSettings?>
  fun observeReturnRequests(userId: String): Flow<List<ReturnExchangeRequest>>
  fun observeAccountDeletionRequests(userId: String): Flow<List<AccountDeletionRequest>>

  // Coupons Lookup
  suspend fun fetchActiveCouponByCode(code: String): Result<Coupon?>

  // Returns & Exchanges
  suspend fun createReturnRequest(req: ReturnExchangeRequest, userId: String): Result<String>

  // Account Deletions
  suspend fun createAccountDeletionRequest(req: AccountDeletionRequest): Result<String>

  // Live connectivity verification
  suspend fun testLiveConnectivity(): Result<FirestoreSyncSnapshot>
}
