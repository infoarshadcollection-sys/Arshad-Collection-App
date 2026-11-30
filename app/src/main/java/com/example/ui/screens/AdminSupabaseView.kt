package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.FirebaseAuthBridgeState
import com.example.data.supabase.RealtimeConnectionState
import com.example.data.supabase.SupabaseSyncStatus
import com.example.ui.components.FirebaseGoogleAuthBanner
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AdminSupabaseView(
  viewModel: ShopViewModel,
  modifier: Modifier = Modifier
) {
  val syncStatus by viewModel.syncStatus.collectAsState()
  val realtimeState by viewModel.realtimeState.collectAsState()
  val realtimeChannels by viewModel.realtimeChannels.collectAsState()
  val lastSyncTime by viewModel.lastSyncTime.collectAsState()
  val isConfigured by viewModel.isSupabaseConfigured.collectAsState()
  val liveReport by viewModel.liveBackendReport.collectAsState()
  val isVerifying by viewModel.isVerifyingBackend.collectAsState()
  val selfHealingStatus by viewModel.selfHealingStatus.collectAsState()
  val supabaseAuthEmail by viewModel.supabaseAuthEmail.collectAsState()
  val isSupabaseAuthenticated by viewModel.isSupabaseSessionAuthenticated.collectAsState()
  val isAuthenticatingSupabase by viewModel.isAuthenticatingSupabase.collectAsState()
  val supabaseAuthError by viewModel.supabaseAuthError.collectAsState()
  val firebaseSnapshot by viewModel.firebaseSyncSnapshot.collectAsState()
  val firebaseAuthState by viewModel.firebaseAuthState.collectAsState()
  val isTestingFirebase by viewModel.isTestingFirebase.collectAsState()
  val firebaseTestResult by viewModel.firebaseTestResultMessage.collectAsState()

  val config = viewModel.repository.supabaseConfig
  val client = viewModel.repository.supabaseClient

  var showEditDialog by remember { mutableStateOf(false) }

  LaunchedEffect(isConfigured) {
    if (isConfigured && liveReport == null) {
      viewModel.verifyLiveSupabaseBackend()
    }
  }

  val formattedTime = remember(lastSyncTime) {
    if (lastSyncTime > 0) {
      SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()).format(Date(lastSyncTime))
    } else "Never"
  }

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // 1. Header Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(
              imageVector = Icons.Default.CloudSync,
              contentDescription = null,
              tint = GoldPrimary,
              modifier = Modifier.size(28.dp)
            )
            Column {
              Text(
                text = "Supabase Backend Integration",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "Single Source of Truth for Products & Categories",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryDark
              )
            }
          }

          HorizontalDivider(color = BlackCardBorder)

          // Status Badges
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            // Configuration Badge
            Surface(
              color = if (isConfigured) GreenStock.copy(alpha = 0.15f) else RedDiscount.copy(alpha = 0.15f),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text("Database Status", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                Text(
                  text = if (isConfigured) "Connected" else "Not Configured",
                  color = if (isConfigured) GreenStock else RedDiscount,
                  fontWeight = FontWeight.Bold,
                  fontSize = 13.sp
                )
              }
            }

            // Realtime Badge
            val (rtText, rtColor) = when (realtimeState) {
              is RealtimeConnectionState.Connected -> "Live Connected" to GreenStock
              is RealtimeConnectionState.Connecting -> "Connecting..." to GoldPrimary
              is RealtimeConnectionState.Error -> "Offline / Reconnecting" to RedDiscount
              RealtimeConnectionState.Disconnected -> "Disconnected" to TextSecondaryDark
            }

            Surface(
              color = rtColor.copy(alpha = 0.15f),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.weight(1f)
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text("Supabase Realtime", style = MaterialTheme.typography.labelSmall, color = TextSecondaryDark)
                Text(
                  text = rtText,
                  color = rtColor,
                  fontWeight = FontWeight.Bold,
                  fontSize = 13.sp
                )
              }
            }
          }

          Text(
            text = "Last Synced: $formattedTime",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryDark
          )

          // Sync Action Button
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Button(
              onClick = { viewModel.refreshFromSupabase(force = true) },
              modifier = Modifier.weight(1f),
              colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = BlackMain
              ),
              shape = RoundedCornerShape(8.dp),
              enabled = syncStatus !is SupabaseSyncStatus.Syncing
            ) {
              if (syncStatus is SupabaseSyncStatus.Syncing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  color = BlackMain,
                  strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Syncing...", fontWeight = FontWeight.Bold)
              } else {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sync Live Data Now", fontWeight = FontWeight.Bold)
              }
            }

            OutlinedButton(
              onClick = { showEditDialog = true },
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary)
            ) {
              Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Config")
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedButton(
              onClick = { viewModel.verifyLiveSupabaseBackend() },
              enabled = isConfigured && !isVerifying,
              modifier = Modifier
                .weight(1f)
                .testTag("verify_supabase_schema_button"),
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary)
            ) {
              if (isVerifying) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = GoldPrimary, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Verifying...", fontSize = 12.sp)
              } else {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Verify Schema & RLS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
              }
            }

            Button(
              onClick = { viewModel.runAutomaticSelfHealingSync() },
              enabled = isConfigured && !isVerifying && !selfHealingStatus.isHealing,
              modifier = Modifier
                .weight(1f)
                .testTag("auto_heal_sync_button"),
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = BlackSurfaceVariant,
                contentColor = GoldPrimary
              )
            ) {
              if (selfHealingStatus.isHealing) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = GoldPrimary, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Healing...", fontSize = 12.sp)
              } else {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Auto-Heal & Sync", fontSize = 12.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }

    // 1b. Automatic Self-Healing & Schema Engine Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
              Text(
                text = "Self-Healing & Auto-Migration",
                style = MaterialTheme.typography.titleSmall,
                color = GoldPrimary,
                fontWeight = FontWeight.Bold
              )
            }
            val healBadgeColor = when {
              selfHealingStatus.isHealing -> GoldPrimary
              selfHealingStatus.serverMigrationActive -> GreenStock
              else -> Color(0xFF90CAF9)
            }
            Surface(
              color = healBadgeColor.copy(alpha = 0.15f),
              shape = RoundedCornerShape(12.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, healBadgeColor.copy(alpha = 0.5f))
            ) {
              Text(
                text = when {
                  selfHealingStatus.isHealing -> "HEALING"
                  selfHealingStatus.serverMigrationActive -> "SERVER ACTIVE"
                  else -> "AUTO-MONITOR"
                },
                color = healBadgeColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              )
            }
          }

          Text(
            text = selfHealingStatus.lastHealSummary,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            listOf(
              "PGRST205" to selfHealingStatus.healedPgrst205Count,
              "PGRST204" to selfHealingStatus.healedPgrst204Count,
              "RLS 42501" to selfHealingStatus.healedRls42501Count,
              "Retries" to selfHealingStatus.healedNetworkRetryCount
            ).forEach { (label, count) ->
              Surface(
                color = BlackSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Text(label, fontSize = 10.sp, color = TextSecondaryDark)
                  Text(
                    text = "$count",
                    fontSize = 13.sp,
                    color = if (count > 0) GreenStock else Color.White,
                    fontWeight = FontWeight.Bold
                  )
                }
              }
            }
          }
        }
      }
    }

    // 1c. Admin Cloud Auth Session (JWT for RLS-protected writes)
    item {
      var adminAuthEmail by remember(supabaseAuthEmail) {
        mutableStateOf(supabaseAuthEmail.ifBlank { "info@arshadcollection.store" })
      }
      var adminAuthPassword by remember { mutableStateOf("") }
      var showAuthPassword by remember { mutableStateOf(false) }

      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(
                imageVector = Icons.Default.AdminPanelSettings,
                contentDescription = "Admin Cloud Auth Session",
                tint = GoldPrimary,
                modifier = Modifier.size(20.dp)
              )
              Text(
                text = "Admin Cloud Auth Session",
                style = MaterialTheme.typography.titleSmall,
                color = GoldPrimary,
                fontWeight = FontWeight.Bold
              )
            }
            Surface(
              color = (if (isSupabaseAuthenticated) GreenStock else OrangeWarning).copy(alpha = 0.15f),
              shape = RoundedCornerShape(12.dp),
              border = androidx.compose.foundation.BorderStroke(
                1.dp,
                (if (isSupabaseAuthenticated) GreenStock else OrangeWarning).copy(alpha = 0.5f)
              )
            ) {
              Text(
                text = if (isSupabaseAuthenticated) "JWT ACTIVE" else "SIGN IN NEEDED",
                color = if (isSupabaseAuthenticated) GreenStock else OrangeWarning,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              )
            }
          }

          Text(
            text = if (isSupabaseAuthenticated) {
              "Signed into Supabase Auth as ${supabaseAuthEmail.ifBlank { "admin" }}. All admin mutations use your authenticated JWT."
            } else {
              "Sign in with your Supabase Admin Auth account so RLS-protected product, banner, flash sale, and order updates succeed."
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryDark
          )

          if (!isSupabaseAuthenticated) {
            OutlinedTextField(
              value = adminAuthEmail,
              onValueChange = { adminAuthEmail = it },
              label = { Text("Admin Email") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("supabase_admin_auth_email_input")
            )
            OutlinedTextField(
              value = adminAuthPassword,
              onValueChange = { adminAuthPassword = it },
              label = { Text("Supabase Auth Password") },
              singleLine = true,
              visualTransformation = if (showAuthPassword) VisualTransformation.None else PasswordVisualTransformation(),
              trailingIcon = {
                IconButton(onClick = { showAuthPassword = !showAuthPassword }) {
                  Icon(
                    imageVector = if (showAuthPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (showAuthPassword) "Hide password" else "Show password",
                    tint = TextSecondaryDark
                  )
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("supabase_admin_auth_password_input")
            )
            if (!supabaseAuthError.isNullOrBlank()) {
              Text(
                text = supabaseAuthError.orEmpty(),
                color = RedDiscount,
                style = MaterialTheme.typography.bodySmall
              )
            }
            Button(
              onClick = { viewModel.signInAdminSupabaseCloud(adminAuthEmail, adminAuthPassword) },
              enabled = isConfigured && !isAuthenticatingSupabase && adminAuthEmail.isNotBlank() && adminAuthPassword.isNotBlank(),
              colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("supabase_admin_auth_signin_button")
            ) {
              if (isAuthenticatingSupabase) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = BlackMain, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Authenticating...", fontWeight = FontWeight.Bold)
              } else {
                Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Authenticate Cloud Admin Session", fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }

    // 2. Status message / error alert
    if (syncStatus is SupabaseSyncStatus.Error) {
      item {
        Surface(
          color = Color(0xFF331515),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, RedDiscount.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RedDiscount)
            Text(
              text = (syncStatus as SupabaseSyncStatus.Error).message,
              color = Color(0xFFFFB4AB),
              style = MaterialTheme.typography.bodySmall
            )
          }
        }
      }
    }

    if (syncStatus is SupabaseSyncStatus.Success) {
      item {
        Surface(
          color = Color(0xFF132B1B),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, GreenStock.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = GreenStock)
            Text(
              text = "Successfully synchronized ${(syncStatus as SupabaseSyncStatus.Success).productCount} products with Supabase!",
              color = Color(0xFF8CF49C),
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }
    }

    // 3. Schema, RLS & Realtime Live Verification Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "Live Schema, RLS & Realtime Audit",
              style = MaterialTheme.typography.titleSmall,
              color = GoldPrimary,
              fontWeight = FontWeight.Bold
            )
            val reportSnapshot = liveReport
            if (reportSnapshot != null) {
              val badgeColor = if (reportSnapshot.isFullyVerified) GreenStock else OrangeWarning
              Surface(
                color = badgeColor.copy(alpha = 0.15f),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f))
              ) {
                Text(
                  text = if (reportSnapshot.isFullyVerified) "ALL VERIFIED" else "MIGRATION NEEDED",
                  color = badgeColor,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
              }
            }
          }

          val report = liveReport
          if (report != null) {
            if (!report.openApiReachable && report.openApiError.isNotBlank()) {
              Text(
                text = "REST OpenAPI notice: ${report.openApiError}",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFFB4AB)
              )
            }

            report.tableResults.forEach { tbl ->
              val rtStatus = realtimeChannels[tbl.tableName].orEmpty()
              val statusColor = when {
                tbl.isHealthy -> GreenStock
                tbl.errorCode == "PGRST205" -> RedDiscount
                else -> OrangeWarning
              }
              val statusText = when {
                tbl.isHealthy -> "HTTP 200 OK (${tbl.rowCountSampled} rows)"
                tbl.errorCode == "PGRST205" -> "PGRST205 HTTP 404 (Missing)"
                tbl.missingColumns.isNotEmpty() && tbl.rlsReadable ->
                  "Missing cols: ${tbl.missingColumns.joinToString(", ")}"
                tbl.errorMessage.isNotBlank() -> tbl.errorCode.ifBlank { "Error" }
                else -> "Pending check"
              }
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .background(BlackSurfaceVariant, RoundedCornerShape(8.dp))
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = tbl.tableName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                  )
                  Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold
                  )
                }
                if (rtStatus.isNotBlank()) {
                  Text(
                    text = "Realtime: $rtStatus",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (rtStatus == "SUBSCRIBED") GreenStock.copy(alpha = 0.85f) else TextSecondaryDark,
                    fontSize = 11.sp
                  )
                }
                if (!tbl.isHealthy && tbl.errorMessage.isNotBlank()) {
                  Text(
                    text = tbl.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFB4AB),
                    fontSize = 11.sp
                  )
                }
              }
            }

            if (report.migrationRequired) {
              Surface(
                color = Color(0xFF332211),
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, OrangeWarning.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Text(
                    text = "Auto-Recovery Service Pending",
                    color = OrangeWarning,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall
                  )
                  Text(
                    text = "Missing tables or RLS rules are automatically repaired on the backend via the auto-migrate-sync Edge Function without manual scripts. Tap below to re-trigger server auto-migration and sync now.",
                    color = TextPrimaryDark,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp
                  )
                  Button(
                    onClick = { viewModel.runAutomaticSelfHealingSync() },
                    enabled = !isVerifying && !selfHealingStatus.isHealing,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("retry_auto_heal_button")
                  ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry Auto-Heal Sync", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                }
              }
            }
          } else {
            val schemaInfo = client?.schemaInfo
            val productsTable = schemaInfo?.detectedProductsTable?.ifBlank { "products" } ?: "products"
            val categoriesTable = schemaInfo?.detectedCategoriesTable?.ifBlank { "categories" } ?: "categories"

            @Composable
            fun TableStatusRow(label: String, table: String, detected: Boolean = true) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondaryDark)
                Text(
                  text = if (detected) table else "$table (pending)",
                  style = MaterialTheme.typography.bodyMedium,
                  color = if (detected) Color.White else OrangeWarning,
                  fontWeight = FontWeight.Bold
                )
              }
            }

            TableStatusRow("Products Table:", productsTable)
            TableStatusRow("Categories Table:", categoriesTable)
            TableStatusRow("Orders & Inventory:", "orders, order_items")
            TableStatusRow("Customers & Reviews:", "customer_profiles, product_reviews")
            TableStatusRow("Spin & Win Wheel:", "spin_wheel_spins (RPC)")
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text("Images Storage:", style = MaterialTheme.typography.bodyMedium, color = TextSecondaryDark)
            Text(config?.getStorageBucket() ?: "products", style = MaterialTheme.typography.bodyMedium, color = Color.White, fontWeight = FontWeight.Bold)
          }

          HorizontalDivider(color = BlackCardBorder)

          Text(
            text = "Dual-Backend Sync Architecture:",
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimaryDark,
            fontWeight = FontWeight.Bold
          )

          listOf(
            "Website + Android Shared (Supabase): Products, Categories, Customers, Orders, Inventory, Reviews, Notifications & Spin & Win.",
            "Android-Only (Firebase Firestore): Flash Sales, Homepage Banners, Admin Coupons, App Store Settings, Return Requests & Account Deletions.",
            "Website database and frontend remain completely untouched by Android-only Firebase collections.",
            "Unpublished or deleted items reconcile automatically in real time across devices.",
            "Security: Both Supabase RLS and Firestore Security Rules validate short-lived authenticated JWT/Custom Tokens. Privileged keys never ship in the APK."
          ).forEach { note ->
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top
            ) {
              Text("•", color = GoldPrimary, fontWeight = FontWeight.Bold)
              Text(note, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = TextSecondaryDark)
            }
          }
        }
      }
    }

    // 4. Supabase Edge Function: resend-email System
    item {
      var isSendingTestEmail by remember { mutableStateOf(false) }
      var testEmailMessage by remember { mutableStateOf<String?>(null) }
      var testEmailSuccess by remember { mutableStateOf<Boolean?>(null) }

      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text(
                text = "Resend Email Notification System",
                style = MaterialTheme.typography.titleSmall,
                color = GoldPrimary,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "Supabase Edge Function: resend-email",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryDark
              )
            }
            Surface(
              color = Color(0xFF132B1B),
              shape = RoundedCornerShape(12.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, GreenStock.copy(alpha = 0.5f))
            ) {
              Text(
                text = "ACTIVE",
                color = GreenStock,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
              )
            }
          }

          HorizontalDivider(color = BlackCardBorder)

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Function URL:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                "resend-email",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                fontWeight = FontWeight.Medium
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Admin Recipient:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                "info@arshadcollection.store",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF90CAF9),
                fontWeight = FontWeight.Medium
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Customer Recipient:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                "Customer Checkout Email",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                fontWeight = FontWeight.Medium
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Security / RESEND_API_KEY:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                "Protected on Server (No Frontend Leak)",
                style = MaterialTheme.typography.bodySmall,
                color = GreenStock,
                fontWeight = FontWeight.Medium
              )
            }
          }

          if (testEmailMessage != null) {
            Surface(
              color = if (testEmailSuccess == true) Color(0xFF132B1B) else Color(0xFF2D1616),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Text(
                text = testEmailMessage ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = if (testEmailSuccess == true) Color(0xFF8CF49C) else Color(0xFFFFB4AB),
                modifier = Modifier.padding(10.dp)
              )
            }
          }

          Button(
            onClick = {
              isSendingTestEmail = true
              testEmailMessage = null
              viewModel.testSupabaseEmail { success, msg ->
                isSendingTestEmail = false
                testEmailSuccess = success
                testEmailMessage = msg
              }
            },
            enabled = !isSendingTestEmail,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
              containerColor = BlackSurfaceVariant,
              contentColor = GoldPrimary
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(8.dp)
          ) {
            if (isSendingTestEmail) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = GoldPrimary,
                strokeWidth = 2.dp
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Dispatching Test via Edge Function...", color = GoldPrimary)
            } else {
              Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldPrimary)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Send Test Email via Edge Function", color = GoldPrimary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }

    // 5. Firebase Firestore (Android-Only Operations) + Telemetry Services
    item {
      val fbStatus = remember { viewModel.getFirebaseServicesStatus() }
      val authStateLabel = when (val st = firebaseAuthState) {
        is FirebaseAuthBridgeState.Authenticated ->
          if (st.isAdmin) "Admin Authorized (${st.authProvider})" else "Customer (${st.authProvider})"
        FirebaseAuthBridgeState.Authenticating -> "Authenticating..."
        FirebaseAuthBridgeState.SignedOut -> "Google Sign-In Available"
        is FirebaseAuthBridgeState.Error ->
          if (st.needsGoogleSignIn || st.isBridgeMissingConfig) "Authorize with Google" else "Auth Error"
      }
      val authStateColor = when (val st = firebaseAuthState) {
        is FirebaseAuthBridgeState.Authenticated -> if (st.isAdmin) GreenStock else OrangeWarning
        FirebaseAuthBridgeState.Authenticating -> GoldPrimary
        FirebaseAuthBridgeState.SignedOut -> GoldPrimary
        is FirebaseAuthBridgeState.Error -> OrangeWarning
      }

      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Firebase Firestore (Android Modules) & Telemetry",
                style = MaterialTheme.typography.titleSmall,
                color = GoldPrimary,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = "Flash Sales, Banners, Coupons, App Settings, Returns, Account Deletions + FCM",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondaryDark
              )
            }
            Surface(
              color = if (firebaseSnapshot.connected) Color(0xFF132B1B) else if (fbStatus.isFirebaseConfigured) BlackSurfaceVariant else Color(0xFF331515),
              shape = RoundedCornerShape(12.dp),
              border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (firebaseSnapshot.connected) GreenStock.copy(alpha = 0.5f) else GoldPrimary.copy(alpha = 0.4f)
              )
            ) {
              Text(
                text = when {
                  firebaseSnapshot.connected -> "CONNECTED"
                  fbStatus.isFirebaseConfigured -> "CONFIGURED"
                  else -> "ADD CONFIG"
                },
                color = if (firebaseSnapshot.connected) GreenStock else GoldPrimary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
              )
            }
          }

          HorizontalDivider(color = BlackCardBorder)

          if (firebaseSnapshot.databaseId.isNotBlank()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Firestore Database:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                text = firebaseSnapshot.databaseId,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White,
                fontWeight = FontWeight.Medium
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text("Firebase Write Auth:", style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
            Text(
              text = authStateLabel,
              style = MaterialTheme.typography.bodySmall,
              color = authStateColor,
              fontWeight = FontWeight.SemiBold
            )
          }

          FirebaseGoogleAuthBanner(
            firebaseAuthState = firebaseAuthState,
            requireAdminPrivileges = true,
            onAuthCompleted = { viewModel.onFirebaseGoogleAuthCompleted() },
            onSignOutFirebase = { viewModel.signOutFirebaseGoogle() },
            buttonTestTag = "diagnostics_firebase_google_auth_button",
            compact = false
          )

          // Live Firestore document counts
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            listOf(
              "Flash Sales" to firebaseSnapshot.flashSalesCount,
              "Banners" to firebaseSnapshot.bannersCount,
              "Coupons" to firebaseSnapshot.couponsCount
            ).forEach { (label, count) ->
              Surface(
                color = BlackSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Text(label, fontSize = 10.sp, color = TextSecondaryDark)
                  Text("$count", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            listOf(
              "Settings" to if (firebaseSnapshot.hasStoreSettings) "Live" else "Default",
              "Returns" to "${firebaseSnapshot.returnRequestsCount}",
              "Deletions" to "${firebaseSnapshot.deletionRequestsCount}"
            ).forEach { (label, value) ->
              Surface(
                color = BlackSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  horizontalAlignment = Alignment.CenterHorizontally
                ) {
                  Text(label, fontSize = 10.sp, color = TextSecondaryDark)
                  Text(value, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
              }
            }
          }

          HorizontalDivider(color = BlackCardBorder)

          val services = listOf(
            "Cloud Messaging (FCM Push)" to fbStatus.pushNotificationsActive,
            "Firebase Analytics" to fbStatus.analyticsEnabled,
            "Firebase Crashlytics" to fbStatus.crashlyticsEnabled,
            "Performance Monitoring" to fbStatus.performanceMonitoringEnabled
          )
          services.forEach { (label, active) ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondaryDark)
              Text(
                text = if (active) "Active" else if (fbStatus.isFirebaseConfigured) "Ready" else "Needs google-services.json",
                style = MaterialTheme.typography.bodySmall,
                color = if (active) GreenStock else GoldPrimary,
                fontWeight = FontWeight.Medium
              )
            }
          }

          if (!firebaseTestResult.isNullOrBlank()) {
            val isOk = firebaseTestResult.orEmpty().startsWith("✓")
            Surface(
              color = if (isOk) Color(0xFF132B1B) else Color(0xFF2D1616),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Text(
                text = firebaseTestResult.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = if (isOk) Color(0xFF8CF49C) else Color(0xFFFFB4AB),
                modifier = Modifier.padding(10.dp)
              )
            }
          }

          Button(
            onClick = { viewModel.testFirebaseConnectivity() },
            enabled = !isTestingFirebase,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("test_firebase_connection_button"),
            colors = ButtonDefaults.buttonColors(
              containerColor = BlackSurfaceVariant,
              contentColor = GoldPrimary
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
            shape = RoundedCornerShape(8.dp)
          ) {
            if (isTestingFirebase) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GoldPrimary, strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Checking Firebase Firestore...", color = GoldPrimary)
            } else {
              Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldPrimary)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Test Live Firebase Connection", color = GoldPrimary, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }

  // Edit Config Dialog
  if (showEditDialog && config != null) {
    var urlInput by remember { mutableStateOf(config.getSupabaseUrl()) }
    var keyInput by remember { mutableStateOf(config.getAnonKey()) }
    var bucketInput by remember { mutableStateOf(config.getStorageBucket()) }
    var isKeyVisible by remember { mutableStateOf(false) }

    AlertDialog(
      onDismissRequest = { showEditDialog = false },
      containerColor = BlackSurface,
      title = {
        Text("Configure Supabase Backend", color = GoldPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Enter your project details from the Supabase dashboard (Project Settings -> API):",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryDark
          )

          OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Project URL (e.g. https://xxx.supabase.co)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = keyInput,
            onValueChange = { keyInput = it },
            label = { Text("Anon / Public Key") },
            singleLine = true,
            visualTransformation = if (isKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
              IconButton(onClick = { isKeyVisible = !isKeyVisible }) {
                Icon(
                  imageVector = if (isKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                  contentDescription = null,
                  tint = TextSecondaryDark
                )
              }
            },
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = bucketInput,
            onValueChange = { bucketInput = it },
            label = { Text("Storage Bucket (default: products)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          Text(
            text = "Note: Do not enter service_role keys. Use the anon/public key with proper RLS policies.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = RedDiscount.copy(alpha = 0.8f)
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateSupabaseConfig(urlInput.trim(), keyInput.trim(), bucketInput.trim().ifBlank { "products" })
            showEditDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text("Save & Sync", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditDialog = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }
}
