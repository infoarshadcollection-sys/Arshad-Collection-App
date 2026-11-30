package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class FlashSaleStatus(val displayName: String) {
  ACTIVE("Active"),
  UPCOMING("Upcoming"),
  EXPIRED("Expired"),
  PAUSED("Inactive")
}

data class FlashSaleItem(
  val productId: Long,
  val productSupabaseId: String = "",
  val productName: String = "",
  val productImage: String = "",
  val originalPrice: Double,
  val discountPercent: Int,
  val salePrice: Double,
  val isItemActive: Boolean = true
) {
  val effectiveDiscountPercent: Int
    get() = if (discountPercent > 0) discountPercent else FlashSaleCalculator.computeDiscountPercent(originalPrice, salePrice)
}

data class FlashSale(
  val id: Long = 0,
  val remoteId: String = "",
  val title: String = "Flash Sale",
  val startTimeMs: Long,
  val endTimeMs: Long,
  val isManuallyActive: Boolean = true,
  val items: List<FlashSaleItem> = emptyList(),
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis()
) {
  fun statusAt(nowMs: Long = System.currentTimeMillis()): FlashSaleStatus {
    return when {
      !isManuallyActive -> FlashSaleStatus.PAUSED
      nowMs < startTimeMs -> FlashSaleStatus.UPCOMING
      nowMs >= endTimeMs -> FlashSaleStatus.EXPIRED
      else -> FlashSaleStatus.ACTIVE
    }
  }

  fun isLiveAt(nowMs: Long = System.currentTimeMillis()): Boolean {
    return statusAt(nowMs) == FlashSaleStatus.ACTIVE &&
      items.any { it.isItemActive && it.salePrice > 0.0 }
  }

  fun remainingSecondsAt(nowMs: Long = System.currentTimeMillis()): Long {
    return ((endTimeMs - nowMs).coerceAtLeast(0L)) / 1000L
  }

  fun startsInSecondsAt(nowMs: Long = System.currentTimeMillis()): Long {
    return ((startTimeMs - nowMs).coerceAtLeast(0L)) / 1000L
  }
}

data class HomepageFlashSaleState(
  val title: String = "Flash Sale",
  val products: List<Product> = emptyList(),
  val remainingSeconds: Long = 0L
)

object FlashSaleCalculator {

  fun computeSalePrice(originalPrice: Double, discountPercent: Int): Double {
    if (originalPrice <= 0.0) return 0.0
    val clamped = discountPercent.coerceIn(0, 95)
    if (clamped == 0) return originalPrice
    val computed = (originalPrice * (1.0 - clamped / 100.0)).roundToLong().toDouble()
    return if (originalPrice > 1.0) {
      computed.coerceIn(1.0, originalPrice - 1.0)
    } else {
      computed.coerceAtLeast(0.01)
    }
  }

  fun computeDiscountPercent(originalPrice: Double, salePrice: Double): Int {
    if (originalPrice <= 0.0 || salePrice <= 0.0 || salePrice >= originalPrice) return 0
    return (((originalPrice - salePrice) / originalPrice) * 100.0)
      .roundToInt()
      .coerceIn(1, 99)
  }

  fun resolveActiveItemLookup(
    sales: List<FlashSale>,
    nowMs: Long = System.currentTimeMillis()
  ): Pair<Map<Long, FlashSaleItem>, Map<String, FlashSaleItem>> {
    val byId = mutableMapOf<Long, FlashSaleItem>()
    val bySupaId = mutableMapOf<String, FlashSaleItem>()

    sales.asSequence()
      .filter { it.statusAt(nowMs) == FlashSaleStatus.ACTIVE }
      .flatMap { it.items.asSequence() }
      .filter { it.isItemActive && it.salePrice > 0.0 }
      .forEach { item ->
        if (item.productId > 0L) {
          val existing = byId[item.productId]
          if (existing == null || item.salePrice < existing.salePrice) {
            byId[item.productId] = item
          }
        }
        if (item.productSupabaseId.isNotBlank()) {
          val existing = bySupaId[item.productSupabaseId]
          if (existing == null || item.salePrice < existing.salePrice) {
            bySupaId[item.productSupabaseId] = item
          }
        }
      }

    return byId to bySupaId
  }

  fun findMatchingItem(
    product: Product,
    byId: Map<Long, FlashSaleItem>,
    bySupaId: Map<String, FlashSaleItem>
  ): FlashSaleItem? {
    return byId[product.id]
      ?: product.supabaseId.takeIf { it.isNotBlank() }?.let { bySupaId[it] }
  }

  fun applyActiveFlashSalesToProducts(
    products: List<Product>,
    sales: List<FlashSale>,
    nowMs: Long = System.currentTimeMillis()
  ): List<Product> {
    val (byId, bySupaId) = resolveActiveItemLookup(sales, nowMs)
    if (byId.isEmpty() && bySupaId.isEmpty()) return products
    return products.map { product ->
      val item = findMatchingItem(product, byId, bySupaId)
      if (item != null && product.price > 0.0 && item.salePrice < product.price) {
        product.copy(salePrice = item.salePrice)
      } else {
        product
      }
    }
  }

  fun resolveHomepageFlashSaleState(
    products: List<Product>,
    sales: List<FlashSale>,
    nowMs: Long = System.currentTimeMillis()
  ): HomepageFlashSaleState {
    val activeSales = sales
      .filter { it.isLiveAt(nowMs) }
      .sortedBy { it.endTimeMs }

    if (activeSales.isEmpty()) {
      return HomepageFlashSaleState()
    }

    val (byId, bySupaId) = resolveActiveItemLookup(activeSales, nowMs)
    val flashProducts = products.mapNotNull { product ->
      if (!product.isActive) return@mapNotNull null
      val item = findMatchingItem(product, byId, bySupaId) ?: return@mapNotNull null
      if (product.price > 0.0 && item.salePrice > 0.0 && item.salePrice < product.price) {
        product.copy(salePrice = item.salePrice)
      } else {
        null
      }
    }

    if (flashProducts.isEmpty()) {
      return HomepageFlashSaleState()
    }

    val primarySale = activeSales.first()
    val remaining = primarySale.remainingSecondsAt(nowMs)
    return HomepageFlashSaleState(
      title = primarySale.title.ifBlank { "Flash Sale" },
      products = flashProducts,
      remainingSeconds = remaining
    )
  }

  fun formatCountdownHhMmSs(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
  }

  fun formatCountdownBadge(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val days = safe / 86400L
    val hrs = (safe % 86400L) / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (days > 0L) {
      String.format(Locale.US, "%dd %02d:%02d:%02d", days, hrs, mins, secs)
    } else {
      String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    }
  }

  fun formatDateShort(epochMs: Long): String {
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(epochMs))
  }

  fun formatTimeShort(epochMs: Long): String {
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(epochMs))
  }

  fun formatDateTimeShort(epochMs: Long): String {
    return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(epochMs))
  }

  /**
   * Material 3 DatePicker returns UTC midnight epoch millis for the picked calendar day.
   * Extract Y/M/D in UTC and apply local hour & minute to avoid off-by-one-day timezone shifts.
   */
  fun combineUtcDateWithLocalTime(utcDateMillis: Long, hour24: Int, minute: Int): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      timeInMillis = utcDateMillis
    }
    val localCal = Calendar.getInstance().apply {
      set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
      set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
      set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
      set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
      set(Calendar.MINUTE, minute.coerceIn(0, 59))
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    return localCal.timeInMillis
  }

  fun toUtcDatePickerMillis(localEpochMs: Long): Long {
    val localCal = Calendar.getInstance().apply {
      timeInMillis = localEpochMs
    }
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      set(Calendar.YEAR, localCal.get(Calendar.YEAR))
      set(Calendar.MONTH, localCal.get(Calendar.MONTH))
      set(Calendar.DAY_OF_MONTH, localCal.get(Calendar.DAY_OF_MONTH))
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    return utcCal.timeInMillis
  }

  fun extractLocalHourMinute(localEpochMs: Long): Pair<Int, Int> {
    val cal = Calendar.getInstance().apply { timeInMillis = localEpochMs }
    return cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
  }

  fun updateLocalDatePreservingTime(currentEpochMs: Long, utcDateMillis: Long): Long {
    val (hour, minute) = extractLocalHourMinute(currentEpochMs)
    return combineUtcDateWithLocalTime(utcDateMillis, hour, minute)
  }

  fun updateLocalTimePreservingDate(currentEpochMs: Long, hour24: Int, minute: Int): Long {
    val cal = Calendar.getInstance().apply {
      timeInMillis = currentEpochMs
      set(Calendar.HOUR_OF_DAY, hour24.coerceIn(0, 23))
      set(Calendar.MINUTE, minute.coerceIn(0, 59))
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
  }

  fun itemsToJson(items: List<FlashSaleItem>): String {
    val arr = JSONArray()
    items.forEach { item ->
      val obj = JSONObject().apply {
        put("product_id", item.productId)
        put("product_supabase_id", item.productSupabaseId)
        put("product_name", item.productName)
        put("product_image", item.productImage)
        put("original_price", item.originalPrice)
        put("discount_percent", item.discountPercent)
        put("sale_price", item.salePrice)
        put("is_item_active", item.isItemActive)
      }
      arr.put(obj)
    }
    return arr.toString()
  }

  fun jsonToItems(raw: String): List<FlashSaleItem> {
    if (raw.isBlank()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      val list = mutableListOf<FlashSaleItem>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val prodId = obj.optLong("product_id", 0L)
        val prodSupaId = obj.optString("product_supabase_id", "")
        val orig = obj.optDouble("original_price", 0.0)
        val sale = obj.optDouble("sale_price", 0.0)
        val disc = obj.optInt("discount_percent", computeDiscountPercent(orig, sale))
        list.add(
          FlashSaleItem(
            productId = prodId,
            productSupabaseId = prodSupaId,
            productName = obj.optString("product_name", ""),
            productImage = obj.optString("product_image", ""),
            originalPrice = orig,
            discountPercent = disc,
            salePrice = sale,
            isItemActive = obj.optBoolean("is_item_active", true)
          )
        )
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }
}
