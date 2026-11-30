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
  var searchQuery by remember { mutableStateOf("") }
  var requestToUpdate by remember { mutableStateOf<ReturnExchangeRequest?>(null) }
  var noteInput by remember { mutableStateOf("") }
  var newStatusInput by remember { mutableStateOf("APPROVED") }

  val filteredRequests = remember(requests, selectedStatusFilter, searchQuery) {
    val q = searchQuery.trim()
    requests.filter { req ->
      val matchesStatus = selectedStatusFilter == null || req.status.equals(selectedStatusFilter, ignoreCase = true)
      val matchesQuery = q.isBlank() ||
        req.orderNumber.contains(q, ignoreCase = true) ||
        req.customerName.contains(q, ignoreCase = true) ||
        req.customerPhone.contains(q, ignoreCase = true) ||
        req.reason.contains(q, ignoreCase = true)
      matchesStatus && matchesQuery
    }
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
        Column(modifier = Modifier.weight(1f)) {
          Text("Return & Exchange Management", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Synced via Firebase Firestore (Android)", color = TextSecondaryDark, fontSize = 11.sp)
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

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        label = { Text("Search order #, customer or reason...") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondaryDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )
    }

    // Filter Chips
    item {
      LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        item {
          FilterChip(
            selected = selectedStatusFilter == null,
            onClick = { selectedStatusFilter = null },
            label = { Text("All (${requests.size})", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GoldPrimary,
              selectedLabelColor = BlackMain
            )
          )
        }
        item {
          FilterChip(
            selected = selectedStatusFilter == "PENDING",
            onClick = { selectedStatusFilter = if (selectedStatusFilter == "PENDING") null else "PENDING" },
            label = { Text("Pending", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GoldPrimary,
              selectedLabelColor = BlackMain
            )
          )
        }
        item {
          FilterChip(
            selected = selectedStatusFilter == "APPROVED",
            onClick = { selectedStatusFilter = if (selectedStatusFilter == "APPROVED") null else "APPROVED" },
            label = { Text("Approved", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = GreenStock,
              selectedLabelColor = Color.White
            )
          )
        }
        item {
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
        item {
          FilterChip(
            selected = selectedStatusFilter == "REJECTED",
            onClick = { selectedStatusFilter = if (selectedStatusFilter == "REJECTED") null else "REJECTED" },
            label = { Text("Rejected", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = RedDiscount,
              selectedLabelColor = Color.White
            )
          )
        }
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
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              // WhatsApp Chat with Customer
              OutlinedButton(
                onClick = {
                  val msg = "Assalam-o-Alaikum ${req.customerName}, regarding your ${req.requestType} request for Order #${req.orderNumber} at Arshad Collection."
                  WhatsAppHelper.openWhatsApp(context, msg, req.customerPhone)
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = WhatsAppGreen),
                border = androidx.compose.foundation.BorderStroke(1.dp, WhatsAppGreen.copy(alpha = 0.6f))
              ) {
                Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("WhatsApp", fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }

              // Update Status Button
              Button(
                onClick = {
                  requestToUpdate = req
                  noteInput = req.adminNotes
                  newStatusInput = if (req.status == "PENDING") "APPROVED" else req.status
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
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
  var searchQuery by remember { mutableStateOf("") }
  var statusFilter by remember { mutableStateOf<String?>(null) }
  val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }

  val filteredDeletions = remember(requests, searchQuery, statusFilter) {
    val q = searchQuery.trim()
    requests.filter { req ->
      val matchesStatus = statusFilter == null || req.status.equals(statusFilter, ignoreCase = true)
      val matchesQuery = q.isBlank() ||
        req.userEmail.contains(q, ignoreCase = true) ||
        req.username.contains(q, ignoreCase = true) ||
        req.reason.contains(q, ignoreCase = true)
      matchesStatus && matchesQuery
    }
  }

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
        Column(modifier = Modifier.weight(1f)) {
          Text("Account Deletion Requests", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Verify & process erasure requests (Firebase Firestore)", color = TextSecondaryDark, fontSize = 11.sp)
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

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        label = { Text("Search email, username or reason...") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondaryDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )
    }

    item {
      LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        item {
          FilterChip(
            selected = statusFilter == null,
            onClick = { statusFilter = null },
            label = { Text("All (${requests.size})", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
        }
        item {
          FilterChip(
            selected = statusFilter == "PENDING_REVIEW",
            onClick = { statusFilter = if (statusFilter == "PENDING_REVIEW") null else "PENDING_REVIEW" },
            label = { Text("Pending", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
        }
        item {
          FilterChip(
            selected = statusFilter == "APPROVED",
            onClick = { statusFilter = if (statusFilter == "APPROVED") null else "APPROVED" },
            label = { Text("Approved", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = OrangeWarning, selectedLabelColor = BlackMain)
          )
        }
        item {
          FilterChip(
            selected = statusFilter == "COMPLETED",
            onClick = { statusFilter = if (statusFilter == "COMPLETED") null else "COMPLETED" },
            label = { Text("Completed", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenStock, selectedLabelColor = Color.White)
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

    if (filteredDeletions.isEmpty()) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("No account deletion requests match this filter", color = TextSecondaryDark, fontSize = 13.sp)
        }
      }
    } else {
      items(filteredDeletions, key = { it.id }) { req ->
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
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
                  ) {
                    Text("Approve Request", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                  }
                }

                Button(
                  onClick = { requestToConfirmPurge = req },
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                  shape = RoundedCornerShape(6.dp),
                  colors = ButtonDefaults.buttonColors(
                    containerColor = RedDiscount,
                    contentColor = Color.White
                  )
                ) {
                  Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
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
