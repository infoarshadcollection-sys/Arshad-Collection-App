package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.example.data.model.DiscountType
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.AppLanguage
import com.example.util.CurrencyFormatter
import com.example.util.LocalizationManager
import com.example.util.WhatsAppHelper

@Composable
fun AccountScreen(
  viewModel: ShopViewModel,
  onNavigateToOrders: () -> Unit,
  onNavigateToWishlist: () -> Unit,
  onNavigateToAdmin: () -> Unit
) {
  val currentUser by viewModel.currentUser.collectAsState()
  val isUserLoggedIn by viewModel.isUserLoggedIn.collectAsState()
  val wishlistItems by viewModel.wishlistItems.collectAsState()
  val customerOrders by viewModel.customerOrders.collectAsState()
  val notifications by viewModel.notifications.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()
  val userReturnRequests by viewModel.userReturnRequests.collectAsState()
  val userDeletionRequest by viewModel.userDeletionRequest.collectAsState()
  val savedAddress by viewModel.userSavedAddress.collectAsState()
  val activeCoupons by viewModel.activeCoupons.collectAsState()
  val firebaseAuthState by viewModel.firebaseAuthState.collectAsState()

  val context = LocalContext.current

  var showNotificationsDialog by remember { mutableStateOf(false) }
  var showAboutDialog by remember { mutableStateOf(false) }
  var showReturnPolicyDialog by remember { mutableStateOf(false) }
  var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
  var showDeleteAccountDialog by remember { mutableStateOf(false) }
  var showChangePasswordDialog by remember { mutableStateOf(false) }
  var showAddressDialog by remember { mutableStateOf(false) }
  var showLogoutConfirmDialog by remember { mutableStateOf(false) }
  var showFaqDialog by remember { mutableStateOf(false) }
  var toastMessage by remember { mutableStateOf<String?>(null) }
  val appLanguage by viewModel.appLanguage.collectAsState()
  val appThemeMode by viewModel.appThemeMode.collectAsState()
  val isHighContrast by viewModel.isHighContrast.collectAsState()
  val compareProducts by viewModel.compareProducts.collectAsState()
  val userAlerts by viewModel.userAlerts.collectAsState()
  val marketingNotifications by viewModel.marketingNotifications.collectAsState()
  val orderSmsAlerts by viewModel.orderSmsAlerts.collectAsState()
  val showInboxFromVm by viewModel.showNotificationsInbox.collectAsState()

  LaunchedEffect(showInboxFromVm) {
    if (showInboxFromVm) {
      showNotificationsDialog = true
    }
  }

  var showLanguageDialog by remember { mutableStateOf(false) }
  var showThemeDialog by remember { mutableStateOf(false) }
  var showManageAlertsDialog by remember { mutableStateOf(false) }
  var showPrivacyControlsDialog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 90.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // 1. Profile / Account Header Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
          ) {
            ArshadBrandLogo(size = 54)

            Column(modifier = Modifier.weight(1f)) {
              if (isUserLoggedIn && currentUser != null) {
                val memberSince = remember(currentUser) {
                  try {
                    java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(currentUser!!.createdAt))
                  } catch (e: Exception) {
                    ""
                  }
                }
                Text(
                  text = currentUser!!.username,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                  fontSize = 17.sp
                )
                Text(
                  text = currentUser!!.email,
                  color = GoldPrimary,
                  fontSize = 13.sp
                )
                Text(
                  text = if (currentUser!!.role.equals("admin", ignoreCase = true)) "Verified Administrator • Store Manager" else "Style • Quality • Trust • Online Fashion & Lifestyle",
                  color = if (currentUser!!.role.equals("admin", ignoreCase = true)) GoldPrimary else TextSecondaryDark,
                  fontSize = 11.sp,
                  fontWeight = if (currentUser!!.role.equals("admin", ignoreCase = true)) FontWeight.SemiBold else FontWeight.Normal
                )
                if (memberSince.isNotBlank()) {
                  Text(
                    text = "Member since $memberSince",
                    color = TextMutedDark,
                    fontSize = 10.sp
                  )
                }
              } else {
                Text(
                  text = "Guest Shopper",
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                  fontSize = 16.sp
                )
                Text(
                  text = "Sign in to sync your cart & view your orders across devices",
                  color = TextSecondaryDark,
                  fontSize = 11.sp
                )
                Text(
                  text = "Nationwide Delivery across Pakistan 🇵🇰",
                  color = GoldPrimary,
                  fontSize = 11.sp
                )
              }
            }
          }

          // Auth Action Button (Login / Register if guest, Logout if logged in)
          if (isUserLoggedIn && currentUser != null) {
            OutlinedButton(
              onClick = { showLogoutConfirmDialog = true },
              colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDiscount),
              border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount.copy(alpha = 0.6f)),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Icon(
                imageVector = Icons.Outlined.Logout,
                contentDescription = "Logout",
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Sign Out", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
          } else {
            Button(
              onClick = { viewModel.currentScreen.value = "login" },
              colors = ButtonDefaults.buttonColors(
                containerColor = GoldPrimary,
                contentColor = BlackMain
              ),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Icon(
                imageVector = Icons.Outlined.Login,
                contentDescription = "Login",
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Login / Register", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
          }
        }
      }
    }

    // 2. Quick Action Grid (Orders, Wishlist, Notifications)
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        QuickStatCard(
          title = "My Orders",
          subtitle = "${customerOrders.size} Placed",
          icon = Icons.Outlined.LocalShipping,
          onClick = onNavigateToOrders,
          modifier = Modifier.weight(1f)
        )

        QuickStatCard(
          title = "Wishlist",
          subtitle = "${wishlistItems.size} Saved",
          icon = Icons.Outlined.FavoriteBorder,
          onClick = onNavigateToWishlist,
          modifier = Modifier.weight(1f)
        )

        QuickStatCard(
          title = "Alerts",
          subtitle = "${notifications.size} Updates",
          icon = Icons.Outlined.Notifications,
          onClick = {
            showNotificationsDialog = true
            viewModel.openNotificationsInbox()
          },
          modifier = Modifier.weight(1f)
        )
      }
    }

    // 2.2 Store Coupons & Vouchers Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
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
              Icon(Icons.Outlined.ConfirmationNumber, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(22.dp))
              Text("Store Coupons & Vouchers", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
          }

          Text(
            text = "Apply these exclusive voucher codes at checkout for instant savings on your luxury fashion and lifestyle orders.",
            color = TextSecondaryDark,
            fontSize = 12.sp,
            lineHeight = 16.sp
          )

          Divider(color = BlackDivider)

          // Active Coupons strip (synced live from Supabase & Admin Panel)
          if (activeCoupons.isEmpty()) {
            Text(
              text = "No active voucher codes available right now. Check back soon or try Spin & Win!",
              color = TextMutedDark,
              fontSize = 11.sp
            )
          } else {
            LazyRow(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("account_active_coupons_row"),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              items(activeCoupons, key = { it.code }) { coupon ->
                val discLabel = if (coupon.discountType == DiscountType.PERCENTAGE) {
                  "${coupon.discountValue.toInt()}% OFF"
                } else {
                  "Rs. ${coupon.discountValue.toInt()} OFF"
                }
                val minSpendLabel = if (coupon.minOrderAmount > 0.0) {
                  "Min. ${CurrencyFormatter.format(coupon.minOrderAmount)}"
                } else {
                  "No minimum"
                }
                Surface(
                  onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Coupon Code", coupon.code))
                    Toast.makeText(context, "Coupon ${coupon.code} copied!", Toast.LENGTH_SHORT).show()
                  },
                  shape = RoundedCornerShape(6.dp),
                  color = BlackSurfaceVariant,
                  border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
                  modifier = Modifier.widthIn(min = 104.dp)
                ) {
                  Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                  ) {
                    Text(coupon.code, color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                    Text(discLabel, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 9.sp)
                    Text(minSpendLabel, color = TextSecondaryDark, fontSize = 8.sp)
                  }
                }
              }
            }
          }
        }
      }
    }

    // 2.3 App Preferences & Shopping Tools Card (Language, Theme, Alerts, Compare)
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("Preferences & Shopping Tools", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          Divider(color = BlackDivider)

          // Language Selector Row
          AccountMenuRow(
            icon = Icons.Outlined.Translate,
            iconTint = GoldPrimary,
            title = "App Language",
            subtitle = "${appLanguage.displayName} (${appLanguage.subtitle}) • Tap to change",
            onClick = { showLanguageDialog = true }
          )

          Divider(color = BlackDivider)

          // Theme Selector Row
          AccountMenuRow(
            icon = Icons.Outlined.DarkMode,
            title = "Theme Mode",
            subtitle = when (appThemeMode) {
              "LIGHT" -> "Light Theme"
              "DARK" -> "Dark Theme (Default)"
              else -> "System Default"
            },
            onClick = { showThemeDialog = true }
          )

          Divider(color = BlackDivider)

          // High Contrast Switch
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { viewModel.toggleHighContrast() }
              .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
              Icon(Icons.Outlined.Contrast, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(22.dp))
              Column {
                Text("High Contrast Text", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("Enhance text legibility and contrast", color = TextSecondaryDark, fontSize = 11.sp)
              }
            }
            Switch(
              checked = isHighContrast,
              onCheckedChange = { viewModel.toggleHighContrast() },
              colors = SwitchDefaults.colors(checkedThumbColor = GoldPrimary, checkedTrackColor = GoldPrimary.copy(alpha = 0.3f))
            )
          }

          Divider(color = BlackDivider)

          // Product Alerts Row
          AccountMenuRow(
            icon = Icons.Outlined.NotificationsActive,
            iconTint = GoldWarm,
            title = "My Product Alerts",
            subtitle = "${userAlerts.size} active price-drop & restock alerts",
            onClick = {
              viewModel.loadUserAlerts()
              showManageAlertsDialog = true
            }
          )

          Divider(color = BlackDivider)

          // Product Comparison Row
          AccountMenuRow(
            icon = Icons.Outlined.Compare,
            iconTint = GoldPrimary,
            title = "Product Comparison",
            subtitle = if (compareProducts.isNotEmpty()) "${compareProducts.size} items in comparison table" else "Compare up to 4 items side-by-side",
            onClick = {
              viewModel.isCompareModalOpen.value = true
            }
          )
        }
      }
    }

    // Active Account Deletion Request Status Banner (If submitted)
    if (userDeletionRequest != null) {
      item {
        AccountDeletionStatusBanner(request = userDeletionRequest!!)
      }
    }

    // 3. Customer Support & Contact Section
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("Help & Customer Care", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          Divider(color = BlackDivider)

          // AI Assistant Direct Row
          AccountMenuRow(
            icon = Icons.Default.AutoAwesome,
            iconTint = GoldPrimary,
            title = "Ask Arshad AI Assistant",
            subtitle = "Instant help on sizes, pricing, styling, orders & policies (English, اردو, Roman Urdu)",
            onClick = { viewModel.openAiAssistant() }
          )

          // WhatsApp Direct Button
          AccountMenuRow(
            icon = Icons.Default.Chat,
            iconTint = WhatsAppGreen,
            title = "WhatsApp Support",
            subtitle = appSettings.whatsappNumber,
            onClick = {
              WhatsAppHelper.openWhatsApp(
                context,
                "Assalam-o-Alaikum Arshad Collection, I need customer support regarding my shopping / order.",
                appSettings.whatsappNumber.ifBlank { "03413399629" }
              )
            }
          )

          // Email Button
          AccountMenuRow(
            icon = Icons.Default.Email,
            iconTint = GoldWarm,
            title = "Official Email",
            subtitle = appSettings.supportEmail,
            onClick = {
              val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:${appSettings.supportEmail}")
                putExtra(Intent.EXTRA_SUBJECT, "Customer Inquiry - Arshad Collection")
              }
              try { context.startActivity(intent) } catch (e: Exception) {}
            }
          )

          // FAQ Accordion
          AccountMenuRow(
            icon = Icons.Outlined.Quiz,
            title = "Frequently Asked Questions (FAQ)",
            subtitle = "Payment, delivery timeframes, and exchange queries",
            onClick = { showFaqDialog = true }
          )
        }
      }
    }

    // 4. Store Information & Policies
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("About & Legal Policies", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          Divider(color = BlackDivider)

          AccountMenuRow(
            icon = Icons.Outlined.AssignmentReturn,
            title = "Return & Exchange Policy",
            subtitle = "7-day nationwide replacement guarantee & request form",
            onClick = { showReturnPolicyDialog = true }
          )

          AccountMenuRow(
            icon = Icons.Outlined.Security,
            title = "Privacy Policy",
            subtitle = "Customer data protection, security & courier sharing terms",
            onClick = { showPrivacyPolicyDialog = true }
          )

          AccountMenuRow(
            icon = Icons.Outlined.Info,
            title = "About Arshad Collection™",
            subtitle = "Our brand heritage, vision, and craftsmanship",
            onClick = { showAboutDialog = true }
          )
        }
      }
    }

    // 5. Account Settings & Data Privacy
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("Account Settings & Data Rights", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          Divider(color = BlackDivider)

          // 5.1 Saved Delivery Address
          if (isUserLoggedIn) {
            AccountMenuRow(
              icon = Icons.Outlined.HomeWork,
              iconTint = GoldPrimary,
              title = "Saved Delivery Address",
              subtitle = if (savedAddress != null) "${savedAddress?.fullName} • ${savedAddress?.address}, ${savedAddress?.city}" else "Tap to set default shipping address for 1-tap checkout",
              onClick = { showAddressDialog = true }
            )
          } else {
            AccountMenuRow(
              icon = Icons.Outlined.HomeWork,
              iconTint = GoldPrimary,
              title = "Saved Delivery Address",
              subtitle = "Sign in to save default shipping addresses and checkout faster",
              onClick = { viewModel.currentScreen.value = "login" }
            )
          }

          if (isUserLoggedIn) {
            Divider(color = BlackDivider)

            // 5.2 Change Password
            AccountMenuRow(
              icon = Icons.Outlined.LockReset,
              title = if (currentUser?.role?.equals("admin", ignoreCase = true) == true) "Change Admin Password" else "Change Account Password",
              subtitle = "Safely update your login password",
              onClick = { showChangePasswordDialog = true }
            )
          }

          Divider(color = BlackDivider)

          // 5.25 Privacy Controls & Data Rights (Requirement 10)
          AccountMenuRow(
            icon = Icons.Outlined.Security,
            iconTint = GoldPrimary,
            title = "Privacy & Data Preferences",
            subtitle = "Manage tracking permissions, notification channels & data export",
            onClick = { showPrivacyControlsDialog = true }
          )

          Divider(color = BlackDivider)

          // 5.3 Delete My Account
          if (isUserLoggedIn) {
            AccountMenuRow(
              icon = Icons.Outlined.DeleteForever,
              iconTint = RedDiscount,
              title = "Delete My Account",
              subtitle = if (userDeletionRequest != null) "Request status: ${userDeletionRequest?.status}" else "Submit deletion request for verification & review",
              onClick = { showDeleteAccountDialog = true }
            )

            Divider(color = BlackDivider)

            // 5.4 Sign Out of Account
            AccountMenuRow(
              icon = Icons.Outlined.Logout,
              iconTint = RedDiscount,
              title = "Sign Out",
              subtitle = "Sign out of your active session (${currentUser?.email})",
              onClick = { showLogoutConfirmDialog = true }
            )
          } else {
            AccountMenuRow(
              icon = Icons.Outlined.DeleteForever,
              iconTint = RedDiscount,
              title = "Delete My Account",
              subtitle = "Sign in to manage or submit account deletion request",
              onClick = { viewModel.currentScreen.value = "login" }
            )
          }
        }
      }
    }

    // 6. Admin Portal Management Entry (Strictly visible ONLY for authenticated Admin)
    if (isUserLoggedIn && currentUser?.role?.equals("admin", ignoreCase = true) == true) {
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onNavigateToAdmin() },
          colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(GoldPrimary.copy(alpha = 0.15f)),
              contentAlignment = Alignment.Center
            ) {
              Icon(imageVector = Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldPrimary)
            }

            Column(modifier = Modifier.weight(1f)) {
              Text("Admin & Merchant Portal", fontWeight = FontWeight.Bold, color = GoldPrimary, fontSize = 14.sp)
              Text("Manage products, orders, courier details, returns & deletions", color = TextSecondaryDark, fontSize = 11.sp)
            }

            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = GoldPrimary)
          }
        }
      }
    }
  }

  // FAQ Dialog
  if (showFaqDialog) {
    AlertDialog(
      onDismissRequest = { showFaqDialog = false },
      containerColor = BlackSurface,
      title = { Text("Frequently Asked Questions", color = GoldPrimary, fontWeight = FontWeight.Bold) },
      text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          item {
            val enabledMethods = viewModel.enabledPaymentMethods(appSettings).joinToString(", ")
            FaqItem("How do I pay?", "Accepted payment methods at checkout: $enabledMethods.")
          }
          item {
            FaqItem("How long does delivery take?", "Standard delivery takes 2 to 4 business days to all major cities in Pakistan (Karachi, Lahore, Islamabad, Faisalabad, Multan, Peshawar, etc.).")
          }
          item {
            val shippingAnswer = if (appSettings.isFreeDeliveryEnabled) {
              "Yes, all orders of ${CurrencyFormatter.format(appSettings.freeDeliveryThreshold)} or more qualify for Free Nationwide Delivery! Otherwise standard delivery is ${CurrencyFormatter.format(appSettings.defaultDeliveryFee)}."
            } else {
              "Standard nationwide delivery charges are ${CurrencyFormatter.format(appSettings.defaultDeliveryFee)} across Pakistan."
            }
            FaqItem("Is there free shipping?", shippingAnswer)
          }
          item {
            FaqItem("Can I exchange or return?", "Yes! We offer a 7-day hassle-free exchange policy for any defect or sizing issue.")
          }
        }
      },
      confirmButton = {
        Button(onClick = { showFaqDialog = false }, colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)) {
          Text("Close")
        }
      }
    )
  }

  // About Dialog
  if (showAboutDialog) {
    AlertDialog(
      onDismissRequest = { showAboutDialog = false },
      containerColor = BlackSurface,
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 36)
          Text("About Arshad Collection™", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        Column(
          verticalArrangement = Arrangement.spacedBy(12.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          // Centered Brand Emblem
          ArshadBrandLogo(
            size = 90,
            modifier = Modifier
              .clip(RoundedCornerShape(12.dp))
              .padding(vertical = 4.dp)
          )

          Text(
            appSettings.aboutText,
            color = TextSecondaryDark,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Start
          )
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Text("Founder & Owner: ${appSettings.ownerName}", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("Store Location: ${appSettings.storeLocation}", color = Color.White, fontSize = 12.sp)
            Text("Official Website: ${appSettings.websiteUrl}", color = GoldPrimary, fontSize = 12.sp)
            Text("WhatsApp Support: ${appSettings.whatsappNumber}", color = WhatsAppGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text("Official Email: ${appSettings.supportEmail}", color = GoldPrimary, fontSize = 12.sp)
          }
        }
      },
      confirmButton = {
        Button(onClick = { showAboutDialog = false }, colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)) {
          Text("Close")
        }
      }
    )
  }

  // Return & Exchange Policy and Request Modal
  if (showReturnPolicyDialog) {
    ReturnExchangePolicyDialog(
      orders = customerOrders,
      userRequests = userReturnRequests,
      customerDefaultName = currentUser?.username ?: "",
      customerDefaultPhone = "",
      customerDefaultEmail = currentUser?.email ?: "",
      firebaseAuthState = firebaseAuthState,
      onFirebaseAuthCompleted = { viewModel.onFirebaseGoogleAuthCompleted() },
      onDismiss = { showReturnPolicyDialog = false },
      onSubmitRequest = { orderNo, name, phone, email, type, reason, details, onSuccess, onError ->
        viewModel.submitReturnExchangeRequest(
          orderNumber = orderNo,
          customerName = name,
          customerPhone = phone,
          customerEmail = email,
          requestType = type,
          reason = reason,
          details = details,
          onSuccess = onSuccess,
          onError = onError
        )
      }
    )
  }

  // Dedicated Privacy Policy Modal
  if (showPrivacyPolicyDialog) {
    PrivacyPolicyDialog(
      onDismiss = { showPrivacyPolicyDialog = false }
    )
  }

  // Account Deletion Confirmation Modal
  if (showDeleteAccountDialog) {
    AccountDeletionDialog(
      userEmail = currentUser?.email ?: "Guest",
      firebaseAuthState = firebaseAuthState,
      onFirebaseAuthCompleted = { viewModel.onFirebaseGoogleAuthCompleted() },
      onDismiss = { showDeleteAccountDialog = false },
      onConfirmDeletion = { reason ->
        showDeleteAccountDialog = false
        viewModel.submitAccountDeletionRequest(
          reason = reason,
          onSuccess = {
            toastMessage = "Deletion request submitted. Review status: Pending Review."
          },
          onError = { err ->
            toastMessage = err
          }
        )
      }
    )
  }

  // Change Password Modal
  if (showChangePasswordDialog) {
    ChangePasswordDialog(
      onDismiss = { showChangePasswordDialog = false },
      onChangePassword = { oldP, newP ->
        viewModel.changeUserPassword(
          oldPass = oldP,
          newPass = newP,
          onSuccess = {
            showChangePasswordDialog = false
            toastMessage = "Password updated successfully!"
          },
          onError = { err ->
            toastMessage = err
          }
        )
      }
    )
  }

  // Notifications Dialog
  if (showNotificationsDialog) {
    AlertDialog(
      onDismissRequest = {
        showNotificationsDialog = false
        viewModel.closeNotificationsInbox()
      },
      containerColor = BlackSurface,
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 32)
          Text("Notifications & Alerts", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        if (notifications.isEmpty()) {
          Text("No notifications at this time.", color = TextSecondaryDark)
        } else {
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notifications) { notif ->
              Card(
                colors = CardDefaults.cardColors(containerColor = BlackCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
                modifier = if (notif.actionLink.startsWith("http://") || notif.actionLink.startsWith("https://")) {
                  Modifier.clickable {
                    try {
                      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(notif.actionLink)))
                    } catch (_: Exception) {}
                  }
                } else Modifier
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(notif.title, color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                  Text(notif.message, color = TextSecondaryDark, fontSize = 12.sp)
                  if (notif.actionLink.startsWith("http://") || notif.actionLink.startsWith("https://")) {
                    Text("Tap to open offer →", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            showNotificationsDialog = false
            viewModel.closeNotificationsInbox()
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text("Close")
        }
      }
    )
  }

  // Saved Address Dialog
  if (showAddressDialog) {
    var addrName by remember { mutableStateOf(savedAddress?.fullName ?: currentUser?.username ?: "") }
    var addrPhone by remember { mutableStateOf(savedAddress?.phone ?: "") }
    var addrEmail by remember { mutableStateOf(savedAddress?.email ?: currentUser?.email ?: "") }
    var addrStreet by remember { mutableStateOf(savedAddress?.address ?: "") }
    var addrCity by remember { mutableStateOf(savedAddress?.city ?: "Karachi") }
    var addrArea by remember { mutableStateOf(savedAddress?.area ?: "") }
    var addrPostal by remember { mutableStateOf(savedAddress?.postalCode ?: "") }
    var addrError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { showAddressDialog = false },
      containerColor = BlackSurface,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.HomeWork, contentDescription = null, tint = GoldPrimary)
          Text("Delivery Address", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
      },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          if (addrError != null) {
            Text(addrError!!, color = RedDiscount, fontSize = 12.sp)
          }

          OutlinedTextField(
            value = addrName,
            onValueChange = { addrName = it; addrError = null },
            label = { Text("Full Recipient Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White
            )
          )

          OutlinedTextField(
            value = addrPhone,
            onValueChange = { addrPhone = it; addrError = null },
            label = { Text("Phone Number (e.g. 03413399629)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White
            )
          )

          OutlinedTextField(
            value = addrStreet,
            onValueChange = { addrStreet = it; addrError = null },
            label = { Text("Complete Street Address") },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White
            )
          )

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = addrCity,
              onValueChange = { addrCity = it; addrError = null },
              label = { Text("City") },
              singleLine = true,
              modifier = Modifier.weight(1f),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                focusedLabelColor = GoldPrimary,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
              )
            )

            OutlinedTextField(
              value = addrArea,
              onValueChange = { addrArea = it },
              label = { Text("Area / Sector") },
              singleLine = true,
              modifier = Modifier.weight(1f),
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = GoldPrimary,
                focusedLabelColor = GoldPrimary,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
              )
            )
          }

          OutlinedTextField(
            value = addrPostal,
            onValueChange = { addrPostal = it },
            label = { Text("Postal Code (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (addrName.isBlank() || addrPhone.isBlank() || addrStreet.isBlank() || addrCity.isBlank()) {
              addrError = "Please fill in recipient name, phone, address, and city."
              return@Button
            }
            viewModel.saveCustomerAddress(
              fullName = addrName.trim(),
              phone = addrPhone.trim(),
              email = addrEmail.trim(),
              address = addrStreet.trim(),
              city = addrCity.trim(),
              area = addrArea.trim(),
              postalCode = addrPostal.trim(),
              onSuccess = {
                showAddressDialog = false
                toastMessage = "Delivery address saved successfully!"
              }
            )
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text("Save Address", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showAddressDialog = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }

  // Logout Confirmation Dialog
  if (showLogoutConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showLogoutConfirmDialog = false },
      containerColor = BlackSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Logout, contentDescription = null, tint = RedDiscount)
          Text("Sign Out", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
      },
      text = {
        Text(
          "Are you sure you want to sign out from your Arshad Collection account? Your cart items and saved wishlist will remain preserved.",
          color = TextSecondaryDark,
          fontSize = 13.sp,
          lineHeight = 18.sp
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showLogoutConfirmDialog = false
            viewModel.logout()
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Sign Out", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showLogoutConfirmDialog = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }

  // Toast / Status Notice Dialog
  toastMessage?.let { msg ->
    AlertDialog(
      onDismissRequest = { toastMessage = null },
      containerColor = BlackSurface,
      title = { Text("Account Notice", color = GoldPrimary, fontWeight = FontWeight.Bold) },
      text = { Text(msg, color = Color.White) },
      confirmButton = {
        Button(
          onClick = { toastMessage = null },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text("OK")
        }
      }
    )
  }

  // 1. Language Selection Dialog (English, Urdu, Roman Urdu - Requirement 2)
  if (showLanguageDialog) {
    AlertDialog(
      onDismissRequest = { showLanguageDialog = false },
      containerColor = BlackSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Translate, contentDescription = null, tint = GoldPrimary)
          Text("Select App Language", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          AppLanguage.values().forEach { lang ->
            val isSelected = appLanguage == lang
            Surface(
              onClick = {
                viewModel.setLanguage(lang)
                showLanguageDialog = false
                Toast.makeText(context, "Language switched to ${lang.displayName}", Toast.LENGTH_SHORT).show()
              },
              shape = RoundedCornerShape(10.dp),
              color = if (isSelected) GoldPrimary.copy(alpha = 0.15f) else BlackSurfaceVariant,
              border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else BlackCardBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column {
                  Text(lang.displayName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                  Text(lang.subtitle, color = TextSecondaryDark, fontSize = 11.sp)
                }
                if (isSelected) {
                  Icon(Icons.Default.Check, contentDescription = "Selected", tint = GoldPrimary)
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showLanguageDialog = false }) {
          Text("Done", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  // 2. Theme Selection Dialog (Dark, Light, System - Requirement 9)
  if (showThemeDialog) {
    AlertDialog(
      onDismissRequest = { showThemeDialog = false },
      containerColor = BlackSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.DarkMode, contentDescription = null, tint = GoldPrimary)
          Text("Select Theme", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(
            "DARK" to "Dark Mode (Luxury Black & Gold)",
            "LIGHT" to "Light Mode",
            "SYSTEM" to "Follow System Setting"
          ).forEach { (mode, label) ->
            val isSelected = appThemeMode == mode
            Surface(
              onClick = {
                viewModel.setThemeMode(mode)
                showThemeDialog = false
              },
              shape = RoundedCornerShape(10.dp),
              color = if (isSelected) GoldPrimary.copy(alpha = 0.15f) else BlackSurfaceVariant,
              border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else BlackCardBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(label, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                if (isSelected) {
                  Icon(Icons.Default.Check, contentDescription = "Selected", tint = GoldPrimary)
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showThemeDialog = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }

  // 3. Manage Alerts Dialog (Price-Drop & Back-in-Stock - Requirement 7)
  if (showManageAlertsDialog) {
    AlertDialog(
      onDismissRequest = { showManageAlertsDialog = false },
      containerColor = BlackSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = GoldPrimary)
          Text("My Product Alerts (${userAlerts.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        if (userAlerts.isEmpty()) {
          Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = TextMutedDark, modifier = Modifier.size(36.dp))
              Text("No active alerts", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
              Text("Tap 'Price Alert' or 'Restock Alert' on any product page to track changes.", color = TextSecondaryDark, fontSize = 11.sp, textAlign = TextAlign.Center)
            }
          }
        } else {
          Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            userAlerts.forEach { alert ->
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = BlackSurfaceVariant,
                border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(alert.productName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    Text(
                      if (alert.alertType == "PRICE_DROP") "Price Drop Alert • Target Rs. ${alert.targetPrice.toInt()}" else "Back in Stock Alert",
                      color = if (alert.alertType == "PRICE_DROP") GoldPrimary else GreenStock,
                      fontSize = 11.sp
                    )
                  }
                  IconButton(
                    onClick = {
                      viewModel.removeAlert(alert.id)
                      Toast.makeText(context, "Alert removed", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(28.dp)
                  ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RedDiscount, modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showManageAlertsDialog = false }) {
          Text("Close", color = GoldPrimary)
        }
      }
    )
  }

  // 4. Privacy Controls & Data Rights Dialog (Requirement 10)
  if (showPrivacyControlsDialog) {
    AlertDialog(
      onDismissRequest = { showPrivacyControlsDialog = false },
      containerColor = BlackSurface,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Security, contentDescription = null, tint = GoldPrimary)
          Text("Privacy & Data Rights", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text(
            "Manage your personal data preferences and communication channels under our zero-leak privacy standard.",
            color = TextSecondaryDark,
            fontSize = 12.sp,
            lineHeight = 16.sp
          )

          Divider(color = BlackDivider)

          // Marketing Toggle
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Promotions & Offers", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
              Text("Receive seasonal sale alerts and discount vouchers", color = TextMutedDark, fontSize = 11.sp)
            }
            Switch(
              checked = marketingNotifications,
              onCheckedChange = { viewModel.setMarketingNotifications(it) },
              colors = SwitchDefaults.colors(checkedThumbColor = GoldPrimary, checkedTrackColor = GoldPrimary.copy(alpha = 0.3f))
            )
          }

          // Order SMS & WhatsApp Updates Toggle
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Shipment Tracking SMS / WhatsApp", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
              Text("Receive live dispatch & delivery milestone alerts", color = TextMutedDark, fontSize = 11.sp)
            }
            Switch(
              checked = orderSmsAlerts,
              onCheckedChange = { viewModel.setOrderSmsAlerts(it) },
              colors = SwitchDefaults.colors(checkedThumbColor = GoldPrimary, checkedTrackColor = GoldPrimary.copy(alpha = 0.3f))
            )
          }

          Divider(color = BlackDivider)

          // Clear Browsing & Search History
          OutlinedButton(
            onClick = {
              viewModel.clearBrowsingAndSearchHistory()
              Toast.makeText(context, "Search and browsing history cleared", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
          ) {
            Icon(Icons.Outlined.History, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Clear Search & Browsing History", color = Color.White, fontSize = 12.sp)
          }

          // Export Account Data
          OutlinedButton(
            onClick = {
              val data = viewModel.exportUserData()
              val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              clipboard.setPrimaryClip(ClipData.newPlainText("Customer Data Export", data))
              val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, data)
                putExtra(Intent.EXTRA_SUBJECT, "Arshad Collection - Account Data Export")
              }
              try {
                context.startActivity(Intent.createChooser(intent, "Share Export Data"))
              } catch (e: Exception) {
                Toast.makeText(context, "Account data copied to clipboard!", Toast.LENGTH_SHORT).show()
              }
            },
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
          ) {
            Icon(Icons.Outlined.Download, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Export My Account Data", color = GoldPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showPrivacyControlsDialog = false }) {
          Text("Done", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      }
    )
  }
}

@Composable
fun QuickStatCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .clickable { onClick() },
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(22.dp))
      Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp)
      Text(subtitle, color = TextSecondaryDark, fontSize = 10.sp)
    }
  }
}

@Composable
fun AccountMenuRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  iconTint: Color = GoldPrimary,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .clickable { onClick() }
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(CircleShape)
        .background(iconTint.copy(alpha = 0.15f)),
      contentAlignment = Alignment.Center
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Text(subtitle, color = TextSecondaryDark, fontSize = 11.sp)
    }

    Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = TextMutedDark, modifier = Modifier.size(18.dp))
  }
}

@Composable
fun FaqItem(question: String, answer: String) {
  Card(
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(question, fontWeight = FontWeight.Bold, color = GoldLight, fontSize = 13.sp)
      Text(answer, color = TextSecondaryDark, fontSize = 12.sp, lineHeight = 16.sp)
    }
  }
}
