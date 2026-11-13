package com.example.util

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MarkunreadMailbox
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Speed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.GoldPrimary

data class CourierBranding(
  val code: String,
  val displayName: String,
  val subtitle: String,
  val brandColor: Color,
  val badgeBgColor: Color,
  val helpline: String,
  val icon: ImageVector,
  val defaultTrackingPrefix: String,
  val trackingUrlTemplate: String
) {
  fun getTrackingUrl(trackingNo: String): String {
    val clean = trackingNo.trim()
    return if (trackingUrlTemplate.contains("{tracking}")) {
      trackingUrlTemplate.replace("{tracking}", clean)
    } else {
      "$trackingUrlTemplate$clean"
    }
  }
}

object CourierBrandingHelper {

  private val TCS = CourierBranding(
    code = "TCS",
    displayName = "TCS Express",
    subtitle = "TCS Express & Air Cargo Services",
    brandColor = Color(0xFFDC2626), // TCS Red
    badgeBgColor = Color(0xFF7F1D1D),
    helpline = "021-111-123-456",
    icon = Icons.Default.Speed,
    defaultTrackingPrefix = "TCS",
    trackingUrlTemplate = "https://www.tcsexpress.com/track/{tracking}"
  )

  private val LEOPARDS = CourierBranding(
    code = "LEOPARDS",
    displayName = "Leopards Courier",
    subtitle = "Leopards Courier Services (LCS)",
    brandColor = Color(0xFFF59E0B), // Leopards Yellow
    badgeBgColor = Color(0xFF78350F),
    helpline = "021-111-300-786",
    icon = Icons.Default.LocalShipping,
    defaultTrackingPrefix = "LEO",
    trackingUrlTemplate = "https://leopardscourier.com/tracking/{tracking}"
  )

  private val PAKPOST = CourierBranding(
    code = "PAKPOST",
    displayName = "Pakistan Post",
    subtitle = "Pakistan Post (UMS / EMS Express Mail)",
    brandColor = Color(0xFF10B981), // Emerald / Pak Green
    badgeBgColor = Color(0xFF064E3B),
    helpline = "111-111-117",
    icon = Icons.Default.MarkunreadMailbox,
    defaultTrackingPrefix = "UMS",
    trackingUrlTemplate = "https://ep.gov.pk/"
  )

  private val TRAX = CourierBranding(
    code = "TRAX",
    displayName = "Trax Logistics",
    subtitle = "Trax Premier COD Logistics",
    brandColor = Color(0xFF3B82F6), // Blue
    badgeBgColor = Color(0xFF1E3A8A),
    helpline = "021-111-118-729",
    icon = Icons.Default.RocketLaunch,
    defaultTrackingPrefix = "TRX",
    trackingUrlTemplate = "https://trax.pk/tracking/{tracking}"
  )

  private val CALLCOURIER = CourierBranding(
    code = "CALLCOURIER",
    displayName = "Call Courier",
    subtitle = "Call Courier Express Network",
    brandColor = Color(0xFFF97316), // Orange
    badgeBgColor = Color(0xFF7C2D12),
    helpline = "042-111-786-227",
    icon = Icons.Default.LocalShipping,
    defaultTrackingPrefix = "CC",
    trackingUrlTemplate = "https://callcourier.com.pk/tracking/{tracking}"
  )

  private val POSTEX = CourierBranding(
    code = "POSTEX",
    displayName = "PostEx",
    subtitle = "PostEx Fintech & Last-Mile Delivery",
    brandColor = Color(0xFFA855F7), // Purple
    badgeBgColor = Color(0xFF581C87),
    helpline = "042-325-000-00",
    icon = Icons.Default.LocalShipping,
    defaultTrackingPrefix = "PEX",
    trackingUrlTemplate = "https://postex.pk/tracking/{tracking}"
  )

  private val MNP = CourierBranding(
    code = "MNP",
    displayName = "M&P Express",
    subtitle = "M&P Express Logistics Services",
    brandColor = Color(0xFFEF4444), // Red
    badgeBgColor = Color(0xFF450A0A),
    helpline = "021-111-202-020",
    icon = Icons.Default.LocalShipping,
    defaultTrackingPrefix = "MNP",
    trackingUrlTemplate = "https://mulphilog.com/tracking/{tracking}"
  )

  fun getBranding(courierNameOrCode: String): CourierBranding {
    val clean = courierNameOrCode.trim().uppercase()
    return when {
      clean.contains("TCS") -> TCS
      clean.contains("LEOPARD") -> LEOPARDS
      clean.contains("POST") && clean.contains("PAK") || clean.contains("PAKPOST") || clean.contains("UMS") -> PAKPOST
      clean.contains("TRAX") -> TRAX
      clean.contains("CALL") -> CALLCOURIER
      clean.contains("POSTEX") -> POSTEX
      clean.contains("M&P") || clean.contains("MNP") -> MNP
      else -> CourierBranding(
        code = "CUSTOM",
        displayName = courierNameOrCode.ifBlank { "TCS Express" },
        subtitle = "Authorized E-Commerce Delivery Partner",
        brandColor = GoldPrimary,
        badgeBgColor = Color(0xFF2E2405),
        helpline = "03413399629",
        icon = Icons.Default.LocalShipping,
        defaultTrackingPrefix = "AC-TRK",
        trackingUrlTemplate = "https://arshadcollection.store/track/{tracking}"
      )
    }
  }

  fun getSupportedCouriers(): List<CourierBranding> = listOf(
    TCS, LEOPARDS, PAKPOST, TRAX, CALLCOURIER, POSTEX, MNP
  )
}
