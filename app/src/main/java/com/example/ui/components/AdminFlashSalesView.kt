package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Category
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleCalculator
import com.example.data.model.FlashSaleItem
import com.example.data.model.FlashSaleStatus
import com.example.data.model.Product
import com.example.ui.theme.*
import com.example.util.CurrencyFormatter
import kotlin.math.roundToLong

private enum class AdminFlashSaleFilter(val label: String) {
  ALL("All"),
  ACTIVE("Active"),
  UPCOMING("Upcoming"),
  EXPIRED("Expired"),
  PAUSED("Inactive")
}

@Composable
fun AdminFlashSalesView(
  flashSales: List<FlashSale>,
  allProducts: List<Product>,
  allCategories: List<Category>,
  nowMs: Long,
  onSaveFlashSale: (FlashSale, () -> Unit, (String) -> Unit) -> Unit,
  onToggleActive: (FlashSale, Boolean) -> Unit,
  onDeleteFlashSale: (FlashSale) -> Unit
) {
  var selectedFilter by remember { mutableStateOf(AdminFlashSaleFilter.ALL) }
  var searchQuery by remember { mutableStateOf("") }
  var showFormDialog by remember { mutableStateOf(false) }
  var saleToEdit by remember { mutableStateOf<FlashSale?>(null) }
  var saleToDelete by remember { mutableStateOf<FlashSale?>(null) }
  val listState = rememberLazyListState()

  LaunchedEffect(selectedFilter) {
    listState.scrollToItem(0)
  }

  val counts = remember(flashSales, nowMs) {
    val active = flashSales.count { it.statusAt(nowMs) == FlashSaleStatus.ACTIVE }
    val upcoming = flashSales.count { it.statusAt(nowMs) == FlashSaleStatus.UPCOMING }
    val expired = flashSales.count { it.statusAt(nowMs) == FlashSaleStatus.EXPIRED }
    val paused = flashSales.count { it.statusAt(nowMs) == FlashSaleStatus.PAUSED }
    mapOf(
      AdminFlashSaleFilter.ALL to flashSales.size,
      AdminFlashSaleFilter.ACTIVE to active,
      AdminFlashSaleFilter.UPCOMING to upcoming,
      AdminFlashSaleFilter.EXPIRED to expired,
      AdminFlashSaleFilter.PAUSED to paused
    )
  }

  val filteredSales = remember(flashSales, selectedFilter, searchQuery, nowMs) {
    flashSales
      .filter { sale ->
        val status = sale.statusAt(nowMs)
        val matchesStatus = when (selectedFilter) {
          AdminFlashSaleFilter.ALL -> true
          AdminFlashSaleFilter.ACTIVE -> status == FlashSaleStatus.ACTIVE
          AdminFlashSaleFilter.UPCOMING -> status == FlashSaleStatus.UPCOMING
          AdminFlashSaleFilter.EXPIRED -> status == FlashSaleStatus.EXPIRED
          AdminFlashSaleFilter.PAUSED -> status == FlashSaleStatus.PAUSED
        }
        val matchesQuery = searchQuery.isBlank() ||
          sale.title.contains(searchQuery, ignoreCase = true) ||
          sale.items.any { it.productName.contains(searchQuery, ignoreCase = true) }
        matchesStatus && matchesQuery
      }
      .sortedWith(
        compareBy<FlashSale> {
          when (it.statusAt(nowMs)) {
            FlashSaleStatus.ACTIVE -> 0
            FlashSaleStatus.UPCOMING -> 1
            FlashSaleStatus.PAUSED -> 2
            FlashSaleStatus.EXPIRED -> 3
          }
        }.thenBy { it.endTimeMs }
      )
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // Top Header Bar
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Icon(
            imageVector = Icons.Default.FlashOn,
            contentDescription = null,
            tint = GoldPrimary,
            modifier = Modifier.size(20.dp)
          )
          Text(
            text = "Flash Sales (${flashSales.size})",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
          )
        }
        Text(
          text = "${counts[AdminFlashSaleFilter.ACTIVE] ?: 0} Active • ${counts[AdminFlashSaleFilter.UPCOMING] ?: 0} Upcoming • ${counts[AdminFlashSaleFilter.EXPIRED] ?: 0} Expired",
          color = TextSecondaryDark,
          fontSize = 11.sp
        )
      }

      Button(
        onClick = {
          saleToEdit = null
          showFormDialog = true
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
          .height(44.dp)
          .testTag("admin_flash_sales_create_button")
      ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("New Flash Sale", fontWeight = FontWeight.Bold, fontSize = 13.sp)
      }
    }

    // Search Input
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("Search campaigns or discounted products...", color = TextMutedDark, fontSize = 13.sp) },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { searchQuery = "" }) {
            Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondaryDark)
          }
        }
      },
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("admin_flash_sale_search_input"),
      shape = RoundedCornerShape(10.dp),
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = GoldPrimary,
        unfocusedBorderColor = BlackCardBorder,
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = BlackCard,
        unfocusedContainerColor = BlackCard
      )
    )

    // Filter Chips Row (All, Active, Upcoming, Expired, Inactive)
    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth()
    ) {
      items(AdminFlashSaleFilter.values().toList()) { filter ->
        val isSelected = selectedFilter == filter
        val count = counts[filter] ?: 0
        FilterChip(
          selected = isSelected,
          onClick = { selectedFilter = filter },
          label = {
            Text(
              text = "${filter.label} ($count)",
              fontSize = 12.sp,
              fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = GoldPrimary,
            selectedLabelColor = BlackMain,
            containerColor = BlackCard,
            labelColor = Color.White
          ),
          border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = isSelected,
            borderColor = BlackCardBorder,
            selectedBorderColor = GoldPrimary
          ),
          modifier = Modifier.testTag("admin_flash_sale_filter_${filter.name.lowercase()}")
        )
      }
    }

    // Flash Sales List
    if (filteredSales.isEmpty()) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = BorderStroke(1.dp, BlackCardBorder),
        shape = RoundedCornerShape(14.dp)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Icon(
            imageVector = Icons.Default.FlashOff,
            contentDescription = null,
            tint = GoldPrimary.copy(alpha = 0.7f),
            modifier = Modifier.size(40.dp)
          )
          Text(
            text = if (flashSales.isEmpty()) "No Flash Sales Configured" else "No ${selectedFilter.label} Flash Sales",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
          )
          Text(
            text = "Create a timed Flash Sale campaign to feature discounted products with a live countdown on the store homepage.",
            color = TextSecondaryDark,
            fontSize = 12.sp
          )
          Button(
            onClick = {
              saleToEdit = null
              showFormDialog = true
            },
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Create Flash Sale", fontWeight = FontWeight.Bold)
          }
        }
      }
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
      ) {
        items(filteredSales, key = { "${it.id}_${it.remoteId}" }) { sale ->
          AdminFlashSaleCard(
            sale = sale,
            allProducts = allProducts,
            nowMs = nowMs,
            onToggleActive = { active -> onToggleActive(sale, active) },
            onEdit = {
              saleToEdit = sale
              showFormDialog = true
            },
            onRestartPlus24h = {
              val restarted = sale.copy(
                startTimeMs = nowMs - 60_000L,
                endTimeMs = nowMs + 24L * 3600L * 1000L,
                isManuallyActive = true
              )
              onSaveFlashSale(restarted, {}, {})
            },
            onDelete = { saleToDelete = sale }
          )
        }
      }
    }
  }

  // Create / Edit Flash Sale Dialog
  if (showFormDialog) {
    FlashSaleFormDialog(
      existingSale = saleToEdit,
      allProducts = allProducts,
      allCategories = allCategories,
      onDismiss = { showFormDialog = false },
      onSave = { sale, onSuccess, onError ->
        onSaveFlashSale(sale, {
          showFormDialog = false
          onSuccess()
        }, onError)
      }
    )
  }

  // Delete Confirmation Dialog
  saleToDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { saleToDelete = null },
      containerColor = BlackSurface,
      title = {
        Text("Delete Flash Sale?", color = Color.White, fontWeight = FontWeight.Bold)
      },
      text = {
        Text(
          "Delete \"${target.title}\" (${target.items.size} products)? Products will immediately return to their regular catalog prices.",
          color = TextSecondaryDark
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteFlashSale(target)
            saleToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White),
          modifier = Modifier.testTag("admin_flash_sale_confirm_delete")
        ) {
          Text("Delete", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { saleToDelete = null }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }
}

@Composable
private fun AdminFlashSaleCard(
  sale: FlashSale,
  allProducts: List<Product>,
  nowMs: Long,
  onToggleActive: (Boolean) -> Unit,
  onEdit: () -> Unit,
  onRestartPlus24h: () -> Unit,
  onDelete: () -> Unit
) {
  val status = sale.statusAt(nowMs)
  val (statusBg, statusFg) = when (status) {
    FlashSaleStatus.ACTIVE -> GreenStock.copy(alpha = 0.16f) to GreenStock
    FlashSaleStatus.UPCOMING -> GoldPrimary.copy(alpha = 0.16f) to GoldPrimary
    FlashSaleStatus.PAUSED -> OrangeWarning.copy(alpha = 0.16f) to OrangeWarning
    FlashSaleStatus.EXPIRED -> RedDiscount.copy(alpha = 0.16f) to RedDiscount
  }

  val countdownText = when (status) {
    FlashSaleStatus.ACTIVE -> "Ends in ${FlashSaleCalculator.formatCountdownBadge(sale.remainingSecondsAt(nowMs))}"
    FlashSaleStatus.UPCOMING -> "Starts in ${FlashSaleCalculator.formatCountdownBadge(sale.startsInSecondsAt(nowMs))}"
    FlashSaleStatus.PAUSED -> "Paused manually"
    FlashSaleStatus.EXPIRED -> "Expired on ${FlashSaleCalculator.formatDateTimeShort(sale.endTimeMs)}"
  }

  val productLookup = remember(allProducts) { allProducts.associateBy { it.id } }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("admin_flash_sale_card_${sale.id}"),
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = BorderStroke(
      1.dp,
      if (status == FlashSaleStatus.ACTIVE) GoldPrimary.copy(alpha = 0.6f) else BlackCardBorder
    ),
    shape = RoundedCornerShape(14.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Title Row + Active Switch
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = sale.title,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Surface(
              color = statusBg,
              shape = RoundedCornerShape(6.dp),
              border = BorderStroke(1.dp, statusFg.copy(alpha = 0.5f))
            ) {
              Text(
                text = status.displayName.uppercase(),
                color = statusFg,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
              )
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Timer,
              contentDescription = null,
              tint = statusFg,
              modifier = Modifier.size(14.dp)
            )
            Text(
              text = countdownText,
              color = statusFg,
              fontSize = 12.sp,
              fontWeight = FontWeight.SemiBold
            )
          }
        }

        if (status != FlashSaleStatus.EXPIRED) {
          Column(horizontalAlignment = Alignment.End) {
            Switch(
              checked = sale.isManuallyActive,
              onCheckedChange = onToggleActive,
              modifier = Modifier.testTag("admin_flash_sale_toggle_${sale.id}"),
              colors = SwitchDefaults.colors(
                checkedThumbColor = BlackMain,
                checkedTrackColor = GoldPrimary,
                uncheckedThumbColor = TextSecondaryDark,
                uncheckedTrackColor = BlackSurface
              )
            )
            Text(
              text = if (sale.isManuallyActive) "Active" else "Off",
              fontSize = 10.sp,
              color = if (sale.isManuallyActive) GoldPrimary else TextMutedDark
            )
          }
        } else {
          Surface(
            color = RedDiscount.copy(alpha = 0.14f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.45f)),
            modifier = Modifier.testTag("admin_flash_sale_expired_badge_${sale.id}")
          ) {
            Text(
              text = "Expired",
              color = RedDiscount,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
          }
        }
      }

      // Schedule Window Box
      Surface(
        color = BlackSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, BlackCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("START", color = TextMutedDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(
              text = FlashSaleCalculator.formatDateTimeShort(sale.startTimeMs),
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Medium
            )
          }
          Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text("END", color = TextMutedDark, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(
              text = FlashSaleCalculator.formatDateTimeShort(sale.endTimeMs),
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Medium
            )
          }
        }
      }

      // Products in this Flash Sale
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          text = "Products Included (${sale.items.size})",
          color = GoldPrimary,
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold
        )
        sale.items.take(4).forEach { item ->
          val liveProduct = productLookup[item.productId]
          val imgSource = liveProduct?.images?.firstOrNull().orEmpty().ifBlank { item.productImage }
          val title = liveProduct?.name?.ifBlank { item.productName } ?: item.productName
          val origPrice = liveProduct?.price ?: item.originalPrice

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(BlackSurfaceVariant.copy(alpha = 0.65f))
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            ProductImageView(
              imageSource = imgSource,
              contentDescription = title,
              modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(6.dp)),
              contentScale = ContentScale.Crop
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = title.ifBlank { "Product #${item.productId}" },
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = CurrencyFormatter.format(item.salePrice),
                  color = GoldPrimary,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold
                )
                Text(
                  text = CurrencyFormatter.format(origPrice),
                  color = TextMutedDark,
                  fontSize = 10.sp,
                  textDecoration = TextDecoration.LineThrough
                )
              }
            }
            Surface(
              color = RedDiscount,
              shape = RoundedCornerShape(5.dp)
            ) {
              Text(
                text = "-${item.effectiveDiscountPercent}%",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
              )
            }
          }
        }
        if (sale.items.size > 4) {
          Text(
            text = "+${sale.items.size - 4} more products (tap Edit to view all)",
            color = TextSecondaryDark,
            fontSize = 11.sp
          )
        }
      }

      // Action Buttons
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedButton(
          onClick = onEdit,
          modifier = Modifier
            .weight(1f)
            .height(40.dp)
            .testTag("admin_flash_sale_edit_${sale.id}"),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, GoldPrimary),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary)
        ) {
          Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(modifier = Modifier.width(5.dp))
          Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        if (status == FlashSaleStatus.EXPIRED) {
          OutlinedButton(
            onClick = onRestartPlus24h,
            modifier = Modifier
              .weight(1f)
              .height(40.dp)
              .testTag("admin_flash_sale_restart_${sale.id}"),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, GreenStock),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GreenStock)
          ) {
            Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("+24h", fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }

        OutlinedButton(
          onClick = onDelete,
          modifier = Modifier
            .height(40.dp)
            .testTag("admin_flash_sale_delete_${sale.id}"),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, RedDiscount.copy(alpha = 0.7f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDiscount)
        ) {
          Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlashSaleFormDialog(
  existingSale: FlashSale?,
  allProducts: List<Product>,
  allCategories: List<Category>,
  onDismiss: () -> Unit,
  onSave: (FlashSale, () -> Unit, (String) -> Unit) -> Unit
) {
  val now = remember { System.currentTimeMillis() }
  var title by remember { mutableStateOf(existingSale?.title ?: "Flash Sale") }
  var startTimeMs by remember { mutableStateOf(existingSale?.startTimeMs ?: now) }
  var endTimeMs by remember { mutableStateOf(existingSale?.endTimeMs ?: (now + 24L * 3600L * 1000L)) }
  var isManuallyActive by remember { mutableStateOf(existingSale?.isManuallyActive ?: true) }
  var selectedItems by remember { mutableStateOf(existingSale?.items ?: emptyList()) }
  var errorMsg by remember { mutableStateOf<String?>(null) }

  var showProductPicker by remember { mutableStateOf(false) }

  fun submitFlashSale() {
    when {
      title.isBlank() -> errorMsg = "Please enter a Flash Sale campaign title."
      endTimeMs <= startTimeMs -> errorMsg = "End date & time must be after Start date & time."
      selectedItems.isEmpty() -> errorMsg = "Please select at least one product for this Flash Sale."
      selectedItems.any { it.salePrice <= 0.0 || it.salePrice >= it.originalPrice } ->
        errorMsg = "Every product's sale price must be greater than 0 and lower than its original price."
      else -> {
        errorMsg = null
        val payload = FlashSale(
          id = existingSale?.id ?: 0L,
          remoteId = existingSale?.remoteId ?: "",
          title = title.trim(),
          startTimeMs = startTimeMs,
          endTimeMs = endTimeMs,
          isManuallyActive = isManuallyActive,
          items = selectedItems,
          createdAt = existingSale?.createdAt ?: System.currentTimeMillis(),
          updatedAt = System.currentTimeMillis()
        )
        onSave(payload, {}, { err -> errorMsg = err })
      }
    }
  }

  // Material 3 Date & Time Picker dialog state
  var pickStartDate by remember { mutableStateOf(false) }
  var pickEndDate by remember { mutableStateOf(false) }
  var pickStartTime by remember { mutableStateOf(false) }
  var pickEndTime by remember { mutableStateOf(false) }

  // Track raw editable text per product ID so typing stays responsive without cursor jumping
  val discountTexts = remember { mutableStateMapOf<Long, String>() }
  val salePriceTexts = remember { mutableStateMapOf<Long, String>() }

  LaunchedEffect(existingSale?.id) {
    discountTexts.clear()
    salePriceTexts.clear()
    selectedItems.forEach { item ->
      discountTexts[item.productId] = item.effectiveDiscountPercent.toString()
      salePriceTexts[item.productId] = item.salePrice.roundToLong().toString()
    }
  }

  fun syncItemPricing(productId: Long, newDiscount: Int, newSalePrice: Double) {
    selectedItems = selectedItems.map { item ->
      if (item.productId == productId) {
        item.copy(discountPercent = newDiscount, salePrice = newSalePrice)
      } else {
        item
      }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .fillMaxHeight(0.92f),
      shape = RoundedCornerShape(16.dp),
      color = BlackSurface,
      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackMain)
            .padding(horizontal = 16.dp, vertical = 14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Default.FlashOn, contentDescription = null, tint = GoldPrimary)
            Text(
              text = if (existingSale == null) "Create Flash Sale" else "Edit Flash Sale",
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 17.sp
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondaryDark)
          }
        }

        Divider(color = BlackCardBorder)

        // Scrollable Body
        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          // 1. Campaign Title & Manual Activation Switch
          item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = title,
                onValueChange = {
                  title = it
                  errorMsg = null
                },
                label = { Text("Campaign Title", color = TextSecondaryDark) },
                placeholder = { Text("e.g. Weekend Eid Flash Sale", color = TextMutedDark) },
                singleLine = true,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("flash_sale_title_input"),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = GoldPrimary,
                  unfocusedBorderColor = BlackCardBorder,
                  focusedTextColor = Color.White,
                  unfocusedTextColor = Color.White
                )
              )

              val isEndInPast = endTimeMs <= System.currentTimeMillis()
              Surface(
                color = BlackCard,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BlackCardBorder),
                modifier = Modifier.fillMaxWidth()
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Manual Activation",
                      color = Color.White,
                      fontWeight = FontWeight.Bold,
                      fontSize = 13.sp
                    )
                    Text(
                      text = when {
                        isEndInPast -> "Schedule end time is in the past — update End Date/Time to activate"
                        isManuallyActive -> "Will automatically run between Start and End times"
                        else -> "Paused — hidden from customer storefront"
                      },
                      color = if (isEndInPast) RedDiscount else TextSecondaryDark,
                      fontSize = 11.sp
                    )
                  }
                  Switch(
                    checked = isManuallyActive && !isEndInPast,
                    onCheckedChange = { isManuallyActive = it },
                    enabled = !isEndInPast,
                    modifier = Modifier.testTag("flash_sale_manual_active_switch"),
                    colors = SwitchDefaults.colors(
                      checkedThumbColor = BlackMain,
                      checkedTrackColor = GoldPrimary
                    )
                  )
                }
              }
            }
          }

          // 2. Schedule Section (Start Date, Start Time, End Date, End Time + Quick Durations)
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = BlackCard),
              border = BorderStroke(1.dp, BlackCardBorder),
              shape = RoundedCornerShape(12.dp)
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Text(
                  text = "Schedule Window",
                  color = GoldPrimary,
                  fontWeight = FontWeight.Bold,
                  fontSize = 13.sp
                )

                // Start Date & Time Buttons
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  OutlinedButton(
                    onClick = { pickStartDate = true },
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("flash_sale_start_date_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BlackCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                  ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                      Text("Start Date", fontSize = 9.sp, color = TextMutedDark)
                      Text(FlashSaleCalculator.formatDateShort(startTimeMs), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                  }

                  OutlinedButton(
                    onClick = { pickStartTime = true },
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("flash_sale_start_time_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BlackCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                  ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                      Text("Start Time", fontSize = 9.sp, color = TextMutedDark)
                      Text(FlashSaleCalculator.formatTimeShort(startTimeMs), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                  }
                }

                // End Date & Time Buttons
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  OutlinedButton(
                    onClick = { pickEndDate = true },
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("flash_sale_end_date_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BlackCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                  ) {
                    Icon(Icons.Default.Event, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                      Text("End Date", fontSize = 9.sp, color = TextMutedDark)
                      Text(FlashSaleCalculator.formatDateShort(endTimeMs), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                  }

                  OutlinedButton(
                    onClick = { pickEndTime = true },
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("flash_sale_end_time_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BlackCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                  ) {
                    Icon(Icons.Default.AccessTime, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                      Text("End Time", fontSize = 9.sp, color = TextMutedDark)
                      Text(FlashSaleCalculator.formatTimeShort(endTimeMs), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                  }
                }

                // Quick Duration Presets
                LazyRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  val presets = listOf(
                    "Now +6h" to 6L,
                    "Now +12h" to 12L,
                    "Now +24h" to 24L,
                    "Now +48h" to 48L,
                    "Now +7d" to 168L
                  )
                  items(presets) { (label, hrs) ->
                    AssistChip(
                      onClick = {
                        val t = System.currentTimeMillis()
                        startTimeMs = t
                        endTimeMs = t + hrs * 3600L * 1000L
                        errorMsg = null
                      },
                      label = { Text(label, fontSize = 11.sp, color = GoldPrimary) },
                      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
                    )
                  }
                }

                // Live Preview Status Badge
                val previewSale = FlashSale(
                  title = title,
                  startTimeMs = startTimeMs,
                  endTimeMs = endTimeMs,
                  isManuallyActive = isManuallyActive,
                  items = selectedItems
                )
                val previewNow = System.currentTimeMillis()
                val previewStatus = previewSale.statusAt(previewNow)
                Text(
                  text = when (previewStatus) {
                    FlashSaleStatus.ACTIVE -> "Live Preview: Active now • Countdown ${FlashSaleCalculator.formatCountdownBadge(previewSale.remainingSecondsAt(previewNow))}"
                    FlashSaleStatus.UPCOMING -> "Live Preview: Scheduled (Upcoming) • Starts in ${FlashSaleCalculator.formatCountdownBadge(previewSale.startsInSecondsAt(previewNow))}"
                    FlashSaleStatus.PAUSED -> "Live Preview: Inactive (Manually Paused)"
                    FlashSaleStatus.EXPIRED -> "Live Preview: End time is in the past (Expired)"
                  },
                  fontSize = 11.sp,
                  color = GoldLight,
                  fontWeight = FontWeight.Medium
                )
              }
            }
          }

          // 3. Catalog Product Selection Header + Quick Bulk Discount
          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = "Sale Products (${selectedItems.size})",
                  color = GoldPrimary,
                  fontWeight = FontWeight.Bold,
                  fontSize = 14.sp
                )
                Button(
                  onClick = { showProductPicker = true },
                  colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier
                    .height(38.dp)
                    .testTag("flash_sale_pick_products_button")
                ) {
                  Icon(Icons.Default.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Select Products", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
              }

              if (selectedItems.isNotEmpty()) {
                LazyRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  item {
                    Text("Apply % to all:", color = TextSecondaryDark, fontSize = 11.sp)
                  }
                  items(listOf(10, 15, 20, 30, 50)) { pct ->
                    FilterChip(
                      selected = false,
                      onClick = {
                        selectedItems = selectedItems.map { item ->
                          val newSale = FlashSaleCalculator.computeSalePrice(item.originalPrice, pct)
                          discountTexts[item.productId] = pct.toString()
                          salePriceTexts[item.productId] = newSale.roundToLong().toString()
                          item.copy(discountPercent = pct, salePrice = newSale)
                        }
                        errorMsg = null
                      },
                      label = { Text("-$pct%", fontSize = 11.sp, color = Color.White) },
                      colors = FilterChipDefaults.filterChipColors(containerColor = BlackCard),
                      border = FilterChipDefaults.filterChipBorder(enabled = true, selected = false, borderColor = GoldPrimary.copy(alpha = 0.5f))
                    )
                  }
                }
              }
            }
          }

          // 4. Selected Products with Bidirectional Discount % and Sale Price Editors
          if (selectedItems.isEmpty()) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = BlackCard),
                border = BorderStroke(1.dp, BlackCardBorder),
                shape = RoundedCornerShape(10.dp)
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = TextMutedDark)
                  Text(
                    "No products selected yet. Tap \"Select Products\" to choose from your catalog.",
                    color = TextSecondaryDark,
                    fontSize = 12.sp
                  )
                }
              }
            }
          } else {
            items(selectedItems, key = { it.productId }) { item ->
              val discStr = discountTexts[item.productId] ?: item.effectiveDiscountPercent.toString()
              val saleStr = salePriceTexts[item.productId] ?: item.salePrice.roundToLong().toString()

              Card(
                colors = CardDefaults.cardColors(containerColor = BlackCard),
                border = BorderStroke(1.dp, BlackCardBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("flash_sale_item_editor_${item.productId}")
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                  ) {
                    ProductImageView(
                      imageSource = item.productImage,
                      contentDescription = item.productName,
                      modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                      contentScale = ContentScale.Crop
                    )
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = item.productName,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                      )
                      Text(
                        text = "Original: ${CurrencyFormatter.format(item.originalPrice)}",
                        color = TextSecondaryDark,
                        fontSize = 11.sp
                      )
                    }
                    IconButton(
                      onClick = {
                        selectedItems = selectedItems.filterNot { it.productId == item.productId }
                        discountTexts.remove(item.productId)
                        salePriceTexts.remove(item.productId)
                      },
                      modifier = Modifier.size(36.dp)
                    ) {
                      Icon(Icons.Default.DeleteOutline, contentDescription = "Remove product", tint = RedDiscount, modifier = Modifier.size(18.dp))
                    }
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    OutlinedTextField(
                      value = discStr,
                      onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() }.take(2)
                        discountTexts[item.productId] = cleaned
                        val pct = cleaned.toIntOrNull()?.coerceIn(0, 95) ?: 0
                        val computedSale = FlashSaleCalculator.computeSalePrice(item.originalPrice, pct)
                        salePriceTexts[item.productId] = computedSale.roundToLong().toString()
                        syncItemPricing(item.productId, pct, computedSale)
                        errorMsg = null
                      },
                      label = { Text("Discount %", fontSize = 11.sp) },
                      suffix = { Text("%", color = GoldPrimary) },
                      singleLine = true,
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                      modifier = Modifier
                        .weight(0.9f)
                        .testTag("flash_sale_discount_input_${item.productId}"),
                      colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldPrimary,
                        unfocusedBorderColor = BlackCardBorder,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                      )
                    )

                    OutlinedTextField(
                      value = saleStr,
                      onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || it == '.' }
                        salePriceTexts[item.productId] = cleaned
                        val priceVal = cleaned.toDoubleOrNull()
                        if (priceVal != null && priceVal > 0.0 && priceVal < item.originalPrice) {
                          val computedPct = FlashSaleCalculator.computeDiscountPercent(item.originalPrice, priceVal)
                          discountTexts[item.productId] = computedPct.toString()
                          syncItemPricing(item.productId, computedPct, priceVal)
                        }
                        errorMsg = null
                      },
                      label = { Text("Sale Price (PKR)", fontSize = 11.sp) },
                      singleLine = true,
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      modifier = Modifier
                        .weight(1.3f)
                        .testTag("flash_sale_price_input_${item.productId}"),
                      colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GoldPrimary,
                        unfocusedBorderColor = BlackCardBorder,
                        focusedTextColor = GoldPrimary,
                        unfocusedTextColor = GoldPrimary
                      )
                    )
                  }
                }
              }
            }
          }

          // Validation / Sync Error Banner
          if (!errorMsg.isNullOrBlank()) {
            item {
              val msg = errorMsg.orEmpty()
              val isBackendIssue = msg.contains("PGRST205", ignoreCase = true) ||
                msg.contains("PGRST204", ignoreCase = true) ||
                msg.contains("schema cache", ignoreCase = true) ||
                msg.contains("42501", ignoreCase = true)
              Surface(
                color = RedDiscount.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, RedDiscount),
                modifier = Modifier.fillMaxWidth()
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Text(
                    text = msg,
                    color = RedDiscount,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                  )
                  if (isBackendIssue) {
                    Text(
                      text = "Automatic schema recovery ran on the backend. Tap Retry Save to re-attempt saving without losing your Flash Sale configuration.",
                      color = TextPrimaryDark,
                      fontSize = 11.sp
                    )
                    OutlinedButton(
                      onClick = { submitFlashSale() },
                      shape = RoundedCornerShape(8.dp),
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                      colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f))
                    ) {
                      Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Retry Save", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                  }
                }
              }
            }
          }
        }

        Divider(color = BlackCardBorder)

        // Bottom Save / Cancel Bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackMain)
            .padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier
              .weight(0.85f)
              .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 8.dp),
            border = BorderStroke(1.dp, BlackCardBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondaryDark)
          ) {
            Text("Cancel", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
          }

          Button(
            onClick = { submitFlashSale() },
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier
              .weight(1.65f)
              .height(48.dp)
              .testTag("flash_sale_save_button")
          ) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (existingSale == null) "Publish Flash Sale" else "Save Changes",
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }
    }
  }

  // Catalog Product Multi-Select Dialog
  if (showProductPicker) {
    CatalogProductPickerDialog(
      allProducts = allProducts,
      allCategories = allCategories,
      alreadySelectedIds = selectedItems.map { it.productId }.toSet(),
      onDismiss = { showProductPicker = false },
      onConfirmSelection = { chosenProducts ->
        val existingById = selectedItems.associateBy { it.productId }
        val updatedList = chosenProducts.map { prod ->
          val existing = existingById[prod.id]
          if (existing != null) {
            existing
          } else {
            val defaultPct = if (prod.salePrice != null && prod.salePrice < prod.price) {
              FlashSaleCalculator.computeDiscountPercent(prod.price, prod.salePrice)
            } else {
              20
            }
            val defaultSale = FlashSaleCalculator.computeSalePrice(prod.price, defaultPct)
            discountTexts[prod.id] = defaultPct.toString()
            salePriceTexts[prod.id] = defaultSale.roundToLong().toString()
            FlashSaleItem(
              productId = prod.id,
              productSupabaseId = prod.supabaseId,
              productName = prod.name,
              productImage = prod.images.firstOrNull().orEmpty(),
              originalPrice = prod.price,
              discountPercent = defaultPct,
              salePrice = defaultSale,
              isItemActive = true
            )
          }
        }
        selectedItems = updatedList
        showProductPicker = false
        errorMsg = null
      }
    )
  }

  // Start Date Picker
  if (pickStartDate) {
    val state = rememberDatePickerState(
      initialSelectedDateMillis = FlashSaleCalculator.toUtcDatePickerMillis(startTimeMs)
    )
    DatePickerDialog(
      onDismissRequest = { pickStartDate = false },
      confirmButton = {
        TextButton(onClick = {
          state.selectedDateMillis?.let { utc ->
            startTimeMs = FlashSaleCalculator.updateLocalDatePreservingTime(startTimeMs, utc)
            if (endTimeMs <= startTimeMs) {
              endTimeMs = startTimeMs + 6L * 3600L * 1000L
            }
          }
          pickStartDate = false
        }) {
          Text("OK", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pickStartDate = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    ) {
      DatePicker(state = state)
    }
  }

  // End Date Picker
  if (pickEndDate) {
    val state = rememberDatePickerState(
      initialSelectedDateMillis = FlashSaleCalculator.toUtcDatePickerMillis(endTimeMs)
    )
    DatePickerDialog(
      onDismissRequest = { pickEndDate = false },
      confirmButton = {
        TextButton(onClick = {
          state.selectedDateMillis?.let { utc ->
            endTimeMs = FlashSaleCalculator.updateLocalDatePreservingTime(endTimeMs, utc)
            errorMsg = null
          }
          pickEndDate = false
        }) {
          Text("OK", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pickEndDate = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    ) {
      DatePicker(state = state)
    }
  }

  // Start Time Picker
  if (pickStartTime) {
    val (initHour, initMinute) = remember(startTimeMs) { FlashSaleCalculator.extractLocalHourMinute(startTimeMs) }
    val state = rememberTimePickerState(initialHour = initHour, initialMinute = initMinute, is24Hour = false)
    AlertDialog(
      onDismissRequest = { pickStartTime = false },
      containerColor = BlackSurface,
      title = { Text("Select Start Time", color = GoldPrimary, fontWeight = FontWeight.Bold) },
      text = { TimePicker(state = state) },
      confirmButton = {
        TextButton(onClick = {
          startTimeMs = FlashSaleCalculator.updateLocalTimePreservingDate(startTimeMs, state.hour, state.minute)
          pickStartTime = false
        }) {
          Text("OK", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pickStartTime = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }

  // End Time Picker
  if (pickEndTime) {
    val (initHour, initMinute) = remember(endTimeMs) { FlashSaleCalculator.extractLocalHourMinute(endTimeMs) }
    val state = rememberTimePickerState(initialHour = initHour, initialMinute = initMinute, is24Hour = false)
    AlertDialog(
      onDismissRequest = { pickEndTime = false },
      containerColor = BlackSurface,
      title = { Text("Select End Time", color = GoldPrimary, fontWeight = FontWeight.Bold) },
      text = { TimePicker(state = state) },
      confirmButton = {
        TextButton(onClick = {
          endTimeMs = FlashSaleCalculator.updateLocalTimePreservingDate(endTimeMs, state.hour, state.minute)
          errorMsg = null
          pickEndTime = false
        }) {
          Text("OK", color = GoldPrimary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { pickEndTime = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }
}

@Composable
private fun CatalogProductPickerDialog(
  allProducts: List<Product>,
  allCategories: List<Category>,
  alreadySelectedIds: Set<Long>,
  onDismiss: () -> Unit,
  onConfirmSelection: (List<Product>) -> Unit
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedCategoryId by remember { mutableStateOf<String?>(null) }
  val chosenIds = remember { mutableStateMapOf<Long, Boolean>().apply { alreadySelectedIds.forEach { put(it, true) } } }

  val filteredCatalog = remember(allProducts, searchQuery, selectedCategoryId) {
    allProducts.filter { prod ->
      val matchesCat = selectedCategoryId == null || prod.categoryId == selectedCategoryId
      val matchesQuery = searchQuery.isBlank() ||
        prod.name.contains(searchQuery, ignoreCase = true) ||
        prod.sku.contains(searchQuery, ignoreCase = true) ||
        prod.brand.contains(searchQuery, ignoreCase = true)
      matchesCat && matchesQuery
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .fillMaxHeight(0.88f),
      shape = RoundedCornerShape(16.dp),
      color = BlackSurface,
      border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackMain)
            .padding(horizontal = 16.dp, vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column {
            Text("Select Catalog Products", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            val count = chosenIds.count { it.value }
            Text("$count selected", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondaryDark)
          }
        }

        Column(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search product name or SKU...", color = TextMutedDark, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("catalog_picker_search_input"),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              unfocusedBorderColor = BlackCardBorder,
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White
            )
          )

          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
              FilterChip(
                selected = selectedCategoryId == null,
                onClick = { selectedCategoryId = null },
                label = { Text("All", fontSize = 11.sp) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = GoldPrimary,
                  selectedLabelColor = BlackMain,
                  containerColor = BlackCard,
                  labelColor = Color.White
                )
              )
            }
            items(allCategories) { cat ->
              val sel = selectedCategoryId == cat.id
              FilterChip(
                selected = sel,
                onClick = { selectedCategoryId = if (sel) null else cat.id },
                label = { Text(cat.name, fontSize = 11.sp) },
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

        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          items(filteredCatalog, key = { it.id }) { prod ->
            val checked = chosenIds[prod.id] == true
            Surface(
              color = if (checked) GoldPrimary.copy(alpha = 0.12f) else BlackCard,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, if (checked) GoldPrimary else BlackCardBorder),
              modifier = Modifier
                .fillMaxWidth()
                .clickable { chosenIds[prod.id] = !checked }
                .testTag("catalog_picker_row_${prod.id}")
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Checkbox(
                  checked = checked,
                  onCheckedChange = { chosenIds[prod.id] = it },
                  colors = CheckboxDefaults.colors(checkedColor = GoldPrimary, checkmarkColor = BlackMain)
                )
                ProductImageView(
                  imageSource = prod.images.firstOrNull().orEmpty(),
                  contentDescription = prod.name,
                  modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(8.dp)),
                  contentScale = ContentScale.Crop
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = prod.name,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = "${CurrencyFormatter.format(prod.price)} • Stock: ${prod.stock}",
                    color = TextSecondaryDark,
                    fontSize = 11.sp
                  )
                }
              }
            }
          }
        }

        Divider(color = BlackCardBorder)

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(BlackMain)
            .padding(14.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier
              .weight(1f)
              .height(44.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            Text("Cancel", color = TextSecondaryDark)
          }
          Button(
            onClick = {
              val selectedProducts = allProducts.filter { chosenIds[it.id] == true }
              onConfirmSelection(selectedProducts)
            },
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            modifier = Modifier
              .weight(1.4f)
              .height(44.dp)
              .testTag("catalog_picker_confirm_button"),
            shape = RoundedCornerShape(8.dp)
          ) {
            val count = chosenIds.count { it.value }
            Text("Apply Selection ($count)", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}
