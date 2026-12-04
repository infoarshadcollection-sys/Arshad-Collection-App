package com.example.data.firebase

import androidx.annotation.Keep
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.AppSettings
import com.example.data.model.Coupon
import com.example.data.model.DiscountType
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleCalculator
import com.example.data.model.FlashSaleItem
import com.example.data.model.HomeBanner
import com.example.data.model.ReturnExchangeRequest
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import java.util.Locale

@Keep
object FirebaseCollections {
  const val FLASH_SALES = "flash_sales"
  const val BANNERS = "banners"
  const val COUPONS = "coupons"
  const val APP_SETTINGS = "app_settings"
  const val STORE_CONFIG_DOC_ID = "store_config"
  const val RETURN_EXCHANGE_REQUESTS = "return_exchange_requests"
  const val ACCOUNT_DELETION_REQUESTS = "account_deletion_requests"
}

@Keep
@IgnoreExtraProperties
data class FirestoreSyncSnapshot(
  val connected: Boolean = false,
  val databaseId: String = "",
  val lastSyncMs: Long = 0L,
  val flashSalesCount: Int = 0,
  val bannersCount: Int = 0,
  val couponsCount: Int = 0,
  val hasStoreSettings: Boolean = false,
  val returnRequestsCount: Int = 0,
  val deletionRequestsCount: Int = 0,
  val errorMessage: String? = null
)

object FirebaseModelsMapper {

  private fun readTimestampMs(snapshot: DocumentSnapshot, field: String, fallback: Long = 0L): Long {
    val raw = snapshot.get(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    return when (raw) {
      is Timestamp -> raw.toDate().time
      is Number -> raw.toLong()
      else -> fallback
    }
  }

  private fun readNullableTimestampMs(snapshot: DocumentSnapshot, field: String): Long? {
    val raw = snapshot.get(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    return when (raw) {
      is Timestamp -> raw.toDate().time
      is Number -> raw.toLong()
      else -> null
    }
  }

  private fun stableLocalId(remoteId: String): Long {
    if (remoteId.isBlank()) return 1L
    var hash = 1125899906842597L
    for (ch in remoteId) {
      hash = 31L * hash + ch.code.toLong()
    }
    return (hash and Long.MAX_VALUE).coerceAtLeast(1L)
  }

  // --- Flash Sales ---

  @Suppress("UNCHECKED_CAST")
  fun flashSaleFromSnapshot(snapshot: DocumentSnapshot): FlashSale? {
    if (!snapshot.exists()) return null
    val data = snapshot.data ?: return null
    val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
    val items = rawItems.mapNotNull { entry ->
      val m = entry as? Map<*, *> ?: return@mapNotNull null
      val orig = (m["originalPrice"] as? Number)?.toDouble() ?: 0.0
      val salePrice = (m["salePrice"] as? Number)?.toDouble() ?: 0.0
      val pct = (m["discountPercent"] as? Number)?.toInt()
        ?: FlashSaleCalculator.computeDiscountPercent(orig, salePrice)
      FlashSaleItem(
        productId = (m["productId"] as? Number)?.toLong() ?: 0L,
        productSupabaseId = (m["productSupabaseId"] as? String).orEmpty(),
        productName = (m["productName"] as? String).orEmpty(),
        productImage = (m["productImage"] as? String).orEmpty(),
        originalPrice = orig,
        discountPercent = pct,
        salePrice = salePrice,
        isItemActive = (m["isItemActive"] as? Boolean) ?: true
      )
    }
    val remoteId = snapshot.id
    val createdMs = readTimestampMs(snapshot, "createdAt", System.currentTimeMillis())
    val updatedMs = readTimestampMs(snapshot, "updatedAt", createdMs)
    return FlashSale(
      id = stableLocalId(remoteId),
      remoteId = remoteId,
      title = (data["title"] as? String).orEmpty().ifBlank { "Flash Sale" },
      startTimeMs = (data["startTimeMs"] as? Number)?.toLong() ?: 0L,
      endTimeMs = (data["endTimeMs"] as? Number)?.toLong() ?: 0L,
      isManuallyActive = (data["isManuallyActive"] as? Boolean) ?: true,
      items = items,
      createdAt = createdMs,
      updatedAt = updatedMs
    )
  }

  // --- Homepage Banners ---

  fun bannerFromSnapshot(snapshot: DocumentSnapshot): HomeBanner? {
    if (!snapshot.exists()) return null
    val data = snapshot.data ?: return null
    val remoteId = snapshot.id
    val updatedMs = readTimestampMs(snapshot, "updatedAt", System.currentTimeMillis())
    return HomeBanner(
      id = stableLocalId(remoteId),
      remoteId = remoteId,
      title = (data["title"] as? String).orEmpty(),
      subtitle = (data["subtitle"] as? String).orEmpty(),
      buttonText = (data["buttonText"] as? String).orEmpty().ifBlank { "Shop Now" },
      targetCategory = (data["targetCategory"] as? String).orEmpty().ifBlank { "men" },
      imageResName = (data["imageResName"] as? String).orEmpty(),
      sortOrder = (data["sortOrder"] as? Number)?.toInt() ?: 0,
      isActive = (data["isActive"] as? Boolean) ?: true,
      updatedAt = updatedMs
    )
  }

  // --- Coupons ---

  fun normalizeCouponCode(code: String): String = code.trim().uppercase(Locale.ROOT)

  fun couponFromSnapshot(snapshot: DocumentSnapshot): Coupon? {
    if (!snapshot.exists()) return null
    val data = snapshot.data ?: return null
    val code = normalizeCouponCode((data["code"] as? String).orEmpty().ifBlank { snapshot.id })
    if (code.isBlank()) return null
    val rawType = (data["discountType"] as? String).orEmpty().uppercase(Locale.ROOT)
    val discountType = enumValues<DiscountType>().firstOrNull { it.name == rawType } ?: DiscountType.PERCENTAGE
    return Coupon(
      code = code,
      discountType = discountType,
      discountValue = (data["discountValue"] as? Number)?.toDouble() ?: 0.0,
      minOrderAmount = (data["minOrderAmount"] as? Number)?.toDouble() ?: 0.0,
      maxDiscount = (data["maxDiscount"] as? Number)?.toDouble() ?: 0.0,
      expiryDate = (data["expiryDate"] as? String).orEmpty(),
      usageLimit = (data["usageLimit"] as? Number)?.toInt() ?: 100,
      isActive = (data["isActive"] as? Boolean) ?: true
    )
  }

  // --- App-Specific Store Settings (Singleton doc app_settings/store_config) ---

  fun appSettingsFromSnapshot(snapshot: DocumentSnapshot): AppSettings? {
    if (!snapshot.exists()) return null
    val d = snapshot.data ?: return null
    val defaults = AppSettings()
    return AppSettings(
      whatsappNumber = (d["whatsappNumber"] as? String) ?: defaults.whatsappNumber,
      supportEmail = (d["supportEmail"] as? String) ?: defaults.supportEmail,
      currencySymbol = (d["currencySymbol"] as? String)?.ifBlank { defaults.currencySymbol } ?: defaults.currencySymbol,
      defaultDeliveryFee = (d["defaultDeliveryFee"] as? Number)?.toDouble() ?: defaults.defaultDeliveryFee,
      freeDeliveryThreshold = (d["freeDeliveryThreshold"] as? Number)?.toDouble() ?: defaults.freeDeliveryThreshold,
      isFreeDeliveryEnabled = (d["isFreeDeliveryEnabled"] as? Boolean) ?: defaults.isFreeDeliveryEnabled,
      freeDeliveryProgressMessage = (d["freeDeliveryProgressMessage"] as? String) ?: defaults.freeDeliveryProgressMessage,
      freeDeliveryUnlockedMessage = (d["freeDeliveryUnlockedMessage"] as? String) ?: defaults.freeDeliveryUnlockedMessage,
      isMaintenanceMode = (d["isMaintenanceMode"] as? Boolean) ?: defaults.isMaintenanceMode,
      aboutText = (d["aboutText"] as? String) ?: defaults.aboutText,
      tagline = (d["tagline"] as? String) ?: defaults.tagline,
      ownerName = (d["ownerName"] as? String) ?: defaults.ownerName,
      storeLocation = (d["storeLocation"] as? String) ?: defaults.storeLocation,
      websiteUrl = (d["websiteUrl"] as? String) ?: defaults.websiteUrl,
      isCodEnabled = (d["isCodEnabled"] as? Boolean) ?: defaults.isCodEnabled,
      isBankTransferEnabled = (d["isBankTransferEnabled"] as? Boolean) ?: defaults.isBankTransferEnabled,
      isJazzCashEnabled = (d["isJazzCashEnabled"] as? Boolean) ?: defaults.isJazzCashEnabled,
      isEasyPaisaEnabled = (d["isEasyPaisaEnabled"] as? Boolean) ?: defaults.isEasyPaisaEnabled,
      bankName = (d["bankName"] as? String) ?: defaults.bankName,
      bankAccountTitle = (d["bankAccountTitle"] as? String) ?: defaults.bankAccountTitle,
      bankAccountNumber = (d["bankAccountNumber"] as? String) ?: defaults.bankAccountNumber,
      bankIban = (d["bankIban"] as? String) ?: defaults.bankIban,
      jazzCashNumber = (d["jazzCashNumber"] as? String) ?: defaults.jazzCashNumber,
      jazzCashAccountTitle = (d["jazzCashAccountTitle"] as? String) ?: defaults.jazzCashAccountTitle,
      easyPaisaNumber = (d["easyPaisaNumber"] as? String) ?: defaults.easyPaisaNumber,
      easyPaisaAccountTitle = (d["easyPaisaAccountTitle"] as? String) ?: defaults.easyPaisaAccountTitle,
      paymentInstructions = (d["paymentInstructions"] as? String) ?: defaults.paymentInstructions,
      updatedAt = readTimestampMs(snapshot, "updatedAt", System.currentTimeMillis())
    )
  }

  // --- Return & Exchange Requests ---

  fun toReturnRequestCreateMap(
    req: ReturnExchangeRequest,
    userId: String
  ): Map<String, Any> = mapOf(
    "userId" to userId.trim().take(128),
    "orderNumber" to req.orderNumber.trim().take(64),
    "customerName" to req.customerName.trim().take(120),
    "customerPhone" to req.customerPhone.trim().take(30),
    "customerEmail" to req.customerEmail.trim().lowercase(Locale.ROOT).take(160),
    "requestType" to if (req.requestType.equals("RETURN", ignoreCase = true)) "RETURN" else "EXCHANGE",
    "reason" to req.reason.trim().ifBlank { "Return / Exchange" }.take(200),
    "details" to req.details.trim().take(1500),
    "status" to "PENDING",
    "adminNotes" to "",
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
  )

  fun returnRequestFromSnapshot(snapshot: DocumentSnapshot): ReturnExchangeRequest? {
    if (!snapshot.exists()) return null
    val d = snapshot.data ?: return null
    val remoteId = snapshot.id
    return ReturnExchangeRequest(
      id = stableLocalId(remoteId),
      remoteId = remoteId,
      orderNumber = (d["orderNumber"] as? String).orEmpty(),
      customerName = (d["customerName"] as? String).orEmpty(),
      customerPhone = (d["customerPhone"] as? String).orEmpty(),
      customerEmail = (d["customerEmail"] as? String).orEmpty(),
      requestType = (d["requestType"] as? String).orEmpty().ifBlank { "EXCHANGE" },
      reason = (d["reason"] as? String).orEmpty(),
      details = (d["details"] as? String).orEmpty(),
      status = (d["status"] as? String).orEmpty().ifBlank { "PENDING" },
      adminNotes = (d["adminNotes"] as? String).orEmpty(),
      createdAt = readTimestampMs(snapshot, "createdAt", System.currentTimeMillis())
    )
  }

  // --- Account Deletion Requests ---

  fun toAccountDeletionCreateMap(req: AccountDeletionRequest): Map<String, Any> = mapOf(
    "userId" to req.userId.trim().take(128),
    "userEmail" to req.userEmail.trim().lowercase(Locale.ROOT).take(160),
    "username" to req.username.trim().take(100),
    "reason" to req.reason.trim().take(1000),
    "status" to "PENDING_REVIEW",
    "adminNotes" to "",
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
  )

  fun accountDeletionFromSnapshot(snapshot: DocumentSnapshot): AccountDeletionRequest? {
    if (!snapshot.exists()) return null
    val d = snapshot.data ?: return null
    val remoteId = snapshot.id
    return AccountDeletionRequest(
      id = stableLocalId(remoteId),
      remoteId = remoteId,
      userId = (d["userId"] as? String).orEmpty(),
      userEmail = (d["userEmail"] as? String).orEmpty(),
      username = (d["username"] as? String).orEmpty(),
      reason = (d["reason"] as? String).orEmpty(),
      status = (d["status"] as? String).orEmpty().ifBlank { "PENDING_REVIEW" },
      adminNotes = (d["adminNotes"] as? String).orEmpty(),
      createdAt = readTimestampMs(snapshot, "createdAt", System.currentTimeMillis()),
      reviewedAt = readNullableTimestampMs(snapshot, "reviewedAt")
    )
  }
}
