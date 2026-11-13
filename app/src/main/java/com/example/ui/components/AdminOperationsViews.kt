package com.example.ui.components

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderStatus
import com.example.data.model.ReturnExchangeRequest
import com.example.ui.theme.*
import com.example.util.WhatsAppHelper
import java.text.SimpleDateFormat
import java.util.*

/**
 * Admin view for managing customer Return & Exchange requests.
 * Allows approving, rejecting, adding notes, and completing replacements.
 */
@Composable
fun AdminReturnRequestsView(
  requests: List<ReturnExchangeRequest>,
  onUpdateStatus: (id: Long, status: String, adminNotes: String) -> Unit
) {
  val context = LocalContext.current
  var selectedStatusFilter by remember { mutableStateOf<String?>(null) }
  var requestToUpdate by remember { mutableStateOf<ReturnExchangeRequest?>(null) }
  var noteInput by remember { mutableStateOf("") }
  var newStatusInput by remember { mutableStateOf("APPROVED") }

  val filteredRequests = remember(requests, selectedStatusFilter) {
    if (selectedStatusFilter == null) requests
    else requests.filter { it.status.equals(selectedStatusFilter, ignoreCase = true) }
  }

  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Return & Exchange Management", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Review & approve customer replacement requests", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Surface(
          color = GoldPrimary.copy(alpha = 0.15f),
          shape = RoundedCornerShape(6.dp)
        ) {
          Text(
            "${requests.count { it.status == "PENDING" }} Pending",
            color = GoldPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }
    }

    // Filter Chips
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilterChip(
          selected = selectedStatusFilter == null,
          onClick = { selectedStatusFilter = null },
          label = { Text("All (${requests.size})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GoldPrimary,
            selectedLabelColor = BlackMain
          )
        )
        FilterChip(
          selected = selectedStatusFilter == "PENDING",
          onClick = { selectedStatusFilter = if (selectedStatusFilter == "PENDING") null else "PENDING" },
          label = { Text("Pending", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GoldPrimary,
            selectedLabelColor = BlackMain
          )
        )
        FilterChip(
          selected = selectedStatusFilter == "APPROVED",
          onClick = { selectedStatusFilter = if (selectedStatusFilter == "APPROVED") null else "APPROVED" },
          label = { Text("Approved", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GreenStock,
            selectedLabelColor = Color.White
          )
        )
        FilterChip(
          selected = selectedStatusFilter == "COMPLETED",
          onClick = { selectedStatusFilter = if (selectedStatusFilter == "COMPLETED") null else "COMPLETED" },
          label = { Text("Completed", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GreenStock,
            selectedLabelColor = Color.White
          )
        )
      }
    }

    if (filteredRequests.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("No return / exchange requests in this state", color = TextSecondaryDark, fontSize = 13.sp)
        }
      }
    } else {
      items(filteredRequests, key = { it.id }) { req ->
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text("Order #${req.orderNumber}", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                Text(
                  "${req.customerName} • ${req.customerPhone}",
                  color = TextSecondaryDark,
                  fontSize = 11.sp
                )
              }
              StatusBadge(req.status)
            }

            Divider(color = BlackDivider)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                color = if (req.requestType == "EXCHANGE") GoldPrimary.copy(alpha = 0.15f) else RedDiscount.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp)
              ) {
                Text(
                  req.requestType,
                  color = if (req.requestType == "EXCHANGE") GoldPrimary else RedDiscount,
                  fontWeight = FontWeight.Bold,
                  fontSize = 10.sp,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
              Text(req.reason, color = GoldLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            if (req.details.isNotBlank()) {
              Text("Details: ${req.details}", color = TextSecondaryDark, fontSize = 11.sp)
            }

            if (req.adminNotes.isNotBlank()) {
              Surface(
                color = BlackSurfaceVariant,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text(
                  "Admin Note: ${req.adminNotes}",
                  color = GoldPrimary,
                  fontSize = 11.sp,
                  modifier = Modifier.padding(8.dp)
                )
              }
            }

            Text(
              "Received on ${dateFormatter.format(Date(req.createdAt))}",
              color = TextMutedDark,
              fontSize = 10.sp
            )

            // Action Buttons
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              // WhatsApp Chat with Customer
              OutlinedButton(
                onClick = {
                  val msg = "Assalam-o-Alaikum ${req.customerName}, regarding your ${req.requestType} request for Order #${req.orderNumber} at Arshad Collection."
                  WhatsAppHelper.openWhatsApp(context, msg, req.customerPhone)
                },
                modifier = Modifier.weight(1f).height(34.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = WhatsAppGreen),
                border = androidx.compose.foundation.BorderStroke(1.dp, WhatsAppGreen.copy(alpha = 0.6f))
              ) {
                Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("WhatsApp", fontSize = 10.sp, fontWeight = FontWeight.Bold)
              }

              // Update Status Button
              Button(
                onClick = {
                  requestToUpdate = req
                  noteInput = req.adminNotes
                  newStatusInput = if (req.status == "PENDING") "APPROVED" else req.status
                },
                modifier = Modifier.weight(1f).height(34.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                  containerColor = GoldPrimary,
                  contentColor = BlackMain
                )
              ) {
                Text("Manage Status", fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }

  // Update Status Dialog
  requestToUpdate?.let { req ->
    AlertDialog(
      onDismissRequest = { requestToUpdate = null },
      containerColor = BlackSurface,
      title = {
        Text("Update Request #${req.id}", color = GoldPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Customer: ${req.customerName} (${req.orderNumber})", color = Color.White, fontSize = 12.sp)

          Text("Select New Status", color = TextSecondaryDark, fontSize = 11.sp)
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("PENDING", "APPROVED", "COMPLETED", "REJECTED").forEach { st ->
              FilterChip(
                selected = newStatusInput == st,
                onClick = { newStatusInput = st },
                label = { Text(st, fontSize = 10.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = GoldPrimary,
                  selectedLabelColor = BlackMain
                )
              )
            }
          }

          OutlinedTextField(
            value = noteInput,
            onValueChange = { noteInput = it },
            label = { Text("Admin Note for Customer") },
            placeholder = { Text("e.g. Approved. TCS Rider will collect damaged piece.") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onUpdateStatus(req.id, newStatusInput, noteInput)
            requestToUpdate = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text("Save & Notify Customer", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { requestToUpdate = null }) {
          Text("Cancel")
        }
      }
    )
  }
}

/**
 * Admin view for managing customer Account Deletion requests.
 * Explains statutory transaction data retention and purges login/profile credentials safely.
 */
@Composable
fun AdminDeletionRequestsView(
  requests: List<AccountDeletionRequest>,
  onUpdateStatus: (id: Long, status: String, adminNotes: String) -> Unit,
  onProcessDeletion: (AccountDeletionRequest) -> Unit
) {
  var requestToConfirmPurge by remember { mutableStateOf<AccountDeletionRequest?>(null) }
  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Account Deletion Requests", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Verify and process data erasure requests", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Surface(
          color = RedDiscount.copy(alpha = 0.15f),
          shape = RoundedCornerShape(6.dp)
        ) {
          Text(
            "${requests.count { it.status == "PENDING_REVIEW" }} Pending",
            color = RedDiscount,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }
    }

    // Regulatory Compliance Notice Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Row(
          modifier = Modifier.padding(12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.Top
        ) {
          Icon(Icons.Default.Gavel, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Legal & Tax Compliance Protocol", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(
              "When processing an account deletion, customer credentials, session tokens, and profiles are permanently erased. Finalized tax invoices and courier shipment ledgers are retained solely to comply with mercantile and commercial auditing laws.",
              color = TextSecondaryDark,
              fontSize = 11.sp,
              lineHeight = 15.sp
            )
          }
        }
      }
    }

    if (requests.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("No account deletion requests submitted", color = TextSecondaryDark, fontSize = 13.sp)
        }
      }
    } else {
      items(requests, key = { it.id }) { req ->
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column {
                Text(req.userEmail, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                Text("Username: ${req.username} • UID: ${req.userId}", color = TextSecondaryDark, fontSize = 10.sp)
              }
              StatusBadge(req.status)
            }

            Divider(color = BlackDivider)

            if (req.reason.isNotBlank()) {
              Text("Reason: ${req.reason}", color = TextSecondaryDark, fontSize = 12.sp)
            }

            if (req.adminNotes.isNotBlank()) {
              Surface(
                color = BlackSurfaceVariant,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.fillMaxWidth()
              ) {
                Text(
                  "Admin Note: ${req.adminNotes}",
                  color = GoldPrimary,
                  fontSize = 11.sp,
                  modifier = Modifier.padding(6.dp)
                )
              }
            }

            Text(
              "Requested on ${dateFormatter.format(Date(req.createdAt))}",
              color = TextMutedDark,
              fontSize = 10.sp
            )

            // Actions
            if (req.status != "COMPLETED") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                if (req.status == "PENDING_REVIEW") {
                  OutlinedButton(
                    onClick = {
                      onUpdateStatus(req.id, "APPROVED", "Approved for data purge.")
                    },
                    modifier = Modifier.weight(1f).height(34.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
                  ) {
                    Text("Approve Request", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                  }
                }

                Button(
                  onClick = { requestToConfirmPurge = req },
                  modifier = Modifier.weight(1f).height(34.dp),
                  contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                  shape = RoundedCornerShape(6.dp),
                  colors = ButtonDefaults.buttonColors(
                    containerColor = RedDiscount,
                    contentColor = Color.White
                  )
                ) {
                  Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Purge Account", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }
  }

  // Purge Confirmation Dialog
  requestToConfirmPurge?.let { req ->
    AlertDialog(
      onDismissRequest = { requestToConfirmPurge = null },
      containerColor = BlackSurface,
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(Icons.Default.Warning, contentDescription = null, tint = RedDiscount)
          Text("Confirm Permanent Purge", color = RedDiscount, fontWeight = FontWeight.Bold)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Are you sure you want to permanently erase user account ${req.userEmail}?",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
          Text(
            "This will erase login passwords and user credentials from the database. Order ledgers will be archived according to statutory requirements.",
            color = TextSecondaryDark,
            fontSize = 11.sp
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onProcessDeletion(req)
            requestToConfirmPurge = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White)
        ) {
          Text("Execute Data Purge", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { requestToConfirmPurge = null }) {
          Text("Cancel")
        }
      }
    )
  }
}

/**
 * Dialog for Admin to assign or update Real Courier Tracking details and status
 */
/**
 * Comprehensive Dialog for Admin to manage order status, real courier assignment,
 * Pakistani locality fields (District, Taluka, Village), current location, next destination,
 * and full timeline checkpoint CRUD (Add, Edit, Delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAdvancedTrackingDialog(
  order: CustomerOrder,
  couriers: List<com.example.data.model.CourierCompany> = emptyList(),
  onDismiss: () -> Unit,
  onSave: (
    orderId: Long,
    orderStatus: OrderStatus,
    courier: String,
    trackingNumber: String,
    currentLocation: String,
    nextDestination: String,
    locationDetails: String,
    shipmentNotes: String,
    estimatedDeliveryDate: String,
    checkpoints: List<com.example.data.model.ShipmentCheckpoint>
  ) -> Unit
) {
  var selectedTab by remember { mutableStateOf(0) } // 0: Overview & Location, 1: Checkpoint Timeline

  var selectedStatus by remember { mutableStateOf(order.orderStatus) }
  var trackingNoInput by remember { mutableStateOf(order.trackingNumber) }
  var selectedCourier by remember { mutableStateOf(order.courier.ifBlank { "TCS Express" }) }
  var currentLocationInput by remember { mutableStateOf(order.currentLocation.ifBlank { "${order.city} Hub" }) }
  var nextDestinationInput by remember { mutableStateOf(order.nextDestination.ifBlank { "Customer Address (${order.city})" }) }
  var districtInput by remember { mutableStateOf(order.locationDetails.substringAfter("District: ", "").substringBefore(" •").ifBlank { order.city }) }
  var talukaInput by remember { mutableStateOf(order.locationDetails.substringAfter("Taluka: ", "").substringBefore(" •")) }
  var villageInput by remember { mutableStateOf(order.locationDetails.substringAfter("Village: ", "").substringBefore(" •")) }
  var shipmentNotesInput by remember { mutableStateOf(order.shipmentNotes) }
  var estimatedDeliveryDateInput by remember { mutableStateOf(order.estimatedDeliveryDate.ifBlank { "In 2-3 Business Days" }) }

  // Checkpoints list state
  val checkpoints = remember {
    val initial = if (order.shipmentHistory.isNotEmpty()) {
      order.shipmentHistory.toMutableStateList()
    } else {
      mutableStateListOf(
        com.example.data.model.ShipmentCheckpoint(
          id = "cp-${System.currentTimeMillis()}-1",
          orderId = order.id,
          status = order.orderStatus,
          location = "Karachi Central Dispatch Hub",
          district = "Karachi South",
          taluka = "Saddar",
          village = "Preedy Street",
          nextDestination = "${order.city} Gateway",
          date = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date()),
          time = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date()),
          notes = "Package processed and airway bill generated"
        )
      )
    }
    initial
  }

  // Sub-dialog state for Adding/Editing a single Checkpoint
  var checkpointToEdit by remember { mutableStateOf<com.example.data.model.ShipmentCheckpoint?>(null) }
  var showAddCheckpointDialog by remember { mutableStateOf(false) }

  // Available courier options
  val activeCourierNames = remember(couriers) {
    val names = couriers.filter { it.isActive }.map { it.name }
    if (names.isNotEmpty()) names
    else listOf("TCS Express", "Leopards Courier", "Pakistan Post", "Trax Logistics", "Call Courier", "PostEx", "M&P Express")
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = BlackSurface,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Manage Order #${order.orderNumber}", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
          Text("${order.customerName} • ${order.city} (${order.phone})", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Surface(
          color = GoldPrimary.copy(alpha = 0.15f),
          shape = RoundedCornerShape(6.dp)
        ) {
          Text(
            "COD: Rs. ${order.total.toInt()}",
            color = GoldPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
        // Tab Row: Overview vs Checkpoints
        TabRow(
          selectedTabIndex = selectedTab,
          containerColor = BlackCard,
          contentColor = GoldPrimary,
          divider = { Divider(color = BlackDivider) }
        ) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Overview & Location", fontSize = 12.sp, fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal) }
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Checkpoints", fontSize = 12.sp, fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal)
                Surface(color = GoldPrimary, shape = CircleShape) {
                  Text(
                    text = "${checkpoints.size}",
                    color = BlackMain,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                  )
                }
              }
            }
          )
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (selectedTab) {
          0 -> {
            // Tab 0: Status, Courier, Location, District, Taluka, Village, Notes
            LazyColumn(
              modifier = Modifier.fillMaxWidth().weight(1f),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              // 1. Order Status Selector (All 11 lifecycle states)
              item {
                Text("1. Order Status (11 Lifecycle States)", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(BlackCard, RoundedCornerShape(8.dp))
                    .padding(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  OrderStatus.values().forEach { st ->
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { selectedStatus = st }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                      verticalAlignment = Alignment.CenterVertically
                    ) {
                      RadioButton(
                        selected = selectedStatus == st,
                        onClick = { selectedStatus = st },
                        colors = RadioButtonDefaults.colors(selectedColor = GoldPrimary)
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      Text(
                        st.displayName,
                        color = if (selectedStatus == st) GoldPrimary else Color.White,
                        fontSize = 12.sp,
                        fontWeight = if (selectedStatus == st) FontWeight.Bold else FontWeight.Normal
                      )
                    }
                  }
                }
              }

              // 2. Courier Selection
              item {
                Text("2. Assigned Courier Company", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  LazyColumn(modifier = Modifier.heightIn(max = 120.dp).fillMaxWidth()) {
                    items(activeCourierNames) { cName ->
                      Row(
                        modifier = Modifier
                          .fillMaxWidth()
                          .clip(RoundedCornerShape(4.dp))
                          .clickable {
                            selectedCourier = cName
                            if (trackingNoInput.isBlank()) {
                              val branding = com.example.util.CourierBrandingHelper.getBranding(cName)
                              trackingNoInput = "${branding.defaultTrackingPrefix}-${100000 + (order.id % 900000)}"
                            }
                          }
                          .background(if (selectedCourier == cName) GoldPrimary.copy(alpha = 0.15f) else Color.Transparent)
                          .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        RadioButton(
                          selected = selectedCourier == cName,
                          onClick = {
                            selectedCourier = cName
                            if (trackingNoInput.isBlank()) {
                              val branding = com.example.util.CourierBrandingHelper.getBranding(cName)
                              trackingNoInput = "${branding.defaultTrackingPrefix}-${100000 + (order.id % 900000)}"
                            }
                          },
                          colors = RadioButtonDefaults.colors(selectedColor = GoldPrimary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(cName, color = if (selectedCourier == cName) GoldPrimary else Color.White, fontSize = 12.sp)
                      }
                    }
                  }
                }
              }

              // 3. Tracking Number / AWB
              item {
                OutlinedTextField(
                  value = trackingNoInput,
                  onValueChange = { trackingNoInput = it },
                  label = { Text("Airway Bill / Tracking Number (AWB) *", fontSize = 11.sp) },
                  placeholder = { Text("e.g. TCS-7861234") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }

              // 4. Current Location & Next Destination
              item {
                Text("3. Real-Time Tracking Geography", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                  value = currentLocationInput,
                  onValueChange = { currentLocationInput = it },
                  label = { Text("Current Location (City / Hub / Facility) *", fontSize = 11.sp) },
                  placeholder = { Text("e.g. Sukkur Sorting Hub") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }

              item {
                OutlinedTextField(
                  value = nextDestinationInput,
                  onValueChange = { nextDestinationInput = it },
                  label = { Text("Next Destination / Target Hub", fontSize = 11.sp) },
                  placeholder = { Text("e.g. Larkana Delivery Station / Customer Doorstep") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }

              // 5. Pakistani Administrative Division Fields (District, Taluka, Village)
              item {
                Text("4. Pakistani Administrative Details (Editable)", color = TextSecondaryDark, fontSize = 11.sp)
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  OutlinedTextField(
                    value = districtInput,
                    onValueChange = { districtInput = it },
                    label = { Text("District", fontSize = 10.sp) },
                    placeholder = { Text("e.g. Larkana") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                  )
                  OutlinedTextField(
                    value = talukaInput,
                    onValueChange = { talukaInput = it },
                    label = { Text("Taluka/Tehsil", fontSize = 10.sp) },
                    placeholder = { Text("e.g. Bakrani") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                  )
                }
              }

              item {
                OutlinedTextField(
                  value = villageInput,
                  onValueChange = { villageInput = it },
                  label = { Text("Village / Mohalla / Locality", fontSize = 11.sp) },
                  placeholder = { Text("e.g. Mohalla Murad Wahan, Ward 4") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }

              // 6. Estimated Delivery Date & Shipment Notes
              item {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  OutlinedTextField(
                    value = estimatedDeliveryDateInput,
                    onValueChange = { estimatedDeliveryDateInput = it },
                    label = { Text("Estimated Delivery", fontSize = 10.sp) },
                    placeholder = { Text("e.g. 05 Nov 2026") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                  )
                }
              }

              item {
                OutlinedTextField(
                  value = shipmentNotesInput,
                  onValueChange = { shipmentNotesInput = it },
                  label = { Text("Shipment Notes / Courier Instructions", fontSize = 11.sp) },
                  placeholder = { Text("e.g. Handed over to rider for delivery") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth()
                )
              }
            }
          }

          1 -> {
            // Tab 1: Checkpoints Timeline CRUD
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Checkpoints (${checkpoints.size})", fontWeight = FontWeight.Bold, color = GoldLight, fontSize = 12.sp)
                Button(
                  onClick = {
                    checkpointToEdit = null
                    showAddCheckpointDialog = true
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.height(30.dp)
                ) {
                  Icon(Icons.Default.AddLocation, contentDescription = null, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Add Checkpoint", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
              }

              if (checkpoints.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  Text("No milestones recorded yet. Add the first checkpoint above.", color = TextMutedDark, fontSize = 11.sp)
                }
              } else {
                LazyColumn(
                  modifier = Modifier.fillMaxSize(),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  items(checkpoints) { cp ->
                    Card(
                      modifier = Modifier.fillMaxWidth(),
                      colors = CardDefaults.cardColors(containerColor = BlackCard),
                      border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
                    ) {
                      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                          modifier = Modifier.fillMaxWidth(),
                          horizontalArrangement = Arrangement.SpaceBetween,
                          verticalAlignment = Alignment.CenterVertically
                        ) {
                          Surface(
                            color = GoldPrimary.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                          ) {
                            Text(
                              cp.status.displayName,
                              color = GoldPrimary,
                              fontSize = 10.sp,
                              fontWeight = FontWeight.Bold,
                              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                          }

                          Row {
                            // Edit Checkpoint
                            IconButton(
                              onClick = {
                                checkpointToEdit = cp
                                showAddCheckpointDialog = true
                              },
                              modifier = Modifier.size(24.dp)
                            ) {
                              Icon(Icons.Default.Edit, contentDescription = "Edit", tint = GoldLight, modifier = Modifier.size(14.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            // Delete Checkpoint
                            IconButton(
                              onClick = { checkpoints.remove(cp) },
                              modifier = Modifier.size(24.dp)
                            ) {
                              Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RedDiscount, modifier = Modifier.size(14.dp))
                            }
                          }
                        }

                        Text(cp.fullLocationDisplay, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (cp.nextDestination.isNotBlank()) {
                          Text("→ Next: ${cp.nextDestination}", color = TextSecondaryDark, fontSize = 10.sp)
                        }
                        if (cp.notes.isNotBlank()) {
                          Text("Note: ${cp.notes}", color = GoldWarm, fontSize = 10.sp)
                        }
                        Text("${cp.date} at ${cp.time}", color = TextMutedDark, fontSize = 9.sp)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val compositeLocationDetails = buildString {
            if (districtInput.isNotBlank()) append("District: $districtInput")
            if (talukaInput.isNotBlank()) append(" • Taluka: $talukaInput")
            if (villageInput.isNotBlank()) append(" • Village: $villageInput")
          }

          onSave(
            order.id,
            selectedStatus,
            selectedCourier.trim(),
            trackingNoInput.trim(),
            currentLocationInput.trim(),
            nextDestinationInput.trim(),
            compositeLocationDetails.trim(),
            shipmentNotesInput.trim(),
            estimatedDeliveryDateInput.trim(),
            checkpoints.toList()
          )
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
      ) {
        Text("Save All Shipment Details", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )

  // Sub-dialog: Add or Edit a Checkpoint Milestone
  if (showAddCheckpointDialog) {
    var cpStatus by remember { mutableStateOf(checkpointToEdit?.status ?: selectedStatus) }
    var cpLocation by remember { mutableStateOf(checkpointToEdit?.location ?: currentLocationInput) }
    var cpDistrict by remember { mutableStateOf(checkpointToEdit?.district ?: districtInput) }
    var cpTaluka by remember { mutableStateOf(checkpointToEdit?.taluka ?: talukaInput) }
    var cpVillage by remember { mutableStateOf(checkpointToEdit?.village ?: villageInput) }
    var cpNextDest by remember { mutableStateOf(checkpointToEdit?.nextDestination ?: nextDestinationInput) }
    var cpNotes by remember { mutableStateOf(checkpointToEdit?.notes ?: "") }
    var cpDate by remember { mutableStateOf(checkpointToEdit?.date ?: SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date())) }
    var cpTime by remember { mutableStateOf(checkpointToEdit?.time ?: SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date())) }

    AlertDialog(
      onDismissRequest = { showAddCheckpointDialog = false },
      containerColor = BlackSurface,
      title = {
        Text(
          if (checkpointToEdit != null) "Edit Tracking Checkpoint" else "Add New Tracking Checkpoint",
          color = GoldPrimary,
          fontWeight = FontWeight.Bold,
          fontSize = 14.sp
        )
      },
      text = {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          item {
            Text("Milestone Status (11 States)", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              items(OrderStatus.values()) { st ->
                FilterChip(
                  selected = cpStatus == st,
                  onClick = { cpStatus = st },
                  label = { Text(st.displayName, fontSize = 10.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GoldPrimary,
                    selectedLabelColor = BlackMain
                  )
                )
              }
            }
          }
          item {
            OutlinedTextField(
              value = cpLocation,
              onValueChange = { cpLocation = it },
              label = { Text("Location Name / Hub *") },
              placeholder = { Text("e.g. Sukkur Central Sorting Hub") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = cpDistrict,
                onValueChange = { cpDistrict = it },
                label = { Text("District") },
                placeholder = { Text("e.g. Sukkur") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
              OutlinedTextField(
                value = cpTaluka,
                onValueChange = { cpTaluka = it },
                label = { Text("Taluka/Tehsil") },
                placeholder = { Text("e.g. Rohri") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
            }
          }
          item {
            OutlinedTextField(
              value = cpVillage,
              onValueChange = { cpVillage = it },
              label = { Text("Village / Area / Mohalla") },
              placeholder = { Text("e.g. Bypass Junction") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
          item {
            OutlinedTextField(
              value = cpNextDest,
              onValueChange = { cpNextDest = it },
              label = { Text("Next Destination") },
              placeholder = { Text("e.g. Larkana Delivery Station") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
          item {
            OutlinedTextField(
              value = cpNotes,
              onValueChange = { cpNotes = it },
              label = { Text("Milestone Notes") },
              placeholder = { Text("e.g. Arrived on schedule, departing on night van") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          }
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedTextField(
                value = cpDate,
                onValueChange = { cpDate = it },
                label = { Text("Date") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
              OutlinedTextField(
                value = cpTime,
                onValueChange = { cpTime = it },
                label = { Text("Time") },
                singleLine = true,
                modifier = Modifier.weight(1f)
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (cpLocation.isNotBlank()) {
              val newCp = com.example.data.model.ShipmentCheckpoint(
                id = checkpointToEdit?.id ?: "cp-${System.currentTimeMillis()}",
                orderId = order.id,
                status = cpStatus,
                location = cpLocation.trim(),
                district = cpDistrict.trim(),
                taluka = cpTaluka.trim(),
                village = cpVillage.trim(),
                nextDestination = cpNextDest.trim(),
                date = cpDate.trim(),
                time = cpTime.trim(),
                notes = cpNotes.trim()
              )
              if (checkpointToEdit != null) {
                val index = checkpoints.indexOfFirst { it.id == checkpointToEdit!!.id }
                if (index != -1) checkpoints[index] = newCp
              } else {
                checkpoints.add(newCp)
              }
              showAddCheckpointDialog = false
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text(if (checkpointToEdit != null) "Update Checkpoint" else "Add Checkpoint", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showAddCheckpointDialog = false }) {
          Text("Cancel")
        }
      }
    )
  }
}

/**
 * Backward compatibility wrapper for old callers of AdminTrackingDialog
 */
@Composable
fun AdminTrackingDialog(
  order: CustomerOrder,
  onDismiss: () -> Unit,
  onSave: (orderId: Long, status: OrderStatus, trackingNumber: String, courier: String) -> Unit
) {
  AdminAdvancedTrackingDialog(
    order = order,
    onDismiss = onDismiss,
    onSave = { id, st, cr, trk, _, _, _, _, _, _ ->
      onSave(id, st, trk, cr)
    }
  )
}

/**
 * Admin view for managing Courier Companies (TCS, Leopards, PakPost, custom couriers, upload logos, set helplines).
 */
@Composable
fun AdminCouriersView(
  couriers: List<com.example.data.model.CourierCompany>,
  onSaveCourier: (com.example.data.model.CourierCompany) -> Unit,
  onDeleteCourier: (Long) -> Unit
) {
  var showAddDialog by remember { mutableStateOf(false) }
  var courierToEdit by remember { mutableStateOf<com.example.data.model.CourierCompany?>(null) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Courier & Logistics Partners (${couriers.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Manage TCS, Leopards, PakPost & custom courier integrations", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Button(
          onClick = {
            courierToEdit = null
            showAddDialog = true
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Add Courier", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
    }

    items(couriers, key = { it.id }) { courier ->
      val branding = remember(courier.code) { com.example.util.CourierBrandingHelper.getBranding(courier.code) }

      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Surface(
                color = branding.badgeBgColor,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.size(40.dp)
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(branding.icon, contentDescription = null, tint = branding.brandColor, modifier = Modifier.size(22.dp))
                }
              }

              Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(courier.name, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                  if (courier.isCustom) {
                    Surface(
                      color = GoldPrimary.copy(alpha = 0.2f),
                      shape = RoundedCornerShape(4.dp)
                    ) {
                      Text("CUSTOM", color = GoldPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                  }
                }
                Text("Code: ${courier.code} • Helpline: ${courier.helpline.ifBlank { "N/A" }}", color = TextSecondaryDark, fontSize = 11.sp)
              }
            }

            // Active toggle switch
            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = courier.isActive,
                onCheckedChange = { onSaveCourier(courier.copy(isActive = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = GoldPrimary, checkedTrackColor = BlackSurfaceVariant)
              )
            }
          }

          Divider(color = BlackDivider)

          Text("Tracking URL Pattern: ${courier.trackingUrlTemplate}", color = TextMutedDark, fontSize = 10.sp)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = {
                courierToEdit = courier
                showAddDialog = true
              }
            ) {
              Icon(Icons.Default.Edit, contentDescription = null, tint = GoldLight, modifier = Modifier.size(14.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Edit", color = GoldLight, fontSize = 11.sp)
            }

            if (courier.isCustom) {
              Spacer(modifier = Modifier.width(8.dp))
              TextButton(onClick = { onDeleteCourier(courier.id) }) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = RedDiscount, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete", color = RedDiscount, fontSize = 11.sp)
              }
            }
          }
        }
      }
    }
  }

  // Add/Edit Courier Dialog
  if (showAddDialog) {
    var codeInput by remember { mutableStateOf(courierToEdit?.code ?: "") }
    var nameInput by remember { mutableStateOf(courierToEdit?.name ?: "") }
    var helplineInput by remember { mutableStateOf(courierToEdit?.helpline ?: "") }
    var trackingUrlInput by remember { mutableStateOf(courierToEdit?.trackingUrlTemplate ?: "https://example.com/track/{tracking}") }
    var logoUrlInput by remember { mutableStateOf(courierToEdit?.logoUrl ?: "") }

    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      containerColor = BlackSurface,
      title = {
        Text(
          if (courierToEdit != null) "Edit Courier Partner" else "Add New Courier Partner",
          color = GoldPrimary,
          fontWeight = FontWeight.Bold
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = nameInput,
            onValueChange = {
              nameInput = it
              if (courierToEdit == null && codeInput.isBlank()) {
                codeInput = it.trim().uppercase().replace(" ", "_")
              }
            },
            label = { Text("Courier Company Name *") },
            placeholder = { Text("e.g. BlueEx Express") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = codeInput,
            onValueChange = { codeInput = it },
            label = { Text("Courier Code * (e.g. BLUE_EX)") },
            singleLine = true,
            enabled = courierToEdit == null,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = helplineInput,
            onValueChange = { helplineInput = it },
            label = { Text("Helpline Phone Number") },
            placeholder = { Text("e.g. 021-111-258-339") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = trackingUrlInput,
            onValueChange = { trackingUrlInput = it },
            label = { Text("Tracking URL Pattern ({tracking})") },
            placeholder = { Text("https://example.com/track/{tracking}") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = logoUrlInput,
            onValueChange = { logoUrlInput = it },
            label = { Text("Logo Image URL / Path") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (nameInput.isNotBlank() && codeInput.isNotBlank()) {
              val id = courierToEdit?.id ?: 0L
              onSaveCourier(
                com.example.data.model.CourierCompany(
                  id = id,
                  code = codeInput.trim().uppercase(),
                  name = nameInput.trim(),
                  trackingUrlTemplate = trackingUrlInput.trim(),
                  logoUrl = logoUrlInput.trim(),
                  helpline = helplineInput.trim(),
                  isCustom = courierToEdit?.isCustom ?: true,
                  isActive = courierToEdit?.isActive ?: true
                )
              )
              showAddDialog = false
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
        ) {
          Text(if (courierToEdit != null) "Update Courier" else "Add Courier", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showAddDialog = false }) {
          Text("Cancel")
        }
      }
    )
  }
}
