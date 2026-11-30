package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.*
import com.example.util.CurrencyFormatter
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AdminCustomersView(
  customers: List<CustomerProfileSummary>,
  orders: List<CustomerOrder>,
  onViewOrderInvoice: (CustomerOrder) -> Unit = {}
) {
  var searchQuery by remember { mutableStateOf("") }
  var expandedCustomerKey by remember { mutableStateOf<String?>(null) }

  val filteredCustomers = remember(customers, searchQuery) {
    val q = searchQuery.trim()
    if (q.isBlank()) {
      customers
    } else {
      customers.filter { c ->
        c.username.contains(q, ignoreCase = true) ||
          c.email.contains(q, ignoreCase = true) ||
          c.phone.contains(q, ignoreCase = true) ||
          c.city.contains(q, ignoreCase = true) ||
          c.area.contains(q, ignoreCase = true)
      }
    }
  }

  val totalCustomersCount = customers.size
  val totalCustomerRevenue = remember(customers) { customers.sumOf { it.totalSpent } }
  val repeatCustomersCount = remember(customers) { customers.count { it.ordersCount >= 2 } }
  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Column {
        Text(
          "Customer Directory & CRM ($totalCustomersCount)",
          fontWeight = FontWeight.Bold,
          color = Color.White,
          fontSize = 16.sp
        )
        Text(
          "Centralized accounts, order frequency & total spend across Website and Android App",
          color = TextSecondaryDark,
          fontSize = 11.sp
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        AdminMiniStatCard("Customers", "$totalCustomersCount", GoldPrimary, Modifier.weight(1f))
        AdminMiniStatCard("Repeat Buyers", "$repeatCustomersCount", GreenStock, Modifier.weight(1f))
        AdminMiniStatCard("Total LTV", CurrencyFormatter.format(totalCustomerRevenue), GoldLight, Modifier.weight(1.2f))
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search by name, email, phone, or city...", fontSize = 12.sp) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(
              onClick = { searchQuery = "" },
              modifier = Modifier.testTag("admin_customers_clear_search")
            ) {
              Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextMutedDark)
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("admin_customers_search_input")
      )
    }

    if (filteredCustomers.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, BlackCardBorder)
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Outlined.People, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(36.dp))
            Text(
              if (customers.isEmpty()) "No customer profiles synced yet" else "No customers match '$searchQuery'",
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 14.sp
            )
            Text(
              "Registered users and customers placing orders from the app or website will appear here.",
              color = TextSecondaryDark,
              fontSize = 11.sp
            )
          }
        }
      }
    } else {
      items(
        items = filteredCustomers,
        key = { c -> listOf(c.email, c.userUid, c.phone, c.username).firstOrNull { it.isNotBlank() } ?: c.hashCode().toString() }
      ) { customer ->
        val rowKey = listOf(customer.email, customer.userUid, customer.phone).firstOrNull { it.isNotBlank() } ?: customer.username
        val isExpanded = expandedCustomerKey == rowKey
        val matchingOrders = remember(orders, customer) {
          orders.filter { o ->
            (customer.email.isNotBlank() && o.email.equals(customer.email, ignoreCase = true)) ||
              (customer.phone.isNotBlank() && o.phone == customer.phone) ||
              (customer.userUid.isNotBlank() && customer.userUid != "guest_user" && o.userId == customer.userUid)
          }.sortedByDescending { it.createdAt }
        }

        Card(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { expandedCustomerKey = if (isExpanded) null else rowKey }
            .testTag("admin_customer_card_$rowKey"),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, if (isExpanded) GoldPrimary.copy(alpha = 0.7f) else BlackCardBorder)
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
              ) {
                Surface(
                  color = GoldPrimary.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(8.dp),
                  border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
                  modifier = Modifier.size(38.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = customer.username.firstOrNull()?.uppercaseChar()?.toString() ?: "C",
                      color = GoldPrimary,
                      fontWeight = FontWeight.ExtraBold,
                      fontSize = 15.sp
                    )
                  }
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    customer.username.ifBlank { "Customer" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  if (customer.email.isNotBlank()) {
                    Text(
                      customer.email,
                      color = TextSecondaryDark,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                }
              }

              Column(horizontalAlignment = Alignment.End) {
                Text(
                  CurrencyFormatter.format(customer.totalSpent),
                  color = GoldPrimary,
                  fontWeight = FontWeight.ExtraBold,
                  fontSize = 13.sp
                )
                Text(
                  "${maxOf(customer.ordersCount, matchingOrders.size)} order(s)",
                  color = GreenStock,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.SemiBold
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              val contactLine = listOfNotNull(
                customer.phone.takeIf { it.isNotBlank() },
                customer.city.takeIf { it.isNotBlank() },
                customer.area.takeIf { it.isNotBlank() }
              ).joinToString(" • ").ifBlank { "Profile synced — no address saved yet" }

              Text(
                text = contactLine,
                color = GoldLight,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )

              Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                tint = GoldPrimary,
                modifier = Modifier.size(18.dp)
              )
            }

            if (isExpanded) {
              HorizontalDivider(color = BlackDivider)
              if (customer.address.isNotBlank()) {
                Text("Address: ${customer.address}", color = TextSecondaryDark, fontSize = 11.sp)
              }
              if (customer.lastOrderAt > 0L) {
                Text(
                  "Last Activity: ${dateFormatter.format(Date(customer.lastOrderAt))}",
                  color = TextMutedDark,
                  fontSize = 10.sp
                )
              }

              if (matchingOrders.isEmpty()) {
                Text("No orders placed by this customer yet.", color = TextMutedDark, fontSize = 11.sp)
              } else {
                Text(
                  "Recent Orders (${matchingOrders.size})",
                  color = GoldPrimary,
                  fontWeight = FontWeight.Bold,
                  fontSize = 11.sp
                )
                matchingOrders.take(5).forEach { ord ->
                  Surface(
                    onClick = { onViewOrderInvoice(ord) },
                    color = BlackSurfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, BlackCardBorder),
                    modifier = Modifier.fillMaxWidth()
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(ord.orderNumber, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Text(
                          "${ord.orderStatus.displayName} • ${ord.paymentMethod}",
                          color = TextSecondaryDark,
                          fontSize = 10.sp
                        )
                      }
                      Text(
                        CurrencyFormatter.format(ord.total),
                        color = GoldPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun AdminPaymentSettingsCard(
  isCodEnabled: Boolean,
  onCodEnabledChange: (Boolean) -> Unit,
  isBankTransferEnabled: Boolean,
  onBankTransferEnabledChange: (Boolean) -> Unit,
  isJazzCashEnabled: Boolean,
  onJazzCashEnabledChange: (Boolean) -> Unit,
  isEasyPaisaEnabled: Boolean,
  onEasyPaisaEnabledChange: (Boolean) -> Unit,
  bankName: String,
  onBankNameChange: (String) -> Unit,
  bankAccountTitle: String,
  onBankAccountTitleChange: (String) -> Unit,
  bankAccountNumber: String,
  onBankAccountNumberChange: (String) -> Unit,
  bankIban: String,
  onBankIbanChange: (String) -> Unit,
  jazzCashNumber: String,
  onJazzCashNumberChange: (String) -> Unit,
  jazzCashAccountTitle: String,
  onJazzCashAccountTitleChange: (String) -> Unit,
  easyPaisaNumber: String,
  onEasyPaisaNumberChange: (String) -> Unit,
  easyPaisaAccountTitle: String,
  onEasyPaisaAccountTitleChange: (String) -> Unit,
  paymentInstructions: String,
  onPaymentInstructionsChange: (String) -> Unit,
  onSaveAllSettings: () -> Unit,
  savedSuccess: Boolean
) {
  val enabledCount = listOf(isCodEnabled, isBankTransferEnabled, isJazzCashEnabled, isEasyPaisaEnabled).count { it }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("admin_payment_settings_card"),
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(Icons.Default.Payment, contentDescription = null, tint = GoldPrimary)
        Column {
          Text("Payment Gateway & Wallet Settings", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          Text("Configure Checkout methods across all devices", color = TextSecondaryDark, fontSize = 11.sp)
        }
      }

      if (enabledCount == 0) {
        Surface(
          color = RedDiscount.copy(alpha = 0.14f),
          shape = RoundedCornerShape(6.dp),
          border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.5f))
        ) {
          Text(
            "At least one payment method must remain enabled. Cash on Delivery will be used as fallback.",
            color = RedDiscount,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(8.dp)
          )
        }
      }

      PaymentGatewayToggleRow(
        title = "Cash on Delivery (COD)",
        subtitle = "Collect cash nationwide on courier delivery",
        checked = isCodEnabled,
        onCheckedChange = onCodEnabledChange,
        tag = "toggle_cod"
      )

      PaymentGatewayToggleRow(
        title = "Direct Bank Transfer",
        subtitle = "Display bank account & IBAN details in checkout",
        checked = isBankTransferEnabled,
        onCheckedChange = onBankTransferEnabledChange,
        tag = "toggle_bank_transfer"
      )

      if (isBankTransferEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = bankName,
            onValueChange = onBankNameChange,
            label = { Text("Bank Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = bankAccountTitle,
            onValueChange = onBankAccountTitleChange,
            label = { Text("Account Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = bankAccountNumber,
              onValueChange = onBankAccountNumberChange,
              label = { Text("Account Number") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = bankIban,
              onValueChange = onBankIbanChange,
              label = { Text("IBAN (Optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }
      }

      PaymentGatewayToggleRow(
        title = "JazzCash Mobile Wallet",
        subtitle = "Accept advance wallet transfers via JazzCash",
        checked = isJazzCashEnabled,
        onCheckedChange = onJazzCashEnabledChange,
        tag = "toggle_jazzcash"
      )

      if (isJazzCashEnabled) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = jazzCashNumber,
            onValueChange = onJazzCashNumberChange,
            label = { Text("JazzCash Number") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
          OutlinedTextField(
            value = jazzCashAccountTitle,
            onValueChange = onJazzCashAccountTitleChange,
            label = { Text("JazzCash Title") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
        }
      }

      PaymentGatewayToggleRow(
        title = "EasyPaisa Mobile Wallet",
        subtitle = "Accept advance wallet transfers via EasyPaisa",
        checked = isEasyPaisaEnabled,
        onCheckedChange = onEasyPaisaEnabledChange,
        tag = "toggle_easypaisa"
      )

      if (isEasyPaisaEnabled) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = easyPaisaNumber,
            onValueChange = onEasyPaisaNumberChange,
            label = { Text("EasyPaisa Number") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
          OutlinedTextField(
            value = easyPaisaAccountTitle,
            onValueChange = onEasyPaisaAccountTitleChange,
            label = { Text("EasyPaisa Title") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
        }
      }

      OutlinedTextField(
        value = paymentInstructions,
        onValueChange = onPaymentInstructionsChange,
        label = { Text("Customer Payment Verification Instructions") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth()
      )

      Button(
        onClick = onSaveAllSettings,
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("save_payment_settings_button")
      ) {
        Text("Save Payment & Store Settings", fontWeight = FontWeight.Bold)
      }

      if (savedSuccess) {
        Text(
          "Payment & store settings saved and synced!",
          color = GreenStock,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
      }
    }
  }
}

@Composable
private fun PaymentGatewayToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
      Text(subtitle, color = TextSecondaryDark, fontSize = 11.sp)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(tag),
      colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GoldPrimary)
    )
  }
}

@Composable
fun EnhancedCouponDialog(
  initialCoupon: Coupon? = null,
  onDismiss: () -> Unit,
  onSave: (Coupon) -> Unit
) {
  val isEditMode = initialCoupon != null
  var code by remember { mutableStateOf(initialCoupon?.code ?: "") }
  var discountType by remember { mutableStateOf(initialCoupon?.discountType ?: DiscountType.PERCENTAGE) }
  var discountValue by remember {
    mutableStateOf(
      initialCoupon?.discountValue?.let { if (it > 0) it.toLong().toString() else "" } ?: ""
    )
  }
  var minAmount by remember {
    mutableStateOf(
      initialCoupon?.minOrderAmount?.toLong()?.toString() ?: "2000"
    )
  }
  var maxDiscount by remember {
    mutableStateOf(
      initialCoupon?.maxDiscount?.let { if (it > 0) it.toLong().toString() else "" } ?: ""
    )
  }
  var expiryDate by remember { mutableStateOf(initialCoupon?.expiryDate ?: "") }
  var usageLimit by remember { mutableStateOf((initialCoupon?.usageLimit ?: 100).toString()) }
  var isActive by remember { mutableStateOf(initialCoupon?.isActive ?: true) }
  var formError by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BlackSurface,
    title = {
      Text(
        text = if (isEditMode) "Edit Coupon '${initialCoupon?.code}'" else "Create Discount Coupon",
        color = GoldPrimary,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = code,
          onValueChange = { code = it; formError = null },
          label = { Text("Coupon Code * (e.g. SAVE15)") },
          enabled = !isEditMode,
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("coupon_code_input")
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(
            selected = discountType == DiscountType.PERCENTAGE,
            onClick = { discountType = DiscountType.PERCENTAGE; formError = null },
            label = { Text("Percentage (%)", fontSize = 11.sp) },
            modifier = Modifier.weight(1f),
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
          FilterChip(
            selected = discountType == DiscountType.FIXED,
            onClick = { discountType = DiscountType.FIXED; formError = null },
            label = { Text("Fixed (PKR)", fontSize = 11.sp) },
            modifier = Modifier.weight(1f),
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = discountValue,
            onValueChange = { discountValue = it; formError = null },
            label = {
              Text(if (discountType == DiscountType.PERCENTAGE) "Discount % *" else "Amount (PKR) *")
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f)
          )

          OutlinedTextField(
            value = minAmount,
            onValueChange = { minAmount = it },
            label = { Text("Min Spend (PKR)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
        }

        if (discountType == DiscountType.PERCENTAGE) {
          OutlinedTextField(
            value = maxDiscount,
            onValueChange = { maxDiscount = it },
            label = { Text("Max Discount Cap (PKR, 0 = none)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = expiryDate,
            onValueChange = { expiryDate = it },
            label = { Text("Expiry (YYYY-MM-DD)") },
            placeholder = { Text("Optional") },
            singleLine = true,
            modifier = Modifier.weight(1.2f)
          )
          OutlinedTextField(
            value = usageLimit,
            onValueChange = { usageLimit = it },
            label = { Text("Usage Limit") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.weight(0.8f)
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Active & Redeemable", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
          Switch(
            checked = isActive,
            onCheckedChange = { isActive = it },
            colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
          )
        }

        if (formError != null) {
          Text(formError ?: "", color = RedDiscount, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanCode = code.trim().uppercase(Locale.ROOT)
          val parsedValue = discountValue.toDoubleOrNull()
          if (cleanCode.isBlank()) {
            formError = "Please enter a coupon code."
            return@Button
          }
          if (parsedValue == null || parsedValue <= 0.0) {
            formError = "Please enter a valid positive discount value."
            return@Button
          }
          if (discountType == DiscountType.PERCENTAGE && parsedValue > 100.0) {
            formError = "Percentage discount cannot exceed 100%."
            return@Button
          }
          onSave(
            Coupon(
              code = cleanCode,
              discountType = discountType,
              discountValue = parsedValue,
              minOrderAmount = (minAmount.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
              maxDiscount = (maxDiscount.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
              expiryDate = expiryDate.trim(),
              usageLimit = (usageLimit.toIntOrNull() ?: 100).coerceAtLeast(0),
              isActive = isActive
            )
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
        modifier = Modifier.testTag("coupon_save_button")
      ) {
        Text(if (isEditMode) "Save Changes" else "Create Coupon", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondaryDark) }
    }
  )
}
