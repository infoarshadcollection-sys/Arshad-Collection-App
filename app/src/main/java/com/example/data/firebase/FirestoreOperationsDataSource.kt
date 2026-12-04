package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.AppSettings
import com.example.data.model.Coupon
import com.example.data.model.FlashSale
import com.example.data.model.HomeBanner
import com.example.data.model.ReturnExchangeRequest
import com.example.util.FirebaseTelemetryManager
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Production Firebase Firestore Enterprise data source targeting the dedicated named
 * database declared in `res/values/firebase_applet_config.xml`.
 */
class FirestoreOperationsDataSource(
  private val context: Context,
  private val authBridge: FirebaseAuthBridge
) : FirebaseOperationsDataSource {

  companion object {
    private const val TAG = "FirestoreOps"
  }

  private val databaseId: String by lazy {
    try {
      context.getString(R.string.firestore_database_id).trim()
    } catch (_: Throwable) {
      ""
    }
  }

  private val firestore: FirebaseFirestore? by lazy {
    if (!isAvailable()) return@lazy null
    try {
      FirebaseFirestore.getInstance(databaseId).apply {
        firestoreSettings = firestoreSettings {
          setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
        }
      }
    } catch (e: Throwable) {
      Log.e(TAG, "Failed to initialize named Firestore instance '$databaseId': ${e.message}")
      null
    }
  }

  private val _syncSnapshot = MutableStateFlow(FirestoreSyncSnapshot(databaseId = databaseId))
  override val syncSnapshot: StateFlow<FirestoreSyncSnapshot> = _syncSnapshot.asStateFlow()

  override fun isAvailable(): Boolean {
    return databaseId.isNotBlank() && FirebaseTelemetryManager.isFirebaseAvailable(context)
  }

  private fun requireDb(): FirebaseFirestore {
    return firestore
      ?: throw IllegalStateException("Firebase Firestore ($databaseId) is not initialized.")
  }

  // --- Realtime Snapshot Listeners ---

  override fun observeFlashSales(): Flow<List<FlashSale>> {
    val db = firestore ?: return emptyFlow()
    val path = FirebaseCollections.FLASH_SALES
    return callbackFlow {
      val reg = db.collection(path)
        .orderBy("endTimeMs", Query.Direction.ASCENDING)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            FirebaseErrorHandler.handleFirestoreError(error, OperationType.LIST, path)
            _syncSnapshot.update {
              it.copy(
                errorMessage = FirebaseErrorHandler.formatUserFacingError(
                  error,
                  "Failed to sync flash sales from Firestore"
                )
              )
            }
            return@addSnapshotListener
          }
          val list = snapshot?.documents.orEmpty().mapNotNull { doc ->
            FirebaseModelsMapper.flashSaleFromSnapshot(doc)
          }
          _syncSnapshot.update {
            it.copy(
              connected = true,
              databaseId = databaseId,
              lastSyncMs = System.currentTimeMillis(),
              flashSalesCount = list.size,
              errorMessage = null
            )
          }
          trySend(list)
        }
      awaitClose { reg.remove() }
    }
  }

  override fun observeBanners(): Flow<List<HomeBanner>> {
    val db = firestore ?: return emptyFlow()
    val path = FirebaseCollections.BANNERS
    return callbackFlow {
      val reg = db.collection(path)
        .orderBy("sortOrder", Query.Direction.ASCENDING)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            FirebaseErrorHandler.handleFirestoreError(error, OperationType.LIST, path)
            _syncSnapshot.update {
              it.copy(
                errorMessage = FirebaseErrorHandler.formatUserFacingError(
                  error,
                  "Failed to sync homepage banners from Firestore"
                )
              )
            }
            return@addSnapshotListener
          }
          val list = snapshot?.documents.orEmpty().mapNotNull { doc ->
            FirebaseModelsMapper.bannerFromSnapshot(doc)
          }
          _syncSnapshot.update {
            it.copy(
              connected = true,
              databaseId = databaseId,
              lastSyncMs = System.currentTimeMillis(),
              bannersCount = list.size,
              errorMessage = null
            )
          }
          trySend(list)
        }
      awaitClose { reg.remove() }
    }
  }

  override fun observeAppSettings(): Flow<AppSettings?> {
    val db = firestore ?: return emptyFlow()
    val path = "${FirebaseCollections.APP_SETTINGS}/${FirebaseCollections.STORE_CONFIG_DOC_ID}"
    return callbackFlow {
      val reg = db.document(path)
        .addSnapshotListener { snapshot, error ->
          if (error != null) {
            FirebaseErrorHandler.handleFirestoreError(error, OperationType.GET, path)
            return@addSnapshotListener
          }
          val settings = snapshot?.let { FirebaseModelsMapper.appSettingsFromSnapshot(it) }
          _syncSnapshot.update {
            it.copy(
              connected = true,
              databaseId = databaseId,
              lastSyncMs = System.currentTimeMillis(),
              hasStoreSettings = settings != null,
              errorMessage = null
            )
          }
          trySend(settings)
        }
      awaitClose { reg.remove() }
    }
  }

  override fun observeReturnRequests(userId: String): Flow<List<ReturnExchangeRequest>> {
    val db = firestore ?: return emptyFlow()
    val cleanUid = userId.trim()
    if (cleanUid.isBlank()) return emptyFlow()
    val path = FirebaseCollections.RETURN_EXCHANGE_REQUESTS
    val query = db.collection(path).whereEqualTo("userId", cleanUid)
    return callbackFlow {
      val reg = query.addSnapshotListener { snapshot, error ->
        if (error != null) {
          FirebaseErrorHandler.handleFirestoreError(error, OperationType.LIST, path)
          return@addSnapshotListener
        }
        val list = snapshot?.documents.orEmpty()
          .mapNotNull { doc -> FirebaseModelsMapper.returnRequestFromSnapshot(doc) }
          .sortedByDescending { it.createdAt }
        _syncSnapshot.update {
          it.copy(
            connected = true,
            databaseId = databaseId,
            lastSyncMs = System.currentTimeMillis(),
            returnRequestsCount = list.size,
            errorMessage = null
          )
        }
        trySend(list)
      }
      awaitClose { reg.remove() }
    }
  }

  override fun observeAccountDeletionRequests(userId: String): Flow<List<AccountDeletionRequest>> {
    val db = firestore ?: return emptyFlow()
    val cleanUid = userId.trim()
    if (cleanUid.isBlank()) return emptyFlow()
    val path = FirebaseCollections.ACCOUNT_DELETION_REQUESTS
    val query = db.collection(path).whereEqualTo("userId", cleanUid)
    return callbackFlow {
      val reg = query.addSnapshotListener { snapshot, error ->
        if (error != null) {
          FirebaseErrorHandler.handleFirestoreError(error, OperationType.LIST, path)
          return@addSnapshotListener
        }
        val list = snapshot?.documents.orEmpty()
          .mapNotNull { doc -> FirebaseModelsMapper.accountDeletionFromSnapshot(doc) }
          .sortedByDescending { it.createdAt }
        _syncSnapshot.update {
          it.copy(
            connected = true,
            databaseId = databaseId,
            lastSyncMs = System.currentTimeMillis(),
            deletionRequestsCount = list.size,
            errorMessage = null
          )
        }
        trySend(list)
      }
      awaitClose { reg.remove() }
    }
  }

  // --- Customer Queries & Mutations ---

  override suspend fun fetchActiveCouponByCode(code: String): Result<Coupon?> = withContext(Dispatchers.IO) {
    val cleanCode = FirebaseModelsMapper.normalizeCouponCode(code)
    if (cleanCode.isBlank()) return@withContext Result.success(null)
    val path = "${FirebaseCollections.COUPONS}/$cleanCode"
    try {
      val db = requireDb()
      val doc = db.collection(FirebaseCollections.COUPONS).document(cleanCode).get().awaitResult()
      Result.success(FirebaseModelsMapper.couponFromSnapshot(doc))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirebaseErrorHandler.handleFirestoreError(e, OperationType.GET, path)
      Result.failure(Exception(FirebaseErrorHandler.formatUserFacingError(e, "Failed to validate coupon")))
    }
  }

  override suspend fun createReturnRequest(req: ReturnExchangeRequest, userId: String): Result<String> =
    withContext(Dispatchers.IO) {
      val docId = req.remoteId.ifBlank { UUID.randomUUID().toString() }
      val path = "${FirebaseCollections.RETURN_EXCHANGE_REQUESTS}/$docId"
      try {
        val authSession = authBridge.ensureAuthenticated().getOrThrow()
        val effectiveUid = authSession.uid
        val db = requireDb()
        db.collection(FirebaseCollections.RETURN_EXCHANGE_REQUESTS)
          .document(docId)
          .set(FirebaseModelsMapper.toReturnRequestCreateMap(req, effectiveUid))
          .awaitResult()
        Result.success(docId)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        FirebaseErrorHandler.handleFirestoreError(e, OperationType.CREATE, path)
        Result.failure(Exception(FirebaseErrorHandler.formatUserFacingError(e, "Failed to submit return request to Firestore")))
      }
    }

  override suspend fun createAccountDeletionRequest(req: AccountDeletionRequest): Result<String> =
    withContext(Dispatchers.IO) {
      val docId = req.remoteId.ifBlank { UUID.randomUUID().toString() }
      val path = "${FirebaseCollections.ACCOUNT_DELETION_REQUESTS}/$docId"
      try {
        val authSession = authBridge.ensureAuthenticated().getOrThrow()
        val prepared = req.copy(userId = authSession.uid)
        val db = requireDb()
        db.collection(FirebaseCollections.ACCOUNT_DELETION_REQUESTS)
          .document(docId)
          .set(FirebaseModelsMapper.toAccountDeletionCreateMap(prepared))
          .awaitResult()
        Result.success(docId)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        FirebaseErrorHandler.handleFirestoreError(e, OperationType.CREATE, path)
        Result.failure(Exception(FirebaseErrorHandler.formatUserFacingError(e, "Failed to submit deletion request to Firestore")))
      }
    }

  override suspend fun testLiveConnectivity(): Result<FirestoreSyncSnapshot> = withContext(Dispatchers.IO) {
    try {
      val db = requireDb()
      val flashSalesSnap = db.collection(FirebaseCollections.FLASH_SALES).get(Source.SERVER).awaitResult()
      val bannersSnap = db.collection(FirebaseCollections.BANNERS).get(Source.SERVER).awaitResult()
      val settingsSnap = db.collection(FirebaseCollections.APP_SETTINGS)
        .document(FirebaseCollections.STORE_CONFIG_DOC_ID)
        .get(Source.SERVER)
        .awaitResult()

      val current = _syncSnapshot.value.copy(
        connected = true,
        databaseId = databaseId,
        lastSyncMs = System.currentTimeMillis(),
        flashSalesCount = flashSalesSnap.size(),
        bannersCount = bannersSnap.size(),
        hasStoreSettings = settingsSnap.exists(),
        errorMessage = null
      )
      _syncSnapshot.value = current
      Result.success(current)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      FirebaseErrorHandler.handleFirestoreError(e, OperationType.GET, FirebaseCollections.FLASH_SALES)
      val errMsg = FirebaseErrorHandler.formatUserFacingError(e, "Unable to reach live Firestore database")
      _syncSnapshot.update { it.copy(connected = false, databaseId = databaseId, errorMessage = errMsg) }
      Result.failure(Exception(errMsg))
    }
  }
}
