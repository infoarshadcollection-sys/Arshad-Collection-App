package com.example.data.supabase

import android.net.Uri
import android.util.Log
import com.example.data.model.Product
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

interface SupabaseRealtimeListener {
  fun onProductUpserted(product: Product)
  fun onProductDeleted(supabaseId: String)
  fun onCategoryChanged()
  fun onBannerChanged() {}
  fun onCouponChanged() {}
  fun onSettingsChanged() {}
  fun onOrderUpserted(orderNumber: String)
  fun onOrderDeleted(orderNumber: String)
  fun onNotificationReceived(notification: RemoteNotificationRecord)
  fun onFlashSaleChanged() {}
  fun onReturnExchangeChanged() {}
  fun onAccountDeletionChanged() {}
  fun onReviewChanged() {}
  fun onCustomerProfileChanged() {}
  fun onCourierChanged() {}
  fun onCartChanged() {}
  fun onWishlistChanged() {}
  fun onSavedAddressChanged() {}
  fun onProductAlertChanged() {}
  fun onConnectionChanged(isConnected: Boolean)
}

class SupabaseRealtimeManager(
  private val config: SupabaseConfig,
  private val client: SupabaseClient,
  private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
) {

  companion object {
    private const val TAG = "SupabaseRealtime"
    private const val HEARTBEAT_INTERVAL_MS = 25000L
  }

  private val _connectionState = MutableStateFlow<RealtimeConnectionState>(RealtimeConnectionState.Disconnected)
  val connectionState: StateFlow<RealtimeConnectionState> = _connectionState.asStateFlow()

  private val _channelStatuses = MutableStateFlow<Map<String, String>>(emptyMap())
  val channelStatuses: StateFlow<Map<String, String>> = _channelStatuses.asStateFlow()

  private var webSocket: WebSocket? = null
  private var heartbeatJob: Job? = null
  private var reconnectJob: Job? = null
  private val refCounter = AtomicInteger(1)
  private var listener: SupabaseRealtimeListener? = null
  private var isIntentionallyClosed = false

  private val okHttpClient = OkHttpClient.Builder()
    .readTimeout(0, TimeUnit.MILLISECONDS) // Keep-alive for websockets
    .connectTimeout(15, TimeUnit.SECONDS)
    .pingInterval(20, TimeUnit.SECONDS)
    .build()

  fun setListener(listener: SupabaseRealtimeListener?) {
    this.listener = listener
  }

  fun connect() {
    if (!config.isConfigured()) {
      Log.d(TAG, "Cannot connect to Realtime: Supabase credentials not configured.")
      _connectionState.value = RealtimeConnectionState.Disconnected
      return
    }
    if (client.isQuotaRestricted()) {
      Log.d(TAG, "Skipping Realtime connection: Supabase quota temporarily restricted.")
      _connectionState.value = RealtimeConnectionState.Disconnected
      return
    }

    if (_connectionState.value is RealtimeConnectionState.Connected ||
      _connectionState.value is RealtimeConnectionState.Connecting) {
      return
    }

    isIntentionallyClosed = false
    _connectionState.value = RealtimeConnectionState.Connecting

    val rawUrl = config.getSupabaseUrl()
    val anonKey = config.getAnonKey()

    try {
      val parsedUri = Uri.parse(rawUrl)
      val host = parsedUri.host ?: return
      val portSuffix = if (parsedUri.port > 0) ":${parsedUri.port}" else ""
      val scheme = if (parsedUri.scheme.equals("http", ignoreCase = true)) "ws" else "wss"
      val wsUrl = "$scheme://$host$portSuffix/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"

      val authBearer = client.getRealtimeBearerToken().ifBlank { anonKey }
      val request = Request.Builder()
        .url(wsUrl)
        .addHeader("apikey", anonKey)
        .addHeader("Authorization", "Bearer $authBearer")
        .build()

      webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          Log.d(TAG, "Supabase Realtime WebSocket connected.")
          _connectionState.value = RealtimeConnectionState.Connected("products")
          listener?.onConnectionChanged(true)
          startHeartbeat()
          subscribeToChannels(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
          handleIncomingMessage(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
          Log.d(TAG, "WebSocket closing: $code / $reason")
          webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          Log.d(TAG, "WebSocket closed: $code / $reason")
          _connectionState.value = RealtimeConnectionState.Disconnected
          listener?.onConnectionChanged(false)
          stopHeartbeat()
          scheduleReconnect()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          Log.w(TAG, "WebSocket failure: ${t.message}")
          _connectionState.value = RealtimeConnectionState.Error(t.message ?: "Connection failure")
          listener?.onConnectionChanged(false)
          stopHeartbeat()
          scheduleReconnect()
        }
      })
    } catch (e: Exception) {
      Log.e(TAG, "Error initiating realtime connection", e)
      _connectionState.value = RealtimeConnectionState.Error(e.message ?: "Failed to connect")
      scheduleReconnect()
    }
  }

  fun disconnect() {
    isIntentionallyClosed = true
    stopHeartbeat()
    reconnectJob?.cancel()
    webSocket?.close(1000, "App paused or disconnected")
    webSocket = null
    _connectionState.value = RealtimeConnectionState.Disconnected
    _channelStatuses.value = emptyMap()
  }

  fun reconnect() {
    disconnect()
    connect()
  }

  private fun subscribeToChannels(ws: WebSocket) {
    val productsTable = client.schemaInfo.detectedProductsTable.ifBlank { "products" }
    val categoriesTable = client.schemaInfo.detectedCategoriesTable.ifBlank { "categories" }

    // Join products postgres_changes
    val productsJoinMsg = JSONObject().apply {
      put("topic", "realtime:public:$productsTable")
      put("event", "phx_join")
      put("ref", refCounter.getAndIncrement().toString())
      put("payload", JSONObject().apply {
        put("config", JSONObject().apply {
          put("broadcast", JSONObject().apply { put("self", false) })
          put("presence", JSONObject().apply { put("key", "") })
          put("postgres_changes", JSONArray().apply {
            put(JSONObject().apply {
              put("event", "*")
              put("schema", "public")
              put("table", productsTable)
            })
          })
        })
      })
    }
    ws.send(productsJoinMsg.toString())

    // Join categories postgres_changes
    val categoriesJoinMsg = JSONObject().apply {
      put("topic", "realtime:public:$categoriesTable")
      put("event", "phx_join")
      put("ref", refCounter.getAndIncrement().toString())
      put("payload", JSONObject().apply {
        put("config", JSONObject().apply {
          put("broadcast", JSONObject().apply { put("self", false) })
          put("presence", JSONObject().apply { put("key", "") })
          put("postgres_changes", JSONArray().apply {
            put(JSONObject().apply {
              put("event", "*")
              put("schema", "public")
              put("table", categoriesTable)
            })
          })
        })
      })
    }
    ws.send(categoriesJoinMsg.toString())

    // Join orders postgres_changes (Realtime order sync for Admin & Customers)
    val ordersJoinMsg = JSONObject().apply {
      put("topic", "realtime:public:orders")
      put("event", "phx_join")
      put("ref", refCounter.getAndIncrement().toString())
      put("payload", JSONObject().apply {
        put("config", JSONObject().apply {
          put("broadcast", JSONObject().apply { put("self", false) })
          put("presence", JSONObject().apply { put("key", "") })
          put("postgres_changes", JSONArray().apply {
            put(JSONObject().apply {
              put("event", "*")
              put("schema", "public")
              put("table", "orders")
            })
          })
        })
      })
    }
    ws.send(ordersJoinMsg.toString())

    // Join notifications postgres_changes (Realtime push broadcast sync for all open customer apps)
    val notificationsJoinMsg = JSONObject().apply {
      put("topic", "realtime:public:notifications")
      put("event", "phx_join")
      put("ref", refCounter.getAndIncrement().toString())
      put("payload", JSONObject().apply {
        put("config", JSONObject().apply {
          put("broadcast", JSONObject().apply { put("self", false) })
          put("presence", JSONObject().apply { put("key", "") })
          put("postgres_changes", JSONArray().apply {
            put(JSONObject().apply {
              put("event", "INSERT")
              put("schema", "public")
              put("table", "notifications")
            })
          })
        })
      })
    }
    ws.send(notificationsJoinMsg.toString())

    val bannersTable = client.schemaInfo.detectedBannersTable.ifBlank { "banners" }
    val flashSalesTable = client.schemaInfo.detectedFlashSalesTable.ifBlank { "flash_sales" }
    val couponsTable = client.schemaInfo.detectedCouponsTable.ifBlank { "coupons" }
    val settingsTable = client.schemaInfo.detectedSettingsTable.ifBlank { "store_settings" }

    _channelStatuses.value = linkedMapOf(
      productsTable to "JOINING",
      categoriesTable to "JOINING",
      bannersTable to "JOINING",
      flashSalesTable to "JOINING",
      couponsTable to "JOINING",
      settingsTable to "JOINING",
      "couriers" to "JOINING",
      "orders" to "JOINING",
      "notifications" to "JOINING",
      "return_exchange_requests" to "JOINING",
      "account_deletion_requests" to "JOINING",
      "product_reviews" to "JOINING",
      "customer_profiles" to "JOINING",
      "cart_items" to "JOINING",
      "wishlist_items" to "JOINING",
      "saved_addresses" to "JOINING",
      "product_alerts" to "JOINING"
    )

    listOf(
      bannersTable,
      flashSalesTable,
      couponsTable,
      settingsTable,
      "couriers",
      "return_exchange_requests",
      "account_deletion_requests",
      "product_reviews",
      "customer_profiles",
      "cart_items",
      "wishlist_items",
      "saved_addresses",
      "product_alerts"
    ).distinct().forEach { tbl ->
      ws.send(buildJoinMessage(tbl, "*"))
    }

    Log.d(TAG, "Sent join subscriptions for Supabase tables including catalog, orders, store config, and user sync channels")
  }

  private fun buildJoinMessage(table: String, eventFilter: String = "*"): String {
    return JSONObject().apply {
      put("topic", "realtime:public:$table")
      put("event", "phx_join")
      put("ref", refCounter.getAndIncrement().toString())
      put("payload", JSONObject().apply {
        put("config", JSONObject().apply {
          put("broadcast", JSONObject().apply { put("self", false) })
          put("presence", JSONObject().apply { put("key", "") })
          put("postgres_changes", JSONArray().apply {
            put(JSONObject().apply {
              put("event", eventFilter)
              put("schema", "public")
              put("table", table)
            })
          })
        })
      })
    }.toString()
  }

  private fun startHeartbeat() {
    heartbeatJob?.cancel()
    heartbeatJob = scope.launch {
      while (isActive) {
        delay(HEARTBEAT_INTERVAL_MS)
        try {
          val heartbeat = JSONObject().apply {
            put("topic", "phoenix")
            put("event", "heartbeat")
            put("payload", JSONObject())
            put("ref", refCounter.getAndIncrement().toString())
          }
          webSocket?.send(heartbeat.toString())
        } catch (e: Exception) {
          Log.w(TAG, "Heartbeat failed: ${e.message}")
        }
      }
    }
  }

  private fun stopHeartbeat() {
    heartbeatJob?.cancel()
    heartbeatJob = null
  }

  private fun scheduleReconnect() {
    if (isIntentionallyClosed || client.isQuotaRestricted()) return
    reconnectJob?.cancel()
    reconnectJob = scope.launch {
      delay(5000L) // Wait 5 seconds before reconnecting
      if (!isIntentionallyClosed && config.isConfigured() && !client.isQuotaRestricted()) {
        Log.d(TAG, "Attempting Supabase Realtime reconnection...")
        connect()
      }
    }
  }

  private fun handleIncomingMessage(text: String) {
    try {
      val obj = JSONObject(text)
      val event = obj.optString("event")
      val topic = obj.optString("topic")

      if (event == "phx_reply" && topic.startsWith("realtime:public:")) {
        val table = topic.removePrefix("realtime:public:")
        val payload = obj.optJSONObject("payload")
        val status = payload?.optString("status").orEmpty()
        val label = if (status.equals("ok", ignoreCase = true)) {
          "SUBSCRIBED"
        } else {
          val reason = payload?.optJSONObject("response")?.optString("reason")
            ?.ifBlank { payload.opt("response")?.toString().orEmpty() }
            .orEmpty()
          "ERROR${if (reason.isNotBlank()) ": $reason" else ""}"
        }
        _channelStatuses.value = _channelStatuses.value.toMutableMap().apply { put(table, label) }
        return
      }

      if (event == "postgres_changes") {
        val payload = obj.optJSONObject("payload") ?: return
        val data = payload.optJSONObject("data") ?: return
        val eventType = data.optString("type") // INSERT, UPDATE, DELETE
        val record = data.optJSONObject("record")
        val oldRecord = data.optJSONObject("old_record")

        Log.d(TAG, "Realtime Postgres Event received: $eventType on $topic")
        val tableName = topic.removePrefix("realtime:public:").lowercase()

        when (tableName) {
          "categories", "category" -> {
            listener?.onCategoryChanged()
            return
          }
          "banners", "home_banners" -> {
            listener?.onBannerChanged()
            return
          }
          "coupons" -> {
            listener?.onCouponChanged()
            return
          }
          "store_settings", "app_settings" -> {
            listener?.onSettingsChanged()
            return
          }
          "notifications" -> {
            if (eventType == "INSERT" && record != null) {
              val remoteNotif = client.parseNotificationFromJson(record)
              if (remoteNotif != null) {
                Log.d(TAG, "Realtime notification event received: id=${remoteNotif.id}, type=${remoteNotif.type}")
                listener?.onNotificationReceived(remoteNotif)
              }
            }
            return
          }
          "flash_sales" -> {
            Log.d(TAG, "Realtime flash_sales event ($eventType) received")
            listener?.onFlashSaleChanged()
            return
          }
          "return_exchange_requests" -> {
            listener?.onReturnExchangeChanged()
            return
          }
          "account_deletion_requests" -> {
            listener?.onAccountDeletionChanged()
            return
          }
          "product_reviews" -> {
            listener?.onReviewChanged()
            return
          }
          "customer_profiles" -> {
            listener?.onCustomerProfileChanged()
            return
          }
          "couriers" -> {
            listener?.onCourierChanged()
            return
          }
          "cart_items" -> {
            listener?.onCartChanged()
            return
          }
          "wishlist_items" -> {
            listener?.onWishlistChanged()
            return
          }
          "saved_addresses" -> {
            listener?.onSavedAddressChanged()
            return
          }
          "product_alerts" -> {
            listener?.onProductAlertChanged()
            return
          }
          "orders" -> {
            val orderNumber = when {
              record?.has("order_number") == true -> record.optString("order_number")
              oldRecord?.has("order_number") == true -> oldRecord.optString("order_number")
              record?.has("id") == true -> record.optString("id")
              else -> ""
            }
            Log.d(TAG, "Realtime order event ($eventType) on orders table for orderNumber='$orderNumber'")
            if (eventType == "DELETE") {
              listener?.onOrderDeleted(orderNumber)
            } else {
              listener?.onOrderUpserted(orderNumber)
            }
            return
          }
        }

        when (eventType) {
          "INSERT", "UPDATE" -> {
            if (record != null) {
              val product = client.parseProductFromJson(record)
              if (product != null) {
                listener?.onProductUpserted(product)
              }
            }
          }
          "DELETE" -> {
            val idToDelete = when {
              oldRecord?.has("id") == true -> oldRecord.opt("id")?.toString()
              oldRecord?.has("product_id") == true -> oldRecord.opt("product_id")?.toString()
              record?.has("id") == true -> record.opt("id")?.toString()
              else -> null
            }
            if (!idToDelete.isNullOrBlank()) {
              listener?.onProductDeleted(idToDelete)
            }
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error handling incoming realtime message: ${e.message}")
    }
  }
}
