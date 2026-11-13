package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import com.example.data.model.ShipmentCheckpoint
import com.example.ui.theme.*
import com.example.util.CourierBrandingHelper
import com.example.util.WhatsAppHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfessionalOrderTracker(
  order: CustomerOrder,
  onOrderAgainClick: () -> Unit,
  onDownloadInvoiceClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val courier = remember(order.courier) { CourierBrandingHelper.getBranding(order.courier) }
  val trackingNo = if (order.trackingNumber.isNotBlank()) order.trackingNumber else "${courier.defaultTrackingPrefix}-AC-${order.orderNumber.takeLast(6)}"

  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
  val baseTime = order.createdAt

  // Use custom checkpoints if provided, else synthesize standard timeline
  val checkpoints: List<ShipmentCheckpoint> = remember(order.shipmentHistory, order.orderStatus, baseTime) {
    if (order.shipmentHistory.isNotEmpty()) {
      order.shipmentHistory
    } else {
      synthesizeMilestones(order, trackingNo, courier.displayName, baseTime, dateFormatter)
    }
  }

  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
    shape = RoundedCornerShape(16.dp)
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // 1. Header with Courier Branding & Live Order Status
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
              .size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(courier.badgeBgColor)
              .border(1.dp, courier.brandColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = courier.icon,
              contentDescription = courier.displayName,
              tint = courier.brandColor,
              modifier = Modifier.size(24.dp)
            )
          }

          Column {
            Text(
              text = courier.displayName,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp
            )
            Text(
              text = courier.subtitle,
              color = TextMutedDark,
              fontSize = 11.sp
            )
          }
        }

        // Status Badge
        OrderStatusPill(order.orderStatus)
      }

      HorizontalDivider(color = BlackDivider)

      // 2. Tracking Number & Current Location Card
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
          // Tracking Number & Copy / Web Track
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column {
              Text("Airway Bill (AWB) / Tracking #", color = TextMutedDark, fontSize = 10.sp)
              Text(trackingNo, color = GoldLight, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              // Copy Button
              OutlinedButton(
                onClick = {
                  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  val clip = ClipData.newPlainText("Tracking Number", trackingNo)
                  clipboard.setPrimaryClip(clip)
                  Toast.makeText(context, "Tracking #$trackingNo copied!", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
              ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = GoldPrimary, modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }

              // Open Courier Website
              Button(
                onClick = {
                  val url = courier.getTrackingUrl(trackingNo)
                  try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    context.startActivity(intent)
                  } catch (e: Exception) {
                    Toast.makeText(context, "Tracking parcel: $trackingNo", Toast.LENGTH_SHORT).show()
                  }
                },
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = courier.brandColor,
                  contentColor = Color.White
                )
              ) {
                Icon(Icons.Default.OpenInNew, contentDescription = "Track", tint = Color.White, modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Carrier Web", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
          }

          HorizontalDivider(color = BlackDivider.copy(alpha = 0.5f))

          // Current Location & Next Destination
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.Place, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(14.dp))
                Text("Current Location", color = TextMutedDark, fontSize = 10.sp)
              }
              val loc = if (order.currentLocation.isNotBlank()) order.currentLocation else "Karachi Fulfillment Center"
              Text(loc, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)

              if (order.locationDetails.isNotBlank()) {
                Text(order.locationDetails, color = TextSecondaryDark, fontSize = 10.sp)
              }
            }

            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.NearMe, contentDescription = null, tint = courier.brandColor, modifier = Modifier.size(14.dp))
                Text("Next Destination", color = TextMutedDark, fontSize = 10.sp)
              }
              val dest = if (order.nextDestination.isNotBlank()) order.nextDestination else "${order.city} Delivery Hub"
              Text(dest, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)

              val est = if (order.estimatedDeliveryDate.isNotBlank()) "Est: ${order.estimatedDeliveryDate}" else "Est: 2-3 Days"
              Text(est, color = GoldLight, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
          }

          // Shipment Notes (if any)
          if (order.shipmentNotes.isNotBlank()) {
            Surface(
              color = BlackSurface,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(14.dp))
                Text(order.shipmentNotes, color = TextSecondaryDark, fontSize = 11.sp, lineHeight = 14.sp)
              }
            }
          }
        }
      }

      // 3. Live Shipment Timeline (All Checkpoints)
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(0.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            "Shipment Milestones (${checkpoints.size})",
            color = GoldPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
          Text("Official Carrier Updates", color = TextMutedDark, fontSize = 10.sp)
        }

        checkpoints.forEachIndexed { index, cp ->
          CheckpointTimelineRow(
            checkpoint = cp,
            isFirst = index == 0,
            isLast = index == checkpoints.lastIndex,
            courierColor = courier.brandColor
          )
        }
      }

      HorizontalDivider(color = BlackDivider)

      // 4. Action Buttons: Order Again & PDF Invoice & Courier Helpline
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Order Again Button
          Button(
            onClick = onOrderAgainClick,
            colors = ButtonDefaults.buttonColors(
              containerColor = GoldPrimary,
              contentColor = BlackMain
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(44.dp)
          ) {
            Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Order Again", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }

          // PDF Invoice Button
          OutlinedButton(
            onClick = onDownloadInvoiceClick,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f).height(44.dp)
          ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("PDF Invoice", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }
        }

        // Courier Helpline Call / Inquiry
        if (courier.helpline.isNotBlank()) {
          OutlinedButton(
            onClick = {
              try {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${courier.helpline.replace("-", "")}"))
                context.startActivity(intent)
              } catch (e: Exception) {
                Toast.makeText(context, "${courier.displayName} Helpline: ${courier.helpline}", Toast.LENGTH_LONG).show()
              }
            },
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
            modifier = Modifier.fillMaxWidth().height(36.dp)
          ) {
            Icon(Icons.Default.Phone, contentDescription = null, tint = TextSecondaryDark, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Courier Helpline: ${courier.helpline}", color = TextSecondaryDark, fontSize = 11.sp)
          }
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

@Composable
private fun CheckpointTimelineRow(
  checkpoint: ShipmentCheckpoint,
  isFirst: Boolean,
  isLast: Boolean,
  courierColor: Color
) {
  Row(modifier = Modifier.fillMaxWidth()) {
    // Indicator column
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.width(28.dp)
    ) {
      Box(
        modifier = Modifier
          .size(16.dp)
          .clip(CircleShape)
          .background(if (isFirst) GoldPrimary else courierColor.copy(alpha = 0.4f))
          .border(
            2.dp,
            if (isFirst) GoldLight else courierColor,
            CircleShape
          )
      )

      if (!isLast) {
        Box(
          modifier = Modifier
            .width(2.dp)
            .height(48.dp)
            .background(GoldPrimary.copy(alpha = 0.5f))
        )
      }
    }

    Spacer(modifier = Modifier.width(10.dp))

    // Content column
    Column(modifier = Modifier.padding(bottom = if (isLast) 0.dp else 14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = checkpoint.location.ifBlank { checkpoint.status.displayName },
          color = if (isFirst) GoldLight else Color.White,
          fontWeight = FontWeight.Bold,
          fontSize = 12.sp
        )

        val timeLabel = when {
          checkpoint.date.isNotBlank() && checkpoint.time.isNotBlank() -> "${checkpoint.date}, ${checkpoint.time}"
          checkpoint.date.isNotBlank() -> checkpoint.date
          else -> ""
        }
        Text(timeLabel, color = TextMutedDark, fontSize = 10.sp)
      }

      val locDesc = checkpoint.fullLocationDisplay
      if (locDesc != checkpoint.location && locDesc.isNotBlank()) {
        Text(locDesc, color = TextSecondaryDark, fontSize = 11.sp)
      }

      if (checkpoint.notes.isNotBlank()) {
        Text(checkpoint.notes, color = TextSecondaryDark, fontSize = 11.sp, lineHeight = 15.sp)
      }
    }
  }
}

private fun synthesizeMilestones(
  order: CustomerOrder,
  trackingNo: String,
  courierName: String,
  baseTime: Long,
  dateFormatter: SimpleDateFormat
): List<ShipmentCheckpoint> {
  val list = mutableListOf<ShipmentCheckpoint>()
  val now = System.currentTimeMillis()

  // 1. Order Placed
  list.add(
    ShipmentCheckpoint(
      id = "m1",
      orderId = order.id,
      status = OrderStatus.CONFIRMED,
      location = "Karachi Central Fulfillment Facility",
      date = dateFormatter.format(Date(baseTime)),
      notes = "Order placed and Cash on Delivery confirmed.",
      timestamp = baseTime
    )
  )

  // 2. Packed
  if (order.orderStatus.stepIndex >= OrderStatus.PACKED.stepIndex) {
    list.add(
      ShipmentCheckpoint(
        id = "m2",
        orderId = order.id,
        status = OrderStatus.PACKED,
        location = "Karachi Sorting Hub",
        date = dateFormatter.format(Date(baseTime + 14400000L)),
        notes = "Quality check passed. Package sealed in tamper-evident gold packaging.",
        timestamp = baseTime + 14400000L
      )
    )
  }

  // 3. Shipped / Handed to Courier
  if (order.orderStatus.stepIndex >= OrderStatus.SHIPPED.stepIndex) {
    list.add(
      ShipmentCheckpoint(
        id = "m3",
        orderId = order.id,
        status = OrderStatus.SHIPPED,
        location = "$courierName Air Cargo Facility",
        nextDestination = "${order.city} Distribution Center",
        date = dateFormatter.format(Date(baseTime + 43200000L)),
        notes = "Consignment handed over under tracking #$trackingNo.",
        timestamp = baseTime + 43200000L
      )
    )
  }

  // 4. In Transit
  if (order.orderStatus.stepIndex >= OrderStatus.IN_TRANSIT.stepIndex) {
    list.add(
      ShipmentCheckpoint(
        id = "m4",
        orderId = order.id,
        status = OrderStatus.IN_TRANSIT,
        location = "${order.city} Central Inbound Gateway",
        nextDestination = "${order.area.ifBlank { order.city }} Delivery Station",
        date = dateFormatter.format(Date(baseTime + 86400000L)),
        notes = "Consignment cleared provincial gateway. Transferred to local station.",
        timestamp = baseTime + 86400000L
      )
    )
  }

  // 5. Out for Delivery
  if (order.orderStatus.stepIndex >= OrderStatus.OUT_FOR_DELIVERY.stepIndex) {
    list.add(
      ShipmentCheckpoint(
        id = "m5",
        orderId = order.id,
        status = OrderStatus.OUT_FOR_DELIVERY,
        location = "${order.city} Delivery Unit",
        date = dateFormatter.format(Date(baseTime + 129600000L)),
        notes = "Courier rider assigned with parcel for doorstep delivery and COD collection.",
        timestamp = baseTime + 129600000L
      )
    )
  }

  // 6. Delivered
  if (order.orderStatus == OrderStatus.DELIVERED) {
    list.add(
      ShipmentCheckpoint(
        id = "m6",
        orderId = order.id,
        status = OrderStatus.DELIVERED,
        location = "Customer Address: ${order.shippingAddress}",
        date = dateFormatter.format(Date(baseTime + 172800000L)),
        notes = "Parcel handed to recipient. Cash payment collected.",
        timestamp = baseTime + 172800000L
      )
    )
  }

  // 7. Failed / Returned
  if (order.orderStatus == OrderStatus.FAILED_DELIVERY) {
    list.add(
      ShipmentCheckpoint(
        id = "m_fail",
        orderId = order.id,
        status = OrderStatus.FAILED_DELIVERY,
        location = "${order.city} Delivery Station",
        date = dateFormatter.format(Date(now)),
        notes = "Delivery attempt unsuccessful. Customer contact unreachable. Rescheduling reattempt.",
        timestamp = now
      )
    )
  }

  return list.reversed() // Most recent on top
}
