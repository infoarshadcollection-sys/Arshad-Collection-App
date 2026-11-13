package com.example.ui.screens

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import android.widget.Toast
import com.example.ui.components.ProfessionalOrderTracker
import com.example.ui.components.ArshadBrandLogo
import com.example.ui.components.EmptyStateView
import com.example.ui.components.OrderStatusTimeline
import com.example.ui.components.ReturnExchangePolicyDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CurrencyFormatter
import com.example.util.WhatsAppHelper
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun OrdersScreen(
  viewModel: ShopViewModel,
  onOrderClick: (CustomerOrder) -> Unit,
  onExploreProducts: () -> Unit
) {
  val orders by viewModel.customerOrders.collectAsState()
  var orderSearchQuery by remember { mutableStateOf("") }
  var selectedStatusFilter by remember { mutableStateOf<OrderStatus?>(null) }

  val filteredOrders = remember(orders, orderSearchQuery, selectedStatusFilter) {
    orders.filter { order ->
      val matchesQuery = orderSearchQuery.isBlank() ||
        order.orderNumber.contains(orderSearchQuery.trim(), ignoreCase = true) ||
        order.trackingNumber.contains(orderSearchQuery.trim(), ignoreCase = true) ||
        order.city.contains(orderSearchQuery.trim(), ignoreCase = true) ||
        order.items.any { it.productName.contains(orderSearchQuery.trim(), ignoreCase = true) }

      val matchesStatus = selectedStatusFilter == null || order.orderStatus == selectedStatusFilter

      matchesQuery && matchesStatus
    }
  }

  var trackOrderIdInput by remember { mutableStateOf("") }
  var trackPhoneInput by remember { mutableStateOf("") }
  var trackLookupError by remember { mutableStateOf<String?>(null) }
  var isSearchingTracking by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 90.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    // 1. Live Order ID & Phone Tracking Lookup Box (Requirement 4)
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp)
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.ShareLocation, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
              Text("Track Any Order Live", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Surface(
              color = GoldPrimary.copy(alpha = 0.15f),
              shape = RoundedCornerShape(4.dp)
            ) {
              Text("TCS • Leopards • PakPost", color = GoldPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            }
          }

          Text(
            "Track package timeline and checkpoints using your Order ID (e.g. AC-ORD-9021) and contact phone number.",
            color = TextSecondaryDark,
            fontSize = 11.sp
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = trackOrderIdInput,
              onValueChange = { trackOrderIdInput = it; trackLookupError = null },
              label = { Text("Order ID *", fontSize = 11.sp) },
              placeholder = { Text("e.g. AC-ORD-9021") },
              singleLine = true,
              modifier = Modifier.weight(1.1f)
            )
            OutlinedTextField(
              value = trackPhoneInput,
              onValueChange = { trackPhoneInput = it; trackLookupError = null },
              label = { Text("Phone Number *", fontSize = 11.sp) },
              placeholder = { Text("03001234567") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }

          if (trackLookupError != null) {
            Text(trackLookupError!!, color = RedDiscount, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          }

          Button(
            onClick = {
              if (trackOrderIdInput.isBlank() || trackPhoneInput.isBlank()) {
                trackLookupError = "Please enter both Order ID and Phone Number."
                return@Button
              }
              isSearchingTracking = true
              trackLookupError = null
              viewModel.trackOrderByIdAndPhone(trackOrderIdInput.trim(), trackPhoneInput.trim()) { found ->
                isSearchingTracking = false
                if (found != null) {
                  onOrderClick(found)
                } else {
                  trackLookupError = "No matching order found for ${trackOrderIdInput.trim()} and phone ${trackPhoneInput.trim()}."
                }
              }
            },
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            modifier = Modifier.fillMaxWidth().height(40.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            if (isSearchingTracking) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), color = BlackMain, strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Searching Shipment...", fontWeight = FontWeight.Bold, fontSize = 11.sp)
            } else {
              Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Track Live Shipment Status", fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
          }
        }
      }
    }

    if (orders.isEmpty()) {
      item {
        EmptyStateView(
          icon = Icons.Outlined.LocalShipping,
          title = "No Past Orders on this Device",
          subtitle = "Your placed orders with Cash on Delivery (COD) tracking will appear here.",
          actionText = "Shop Arshad Collection",
          onActionClick = onExploreProducts
        )
      }
    } else {
      // 2. Search & Tracking Lookup Bar
      item {
        OutlinedTextField(
          value = orderSearchQuery,
          onValueChange = { orderSearchQuery = it },
          placeholder = { Text("Search orders by ID, tracking #, item, or city", fontSize = 12.sp) },
          leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary)
          },
          trailingIcon = {
            if (orderSearchQuery.isNotBlank()) {
              IconButton(onClick = { orderSearchQuery = "" }) {
                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMutedDark)
              }
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(10.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GoldPrimary,
            unfocusedBorderColor = BlackCardBorder,
            focusedContainerColor = BlackCard,
            unfocusedContainerColor = BlackCard
          )
        )
      }

      // 2. Filter Status Chips Row
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(
            selected = selectedStatusFilter == null,
            onClick = { selectedStatusFilter = null },
            label = { Text("All (${orders.size})", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GoldPrimary,
              selectedLabelColor = BlackMain
            )
          )
          FilterChip(
            selected = selectedStatusFilter == OrderStatus.PENDING,
            onClick = { selectedStatusFilter = if (selectedStatusFilter == OrderStatus.PENDING) null else OrderStatus.PENDING },
            label = { Text("Pending", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GoldPrimary,
              selectedLabelColor = BlackMain
            )
          )
          FilterChip(
            selected = selectedStatusFilter == OrderStatus.SHIPPED || selectedStatusFilter == OrderStatus.OUT_FOR_DELIVERY,
            onClick = {
              selectedStatusFilter = if (selectedStatusFilter == OrderStatus.SHIPPED) null else OrderStatus.SHIPPED
            },
            label = { Text("In Transit", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GoldPrimary,
              selectedLabelColor = BlackMain
            )
          )
          FilterChip(
            selected = selectedStatusFilter == OrderStatus.DELIVERED,
            onClick = { selectedStatusFilter = if (selectedStatusFilter == OrderStatus.DELIVERED) null else OrderStatus.DELIVERED },
            label = { Text("Delivered", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GreenStock,
              selectedLabelColor = Color.White
            )
          )
        }
      }

      // 3. Orders List
      if (filteredOrders.isEmpty()) {
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(32.dp),
            contentAlignment = Alignment.Center
          ) {
            Text("No matching orders found", color = TextSecondaryDark, fontSize = 13.sp)
          }
        }
      } else {
        items(filteredOrders, key = { it.id }) { order ->
          OrderHistoryCard(
            order = order,
            onClick = { onOrderClick(order) }
          )
        }
      }
    }
  }
}

@Composable
fun OrderHistoryCard(
  order: CustomerOrder,
  onClick: () -> Unit
) {
  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
  val formattedDate = remember(order.createdAt) { dateFormatter.format(Date(order.createdAt)) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() },
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 32)
          Column {
            Text(order.orderNumber, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
            Text(formattedDate, color = TextMutedDark, fontSize = 11.sp)
          }
        }

        // Status badge
        Surface(
          color = when (order.orderStatus) {
            OrderStatus.DELIVERED -> GreenStock.copy(alpha = 0.2f)
            OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount.copy(alpha = 0.2f)
            else -> GoldPrimary.copy(alpha = 0.2f)
          },
          shape = RoundedCornerShape(6.dp),
          border = androidx.compose.foundation.BorderStroke(
            1.dp,
            when (order.orderStatus) {
              OrderStatus.DELIVERED -> GreenStock
              OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
              else -> GoldPrimary
            }
          )
        ) {
          Text(
            text = order.orderStatus.displayName,
            color = when (order.orderStatus) {
              OrderStatus.DELIVERED -> GreenStock
              OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
              else -> GoldPrimary
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
          )
        }
      }

      Divider(color = BlackDivider)

      // COD & Real Tracking row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Surface(
          color = GoldPrimary.copy(alpha = 0.12f),
          shape = RoundedCornerShape(4.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f))
        ) {
          Text(
            text = "Cash on Delivery (COD)",
            color = GoldPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }

        if (order.trackingNumber.isNotBlank()) {
          Text(
            text = "${order.courier.ifBlank { "TCS" }}: ${order.trackingNumber}",
            color = TextSecondaryDark,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
          )
        } else {
          Text(
            text = "Dispatch Pending",
            color = TextMutedDark,
            fontSize = 10.sp
          )
        }
      }

      Text(
        text = "${order.items.size} item(s) • ${order.city} • Total: ${CurrencyFormatter.format(order.total)}",
        color = TextSecondaryDark,
        fontSize = 12.sp
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Track Details & Receipt", color = GoldPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(18.dp))
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderDetailScreen(
  viewModel: ShopViewModel,
  onBackClick: () -> Unit
) {
  val order = viewModel.selectedOrder.collectAsState().value
  val userReturnRequests by viewModel.userReturnRequests.collectAsState()
  val currentUser by viewModel.currentUser.collectAsState()
  val context = LocalContext.current

  var showReturnExchangeModal by remember { mutableStateOf(false) }

  if (order == null) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(BlackMain),
      contentAlignment = Alignment.Center
    ) {
      Text("Order not found", color = Color.White)
    }
    return
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text("Order #${order.orderNumber}", color = GoldPrimary, fontWeight = FontWeight.Bold)
        },
        navigationIcon = {
          IconButton(onClick = onBackClick) {
            Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = GoldPrimary)
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = BlackSurface)
      )
    },
    bottomBar = {
      Surface(
        color = BlackSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // If Delivered, show Return & Exchange button
          if (order.orderStatus == OrderStatus.DELIVERED) {
            OutlinedButton(
              onClick = { showReturnExchangeModal = true },
              modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
              shape = RoundedCornerShape(10.dp),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
            ) {
              Icon(imageVector = Icons.Outlined.AssignmentReturn, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Request 7-Day Return / Exchange", fontWeight = FontWeight.Bold)
            }
          }

          // WhatsApp Inquiry Button
          Button(
            onClick = {
              val msg = WhatsAppHelper.createOrderInquiryMessage(order.orderNumber, order.total)
              WhatsAppHelper.openWhatsApp(context, msg)
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = WhatsAppGreen,
              contentColor = Color.White
            )
          ) {
            Icon(imageVector = Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Inquire on WhatsApp (03413399629)", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  ) { paddingValues ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .padding(paddingValues),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // 0. Unique Tracking Link Card (Requirement 4)
      item {
        val uniqueTrackingUrl = "https://arshadcollection.store/track/${order.orderNumber}?phone=${order.phone}"
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
          shape = RoundedCornerShape(12.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Link, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(14.dp))
                Text("Unique Customer Tracking Page", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
              Text(uniqueTrackingUrl, color = TextSecondaryDark, fontSize = 10.sp, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              IconButton(
                onClick = {
                  val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                  cm.setPrimaryClip(android.content.ClipData.newPlainText("Tracking Link", uniqueTrackingUrl))
                  Toast.makeText(context, "Tracking link copied to clipboard!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(32.dp).background(BlackSurfaceVariant, CircleShape)
              ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = GoldPrimary, modifier = Modifier.size(16.dp))
              }
              IconButton(
                onClick = {
                  val sendIntent = android.content.Intent().apply {
                    action = android.content.Intent.ACTION_SEND
                    putExtra(android.content.Intent.EXTRA_TEXT, "Track your Arshad Collection order #${order.orderNumber} live: $uniqueTrackingUrl")
                    type = "text/plain"
                  }
                  context.startActivity(android.content.Intent.createChooser(sendIntent, "Share Order Tracking"))
                },
                modifier = Modifier.size(32.dp).background(BlackSurfaceVariant, CircleShape)
              ) {
                Icon(Icons.Default.Share, contentDescription = "Share", tint = GoldLight, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }

      // 1. Professional Order Tracker Card (Live Carrier Timeline, Tracking ID & Quick Actions)
      item {
        ProfessionalOrderTracker(
          order = order,
          onOrderAgainClick = {
            viewModel.reorderPastOrder(order) { addedCount ->
              if (addedCount > 0) {
                Toast.makeText(context, "$addedCount item(s) added to cart!", Toast.LENGTH_SHORT).show()
                viewModel.selectedTab.value = 3 // Switch to Cart tab
                viewModel.currentScreen.value = "main"
              } else {
                Toast.makeText(context, "Items are currently out of stock", Toast.LENGTH_SHORT).show()
              }
            }
          },
          onDownloadInvoiceClick = {
            viewModel.generateAndShareInvoice(context, order)
          }
        )
      }

      // 2. Shipping & Payment Details Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("Delivery & Payment Information", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Divider(color = BlackDivider)
            SummaryRow("Payment Method", "Cash on Delivery (COD)", valueColor = GoldPrimary)
            SummaryRow("Payment Status", order.paymentStatus)
            SummaryRow("Recipient", order.customerName)
            SummaryRow("Contact Phone", order.phone)
            SummaryRow("City", order.city)
            SummaryRow("Shipping Address", order.shippingAddress)
            if (order.deliveryInstructions.isNotBlank()) {
              SummaryRow("Delivery Notes", order.deliveryInstructions)
            }
          }
        }
      }

      // 3. Ordered Items List
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text("Items in this Package (${order.items.size})", color = GoldPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Divider(color = BlackDivider)

            order.items.forEach { item ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(item.productName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                  Text("Qty: ${item.quantity}${if (item.size.isNotBlank()) " | Size: ${item.size}" else ""}", color = TextSecondaryDark, fontSize = 11.sp)
                }
                Text(CurrencyFormatter.format(item.totalPrice), color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
            }

            Divider(color = BlackDivider)

            SummaryRow("Subtotal", CurrencyFormatter.format(order.subtotal))
            if (order.discount > 0) {
              SummaryRow("Discount", "- ${CurrencyFormatter.format(order.discount)}", valueColor = GreenStock)
            }
            SummaryRow("Delivery Fee", if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee))

            Divider(color = BlackDivider)

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Total Payable (COD)", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
              Text(CurrencyFormatter.format(order.total), color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            }
          }
        }
      }
    }
  }

  // Return & Exchange Modal
  if (showReturnExchangeModal) {
    ReturnExchangePolicyDialog(
      orders = listOf(order),
      userRequests = userReturnRequests,
      customerDefaultName = order.customerName,
      customerDefaultPhone = order.phone,
      customerDefaultEmail = order.email.ifBlank { currentUser?.email ?: "" },
      onDismiss = { showReturnExchangeModal = false },
      onSubmitRequest = { orderNo, name, phone, email, type, reason, details ->
        viewModel.submitReturnExchangeRequest(
          orderNumber = orderNo,
          customerName = name,
          customerPhone = phone,
          customerEmail = email,
          requestType = type,
          reason = reason,
          details = details
        )
      }
    )
  }
}
