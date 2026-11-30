package com.example

import com.example.data.firebase.FirebaseErrorHandler
import com.example.data.firebase.FirebaseOperationsDataSource
import com.example.data.firebase.FirestoreSyncSnapshot
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.AppSettings
import com.example.data.model.Coupon
import com.example.data.model.FlashSale
import com.example.data.model.HomeBanner
import com.example.data.model.ReturnExchangeRequest
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID

/**
 * Deterministic in-memory [FirebaseOperationsDataSource] shared across simulated Admin & Customer
 * repositories in unit/Robolectric tests to verify real-time snapshot reconciliation, CRUD,
 * zero-trust authorization, and offline/permission error handling without touching production Firestore.
 */
class FakeFirebaseOperationsDataSource : FirebaseOperationsDataSource {

  private val flashSalesState = MutableStateFlow<LinkedHashMap<String, FlashSale>>(linkedMapOf())
  private val bannersState = MutableStateFlow<LinkedHashMap<String, HomeBanner>>(linkedMapOf())
  private val couponsState = MutableStateFlow<LinkedHashMap<String, Coupon>>(linkedMapOf())
  private val settingsState = MutableStateFlow<AppSettings?>(null)
  private val returnsState = MutableStateFlow<LinkedHashMap<String, Pair<String, ReturnExchangeRequest>>>(linkedMapOf())
  private val deletionsState = MutableStateFlow<LinkedHashMap<String, AccountDeletionRequest>>(linkedMapOf())

  private val _syncSnapshot = MutableStateFlow(
    FirestoreSyncSnapshot(
      connected = true,
      databaseId = "ai-studio-android-arshadco-test"
    )
  )
  override val syncSnapshot: StateFlow<FirestoreSyncSnapshot> = _syncSnapshot.asStateFlow()

  @Volatile var available: Boolean = true
  @Volatile var simulatedWriteError: Throwable? = null
  @Volatile var simulatedReadError: Throwable? = null

  override fun isAvailable(): Boolean = available

  private fun refreshSnapshot(error: String? = null) {
    _syncSnapshot.value = FirestoreSyncSnapshot(
      connected = error == null && available,
      databaseId = "ai-studio-android-arshadco-test",
      lastSyncMs = System.currentTimeMillis(),
      flashSalesCount = flashSalesState.value.size,
      bannersCount = bannersState.value.size,
      couponsCount = couponsState.value.size,
      hasStoreSettings = settingsState.value != null,
      returnRequestsCount = returnsState.value.size,
      deletionRequestsCount = deletionsState.value.size,
      errorMessage = error
    )
  }

  private fun <T> checkWriteError(): Result<T>? {
    val err = simulatedWriteError ?: return null
    val formatted = FirebaseErrorHandler.formatUserFacingError(err, err.message ?: "Write error")
    return Result.failure(IllegalStateException(formatted, err))
  }

  override fun observeFlashSales(): Flow<List<FlashSale>> =
    flashSalesState.map { it.values.sortedByDescending { s -> s.createdAt } }

  override fun observeBanners(): Flow<List<HomeBanner>> =
    bannersState.map { it.values.sortedWith(compareBy<HomeBanner> { b -> b.sortOrder }.thenBy { b -> b.id }) }

  override fun observeCouponsAdmin(isAdmin: Boolean): Flow<List<Coupon>> =
    couponsState.map { map ->
      if (isAdmin) map.values.toList() else emptyList()
    }

  override fun observeAppSettings(): Flow<AppSettings?> = settingsState

  override fun observeReturnRequests(userId: String, isAdmin: Boolean): Flow<List<ReturnExchangeRequest>> =
    returnsState.map { map ->
      map.values
        .filter { (ownerUid, _) -> isAdmin || (userId.isNotBlank() && ownerUid == userId) }
        .map { it.second }
        .sortedByDescending { it.createdAt }
    }

  override fun observeAccountDeletionRequests(userId: String, isAdmin: Boolean): Flow<List<AccountDeletionRequest>> =
    deletionsState.map { map ->
      map.values
        .filter { req -> isAdmin || (userId.isNotBlank() && req.userId == userId) }
        .sortedByDescending { it.createdAt }
    }

  override suspend fun upsertFlashSale(sale: FlashSale): Result<FlashSale> {
    checkWriteError<FlashSale>()?.let { return it }
    val remoteId = sale.remoteId.ifBlank { UUID.randomUUID().toString() }
    val stored = sale.copy(
      remoteId = remoteId,
      updatedAt = System.currentTimeMillis()
    )
    val next = LinkedHashMap(flashSalesState.value)
    next[remoteId] = stored
    flashSalesState.value = next
    refreshSnapshot()
    return Result.success(stored)
  }

  override suspend fun toggleFlashSaleActive(remoteId: String, isActive: Boolean): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val next = LinkedHashMap(flashSalesState.value)
    val existing = next[remoteId] ?: return Result.failure(IllegalArgumentException("Flash sale not found: $remoteId"))
    next[remoteId] = existing.copy(isManuallyActive = isActive, updatedAt = System.currentTimeMillis())
    flashSalesState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun deleteFlashSale(remoteId: String): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val next = LinkedHashMap(flashSalesState.value)
    next.remove(remoteId)
    flashSalesState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun upsertBanner(banner: HomeBanner): Result<HomeBanner> {
    checkWriteError<HomeBanner>()?.let { return it }
    val remoteId = banner.remoteId.ifBlank { UUID.randomUUID().toString() }
    val stored = banner.copy(
      remoteId = remoteId,
      updatedAt = System.currentTimeMillis()
    )
    val next = LinkedHashMap(bannersState.value)
    next[remoteId] = stored
    bannersState.value = next
    refreshSnapshot()
    return Result.success(stored)
  }

  override suspend fun deleteBanner(remoteId: String): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val next = LinkedHashMap(bannersState.value)
    next.remove(remoteId)
    bannersState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun upsertCoupon(coupon: Coupon): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val code = coupon.code.trim().uppercase(Locale.ROOT)
    val next = LinkedHashMap(couponsState.value)
    next[code] = coupon.copy(code = code)
    couponsState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun toggleCouponActive(code: String, isActive: Boolean): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val norm = code.trim().uppercase(Locale.ROOT)
    val next = LinkedHashMap(couponsState.value)
    val existing = next[norm] ?: return Result.failure(IllegalArgumentException("Coupon not found: $norm"))
    next[norm] = existing.copy(isActive = isActive)
    couponsState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun deleteCoupon(code: String): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val norm = code.trim().uppercase(Locale.ROOT)
    val next = LinkedHashMap(couponsState.value)
    next.remove(norm)
    couponsState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun fetchActiveCouponByCode(code: String): Result<Coupon?> {
    val err = simulatedReadError
    if (err != null) return Result.failure(err)
    val norm = code.trim().uppercase(Locale.ROOT)
    val c = couponsState.value[norm]
    return Result.success(c?.takeIf { it.isActive })
  }

  override suspend fun upsertAppSettings(settings: AppSettings): Result<AppSettings> {
    checkWriteError<AppSettings>()?.let { return it }
    val stored = settings.copy(updatedAt = System.currentTimeMillis())
    settingsState.value = stored
    refreshSnapshot()
    return Result.success(stored)
  }

  override suspend fun createReturnRequest(req: ReturnExchangeRequest, userId: String): Result<String> {
    checkWriteError<String>()?.let { return it }
    if (userId.isBlank()) {
      val err = FirebaseFirestoreException("Missing authenticated userId", FirebaseFirestoreException.Code.PERMISSION_DENIED)
      return Result.failure(IllegalStateException(FirebaseErrorHandler.formatUserFacingError(err, "Permission denied"), err))
    }
    val remoteId = req.remoteId.ifBlank { UUID.randomUUID().toString() }
    val stored = req.copy(remoteId = remoteId, status = "PENDING", adminNotes = "")
    val next = LinkedHashMap(returnsState.value)
    next[remoteId] = userId to stored
    returnsState.value = next
    refreshSnapshot()
    return Result.success(remoteId)
  }

  override suspend fun updateReturnRequestStatus(remoteId: String, status: String, adminNotes: String): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val next = LinkedHashMap(returnsState.value)
    val pair = next[remoteId] ?: return Result.failure(IllegalArgumentException("Return request not found"))
    next[remoteId] = pair.first to pair.second.copy(status = status.uppercase(Locale.ROOT), adminNotes = adminNotes)
    returnsState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun createAccountDeletionRequest(req: AccountDeletionRequest): Result<String> {
    checkWriteError<String>()?.let { return it }
    if (req.userId.isBlank()) {
      val err = FirebaseFirestoreException("Missing authenticated userId", FirebaseFirestoreException.Code.PERMISSION_DENIED)
      return Result.failure(IllegalStateException(FirebaseErrorHandler.formatUserFacingError(err, "Permission denied"), err))
    }
    val remoteId = req.remoteId.ifBlank { UUID.randomUUID().toString() }
    val stored = req.copy(remoteId = remoteId, status = "PENDING_REVIEW", adminNotes = "")
    val next = LinkedHashMap(deletionsState.value)
    next[remoteId] = stored
    deletionsState.value = next
    refreshSnapshot()
    return Result.success(remoteId)
  }

  override suspend fun updateAccountDeletionStatus(remoteId: String, status: String, adminNotes: String): Result<Unit> {
    checkWriteError<Unit>()?.let { return it }
    val next = LinkedHashMap(deletionsState.value)
    val existing = next[remoteId] ?: return Result.failure(IllegalArgumentException("Deletion request not found"))
    next[remoteId] = existing.copy(
      status = status.uppercase(Locale.ROOT),
      adminNotes = adminNotes,
      reviewedAt = System.currentTimeMillis()
    )
    deletionsState.value = next
    refreshSnapshot()
    return Result.success(Unit)
  }

  override suspend fun testLiveConnectivity(): Result<FirestoreSyncSnapshot> {
    val err = simulatedReadError
    if (err != null) {
      val msg = FirebaseErrorHandler.formatUserFacingError(err, "Connectivity failed")
      refreshSnapshot(msg)
      return Result.failure(IllegalStateException(msg, err))
    }
    refreshSnapshot(null)
    return Result.success(_syncSnapshot.value)
  }

  fun removeRemoteBannerDirectly(remoteId: String) {
    val next = LinkedHashMap(bannersState.value)
    next.remove(remoteId)
    bannersState.value = next
    refreshSnapshot()
  }

  fun removeRemoteCouponDirectly(code: String) {
    val next = LinkedHashMap(couponsState.value)
    next.remove(code.trim().uppercase(Locale.ROOT))
    couponsState.value = next
    refreshSnapshot()
  }
}
