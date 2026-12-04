package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AccountDeletionRequest
import com.example.data.model.CustomerOrder
import com.example.data.model.ReturnExchangeRequest
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * Comprehensive Return & Exchange Policy Modal with:
 * 1. Detailed policy terms (7-day timeline, conditions, damaged goods, refund/replacement rules)
 * 2. Interactive request submission form
 * 3. Real-time list of customer's submitted requests and status
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReturnExchangePolicyDialog(
  orders: List<CustomerOrder>,
  userRequests: List<ReturnExchangeRequest>,
  customerDefaultName: String,
  customerDefaultPhone: String,
  customerDefaultEmail: String,
  onDismiss: () -> Unit,
  onSubmitRequest: (
    orderNumber: String,
    customerName: String,
    customerPhone: String,
    customerEmail: String,
    requestType: String,
    reason: String,
    details: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
  ) -> Unit
) {
  var selectedTab by remember { mutableStateOf(0) } // 0: Policy, 1: Submit Request, 2: My Requests

  // Form State
  var selectedOrderNumber by remember { mutableStateOf(orders.firstOrNull()?.orderNumber ?: "") }
  var customOrderNumber by remember { mutableStateOf("") }
  var customerName by remember { mutableStateOf(customerDefaultName) }
  var customerPhone by remember { mutableStateOf(customerDefaultPhone) }
  var customerEmail by remember { mutableStateOf(customerDefaultEmail) }
  var requestType by remember { mutableStateOf("EXCHANGE") } // EXCHANGE or RETURN
  var selectedReason by remember { mutableStateOf("Damaged / Defective Item Received") }
  var customDetails by remember { mutableStateOf("") }
  var submissionSuccess by remember { mutableStateOf(false) }
  var isSubmitting by remember { mutableStateOf(false) }
  var formError by remember { mutableStateOf<String?>(null) }

  val reasonsList = listOf(
    "Damaged / Defective Item Received",
    "Incorrect Size Sent",
    "Incorrect Color or Design Sent",
    "Different from Display Picture",
    "Fabric / Stitching Quality Issue",
    "Changed Mind / Sizing Adjustment"
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    title = {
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
          Text(
            text = "Return & Exchange",
            color = PureBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMutedLight)
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        // Tab Selector
        TabRow(
          selectedTabIndex = selectedTab,
          containerColor = LightSurfaceVariant,
          contentColor = GoldDark,
          modifier = Modifier.clip(RoundedCornerShape(8.dp))
        ) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Policy", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("Submit Form", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
          )
          Tab(
            selected = selectedTab == 2,
            onClick = { selectedTab = 2 },
            text = {
              Text(
                "My Requests (${userRequests.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
              )
            }
          )
        }

        when (selectedTab) {
          0 -> {
            // Detailed Policy Explanation
            LazyColumn(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              item {
                PolicyPointCard(
                  number = "1",
                  title = "7-Day Replacement Guarantee",
                  description = "All products purchased from Arshad Collection are eligible for exchange or replacement within 7 calendar days from the date of confirmed delivery across Pakistan."
                )
              }
              item {
                PolicyPointCard(
                  number = "2",
                  title = "Eligibility & Item Condition",
                  description = "To be eligible, items must be unused, unworn, unwashed, and in their original packaging with all brand tags and invoices intact. Sizing adjustments for Eastern wear are gladly supported."
                )
              }
              item {
                PolicyPointCard(
                  number = "3",
                  title = "Damaged or Incorrect Items",
                  description = "If you receive a damaged product, defective stitching, or an incorrect item, Arshad Collection will bear 100% of the courier replacement shipping fees nationwide. Please inspect the parcel promptly."
                )
              }
              item {
                PolicyPointCard(
                  number = "4",
                  title = "Exchange Procedure",
                  description = "Submit your request via the form in this app or message our official WhatsApp support at 03413399629 with photos of the item. Our team approves requests within 24 hours and dispatches your replacement via TCS or Leopard courier."
                )
              }
              item {
                PolicyPointCard(
                  number = "5",
                  title = "Refund Rules",
                  description = "In the rare event that a replacement article is completely out of stock or unavailable, a full refund will be disbursed to your JazzCash, EasyPaisa, or Direct Bank account within 3 working days."
                )
              }
            }
          }
          1 -> {
            // Request Submission Form
            if (submissionSuccess) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                contentAlignment = Alignment.Center
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = GreenStock,
                    modifier = Modifier.size(54.dp)
                  )
                  Text(
                    "Request Submitted Successfully!",
                    color = PureBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                  )
                  Text(
                    "Our customer care team has received your request and will review it within 24 hours. You can track status under 'My Requests'.",
                    color = TextSecondaryLight,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                  )
                  Button(
                    onClick = {
                      submissionSuccess = false
                      selectedTab = 2
                    },
                    colors = ButtonDefaults.buttonColors(
                      containerColor = GoldPrimary,
                      contentColor = PureBlack
                    )
                  ) {
                    Text("View My Requests", fontWeight = FontWeight.Bold)
                  }
                }
              }
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                item {
                  Text(
                    "Submit Return / Exchange Request",
                    color = GoldDark,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                  )
                }

                // Request Type Selector (Exchange vs Return)
                item {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    FilterChip(
                      selected = requestType == "EXCHANGE",
                      onClick = { requestType = "EXCHANGE" },
                      label = { Text("Exchange (Replacement)") },
                      colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GoldPrimary,
                        selectedLabelColor = PureBlack,
                        containerColor = LightSurfaceVariant,
                        labelColor = PureBlack
                      ),
                      modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                      selected = requestType == "RETURN",
                      onClick = { requestType = "RETURN" },
                      label = { Text("Return (Refund)") },
                      colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GoldPrimary,
                        selectedLabelColor = PureBlack,
                        containerColor = LightSurfaceVariant,
                        labelColor = PureBlack
                      ),
                      modifier = Modifier.weight(1f)
                    )
                  }
                }

                // Order Selection
                item {
                  if (orders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      Text("Select Order", color = TextSecondaryLight, fontSize = 12.sp)
                      orders.take(4).forEach { ord ->
                        Row(
                          modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedOrderNumber == ord.orderNumber) LightGoldTint else LightSurfaceVariant)
                            .border(1.dp, if (selectedOrderNumber == ord.orderNumber) GoldPrimary else LightCardBorder, RoundedCornerShape(8.dp))
                            .clickable {
                              selectedOrderNumber = ord.orderNumber
                              customOrderNumber = ord.orderNumber
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                          horizontalArrangement = Arrangement.SpaceBetween,
                          verticalAlignment = Alignment.CenterVertically
                        ) {
                          Column {
                            Text(ord.orderNumber, color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("${ord.items.size} item(s) • Total: Rs. ${ord.total.toInt()}", color = TextSecondaryLight, fontSize = 11.sp)
                          }
                          RadioButton(
                            selected = selectedOrderNumber == ord.orderNumber,
                            onClick = {
                              selectedOrderNumber = ord.orderNumber
                              customOrderNumber = ord.orderNumber
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = GoldPrimary)
                          )
                        }
                      }
                    }
                  } else {
                    OutlinedTextField(
                      value = customOrderNumber,
                      onValueChange = { customOrderNumber = it },
                      label = { Text("Order Number (e.g. AC-ORD-12345)") },
                      modifier = Modifier.fillMaxWidth()
                    )
                  }
                }

                // Customer Contact Inputs
                item {
                  OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Your Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                  )
                }

                item {
                  OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("Phone / WhatsApp (e.g. 03413399629)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                  )
                }

                item {
                  OutlinedTextField(
                    value = customerEmail,
                    onValueChange = { customerEmail = it },
                    label = { Text("Email Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                  )
                }

                // Reason Selection
                item {
                  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Reason for Request", color = TextSecondaryLight, fontSize = 12.sp)
                    reasonsList.forEach { reason ->
                      Row(
                        modifier = Modifier
                          .fillMaxWidth()
                          .clip(RoundedCornerShape(6.dp))
                          .clickable { selectedReason = reason }
                          .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        RadioButton(
                          selected = selectedReason == reason,
                          onClick = { selectedReason = reason },
                          colors = RadioButtonDefaults.colors(selectedColor = GoldPrimary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(reason, color = PureBlack, fontSize = 12.sp)
                      }
                    }
                  }
                }

                // Details
                item {
                  OutlinedTextField(
                    value = customDetails,
                    onValueChange = { customDetails = it },
                    label = { Text("Additional Details / Product Name & Size") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                  )
                }

                if (formError != null) {
                  item {
                    Text(
                      text = formError!!,
                      color = RedDiscount,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.SemiBold
                    )
                  }
                }

                item {
                  Button(
                    onClick = {
                      val finalOrderNumber = selectedOrderNumber.ifBlank { customOrderNumber }
                      if (finalOrderNumber.isBlank()) {
                        formError = "Please select or enter an Order Number."
                        return@Button
                      }
                      if (customerName.isBlank() || customerPhone.isBlank()) {
                        formError = "Please enter your name and phone number."
                        return@Button
                      }
                      formError = null
                      isSubmitting = true
                      onSubmitRequest(
                        finalOrderNumber,
                        customerName,
                        customerPhone,
                        customerEmail,
                        requestType,
                        selectedReason,
                        customDetails,
                        {
                          isSubmitting = false
                          submissionSuccess = true
                        },
                        { err ->
                          isSubmitting = false
                          formError = err.ifBlank { "Failed to submit request. Please try again." }
                        }
                      )
                    },
                    enabled = !isSubmitting,
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                      containerColor = GoldPrimary,
                      contentColor = PureBlack
                    ),
                    shape = RoundedCornerShape(8.dp)
                  ) {
                    if (isSubmitting) {
                      CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = PureBlack,
                        strokeWidth = 2.dp
                      )
                      Spacer(modifier = Modifier.width(8.dp))
                      Text("Submitting...", fontWeight = FontWeight.Bold)
                    } else {
                      Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(8.dp))
                      Text("Submit Request for Review", fontWeight = FontWeight.Bold)
                    }
                  }
                }
              }
            }
          }
          2 -> {
            // Customer's Submitted Requests
            if (userRequests.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(32.dp),
                contentAlignment = Alignment.Center
              ) {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AssignmentReturn,
                    contentDescription = null,
                    tint = TextMutedLight,
                    modifier = Modifier.size(42.dp)
                  )
                  Text("No Requests Submitted", color = PureBlack, fontWeight = FontWeight.Bold)
                  Text(
                    "You haven't submitted any return or exchange requests yet.",
                    color = TextSecondaryLight,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                  )
                }
              }
            } else {
              val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }
              LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                items(userRequests, key = { it.id }) { req ->
                  Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
                  ) {
                    Column(
                      modifier = Modifier.padding(12.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        Text(
                          "Order #${req.orderNumber}",
                          fontWeight = FontWeight.Bold,
                          color = PureBlack,
                          fontSize = 13.sp
                        )
                        StatusBadge(req.status)
                      }
                      Text(
                        "${req.requestType} • ${req.reason}",
                        color = GoldDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                      )
                      if (req.details.isNotBlank()) {
                        Text(req.details, color = TextSecondaryLight, fontSize = 11.sp)
                      }
                      if (req.adminNotes.isNotBlank()) {
                        Surface(
                          color = LightGoldTint,
                          shape = RoundedCornerShape(4.dp),
                          modifier = Modifier.fillMaxWidth()
                        ) {
                          Text(
                            "Admin Note: ${req.adminNotes}",
                            color = GoldDark,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(6.dp)
                          )
                        }
                      }
                      Text(
                        "Submitted on ${dateFormatter.format(Date(req.createdAt))}",
                        color = TextMutedLight,
                        fontSize = 10.sp
                      )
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
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(
          containerColor = GoldPrimary,
          contentColor = PureBlack
        )
      ) {
        Text("Close", fontWeight = FontWeight.Bold)
      }
    }
  )
}

/**
 * Dedicated Privacy Policy Dialog detailing:
 * - Data collection practices
 * - Usage, security, role-based backend verification
 * - Sharing exclusively with courier delivery partners
 * - Customer rights and statutory records retention
 */
@Composable
fun PrivacyPolicyDialog(
  onDismiss: () -> Unit
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    title = {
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
          Text("Privacy Policy", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMutedLight)
        }
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        item {
          Text(
            "Arshad Collection™ Privacy Commitment",
            color = PureBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            "Your privacy and trust are paramount to Arshad Ahmed and the Arshad Collection team. This policy explains transparently how your personal and transactional information is collected, safeguarded, and processed.",
            color = TextSecondaryLight,
            fontSize = 12.sp,
            lineHeight = 17.sp
          )
        }

        item {
          PolicyPointCard(
            number = "1",
            title = "Information We Collect",
            description = "We collect information you explicitly provide: Full Name, Delivery Address, City, Postal Code, Mobile Phone Number (for courier SMS updates), Email Address, and Order Histories. For authenticated accounts, credentials are cryptographically protected."
          )
        }

        item {
          PolicyPointCard(
            number = "2",
            title = "Purpose & Usage of Data",
            description = "Your information is used strictly to process orders, generate Cash on Delivery (COD) booking slips, schedule courier dispatches, send delivery notifications, and provide WhatsApp customer support."
          )
        }

        item {
          PolicyPointCard(
            number = "3",
            title = "Data Security & Password Hashing",
            description = "All transmissions use secure HTTPS/TLS encryption. Account passwords are never stored in plaintext — they are hashed using salted SHA-256 with unique cryptographic salts. Administrative privileges are enforced through strict backend role verification."
          )
        }

        item {
          PolicyPointCard(
            number = "4",
            title = "Third-Party Courier Sharing",
            description = "We only share necessary delivery information (recipient name, address, contact phone, parcel value) with licensed nationwide logistics companies (such as TCS Express, Leopard Courier, and Trax). We never sell, rent, or lease your personal data to marketing third parties or advertising brokers."
          )
        }

        item {
          PolicyPointCard(
            number = "5",
            title = "Customer Rights & Data Access",
            description = "Under our data protection charter, you have the right to inspect your stored information, request corrections, export past order receipts, and submit an Account Deletion Request at any time through the Account Settings screen."
          )
        }

        item {
          PolicyPointCard(
            number = "6",
            title = "Statutory Record Retention",
            description = "When an account deletion request is processed, all login credentials, marketing profiles, and personal preferences are permanently erased. Finalized accounting records and invoice ledgers are retained solely to comply with Pakistani tax, corporate, and mercantile commercial auditing laws."
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(
          containerColor = GoldPrimary,
          contentColor = PureBlack
        )
      ) {
        Text("Understood", fontWeight = FontWeight.Bold)
      }
    }
  )
}

/**
 * Account Deletion Modal with clear warnings, legal explanation, and request submission
 */
@Composable
fun AccountDeletionDialog(
  userEmail: String,
  onDismiss: () -> Unit,
  onConfirmDeletion: (reason: String) -> Unit
) {
  var reasonText by remember { mutableStateOf("") }
  var confirmedChecked by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    modifier = Modifier
      .fillMaxWidth(0.92f)
      .widthIn(max = 520.dp),
    properties = DialogProperties(usePlatformDefaultWidth = false),
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = RedDiscount)
        Text("Delete My Account", color = RedDiscount, fontWeight = FontWeight.Bold, fontSize = 18.sp)
      }
    },
    text = {
      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
      ) {
        item {
          Text(
            "Are you sure you want to request deletion of your account ($userEmail)?",
            color = PureBlack,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
          )
        }

        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
            border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount.copy(alpha = 0.4f))
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("What will happen:", color = RedDiscount, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              Text("• Your login credentials and customer profile will be permanently erased upon review.", color = TextSecondaryLight, fontSize = 11.sp)
              Text("• Your deletion request will be submitted to the Arshad Collection management team with status 'Pending Review'.", color = TextSecondaryLight, fontSize = 11.sp)
              Text("• Statutory Retention: Completed order receipts and tax audit ledgers are archived as required by commercial law.", color = TextMutedLight, fontSize = 10.sp)
            }
          }
        }

        item {
          OutlinedTextField(
            value = reasonText,
            onValueChange = { reasonText = it },
            label = { Text("Reason for deletion (Optional)") },
            placeholder = { Text("e.g. No longer shopping, duplicate account") },
            modifier = Modifier
              .fillMaxWidth()
              .defaultMinSize(minHeight = 96.dp),
            maxLines = 4
          )
        }

        item {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .fillMaxWidth()
              .clickable { confirmedChecked = !confirmedChecked }
          ) {
            Checkbox(
              checked = confirmedChecked,
              onCheckedChange = { confirmedChecked = it },
              colors = CheckboxDefaults.colors(checkedColor = RedDiscount)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              "I understand the consequences and confirm my deletion request.",
              color = PureBlack,
              fontSize = 11.sp
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (confirmedChecked) {
            onConfirmDeletion(reasonText)
          }
        },
        enabled = confirmedChecked,
        colors = ButtonDefaults.buttonColors(
          containerColor = RedDiscount,
          contentColor = Color.White,
          disabledContainerColor = LightSurfaceVariant
        )
      ) {
        Text("Submit Deletion Request", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      OutlinedButton(
        onClick = onDismiss,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureBlack),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
      ) {
        Text("Cancel")
      }
    }
  )
}

/**
 * Status banner showing the customer's account deletion request progress
 */
@Composable
fun AccountDeletionStatusBanner(
  request: AccountDeletionRequest,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = when (request.status) {
        "COMPLETED" -> Color(0xFFECFDF5)
        "APPROVED" -> LightGoldTint
        else -> Color(0xFFFFF7ED)
      }
    ),
    border = androidx.compose.foundation.BorderStroke(
      1.dp,
      when (request.status) {
        "COMPLETED" -> GreenStock
        "APPROVED" -> GoldPrimary
        else -> OrangeWarning
      }
    ),
    shape = RoundedCornerShape(10.dp)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Icon(
        imageVector = when (request.status) {
          "COMPLETED" -> Icons.Default.CheckCircle
          "APPROVED" -> Icons.Default.Verified
          else -> Icons.Default.HourglassTop
        },
        contentDescription = null,
        tint = when (request.status) {
          "COMPLETED" -> Color(0xFF065F46)
          "APPROVED" -> GoldDark
          else -> OrangeWarning
        },
        modifier = Modifier.size(24.dp)
      )

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = when (request.status) {
            "COMPLETED" -> "Account Deletion Completed"
            "APPROVED" -> "Deletion Approved • Purge Scheduled"
            else -> "Deletion Request: Pending Review"
          },
          fontWeight = FontWeight.Bold,
          color = PureBlack,
          fontSize = 13.sp
        )
        Text(
          text = when (request.status) {
            "COMPLETED" -> "Your account credentials have been securely purged. Invoices archived legally."
            "APPROVED" -> "The Arshad Collection team has verified and approved your request."
            else -> "Your request is being reviewed by the Arshad Collection verification team."
          },
          color = TextSecondaryLight,
          fontSize = 11.sp
        )
      }
    }
  }
}

/**
 * Change User Password Dialog
 */
@Composable
fun ChangePasswordDialog(
  onDismiss: () -> Unit,
  onChangePassword: (oldPass: String, newPass: String) -> Unit
) {
  var oldPassword by remember { mutableStateOf("") }
  var newPassword by remember { mutableStateOf("") }
  var confirmPassword by remember { mutableStateOf("") }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = PureWhite,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(Icons.Default.LockReset, contentDescription = null, tint = GoldPrimary)
        Text("Change Password", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 18.sp)
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = oldPassword,
          onValueChange = { oldPassword = it },
          label = { Text("Current Password") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = newPassword,
          onValueChange = { newPassword = it },
          label = { Text("New Password (min 8 chars)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = confirmPassword,
          onValueChange = { confirmPassword = it },
          label = { Text("Confirm New Password") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        if (errorMsg != null) {
          Text(errorMsg!!, color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (oldPassword.isBlank()) {
            errorMsg = "Please enter current password."
            return@Button
          }
          if (newPassword.length < 8) {
            errorMsg = "New password must be at least 8 characters."
            return@Button
          }
          if (newPassword != confirmPassword) {
            errorMsg = "New passwords do not match."
            return@Button
          }
          errorMsg = null
          onChangePassword(oldPassword, newPassword)
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
      ) {
        Text("Update Password", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      OutlinedButton(
        onClick = onDismiss,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureBlack),
        border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder)
      ) {
        Text("Cancel")
      }
    }
  )
}

@Composable
fun PolicyPointCard(
  number: String,
  title: String,
  description: String
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = LightSurfaceVariant),
    border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Surface(
        color = LightGoldTint,
        shape = RoundedCornerShape(6.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f)),
        modifier = Modifier.size(24.dp)
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(number, color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(description, color = TextSecondaryLight, fontSize = 12.sp, lineHeight = 17.sp)
      }
    }
  }
}

@Composable
fun StatusBadge(status: String) {
  val (color, bgColor, text) = when (status.uppercase()) {
    "APPROVED" -> Triple(Color(0xFF065F46), Color(0xFFECFDF5), "Approved")
    "COMPLETED" -> Triple(Color(0xFF065F46), Color(0xFFECFDF5), "Completed")
    "REJECTED" -> Triple(RedDiscount, Color(0xFFFEF2F2), "Rejected")
    else -> Triple(GoldDark, LightGoldTint, "Pending Review")
  }

  Surface(
    color = bgColor,
    shape = RoundedCornerShape(4.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.6f))
  ) {
    Text(
      text = text,
      color = color,
      fontSize = 10.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
    )
  }
}
