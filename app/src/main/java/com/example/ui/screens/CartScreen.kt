package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CartItem
import com.example.data.model.DeliveryCalculator
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ProductImageView
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CurrencyFormatter
import com.example.util.WhatsAppHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartScreen(
  viewModel: ShopViewModel,
  onProceedToCheckout: () -> Unit,
  onExploreProducts: () -> Unit
) {
  val cartItems by viewModel.cartItems.collectAsState()
  val cartSummary by viewModel.cartSummary.collectAsState()
  val appliedCoupon by viewModel.appliedCouponCode.collectAsState()
  val couponError by viewModel.couponErrorMessage.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()

  var couponInput by remember { mutableStateOf("") }
  val context = LocalContext.current

  if (cartItems.isEmpty()) {
    EmptyStateView(
      icon = Icons.Outlined.ShoppingBag,
      title = "Your Shopping Cart is Empty",
      subtitle = "Add Shalwar Kameez, bedsheets, luxury curtains, crockery, and handcrafted accessories to your cart.",
      actionText = "Start Shopping",
      onActionClick = onExploreProducts
    )
  } else {
    Scaffold(
      containerColor = PureWhite,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text("Total Amount", color = TextSecondaryLight, fontSize = 12.sp)
                Text(
                  text = CurrencyFormatter.format(cartSummary.grandTotal),
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.ExtraBold,
                  color = PureBlack
                )
              }

              Button(
                onClick = onProceedToCheckout,
                modifier = Modifier
                  .weight(1f)
                  .padding(start = 16.dp)
                  .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = GoldPrimary,
                  contentColor = PureBlack
                )
              ) {
                Text("Checkout", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(imageVector = Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        // 1. Free Shipping Progress Bar
        if (appSettings.isFreeDeliveryEnabled) {
          item {
            val isUnlocked = DeliveryCalculator.isFreeDeliveryUnlocked(cartSummary.subtotal, appSettings)
            val progressMessage = DeliveryCalculator.formatProgressMessage(
              subtotal = cartSummary.subtotal,
              settings = appSettings,
              currencyFormatter = { amount -> CurrencyFormatter.format(amount) }
            )
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("cart_free_delivery_card"),
              colors = CardDefaults.cardColors(containerColor = if (isUnlocked) Color(0xFFECFDF5) else PureWhite),
              border = androidx.compose.foundation.BorderStroke(1.dp, if (isUnlocked) GreenStock.copy(alpha = 0.6f) else LightCardBorder),
              shape = RoundedCornerShape(10.dp)
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.LocalShipping,
                      contentDescription = "Free Delivery Progress",
                      tint = if (isUnlocked) Color(0xFF065F46) else GoldPrimary,
                      modifier = Modifier.size(16.dp)
                    )
                    Text(
                      text = progressMessage,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                      color = if (isUnlocked) Color(0xFF065F46) else PureBlack
                    )
                  }
                }

                LinearProgressIndicator(
                  progress = { cartSummary.freeDeliveryProgress },
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .testTag("cart_free_delivery_progress"),
                  color = if (isUnlocked) GreenStock else GoldPrimary,
                  trackColor = LightSurfaceVariant
                )
              }
            }
          }
        }

        // 2. Cart Items List
        items(cartItems, key = { it.id }) { item ->
          CartItemRow(
            item = item,
            onIncrease = { viewModel.updateCartItemQuantity(item.id, item.quantity + 1) },
            onDecrease = { viewModel.updateCartItemQuantity(item.id, item.quantity - 1) },
            onRemove = { viewModel.removeCartItem(item.id) }
          )
        }

        // 3. Promo Code Card
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
            shape = RoundedCornerShape(10.dp)
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text("Discount Voucher / Coupon", fontWeight = FontWeight.Bold, color = PureBlack, fontSize = 13.sp)

              if (appliedCoupon.isNotBlank()) {
                Surface(
                  color = LightGoldTint,
                  shape = RoundedCornerShape(8.dp),
                  border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                      Icon(imageVector = Icons.Default.Check, contentDescription = null, tint = GoldDark, modifier = Modifier.size(16.dp))
                      Text("Code '$appliedCoupon' Applied", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Text(
                      text = "Remove",
                      color = RedDiscount,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.clickable { viewModel.removeCoupon() }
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
                    value = couponInput,
                    onValueChange = { couponInput = it },
                    placeholder = { Text("e.g. ARSHAD10", fontSize = 13.sp, color = TextMutedLight) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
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
                    onClick = {
                      if (couponInput.isNotBlank()) {
                        viewModel.applyCoupon(couponInput)
                      }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                      containerColor = GoldPrimary,
                      contentColor = PureBlack
                    ),
                    modifier = Modifier.height(52.dp)
                  ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                  }
                }
              }

              if (couponError != null) {
                Text(
                  text = couponError ?: "",
                  color = RedDiscount,
                  fontSize = 11.sp
                )
              }
            }
          }
        }

        // 4. Order Summary Card
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
            shape = RoundedCornerShape(10.dp)
          ) {
            Column(
              modifier = Modifier.padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Text("Order Summary", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

              HorizontalDivider(color = LightDivider)

              SummaryRow("Items Subtotal", CurrencyFormatter.format(cartSummary.subtotal))

              if (cartSummary.discount > 0) {
                SummaryRow("Coupon Discount", "- ${CurrencyFormatter.format(cartSummary.discount)}", valueColor = Color(0xFF065F46))
              }

              SummaryRow(
                label = "Delivery Fee (Nationwide)",
                value = if (cartSummary.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(cartSummary.deliveryFee),
                valueColor = if (cartSummary.deliveryFee == 0.0) Color(0xFF065F46) else PureBlack
              )

              HorizontalDivider(color = LightDivider)

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Total Amount", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                  text = CurrencyFormatter.format(cartSummary.grandTotal),
                  color = GoldDark,
                  fontWeight = FontWeight.ExtraBold,
                  style = MaterialTheme.typography.titleLarge
                )
              }
            }
          }
        }

        // 5. WhatsApp Order Alternative
        item {
          val whatsappDisplay = appSettings.whatsappNumber.ifBlank { "03413399629" }
          OutlinedButton(
            onClick = {
              val itemsText = cartItems.joinToString("\n") {
                "• ${it.product.name} (Qty: ${it.quantity}${if (it.selectedSize.isNotBlank()) ", Size: ${it.selectedSize}" else ""}) - ${CurrencyFormatter.format(it.itemTotal)}"
              }
              val msg = WhatsAppHelper.createCartOrderMessage(itemsText, cartSummary.grandTotal)
              WhatsAppHelper.openWhatsApp(context, msg, whatsappDisplay)
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("cart_whatsapp_order_button"),
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF16A34A)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF15803D))
          ) {
            Icon(imageVector = Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Order via WhatsApp ($whatsappDisplay)", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
fun CartItemRow(
  item: CartItem,
  onIncrease: () -> Unit,
  onDecrease: () -> Unit,
  onRemove: () -> Unit
) {
  val firstImg = item.product.images.firstOrNull() ?: ""
  val canIncrease = item.product.stock <= 0 || item.quantity < item.product.stock

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("cart_item_card_${item.id}"),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
    shape = RoundedCornerShape(12.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      // Product Image
      Box(
        modifier = Modifier
          .size(76.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(LightSurfaceVariant),
        contentAlignment = Alignment.Center
      ) {
        ProductImageView(
          imageSource = firstImg,
          contentDescription = item.product.name,
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop
        )
      }

      // Details
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = item.product.name,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = PureBlack,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )

        if (item.selectedSize.isNotBlank() || item.selectedColor.isNotBlank()) {
          Text(
            text = "Variant: ${item.selectedSize}${if (item.selectedColor.isNotBlank()) " / ${item.selectedColor}" else ""}",
            fontSize = 11.sp,
            color = TextSecondaryLight
          )
        }

        Text(
          text = CurrencyFormatter.format(item.product.currentPrice),
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold,
          color = GoldDark
        )

        // Quantity controls
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(LightSurfaceVariant)
            .border(1.dp, LightCardBorder, RoundedCornerShape(8.dp))
        ) {
          IconButton(
            onClick = onDecrease,
            modifier = Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .testTag("cart_decrease_qty_${item.id}")
          ) {
            Icon(
              imageVector = Icons.Default.Remove,
              contentDescription = "Decrease quantity of ${item.product.name}",
              tint = PureBlack,
              modifier = Modifier.size(16.dp)
            )
          }

          Text(
            text = "${item.quantity}",
            fontWeight = FontWeight.Bold,
            color = PureBlack,
            fontSize = 14.sp,
            modifier = Modifier
              .padding(horizontal = 8.dp)
              .testTag("cart_item_qty_${item.id}")
          )

          IconButton(
            onClick = onIncrease,
            enabled = canIncrease,
            modifier = Modifier
              .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
              .testTag("cart_increase_qty_${item.id}")
          ) {
            Icon(
              imageVector = Icons.Default.Add,
              contentDescription = "Increase quantity of ${item.product.name}",
              tint = if (canIncrease) GoldDark else TextMutedLight,
              modifier = Modifier.size(16.dp)
            )
          }
        }
      }

      // Remove button
      IconButton(
        onClick = onRemove,
        modifier = Modifier
          .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
          .testTag("cart_remove_item_${item.id}")
      ) {
        Icon(
          imageVector = Icons.Outlined.Delete,
          contentDescription = "Remove ${item.product.name}",
          tint = RedDiscount.copy(alpha = 0.85f)
        )
      }
    }
  }
}

@Composable
fun SummaryRow(label: String, value: String, valueColor: Color = PureBlack) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, color = TextSecondaryLight, fontSize = 13.sp)
    Text(value, color = valueColor, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
  }
}
