package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.ui.theme.*
import com.example.util.CourierTrackingUtils
import com.example.util.CurrencyFormatter
import com.example.util.PdfInvoiceGenerator
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AdminMiniStatCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(title, color = TextSecondaryDark, fontSize = 9.sp)
      Text(value, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
  }
}

/**
 * Checks if an order is a fake, demo, or test order based on customer name, phone, or email.
 * Genuine customer orders are strictly preserved.
 */
fun isTestOrder(order: CustomerOrder): Boolean {
  val lowerName = order.customerName.lowercase(Locale.ROOT).trim()
  val lowerEmail = order.email.lowercase(Locale.ROOT).trim()
  val lowerNum = order.orderNumber.lowercase(Locale.ROOT).trim()
  val lowerAddr = order.shippingAddress.lowercase(Locale.ROOT).trim()

  return lowerName.contains("test") ||
    lowerName.contains("demo") ||
    lowerName.contains("sample") ||
    lowerName.contains("dummy") ||
    lowerName.contains("fake") ||
    lowerEmail.startsWith("test@") ||
    lowerEmail.startsWith("dummy@") ||
    lowerEmail.contains("fake") ||
    lowerNum.contains("demo") ||
    lowerNum.contains("test") ||
    order.phone == "03001234567" ||
    order.phone == "03000000000" ||
    lowerAddr.contains("test address")
}

/**
 * Dialog allowing full editing of an order: customer details, products, quantities, prices, COD, status & activity history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminEditOrderDialog(
  order: CustomerOrder,
  onDismiss: () -> Unit,
  onSave: (updatedOrder: CustomerOrder, changeLogNote: String) -> Unit
) {
  var customerName by remember { mutableStateOf(order.customerName) }
  var phone by remember { mutableStateOf(order.phone) }
  var email by remember { mutableStateOf(order.email) }
  var address by remember { mutableStateOf(order.shippingAddress) }
  var city by remember { mutableStateOf(order.city) }
  var area by remember { mutableStateOf(order.area) }
  var deliveryInstructions by remember { mutableStateOf(order.deliveryInstructions) }
  var orderStatus by remember { mutableStateOf(order.orderStatus) }
  var paymentMethod by remember { mutableStateOf(order.paymentMethod.ifBlank { "Cash on Delivery" }) }
  var paymentStatus by remember { mutableStateOf(order.paymentStatus.ifBlank { "Pending" }) }
  var deliveryFeeText by remember { mutableStateOf(order.deliveryFee.toInt().toString()) }
  var discountText by remember { mutableStateOf(order.discount.toInt().toString()) }
  var adminLogNote by remember { mutableStateOf("") }

  // Editable list of items
  val editableItems = remember { mutableStateListOf<OrderItem>().apply { addAll(order.items) } }

  // Recalculate financial breakdown
  val subtotal by remember {
    derivedStateOf { editableItems.sumOf { it.unitPrice * it.quantity } }
  }
  val effectiveDeliveryFee by remember {
    derivedStateOf { deliveryFeeText.toDoubleOrNull() ?: 0.0 }
  }
  val effectiveDiscount by remember {
    derivedStateOf { discountText.toDoubleOrNull() ?: 0.0 }
  }
  val grandTotal by remember {
    derivedStateOf { maxOf(0.0, subtotal + effectiveDeliveryFee - effectiveDiscount) }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BlackSurface,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Edit Order #${order.orderNumber}", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
          Text("Modify customer, products, COD & status with activity history", color = TextSecondaryDark, fontSize = 10.sp)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMutedDark)
        }
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // Section 1: Order Lifecycle Status (All 11 States)
        item {
          Text("Order Status (11 Lifecycle States)", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          LazyRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(OrderStatus.values()) { st ->
              val isSelected = orderStatus == st
              FilterChip(
                selected = isSelected,
                onClick = { orderStatus = st },
                label = { Text(st.displayName, fontSize = 10.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = GoldPrimary,
                  selectedLabelColor = BlackMain,
                  containerColor = BlackCard,
                  labelColor = Color.White
                )
              )
            }
          }
        }

        // Section 2: Customer Contact & Shipping Details
        item {
          Text("Customer & Delivery Details", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = customerName,
              onValueChange = { customerName = it },
              label = { Text("Customer Name *") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number *") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.weight(1f)
              )
              OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City *") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
            }

            OutlinedTextField(
              value = address,
              onValueChange = { address = it },
              label = { Text("Full Shipping Address *") },
              modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = area,
                onValueChange = { area = it },
                label = { Text("Area / District") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
              OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email (Optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.weight(1f)
              )
            }

            OutlinedTextField(
              value = deliveryInstructions,
              onValueChange = { deliveryInstructions = it },
              label = { Text("Delivery Instructions") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
        }

        // Section 3: Ordered Products, Quantities & Prices
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Ordered Products (${editableItems.size})", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Subtotal: ${CurrencyFormatter.format(subtotal)}", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }

        items(editableItems.size) { idx ->
          val item = editableItems[idx]
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  item.productName,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                  fontSize = 12.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f)
                )
                IconButton(
                  onClick = {
                    if (editableItems.size > 1) {
                      editableItems.removeAt(idx)
                    }
                  },
                  modifier = Modifier.size(24.dp)
                ) {
                  Icon(Icons.Default.Delete, contentDescription = "Remove Item", tint = RedDiscount, modifier = Modifier.size(16.dp))
                }
              }

              val variantInfo = listOf(item.size, item.color).filter { it.isNotBlank() }.joinToString(" • ")
              if (variantInfo.isNotBlank()) {
                Text(variantInfo, color = TextSecondaryDark, fontSize = 10.sp)
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                // Quantity adjuster
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Text("Qty:", color = TextSecondaryDark, fontSize = 11.sp)
                  Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BlackSurfaceVariant,
                    modifier = Modifier.clickable {
                      if (item.quantity > 1) {
                        editableItems[idx] = item.copy(quantity = item.quantity - 1)
                      }
                    }
                  ) {
                    Text("-", color = GoldPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), fontWeight = FontWeight.Bold)
                  }
                  Text("${item.quantity}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                  Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = BlackSurfaceVariant,
                    modifier = Modifier.clickable {
                      editableItems[idx] = item.copy(quantity = item.quantity + 1)
                    }
                  ) {
                    Text("+", color = GoldPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), fontWeight = FontWeight.Bold)
                  }
                }

                // Price
                Column(horizontalAlignment = Alignment.End) {
                  Text("Rs. ${item.unitPrice.toInt()} each", color = TextMutedDark, fontSize = 10.sp)
                  Text(CurrencyFormatter.format(item.totalPrice), color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
              }
            }
          }
        }

        // Section 4: Payment & Financial Adjustments
        item {
          Text("Payment Method & Status", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          LazyRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(listOf("Cash on Delivery", "Direct Bank Transfer", "JazzCash", "EasyPaisa")) { method ->
              val isSel = paymentMethod.equals(method, ignoreCase = true)
              FilterChip(
                selected = isSel,
                onClick = { paymentMethod = method },
                label = { Text(method, fontSize = 10.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = GoldPrimary,
                  selectedLabelColor = BlackMain,
                  containerColor = BlackCard,
                  labelColor = Color.White
                )
              )
            }
          }
          LazyRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            items(listOf("Pending", "Pending Verification", "Paid", "Refunded")) { pStatus ->
              val isSel = paymentStatus.equals(pStatus, ignoreCase = true)
              FilterChip(
                selected = isSel,
                onClick = { paymentStatus = pStatus },
                label = { Text(pStatus, fontSize = 10.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = GreenStock,
                  selectedLabelColor = Color.White,
                  containerColor = BlackCard,
                  labelColor = Color.White
                )
              )
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = deliveryFeeText,
              onValueChange = { deliveryFeeText = it },
              label = { Text("Delivery Fee (Rs.)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = discountText,
              onValueChange = { discountText = it },
              label = { Text("Discount (Rs.)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.weight(1f)
            )
          }
        }

        // Section 5: Activity Log Reason
        item {
          Text("Admin Activity Log", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          OutlinedTextField(
            value = adminLogNote,
            onValueChange = { adminLogNote = it },
            label = { Text("Activity Note / Reason for Edit *") },
            placeholder = { Text("e.g. Updated customer phone per call & added Rs. 200 delivery") },
            singleLine = false,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
          )

          // Grand Total preview
          Surface(
            color = BlackSurfaceVariant,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
          ) {
            Row(
              modifier = Modifier.padding(12.dp).fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text("Updated Total Payable ($paymentMethod):", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              Text(CurrencyFormatter.format(grandTotal), color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (customerName.isNotBlank() && phone.isNotBlank() && address.isNotBlank() && editableItems.isNotEmpty()) {
            val updated = order.copy(
              customerName = customerName.trim(),
              phone = phone.trim(),
              email = email.trim(),
              shippingAddress = address.trim(),
              city = city.trim(),
              area = area.trim(),
              deliveryInstructions = deliveryInstructions.trim(),
              orderStatus = orderStatus,
              paymentMethod = paymentMethod,
              paymentStatus = paymentStatus,
              items = editableItems.toList(),
              subtotal = subtotal,
              deliveryFee = effectiveDeliveryFee,
              discount = effectiveDiscount,
              total = grandTotal
            )
            onSave(updated, adminLogNote.trim())
          }
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
      ) {
        Text("Save & Sync to Supabase", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Text("Cancel", color = TextSecondaryDark)
      }
    }
  )
}

/**
 * Official printable and shareable Tax Invoice Dialog with Order ID, Courier Name,
 * Tracking ID, and a direct clickable courier tracking website link.
 */
@Composable
fun AdminInvoiceDialog(
  order: CustomerOrder,
  onDismiss: () -> Unit
) {
  OrderInvoiceDialog(order = order, onDismiss = onDismiss)
}

@Composable
fun OrderInvoiceDialog(
  order: CustomerOrder,
  onDismiss: () -> Unit
) {
  val context = LocalContext.current
  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
  val formattedDate = remember(order.createdAt) { dateFormatter.format(Date(order.createdAt)) }
  val normalizedTrackUrl = remember(order.trackingUrl) { CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl) }
  val hasValidTrackingUrl = remember(normalizedTrackUrl) { CourierTrackingUtils.isValidTrackingUrl(normalizedTrackUrl) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BlackSurface,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ArshadBrandLogo(size = 32)
          Column {
            Text("Tax Invoice", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Order ID: ${order.orderNumber}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text("INV-${order.orderNumber}", color = TextSecondaryDark, fontSize = 10.sp)
          }
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMutedDark)
        }
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // 1. Official Header & Order ID Banner
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("ARSHAD COLLECTION", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Surface(
                  color = when (order.orderStatus) {
                    OrderStatus.DELIVERED -> GreenStock.copy(alpha = 0.2f)
                    OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount.copy(alpha = 0.2f)
                    else -> GoldPrimary.copy(alpha = 0.2f)
                  },
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    order.orderStatus.displayName,
                    color = when (order.orderStatus) {
                      OrderStatus.DELIVERED -> GreenStock
                      OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
                      else -> GoldPrimary
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
              Surface(
                color = GoldPrimary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text("Order ID: ${order.orderNumber}", color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                  Text("Invoice: INV-${order.orderNumber}", color = Color.White, fontSize = 10.sp)
                }
              }
              Text("Style • Quality • Trust", color = TextSecondaryDark, fontSize = 10.sp)
              Text("Official Store: https://arshadcollection.store", color = GoldLight, fontSize = 10.sp)
              Text("WhatsApp: +92 341 3399629 • Email: info@arshadcollection.store", color = TextMutedDark, fontSize = 10.sp)
              Text("Date: $formattedDate", color = TextMutedDark, fontSize = 10.sp)
            }
          }
        }

        // 2. Bill To & Courier Details
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(
              modifier = Modifier.weight(1f),
              colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("BILL TO & DELIVER TO", color = GoldLight, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(order.customerName, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(order.phone, color = TextSecondaryDark, fontSize = 10.sp)
                Text("${order.shippingAddress}, ${order.city}", color = TextSecondaryDark, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }

            Card(
              modifier = Modifier.weight(1f),
              colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("COURIER DETAILS", color = GoldLight, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text("Method: ${order.paymentMethod}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Text(
                  "Courier: ${order.courier.trim().ifBlank { "Pending" }}",
                  color = TextSecondaryDark,
                  fontSize = 10.sp
                )
                Text(
                  "Tracking ID: ${order.trackingNumber.trim().ifBlank { "Pending" }}",
                  color = GoldPrimary,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }
          }
        }

        // 2b. Direct Clickable Courier Tracking Website Link (if provided)
        if (hasValidTrackingUrl || order.courier.isNotBlank() || order.trackingNumber.isNotBlank()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              colors = CardDefaults.cardColors(containerColor = BlackCard),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f))
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text("PARCEL TRACKING INFORMATION", color = GoldLight, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                  if (order.trackingNumber.isNotBlank()) {
                    Text(
                      "Copy ID",
                      color = GoldPrimary,
                      fontSize = 10.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Tracking ID", order.trackingNumber))
                        Toast.makeText(context, "Tracking ID copied!", Toast.LENGTH_SHORT).show()
                      }
                    )
                  }
                }
                if (order.courier.isNotBlank()) {
                  Text("Courier: ${order.courier}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (order.trackingNumber.isNotBlank()) {
                  Text("Tracking ID / Consignment #: ${order.trackingNumber}", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (hasValidTrackingUrl) {
                  Surface(
                    onClick = { CourierTrackingUtils.openTrackingWebsite(context, normalizedTrackUrl) },
                    color = GoldPrimary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                    modifier = Modifier.fillMaxWidth()
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          "Track Parcel on ${order.courier.ifBlank { "Courier Website" }}",
                          color = GoldPrimary,
                          fontWeight = FontWeight.Bold,
                          fontSize = 11.sp
                        )
                        Text(
                          normalizedTrackUrl,
                          color = GoldLight,
                          fontSize = 10.sp,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                      }
                      Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = "Open Courier Tracking Website",
                        tint = GoldPrimary,
                        modifier = Modifier.size(16.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // 3. Itemized Products Table
        item {
          Text("INVOICE ITEMS", color = GoldLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        items(order.items) { item ->
          Surface(
            color = BlackCard,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(item.productName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                val variant = listOf(item.size, item.color).filter { it.isNotBlank() }.joinToString(" • ")
                if (variant.isNotBlank()) {
                  Text(variant, color = TextSecondaryDark, fontSize = 9.sp)
                }
                Text("Qty: ${item.quantity} × ${CurrencyFormatter.format(item.unitPrice)}", color = TextMutedDark, fontSize = 9.sp)
              }
              Text(CurrencyFormatter.format(item.totalPrice), color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
          }
        }

        // 4. Financial Summary Breakdown
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant)
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Subtotal", color = TextSecondaryDark, fontSize = 11.sp)
                Text(CurrencyFormatter.format(order.subtotal), color = Color.White, fontSize = 11.sp)
              }
              if (order.discount > 0) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text("Discount Applied", color = GreenStock, fontSize = 11.sp)
                  Text("- ${CurrencyFormatter.format(order.discount)}", color = GreenStock, fontSize = 11.sp)
                }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Delivery Charges", color = TextSecondaryDark, fontSize = 11.sp)
                Text(if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee), color = Color.White, fontSize = 11.sp)
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Payment Status", color = TextSecondaryDark, fontSize = 11.sp)
                Text(order.paymentStatus.ifBlank { "Pending" }, color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
              }
              HorizontalDivider(color = BlackDivider, modifier = Modifier.padding(vertical = 4.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total Payable (${order.paymentMethod.ifBlank { "COD" }}):", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(CurrencyFormatter.format(order.total), color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
              }
            }
          }
        }

        // 5. Activity Logs & Notes (if any)
        if (order.notes.isNotBlank()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              colors = CardDefaults.cardColors(containerColor = BlackCard)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("NOTES", color = GoldLight, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(order.notes, color = TextSecondaryDark, fontSize = 10.sp)
              }
            }
          }
        }

        // 6. Action Buttons: WhatsApp Share, Print / PDF, Share PDF
        item {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
              onClick = {
                PdfInvoiceGenerator.shareInvoiceWhatsApp(context, order)
              },
              colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366), contentColor = Color.White),
              modifier = Modifier.fillMaxWidth().height(42.dp),
              shape = RoundedCornerShape(8.dp)
            ) {
              Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Share Invoice on WhatsApp", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(
                onClick = {
                  PdfInvoiceGenerator.printPdf(context, order)
                },
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp)
              ) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Print / PDF", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              OutlinedButton(
                onClick = {
                  PdfInvoiceGenerator.generateAndShareInvoice(context, order)
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldLight),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp)
              ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Share PDF", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Done", color = GoldPrimary, fontWeight = FontWeight.Bold)
      }
    }
  )
}

/**
 * Dedicated Admin Invoices Management View (Tab 11).
 * Displays all invoices with real-time statistics, search, print, view, and WhatsApp sharing.
 */
@Composable
fun AdminInvoicesView(
  orders: List<CustomerOrder>
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedOrderForInvoice by remember { mutableStateOf<CustomerOrder?>(null) }

  val filteredOrders = remember(orders, searchQuery) {
    val q = searchQuery.trim()
    if (q.isBlank()) {
      orders
    } else {
      orders.filter {
        it.orderNumber.contains(q, ignoreCase = true) ||
        it.customerName.contains(q, ignoreCase = true) ||
        it.phone.contains(q, ignoreCase = true) ||
        it.city.contains(q, ignoreCase = true) ||
        "INV-${it.orderNumber}".contains(q, ignoreCase = true)
      }
    }
  }

  val totalInvoicedAmount = remember(orders) { orders.sumOf { it.total } }
  val deliveredInvoices = remember(orders) { orders.count { it.orderStatus == OrderStatus.DELIVERED } }
  val pendingCollection = remember(orders) { orders.count { it.orderStatus != OrderStatus.DELIVERED && it.orderStatus != OrderStatus.CANCELLED } }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // 1. Header Banner
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Tax Invoices & Financial Statements (${orders.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Auto-generated PDF invoices, 1-tap WhatsApp billing & payment records", color = TextSecondaryDark, fontSize = 11.sp)
        }
      }
    }

    // 2. Financial KPI Summary Cards
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        AdminMiniStatCard("Total Invoiced", CurrencyFormatter.format(totalInvoicedAmount), GoldPrimary, Modifier.weight(1.3f))
        AdminMiniStatCard("Delivered", "$deliveredInvoices", GreenStock, Modifier.weight(0.9f))
        AdminMiniStatCard("Pending Payment", "$pendingCollection", OrangeWarning, Modifier.weight(0.9f))
      }
    }

    // 3. Search Bar
    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search by Invoice #, Order #, Customer, Phone, or City...", fontSize = 12.sp) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMutedDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp)
      )
    }

    // 4. Invoices List
    if (filteredOrders.isEmpty()) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("No invoices match your search criteria.", color = TextMutedDark, fontSize = 13.sp)
        }
      }
    } else {
      items(filteredOrders, key = { it.id }) { order ->
        val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
        val dateText = remember(order.createdAt) { dateFormatter.format(Date(order.createdAt)) }

        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Header Row: Invoice #, Date, Total COD
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text("INV-${order.orderNumber}", fontWeight = FontWeight.Bold, color = GoldPrimary, fontSize = 14.sp)
                  Surface(
                    color = when (order.orderStatus) {
                      OrderStatus.DELIVERED -> GreenStock.copy(alpha = 0.2f)
                      OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount.copy(alpha = 0.2f)
                      else -> GoldPrimary.copy(alpha = 0.2f)
                    },
                    shape = RoundedCornerShape(4.dp)
                  ) {
                    Text(
                      order.orderStatus.displayName,
                      color = when (order.orderStatus) {
                        OrderStatus.DELIVERED -> GreenStock
                        OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
                        else -> GoldPrimary
                      },
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                  }
                }
                Text("Order ID: ${order.orderNumber} • $dateText", color = TextMutedDark, fontSize = 10.sp)
              }

              Column(horizontalAlignment = Alignment.End) {
                Text(order.paymentMethod.ifBlank { "Cash on Delivery" }, color = TextSecondaryDark, fontSize = 10.sp)
                Text(CurrencyFormatter.format(order.total), fontWeight = FontWeight.ExtraBold, color = GoldPrimary, fontSize = 14.sp)
              }
            }

            // Customer & Courier summary
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Customer: ${order.customerName} (${order.phone})", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
              Text(order.city, color = TextSecondaryDark, fontSize = 11.sp)
            }

            if (order.courier.isNotBlank() || order.trackingNumber.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  "Courier: ${order.courier.ifBlank { "Assigned" }} • ID: ${order.trackingNumber.ifBlank { "Pending" }}",
                  color = GoldLight,
                  fontSize = 10.sp,
                  fontWeight = FontWeight.SemiBold
                )
                val normUrl = CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl)
                if (CourierTrackingUtils.isValidTrackingUrl(normUrl)) {
                  Text(
                    "Track Link ↗",
                    color = GoldPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { CourierTrackingUtils.openTrackingWebsite(context, normUrl) }
                  )
                }
              }
            }

            // Products summary
            Text(
              "${order.items.size} item(s): " + order.items.joinToString(", ") { "${it.productName} (x${it.quantity})" },
              color = TextMutedDark,
              fontSize = 10.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = BlackDivider, modifier = Modifier.padding(vertical = 2.dp))

            // Action Buttons
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              // View Invoice Details
              Button(
                onClick = { selectedOrderForInvoice = order },
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                modifier = Modifier.weight(1f).height(36.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
              ) {
                Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("View", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              // Print / PDF
              OutlinedButton(
                onClick = { PdfInvoiceGenerator.printPdf(context, order) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldLight),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier.weight(1f).height(36.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
              ) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Print", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              // 1-Tap WhatsApp Share
              Button(
                onClick = { PdfInvoiceGenerator.shareInvoiceWhatsApp(context, order) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366), contentColor = Color.White),
                modifier = Modifier.weight(1.3f).height(36.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
              ) {
                Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("WhatsApp", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              // Share PDF File
              OutlinedButton(
                onClick = { PdfInvoiceGenerator.generateAndShareInvoice(context, order) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondaryDark),
                border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
                modifier = Modifier.size(36.dp),
                shape = RoundedCornerShape(6.dp),
                contentPadding = PaddingValues(0.dp)
              ) {
                Icon(Icons.Default.Share, contentDescription = "Share", tint = GoldLight, modifier = Modifier.size(14.dp))
              }
            }
          }
        }
      }
    }
  }

  // Invoice Details Dialog
  selectedOrderForInvoice?.let { ord ->
    AdminInvoiceDialog(
      order = ord,
      onDismiss = { selectedOrderForInvoice = null }
    )
  }
}
