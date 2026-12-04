package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel

private data class WebsitePolicyLink(
  val title: String,
  val url: String,
  val icon: ImageVector,
  val testTag: String
)

private fun openWebsiteUrlInBrowser(context: Context, url: String) {
  try {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
      addCategory(Intent.CATEGORY_BROWSABLE)
      if (context !is android.app.Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
    context.startActivity(intent)
  } catch (_: Exception) {
    Toast.makeText(context, "Unable to open browser for $url", Toast.LENGTH_SHORT).show()
  }
}

@Composable
fun AccountScreen(
  viewModel: ShopViewModel,
  onNavigateToOrders: () -> Unit,
  onNavigateToWishlist: () -> Unit
) {
  val currentUser by viewModel.currentUser.collectAsState()
  val isUserLoggedIn by viewModel.isUserLoggedIn.collectAsState()
  val wishlistItems by viewModel.wishlistItems.collectAsState()
  val customerOrders by viewModel.customerOrders.collectAsState()
  val notifications by viewModel.notifications.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()
  val userDeletionRequest by viewModel.userDeletionRequest.collectAsState()

  val context = LocalContext.current

  var showNotificationsDialog by remember { mutableStateOf(false) }
  var showDeleteAccountDialog by remember { mutableStateOf(false) }
  var showChangePasswordDialog by remember { mutableStateOf(false) }
  var showLogoutConfirmDialog by remember { mutableStateOf(false) }
  var showCustomerSupportDialog by remember { mutableStateOf(false) }
  var isWebsitePoliciesExpanded by rememberSaveable { mutableStateOf(false) }
  var toastMessage by remember { mutableStateOf<String?>(null) }
  val appThemeMode by viewModel.appThemeMode.collectAsState()
  val compareProducts by viewModel.compareProducts.collectAsState()
  val userAlerts by viewModel.userAlerts.collectAsState()
  val showInboxFromVm by viewModel.showNotificationsInbox.collectAsState()

  LaunchedEffect(showInboxFromVm) {
    if (showInboxFromVm) {
      showNotificationsDialog = true
    }
  }

  var showThemeDialog by remember { mutableStateOf(false) }
  var showManageAlertsDialog by remember { mutableStateOf(false) }

  val websitePolicyLinks = remember {
    listOf(
      WebsitePolicyLink(
        title = "About Us",
        url = "https://www.arshadcollection.store/about",
        icon = Icons.Outlined.Info,
        testTag = "website_link_about"
      ),
      WebsitePolicyLink(
        title = "Terms & Conditions",
        url = "https://www.arshadcollection.store/terms",
        icon = Icons.Outlined.Gavel,
        testTag = "website_link_terms"
      ),
      WebsitePolicyLink(
        title = "FAQs",
        url = "https://www.arshadcollection.store/faqs",
        icon = Icons.Outlined.HelpOutline,
        testTag = "website_link_faqs"
      ),
      WebsitePolicyLink(
        title = "Privacy Policy",
        url = "https://www.arshadcollection.store/privacy",
        icon = Icons.Outlined.PrivacyTip,
        testTag = "website_link_privacy"
      ),
      WebsitePolicyLink(
        title = "Shipping & Delivery Policy",
        url = "https://www.arshadcollection.store/shipping",
        icon = Icons.Outlined.LocalShipping,
        testTag = "website_link_shipping"
      ),
      WebsitePolicyLink(
        title = "Return & Refund Policy",
        url = "https://www.arshadcollection.store/returns",
        icon = Icons.Outlined.AssignmentReturn,
        testTag = "website_link_returns"
      )
    )
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    horizontalAlignment = Alignment.CenterHorizontally,
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 90.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // 1. Profile / Account Header Card
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.55f)),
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
                  color = PureBlack,
                  fontSize = 17.sp
                )
                Text(
                  text = currentUser!!.email,
                  color = GoldDark,
                  fontSize = 13.sp
                )
                Text(
                  text = "Style • Quality • Trust • Online Fashion & Lifestyle",
                  color = TextSecondaryLight,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Normal
                )
                if (memberSince.isNotBlank()) {
                  Text(
                    text = "Member since $memberSince",
                    color = TextMutedLight,
                    fontSize = 10.sp
                  )
                }
              } else {
                Text(
                  text = "Guest Shopper",
                  fontWeight = FontWeight.Bold,
                  color = PureBlack,
                  fontSize = 16.sp
                )
                Text(
                  text = "Sign in to sync your cart & view your orders across devices",
                  color = TextSecondaryLight,
                  fontSize = 11.sp
                )
                Text(
                  text = "Nationwide Delivery across Pakistan 🇵🇰",
                  color = GoldDark,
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
                contentColor = PureBlack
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
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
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

    // 2.2 App Preferences & Shopping Tools Card (Theme, Alerts, Compare)
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("Preferences & Shopping Tools", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          HorizontalDivider(color = LightDivider)

          // Theme Selector Row
          AccountMenuRow(
            icon = Icons.Outlined.Palette,
            title = "Theme Mode",
            subtitle = when (appThemeMode) {
              "LIGHT" -> "Website White & Gold (Default)"
              "DARK" -> "Dark Mode"
              else -> "System Default"
            },
            modifier = Modifier.testTag("account_menu_theme_mode"),
            onClick = { showThemeDialog = true }
          )

          HorizontalDivider(color = LightDivider)

          // Product Alerts Row
          AccountMenuRow(
            icon = Icons.Outlined.NotificationsActive,
            iconTint = GoldPrimary,
            title = "My Product Alerts",
            subtitle = "${userAlerts.size} active price-drop & restock alerts",
            modifier = Modifier.testTag("account_menu_alerts"),
            onClick = {
              viewModel.loadUserAlerts()
              showManageAlertsDialog = true
            }
          )

          HorizontalDivider(color = LightDivider)

          // Product Comparison Row
          AccountMenuRow(
            icon = Icons.Outlined.Compare,
            iconTint = GoldPrimary,
            title = "Product Comparison",
            subtitle = if (compareProducts.isNotEmpty()) "${compareProducts.size} items in comparison table" else "Compare up to 4 items side-by-side",
            modifier = Modifier.testTag("account_menu_compare"),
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

    // 3. Help & Customer Care Section (Customer Support only)
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text("Help & Customer Care", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          HorizontalDivider(color = LightDivider)

          AccountMenuRow(
            icon = Icons.Outlined.SupportAgent,
            iconTint = GoldPrimary,
            title = "Customer Support",
            subtitle = "WhatsApp & Email",
            modifier = Modifier.testTag("account_menu_customer_support"),
            onClick = { showCustomerSupportDialog = true }
          )
        }
      }
    }

    // 4. Website Information & Policies Collapsible Accordion
    item {
      val chevronRotation by animateFloatAsState(
        targetValue = if (isWebsitePoliciesExpanded) 180f else 0f,
        label = "website_policies_chevron"
      )
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(
          1.dp,
          if (isWebsitePoliciesExpanded) GoldPrimary.copy(alpha = 0.7f) else LightCardBorder
        ),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .defaultMinSize(minHeight = 56.dp)
              .background(if (isWebsitePoliciesExpanded) LightGoldTint.copy(alpha = 0.65f) else PureWhite)
              .clickable { isWebsitePoliciesExpanded = !isWebsitePoliciesExpanded }
              .padding(horizontal = 16.dp, vertical = 14.dp)
              .testTag("website_policies_accordion_header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Box(
              modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(GoldPrimary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Outlined.Policy,
                contentDescription = null,
                tint = GoldPrimary,
                modifier = Modifier.size(18.dp)
              )
            }

            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Website Information & Policies",
                color = PureBlack,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
              )
              Text(
                text = if (isWebsitePoliciesExpanded) {
                  "Tap to collapse store links"
                } else {
                  "About Us, Terms, FAQs & Store Policies"
                },
                color = if (isWebsitePoliciesExpanded) GoldDark else TextSecondaryLight,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }

            Icon(
              imageVector = Icons.Default.KeyboardArrowDown,
              contentDescription = if (isWebsitePoliciesExpanded) "Collapse Website Information & Policies" else "Expand Website Information & Policies",
              tint = if (isWebsitePoliciesExpanded) GoldDark else PureBlack,
              modifier = Modifier
                .size(22.dp)
                .rotate(chevronRotation)
            )
          }

          AnimatedVisibility(
            visible = isWebsitePoliciesExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              HorizontalDivider(color = GoldPrimary.copy(alpha = 0.3f))

              websitePolicyLinks.forEachIndexed { index, policyLink ->
                AccountMenuRow(
                  icon = policyLink.icon,
                  iconTint = GoldPrimary,
                  title = policyLink.title,
                  subtitle = policyLink.url,
                  trailingIcon = Icons.Outlined.OpenInNew,
                  modifier = Modifier.testTag(policyLink.testTag),
                  onClick = { openWebsiteUrlInBrowser(context, policyLink.url) }
                )
                if (index < websitePolicyLinks.lastIndex) {
                  HorizontalDivider(color = LightDivider)
                }
              }
            }
          }
        }
      }
    }

    // 5. Account Settings & Data Privacy
    item {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 720.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Text("Account Settings & Data Rights", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
          HorizontalDivider(color = LightDivider)

          if (isUserLoggedIn) {
            // Change Password
            AccountMenuRow(
              icon = Icons.Outlined.LockReset,
              title = "Change Account Password",
              subtitle = "Safely update your login password",
              modifier = Modifier.testTag("account_menu_change_password"),
              onClick = { showChangePasswordDialog = true }
            )

            HorizontalDivider(color = LightDivider)

            // Delete My Account
            AccountMenuRow(
              icon = Icons.Outlined.DeleteForever,
              iconTint = RedDiscount,
              title = "Delete My Account",
              subtitle = if (userDeletionRequest != null) "Request status: ${userDeletionRequest?.status}" else "Submit deletion request for verification & review",
              modifier = Modifier.testTag("account_menu_delete_account"),
              onClick = { showDeleteAccountDialog = true }
            )

            HorizontalDivider(color = LightDivider)

            // Sign Out of Account
            AccountMenuRow(
              icon = Icons.Outlined.Logout,
              iconTint = RedDiscount,
              title = "Sign Out",
              subtitle = "Sign out of your active session (${currentUser?.email})",
              modifier = Modifier.testTag("account_menu_sign_out"),
              onClick = { showLogoutConfirmDialog = true }
            )
          } else {
            AccountMenuRow(
              icon = Icons.Outlined.DeleteForever,
              iconTint = RedDiscount,
              title = "Delete My Account",
              subtitle = "Sign in to manage or submit account deletion request",
              modifier = Modifier.testTag("account_menu_delete_account"),
              onClick = { viewModel.currentScreen.value = "login" }
            )
          }
        }
      }
    }
  }

  // Customer Support Dialog (WhatsApp + Official Email)
  if (showCustomerSupportDialog) {
    val whatsappUrl = "https://wa.me/923413399629"
    val officialEmail = "info@arshadcollection.store"
    AlertDialog(
      onDismissRequest = { showCustomerSupportDialog = false },
      containerColor = PureWhite,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = GoldPrimary)
          Text("Customer Support", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Contact Arshad Collection Customer Care directly:",
            color = TextSecondaryLight,
            fontSize = 12.sp
          )

          Surface(
            onClick = { openWebsiteUrlInBrowser(context, whatsappUrl) },
            shape = RoundedCornerShape(10.dp),
            color = LightSurfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, WhatsAppGreen.copy(alpha = 0.55f)),
            modifier = Modifier
              .fillMaxWidth()
              .defaultMinSize(minHeight = 56.dp)
              .testTag("customer_support_whatsapp_option")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(36.dp)
                  .clip(CircleShape)
                  .background(WhatsAppGreen.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(Icons.Default.Chat, contentDescription = null, tint = WhatsAppGreen, modifier = Modifier.size(18.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text("WhatsApp", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                  text = whatsappUrl,
                  color = GoldDark,
                  fontSize = 11.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = TextMutedLight, modifier = Modifier.size(16.dp))
            }
          }

          Surface(
            onClick = {
              val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$officialEmail")
                putExtra(Intent.EXTRA_SUBJECT, "Customer Inquiry - Arshad Collection")
                if (context !is android.app.Activity) {
                  addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
              }
              try {
                context.startActivity(intent)
              } catch (_: Exception) {
                Toast.makeText(context, "No email app found.", Toast.LENGTH_SHORT).show()
              }
            },
            shape = RoundedCornerShape(10.dp),
            color = LightSurfaceVariant,
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
            modifier = Modifier
              .fillMaxWidth()
              .defaultMinSize(minHeight = 56.dp)
              .testTag("customer_support_email_option")
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(36.dp)
                  .clip(CircleShape)
                  .background(GoldPrimary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(Icons.Default.Email, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(18.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text("Email", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                  text = officialEmail,
                  color = GoldDark,
                  fontSize = 11.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }
              Icon(Icons.Outlined.OpenInNew, contentDescription = null, tint = TextMutedLight, modifier = Modifier.size(16.dp))
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { showCustomerSupportDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
        ) {
          Text("Close", fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  // Account Deletion Confirmation Modal
  if (showDeleteAccountDialog) {
    AccountDeletionDialog(
      userEmail = currentUser?.email ?: "Guest",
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
      containerColor = PureWhite,
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 32)
          Text("Notifications & Alerts", color = PureBlack, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        if (notifications.isEmpty()) {
          Text("No notifications at this time.", color = TextSecondaryLight)
        } else {
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notifications) { notif ->
              Card(
                colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
                border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
                modifier = if (notif.actionLink.startsWith("http://") || notif.actionLink.startsWith("https://")) {
                  Modifier.clickable {
                    try {
                      context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(notif.actionLink)))
                    } catch (_: Exception) {}
                  }
                } else Modifier
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(notif.title, color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                  Text(notif.message, color = TextSecondaryLight, fontSize = 12.sp)
                  if (notif.actionLink.startsWith("http://") || notif.actionLink.startsWith("https://")) {
                    Text("Tap to open offer →", color = GoldDark, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
        ) {
          Text("Close", fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  // Logout Confirmation Dialog
  if (showLogoutConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showLogoutConfirmDialog = false },
      containerColor = PureWhite,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Logout, contentDescription = null, tint = RedDiscount)
          Text("Sign Out", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
      },
      text = {
        Text(
          "Are you sure you want to sign out from your Arshad Collection account? Your cart items and saved wishlist will remain preserved.",
          color = TextSecondaryLight,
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
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = PureWhite),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Sign Out", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showLogoutConfirmDialog = false }) {
          Text("Cancel", color = TextSecondaryLight)
        }
      }
    )
  }

  // Toast / Status Notice Dialog
  toastMessage?.let { msg ->
    AlertDialog(
      onDismissRequest = { toastMessage = null },
      containerColor = PureWhite,
      title = { Text("Account Notice", color = PureBlack, fontWeight = FontWeight.Bold) },
      text = { Text(msg, color = TextSecondaryLight) },
      confirmButton = {
        Button(
          onClick = { toastMessage = null },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
        ) {
          Text("OK", fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  // 1. Theme Selection Dialog (Light Website Default, Dark, System)
  if (showThemeDialog) {
    AlertDialog(
      onDismissRequest = { showThemeDialog = false },
      containerColor = PureWhite,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Palette, contentDescription = null, tint = GoldPrimary)
          Text("Select Theme", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(
            "LIGHT" to "Website White & Gold (Default)",
            "DARK" to "Dark Mode (Black & Gold)",
            "SYSTEM" to "Follow System Setting"
          ).forEach { (mode, label) ->
            val isSelected = appThemeMode == mode
            Surface(
              onClick = {
                viewModel.setThemeMode(mode)
                showThemeDialog = false
              },
              shape = RoundedCornerShape(10.dp),
              color = if (isSelected) LightGoldTint else LightSurfaceVariant,
              border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else LightCardBorder),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(label, color = PureBlack, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp)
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
          Text("Cancel", color = TextSecondaryLight)
        }
      }
    )
  }

  // 3. Manage Alerts Dialog (Price-Drop & Back-in-Stock - Requirement 7)
  if (showManageAlertsDialog) {
    AlertDialog(
      onDismissRequest = { showManageAlertsDialog = false },
      containerColor = PureWhite,
      shape = RoundedCornerShape(14.dp),
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = GoldPrimary)
          Text("My Product Alerts (${userAlerts.size})", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        if (userAlerts.isEmpty()) {
          Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Outlined.NotificationsOff, contentDescription = null, tint = TextMutedLight, modifier = Modifier.size(36.dp))
              Text("No active alerts", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
              Text("Tap 'Price Alert' or 'Restock Alert' on any product page to track changes.", color = TextSecondaryLight, fontSize = 11.sp, textAlign = TextAlign.Center)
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
                color = LightSurfaceVariant,
                border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(alert.productName, color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                    Text(
                      if (alert.alertType == "PRICE_DROP") "Price Drop Alert • Target Rs. ${alert.targetPrice.toInt()}" else "Back in Stock Alert",
                      color = if (alert.alertType == "PRICE_DROP") GoldDark else Color(0xFF065F46),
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
          Text("Close", color = GoldDark, fontWeight = FontWeight.Bold)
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
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(22.dp))
      Text(title, fontWeight = FontWeight.Bold, color = PureBlack, fontSize = 12.sp)
      Text(subtitle, color = TextSecondaryLight, fontSize = 10.sp)
    }
  }
}

@Composable
fun AccountMenuRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  iconTint: Color = GoldPrimary,
  trailingIcon: ImageVector = Icons.Default.ChevronRight,
  modifier: Modifier = Modifier,
  onClick: () -> Unit
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = 48.dp)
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
        .background(iconTint.copy(alpha = 0.14f)),
      contentAlignment = Alignment.Center
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
    }

    Column(modifier = Modifier.weight(1f)) {
      Text(title, color = PureBlack, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Text(
        text = subtitle,
        color = TextSecondaryLight,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    Icon(imageVector = trailingIcon, contentDescription = null, tint = TextMutedLight, modifier = Modifier.size(18.dp))
  }
}
