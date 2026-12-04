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
 * Displays the customer order status and manual Courier Details (Courier Name,
 * Tracking ID / Consignment Number, and direct clickable Courier Tracking Website link).
 */
@Composable
fun ProfessionalOrderTracker(
  order: CustomerOrder,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val normalizedTrackUrl = remember(order.trackingUrl) { CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl) }
  val hasValidTrackingUrl = remember(normalizedTrackUrl) { CourierTrackingUtils.isValidTrackingUrl(normalizedTrackUrl) }
  val hasCourierDetails = order.courier.isNotBlank() || order.trackingNumber.isNotBlank() || hasValidTrackingUrl

  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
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
          modifier = Modifier
            .weight(1f)
            .padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(LightGoldTint)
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
              color = PureBlack,
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = "${order.paymentMethod.ifBlank { "Cash on Delivery" }} • ${order.paymentStatus.ifBlank { "Pending" }}",
              color = TextMutedLight,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        OrderStatusPill(order.orderStatus)
      }

      HorizontalDivider(color = LightDivider)

      // 2. Courier Details Box (Courier Name, Tracking ID, Clickable Tracking Website Link)
      Surface(
        color = LightSurfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Text(
            "Courier Details",
            color = GoldDark,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )

          if (!hasCourierDetails) {
            Text(
              "Courier details will appear here once your order is dispatched by Arshad Collection.",
              color = TextSecondaryLight,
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
                Text("Courier Name", color = TextMutedLight, fontSize = 12.sp)
                Text(order.courier, color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
            }

            if (order.trackingNumber.isNotBlank()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Tracking ID / Consignment #", color = TextMutedLight, fontSize = 11.sp)
                  Text(order.trackingNumber, color = PureBlack, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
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
                  border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
                ) {
                  Icon(Icons.Default.ContentCopy, contentDescription = "Copy Tracking ID", tint = GoldDark, modifier = Modifier.size(13.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Copy", color = GoldDark, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }
            }

            if (hasValidTrackingUrl) {
              Surface(
                onClick = { CourierTrackingUtils.openTrackingWebsite(context, normalizedTrackUrl) },
                color = LightGoldTint,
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
                      color = PureBlack,
                      fontWeight = FontWeight.Bold,
                      fontSize = 12.sp
                    )
                    Text(
                      text = normalizedTrackUrl,
                      color = GoldDark,
                      fontSize = 11.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                  Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = "Open Courier Tracking Website",
                    tint = GoldDark,
                    modifier = Modifier.size(18.dp)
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

@Composable
fun OrderStatusPill(status: OrderStatus) {
  val (color, bgColor) = when (status) {
    OrderStatus.DELIVERED -> Color(0xFF065F46) to Color(0xFFECFDF5)
    OrderStatus.FAILED_DELIVERY, OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount to Color(0xFFFEF2F2)
    OrderStatus.IN_TRANSIT -> Color(0xFF6B21A8) to Color(0xFFF3E8FF)
    OrderStatus.SHIPPED, OrderStatus.OUT_FOR_DELIVERY -> Color(0xFF0369A1) to Color(0xFFE0F2FE)
    else -> GoldDark to LightGoldTint
  }

  Surface(
    color = bgColor,
    shape = RoundedCornerShape(6.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.5f))
  ) {
    Text(
      text = status.displayName.uppercase(),
      color = color,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    )
  }
}
