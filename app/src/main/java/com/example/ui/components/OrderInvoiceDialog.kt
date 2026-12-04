package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import com.example.ui.theme.*
import com.example.util.CourierTrackingUtils
import com.example.util.CurrencyFormatter
import com.example.util.PdfInvoiceGenerator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    containerColor = PureWhite,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ArshadBrandLogo(size = 32)
          Column {
            Text("Tax Invoice", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("Order ID: ${order.orderNumber}", color = PureBlack, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text("INV-${order.orderNumber}", color = TextSecondaryLight, fontSize = 10.sp)
          }
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMutedLight)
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
            colors = CardDefaults.cardColors(containerColor = PureWhite),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("ARSHAD COLLECTION", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Surface(
                  color = when (order.orderStatus) {
                    OrderStatus.DELIVERED -> Color(0xFFECFDF5)
                    OrderStatus.CANCELLED, OrderStatus.RETURNED -> Color(0xFFFEF2F2)
                    else -> LightGoldTint
                  },
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    order.orderStatus.displayName,
                    color = when (order.orderStatus) {
                      OrderStatus.DELIVERED -> Color(0xFF065F46)
                      OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
                      else -> GoldDark
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
              Surface(
                color = LightGoldTint,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text("Order ID: ${order.orderNumber}", color = GoldDark, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                  Text("Invoice: INV-${order.orderNumber}", color = PureBlack, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
              }
              Text("Style • Quality • Trust", color = TextSecondaryLight, fontSize = 10.sp)
              Text("Official Store: https://arshadcollection.store", color = GoldDark, fontSize = 10.sp, fontWeight = FontWeight.Medium)
              Text("WhatsApp: +92 341 3399629 • Email: info@arshadcollection.store", color = TextMutedLight, fontSize = 10.sp)
              Text("Date: $formattedDate", color = TextMutedLight, fontSize = 10.sp)
            }
          }
        }

        // 2. Bill To & Courier Details
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(
              modifier = Modifier.weight(1f),
              colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
              border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("BILL TO & DELIVER TO", color = GoldDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(order.customerName, color = PureBlack, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(order.phone, color = TextSecondaryLight, fontSize = 10.sp)
                Text("${order.shippingAddress}, ${order.city}", color = TextSecondaryLight, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }

            Card(
              modifier = Modifier.weight(1f),
              colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
              border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("COURIER DETAILS", color = GoldDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text("Method: ${order.paymentMethod}", color = PureBlack, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Text(
                  "Courier: ${order.courier.trim().ifBlank { "Pending" }}",
                  color = TextSecondaryLight,
                  fontSize = 10.sp
                )
                Text(
                  "Tracking ID: ${order.trackingNumber.trim().ifBlank { "Pending" }}",
                  color = GoldDark,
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
              colors = CardDefaults.cardColors(containerColor = PureWhite),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f))
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text("PARCEL TRACKING INFORMATION", color = GoldDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                  if (order.trackingNumber.isNotBlank()) {
                    Text(
                      "Copy ID",
                      color = GoldDark,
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
                  Text("Courier: ${order.courier}", color = PureBlack, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (order.trackingNumber.isNotBlank()) {
                  Text("Tracking ID / Consignment #: ${order.trackingNumber}", color = GoldDark, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (hasValidTrackingUrl) {
                  Surface(
                    onClick = { CourierTrackingUtils.openTrackingWebsite(context, normalizedTrackUrl) },
                    color = LightGoldTint,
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
                          color = PureBlack,
                          fontWeight = FontWeight.Bold,
                          fontSize = 11.sp
                        )
                        Text(
                          normalizedTrackUrl,
                          color = GoldDark,
                          fontSize = 10.sp,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                      }
                      Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = "Open Courier Tracking Website",
                        tint = GoldDark,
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
          Text("INVOICE ITEMS", color = GoldDark, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }

        items(order.items) { item ->
          Surface(
            color = LightSurfaceVariant,
            shape = RoundedCornerShape(6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(item.productName, color = PureBlack, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                val variant = listOf(item.size, item.color).filter { it.isNotBlank() }.joinToString(" • ")
                if (variant.isNotBlank()) {
                  Text(variant, color = TextSecondaryLight, fontSize = 9.sp)
                }
                Text("Qty: ${item.quantity} × ${CurrencyFormatter.format(item.unitPrice)}", color = TextMutedLight, fontSize = 9.sp)
              }
              Text(CurrencyFormatter.format(item.totalPrice), color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
          }
        }

        // 4. Financial Summary Breakdown
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Subtotal", color = TextSecondaryLight, fontSize = 11.sp)
                Text(CurrencyFormatter.format(order.subtotal), color = PureBlack, fontSize = 11.sp)
              }
              if (order.discount > 0) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text("Discount Applied", color = Color(0xFF065F46), fontSize = 11.sp)
                  Text("- ${CurrencyFormatter.format(order.discount)}", color = Color(0xFF065F46), fontSize = 11.sp)
                }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Delivery Charges", color = TextSecondaryLight, fontSize = 11.sp)
                Text(if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee), color = PureBlack, fontSize = 11.sp)
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Payment Status", color = TextSecondaryLight, fontSize = 11.sp)
                Text(order.paymentStatus.ifBlank { "Pending" }, color = GoldDark, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
              }
              HorizontalDivider(color = LightDivider, modifier = Modifier.padding(vertical = 4.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total Payable (${order.paymentMethod.ifBlank { "COD" }}):", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(CurrencyFormatter.format(order.total), color = GoldDark, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
              }
            }
          }
        }

        // 5. Activity Logs & Notes (if any)
        if (order.notes.isNotBlank()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
              border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
            ) {
              Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("NOTES", color = GoldDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(order.notes, color = TextSecondaryLight, fontSize = 10.sp)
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
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack),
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
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldDark),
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
        Text("Done", color = GoldDark, fontWeight = FontWeight.Bold)
      }
    }
  )
}
