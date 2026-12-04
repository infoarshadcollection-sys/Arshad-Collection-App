package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ArshadTopBar
import com.example.ui.components.ProductImageView
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.AdMobInterstitialManager
import com.example.util.CurrencyFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
  viewModel: ShopViewModel,
  onBackClick: () -> Unit
) {
  val context = LocalContext.current
  val checkoutForm by viewModel.checkoutForm.collectAsState()
  val cartItems by viewModel.cartItems.collectAsState()
  val cartSummary by viewModel.cartSummary.collectAsState()
  val isPlacingOrder by viewModel.isPlacingOrder.collectAsState()
  val orderError by viewModel.orderPlacementError.collectAsState()
  val appliedSpinCoupon by viewModel.appliedSpinCoupon.collectAsState()
  val spinCouponInput by viewModel.spinCouponInput.collectAsState()
  val isSpinCouponValidating by viewModel.isSpinCouponValidating.collectAsState()
  val spinCouponError by viewModel.spinCouponErrorMessage.collectAsState()
  val appliedStandardCoupon by viewModel.appliedCouponCode.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()

  // Silently preload interstitial ad while customer is in checkout (never shown during checkout)
  LaunchedEffect(Unit) {
    AdMobInterstitialManager.preload(context)
  }

  // Major Pakistani Cities
  val pakistaniCities = listOf(
    "Karachi", "Lahore", "Islamabad", "Rawalpindi", "Faisalabad",
    "Multan", "Peshawar", "Quetta", "Sialkot", "Gujranwala",
    "Hyderabad", "Bahawalpur", "Sargodha", "Abbottabad", "Other City"
  )

  var cityDropdownExpanded by remember { mutableStateOf(false) }

  Scaffold(
    containerColor = PureWhite,
    topBar = {
      ArshadTopBar(
        title = "Checkout",
        showBackButton = true,
        onBackClick = onBackClick
      )
    },
    bottomBar = {
      Surface(
        color = PureWhite,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (orderError != null) {
            Text(
              text = orderError ?: "",
              color = RedDiscount,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold
            )
          }

          Button(
            onClick = { viewModel.placeOrder() },
            enabled = !isPlacingOrder,
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = GoldPrimary,
              contentColor = PureBlack
            )
          ) {
            if (isPlacingOrder) {
              CircularProgressIndicator(color = PureBlack, modifier = Modifier.size(22.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Placing Order...", fontWeight = FontWeight.Bold)
            } else {
              Text(
                text = "Place Order • ${CurrencyFormatter.format(cartSummary.grandTotal)}",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
              )
            }
          }
        }
      }
    }
  ) { paddingValues ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .background(PureWhite)
        .padding(paddingValues),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // 1. Delivery Contact Information
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(imageVector = Icons.Default.Person, contentDescription = null, tint = GoldPrimary)
              Text("Customer & Contact Information", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }

            HorizontalDivider(color = LightDivider)

            OutlinedTextField(
              value = checkoutForm.fullName,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(fullName = it) },
              label = { Text("Full Name *") },
              placeholder = { Text("e.g. Arshad Ahmed") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
              value = checkoutForm.phone,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(phone = it) },
              label = { Text("Mobile / WhatsApp Number *") },
              placeholder = { Text("0341-3399629") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
              value = checkoutForm.email,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(email = it) },
              label = { Text("Email Address (Optional)") },
              placeholder = { Text("info@arshadcollection.store") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
        }
      }

      // 2. Shipping Address in Pakistan
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(imageVector = Icons.Default.LocationOn, contentDescription = null, tint = GoldPrimary)
              Text("Shipping Address (Pakistan)", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }

            HorizontalDivider(color = LightDivider)

            // City Picker Dropdown
            Box(modifier = Modifier.fillMaxWidth()) {
              OutlinedTextField(
                value = checkoutForm.city,
                onValueChange = {},
                readOnly = true,
                label = { Text("City *") },
                trailingIcon = {
                  IconButton(onClick = { cityDropdownExpanded = true }) {
                    Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = "Select City", tint = GoldPrimary)
                  }
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { cityDropdownExpanded = true }
              )

              DropdownMenu(
                expanded = cityDropdownExpanded,
                onDismissRequest = { cityDropdownExpanded = false },
                modifier = Modifier.background(PureWhite)
              ) {
                pakistaniCities.forEach { city ->
                  DropdownMenuItem(
                    text = { Text(city, color = PureBlack) },
                    onClick = {
                      viewModel.checkoutForm.value = checkoutForm.copy(city = city)
                      cityDropdownExpanded = false
                    }
                  )
                }
              }
            }

            OutlinedTextField(
              value = checkoutForm.area,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(area = it) },
              label = { Text("Area / Sector / Colony") },
              placeholder = { Text("e.g. Gulshan-e-Iqbal, DHA Phase 5, Model Town") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
              value = checkoutForm.address,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(address = it) },
              label = { Text("Complete Street Address / House No. *") },
              placeholder = { Text("House # 12, Street 4, Near Landmark") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
              value = checkoutForm.deliveryInstructions,
              onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(deliveryInstructions = it) },
              label = { Text("Special Delivery Notes / Timings (Optional)") },
              placeholder = { Text("e.g. Call before delivery, deliver after 2 PM") },
              minLines = 2,
              modifier = Modifier.fillMaxWidth()
            )
          }
        }
      }

      // 2.5 Gift Shopping Section (Requirement 10)
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, if (checkoutForm.isGift) GoldPrimary else LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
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
                Icon(Icons.Outlined.CardGiftcard, contentDescription = null, tint = GoldPrimary)
                Text("This order is a gift 🎁", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
              }
              Switch(
                checked = checkoutForm.isGift,
                onCheckedChange = { viewModel.checkoutForm.value = checkoutForm.copy(isGift = it) },
                colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = GoldPrimary)
              )
            }

            if (checkoutForm.isGift) {
              HorizontalDivider(color = LightDivider)

              OutlinedTextField(
                value = checkoutForm.giftRecipientName,
                onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(giftRecipientName = it) },
                label = { Text("Recipient Name (For gift card)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
              )

              OutlinedTextField(
                value = checkoutForm.giftMessage,
                onValueChange = { viewModel.checkoutForm.value = checkoutForm.copy(giftMessage = it) },
                label = { Text("Personalized Gift Message") },
                placeholder = { Text("e.g. Wishing you joy and blessings on your special day!") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Luxury Gold Gift Packaging (+Rs. 150)", color = PureBlack, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                  Text("Premium Arshad Collection box with gold satin ribbon", color = TextSecondaryLight, fontSize = 11.sp)
                }
                Checkbox(
                  checked = checkoutForm.luxuryGiftWrap,
                  onCheckedChange = { viewModel.checkoutForm.value = checkoutForm.copy(luxuryGiftWrap = it) },
                  colors = CheckboxDefaults.colors(checkedColor = GoldPrimary)
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Hide Prices on Packing Slip", color = PureBlack, fontSize = 13.sp)
                  Text("Ensure package arrives without retail cost displayed", color = TextMutedLight, fontSize = 11.sp)
                }
                Checkbox(
                  checked = checkoutForm.hidePricesOnPackingSlip,
                  onCheckedChange = { viewModel.checkoutForm.value = checkoutForm.copy(hidePricesOnPackingSlip = it) },
                  colors = CheckboxDefaults.colors(checkedColor = GoldPrimary)
                )
              }
            }
          }
        }
      }

      // 3. Payment Method
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(imageVector = Icons.Default.Payment, contentDescription = null, tint = GoldPrimary)
              Text("Payment Method", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }

            HorizontalDivider(color = LightDivider)

            val hasAnyGateway = appSettings.isCodEnabled ||
              appSettings.isBankTransferEnabled ||
              appSettings.isJazzCashEnabled ||
              appSettings.isEasyPaisaEnabled
            val showCod = appSettings.isCodEnabled || !hasAnyGateway

            // 1. Cash on Delivery
            if (showCod) {
              PaymentOptionRow(
                title = "Cash on Delivery (COD)",
                subtitle = "Pay cash in PKR when courier arrives at your doorstep across Pakistan.",
                isSelected = checkoutForm.paymentMethod == "Cash on Delivery",
                modifier = Modifier.testTag("payment_option_cod"),
                onSelect = { viewModel.checkoutForm.value = checkoutForm.copy(paymentMethod = "Cash on Delivery") }
              )
            }

            // 2. Direct Bank Transfer
            if (appSettings.isBankTransferEnabled) {
              val bankHeader = if (appSettings.bankName.isNotBlank()) {
                "Direct Bank Transfer (${appSettings.bankName})"
              } else {
                "Direct Bank Transfer"
              }
              val bankDetails = buildList {
                if (appSettings.bankAccountTitle.isNotBlank()) add("Title: ${appSettings.bankAccountTitle}")
                if (appSettings.bankAccountNumber.isNotBlank()) add("A/C: ${appSettings.bankAccountNumber}")
                if (appSettings.bankIban.isNotBlank()) add("IBAN: ${appSettings.bankIban}")
                if (appSettings.paymentInstructions.isNotBlank()) add(appSettings.paymentInstructions)
              }.joinToString(" • ").ifBlank {
                "Transfer to Arshad Collection business account. Account details provided on confirmation."
              }
              PaymentOptionRow(
                title = bankHeader,
                subtitle = bankDetails,
                isSelected = checkoutForm.paymentMethod == "Direct Bank Transfer",
                modifier = Modifier.testTag("payment_option_bank"),
                onSelect = { viewModel.checkoutForm.value = checkoutForm.copy(paymentMethod = "Direct Bank Transfer") }
              )
            }

            // 3. JazzCash
            if (appSettings.isJazzCashEnabled) {
              val jcNum = appSettings.jazzCashNumber.ifBlank { appSettings.whatsappNumber.ifBlank { "0341-3399629" } }
              val jcTitle = appSettings.jazzCashAccountTitle.ifBlank { "Arshad Collection" }
              val jcInstr = appSettings.paymentInstructions.ifBlank { "WhatsApp screenshot for instant verification." }
              PaymentOptionRow(
                title = "JazzCash ($jcNum)",
                subtitle = "Send payment to $jcNum ($jcTitle). $jcInstr",
                isSelected = checkoutForm.paymentMethod == "JazzCash",
                modifier = Modifier.testTag("payment_option_jazzcash"),
                onSelect = { viewModel.checkoutForm.value = checkoutForm.copy(paymentMethod = "JazzCash") }
              )
            }

            // 4. EasyPaisa
            if (appSettings.isEasyPaisaEnabled) {
              val epNum = appSettings.easyPaisaNumber.ifBlank { appSettings.whatsappNumber.ifBlank { "0341-3399629" } }
              val epTitle = appSettings.easyPaisaAccountTitle.ifBlank { "Arshad Collection" }
              val epInstr = appSettings.paymentInstructions.ifBlank { "WhatsApp screenshot for instant verification." }
              PaymentOptionRow(
                title = "EasyPaisa ($epNum)",
                subtitle = "Send payment to $epNum ($epTitle). $epInstr",
                isSelected = checkoutForm.paymentMethod == "EasyPaisa",
                modifier = Modifier.testTag("payment_option_easypaisa"),
                onSelect = { viewModel.checkoutForm.value = checkoutForm.copy(paymentMethod = "EasyPaisa") }
              )
            }
          }
        }
      }

      // 3.5 Spin & Win Coupon
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("spin_coupon_card"),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (appliedSpinCoupon != null) GoldPrimary else LightCardBorder
          ),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(imageVector = Icons.Outlined.CardGiftcard, contentDescription = null, tint = GoldPrimary)
              Text("Spin & Win coupon", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }

            HorizontalDivider(color = LightDivider)

            val activeSpin = appliedSpinCoupon
            if (activeSpin != null) {
              Surface(
                color = LightGoldTint,
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("spin_coupon_applied_banner")
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                  ) {
                    Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = GoldDark, modifier = Modifier.size(18.dp))
                    Column {
                      Text(
                        text = "Code '${activeSpin.code}' applied",
                        color = PureBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                      )
                      Text(
                        text = if (activeSpin.isFreeDelivery) {
                          "Free shipping unlocked (product prices unchanged)"
                        } else {
                          "Product discount: - ${CurrencyFormatter.format(activeSpin.discount)}"
                        },
                        color = Color(0xFF065F46),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                      )
                    }
                  }

                  Text(
                    text = "Remove",
                    color = RedDiscount,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                      .clickable { viewModel.removeSpinCoupon() }
                      .padding(horizontal = 6.dp, vertical = 4.dp)
                      .testTag("spin_coupon_remove_button")
                  )
                }
              }
            } else {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                OutlinedTextField(
                  value = spinCouponInput,
                  onValueChange = {
                    viewModel.spinCouponInput.value = it
                    if (spinCouponError != null) {
                      viewModel.spinCouponErrorMessage.value = null
                    }
                  },
                  placeholder = { Text("Enter Spin & Win coupon", fontSize = 13.sp, color = TextMutedLight) },
                  singleLine = true,
                  enabled = !isSpinCouponValidating,
                  modifier = Modifier
                    .weight(1f)
                    .testTag("spin_coupon_input"),
                  shape = RoundedCornerShape(8.dp),
                  colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = GoldPrimary,
                    unfocusedBorderColor = LightCardBorder,
                    focusedContainerColor = LightSurfaceVariant,
                    unfocusedContainerColor = LightSurfaceVariant,
                    focusedTextColor = PureBlack,
                    unfocusedTextColor = PureBlack
                  )
                )

                Button(
                  onClick = { viewModel.applySpinCoupon(spinCouponInput) },
                  enabled = !isSpinCouponValidating && spinCouponInput.isNotBlank(),
                  shape = RoundedCornerShape(8.dp),
                  colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = PureBlack
                  ),
                  modifier = Modifier
                    .height(52.dp)
                    .testTag("spin_coupon_apply_button")
                ) {
                  if (isSpinCouponValidating) {
                    CircularProgressIndicator(color = PureBlack, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                  } else {
                    Text("Apply", fontWeight = FontWeight.Bold)
                  }
                }
              }

              if (appliedStandardCoupon.isNotBlank()) {
                Text(
                  text = "Standard voucher '$appliedStandardCoupon' is currently applied. Applying a Spin & Win coupon replaces it (one coupon per order).",
                  color = TextSecondaryLight,
                  fontSize = 11.sp
                )
              }
            }

            if (!spinCouponError.isNullOrBlank()) {
              Text(
                text = spinCouponError ?: "",
                color = RedDiscount,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag("spin_coupon_error")
              )
            }
          }
        }
      }

      // 4. Order Review
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text("Order Breakdown (${cartItems.size} items)", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

            cartItems.forEach { item ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Box(
                  modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(LightSurfaceVariant)
                ) {
                  ProductImageView(
                    imageSource = item.product.images.firstOrNull() ?: "",
                    contentDescription = item.product.name,
                    modifier = Modifier.fillMaxSize()
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(item.product.name, color = PureBlack, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                  Text("Qty: ${item.quantity} • ${item.selectedSize.ifBlank { "Standard" }}", color = TextSecondaryLight, fontSize = 11.sp)
                }
                Text(CurrencyFormatter.format(item.itemTotal), color = PureBlack, fontSize = 12.sp, fontWeight = FontWeight.Bold)
              }
            }

            HorizontalDivider(color = LightDivider)

            SummaryRow("Subtotal", CurrencyFormatter.format(cartSummary.subtotal))
            if (cartSummary.discount > 0) {
              val discountLabel = if (appliedSpinCoupon != null) {
                "Spin & Win Coupon (${appliedSpinCoupon?.code})"
              } else {
                "Coupon Discount"
              }
              SummaryRow(discountLabel, "- ${CurrencyFormatter.format(cartSummary.discount)}", valueColor = Color(0xFF065F46))
            }
            if (cartSummary.giftWrapFee > 0) {
              SummaryRow("Luxury Gift Wrapping", "+ ${CurrencyFormatter.format(cartSummary.giftWrapFee)}", valueColor = GoldDark)
            }
            val deliveryLabelValue = when {
              appliedSpinCoupon?.isFreeDelivery == true && cartSummary.deliveryFee == 0.0 -> "FREE (Spin & Win)"
              cartSummary.deliveryFee == 0.0 -> "FREE"
              else -> CurrencyFormatter.format(cartSummary.deliveryFee)
            }
            SummaryRow("Delivery Fee", deliveryLabelValue, valueColor = if (cartSummary.deliveryFee == 0.0) Color(0xFF065F46) else PureBlack)

            HorizontalDivider(color = LightDivider)

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Total Payable", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 15.sp)
              Text(CurrencyFormatter.format(cartSummary.grandTotal), color = GoldDark, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
fun PaymentOptionRow(
  title: String,
  subtitle: String,
  isSelected: Boolean,
  modifier: Modifier = Modifier,
  onSelect: () -> Unit
) {
  Surface(
    onClick = onSelect,
    shape = RoundedCornerShape(8.dp),
    color = if (isSelected) LightGoldTint else LightSurfaceVariant,
    border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else LightCardBorder),
    modifier = modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      RadioButton(
        selected = isSelected,
        onClick = onSelect,
        colors = RadioButtonDefaults.colors(
          selectedColor = GoldPrimary,
          unselectedColor = TextSecondaryLight
        )
      )

      Column {
        Text(title, fontWeight = FontWeight.Bold, color = PureBlack, fontSize = 13.sp)
        Text(subtitle, color = TextSecondaryLight, fontSize = 11.sp, lineHeight = 15.sp)
      }
    }
  }
}
