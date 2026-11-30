package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.model.CustomerOrder

/**
 * Helper utilities for manual per-order courier assignment, URL normalization,
 * direct tracking website opening, and sharing courier details with customers.
 */
object CourierTrackingUtils {

  val COURIER_PRESETS = listOf("TCS", "Leopards", "Pakistan Post", "Other")

  /**
   * Maps a stored courier string to one of the 4 standard Admin selector options.
   */
  fun resolvePresetOption(storedCourier: String): String {
    val clean = storedCourier.trim().lowercase()
    return when {
      clean.isBlank() -> "TCS"
      clean == "tcs" || clean.contains("tcs") -> "TCS"
      clean == "leopards" || clean.contains("leopard") -> "Leopards"
      clean == "pakistan post" || clean.contains("pakpost") || clean.contains("pakistan post") -> "Pakistan Post"
      else -> "Other"
    }
  }

  /**
   * Returns a helpful official courier tracking URL default when selecting a preset courier.
   */
  fun defaultTrackingUrlForPreset(preset: String): String {
    return when (preset.trim().lowercase()) {
      "tcs" -> "https://www.tcsexpress.com/track/"
      "leopards" -> "https://www.leopardscourier.com/leopards-tracking"
      "pakistan post" -> "https://ep.gov.pk/"
      else -> ""
    }
  }

  /**
   * Resolves the final courier display name from preset + custom text input.
   */
  fun resolveFinalCourierName(preset: String, customName: String): String {
    return if (preset == "Other") {
      customName.trim().ifBlank { "Other Courier" }
    } else {
      preset.trim()
    }
  }

  /**
   * Normalizes and validates a user-entered courier tracking website URL.
   * Ensures an http/https scheme is present and rejects unsafe schemes.
   */
  fun normalizeTrackingUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return ""
    val lower = trimmed.lowercase()
    if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:")) {
      return ""
    }
    return when {
      lower.startsWith("https://") -> "https://" + trimmed.substring(8)
      lower.startsWith("http://") -> "http://" + trimmed.substring(7)
      else -> "https://$trimmed"
    }
  }

  fun isValidTrackingUrl(rawUrl: String): Boolean {
    val normalized = normalizeTrackingUrl(rawUrl)
    if (normalized.isBlank()) return false
    val hostPart = normalized
      .removePrefix("https://")
      .removePrefix("http://")
      .substringBefore("/")
      .substringBefore("?")
    return hostPart.contains(".") && hostPart.length >= 4 && !hostPart.contains(" ")
  }

  /**
   * Formats a clean customer-ready message containing Order ID, Courier Name,
   * Tracking ID / Consignment Number, and direct clickable Tracking Website URL.
   */
  fun buildCustomerCourierShareMessage(order: CustomerOrder): String {
    val courierDisplay = order.courier.trim().ifBlank { "Courier" }
    val trackingIdDisplay = order.trackingNumber.trim().ifBlank { "Pending" }
    val normalizedUrl = normalizeTrackingUrl(order.trackingUrl)

    return buildString {
      appendLine("Assalam-o-Alaikum ${order.customerName},")
      appendLine()
      appendLine("Your *Arshad Collection* order has been updated with courier details:")
      appendLine("• *Order ID:* ${order.orderNumber}")
      appendLine("• *Courier Name:* $courierDisplay")
      appendLine("• *Tracking ID / Consignment #:* $trackingIdDisplay")
      if (normalizedUrl.isNotBlank()) {
        appendLine("• *Track Your Parcel:* $normalizedUrl")
      }
      appendLine()
      append("Thank you for shopping with Arshad Collection! (WhatsApp Support: 0341-3399629)")
    }.trim()
  }

  /**
   * Opens the courier's official tracking website directly in the user's browser.
   */
  fun openTrackingWebsite(context: Context, rawUrl: String): Boolean {
    val normalized = normalizeTrackingUrl(rawUrl)
    if (!isValidTrackingUrl(normalized)) {
      Toast.makeText(context, "Tracking website URL is not available yet.", Toast.LENGTH_SHORT).show()
      return false
    }
    return try {
      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(intent)
      true
    } catch (_: Exception) {
      Toast.makeText(context, "Unable to open tracking website: $normalized", Toast.LENGTH_SHORT).show()
      false
    }
  }

  /**
   * Shares saved courier details with the customer via Android Share sheet or WhatsApp.
   */
  fun shareCourierDetailsWithCustomer(context: Context, order: CustomerOrder) {
    val message = buildCustomerCourierShareMessage(order)
    if (order.phone.isNotBlank()) {
      try {
        WhatsAppHelper.openWhatsApp(context, message, order.phone)
        return
      } catch (_: Exception) {
        // Fallback to standard share chooser below
      }
    }
    try {
      val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Courier Details - Order ${order.orderNumber}")
        putExtra(Intent.EXTRA_TEXT, message)
      }
      val chooser = Intent.createChooser(sendIntent, "Share Courier Details with Customer").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(chooser)
    } catch (_: Exception) {
      Toast.makeText(context, "Could not open share dialog.", Toast.LENGTH_SHORT).show()
    }
  }
}
