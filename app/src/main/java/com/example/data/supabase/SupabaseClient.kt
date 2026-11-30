package com.example.data.supabase

import android.net.Uri
import android.util.Log
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.AppSettings
import com.example.data.model.Category
import com.example.data.model.Coupon
import com.example.data.model.CustomerOrder
import com.example.data.model.CustomerProfileSummary
import com.example.data.model.DeliveryCalculator
import com.example.data.model.DiscountType
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleCalculator
import com.example.data.model.HomeBanner
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.data.model.ReturnExchangeRequest
import com.example.data.model.Review
import com.example.data.model.ShipmentCheckpoint
import com.example.data.model.SpinCouponValidation
import com.example.data.model.SpinErrorMapper
import com.example.data.model.SpinRpcException
import com.example.data.model.SpinStatus
import com.example.data.model.SpinWheelResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

data class AutoHealResponse(
  val ok: Boolean,
  val migrated: Boolean = false,
  val schemaReloaded: Boolean = false,
  val missingTables: List<String> = emptyList(),
  val actionsTaken: List<String> = emptyList(),
  val summary: String = ""
)

data class RemoteNotificationRecord(
  val id: String = "",
  val dedupKey: String = "",
  val title: String,
  val message: String,
  val type: String = "ANNOUNCEMENT",
  val imageUrl: String = "",
  val actionLink: String = "",
  val productId: Long = 0L,
  val productSupabaseId: String = "",
  val orderNumber: String = "",
  val targetAudience: String = "all_customers",
  val senderDeviceId: String = "",
  val createdAtMs: Long = System.currentTimeMillis()
)

data class DeviceTokenRegistration(
  val deviceId: String,
  val fcmToken: String,
  val userUid: String = "guest_user",
  val isGuest: Boolean = true,
  val role: String = "guest",
  val notificationsEnabled: Boolean = true,
  val platform: String = "android",
  val appVersion: String = "8.0"
)

data class BroadcastDispatchResult(
  val remoteId: String,
  val dedupKey: String,
  val savedToSupabase: Boolean = false,
  val fcmDispatched: Boolean = false,
  val recipientCount: Int = 0,
  val deliveryStatus: String = "SENT",
  val details: String = ""
)

class SupabaseQuotaExceededException(message: String) : Exception(message)

class SupabaseTableMissingException(val tableName: String, message: String) : Exception(message)

class SupabaseClient(private val config: SupabaseConfig) {

  companion object {
    private const val TAG = "SupabaseClient"
    private const val QUOTA_BACKOFF_MS = 5 * 60_000L
    private const val AUTO_HEAL_COOLDOWN_MS = 10_000L

    fun stableNumericId(rawId: String): Long {
      rawId.trim().toLongOrNull()?.takeIf { it > 0L }?.let { return it }
      if (rawId.isBlank()) return 1L
      var hash = 1125899906842597L
      for (ch in rawId) {
        hash = 31L * hash + ch.code.toLong()
      }
      val positive = hash and 0x7FFF_FFFF_FFFFL
      return if (positive <= 0L) 1L else positive
    }
  }

  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(15, TimeUnit.SECONDS)
    .build()

  @Volatile
  var schemaInfo: SupabaseSchemaInfo = SupabaseSchemaInfo()
    private set

  @Volatile
  private var quotaRestrictedUntilMs: Long = 0L

  @Volatile
  private var lastAutoHealAttemptMs: Long = 0L

  private val autoHealLock = Any()

  private val _selfHealingStatus = MutableStateFlow(SelfHealingStatus())
  val selfHealingStatus: StateFlow<SelfHealingStatus> = _selfHealingStatus.asStateFlow()

  fun isQuotaRestricted(): Boolean = System.currentTimeMillis() < quotaRestrictedUntilMs

  fun clearQuotaRestriction() {
    quotaRestrictedUntilMs = 0L
  }

  fun getRealtimeBearerToken(): String = resolveActiveUserAccessToken() ?: config.getAnonKey()

  fun getActiveUserAccessToken(): String? = resolveActiveUserAccessToken()

  fun getAuthEmail(): String = config.getAuthEmail()

  fun hasAuthenticatedSession(): Boolean = config.hasAuthenticatedSession()

  private fun checkAndRecordQuotaRestriction(code: Int, body: String): Boolean {
    val isQuota = code == 402 || body.contains("exceed_cached_egress_quota", ignoreCase = true)
    if (isQuota) {
      quotaRestrictedUntilMs = System.currentTimeMillis() + QUOTA_BACKOFF_MS
    }
    return isQuota
  }

  private fun isMissingTableError(code: Int, body: String): Boolean {
    return code == 404 || body.contains("PGRST205", ignoreCase = true)
  }

  private fun isRlsOrPermissionError(code: Int, body: String): Boolean {
    return code == 401 ||
      code == 403 ||
      body.contains("42501") ||
      body.contains("row-level security", ignoreCase = true) ||
      body.contains("permission denied", ignoreCase = true)
  }

  /**
   * Invokes the server-side `auto-migrate-sync` Edge Function to automatically detect & apply
   * missing tables/columns, repair RLS policies, reload PostgREST schema cache, and sync Flash Sale statuses.
   * Service role credentials stay strictly on the server and are never accessed by the Android client.
   */
  suspend fun invokeAutoMigrateAndHeal(
    reason: String = "manual_sync",
    force: Boolean = false
  ): Result<AutoHealResponse> = withContext(Dispatchers.IO) {
    invokeAutoMigrateAndHealBlocking(reason = reason, force = force)
  }

  private fun invokeAutoMigrateAndHealBlocking(
    reason: String,
    force: Boolean = false
  ): Result<AutoHealResponse> {
    if (!config.isConfigured()) {
      return Result.failure(IllegalStateException("Supabase is not configured."))
    }
    if (isQuotaRestricted()) {
      return Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    synchronized(autoHealLock) {
      val nowMs = System.currentTimeMillis()
      if (!force && (nowMs - lastAutoHealAttemptMs) < AUTO_HEAL_COOLDOWN_MS) {
        return if (_selfHealingStatus.value.serverMigrationActive) {
          Result.success(
            AutoHealResponse(
              ok = true,
              migrated = false,
              schemaReloaded = false,
              summary = _selfHealingStatus.value.lastHealSummary
            )
          )
        } else {
          Result.failure(IllegalStateException("Auto-heal cooldown active"))
        }
      }
      lastAutoHealAttemptMs = nowMs
      _selfHealingStatus.update { it.copy(isHealing = true) }

      val url = config.getSupabaseUrl()
      val anonKey = config.getAnonKey()
      val bearer = resolveActiveUserAccessToken() ?: anonKey

      return try {
        val payload = JSONObject().apply {
          put("action", "auto_heal")
          put("reason", reason)
        }
        val req = Request.Builder()
          .url("$url/functions/v1/auto-migrate-sync")
          .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $bearer")
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val bodyStr = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            _selfHealingStatus.update {
              it.copy(
                isHealing = false,
                serverMigrationActive = if (resp.code == 404) false else it.serverMigrationActive
              )
            }
            return Result.failure(Exception("auto-migrate-sync HTTP ${resp.code}: $bodyStr"))
          }
          val json = try {
            JSONObject(bodyStr)
          } catch (_: Exception) {
            JSONObject().put("ok", true)
          }
          val ok = json.optBoolean("ok", false)
          val migrated = json.optBoolean("migrated", false)
          val reloaded = json.optBoolean("schema_reloaded", false)
          val missingArr = json.optJSONArray("missing_tables") ?: JSONArray()
          val missing = (0 until missingArr.length()).mapNotNull { missingArr.optString(it).takeIf { s -> s.isNotBlank() } }
          val actionsArr = json.optJSONArray("actions_taken") ?: JSONArray()
          val actions = (0 until actionsArr.length()).mapNotNull { actionsArr.optString(it).takeIf { s -> s.isNotBlank() } }
          val summaryText = actions.firstOrNull()
            ?: if (ok) "Schema, RLS policies, and schema cache synchronized ($reason)" else "Auto-heal partial: missing ${missing.joinToString()}"

          if (ok) {
            inspectDatabaseSchemaBlocking()
          }
          _selfHealingStatus.update {
            it.copy(
              isHealing = false,
              lastHealAtMs = System.currentTimeMillis(),
              lastHealSummary = summaryText,
              serverMigrationActive = ok
            )
          }
          if (ok) {
            Result.success(
              AutoHealResponse(
                ok = true,
                migrated = migrated,
                schemaReloaded = reloaded,
                missingTables = missing,
                actionsTaken = actions,
                summary = summaryText
              )
            )
          } else {
            Result.failure(Exception(json.optString("error").ifBlank { summaryText }))
          }
        }
      } catch (e: Exception) {
        _selfHealingStatus.update { it.copy(isHealing = false) }
        Result.failure(e)
      }
    }
  }

  /**
   * Synchronizes Flash Sale statuses server-side via the Edge Function based on active start/end windows.
   */
  suspend fun syncRemoteFlashSaleStatuses(): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || isQuotaRestricted()) {
      return@withContext Result.success(false)
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    try {
      val payload = JSONObject().put("action", "sync_flash_sale_statuses")
      val req = Request.Builder()
        .url("$url/functions/v1/auto-migrate-sync")
        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        Result.success(resp.isSuccessful)
      }
    } catch (_: Exception) {
      Result.success(false)
    }
  }

  private fun invokeAdminMutateBlocking(
    tableName: String,
    operation: String,
    payload: JSONObject? = null,
    onConflictColumn: String = "id",
    matchColumn: String = "id",
    matchValue: String = ""
  ): Result<String> {
    if (!config.isConfigured()) {
      return Result.failure(IllegalStateException("Supabase not configured"))
    }
    val userToken = resolveActiveUserAccessToken()
      ?: return Result.failure(Exception("Authenticated admin session required for server-side mutation."))

    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    return try {
      val bodyJson = JSONObject().apply {
        put("action", "admin_mutate")
        put("table", tableName)
        put("operation", operation)
        if ((operation == "upsert" || operation == "patch") && payload != null) {
          put("on_conflict", onConflictColumn)
          put("match_column", matchColumn)
          put("match_value", matchValue)
          put("payload", payload)
        } else if (operation == "delete") {
          put("match_column", matchColumn)
          put("match_value", matchValue)
        }
      }
      val req = Request.Builder()
        .url("$url/functions/v1/auto-migrate-sync")
        .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $userToken")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val bodyStr = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          return Result.failure(Exception("Server admin mutation HTTP ${resp.code}: $bodyStr"))
        }
        val obj = JSONObject(bodyStr)
        if (!obj.optBoolean("ok", false)) {
          return Result.failure(Exception(obj.optString("error").ifBlank { "Server mutation rejected" }))
        }
        val dataArr = obj.optJSONArray("data")
        Result.success(dataArr?.toString() ?: "[]")
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /**
   * Inspects the Supabase OpenAPI documentation at /rest/v1/
   * to automatically detect tables, columns, and relationships.
   */
  suspend fun inspectDatabaseSchema(): Result<SupabaseSchemaInfo> = withContext(Dispatchers.IO) {
    inspectDatabaseSchemaBlocking()
  }

  private fun inspectDatabaseSchemaBlocking(): Result<SupabaseSchemaInfo> {
    if (!config.isConfigured()) {
      return Result.failure(IllegalStateException("Supabase is not configured yet."))
    }

    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()

    try {
      val bearer = resolveActiveUserAccessToken() ?: anonKey
      val request = Request.Builder()
        .url("$url/rest/v1/")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .addHeader("Accept", "application/json")
        .build()

      val jsonStr = httpClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
          val errBody = response.body?.string().orEmpty()
          checkAndRecordQuotaRestriction(response.code, errBody)
          Log.w(TAG, "Schema inspection /rest/v1/ returned HTTP ${response.code}; probing PostgREST tables directly")
          val probed = probeSchemaViaPostgrestBlocking(url, anonKey, bearer)
          schemaInfo = probed
          return Result.success(probed)
        }
        response.body?.string().orEmpty()
      }
      val jsonObj = JSONObject(jsonStr)

      var detectedProducts = "products"
      var detectedCategories = "categories"
      var detectedBanners = "banners"
      var detectedCoupons = "coupons"
      var detectedFlashSales = "flash_sales"
      var detectedSettings = "store_settings"
      var hasProductsTable = false
      var hasCategoriesTable = false
      var hasBannersTable = false
      var hasCouponsTable = false
      var hasFlashSalesTable = false
      var hasSettingsTable = false
      var hasOrdersTable = false
      var hasOrderItemsTable = false
      var hasNotificationsTable = false
      var hasReturnsTable = false
      var hasDeletionsTable = false
      var hasReviewsTable = false
      var hasCustomersTable = false
      val columns = mutableListOf<String>()
      val tableColsMap = linkedMapOf<String, List<String>>()

      fun extractPropNames(defsObj: JSONObject, tbl: String): List<String> {
        if (!defsObj.has(tbl)) return emptyList()
        val props = defsObj.optJSONObject(tbl)?.optJSONObject("properties") ?: return emptyList()
        val list = mutableListOf<String>()
        val keys = props.keys()
        while (keys.hasNext()) {
          list.add(keys.next())
        }
        return list
      }

      // Check OpenAPI definitions or paths
      if (jsonObj.has("definitions")) {
        val defs = jsonObj.getJSONObject("definitions")
        if (defs.has("products")) { detectedProducts = "products"; hasProductsTable = true }
        else if (defs.has("product")) { detectedProducts = "product"; hasProductsTable = true }
        else if (defs.has("items")) { detectedProducts = "items"; hasProductsTable = true }

        if (defs.has("categories")) { detectedCategories = "categories"; hasCategoriesTable = true }
        else if (defs.has("category")) { detectedCategories = "category"; hasCategoriesTable = true }

        if (defs.has("banners")) {
          detectedBanners = "banners"
          hasBannersTable = true
        } else if (defs.has("home_banners")) {
          detectedBanners = "home_banners"
          hasBannersTable = true
        }

        if (defs.has("coupons")) {
          detectedCoupons = "coupons"
          hasCouponsTable = true
        }

        if (defs.has("flash_sales")) {
          detectedFlashSales = "flash_sales"
          hasFlashSalesTable = true
        }

        if (defs.has("store_settings")) {
          detectedSettings = "store_settings"
          hasSettingsTable = true
        } else if (defs.has("app_settings")) {
          detectedSettings = "app_settings"
          hasSettingsTable = true
        }

        hasOrdersTable = defs.has("orders")
        hasOrderItemsTable = defs.has("order_items")
        hasNotificationsTable = defs.has("notifications")
        hasReturnsTable = defs.has("return_exchange_requests")
        hasDeletionsTable = defs.has("account_deletion_requests")
        hasReviewsTable = defs.has("product_reviews")
        hasCustomersTable = defs.has("customer_profiles")

        columns.addAll(extractPropNames(defs, detectedProducts))
        listOf(
          detectedProducts,
          detectedCategories,
          detectedBanners,
          detectedFlashSales,
          detectedCoupons,
          detectedSettings,
          "orders",
          "order_items",
          "notifications",
          "return_exchange_requests",
          "account_deletion_requests",
          "product_reviews",
          "customer_profiles"
        ).forEach { tbl ->
          val cols = extractPropNames(defs, tbl)
          if (cols.isNotEmpty()) tableColsMap[tbl] = cols
        }
      } else if (jsonObj.has("paths")) {
        val paths = jsonObj.getJSONObject("paths")
        if (paths.has("/products")) { detectedProducts = "products"; hasProductsTable = true }
        if (paths.has("/categories")) { detectedCategories = "categories"; hasCategoriesTable = true }
        if (paths.has("/banners")) { detectedBanners = "banners"; hasBannersTable = true }
        if (paths.has("/coupons")) { detectedCoupons = "coupons"; hasCouponsTable = true }
        if (paths.has("/flash_sales")) { detectedFlashSales = "flash_sales"; hasFlashSalesTable = true }
        if (paths.has("/store_settings")) { detectedSettings = "store_settings"; hasSettingsTable = true }
        else if (paths.has("/app_settings")) { detectedSettings = "app_settings"; hasSettingsTable = true }
        hasOrdersTable = paths.has("/orders")
        hasOrderItemsTable = paths.has("/order_items")
        hasNotificationsTable = paths.has("/notifications")
        hasReturnsTable = paths.has("/return_exchange_requests")
        hasDeletionsTable = paths.has("/account_deletion_requests")
        hasReviewsTable = paths.has("/product_reviews")
        hasCustomersTable = paths.has("/customer_profiles")
      }

      val info = SupabaseSchemaInfo(
        detectedProductsTable = detectedProducts,
        detectedCategoriesTable = detectedCategories,
        detectedBannersTable = detectedBanners,
        detectedCouponsTable = detectedCoupons,
        detectedFlashSalesTable = detectedFlashSales,
        detectedSettingsTable = detectedSettings,
        detectedColumns = columns,
        tableColumns = tableColsMap,
        hasProductsTable = hasProductsTable,
        hasCategoriesTable = hasCategoriesTable,
        hasBannersTable = hasBannersTable,
        hasCouponsTable = hasCouponsTable,
        hasFlashSalesTable = hasFlashSalesTable,
        hasSettingsTable = hasSettingsTable,
        hasOrdersTable = hasOrdersTable,
        hasOrderItemsTable = hasOrderItemsTable,
        hasNotificationsTable = hasNotificationsTable,
        hasReturnsTable = hasReturnsTable,
        hasDeletionsTable = hasDeletionsTable,
        hasReviewsTable = hasReviewsTable,
        hasCustomersTable = hasCustomersTable,
        hasRealtimeEnabled = true,
        isSchemaInspected = true
      )
      schemaInfo = info
      Log.d(TAG, "Inspected schema: products=$hasProductsTable, categories=$hasCategoriesTable, banners=$hasBannersTable, coupons=$hasCouponsTable, flash_sales=$hasFlashSalesTable, settings=$hasSettingsTable, orders=$hasOrdersTable, returns=$hasReturnsTable, reviews=$hasReviewsTable, customers=$hasCustomersTable")
      return Result.success(info)
    } catch (e: Exception) {
      Log.w(TAG, "Schema inspection fallback used: ${e.message}")
      val fallback = SupabaseSchemaInfo(
        detectedProductsTable = "products",
        detectedCategoriesTable = "categories",
        isSchemaInspected = true
      )
      schemaInfo = fallback
      return Result.success(fallback)
    }
  }

  private fun probeSchemaViaPostgrestBlocking(
    url: String,
    anonKey: String,
    bearer: String
  ): SupabaseSchemaInfo {
    val logicalTables = listOf(
      "products",
      "categories",
      "banners",
      "flash_sales",
      "coupons",
      "store_settings",
      "orders",
      "order_items",
      "notifications",
      "return_exchange_requests",
      "account_deletion_requests",
      "product_reviews",
      "customer_profiles"
    )
    val presentMap = mutableMapOf<String, Boolean>()
    val tableColsMap = linkedMapOf<String, List<String>>()

    for (tbl in logicalTables) {
      if (isQuotaRestricted()) {
        presentMap[tbl] = false
        continue
      }
      val reqCols = SupabaseMigrationSql.REQUIRED_TABLE_COLUMNS[tbl].orEmpty()
      val probeCols = probeExistingColumnsBlocking(url, anonKey, bearer, tbl, reqCols)
      presentMap[tbl] = probeCols.tableExists
    }

    return SupabaseSchemaInfo(
      detectedProductsTable = "products",
      detectedCategoriesTable = "categories",
      detectedBannersTable = "banners",
      detectedCouponsTable = "coupons",
      detectedFlashSalesTable = "flash_sales",
      detectedSettingsTable = "store_settings",
      detectedColumns = emptyList(),
      tableColumns = emptyMap(),
      hasProductsTable = presentMap["products"] == true,
      hasCategoriesTable = presentMap["categories"] == true,
      hasBannersTable = presentMap["banners"] == true,
      hasCouponsTable = presentMap["coupons"] == true,
      hasFlashSalesTable = presentMap["flash_sales"] == true,
      hasSettingsTable = presentMap["store_settings"] == true,
      hasOrdersTable = presentMap["orders"] == true,
      hasOrderItemsTable = presentMap["order_items"] == true,
      hasNotificationsTable = presentMap["notifications"] == true,
      hasReturnsTable = presentMap["return_exchange_requests"] == true,
      hasDeletionsTable = presentMap["account_deletion_requests"] == true,
      hasReviewsTable = presentMap["product_reviews"] == true,
      hasCustomersTable = presentMap["customer_profiles"] == true,
      hasRealtimeEnabled = true,
      isSchemaInspected = true
    )
  }

  private data class ColumnProbeResult(
    val tableExists: Boolean,
    val presentColumns: List<String>,
    val missingColumns: List<String>
  )

  private fun probeExistingColumnsBlocking(
    url: String,
    anonKey: String,
    bearer: String,
    tableName: String,
    requiredCols: List<String>
  ): ColumnProbeResult {
    if (requiredCols.isEmpty()) {
      return ColumnProbeResult(tableExists = true, presentColumns = emptyList(), missingColumns = emptyList())
    }
    return try {
      val selectCsv = requiredCols.joinToString(",")
      val batchReq = Request.Builder()
        .url("$url/rest/v1/$tableName?select=${Uri.encode(selectCsv)}&limit=0")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .addHeader("Accept", "application/json")
        .build()

      httpClient.newCall(batchReq).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (resp.isSuccessful) {
          return ColumnProbeResult(tableExists = true, presentColumns = requiredCols, missingColumns = emptyList())
        }
        if (resp.code == 404 || body.contains("PGRST205", ignoreCase = true)) {
          return ColumnProbeResult(tableExists = false, presentColumns = emptyList(), missingColumns = requiredCols)
        }
        checkAndRecordQuotaRestriction(resp.code, body)
        if (resp.code == 401 || resp.code == 403 || body.contains("42501")) {
          // Table exists but RLS denied direct read; column probing not reliable for anon
          return ColumnProbeResult(tableExists = true, presentColumns = emptyList(), missingColumns = emptyList())
        }
        // Individual column probing when batch select failed with 400 (PGRST204 / 42703)
        val present = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for (col in requiredCols) {
          val colReq = Request.Builder()
            .url("$url/rest/v1/$tableName?select=${Uri.encode(col)}&limit=0")
            .addHeader("apikey", anonKey)
            .addHeader("Authorization", "Bearer $bearer")
            .addHeader("Accept", "application/json")
            .build()
          httpClient.newCall(colReq).execute().use { cResp ->
            val cBody = cResp.body?.string().orEmpty()
            if (cResp.isSuccessful) {
              present.add(col)
            } else if (cResp.code == 404 || cBody.contains("PGRST205", ignoreCase = true)) {
              return ColumnProbeResult(tableExists = false, presentColumns = emptyList(), missingColumns = requiredCols)
            } else {
              missing.add(col)
            }
          }
        }
        ColumnProbeResult(tableExists = true, presentColumns = present, missingColumns = missing)
      }
    } catch (_: Exception) {
      ColumnProbeResult(tableExists = false, presentColumns = emptyList(), missingColumns = requiredCols)
    }
  }

  /**
   * Executes live verification checks against the configured Supabase REST API:
   * 1. Inspects OpenAPI schema & required columns (with publishable-key PostgREST column fallback).
   * 2. Probes each required table via GET to detect PGRST205 HTTP 404, missing PGRST204 columns, or RLS permission errors.
   */
  suspend fun verifyLiveBackendSchema(
    realtimeConnected: Boolean = false,
    realtimeChannels: Map<String, String> = emptyMap()
  ): Result<LiveBackendVerificationReport> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured yet."))
    }

    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    var openApiReachable = false
    var openApiError = ""
    var publishableOpenApiRestricted = false

    try {
      val pingReq = Request.Builder()
        .url("$url/rest/v1/")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .addHeader("Accept", "application/json")
        .build()
      httpClient.newCall(pingReq).execute().use { resp ->
        if (resp.isSuccessful) {
          openApiReachable = true
        } else {
          val err = resp.body?.string().orEmpty()
          checkAndRecordQuotaRestriction(resp.code, err)
          val extracted = extractPostgrestErrorMessage(err)
          if (resp.code == 401 && extracted.contains("Secret API key required", ignoreCase = true)) {
            publishableOpenApiRestricted = true
          } else {
            openApiError = "HTTP ${resp.code}: $extracted"
          }
        }
      }
    } catch (e: Exception) {
      openApiError = e.message ?: "Unable to reach Supabase REST endpoint"
    }

    inspectDatabaseSchema()
    val currentSchema = schemaInfo

    val results = probeAllTablesForVerification(url, anonKey, bearer, currentSchema)
    if (publishableOpenApiRestricted && results.any { it.restHttpStatus in 200..299 || it.errorCode == "PGRST205" }) {
      openApiReachable = true
      openApiError = ""
    }

    var autoHealApplied = false
    var autoHealSummary = ""
    if (results.any { !it.isHealthy } && !isQuotaRestricted()) {
      val healRes = invokeAutoMigrateAndHealBlocking(reason = "schema_verification_audit", force = true)
      if (healRes.isSuccess) {
        val healReport = healRes.getOrThrow()
        autoHealApplied = true
        autoHealSummary = healReport.summary
        val refreshedSchema = schemaInfo
        val postHealBearer = resolveActiveUserAccessToken() ?: anonKey
        val postHealResults = probeAllTablesForVerification(url, anonKey, postHealBearer, refreshedSchema)
        val postMigrationNeeded = postHealResults.any { !it.isHealthy }
        return@withContext Result.success(
          LiveBackendVerificationReport(
            checkedAtMs = System.currentTimeMillis(),
            openApiReachable = openApiReachable,
            openApiError = openApiError,
            tableResults = postHealResults,
            realtimeConnected = realtimeConnected,
            realtimeChannels = realtimeChannels,
            migrationRequired = postMigrationNeeded,
            autoHealApplied = autoHealApplied,
            autoHealSummary = autoHealSummary
          )
        )
      }
    }

    val migrationNeeded = results.any { !it.isHealthy }
    Result.success(
      LiveBackendVerificationReport(
        checkedAtMs = System.currentTimeMillis(),
        openApiReachable = openApiReachable,
        openApiError = openApiError,
        tableResults = results,
        realtimeConnected = realtimeConnected,
        realtimeChannels = realtimeChannels,
        migrationRequired = migrationNeeded,
        autoHealApplied = autoHealApplied,
        autoHealSummary = autoHealSummary
      )
    )
  }

  private fun probeAllTablesForVerification(
    url: String,
    anonKey: String,
    bearer: String,
    currentSchema: SupabaseSchemaInfo
  ): List<TableVerificationResult> {
    val tablePairs = listOf(
      "products" to currentSchema.detectedProductsTable.ifBlank { "products" },
      "categories" to currentSchema.detectedCategoriesTable.ifBlank { "categories" },
      "banners" to currentSchema.detectedBannersTable.ifBlank { "banners" },
      "flash_sales" to currentSchema.detectedFlashSalesTable.ifBlank { "flash_sales" },
      "coupons" to currentSchema.detectedCouponsTable.ifBlank { "coupons" },
      "store_settings" to currentSchema.detectedSettingsTable.ifBlank { "store_settings" },
      "orders" to "orders",
      "order_items" to "order_items",
      "notifications" to "notifications",
      "return_exchange_requests" to "return_exchange_requests",
      "account_deletion_requests" to "account_deletion_requests",
      "product_reviews" to "product_reviews",
      "customer_profiles" to "customer_profiles"
    )

    val results = mutableListOf<TableVerificationResult>()
    for ((logicalKey, actualTable) in tablePairs) {
      val detectedCols = currentSchema.tableColumns[actualTable].orEmpty()
      val requiredCols = SupabaseMigrationSql.REQUIRED_TABLE_COLUMNS[logicalKey].orEmpty()
      var missingCols = if (detectedCols.isNotEmpty()) {
        requiredCols.filterNot { it in detectedCols }
      } else {
        emptyList()
      }

      try {
        val probeReq = Request.Builder()
          .url("$url/rest/v1/$actualTable?select=*&limit=20")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $bearer")
          .addHeader("Accept", "application/json")
          .build()

        httpClient.newCall(probeReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          when {
            resp.isSuccessful -> {
              if (detectedCols.isEmpty() && requiredCols.isNotEmpty()) {
                val colProbe = probeExistingColumnsBlocking(url, anonKey, bearer, actualTable, requiredCols)
                missingCols = colProbe.missingColumns
              }
              val rowCount = try {
                JSONArray(body).length()
              } catch (_: Exception) {
                0
              }
              results.add(
                TableVerificationResult(
                  tableName = actualTable,
                  existsInSchemaCache = true,
                  restHttpStatus = resp.code,
                  rlsReadable = true,
                  rowCountSampled = rowCount,
                  missingColumns = missingCols
                )
              )
            }

            resp.code == 404 || body.contains("PGRST205", ignoreCase = true) -> {
              results.add(
                TableVerificationResult(
                  tableName = actualTable,
                  existsInSchemaCache = false,
                  restHttpStatus = resp.code,
                  rlsReadable = false,
                  missingColumns = requiredCols,
                  errorCode = "PGRST205",
                  errorMessage = "Table 'public.$actualTable' missing from PostgREST schema cache (HTTP ${resp.code}). Auto-heal retries when server migration service is active."
                )
              )
            }

            resp.code == 401 || resp.code == 403 || body.contains("42501") -> {
              results.add(
                TableVerificationResult(
                  tableName = actualTable,
                  existsInSchemaCache = true,
                  restHttpStatus = resp.code,
                  rlsReadable = false,
                  missingColumns = missingCols,
                  errorCode = "RLS_DENIED",
                  errorMessage = "RLS / table GRANT blocked SELECT on '$actualTable' (HTTP ${resp.code})."
                )
              )
            }

            else -> {
              checkAndRecordQuotaRestriction(resp.code, body)
              results.add(
                TableVerificationResult(
                  tableName = actualTable,
                  existsInSchemaCache = resp.code != 404,
                  restHttpStatus = resp.code,
                  rlsReadable = false,
                  missingColumns = missingCols,
                  errorCode = "HTTP_${resp.code}",
                  errorMessage = extractPostgrestErrorMessage(body)
                )
              )
            }
          }
        }
      } catch (e: Exception) {
        results.add(
          TableVerificationResult(
            tableName = actualTable,
            existsInSchemaCache = false,
            restHttpStatus = 0,
            rlsReadable = false,
            errorCode = "NETWORK",
            errorMessage = e.message ?: "Network error"
          )
        )
      }
    }
    return results
  }

  /**
   * Fetches all products from the Supabase products table.
   */
  suspend fun fetchProducts(): Result<List<Product>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase credentials not configured. Please set SUPABASE_URL and SUPABASE_ANON_KEY."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedProductsTable.ifBlank { "products" }
    executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*").mapCatching { bodyStr ->
      val jsonArray = JSONArray(bodyStr)
      val productsList = mutableListOf<Product>()
      for (i in 0 until jsonArray.length()) {
        val obj = jsonArray.getJSONObject(i)
        val product = parseProductFromJson(obj)
        if (product != null) {
          productsList.add(product)
        }
      }
      Log.d(TAG, "Successfully fetched ${productsList.size} products from Supabase ($tableName)")
      productsList
    }
  }

  /**
   * Inserts or updates a product in the central Supabase products table so Website & all devices stay in sync.
   */
  suspend fun upsertProduct(product: Product): Result<Product> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase credentials not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedProductsTable.ifBlank { "products" }
    val remoteId = product.supabaseId.ifBlank { UUID.randomUUID().toString() }
    val knownCols = schemaInfo.detectedColumns.toSet()

    try {
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("name", product.name.trim())
        put("slug", product.slug.ifBlank { product.name.trim().lowercase(Locale.ROOT).replace("[^a-z0-9]+".toRegex(), "-") })
        put("description", product.description)
        put("short_description", product.shortDescription.ifBlank { product.description.take(140) })
        put("category_id", product.categoryId.ifBlank { "men" })
        put("subcategory_id", product.subcategoryId)
        put("brand", product.brand.ifBlank { "Arshad Collection" })
        put("sku", product.sku.ifBlank { "AC-${remoteId.take(6).uppercase(Locale.ROOT)}" })
        put("images", JSONArray(product.images))
        put("price", product.price)
        if (product.salePrice != null && product.salePrice > 0.0) {
          put("sale_price", product.salePrice)
        } else {
          put("sale_price", JSONObject.NULL)
        }
        if (product.costPrice != null) {
          put("cost_price", product.costPrice)
        } else {
          put("cost_price", JSONObject.NULL)
        }
        put("stock", product.stock)
        put("low_stock_threshold", product.lowStockThreshold)
        put("sizes", JSONArray(product.sizes))
        put("colors", JSONArray(product.colors))
        put("tags", JSONArray(product.tags))
        put("rating", product.rating.toDouble())
        put("review_count", product.reviewCount)
        put("is_featured", product.isFeatured)
        put("is_best_seller", product.isBestSeller)
        put("is_new_arrival", product.isNewArrival)
        put("is_active", product.isActive)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      val respRes = executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = true,
        protectedKeys = setOf("id", "name"),
        columnAliases = mapOf("sale_price" to "discount_price"),
        maxStrips = 16
      )
      respRes.fold(
        onSuccess = { bodyStr ->
          val parsed = try {
            val arr = JSONArray(bodyStr)
            if (arr.length() > 0) parseProductFromJson(arr.getJSONObject(0)) else null
          } catch (_: Exception) {
            null
          }
          val resolvedNumericId = if (product.id > 0L) product.id else stableNumericId(remoteId)
          Result.success(
            (parsed ?: product).copy(
              id = resolvedNumericId,
              supabaseId = parsed?.supabaseId?.ifBlank { remoteId } ?: remoteId
            )
          )
        },
        onFailure = { Result.failure(it) }
      )
    } catch (e: Exception) {
      Log.w(TAG, "Error upserting product to Supabase: ${e.message}")
      Result.failure(e)
    }
  }

  /**
   * Deletes a product from the central Supabase products table.
   */
  suspend fun deleteRemoteProduct(supabaseId: String, fallbackId: Long = 0L): Result<Boolean> =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
      }
      val targetId = supabaseId.ifBlank { if (fallbackId > 0L) fallbackId.toString() else "" }
      if (targetId.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("Missing remote product ID."))
      }
      val tableName = schemaInfo.detectedProductsTable.ifBlank { "products" }
      executePostgrestDeleteWithSelfHeal(
        tableName = tableName,
        matchColumn = "id",
        matchValue = targetId
      )
    }

  suspend fun updateRemoteProductStock(
    supabaseId: String,
    numericId: Long,
    newStock: Int
  ): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || isQuotaRestricted()) {
      return@withContext Result.success(false)
    }
    val targetId = supabaseId.ifBlank { if (numericId > 0L) numericId.toString() else "" }
    if (targetId.isBlank()) return@withContext Result.success(false)
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedProductsTable.ifBlank { "products" }

    try {
      val payload = JSONObject().apply {
        put("stock", newStock.coerceAtLeast(0))
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }
      val req = Request.Builder()
        .url("$url/rest/v1/$tableName?id=eq.${Uri.encode(targetId)}")
        .patch(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val err = if (resp.isSuccessful) "" else resp.body?.string().orEmpty()
        if (resp.isSuccessful) Result.success(true)
        else {
          checkAndRecordQuotaRestriction(resp.code, err)
          Result.failure(Exception("Stock update HTTP ${resp.code}: $err"))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /**
   * Fetches all categories from the Supabase categories table.
   */
  suspend fun fetchCategories(): Result<List<Category>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedCategoriesTable.ifBlank { "categories" }
    executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*").mapCatching { bodyStr ->
      val jsonArray = JSONArray(bodyStr)
      val categoryList = mutableListOf<Category>()
      for (i in 0 until jsonArray.length()) {
        val obj = jsonArray.getJSONObject(i)
        val cat = parseCategoryFromJson(obj)
        if (cat != null) {
          categoryList.add(cat)
        }
      }
      Log.d(TAG, "Fetched ${categoryList.size} categories from Supabase")
      categoryList
    }
  }

  suspend fun upsertCategory(category: Category): Result<Category> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedCategoriesTable.ifBlank { "categories" }
    val cleanId = category.id.trim().ifBlank { category.slug.trim() }

    try {
      val payload = JSONObject().apply {
        put("id", cleanId)
        put("name", category.name.trim())
        put("slug", category.slug.ifBlank { cleanId })
        put("image_url", category.imageResName)
        put("product_count", category.productCount)
        put("subcategories", JSONArray(category.subcategories))
        put("sort_order", category.sortOrder)
        put("is_active", category.isActive)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      val respRes = executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = true,
        protectedKeys = setOf("id", "name")
      )
      respRes.fold(
        onSuccess = { bodyStr ->
          val parsed = try {
            val arr = JSONArray(bodyStr)
            if (arr.length() > 0) parseCategoryFromJson(arr.getJSONObject(0)) else null
          } catch (_: Exception) {
            null
          }
          Result.success(parsed ?: category.copy(id = cleanId))
        },
        onFailure = { Result.failure(it) }
      )
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun deleteRemoteCategory(id: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || id.isBlank()) {
      return@withContext Result.success(false)
    }
    val tableName = schemaInfo.detectedCategoriesTable.ifBlank { "categories" }
    executePostgrestDeleteWithSelfHeal(
      tableName = tableName,
      matchColumn = "id",
      matchValue = id.trim()
    )
  }

  // --- Central Banners CRUD ---

  suspend fun fetchBanners(): Result<List<HomeBanner>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedBannersTable.ifBlank { "banners" }
    executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*").mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val banners = mutableListOf<HomeBanner>()
      for (i in 0 until arr.length()) {
        parseBannerFromJson(arr.getJSONObject(i))?.let { banners.add(it) }
      }
      banners.sortedBy { it.sortOrder }
    }
  }

  suspend fun upsertBanner(banner: HomeBanner): Result<HomeBanner> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedBannersTable.ifBlank { "banners" }
    val remoteId = banner.remoteId.ifBlank { UUID.randomUUID().toString() }

    try {
      val knownCols = schemaInfo.tableColumns[tableName].orEmpty().toSet()
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("title", banner.title.trim())
        put("subtitle", banner.subtitle.trim())
        put("button_text", banner.buttonText.ifBlank { "Shop Now" })
        put("target_category", banner.targetCategory.ifBlank { "men" })
        if (knownCols.isNotEmpty() && "image_res_name" in knownCols && "image_url" !in knownCols) {
          put("image_res_name", banner.imageResName.trim())
        } else {
          put("image_url", banner.imageResName.trim())
        }
        put("sort_order", banner.sortOrder)
        put("is_active", banner.isActive)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      val respRes = executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = true,
        protectedKeys = setOf("id", "title"),
        columnAliases = mapOf(
          "image_url" to "image_res_name",
          "button_text" to "cta_text",
          "target_category" to "link_url"
        )
      )
      respRes.fold(
        onSuccess = { bodyStr ->
          val parsed = try {
            val arr = JSONArray(bodyStr)
            if (arr.length() > 0) parseBannerFromJson(arr.getJSONObject(0)) else null
          } catch (_: Exception) {
            null
          }
          Result.success((parsed ?: banner).copy(remoteId = remoteId, id = if (banner.id > 0L) banner.id else stableNumericId(remoteId)))
        },
        onFailure = { Result.failure(it) }
      )
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun deleteRemoteBanner(remoteId: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || remoteId.isBlank()) {
      return@withContext Result.success(false)
    }
    val tableName = schemaInfo.detectedBannersTable.ifBlank { "banners" }
    executePostgrestDeleteWithSelfHeal(
      tableName = tableName,
      matchColumn = "id",
      matchValue = remoteId.trim()
    )
  }

  fun parseBannerFromJson(obj: JSONObject): HomeBanner? {
    return try {
      val remoteId = obj.optString("id").trim()
      val title = obj.optString("title").trim()
      if (remoteId.isBlank() || title.isBlank()) return null
      val img = obj.optString("image_url")
        .ifBlank { obj.optString("image_res_name") }
        .ifBlank { obj.optString("image") }
        .let { if (it.isNotBlank()) config.resolveImageUrl(it) else "" }
      HomeBanner(
        id = stableNumericId(remoteId),
        remoteId = remoteId,
        title = title,
        subtitle = obj.optString("subtitle"),
        buttonText = obj.optString("button_text")
          .ifBlank { obj.optString("cta_text") }
          .ifBlank { "Shop Now" },
        targetCategory = obj.optString("target_category")
          .ifBlank { obj.optString("link_url") }
          .ifBlank { "men" },
        imageResName = img,
        sortOrder = obj.optInt("sort_order", 0),
        isActive = obj.optBoolean("is_active", true),
        updatedAt = parseIsoTimestamp(obj.optString("updated_at"))
      )
    } catch (e: Exception) {
      Log.w(TAG, "Error parsing banner JSON: ${e.message}")
      null
    }
  }

  // --- Central Coupons CRUD ---

  suspend fun fetchCoupons(): Result<List<Coupon>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedCouponsTable.ifBlank { "coupons" }
    executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*").mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val list = mutableListOf<Coupon>()
      for (i in 0 until arr.length()) {
        parseCouponFromJson(arr.getJSONObject(i))?.let { list.add(it) }
      }
      list
    }
  }

  suspend fun upsertCoupon(coupon: Coupon): Result<Coupon> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedCouponsTable.ifBlank { "coupons" }
    val cleanCode = coupon.code.trim().uppercase(Locale.ROOT)
    try {
      val payload = JSONObject().apply {
        put("code", cleanCode)
        put("discount_type", coupon.discountType.name)
        put("discount_value", coupon.discountValue)
        put("min_order_amount", coupon.minOrderAmount)
        put("max_discount", coupon.maxDiscount)
        put("expiry_date", coupon.expiryDate)
        put("usage_limit", coupon.usageLimit)
        put("is_active", coupon.isActive)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "code",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("code")
      ).map { coupon.copy(code = cleanCode) }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun deleteRemoteCoupon(code: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || code.isBlank()) {
      return@withContext Result.success(false)
    }
    val tableName = schemaInfo.detectedCouponsTable.ifBlank { "coupons" }
    executePostgrestDeleteWithSelfHeal(
      tableName = tableName,
      matchColumn = "code",
      matchValue = code.trim().uppercase(Locale.ROOT)
    )
  }

  fun parseCouponFromJson(obj: JSONObject): Coupon? {
    return try {
      val code = obj.optString("code").trim().uppercase(Locale.ROOT)
      if (code.isBlank()) return null
      val typeStr = obj.optString("discount_type", "PERCENTAGE").uppercase(Locale.ROOT)
      val type = if (typeStr == "FIXED" || typeStr == "FLAT") DiscountType.FIXED else DiscountType.PERCENTAGE
      val fallbackExpiry = obj.optString("expires_at").let { iso ->
        if (iso.isBlank()) "" else formatDateFromIsoOrRaw(iso)
      }
      Coupon(
        code = code,
        discountType = type,
        discountValue = obj.optDouble("discount_value", 0.0),
        minOrderAmount = obj.optDouble("min_order_amount", 0.0),
        maxDiscount = obj.optDouble("max_discount", 0.0),
        expiryDate = obj.optString("expiry_date").ifBlank { fallbackExpiry }.ifBlank { "31 Dec 2026" },
        usageLimit = obj.optInt("usage_limit", 100),
        isActive = obj.optBoolean("is_active", true)
      )
    } catch (e: Exception) {
      null
    }
  }

  private fun formatDateFromIsoOrRaw(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    return try {
      val inFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
      }
      val outFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)
      val date = inFmt.parse(trimmed.take(19))
      if (date != null) outFmt.format(date) else trimmed
    } catch (_: Exception) {
      trimmed
    }
  }

  // --- Central Store & Delivery Settings CRUD ---

  suspend fun fetchStoreSettings(): Result<AppSettings?> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedSettingsTable.ifBlank { "store_settings" }
    val primaryRes = executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*&limit=1")
    if (primaryRes.isSuccess) {
      return@withContext primaryRes.mapCatching { bodyStr ->
        val arr = JSONArray(bodyStr)
        if (arr.length() == 0) null else parseStoreSettingsFromJson(arr.getJSONObject(0))
      }
    }
    val primaryErr = primaryRes.exceptionOrNull()
    if (primaryErr is SupabaseTableMissingException && tableName != "site_settings") {
      val fallbackRes = executePostgrestGetWithSelfHeal(tableName = "site_settings", queryParams = "key=eq.general&select=*&limit=1")
      if (fallbackRes.isSuccess) {
        return@withContext fallbackRes.mapCatching { bodyStr ->
          val arr = JSONArray(bodyStr)
          if (arr.length() == 0) null else {
            val row = arr.getJSONObject(0)
            val valObj = row.optJSONObject("value") ?: try {
              val raw = row.optString("value")
              if (raw.startsWith("{")) JSONObject(raw) else JSONObject()
            } catch (_: Exception) {
              JSONObject()
            }
            val merged = JSONObject(valObj.toString()).apply {
              if (!has("whatsapp_number") && has("whatsapp")) put("whatsapp_number", optString("whatsapp"))
              if (!has("support_email") && has("email")) put("support_email", optString("email"))
              if (!has("store_location") && has("address")) put("store_location", optString("address"))
              if (!has("updated_at") && row.has("updated_at")) put("updated_at", row.optString("updated_at"))
            }
            parseStoreSettingsFromJson(merged)
          }
        }
      }
    }
    Result.failure(primaryErr ?: Exception("Failed to fetch store settings"))
  }

  suspend fun upsertStoreSettings(settings: AppSettings): Result<AppSettings> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedSettingsTable.ifBlank { "store_settings" }
    val now = System.currentTimeMillis()
    try {
      val corePayload = JSONObject().apply {
        put("id", 1)
        put("whatsapp_number", settings.whatsappNumber)
        put("support_email", settings.supportEmail)
        put("currency_symbol", settings.currencySymbol)
        put("default_delivery_fee", settings.defaultDeliveryFee)
        put("free_delivery_threshold", settings.freeDeliveryThreshold)
        put("is_free_delivery_enabled", settings.isFreeDeliveryEnabled)
        put("free_delivery_progress_message", settings.freeDeliveryProgressMessage)
        put("free_delivery_unlocked_message", settings.freeDeliveryUnlockedMessage)
        put("is_maintenance_mode", settings.isMaintenanceMode)
        put("about_text", settings.aboutText)
        put("tagline", settings.tagline)
        put("owner_name", settings.ownerName)
        put("store_location", settings.storeLocation)
        put("website_url", settings.websiteUrl)
        put("updated_at", formatIsoTimestamp(now))
      }
      val fullPayload = JSONObject(corePayload.toString()).apply {
        put("is_cod_enabled", settings.isCodEnabled)
        put("is_bank_transfer_enabled", settings.isBankTransferEnabled)
        put("is_jazzcash_enabled", settings.isJazzCashEnabled)
        put("is_easypaisa_enabled", settings.isEasyPaisaEnabled)
        put("bank_name", settings.bankName)
        put("bank_account_title", settings.bankAccountTitle)
        put("bank_account_number", settings.bankAccountNumber)
        put("bank_iban", settings.bankIban)
        put("jazzcash_number", settings.jazzCashNumber)
        put("jazzcash_account_title", settings.jazzCashAccountTitle)
        put("easypaisa_number", settings.easyPaisaNumber)
        put("easypaisa_account_title", settings.easyPaisaAccountTitle)
        put("payment_instructions", settings.paymentInstructions)
      }

      executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "id",
        payload = fullPayload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("id")
      ).map { settings.copy(updatedAt = now) }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  fun parseStoreSettingsFromJson(obj: JSONObject): AppSettings? {
    return try {
      val updatedMs = obj.optLong("updated_at_ms", 0L).let {
        if (it > 0L) it else parseIsoTimestamp(obj.optString("updated_at"))
      }
      AppSettings(
        whatsappNumber = obj.optString("whatsapp_number").ifBlank { "03413399629" },
        supportEmail = obj.optString("support_email").ifBlank { "info@arshadcollection.store" },
        currencySymbol = obj.optString("currency_symbol").ifBlank { "PKR" },
        defaultDeliveryFee = obj.optDouble("default_delivery_fee", 200.0),
        freeDeliveryThreshold = obj.optDouble("free_delivery_threshold", 3000.0),
        isFreeDeliveryEnabled = obj.optBoolean("is_free_delivery_enabled", true),
        freeDeliveryProgressMessage = obj.optString("free_delivery_progress_message")
          .ifBlank { DeliveryCalculator.DEFAULT_PROGRESS_MESSAGE },
        freeDeliveryUnlockedMessage = obj.optString("free_delivery_unlocked_message")
          .ifBlank { DeliveryCalculator.DEFAULT_UNLOCKED_MESSAGE },
        isMaintenanceMode = obj.optBoolean("is_maintenance_mode", false),
        aboutText = obj.optString("about_text").ifBlank { AppSettings().aboutText },
        tagline = obj.optString("tagline").ifBlank { "Style • Quality • Trust" },
        ownerName = obj.optString("owner_name").ifBlank { "Arshad Ahmed" },
        storeLocation = obj.optString("store_location").ifBlank { "Mithi, Tharparkar, Sindh, Pakistan" },
        websiteUrl = obj.optString("website_url").ifBlank { "https://www.arshadcollection.store" },
        isCodEnabled = obj.optBoolean("is_cod_enabled", true),
        isBankTransferEnabled = obj.optBoolean("is_bank_transfer_enabled", true),
        isJazzCashEnabled = obj.optBoolean("is_jazzcash_enabled", true),
        isEasyPaisaEnabled = obj.optBoolean("is_easypaisa_enabled", true),
        bankName = obj.optString("bank_name").ifBlank { "Meezan Bank / HBL / UBL" },
        bankAccountTitle = obj.optString("bank_account_title").ifBlank { "Arshad Collection" },
        bankAccountNumber = obj.optString("bank_account_number"),
        bankIban = obj.optString("bank_iban"),
        jazzCashNumber = obj.optString("jazzcash_number").ifBlank { "0341-3399629" },
        jazzCashAccountTitle = obj.optString("jazzcash_account_title").ifBlank { "Arshad Collection" },
        easyPaisaNumber = obj.optString("easypaisa_number").ifBlank { "0341-3399629" },
        easyPaisaAccountTitle = obj.optString("easypaisa_account_title").ifBlank { "Arshad Collection" },
        paymentInstructions = obj.optString("payment_instructions")
          .ifBlank { "WhatsApp payment screenshot for instant verification." },
        updatedAt = updatedMs
      )
    } catch (e: Exception) {
      null
    }
  }

  private fun orderItemsToJsonArray(items: List<OrderItem>): JSONArray {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(JSONObject().apply {
        put("product_id", item.productId)
        put("product_name", item.productName)
        put("sku", item.sku)
        put("size", item.size)
        put("color", item.color)
        put("quantity", item.quantity)
        put("unit_price", item.unitPrice)
        put("image_res_name", item.imageResName)
      })
    }
    return arr
  }

  private fun shipmentHistoryToJsonArray(history: List<ShipmentCheckpoint>): JSONArray {
    val arr = JSONArray()
    history.forEach { cp ->
      arr.put(JSONObject().apply {
        put("id", cp.id)
        put("order_id", cp.orderId)
        put("status", cp.status.name)
        put("location", cp.location)
        put("district", cp.district)
        put("taluka", cp.taluka)
        put("village", cp.village)
        put("next_destination", cp.nextDestination)
        put("date", cp.date)
        put("time", cp.time)
        put("notes", cp.notes)
        put("timestamp", cp.timestamp)
      })
    }
    return arr
  }

  /**
   * Persists an order to the Supabase orders table (and order_items table).
   */
  suspend fun saveOrder(order: CustomerOrder): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey

    try {
      val basePayload = JSONObject().apply {
        put("order_number", order.orderNumber)
        put("customer_name", order.customerName)
        put("customer_email", order.email.ifBlank { "guest@arshadcollection.store" })
        put("customer_phone", order.phone)
        put("shipping_address", order.shippingAddress)
        put("city", order.city)
        put("notes", order.notes.ifBlank { order.deliveryInstructions })
        put("total", order.total)
        put("subtotal", order.subtotal)
        put("status", order.orderStatus.name.lowercase(Locale.ROOT))
        put("order_source", order.orderSource)
        put("payment_method", order.paymentMethod)
        put("payment_status", order.paymentStatus)
        put("courier", order.courier)
        put("tracking_number", order.trackingNumber)
      }
      val fullPayload = JSONObject(basePayload.toString()).apply {
        put("user_id", order.userId.ifBlank { "guest_user" })
        put("area", order.area)
        put("postal_code", order.postalCode)
        put("delivery_instructions", order.deliveryInstructions)
        put("discount", order.discount)
        put("delivery_fee", order.deliveryFee)
        put("coupon_code", order.couponCode)
        put("items_json", orderItemsToJsonArray(order.items))
        put("tracking_url", order.trackingUrl)
        put("current_location", order.currentLocation)
        put("next_destination", order.nextDestination)
        put("location_details", order.locationDetails)
        put("shipment_notes", order.shipmentNotes)
        put("estimated_delivery_date", order.estimatedDeliveryDate)
        put("shipment_history_json", shipmentHistoryToJsonArray(order.shipmentHistory))
      }

      val saveRes = executePostgrestUpsertWithSchemaFallback(
        tableName = "orders",
        onConflictColumn = "order_number",
        payload = fullPayload,
        bearer = bearer,
        preferReturnRepresentation = true,
        protectedKeys = setOf("order_number", "customer_name", "total"),
        maxStrips = 22
      )

      var insertedRemoteOrderId: String? = null
      saveRes.fold(
        onSuccess = { bodyStr ->
          Log.d(TAG, "Order #${order.orderNumber} successfully saved to Supabase: $bodyStr")
          try {
            val jsonArr = JSONArray(bodyStr)
            if (jsonArr.length() > 0) {
              val insertedOrderObj = jsonArr.getJSONObject(0)
              val orderId = insertedOrderObj.opt("id")
              if (orderId != null && orderId.toString().isNotBlank() && orderId.toString() != "null") {
                insertedRemoteOrderId = orderId.toString()
                val fullItemsArr = JSONArray()
                val minItemsArr = JSONArray()
                for (item in order.items) {
                  fullItemsArr.put(JSONObject().apply {
                    put("order_id", orderId)
                    put("order_number", order.orderNumber)
                    put("product_id", item.productId)
                    put("product_name", item.productName)
                    put("sku", item.sku)
                    put("size", item.size)
                    put("color", item.color)
                    put("unit_price", item.unitPrice)
                    put("quantity", item.quantity)
                    put("image_res_name", item.imageResName)
                  })
                  minItemsArr.put(JSONObject().apply {
                    put("order_id", orderId)
                    put("product_id", item.productId)
                    put("product_name", item.productName)
                    put("unit_price", item.unitPrice)
                    put("quantity", item.quantity)
                  })
                }
                if (fullItemsArr.length() > 0) {
                  val activeToken = resolveActiveUserAccessToken() ?: anonKey
                  fun buildItemsReq(arr: JSONArray) = Request.Builder()
                    .url("$url/rest/v1/order_items")
                    .post(arr.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .addHeader("Content-Type", "application/json")
                    .addHeader("apikey", anonKey)
                    .addHeader("Authorization", "Bearer $activeToken")
                    .build()
                  val itemsResp = httpClient.newCall(buildItemsReq(fullItemsArr)).execute()
                  if (!itemsResp.isSuccessful && itemsResp.code == 400) {
                    itemsResp.close()
                    httpClient.newCall(buildItemsReq(minItemsArr)).execute().close()
                  } else {
                    itemsResp.close()
                  }
                }
              }
            }
          } catch (e: Exception) {
            Log.w(TAG, "Order items sync notice: ${e.message}")
          }
          Result.success(insertedRemoteOrderId ?: order.orderNumber)
        },
        onFailure = { err ->
          Log.w(TAG, "Supabase saveOrder failed: ${err.message}")
          Result.failure(err)
        }
      )
    } catch (e: Exception) {
      Log.e(TAG, "Exception saving order to Supabase", e)
      Result.failure(e)
    }
  }

  /**
   * Updates an existing order in Supabase by matching order_number.
   */
  suspend fun updateOrder(order: CustomerOrder): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey

    try {
      val payload = JSONObject().apply {
        put("customer_name", order.customerName)
        put("customer_email", order.email.ifBlank { "guest@arshadcollection.store" })
        put("customer_phone", order.phone)
        put("shipping_address", order.shippingAddress)
        put("city", order.city)
        put("notes", order.notes.ifBlank { order.deliveryInstructions })
        put("total", order.total)
        put("subtotal", order.subtotal)
        put("status", order.orderStatus.name.lowercase(Locale.ROOT))
        put("order_source", order.orderSource)
        put("payment_method", order.paymentMethod)
        put("payment_status", order.paymentStatus)
        put("courier", order.courier)
        put("tracking_number", order.trackingNumber)
        put("area", order.area)
        put("postal_code", order.postalCode)
        put("delivery_instructions", order.deliveryInstructions)
        put("discount", order.discount)
        put("delivery_fee", order.deliveryFee)
        put("coupon_code", order.couponCode)
        put("items_json", orderItemsToJsonArray(order.items))
        put("tracking_url", order.trackingUrl)
        put("current_location", order.currentLocation)
        put("next_destination", order.nextDestination)
        put("location_details", order.locationDetails)
        put("shipment_notes", order.shipmentNotes)
        put("estimated_delivery_date", order.estimatedDeliveryDate)
        put("shipment_history_json", shipmentHistoryToJsonArray(order.shipmentHistory))
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      executePostgrestPatchWithSchemaFallback(
        tableName = "orders",
        matchColumn = "order_number",
        matchValue = order.orderNumber,
        payload = payload,
        bearer = bearer,
        protectedKeys = setOf("status"),
        maxStrips = 22
      ).map {
        Log.d(TAG, "Order #${order.orderNumber} successfully updated in Supabase")
        order.orderNumber
      }
    } catch (e: Exception) {
      Log.e(TAG, "Exception updating order in Supabase", e)
      Result.failure(e)
    }
  }

  /**
   * Fetches all live orders from Supabase (combining website & app submissions).
   */
  suspend fun fetchOrders(): Result<List<CustomerOrder>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }

    try {
      val res = executePostgrestGetWithSelfHeal(
        tableName = "orders",
        queryParams = "select=*&order=created_at.desc"
      )
      if (res.isFailure) {
        return@withContext Result.failure(res.exceptionOrNull() ?: Exception("Failed to fetch orders"))
      }

      val bodyStr = res.getOrThrow()
      val jsonArray = JSONArray(bodyStr)
      val orderList = mutableListOf<CustomerOrder>()

      for (i in 0 until jsonArray.length()) {
        val obj = jsonArray.getJSONObject(i)
        val orderNum = obj.optString("order_number").ifBlank {
          obj.optString("id", "AC-ORD-${1000 + i}")
        }
        val statusStr = obj.optString("status", "pending")
        val parsedStatus = when (statusStr.lowercase(Locale.ROOT)) {
          "delivered" -> OrderStatus.DELIVERED
          "shipped" -> OrderStatus.SHIPPED
          "in_transit", "in transit" -> OrderStatus.IN_TRANSIT
          "out_for_delivery", "out for delivery" -> OrderStatus.OUT_FOR_DELIVERY
          "packed" -> OrderStatus.PACKED
          "processing" -> OrderStatus.PROCESSING
          "confirmed" -> OrderStatus.CONFIRMED
          "cancelled" -> OrderStatus.CANCELLED
          "returned" -> OrderStatus.RETURNED
          "failed_delivery", "failed delivery" -> OrderStatus.FAILED_DELIVERY
          else -> OrderStatus.PENDING
        }

        val rawSource = obj.optString("order_source", "")
        val source = when {
          rawSource.contains("web", ignoreCase = true) -> "Website"
          rawSource.contains("app", ignoreCase = true) -> "Android App"
          rawSource.isNotBlank() -> rawSource
          else -> "Website"
        }

        val createdStr = obj.optString("created_at")
        val timestamp = parseIsoTimestamp(createdStr)

        val totalAmount = obj.optDouble("total", obj.optDouble("total_amount", 0.0))
        val subtotalAmount = obj.optDouble("subtotal", totalAmount)

        val parsedItems = mutableListOf<OrderItem>()
        val rawItemsArr = obj.optJSONArray("order_items") ?: obj.optJSONArray("items") ?: obj.optJSONArray("items_json")
        val resolvedArr = rawItemsArr ?: run {
          val str = obj.optString("items_json").ifBlank { obj.optString("items") }
          if (str.startsWith("[")) try { JSONArray(str) } catch (_: Exception) { null } else null
        }
        if (resolvedArr != null) {
          for (j in 0 until resolvedArr.length()) {
            val itObj = resolvedArr.optJSONObject(j) ?: continue
            parsedItems.add(
              OrderItem(
                productId = itObj.optLong("product_id", itObj.optLong("productId", 0L)),
                productName = itObj.optString("product_name").ifBlank { itObj.optString("productName", "Product") },
                sku = itObj.optString("sku", ""),
                size = itObj.optString("size").ifBlank { itObj.optString("selectedSize", "") },
                color = itObj.optString("color").ifBlank { itObj.optString("selectedColor", "") },
                quantity = itObj.optInt("quantity", 1),
                unitPrice = itObj.optDouble("unit_price", itObj.optDouble("price", 0.0)),
                imageResName = itObj.optString("image_res_name").ifBlank { itObj.optString("imageResName", "") }
              )
            )
          }
        }

        val parsedHistory = mutableListOf<ShipmentCheckpoint>()
        val rawHistoryArr = obj.optJSONArray("shipment_history_json") ?: run {
          val str = obj.optString("shipment_history_json")
          if (str.startsWith("[")) try { JSONArray(str) } catch (_: Exception) { null } else null
        }
        if (rawHistoryArr != null) {
          for (h in 0 until rawHistoryArr.length()) {
            val cpObj = rawHistoryArr.optJSONObject(h) ?: continue
            val cpStatus = try {
              OrderStatus.valueOf(cpObj.optString("status", "IN_TRANSIT").uppercase(Locale.ROOT))
            } catch (_: Exception) {
              OrderStatus.IN_TRANSIT
            }
            parsedHistory.add(
              ShipmentCheckpoint(
                id = cpObj.optString("id").ifBlank { UUID.randomUUID().toString() },
                orderId = cpObj.optLong("order_id", 0L),
                status = cpStatus,
                location = cpObj.optString("location"),
                district = cpObj.optString("district"),
                taluka = cpObj.optString("taluka"),
                village = cpObj.optString("village"),
                nextDestination = cpObj.optString("next_destination"),
                date = cpObj.optString("date"),
                time = cpObj.optString("time"),
                notes = cpObj.optString("notes"),
                timestamp = cpObj.optLong("timestamp", System.currentTimeMillis())
              )
            )
          }
        }

        orderList.add(
          CustomerOrder(
            id = obj.optLong("id", (i + 1).toLong()),
            orderNumber = orderNum,
            userId = obj.optString("user_id").ifBlank { "guest_user" },
            customerName = obj.optString("customer_name").ifBlank { "Valued Customer" },
            phone = obj.optString("customer_phone").ifBlank { obj.optString("phone", "03000000000") },
            email = obj.optString("customer_email").ifBlank { obj.optString("email", "") },
            shippingAddress = obj.optString("shipping_address").ifBlank { "Address provided on delivery" },
            city = obj.optString("city").ifBlank { "Pakistan" },
            area = obj.optString("area", ""),
            postalCode = obj.optString("postal_code", ""),
            deliveryInstructions = obj.optString("delivery_instructions", ""),
            items = parsedItems,
            subtotal = subtotalAmount,
            discount = obj.optDouble("discount", 0.0),
            deliveryFee = obj.optDouble("delivery_fee", 200.0),
            total = totalAmount,
            couponCode = obj.optString("coupon_code", ""),
            paymentMethod = obj.optString("payment_method").ifBlank { "Cash on Delivery" },
            paymentStatus = obj.optString("payment_status").ifBlank { "Pending" },
            orderStatus = parsedStatus,
            trackingNumber = obj.optString("tracking_number", ""),
            courier = obj.optString("courier", ""),
            trackingUrl = obj.optString("tracking_url", ""),
            notes = obj.optString("notes", ""),
            currentLocation = obj.optString("current_location", ""),
            nextDestination = obj.optString("next_destination", ""),
            locationDetails = obj.optString("location_details", ""),
            shipmentNotes = obj.optString("shipment_notes", ""),
            estimatedDeliveryDate = obj.optString("estimated_delivery_date", ""),
            shipmentHistory = parsedHistory,
            orderSource = source,
            createdAt = timestamp
          )
        )
      }
      Result.success(orderList)
    } catch (e: Exception) {
      Log.e(TAG, "Error fetching orders from Supabase", e)
      Result.failure(e)
    }
  }

  private fun parseIsoTimestamp(isoString: String): Long {
    if (isoString.isBlank()) return System.currentTimeMillis()
    return try {
      val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
      }
      val clean = isoString.take(19)
      format.parse(clean)?.time ?: System.currentTimeMillis()
    } catch (_: Exception) {
      System.currentTimeMillis()
    }
  }

  /**
   * Deletes an order from Supabase by order_number.
   */
  suspend fun deleteOrder(orderNumber: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    executePostgrestDeleteWithSelfHeal(
      tableName = "orders",
      matchColumn = "order_number",
      matchValue = orderNumber.trim()
    )
  }

  /**
   * Uploads raw binary image bytes to Supabase Storage bucket.
   * If successful, returns the public HTTPS URL for the uploaded object.
   */
  suspend fun uploadStorageFile(
    bucket: String,
    path: String,
    bytes: ByteArray,
    mimeType: String = "image/jpeg"
  ): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    val baseUrl = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val cleanPath = path.trimStart('/')

    fun executeUploadToBucket(targetBucket: String): Pair<Boolean, Pair<Int, String>> {
      val uploadUrl = "$baseUrl/storage/v1/object/$targetBucket/$cleanPath"
      val mediaType = mimeType.toMediaType()
      val requestBody = bytes.toRequestBody(mediaType)
      val request = Request.Builder()
        .url(uploadUrl)
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .addHeader("x-upsert", "true")
        .post(requestBody)
        .build()
      return httpClient.newCall(request).execute().use { response ->
        val err = if (response.isSuccessful) "" else response.body?.string().orEmpty()
        response.isSuccessful to (response.code to err)
      }
    }

    try {
      val (ok, codeErr) = executeUploadToBucket(bucket)
      if (ok) {
        Result.success("$baseUrl/storage/v1/object/public/$bucket/$cleanPath")
      } else {
        val (code, err) = codeErr
        if (code in listOf(400, 404) && err.contains("Bucket not found", ignoreCase = true) && bucket != "product-images") {
          val (fallbackOk, fallbackCodeErr) = executeUploadToBucket("product-images")
          if (fallbackOk) {
            return@withContext Result.success("$baseUrl/storage/v1/object/public/product-images/$cleanPath")
          }
          val (fbCode, fbErr) = fallbackCodeErr
          Log.e(TAG, "Storage fallback upload failed: HTTP $fbCode $fbErr")
          return@withContext Result.failure(Exception("Supabase storage error HTTP $fbCode: $fbErr"))
        }
        Log.e(TAG, "Storage upload failed: HTTP $code $err")
        Result.failure(Exception("Supabase storage error HTTP $code: $err"))
      }
    } catch (e: Exception) {
      Log.e(TAG, "Storage upload exception", e)
      Result.failure(e)
    }
  }

  /**
   * Deletes an object from Supabase Storage bucket.
   */
  suspend fun deleteStorageFile(
    bucket: String,
    path: String
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.success(Unit)
    }
    val baseUrl = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val cleanPath = path.trimStart('/')
    val deleteUrl = "$baseUrl/storage/v1/object/$bucket/$cleanPath"

    try {
      val request = Request.Builder()
        .url(deleteUrl)
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .delete()
        .build()

      httpClient.newCall(request).execute().use { response ->
        if (response.isSuccessful) {
          Result.success(Unit)
        } else {
          Result.failure(Exception("Supabase storage delete HTTP ${response.code}"))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /**
   * Securely registers or updates the Android device's FCM token and session ownership
   * in Supabase `device_tokens` table (supports both guest users and logged-in customers).
   */
  suspend fun upsertDeviceToken(registration: DeviceTokenRegistration): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    if (registration.deviceId.isBlank()) {
      return@withContext Result.failure(IllegalArgumentException("Missing deviceId"))
    }

    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey

    try {
      val payload = JSONObject().apply {
        put("device_id", registration.deviceId)
        put("fcm_token", registration.fcmToken)
        put("user_uid", registration.userUid.ifBlank { "guest_user" })
        put("is_guest", registration.isGuest)
        put("role", registration.role.lowercase(Locale.ROOT).ifBlank { if (registration.isGuest) "guest" else "customer" })
        put("notifications_enabled", registration.notificationsEnabled)
        put("platform", registration.platform)
        put("app_version", registration.appVersion)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }

      val requestBody = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
      val request = Request.Builder()
        .url("$url/rest/v1/device_tokens?on_conflict=device_id")
        .post(requestBody)
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
        .build()

      httpClient.newCall(request).execute().use { response ->
        val errBody = if (response.isSuccessful) "" else response.body?.string().orEmpty()
        if (response.isSuccessful) {
          Log.d(
            TAG,
            "Synced device token registration (device=${registration.deviceId.take(8)}..., guest=${registration.isGuest}, enabled=${registration.notificationsEnabled}, hasToken=${registration.fcmToken.isNotBlank()})"
          )
          Result.success(true)
        } else {
          checkAndRecordQuotaRestriction(response.code, errBody)
          Log.w(TAG, "Device token upsert HTTP ${response.code}: $errBody")
          Result.failure(Exception("Supabase device_tokens HTTP ${response.code}: $errBody"))
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Device token upsert notice: ${e.message}")
      Result.failure(e)
    }
  }

  /**
   * Fetches the count of active push-enabled customer devices via a secure RPC
   * (`get_registered_device_count`) without exposing raw FCM tokens to clients.
   */
  suspend fun fetchRegisteredDeviceCount(): Result<Int> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || isQuotaRestricted()) {
      return@withContext Result.failure(IllegalStateException("Supabase unavailable"))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    try {
      val request = Request.Builder()
        .url("$url/rest/v1/rpc/get_registered_device_count")
        .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearer")
        .build()

      httpClient.newCall(request).execute().use { response ->
        val bodyStr = response.body?.string().orEmpty().trim()
        if (response.isSuccessful) {
          val count = bodyStr.toIntOrNull() ?: JSONObject(bodyStr).optInt("count", 0)
          Result.success(count)
        } else {
          checkAndRecordQuotaRestriction(response.code, bodyStr)
          Result.failure(Exception("Device count RPC HTTP ${response.code}: $bodyStr"))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  /**
   * Persists an Admin broadcast notification in Supabase `notifications` table (triggering Realtime sync)
   * AND dispatches FCM push messages to all registered customer devices via the `send-push-notification` Edge Function.
   */
  suspend fun publishNotification(notification: RemoteNotificationRecord): Result<BroadcastDispatchResult> =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
      }

      val url = config.getSupabaseUrl()
      val anonKey = config.getAnonKey()
      val bearer = resolveActiveUserAccessToken() ?: anonKey
      val remoteId = notification.id.ifBlank { UUID.randomUUID().toString() }
      val dedupKey = notification.dedupKey.ifBlank { "notif_$remoteId" }

      var savedToSupabase = false
      var fcmDispatched = false
      var recipientCount = 0
      val detailsList = mutableListOf<String>()

      // 1. Insert into `notifications` table for Realtime & Pull Sync across all customer apps
      try {
        val dbPayload = JSONObject().apply {
          put("id", remoteId)
          put("dedup_key", dedupKey)
          put("title", notification.title)
          put("message", notification.message)
          put("type", notification.type)
          put("image_url", notification.imageUrl)
          put("action_link", notification.actionLink)
          put("product_id", notification.productId)
          put("product_supabase_id", notification.productSupabaseId)
          put("order_number", notification.orderNumber)
          put("target_audience", notification.targetAudience)
          put("sender_device_id", notification.senderDeviceId)
          put("delivery_status", "SENT")
        }

        val dbRes = executePostgrestUpsertWithSchemaFallback(
          tableName = "notifications",
          onConflictColumn = "id",
          payload = dbPayload,
          bearer = bearer,
          preferReturnRepresentation = false,
          protectedKeys = setOf("id", "title"),
          columnAliases = mapOf("message" to "body"),
          maxStrips = 12
        )
        if (dbRes.isSuccess) {
          savedToSupabase = true
          Log.d(TAG, "Published notification '$remoteId' to Supabase notifications table")
        } else {
          val errMsg = dbRes.exceptionOrNull()?.message ?: "Unknown notifications upsert failure"
          detailsList.add(errMsg)
          Log.w(TAG, "Supabase notifications upsert failed: $errMsg")
        }
      } catch (e: Exception) {
        detailsList.add("DB error: ${e.message}")
        Log.w(TAG, "Failed inserting notification into Supabase", e)
      }

      // 2. Invoke `send-push-notification` Edge Function to deliver FCM pushes to all registered devices (foreground, background, closed)
      try {
        val topic = when (notification.type.uppercase(Locale.ROOT)) {
          "NEW_PRODUCT" -> "new_products"
          "PRODUCT_UPDATE" -> "product_updates"
          else -> "announcements"
        }
        val fnPayload = JSONObject().apply {
          put("notification_id", remoteId)
          put("dedup_key", dedupKey)
          put("title", notification.title)
          put("message", notification.message)
          put("type", notification.type)
          put("image_url", notification.imageUrl)
          put("action_link", notification.actionLink)
          put("product_id", notification.productId)
          put("product_supabase_id", notification.productSupabaseId)
          put("order_number", notification.orderNumber)
          put("topic", topic)
          put("target_audience", notification.targetAudience)
          put("sender_device_id", notification.senderDeviceId)
        }

        val fnReq = Request.Builder()
          .url("$url/functions/v1/send-push-notification")
          .post(fnPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $bearer")
          .build()

        httpClient.newCall(fnReq).execute().use { resp ->
          val bodyStr = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            fcmDispatched = true
            try {
              val json = JSONObject(bodyStr)
              recipientCount = json.optInt("sent_count", json.optInt("recipient_count", 0))
            } catch (_: Exception) {}
            Log.d(TAG, "Edge Function send-push-notification succeeded (sent=$recipientCount)")
          } else {
            detailsList.add("FCM Edge HTTP ${resp.code}: $bodyStr")
            Log.w(TAG, "Edge Function send-push-notification HTTP ${resp.code}: $bodyStr")
          }
        }
      } catch (e: Exception) {
        detailsList.add("FCM Edge error: ${e.message}")
        Log.w(TAG, "Edge Function send-push-notification invocation error: ${e.message}")
      }

      val status = when {
        fcmDispatched -> "DELIVERED"
        savedToSupabase -> "SENT"
        else -> "LOCAL_ONLY"
      }

      Result.success(
        BroadcastDispatchResult(
          remoteId = remoteId,
          dedupKey = dedupKey,
          savedToSupabase = savedToSupabase,
          fcmDispatched = fcmDispatched,
          recipientCount = recipientCount,
          deliveryStatus = status,
          details = detailsList.joinToString(" | ")
        )
      )
    }

  /**
   * Fetches latest broadcast notifications from Supabase so customers receive any missed alerts on launch/resume.
   */
  suspend fun fetchNotifications(limit: Int = 50): Result<List<RemoteNotificationRecord>> =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
      }
      if (isQuotaRestricted()) {
        return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
      }
      executePostgrestGetWithSelfHeal(
        tableName = "notifications",
        queryParams = "select=*&order=created_at.desc&limit=$limit"
      ).mapCatching { bodyStr ->
        val arr = JSONArray(bodyStr)
        val list = mutableListOf<RemoteNotificationRecord>()
        for (i in 0 until arr.length()) {
          val item = parseNotificationFromJson(arr.getJSONObject(i))
          if (item != null) list.add(item)
        }
        list
      }
    }

  suspend fun deleteRemoteNotification(remoteId: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || remoteId.isBlank()) {
      return@withContext Result.success(false)
    }
    executePostgrestDeleteWithSelfHeal(
      tableName = "notifications",
      matchColumn = "id",
      matchValue = remoteId.trim()
    )
  }

  fun parseNotificationFromJson(obj: JSONObject): RemoteNotificationRecord? {
    return try {
      val title = obj.optString("title").trim()
      val message = obj.optString("message").ifBlank { obj.optString("body") }.trim()
      if (title.isBlank() || message.isBlank()) return null

      val remoteId = obj.optString("id").trim()
      val dedupKey = obj.optString("dedup_key").ifBlank {
        if (remoteId.isNotBlank()) "notif_$remoteId" else ""
      }.trim()

      RemoteNotificationRecord(
        id = remoteId,
        dedupKey = dedupKey,
        title = title,
        message = message,
        type = obj.optString("type").ifBlank { "ANNOUNCEMENT" }.uppercase(Locale.ROOT),
        imageUrl = obj.optString("image_url").let { if (it.isNotBlank()) config.resolveImageUrl(it) else "" },
        actionLink = obj.optString("action_link"),
        productId = obj.optLong("product_id", 0L),
        productSupabaseId = obj.optString("product_supabase_id"),
        orderNumber = obj.optString("order_number"),
        targetAudience = obj.optString("target_audience").ifBlank { "all_customers" },
        senderDeviceId = obj.optString("sender_device_id"),
        createdAtMs = parseIsoTimestamp(obj.optString("created_at"))
      )
    } catch (e: Exception) {
      Log.w(TAG, "Error parsing notification JSON: ${e.message}")
      null
    }
  }

  private fun formatIsoTimestamp(timeMs: Long): String {
    val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    return format.format(Date(timeMs))
  }

  /**
   * Parses a single Product from a Supabase row object.
   * Tolerant to varying column naming conventions across Supabase setups.
   */
  fun parseProductFromJson(obj: JSONObject): Product? {
    try {
      val rawId = when {
        obj.has("id") -> obj.opt("id")?.toString() ?: ""
        obj.has("product_id") -> obj.opt("product_id")?.toString() ?: ""
        else -> ""
      }
      if (rawId.isBlank()) return null

      val numericId = stableNumericId(rawId)
      val name = obj.optString("name").ifBlank { obj.optString("title").ifBlank { "Arshad Product" } }
      val slug = obj.optString("slug").ifBlank { name.lowercase(Locale.ROOT).replace("[^a-z0-9]+".toRegex(), "-") }
      val description = obj.optString("description").ifBlank { obj.optString("details") }
      val shortDescription = obj.optString("short_description").ifBlank { obj.optString("summary") }
      val categoryId = obj.optString("category_id").ifBlank { obj.optString("category").ifBlank { "men" } }
      val subcategoryId = obj.optString("subcategory_id").ifBlank { obj.optString("subcategory") }
      val brand = obj.optString("brand").ifBlank { "Arshad Collection" }
      val sku = obj.optString("sku").ifBlank { "AC-$rawId" }

      val price = when {
        obj.has("price") -> obj.optDouble("price", 0.0)
        obj.has("regular_price") -> obj.optDouble("regular_price", 0.0)
        obj.has("amount") -> obj.optDouble("amount", 0.0)
        else -> 0.0
      }

      val salePrice: Double? = when {
        obj.has("sale_price") && !obj.isNull("sale_price") -> obj.optDouble("sale_price").takeIf { !it.isNaN() && it > 0.0 }
        obj.has("discount_price") && !obj.isNull("discount_price") -> obj.optDouble("discount_price").takeIf { !it.isNaN() && it > 0.0 }
        obj.has("compare_at_price") && !obj.isNull("compare_at_price") -> obj.optDouble("compare_at_price").takeIf { !it.isNaN() && it > 0.0 }
        else -> null
      }

      val costPrice: Double? = if (obj.has("cost_price") && !obj.isNull("cost_price")) {
        obj.optDouble("cost_price").takeIf { !it.isNaN() }
      } else null

      val stock = when {
        obj.has("stock") -> obj.optInt("stock", 10)
        obj.has("inventory_quantity") -> obj.optInt("inventory_quantity", 10)
        obj.has("quantity") -> obj.optInt("quantity", 10)
        obj.has("stock_quantity") -> obj.optInt("stock_quantity", 10)
        else -> 10
      }

      val lowStockThreshold = obj.optInt("low_stock_threshold", 3)

      // Publication/Active status check:
      // When a product is unpublished, isActive becomes false.
      val isActive: Boolean = when {
        obj.has("is_active") -> obj.optBoolean("is_active", true)
        obj.has("is_published") -> obj.optBoolean("is_published", true)
        obj.has("published") -> obj.optBoolean("published", true)
        obj.has("status") -> {
          val st = obj.optString("status")
          st.equals("published", ignoreCase = true) || st.equals("active", ignoreCase = true)
        }
        else -> true
      }

      // Images parsing:
      val imagesList = mutableListOf<String>()
      if (obj.has("images")) {
        val rawImages = obj.opt("images")
        if (rawImages is JSONArray) {
          for (j in 0 until rawImages.length()) {
            val img = rawImages.optString(j)
            if (img.isNotBlank()) imagesList.add(config.resolveImageUrl(img))
          }
        } else if (rawImages is String && rawImages.isNotBlank()) {
          try {
            val arr = JSONArray(rawImages)
            for (j in 0 until arr.length()) {
              imagesList.add(config.resolveImageUrl(arr.getString(j)))
            }
          } catch (e: Exception) {
            imagesList.add(config.resolveImageUrl(rawImages))
          }
        }
      }
      if (imagesList.isEmpty()) {
        val singleImg = obj.optString("image_url").ifBlank { obj.optString("featured_image").ifBlank { obj.optString("image") } }
        if (singleImg.isNotBlank()) {
          imagesList.add(config.resolveImageUrl(singleImg))
        }
      }

      // Sizes parsing
      val sizesList = mutableListOf<String>()
      if (obj.has("sizes")) {
        val rawSizes = obj.opt("sizes")
        if (rawSizes is JSONArray) {
          for (j in 0 until rawSizes.length()) sizesList.add(rawSizes.optString(j))
        } else if (rawSizes is String && rawSizes.isNotBlank()) {
          rawSizes.split(",", ";").forEach { if (it.isNotBlank()) sizesList.add(it.trim()) }
        }
      }

      // Colors parsing
      val colorsList = mutableListOf<String>()
      if (obj.has("colors")) {
        val rawColors = obj.opt("colors")
        if (rawColors is JSONArray) {
          for (j in 0 until rawColors.length()) colorsList.add(rawColors.optString(j))
        } else if (rawColors is String && rawColors.isNotBlank()) {
          rawColors.split(",", ";").forEach { if (it.isNotBlank()) colorsList.add(it.trim()) }
        }
      }

      // Tags parsing
      val tagsList = mutableListOf<String>()
      if (obj.has("tags")) {
        val rawTags = obj.opt("tags")
        if (rawTags is JSONArray) {
          for (j in 0 until rawTags.length()) tagsList.add(rawTags.optString(j))
        } else if (rawTags is String && rawTags.isNotBlank()) {
          rawTags.split(",").forEach { if (it.isNotBlank()) tagsList.add(it.trim()) }
        }
      }

      val rating = obj.optDouble("rating", 4.8).toFloat()
      val reviewCount = obj.optInt("review_count", 12)
      val isFeatured = obj.optBoolean("is_featured", false)
      val isBestSeller = obj.optBoolean("is_best_seller", false)
      val isNewArrival = obj.optBoolean("is_new_arrival", false)

      var createdAt = System.currentTimeMillis()
      if (obj.has("created_at")) {
        val dateStr = obj.optString("created_at")
        if (dateStr.isNotBlank()) {
          try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            val d = sdf.parse(dateStr)
            if (d != null) createdAt = d.time
          } catch (e: Exception) {
            // keep current time
          }
        }
      }

      return Product(
        id = numericId,
        supabaseId = rawId,
        name = name,
        slug = slug,
        description = description,
        shortDescription = shortDescription,
        categoryId = categoryId,
        subcategoryId = subcategoryId,
        brand = brand,
        sku = sku,
        images = imagesList,
        price = price,
        salePrice = salePrice,
        costPrice = costPrice,
        stock = stock,
        lowStockThreshold = lowStockThreshold,
        sizes = sizesList,
        colors = colorsList,
        tags = tagsList,
        rating = rating,
        reviewCount = reviewCount,
        isFeatured = isFeatured,
        isBestSeller = isBestSeller,
        isNewArrival = isNewArrival,
        isActive = isActive,
        createdAt = createdAt
      )
    } catch (e: Exception) {
      Log.e(TAG, "Error parsing product from JSON", e)
      return null
    }
  }

  /**
   * Parses a single Category from a Supabase row object.
   */
  fun parseCategoryFromJson(obj: JSONObject): Category? {
    try {
      val rawId = obj.optString("id").ifBlank { obj.optString("slug") }
      if (rawId.isBlank()) return null
      val name = obj.optString("name").ifBlank { obj.optString("title").ifBlank { "Category" } }
      val slug = obj.optString("slug").ifBlank { name.lowercase().replace("[^a-z0-9]+".toRegex(), "-") }
      val imageResName = obj.optString("image_url").ifBlank {
        obj.optString("image_res_name").ifBlank { obj.optString("image") }
      }
      val productCount = obj.optInt("product_count", 0)
      val sortOrder = obj.optInt("sort_order", 0)
      val isActive = obj.optBoolean("is_active", true)

      val subcategoriesList = mutableListOf<String>()
      if (obj.has("subcategories")) {
        val rawSubs = obj.opt("subcategories")
        if (rawSubs is JSONArray) {
          for (j in 0 until rawSubs.length()) subcategoriesList.add(rawSubs.optString(j))
        } else if (rawSubs is String && rawSubs.isNotBlank()) {
          rawSubs.split(",").forEach { if (it.isNotBlank()) subcategoriesList.add(it.trim()) }
        }
      }

      return Category(
        id = rawId,
        name = name,
        slug = slug,
        imageResName = imageResName,
        productCount = productCount,
        subcategories = subcategoriesList,
        sortOrder = sortOrder,
        isActive = isActive
      )
    } catch (e: Exception) {
      Log.e(TAG, "Error parsing category from JSON", e)
      return null
    }
  }

  // --- Supabase Auth Session Synchronization ---

  data class SupabaseAuthResult(
    val userId: String,
    val email: String,
    val username: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long
  )

  suspend fun signInWithPassword(email: String, password: String): Result<SupabaseAuthResult> =
    withContext(Dispatchers.IO) {
      if (!config.isConfigured()) {
        return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
      }
      val url = config.getSupabaseUrl()
      val anonKey = config.getAnonKey()
      try {
        val payload = JSONObject().apply {
          put("email", email.trim().lowercase(Locale.ROOT))
          put("password", password)
        }
        val req = Request.Builder()
          .url("$url/auth/v1/token?grant_type=password")
          .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", anonKey)
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext Result.failure(Exception("Supabase Auth HTTP ${resp.code}: $body"))
          }
          val parsed = parseAuthResponse(body, fallbackEmail = email)
            ?: return@withContext Result.failure(Exception("Missing access_token in auth response"))
          config.saveAuthSession(parsed.accessToken, parsed.refreshToken, parsed.expiresIn, parsed.email)
          Result.success(parsed)
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  suspend fun signUpWithPassword(
    email: String,
    password: String,
    username: String
  ): Result<SupabaseAuthResult> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
    }
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    try {
      val payload = JSONObject().apply {
        put("email", email.trim().lowercase(Locale.ROOT))
        put("password", password)
        put("data", JSONObject().put("username", username.trim()))
      }
      val req = Request.Builder()
        .url("$url/auth/v1/signup")
        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val body = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          return@withContext Result.failure(Exception("Supabase SignUp HTTP ${resp.code}: $body"))
        }
        val parsed = parseAuthResponse(body, fallbackEmail = email, fallbackUsername = username)
        if (parsed != null && parsed.accessToken.isNotBlank()) {
          config.saveAuthSession(parsed.accessToken, parsed.refreshToken, parsed.expiresIn, parsed.email)
          Result.success(parsed)
        } else {
          Result.failure(Exception("Account created in Supabase; email confirmation or sign-in required."))
        }
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  private fun refreshAuthTokenSync(): String? {
    val refresh = config.getAuthRefreshToken()
    if (refresh.isBlank() || !config.isConfigured()) return null
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    return try {
      val payload = JSONObject().put("refresh_token", refresh)
      val req = Request.Builder()
        .url("$url/auth/v1/token?grant_type=refresh_token")
        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("apikey", anonKey)
        .build()

      httpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val body = resp.body?.string().orEmpty()
        val parsed = parseAuthResponse(body) ?: return null
        config.saveAuthSession(parsed.accessToken, parsed.refreshToken, parsed.expiresIn, parsed.email)
        parsed.accessToken
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun resolveActiveUserAccessToken(): String? {
    if (config.hasValidAuthToken()) {
      return config.getAuthAccessToken()
    }
    if (config.getAuthRefreshToken().isNotBlank()) {
      return refreshAuthTokenSync()
    }
    return config.getAuthAccessToken().takeIf { it.isNotBlank() }
  }

  suspend fun refreshSessionIfNeeded(): Boolean = withContext(Dispatchers.IO) {
    if (config.hasValidAuthToken()) return@withContext true
    if (config.getAuthRefreshToken().isBlank()) return@withContext false
    !refreshAuthTokenSync().isNullOrBlank()
  }

  fun clearAuthSession() {
    config.clearAuthSession()
  }

  private fun parseAuthResponse(
    rawJson: String,
    fallbackEmail: String = "",
    fallbackUsername: String = ""
  ): SupabaseAuthResult? {
    return try {
      val json = JSONObject(rawJson)
      val sessionObj = json.optJSONObject("session") ?: json
      val accessToken = sessionObj.optString("access_token").trim()
      if (accessToken.isBlank()) return null
      val refreshToken = sessionObj.optString("refresh_token").trim()
      val expiresIn = sessionObj.optLong("expires_in", 3600L)
      val userObj = json.optJSONObject("user") ?: sessionObj.optJSONObject("user")
      val userId = userObj?.optString("id").orEmpty()
      val userEmail = userObj?.optString("email").orEmpty().ifBlank { fallbackEmail }
      val meta = userObj?.optJSONObject("user_metadata")
      val username = meta?.optString("username").orEmpty().ifBlank { fallbackUsername }
      SupabaseAuthResult(
        userId = userId,
        email = userEmail,
        username = username,
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresIn = expiresIn
      )
    } catch (_: Exception) {
      null
    }
  }

  // --- Spin & Win RPCs ---

  suspend fun fetchSpinStatus(): Result<SpinStatus> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
    }
    val userToken = resolveActiveUserAccessToken()
    val bearer = userToken ?: config.getAnonKey()
    executeRpcJson("spin_status", JSONObject(), bearer).mapCatching { obj ->
      SpinStatus(
        enabled = obj.optBoolean("enabled", false),
        showOnHomepage = obj.optBoolean("show_on_homepage", false),
        campaignStart = obj.optNullableString("campaign_start"),
        campaignEnd = obj.optNullableString("campaign_end"),
        lastSpinAt = obj.optNullableString("last_spin_at"),
        nextSpinAt = obj.optNullableString("next_spin_at"),
        canSpin = obj.optBoolean("can_spin", false)
      )
    }
  }

  suspend fun spinWheel(): Result<SpinWheelResult> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(SpinRpcException("NETWORK", SpinErrorMapper.mapSpinError("NETWORK")))
    }
    val userToken = resolveActiveUserAccessToken()
      ?: return@withContext Result.failure(
        SpinRpcException("LOGIN_REQUIRED", SpinErrorMapper.mapSpinError("LOGIN_REQUIRED"))
      )

    executeRpcJson("spin_wheel", JSONObject(), userToken).fold(
      onSuccess = { obj ->
        val rawErr = obj.optNullableString("error")
        if (!rawErr.isNullOrBlank()) {
          Result.failure(SpinRpcException(rawErr, SpinErrorMapper.mapSpinError(rawErr)))
        } else {
          Result.success(
            SpinWheelResult(
              spinId = obj.optString("spin_id"),
              resultKind = obj.optString("result_kind", "retry"),
              label = obj.optString("label", "RETRY"),
              couponCode = obj.optNullableString("coupon_code"),
              couponExpiresAt = obj.optNullableString("coupon_expires_at"),
              nextSpinAt = obj.optNullableString("next_spin_at")
            )
          )
        }
      },
      onFailure = { err ->
        Result.failure(SpinRpcException(err.message.orEmpty(), SpinErrorMapper.mapSpinError(err.message)))
      }
    )
  }

  suspend fun validateSpinCoupon(
    code: String,
    subtotal: Double,
    shipping: Double
  ): Result<SpinCouponValidation> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(SpinRpcException("NETWORK", SpinErrorMapper.mapCouponError("NETWORK")))
    }
    val userToken = resolveActiveUserAccessToken()
      ?: return@withContext Result.failure(
        SpinRpcException("LOGIN_REQUIRED", SpinErrorMapper.mapCouponError("LOGIN_REQUIRED"))
      )

    val params = JSONObject().apply {
      put("p_code", code.trim())
      put("p_subtotal", subtotal)
      put("p_shipping", shipping)
    }
    executeRpcJson("validate_spin_coupon", params, userToken).fold(
      onSuccess = { obj ->
        val rawErr = obj.optNullableString("error")
        if (!rawErr.isNullOrBlank()) {
          Result.failure(SpinRpcException(rawErr, SpinErrorMapper.mapCouponError(rawErr)))
        } else {
          Result.success(
            SpinCouponValidation(
              code = obj.optString("code", code.trim()).ifBlank { code.trim() },
              kind = obj.optString("kind", "percent"),
              discount = obj.optDouble("discount", 0.0)
            )
          )
        }
      },
      onFailure = { err ->
        Result.failure(SpinRpcException(err.message.orEmpty(), SpinErrorMapper.mapCouponError(err.message)))
      }
    )
  }

  suspend fun redeemSpinCoupon(
    code: String,
    orderId: String
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured."))
    }
    val userToken = resolveActiveUserAccessToken()
      ?: return@withContext Result.failure(
        SpinRpcException("LOGIN_REQUIRED", SpinErrorMapper.mapCouponError("LOGIN_REQUIRED"))
      )

    val params = JSONObject().apply {
      put("p_code", code.trim())
      put("p_order_id", orderId.trim())
    }
    executeRpcJson("redeem_spin_coupon", params, userToken).fold(
      onSuccess = { obj ->
        val rawErr = obj.optNullableString("error")
        if (!rawErr.isNullOrBlank()) {
          Result.failure(SpinRpcException(rawErr, SpinErrorMapper.mapCouponError(rawErr)))
        } else {
          Result.success(Unit)
        }
      },
      onFailure = { err ->
        Result.failure(SpinRpcException(err.message.orEmpty(), err.message ?: "Redeem failed"))
      }
    )
  }

  private fun executeRpcJson(
    rpcName: String,
    params: JSONObject,
    bearerToken: String
  ): Result<JSONObject> {
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    return try {
      val req = Request.Builder()
        .url("$url/rest/v1/rpc/$rpcName")
        .post(params.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .addHeader("Content-Type", "application/json")
        .addHeader("Accept", "application/json")
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $bearerToken")
        .build()

      httpClient.newCall(req).execute().use { resp ->
        val body = resp.body?.string().orEmpty().trim()
        if (!resp.isSuccessful) {
          checkAndRecordQuotaRestriction(resp.code, body)
          val serverMessage = extractPostgrestErrorMessage(body).ifBlank { "HTTP ${resp.code}" }
          return Result.failure(Exception(serverMessage))
        }
        if (body.isBlank() || body == "null") {
          return Result.success(JSONObject())
        }
        val obj = when {
          body.startsWith("{") -> JSONObject(body)
          body.startsWith("[") -> {
            val arr = JSONArray(body)
            if (arr.length() > 0) arr.getJSONObject(0) else JSONObject()
          }
          else -> JSONObject().put("value", body)
        }
        Result.success(obj)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  // --- Flash Sales CRUD ---

  suspend fun fetchFlashSales(): Result<List<FlashSale>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase credentials not configured."))
    }
    if (isQuotaRestricted()) {
      return@withContext Result.failure(SupabaseQuotaExceededException("Supabase quota temporarily restricted"))
    }
    val tableName = schemaInfo.detectedFlashSalesTable.ifBlank { "flash_sales" }
    executePostgrestGetWithSelfHeal(tableName = tableName, queryParams = "select=*").mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val sales = mutableListOf<FlashSale>()
      for (i in 0 until arr.length()) {
        val item = parseFlashSaleFromJson(arr.getJSONObject(i))
        if (item != null) sales.add(item)
      }
      sales.sortedBy { it.startTimeMs }
    }
  }

  suspend fun upsertFlashSale(sale: FlashSale): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) {
      return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
    }
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val tableName = schemaInfo.detectedFlashSalesTable.ifBlank { "flash_sales" }
    val remoteId = sale.remoteId.ifBlank { UUID.randomUUID().toString() }
    val nowMs = System.currentTimeMillis()
    val computedStatus = sale.statusAt(nowMs).name.lowercase(Locale.ROOT)

    try {
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("title", sale.title.ifBlank { "Flash Sale" })
        put("start_time_ms", sale.startTimeMs)
        put("end_time_ms", sale.endTimeMs)
        put("is_manually_active", sale.isManuallyActive)
        put("status", computedStatus)
        put("items_json", FlashSaleCalculator.itemsToJson(sale.items))
        put("created_at_ms", sale.createdAt)
        put("updated_at_ms", nowMs)
      }

      executePostgrestUpsertWithSchemaFallback(
        tableName = tableName,
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("id", "title")
      ).map { remoteId }
    } catch (e: Exception) {
      Log.w(TAG, "Flash sale upsert notice: ${e.message}")
      Result.failure(e)
    }
  }

  suspend fun deleteRemoteFlashSale(remoteId: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || remoteId.isBlank()) {
      return@withContext Result.success(false)
    }
    val tableName = schemaInfo.detectedFlashSalesTable.ifBlank { "flash_sales" }
    executePostgrestDeleteWithSelfHeal(
      tableName = tableName,
      matchColumn = "id",
      matchValue = remoteId.trim()
    )
  }

  fun parseFlashSaleFromJson(obj: JSONObject): FlashSale? {
    return try {
      val remoteId = obj.optString("id").trim()
      if (remoteId.isBlank()) return null
      val title = obj.optString("title", "Flash Sale").ifBlank { "Flash Sale" }
      val startMs = obj.optLong("start_time_ms", 0L).let { ms ->
        if (ms > 0L) ms else {
          val iso = obj.optString("start_time").ifBlank { obj.optString("start_at") }
          if (iso.isNotBlank()) parseIsoTimestamp(iso) else 0L
        }
      }
      val endMs = obj.optLong("end_time_ms", 0L).let { ms ->
        if (ms > 0L) ms else {
          val iso = obj.optString("end_time").ifBlank { obj.optString("end_at") }
          if (iso.isNotBlank()) parseIsoTimestamp(iso) else 0L
        }
      }
      val isManuallyActive = if (obj.has("is_manually_active")) {
        obj.optBoolean("is_manually_active", true)
      } else {
        obj.optBoolean("is_active", true)
      }
      val rawItems = when {
        obj.optJSONArray("items_json") != null -> obj.optJSONArray("items_json")?.toString().orEmpty()
        obj.optJSONArray("items") != null -> obj.optJSONArray("items")?.toString().orEmpty()
        else -> obj.optString("items_json").ifBlank { obj.optString("items") }
      }
      val items = FlashSaleCalculator.jsonToItems(rawItems)
      val createdMs = obj.optLong("created_at_ms", 0L).let { ms ->
        if (ms > 0L) ms else parseIsoTimestamp(obj.optString("created_at"))
      }
      val updatedMs = obj.optLong("updated_at_ms", 0L).let { ms ->
        if (ms > 0L) ms else parseIsoTimestamp(obj.optString("updated_at"))
      }

      FlashSale(
        id = 0L,
        remoteId = remoteId,
        title = title,
        startTimeMs = startMs,
        endTimeMs = endMs,
        isManuallyActive = isManuallyActive,
        items = items,
        createdAt = if (createdMs > 0L) createdMs else System.currentTimeMillis(),
        updatedAt = if (updatedMs > 0L) updatedMs else System.currentTimeMillis()
      )
    } catch (e: Exception) {
      Log.w(TAG, "Error parsing flash sale JSON: ${e.message}")
      null
    }
  }

  // --- Return & Exchange Requests CRUD ---

  suspend fun fetchReturnExchangeRequests(): Result<List<ReturnExchangeRequest>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    if (isQuotaRestricted()) return@withContext Result.failure(SupabaseQuotaExceededException("Quota restricted"))
    executePostgrestGetWithSelfHeal(
      tableName = "return_exchange_requests",
      queryParams = "select=*&order=created_at.desc"
    ).mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val list = mutableListOf<ReturnExchangeRequest>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rid = obj.optString("id").trim()
        val ordNum = obj.optString("order_number").trim()
        if (rid.isBlank() || ordNum.isBlank()) continue
        list.add(
          ReturnExchangeRequest(
            id = stableNumericId(rid),
            remoteId = rid,
            orderNumber = ordNum,
            customerName = obj.optString("customer_name"),
            customerPhone = obj.optString("customer_phone"),
            customerEmail = obj.optString("customer_email"),
            requestType = obj.optString("request_type", "EXCHANGE"),
            reason = obj.optString("reason"),
            details = obj.optString("details"),
            status = obj.optString("status", "PENDING"),
            adminNotes = obj.optString("admin_notes"),
            createdAt = obj.optLong("created_at_ms", 0L).let { if (it > 0L) it else parseIsoTimestamp(obj.optString("created_at")) }
          )
        )
      }
      list
    }
  }

  suspend fun upsertReturnExchangeRequest(request: ReturnExchangeRequest): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val remoteId = request.remoteId.ifBlank { UUID.randomUUID().toString() }
    try {
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("order_number", request.orderNumber)
        put("customer_name", request.customerName)
        put("customer_phone", request.customerPhone)
        put("customer_email", request.customerEmail)
        put("request_type", request.requestType)
        put("reason", request.reason)
        put("details", request.details)
        put("status", request.status)
        put("admin_notes", request.adminNotes)
        put("created_at_ms", request.createdAt)
      }
      executePostgrestUpsertWithSchemaFallback(
        tableName = "return_exchange_requests",
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("id", "order_number")
      ).map { remoteId }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  // --- Account Deletion Requests CRUD ---

  suspend fun fetchAccountDeletionRequests(): Result<List<AccountDeletionRequest>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    if (isQuotaRestricted()) return@withContext Result.failure(SupabaseQuotaExceededException("Quota restricted"))
    executePostgrestGetWithSelfHeal(
      tableName = "account_deletion_requests",
      queryParams = "select=*&order=created_at.desc"
    ).mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val list = mutableListOf<AccountDeletionRequest>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rid = obj.optString("id").trim()
        if (rid.isBlank()) continue
        val reviewedMs = if (obj.has("reviewed_at_ms") && !obj.isNull("reviewed_at_ms")) obj.optLong("reviewed_at_ms") else null
        list.add(
          AccountDeletionRequest(
            id = stableNumericId(rid),
            remoteId = rid,
            userId = obj.optString("user_id"),
            userEmail = obj.optString("user_email"),
            username = obj.optString("username"),
            reason = obj.optString("reason"),
            status = obj.optString("status", "PENDING_REVIEW"),
            adminNotes = obj.optString("admin_notes"),
            createdAt = obj.optLong("created_at_ms", 0L).let { if (it > 0L) it else parseIsoTimestamp(obj.optString("created_at")) },
            reviewedAt = reviewedMs
          )
        )
      }
      list
    }
  }

  suspend fun upsertAccountDeletionRequest(request: AccountDeletionRequest): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val remoteId = request.remoteId.ifBlank { UUID.randomUUID().toString() }
    try {
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("user_id", request.userId)
        put("user_email", request.userEmail)
        put("username", request.username)
        put("reason", request.reason)
        put("status", request.status)
        put("admin_notes", request.adminNotes)
        put("created_at_ms", request.createdAt)
        if (request.reviewedAt != null) put("reviewed_at_ms", request.reviewedAt)
      }
      executePostgrestUpsertWithSchemaFallback(
        tableName = "account_deletion_requests",
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("id")
      ).map { remoteId }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  // --- Product Reviews CRUD ---

  suspend fun fetchProductReviews(): Result<List<Review>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    if (isQuotaRestricted()) return@withContext Result.failure(SupabaseQuotaExceededException("Quota restricted"))
    executePostgrestGetWithSelfHeal(
      tableName = "product_reviews",
      queryParams = "select=*&order=created_at.desc"
    ).mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val list = mutableListOf<Review>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rid = obj.optString("id").trim()
        if (rid.isBlank()) continue
        list.add(
          Review(
            id = stableNumericId(rid),
            remoteId = rid,
            productId = obj.optLong("product_id", 0L),
            customerName = obj.optString("customer_name").ifBlank { "Customer" },
            rating = obj.optDouble("rating", 5.0).toFloat(),
            reviewText = obj.optString("review_text"),
            isVerifiedPurchase = obj.optBoolean("is_verified_purchase", true),
            createdAt = obj.optLong("created_at_ms", 0L).let { if (it > 0L) it else parseIsoTimestamp(obj.optString("created_at")) },
            isApproved = obj.optBoolean("is_approved", true)
          )
        )
      }
      list
    }
  }

  suspend fun upsertProductReview(review: Review, productSupabaseId: String = ""): Result<String> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    val remoteId = review.remoteId.ifBlank { UUID.randomUUID().toString() }
    try {
      val payload = JSONObject().apply {
        put("id", remoteId)
        put("product_id", review.productId)
        put("product_supabase_id", productSupabaseId)
        put("customer_name", review.customerName)
        put("rating", review.rating.toDouble())
        put("review_text", review.reviewText)
        put("is_verified_purchase", review.isVerifiedPurchase)
        put("is_approved", review.isApproved)
        put("created_at_ms", review.createdAt)
      }
      executePostgrestUpsertWithSchemaFallback(
        tableName = "product_reviews",
        onConflictColumn = "id",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("id", "product_id")
      ).map { remoteId }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun deleteRemoteReview(remoteId: String): Result<Boolean> = withContext(Dispatchers.IO) {
    if (!config.isConfigured() || remoteId.isBlank()) return@withContext Result.success(false)
    executePostgrestDeleteWithSelfHeal(
      tableName = "product_reviews",
      matchColumn = "id",
      matchValue = remoteId.trim()
    )
  }

  // --- Customer Profiles Directory CRUD ---

  suspend fun fetchCustomerProfiles(): Result<List<CustomerProfileSummary>> = withContext(Dispatchers.IO) {
    if (!config.isConfigured()) return@withContext Result.failure(IllegalStateException("Supabase not configured."))
    if (isQuotaRestricted()) return@withContext Result.failure(SupabaseQuotaExceededException("Quota restricted"))
    executePostgrestGetWithSelfHeal(
      tableName = "customer_profiles",
      queryParams = "select=*&order=updated_at.desc"
    ).mapCatching { bodyStr ->
      val arr = JSONArray(bodyStr)
      val list = mutableListOf<CustomerProfileSummary>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val rawUid = obj.optString("uid").trim().ifBlank { obj.optString("user_uid").trim() }
        val rawEmail = obj.optString("email").trim()
        if (rawUid.isBlank() && rawEmail.isBlank()) continue
        list.add(
          CustomerProfileSummary(
            userUid = rawUid,
            username = obj.optString("username").ifBlank { obj.optString("full_name") },
            email = rawEmail,
            phone = obj.optString("phone"),
            city = obj.optString("city"),
            area = obj.optString("area"),
            address = obj.optString("address"),
            ordersCount = obj.optInt("total_orders", 0),
            totalSpent = obj.optDouble("total_spend", 0.0),
            lastOrderAt = obj.optLong("last_order_at_ms", 0L),
            createdAt = obj.optLong("created_at_ms", 0L),
            updatedAt = parseIsoTimestamp(obj.optString("updated_at"))
          )
        )
      }
      list
    }
  }

  suspend fun upsertCustomerProfile(profile: CustomerProfileSummary): Result<Boolean> = withContext(Dispatchers.IO) {
    val uidKey = profile.userUid.ifBlank { profile.email }
    if (!config.isConfigured() || uidKey.isBlank()) return@withContext Result.success(false)
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    val bearer = resolveActiveUserAccessToken() ?: anonKey
    try {
      val payload = JSONObject().apply {
        put("uid", uidKey)
        put("email", profile.email)
        put("username", profile.username)
        put("full_name", profile.username)
        put("phone", profile.phone)
        put("city", profile.city)
        put("area", profile.area)
        put("address", profile.address)
        put("total_orders", profile.ordersCount)
        put("total_spend", profile.totalSpent)
        put("last_order_at_ms", profile.lastOrderAt)
        put("created_at_ms", profile.createdAt)
        put("updated_at", formatIsoTimestamp(System.currentTimeMillis()))
      }
      executePostgrestUpsertWithSchemaFallback(
        tableName = "customer_profiles",
        onConflictColumn = "uid",
        payload = payload,
        bearer = bearer,
        preferReturnRepresentation = false,
        protectedKeys = setOf("uid")
      ).map { true }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  private fun executePostgrestGetWithSelfHeal(
    tableName: String,
    queryParams: String = "select=*"
  ): Result<String> {
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    var activeBearer = resolveActiveUserAccessToken() ?: anonKey
    var healAttempted = false
    var networkRetried = false

    while (true) {
      try {
        val req = Request.Builder()
          .url("$url/rest/v1/$tableName?$queryParams")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $activeBearer")
          .addHeader("Accept", "application/json")
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val bodyStr = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            return Result.success(bodyStr)
          }

          if (!healAttempted && (isMissingTableError(resp.code, bodyStr) || isRlsOrPermissionError(resp.code, bodyStr))) {
            healAttempted = true
            val wasMissing = isMissingTableError(resp.code, bodyStr)
            if (!wasMissing) {
              activeBearer = refreshAuthTokenSync() ?: activeBearer
            }
            val healRes = invokeAutoMigrateAndHealBlocking(
              reason = if (wasMissing) "pgrst205_read_$tableName" else "rls_read_$tableName",
              force = true
            )
            if (healRes.isSuccess) {
              _selfHealingStatus.update {
                if (wasMissing) {
                  it.copy(healedPgrst205Count = it.healedPgrst205Count + 1)
                } else {
                  it.copy(healedRls42501Count = it.healedRls42501Count + 1)
                }
              }
              continue
            }
          }

          if (isMissingTableError(resp.code, bodyStr)) {
            return Result.failure(
              SupabaseTableMissingException(
                tableName,
                "Table '$tableName' is missing from Supabase schema cache (PGRST205 HTTP ${resp.code})."
              )
            )
          }
          if (checkAndRecordQuotaRestriction(resp.code, bodyStr)) {
            return Result.failure(SupabaseQuotaExceededException("Supabase $tableName HTTP ${resp.code}: $bodyStr"))
          }
          return Result.failure(Exception("Supabase $tableName HTTP ${resp.code}: $bodyStr"))
        }
      } catch (io: IOException) {
        if (!networkRetried) {
          networkRetried = true
          _selfHealingStatus.update { it.copy(healedNetworkRetryCount = it.healedNetworkRetryCount + 1) }
          try {
            Thread.sleep(300L)
          } catch (_: InterruptedException) {}
          continue
        }
        return Result.failure(io)
      } catch (e: Exception) {
        return Result.failure(e)
      }
    }
  }

  private fun executePostgrestDeleteWithSelfHeal(
    tableName: String,
    matchColumn: String,
    matchValue: String
  ): Result<Boolean> {
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    var activeBearer = resolveActiveUserAccessToken() ?: anonKey
    var healAttempted = false
    var networkRetried = false

    while (true) {
      try {
        val req = Request.Builder()
          .url("$url/rest/v1/$tableName?$matchColumn=eq.${Uri.encode(matchValue)}")
          .delete()
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $activeBearer")
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val err = if (resp.isSuccessful) "" else resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            return Result.success(true)
          }

          if (!healAttempted && (isMissingTableError(resp.code, err) || isRlsOrPermissionError(resp.code, err))) {
            healAttempted = true
            val wasRls = isRlsOrPermissionError(resp.code, err)
            if (wasRls) {
              activeBearer = refreshAuthTokenSync() ?: activeBearer
            }
            val healRes = invokeAutoMigrateAndHealBlocking(
              reason = if (wasRls) "rls_delete_$tableName" else "pgrst205_delete_$tableName",
              force = true
            )
            if (healRes.isSuccess) {
              _selfHealingStatus.update {
                if (wasRls) it.copy(healedRls42501Count = it.healedRls42501Count + 1)
                else it.copy(healedPgrst205Count = it.healedPgrst205Count + 1)
              }
              continue
            }
          }

          if (isRlsOrPermissionError(resp.code, err)) {
            val proxyRes = invokeAdminMutateBlocking(
              tableName = tableName,
              operation = "delete",
              matchColumn = matchColumn,
              matchValue = matchValue
            )
            if (proxyRes.isSuccess) {
              _selfHealingStatus.update { it.copy(healedRls42501Count = it.healedRls42501Count + 1) }
              return Result.success(true)
            }
          }

          checkAndRecordQuotaRestriction(resp.code, err)
          return Result.failure(Exception("Supabase $tableName delete HTTP ${resp.code}: $err"))
        }
      } catch (io: IOException) {
        if (!networkRetried) {
          networkRetried = true
          _selfHealingStatus.update { it.copy(healedNetworkRetryCount = it.healedNetworkRetryCount + 1) }
          try {
            Thread.sleep(300L)
          } catch (_: InterruptedException) {}
          continue
        }
        return Result.failure(io)
      } catch (e: Exception) {
        return Result.failure(e)
      }
    }
  }

  private fun executePostgrestUpsertWithSchemaFallback(
    tableName: String,
    onConflictColumn: String,
    payload: JSONObject,
    bearer: String,
    preferReturnRepresentation: Boolean,
    protectedKeys: Set<String> = setOf("id"),
    columnAliases: Map<String, String> = emptyMap(),
    maxStrips: Int = 12
  ): Result<String> {
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    var activeBearer = bearer
    var working = JSONObject(payload.toString())

    fun applyKnownColumnTrimming(target: JSONObject) {
      val liveCols = schemaInfo.tableColumns[tableName].orEmpty().toSet()
      if (liveCols.isNotEmpty()) {
        val keysToRemove = mutableListOf<String>()
        val keys = target.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          if (k !in protectedKeys && k !in liveCols) {
            keysToRemove.add(k)
          }
        }
        keysToRemove.forEach { missing ->
          val alias = columnAliases[missing]
          if (alias != null && alias in liveCols && !target.has(alias)) {
            target.put(alias, target.get(missing))
          }
          target.remove(missing)
        }
      }
    }
    applyKnownColumnTrimming(working)

    val preferHeader = if (preferReturnRepresentation) {
      "resolution=merge-duplicates,return=representation"
    } else {
      "resolution=merge-duplicates,return=minimal"
    }

    val attemptedAliases = mutableSetOf<String>()
    var strips = 0
    var pgrst205HealAttempted = false
    var pgrst204HealAttempted = false
    var rlsHealAttempted = false
    var networkRetried = false

    while (true) {
      try {
        val req = Request.Builder()
          .url("$url/rest/v1/$tableName?on_conflict=$onConflictColumn")
          .post(working.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $activeBearer")
          .addHeader("Prefer", preferHeader)
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val bodyStr = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            return Result.success(bodyStr)
          }

          if (isMissingTableError(resp.code, bodyStr)) {
            if (!pgrst205HealAttempted) {
              pgrst205HealAttempted = true
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "pgrst205_upsert_$tableName", force = true)
              if (healRes.isSuccess) {
                working = JSONObject(payload.toString())
                applyKnownColumnTrimming(working)
                _selfHealingStatus.update { it.copy(healedPgrst205Count = it.healedPgrst205Count + 1) }
                Log.i(TAG, "Auto-healed missing table '$tableName' (PGRST205); retrying upsert automatically")
                continue
              }
            }
            return Result.failure(
              SupabaseTableMissingException(
                tableName,
                "Table '$tableName' is temporarily unavailable in Supabase schema cache (PGRST205 HTTP ${resp.code}). Auto-recovery will retry once the server migration endpoint is active."
              )
            )
          }

          if (isRlsOrPermissionError(resp.code, bodyStr)) {
            if (!rlsHealAttempted) {
              rlsHealAttempted = true
              activeBearer = refreshAuthTokenSync() ?: activeBearer
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "rls_42501_upsert_$tableName", force = true)
              if (healRes.isSuccess) {
                _selfHealingStatus.update { it.copy(healedRls42501Count = it.healedRls42501Count + 1) }
                Log.i(TAG, "Auto-healed RLS policy on '$tableName' (42501); retrying upsert automatically")
                continue
              }
            }
            // If direct PostgREST still returns 42501/403, try authenticated server-side Edge Function admin proxy
            val proxyRes = invokeAdminMutateBlocking(
              tableName = tableName,
              operation = "upsert",
              payload = working,
              onConflictColumn = onConflictColumn
            )
            if (proxyRes.isSuccess) {
              _selfHealingStatus.update { it.copy(healedRls42501Count = it.healedRls42501Count + 1) }
              return proxyRes
            }
            checkAndRecordQuotaRestriction(resp.code, bodyStr)
            return Result.failure(Exception("Supabase $tableName RLS permission error HTTP ${resp.code}: $bodyStr"))
          }

          val missingCol = if (resp.code == 400 || bodyStr.contains("PGRST204", ignoreCase = true)) {
            extractPgrst204MissingColumn(bodyStr)
          } else {
            null
          }
          if (missingCol != null) {
            if (!pgrst204HealAttempted) {
              pgrst204HealAttempted = true
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "pgrst204_${tableName}_$missingCol", force = true)
              if (healRes.isSuccess) {
                working = JSONObject(payload.toString())
                applyKnownColumnTrimming(working)
                _selfHealingStatus.update { it.copy(healedPgrst204Count = it.healedPgrst204Count + 1) }
                continue
              }
            }
            if (missingCol !in protectedKeys && working.has(missingCol) && strips < maxStrips) {
              val valBackup = working.get(missingCol)
              working.remove(missingCol)
              val alias = columnAliases[missingCol]
              if (alias != null && alias !in attemptedAliases && !working.has(alias)) {
                attemptedAliases.add(alias)
                working.put(alias, valBackup)
              }
              strips++
              _selfHealingStatus.update { it.copy(healedPgrst204Count = it.healedPgrst204Count + 1) }
              Log.w(TAG, "Auto-adapted '$missingCol' column for $tableName payload and retrying (PGRST204 fallback #$strips)")
              continue
            }
          }

          checkAndRecordQuotaRestriction(resp.code, bodyStr)
          return Result.failure(Exception("Supabase $tableName upsert HTTP ${resp.code}: $bodyStr"))
        }
      } catch (io: IOException) {
        if (!networkRetried) {
          networkRetried = true
          _selfHealingStatus.update { it.copy(healedNetworkRetryCount = it.healedNetworkRetryCount + 1) }
          try {
            Thread.sleep(300L)
          } catch (_: InterruptedException) {}
          continue
        }
        return Result.failure(io)
      } catch (e: Exception) {
        return Result.failure(e)
      }
    }
  }

  private fun executePostgrestPatchWithSchemaFallback(
    tableName: String,
    matchColumn: String,
    matchValue: String,
    payload: JSONObject,
    bearer: String,
    protectedKeys: Set<String> = emptySet(),
    columnAliases: Map<String, String> = emptyMap(),
    maxStrips: Int = 20
  ): Result<String> {
    val url = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()
    var activeBearer = bearer
    var working = JSONObject(payload.toString())

    fun applyKnownColumnTrimming(target: JSONObject) {
      val liveCols = schemaInfo.tableColumns[tableName].orEmpty().toSet()
      if (liveCols.isNotEmpty()) {
        val keysToRemove = mutableListOf<String>()
        val keys = target.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          if (k !in protectedKeys && k !in liveCols) {
            keysToRemove.add(k)
          }
        }
        keysToRemove.forEach { missing ->
          val alias = columnAliases[missing]
          if (alias != null && alias in liveCols && !target.has(alias)) {
            target.put(alias, target.get(missing))
          }
          target.remove(missing)
        }
      }
    }
    applyKnownColumnTrimming(working)

    val attemptedAliases = mutableSetOf<String>()
    var strips = 0
    var pgrst205HealAttempted = false
    var pgrst204HealAttempted = false
    var rlsHealAttempted = false
    var networkRetried = false

    while (true) {
      try {
        val req = Request.Builder()
          .url("$url/rest/v1/$tableName?$matchColumn=eq.${Uri.encode(matchValue)}")
          .patch(working.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
          .addHeader("Content-Type", "application/json")
          .addHeader("apikey", anonKey)
          .addHeader("Authorization", "Bearer $activeBearer")
          .build()

        httpClient.newCall(req).execute().use { resp ->
          val bodyStr = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            return Result.success(bodyStr)
          }

          if (isMissingTableError(resp.code, bodyStr)) {
            if (!pgrst205HealAttempted) {
              pgrst205HealAttempted = true
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "pgrst205_patch_$tableName", force = true)
              if (healRes.isSuccess) {
                working = JSONObject(payload.toString())
                applyKnownColumnTrimming(working)
                _selfHealingStatus.update { it.copy(healedPgrst205Count = it.healedPgrst205Count + 1) }
                continue
              }
            }
            return Result.failure(
              SupabaseTableMissingException(
                tableName,
                "Table '$tableName' is missing from Supabase schema cache (PGRST205 HTTP ${resp.code})."
              )
            )
          }

          if (isRlsOrPermissionError(resp.code, bodyStr)) {
            if (!rlsHealAttempted) {
              rlsHealAttempted = true
              activeBearer = refreshAuthTokenSync() ?: activeBearer
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "rls_42501_patch_$tableName", force = true)
              if (healRes.isSuccess) {
                _selfHealingStatus.update { it.copy(healedRls42501Count = it.healedRls42501Count + 1) }
                continue
              }
            }
            val proxyRes = invokeAdminMutateBlocking(
              tableName = tableName,
              operation = "patch",
              payload = working,
              matchColumn = matchColumn,
              matchValue = matchValue
            )
            if (proxyRes.isSuccess) {
              _selfHealingStatus.update { it.copy(healedRls42501Count = it.healedRls42501Count + 1) }
              return proxyRes
            }
            checkAndRecordQuotaRestriction(resp.code, bodyStr)
            return Result.failure(Exception("Supabase $tableName patch RLS HTTP ${resp.code}: $bodyStr"))
          }

          val missingCol = if (resp.code == 400 || bodyStr.contains("PGRST204", ignoreCase = true)) {
            extractPgrst204MissingColumn(bodyStr)
          } else {
            null
          }
          if (missingCol != null) {
            if (!pgrst204HealAttempted) {
              pgrst204HealAttempted = true
              val healRes = invokeAutoMigrateAndHealBlocking(reason = "pgrst204_patch_${tableName}_$missingCol", force = true)
              if (healRes.isSuccess) {
                working = JSONObject(payload.toString())
                applyKnownColumnTrimming(working)
                _selfHealingStatus.update { it.copy(healedPgrst204Count = it.healedPgrst204Count + 1) }
                continue
              }
            }
            if (missingCol !in protectedKeys && working.has(missingCol) && strips < maxStrips) {
              val valBackup = working.get(missingCol)
              working.remove(missingCol)
              val alias = columnAliases[missingCol]
              if (alias != null && alias !in attemptedAliases && !working.has(alias)) {
                attemptedAliases.add(alias)
                working.put(alias, valBackup)
              }
              strips++
              _selfHealingStatus.update { it.copy(healedPgrst204Count = it.healedPgrst204Count + 1) }
              continue
            }
          }

          checkAndRecordQuotaRestriction(resp.code, bodyStr)
          return Result.failure(Exception("Supabase $tableName patch HTTP ${resp.code}: $bodyStr"))
        }
      } catch (io: IOException) {
        if (!networkRetried) {
          networkRetried = true
          _selfHealingStatus.update { it.copy(healedNetworkRetryCount = it.healedNetworkRetryCount + 1) }
          try {
            Thread.sleep(300L)
          } catch (_: InterruptedException) {}
          continue
        }
        return Result.failure(io)
      } catch (e: Exception) {
        return Result.failure(e)
      }
    }
  }

  private fun extractPgrst204MissingColumn(errorBody: String): String? {
    val pgrstRegex = Regex("""Could not find the ['"]([a-zA-Z0-9_]+)['"] column""", RegexOption.IGNORE_CASE)
    pgrstRegex.find(errorBody)?.groupValues?.getOrNull(1)?.let { return it }
    val pgRegex = Regex("""column ['"]?([a-zA-Z0-9_]+)['"]? of relation""", RegexOption.IGNORE_CASE)
    return pgRegex.find(errorBody)?.groupValues?.getOrNull(1)
  }

  private fun extractPostgrestErrorMessage(body: String): String {
    return try {
      val obj = JSONObject(body)
      listOf("message", "error_description", "error", "details", "hint")
        .mapNotNull { key -> obj.optNullableString(key) }
        .firstOrNull { it.isNotBlank() }
        ?: body
    } catch (_: Exception) {
      body
    }
  }

  private fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = optString(key).trim()
    return if (raw.isBlank() || raw.equals("null", ignoreCase = true)) null else raw
  }
}
