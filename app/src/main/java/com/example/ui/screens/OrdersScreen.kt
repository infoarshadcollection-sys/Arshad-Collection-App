package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import com.example.ui.components.ProfessionalOrderTracker
import com.example.ui.components.ArshadBrandLogo
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ReturnExchangePolicyDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CourierTrackingUtils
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

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 90.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    if (orders.isEmpty()) {
      item {
        EmptyStateView(
          icon = Icons.Outlined.ShoppingBag,
          title = "No Past Orders on this Device",
          subtitle = "Your placed orders and courier details will appear here.",
          actionText = "Shop Arshad Collection",
          onActionClick = onExploreProducts
        )
      }
    } else {
      // Search Orders Bar
      item {
        OutlinedTextField(
          value = orderSearchQuery,
          onValueChange = { orderSearchQuery = it },
          placeholder = { Text("Search orders by Order ID, tracking ID, item, or city", fontSize = 12.sp) },
          leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary)
          },
          trailingIcon = {
            if (orderSearchQuery.isNotBlank()) {
              IconButton(onClick = { orderSearchQuery = "" }) {
                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMutedLight)
              }
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(10.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GoldPrimary,
            unfocusedBorderColor = LightCardBorder,
            focusedContainerColor = PureWhite,
            unfocusedContainerColor = PureWhite,
            focusedTextColor = PureBlack,
            unfocusedTextColor = PureBlack
          )
        )
      }

      // 2. Filter Status Chips Row (Horizontal scroll + single-line labels to prevent wrapping on narrow screens)
      item {
        LazyRow(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("orders_filter_row"),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          item {
            FilterChip(
              selected = selectedStatusFilter == null,
              onClick = { selectedStatusFilter = null },
              modifier = Modifier.testTag("order_filter_all"),
              label = {
                Text(
                  text = "All (${orders.size})",
                  fontSize = 11.sp,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = GoldPrimary,
                selectedLabelColor = PureBlack,
                containerColor = LightSurfaceVariant,
                labelColor = PureBlack
              )
            )
          }
          item {
            FilterChip(
              selected = selectedStatusFilter == OrderStatus.PENDING,
              onClick = { selectedStatusFilter = if (selectedStatusFilter == OrderStatus.PENDING) null else OrderStatus.PENDING },
              modifier = Modifier.testTag("order_filter_pending"),
              label = {
                Text(
                  text = "Pending",
                  fontSize = 11.sp,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = GoldPrimary,
                selectedLabelColor = PureBlack,
                containerColor = LightSurfaceVariant,
                labelColor = PureBlack
              )
            )
          }
          item {
            FilterChip(
              selected = selectedStatusFilter == OrderStatus.SHIPPED || selectedStatusFilter == OrderStatus.OUT_FOR_DELIVERY,
              onClick = {
                selectedStatusFilter = if (selectedStatusFilter == OrderStatus.SHIPPED) null else OrderStatus.SHIPPED
              },
              modifier = Modifier.testTag("order_filter_in_transit"),
              label = {
                Text(
                  text = "In Transit",
                  fontSize = 11.sp,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = GoldPrimary,
                selectedLabelColor = PureBlack,
                containerColor = LightSurfaceVariant,
                labelColor = PureBlack
              )
            )
          }
          item {
            FilterChip(
              selected = selectedStatusFilter == OrderStatus.DELIVERED,
              onClick = { selectedStatusFilter = if (selectedStatusFilter == OrderStatus.DELIVERED) null else OrderStatus.DELIVERED },
              modifier = Modifier.testTag("order_filter_delivered"),
              label = {
                Text(
                  text = "Delivered",
                  fontSize = 11.sp,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis
                )
              },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = Color(0xFF059669),
                selectedLabelColor = PureWhite,
                containerColor = LightSurfaceVariant,
                labelColor = PureBlack
              )
            )
          }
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
            Text("No matching orders found", color = TextSecondaryLight, fontSize = 13.sp)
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
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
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
          modifier = Modifier
            .weight(1f)
            .padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 32)
          Column {
            Text(
              text = order.orderNumber,
              fontWeight = FontWeight.Bold,
              color = PureBlack,
              fontSize = 14.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = formattedDate,
              color = TextMutedLight,
              fontSize = 11.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        // Status badge
        Surface(
          color = when (order.orderStatus) {
            OrderStatus.DELIVERED -> Color(0xFFECFDF5)
            OrderStatus.CANCELLED, OrderStatus.RETURNED -> Color(0xFFFEF2F2)
            else -> LightGoldTint
          },
          shape = RoundedCornerShape(6.dp),
          border = androidx.compose.foundation.BorderStroke(
            1.dp,
            when (order.orderStatus) {
              OrderStatus.DELIVERED -> Color(0xFF10B981)
              OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
              else -> GoldPrimary
            }
          )
        ) {
          Text(
            text = order.orderStatus.displayName,
            color = when (order.orderStatus) {
              OrderStatus.DELIVERED -> Color(0xFF065F46)
              OrderStatus.CANCELLED, OrderStatus.RETURNED -> RedDiscount
              else -> GoldDark
            },
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
          )
        }
      }

      HorizontalDivider(color = LightDivider)

      // COD & Real Tracking row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Surface(
          color = LightGoldTint,
          shape = RoundedCornerShape(4.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
        ) {
          Text(
            text = order.paymentMethod.ifBlank { "Cash on Delivery" },
            color = GoldDark,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }

        if (order.trackingNumber.isNotBlank() || order.courier.isNotBlank()) {
          Text(
            text = listOfNotNull(
              order.courier.takeIf { it.isNotBlank() },
              order.trackingNumber.takeIf { it.isNotBlank() }
            ).joinToString(": "),
            color = GoldDark,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
          )
        } else {
          Text(
            text = "Courier Pending",
            color = TextMutedLight,
            fontSize = 10.sp
          )
        }
      }

      val cardTrackUrl = remember(order.trackingUrl) { CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl) }
      if (CourierTrackingUtils.isValidTrackingUrl(cardTrackUrl)) {
        val context = LocalContext.current
        Text(
          text = "Track on ${order.courier.ifBlank { "Courier Website" }} ↗",
          color = GoldDark,
          fontSize = 11.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.clickable { CourierTrackingUtils.openTrackingWebsite(context, cardTrackUrl) }
        )
      }

      Text(
        text = "${order.items.size} item(s) • ${order.city} • Total: ${CurrencyFormatter.format(order.total)}",
        color = TextSecondaryLight,
        fontSize = 12.sp
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("View Order Details", color = GoldDark, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
  val selected by viewModel.selectedOrder.collectAsState()
  val allOrders by viewModel.customerOrders.collectAsState()
  val order = remember(selected, allOrders) {
    selected?.let { s ->
      allOrders.firstOrNull { it.id == s.id || it.orderNumber == s.orderNumber } ?: s
    }
  }
  val userReturnRequests by viewModel.userReturnRequests.collectAsState()
  val currentUser by viewModel.currentUser.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()
  val context = LocalContext.current

  var showReturnExchangeModal by remember { mutableStateOf(false) }

  if (order == null) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(PureWhite),
      contentAlignment = Alignment.Center
    ) {
      Text("Order not found", color = PureBlack)
    }
    return
  }

  Scaffold(
    containerColor = PureWhite,
    topBar = {
      TopAppBar(
        title = {
          Text("Order #${order.orderNumber}", color = PureBlack, fontWeight = FontWeight.Bold)
        },
        navigationIcon = {
          IconButton(onClick = onBackClick) {
            Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = PureBlack)
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = PureWhite)
      )
    },
    bottomBar = {
      Surface(
        color = PureWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, LightDivider),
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
              colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldDark),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
            ) {
              Icon(imageVector = Icons.Outlined.AssignmentReturn, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Request 7-Day Return / Exchange", fontWeight = FontWeight.Bold)
            }
          }

          // WhatsApp Inquiry Button
          val whatsappDisplay = appSettings.whatsappNumber.ifBlank { "03413399629" }
          Button(
            onClick = {
              val msg = WhatsAppHelper.createOrderInquiryMessage(order.orderNumber, order.total)
              WhatsAppHelper.openWhatsApp(context, msg, whatsappDisplay)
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
            Text("Inquire on WhatsApp ($whatsappDisplay)", fontWeight = FontWeight.Bold)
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
      // 1. Order Status & Manual Courier Details
      item {
        ProfessionalOrderTracker(order = order)
      }

      // 2. Shipping & Payment Details Card
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("Delivery & Payment Information", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            HorizontalDivider(color = LightDivider)
            SummaryRow("Payment Method", order.paymentMethod.ifBlank { "Cash on Delivery" }, valueColor = GoldDark)
            SummaryRow("Payment Status", order.paymentStatus.ifBlank { "Pending" })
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
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text("Items in this Package (${order.items.size})", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            HorizontalDivider(color = LightDivider)

            order.items.forEach { item ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(item.productName, color = PureBlack, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                  Text("Qty: ${item.quantity}${if (item.size.isNotBlank()) " | Size: ${item.size}" else ""}", color = TextSecondaryLight, fontSize = 11.sp)
                }
                Text(CurrencyFormatter.format(item.totalPrice), color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }
            }

            HorizontalDivider(color = LightDivider)

            SummaryRow("Subtotal", CurrencyFormatter.format(order.subtotal))
            if (order.discount > 0) {
              SummaryRow("Discount", "- ${CurrencyFormatter.format(order.discount)}", valueColor = Color(0xFF065F46))
            }
            SummaryRow("Delivery Fee", if (order.deliveryFee == 0.0) "FREE" else CurrencyFormatter.format(order.deliveryFee))

            HorizontalDivider(color = LightDivider)

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Text("Total Payable (${order.paymentMethod.ifBlank { "COD" }})", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 15.sp)
              Text(CurrencyFormatter.format(order.total), color = GoldDark, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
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
      onSubmitRequest = { orderNo, name, phone, email, type, reason, details, onSuccess, onError ->
        viewModel.submitReturnExchangeRequest(
          orderNumber = orderNo,
          customerName = name,
          customerPhone = phone,
          customerEmail = email,
          requestType = type,
          reason = reason,
          details = details,
          onSuccess = onSuccess,
          onError = onError
        )
      }
    )
  }
}
