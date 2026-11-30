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
  val hasRealtimeEnabled: Boolean = true,
  val isSchemaInspected: Boolean = false
)

data class TableVerificationResult(
  val tableName: String,
  val existsInSchemaCache: Boolean,
  val restHttpStatus: Int,
  val rlsReadable: Boolean,
  val rowCountSampled: Int = 0,
  val missingColumns: List<String> = emptyList(),
  val errorCode: String = "",
  val errorMessage: String = ""
) {
  val isHealthy: Boolean
    get() = existsInSchemaCache && rlsReadable && missingColumns.isEmpty()
}

data class SelfHealingStatus(
  val isHealing: Boolean = false,
  val lastHealAtMs: Long = 0L,
  val lastHealSummary: String = "Auto-sync monitor ready",
  val healedPgrst205Count: Int = 0,
  val healedPgrst204Count: Int = 0,
  val healedRls42501Count: Int = 0,
  val healedNetworkRetryCount: Int = 0,
  val serverMigrationActive: Boolean = false
) {
  val totalHealedCount: Int
    get() = healedPgrst205Count + healedPgrst204Count + healedRls42501Count + healedNetworkRetryCount
}

data class LiveBackendVerificationReport(
  val checkedAtMs: Long = System.currentTimeMillis(),
  val openApiReachable: Boolean = false,
  val openApiError: String = "",
  val tableResults: List<TableVerificationResult> = emptyList(),
  val realtimeConnected: Boolean = false,
  val realtimeChannels: Map<String, String> = emptyMap(),
  val migrationRequired: Boolean = false,
  val autoHealApplied: Boolean = false,
  val autoHealSummary: String = ""
) {
  val isFullyVerified: Boolean
    get() = openApiReachable && !migrationRequired && tableResults.all { it.isHealthy }
}

sealed interface RealtimeConnectionState {
  object Disconnected : RealtimeConnectionState
  object Connecting : RealtimeConnectionState
  data class Connected(val channel: String = "products") : RealtimeConnectionState
  data class Error(val reason: String) : RealtimeConnectionState
}
