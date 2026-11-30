package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import com.example.ui.theme.*
import com.example.util.CourierTrackingUtils

/**
 * Displays the customer order status, manual Courier Details (Courier Name,
 * Tracking ID / Consignment Number, and direct clickable Courier Tracking Website link),
 * and quick actions (View Invoice, PDF Invoice, Order Again).
 */
@Composable
fun ProfessionalOrderTracker(
  order: CustomerOrder,
  onOrderAgainClick: () -> Unit,
  onDownloadInvoiceClick: () -> Unit,
  onViewInvoiceClick: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val normalizedTrackUrl = remember(order.trackingUrl) { CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl) }
  val hasValidTrackingUrl = remember(normalizedTrackUrl) { CourierTrackingUtils.isValidTrackingUrl(normalizedTrackUrl) }
  val hasCourierDetails = order.courier.isNotBlank() || order.trackingNumber.isNotBlank() || hasValidTrackingUrl

  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
    shape = RoundedCornerShape(16.dp)
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      // 1. Order Status & Order ID Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(GoldPrimary.copy(alpha = 0.14f))
              .border(1.dp, GoldPrimary.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Default.LocalShipping,
              contentDescription = "Courier Details",
              tint = GoldPrimary,
              modifier = Modifier.size(22.dp)
            )
          }

          Column {
            Text(
              text = "Order #${order.orderNumber}",
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp
            )
            Text(
              text = "${order.paymentMethod.ifBlank { "Cash on Delivery" }} • ${order.paymentStatus.ifBlank { "Pending" }}",
              color = TextMutedDark,
              fontSize = 11.sp
            )
          }
        }

        OrderStatusPill(order.orderStatus)
      }

      HorizontalDivider(color = BlackDivider)

      // 2. Courier Details Box (Courier Name, Tracking ID, Clickable Tracking Website Link)
      Surface(
        color = BlackSurfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            "Courier Details",
            color = GoldPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )

          if (!hasCourierDetails) {
            Text(
              "Courier details will appear here once your order is dispatched by Arshad Collection.",
              color = TextSecondaryDark,
              fontSize = 12.sp,
              lineHeight = 17.sp
            )
          } else {
            if (order.courier.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Courier Name", color = TextMutedDark, fontSize = 12.sp)
                Text(order.courier, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
            }

            if (order.trackingNumber.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Tracking ID / Consignment #", color = TextMutedDark, fontSize = 11.sp)
                  Text(order.trackingNumber, color = GoldLight, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }

                OutlinedButton(
                  onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = ClipData.newPlainText("Tracking ID", order.trackingNumber)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(context, "Tracking ID copied!", Toast.LENGTH_SHORT).show()
                  },
                  shape = RoundedCornerShape(8.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  modifier = Modifier.height(34.dp),
                  border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
                ) {
                  Icon(Icons.Default.ContentCopy, contentDescription = "Copy Tracking ID", tint = GoldPrimary, modifier = Modifier.size(13.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Copy", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }
            }

            if (hasValidTrackingUrl) {
              Surface(
                onClick = { CourierTrackingUtils.openTrackingWebsite(context, normalizedTrackUrl) },
                color = GoldPrimary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Track Parcel on ${order.courier.ifBlank { "Courier Website" }}",
                      color = GoldPrimary,
                      fontWeight = FontWeight.Bold,
                      fontSize = 12.sp
                    )
                    Text(
                      text = normalizedTrackUrl,
                      color = GoldLight,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                  Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = "Open Courier Tracking Website",
                    tint = GoldPrimary,
                    modifier = Modifier.size(18.dp)
                  )
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = BlackDivider)

      // 3. Action Buttons: View Invoice, PDF Invoice & Order Again
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = onViewInvoiceClick,
            colors = ButtonDefaults.buttonColors(
              containerColor = GoldPrimary,
              contentColor = BlackMain
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(44.dp),
            contentPadding = PaddingValues(horizontal = 8.dp)
          ) {
            Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("View Invoice", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }

          OutlinedButton(
            onClick = onDownloadInvoiceClick,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(44.dp),
            contentPadding = PaddingValues(horizontal = 8.dp)
          ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("PDF Invoice", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }
        }

        OutlinedButton(
          onClick = onOrderAgainClick,
          colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().height(42.dp)
        ) {
          Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldLight)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Order Again", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
      }
    }
  }
}

@Composable
fun OrderStatusPill(status: OrderStatus) {
  val (color, bgColor) = when (status) {
    OrderStatus.DELIVERED -> GreenStock to GreenStock.copy(alpha = 0.2f)
    OrderStatus.FAILED_DELIVERY, OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount to RedDiscount.copy(alpha = 0.2f)
    OrderStatus.IN_TRANSIT -> Color(0xFFA855F7) to Color(0xFF581C87).copy(alpha = 0.3f)
    OrderStatus.SHIPPED, OrderStatus.OUT_FOR_DELIVERY -> Color(0xFF38BDF8) to Color(0xFF0369A1).copy(alpha = 0.3f)
    else -> GoldPrimary to GoldPrimary.copy(alpha = 0.2f)
  }

  Surface(
    color = bgColor,
    shape = RoundedCornerShape(6.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, color)
  ) {
    Text(
      text = status.displayName.uppercase(),
      color = color,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    )
  }
}
