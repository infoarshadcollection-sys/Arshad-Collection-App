package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AppSettings
import com.example.data.model.DeliveryCalculator
import com.example.ui.theme.*
import com.example.util.CurrencyFormatter
import com.example.util.DeliveryAvailabilityChecker
import com.example.util.DeliveryEstimate

@Composable
fun DeliveryCheckerWidget(
  currentOrderAmount: Double = 0.0,
  modifier: Modifier = Modifier,
  appSettings: AppSettings = AppSettings(),
  initialCity: String = "Karachi",
  onCitySelected: ((String) -> Unit)? = null
) {
  var selectedCity by remember { mutableStateOf(initialCity) }
  var isDropdownOpen by remember { mutableStateOf(false) }

  val estimate: DeliveryEstimate = remember(selectedCity, currentOrderAmount, appSettings) {
    val base = DeliveryAvailabilityChecker.checkCity(selectedCity, currentOrderAmount)
    val unlocked = DeliveryCalculator.isFreeDeliveryUnlocked(currentOrderAmount, appSettings)
    val fee = DeliveryCalculator.computeBaseDeliveryFee(currentOrderAmount, appSettings)
    base.copy(deliveryFee = fee, freeDeliveryEligible = unlocked)
  }

  val majorCities = remember { DeliveryAvailabilityChecker.getAllMajorCities() }

  Card(
    modifier = modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
    shape = RoundedCornerShape(12.dp)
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
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(Icons.Outlined.LocalShipping, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
          Text("Delivery Availability Checker", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        Surface(
          color = GreenStock.copy(alpha = 0.15f),
          shape = RoundedCornerShape(4.dp)
        ) {
          Text(
            text = if (appSettings.isCodEnabled) "Nationwide COD" else "Nationwide Delivery",
            color = GreenStock,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
          )
        }
      }

      // City Dropdown Selector
      Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, GoldPrimary.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .clickable { isDropdownOpen = true },
          color = BlackSurfaceVariant
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Deliver to: $selectedCity", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Default.ArrowDropDown, contentDescription = "Select City", tint = GoldPrimary)
          }
        }

        DropdownMenu(
          expanded = isDropdownOpen,
          onDismissRequest = { isDropdownOpen = false },
          modifier = Modifier.background(BlackSurface)
        ) {
          majorCities.forEach { city ->
            DropdownMenuItem(
              text = { Text(city, color = Color.White) },
              onClick = {
                selectedCity = city
                isDropdownOpen = false
                onCitySelected?.invoke(city)
              }
            )
          }
        }
      }

      // Live Calculation Details
      Surface(
        color = BlackSurface,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = GreenStock, modifier = Modifier.size(16.dp))
            Text(
              text = "Estimated Time: ${estimate.estimatedDays}",
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(Icons.Outlined.Payments, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(16.dp))
            Text(
              text = if (appSettings.isCodEnabled) {
                "Cash on Delivery: Available at Doorstep (${if (estimate.freeDeliveryEligible) "FREE Delivery" else "Fee: ${CurrencyFormatter.format(appSettings.defaultDeliveryFee)}"})"
              } else {
                "Online Payment Available (${if (estimate.freeDeliveryEligible) "FREE Delivery" else "Fee: ${CurrencyFormatter.format(appSettings.defaultDeliveryFee)}"})"
              },
              color = TextSecondaryDark,
              fontSize = 11.sp
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Icon(Icons.Outlined.LocalShipping, contentDescription = null, tint = GoldLight, modifier = Modifier.size(16.dp))
            Text(
              text = "Courier: ${estimate.courierPartner}",
              color = TextMutedDark,
              fontSize = 10.sp
            )
          }

          if (appSettings.isFreeDeliveryEnabled && currentOrderAmount > 0) {
            val isUnlocked = DeliveryCalculator.isFreeDeliveryUnlocked(currentOrderAmount, appSettings)
            val msg = DeliveryCalculator.formatProgressMessage(
              subtotal = currentOrderAmount,
              settings = appSettings,
              currencyFormatter = { amt -> CurrencyFormatter.format(amt) }
            )
            Surface(
              color = if (isUnlocked) GreenStock.copy(alpha = 0.14f) else GoldPrimary.copy(alpha = 0.12f),
              shape = RoundedCornerShape(6.dp),
              modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
              Text(
                text = if (isUnlocked) "✓ $msg" else "✨ $msg",
                color = if (isUnlocked) GreenStock else GoldLight,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(8.dp)
              )
            }
          }
        }
      }
    }
  }
}
