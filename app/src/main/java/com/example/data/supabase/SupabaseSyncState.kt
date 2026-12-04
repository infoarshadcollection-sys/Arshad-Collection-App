package com.example.data.supabase

sealed interface SupabaseSyncStatus {
  object Idle : SupabaseSyncStatus
  object Connecting : SupabaseSyncStatus
  data class Syncing(val message: String = "Fetching products from Supabase...") : SupabaseSyncStatus
  data class Success(val productCount: Int, val timestamp: Long = System.currentTimeMillis()) : SupabaseSyncStatus
  data class Error(val message: String, val timestamp: Long = System.currentTimeMillis()) : SupabaseSyncStatus
}

data class SupabaseSchemaInfo(
  val detectedProductsTable: String = "products",
  val detectedCategoriesTable: String = "categories",
  val detectedBannersTable: String = "banners",
  val detectedCouponsTable: String = "coupons",
  val detectedFlashSalesTable: String = "flash_sales",
  val detectedSettingsTable: String = "store_settings",
  val detectedColumns: List<String> = emptyList(),
  val tableColumns: Map<String, List<String>> = emptyMap(),
  val hasProductsTable: Boolean = false,
  val hasCategoriesTable: Boolean = false,
  val hasBannersTable: Boolean = false,
  val hasCouponsTable: Boolean = false,
  val hasFlashSalesTable: Boolean = false,
  val hasSettingsTable: Boolean = false,
  val hasOrdersTable: Boolean = false,
  val hasOrderItemsTable: Boolean = false,
  val hasNotificationsTable: Boolean = false,
  val hasReturnsTable: Boolean = false,
  val hasDeletionsTable: Boolean = false,
  val hasReviewsTable: Boolean = false,
  val hasCustomersTable: Boolean = false,
  val hasCouriersTable: Boolean = false,
  val hasCartItemsTable: Boolean = false,
  val hasWishlistItemsTable: Boolean = false,
  val hasSavedAddressesTable: Boolean = false,
  val hasProductAlertsTable: Boolean = false,
  val hasSpinTables: Boolean = false,
  val hasRealtimeEnabled: Boolean = true,
  val isSchemaInspected: Boolean = false
)

sealed interface RealtimeConnectionState {
  object Disconnected : RealtimeConnectionState
  object Connecting : RealtimeConnectionState
  data class Connected(val channel: String = "products") : RealtimeConnectionState
  data class Error(val reason: String) : RealtimeConnectionState
}
