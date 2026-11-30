package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

data class SpinStatus(
  val enabled: Boolean = false,
  val showOnHomepage: Boolean = false,
  val campaignStart: String? = null,
  val campaignEnd: String? = null,
  val lastSpinAt: String? = null,
  val nextSpinAt: String? = null,
  val canSpin: Boolean = false
)

data class SpinWheelResult(
  val spinId: String,
  val resultKind: String, // "percent" | "free_delivery" | "retry"
  val label: String,
  val couponCode: String? = null,
  val couponExpiresAt: String? = null,
  val nextSpinAt: String? = null
) {
  val isRetry: Boolean
    get() = resultKind.equals("retry", ignoreCase = true) ||
      label.trim().equals("RETRY", ignoreCase = true)
}

data class SpinCouponValidation(
  val code: String,
  val kind: String, // "percent" | "free_delivery"
  val discount: Double
) {
  val isFreeDelivery: Boolean
    get() = kind.equals("free_delivery", ignoreCase = true)
}

data class SpinSegment(
  val index: Int,
  val label: String,
  val shortLabel: String,
  val isDarkAccent: Boolean
)

class SpinRpcException(
  val rawCode: String,
  override val message: String
) : Exception(message)

object SpinWheelGeometry {
  val segments: List<SpinSegment> = listOf(
    SpinSegment(0, "5% OFF", "5% OFF", isDarkAccent = false),
    SpinSegment(1, "10% OFF", "10% OFF", isDarkAccent = true),
    SpinSegment(2, "15% OFF", "15% OFF", isDarkAccent = false),
    SpinSegment(3, "20% OFF", "20% OFF", isDarkAccent = true),
    SpinSegment(4, "FREE DELIVERY", "FREE\nDELIVERY", isDarkAccent = false),
    SpinSegment(5, "RETRY", "RETRY", isDarkAccent = true)
  )

  const val SEGMENT_COUNT = 6
  const val SWEEP_ANGLE = 360f / SEGMENT_COUNT // 60f degrees per segment

  /**
   * Resolves which segment index corresponds to the server-provided result label/kind.
   */
  fun resolveSegmentIndex(label: String, resultKind: String = ""): Int {
    val cleanLabel = label.trim().uppercase(Locale.ROOT).replace("_", " ").replace("\\s+".toRegex(), " ")
    val cleanKind = resultKind.trim().lowercase(Locale.ROOT)

    val exactIndex = segments.indexOfFirst { it.label.equals(cleanLabel, ignoreCase = true) }
    if (exactIndex >= 0) return exactIndex

    return when {
      cleanKind == "retry" || cleanLabel.contains("RETRY") -> 5
      cleanKind == "free_delivery" || cleanLabel.contains("FREE") || cleanLabel.contains("DELIVERY") -> 4
      cleanLabel.contains("20") -> 3
      cleanLabel.contains("15") -> 2
      cleanLabel.contains("10") -> 1
      cleanLabel.contains("5") -> 0
      else -> 5
    }
  }

  /**
   * Computes a smooth forward (clockwise) target rotation in degrees starting from [currentRotation]
   * that performs [extraFullTurns] full rotations and stops dead-center on [segmentIndex]
   * under the top 12-o'clock pointer.
   *
   * Segment `i` spans `[-90 + i*60, -90 + (i+1)*60]` at rotation = 0.
   * Its center is `-90 + i*60 + 30`, so to bring it to `-90` (top pointer),
   * final rotation mod 360 must equal `(360 - (i*60 + 30)) % 360`.
   */
  fun computeTargetRotation(
    currentRotation: Float,
    segmentIndex: Int,
    extraFullTurns: Int = 6
  ): Float {
    val safeIndex = segmentIndex.coerceIn(0, SEGMENT_COUNT - 1)
    val desiredMod = ((360f - (safeIndex * SWEEP_ANGLE + SWEEP_ANGLE / 2f)) % 360f + 360f) % 360f
    val currentMod = ((currentRotation % 360f) + 360f) % 360f
    var deltaToTarget = desiredMod - currentMod
    if (deltaToTarget <= 0f) {
      deltaToTarget += 360f
    }
    return currentRotation + (extraFullTurns.coerceAtLeast(3) * 360f) + deltaToTarget
  }

  /**
   * Given any wheel rotation angle, returns the segment index currently under the top pointer.
   */
  fun segmentIndexAtTop(rotationDegrees: Float): Int {
    val normalized = (((-rotationDegrees) % 360f) + 360f) % 360f
    return (floor((normalized / SWEEP_ANGLE).toDouble()).toInt()).coerceIn(0, SEGMENT_COUNT - 1)
  }

  /**
   * Returns the integer divider bucket for detecting when a spoke crosses the top pointer.
   */
  fun dividerStepForRotation(rotationDegrees: Float): Int {
    return floor((rotationDegrees / SWEEP_ANGLE).toDouble()).toInt()
  }

  fun parseIsoTimestampMillis(isoString: String?): Long? {
    val raw = isoString?.trim().orEmpty()
    if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return null

    // Handle Z or numeric timezone offsets across Android API levels
    val normalized = raw
      .replace("Z", "+0000")
      .replace("([+-]\\d{2}):(\\d{2})$".toRegex(), "$1$2")

    val patterns = listOf(
      "yyyy-MM-dd'T'HH:mm:ss.SSSSSSZ",
      "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
      "yyyy-MM-dd'T'HH:mm:ssZ",
      "yyyy-MM-dd HH:mm:ssZ",
      "yyyy-MM-dd'T'HH:mm:ss.SSS",
      "yyyy-MM-dd'T'HH:mm:ss",
      "yyyy-MM-dd HH:mm:ss"
    )
    for (pattern in patterns) {
      try {
        val sdf = SimpleDateFormat(pattern, Locale.US).apply {
          timeZone = TimeZone.getTimeZone("UTC")
          isLenient = true
        }
        val parsed = sdf.parse(normalized)
        if (parsed != null) return parsed.time
      } catch (_: Exception) {
      }
    }
    return null
  }

  fun formatCountdownHhMmSs(remainingMs: Long): String {
    val totalSeconds = (remainingMs.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
  }

  fun formatReadableDate(isoString: String?): String {
    val millis = parseIsoTimestampMillis(isoString) ?: return isoString.orEmpty()
    val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    return fmt.format(Date(millis))
  }
}

object SpinErrorMapper {

  fun mapSpinError(rawMessage: String?): String {
    val msg = rawMessage.orEmpty()
    val upper = msg.uppercase(Locale.ROOT)
    return when {
      upper.contains("LOGIN_REQUIRED") ->
        "Please log in to spin the wheel."
      upper.contains("COOLDOWN") -> {
        val cooldownDetail = extractDetailAfterPrefix(msg, "COOLDOWN:")
        if (cooldownDetail.isNotBlank()) {
          val parsedMs = SpinWheelGeometry.parseIsoTimestampMillis(cooldownDetail)
          if (parsedMs != null) {
            val remaining = (parsedMs - System.currentTimeMillis()).coerceAtLeast(0L)
            "Already spun! Next spin available in ${SpinWheelGeometry.formatCountdownHhMmSs(remaining)}."
          } else {
            "Already spun! Please wait $cooldownDetail before spinning again."
          }
        } else {
          "You've already used your daily spin. Try again after the 24-hour cooldown."
        }
      }
      upper.contains("SPIN_DISABLED") ->
        "Spin & Win is currently paused. Please check back later."
      upper.contains("CAMPAIGN_NOT_STARTED") ->
        "The Spin & Win campaign hasn't started yet. Stay tuned!"
      upper.contains("CAMPAIGN_ENDED") ->
        "This Spin & Win campaign has ended. Thank you for participating!"
      upper.contains("ACCOUNT_TOO_NEW") ->
        "Your account is too new to spin right now. Please try again later."
      isNetworkError(upper) ->
        "You appear to be offline. Connect to the internet and try again."
      else ->
        "Unable to complete your spin right now. Please try again shortly."
    }
  }

  fun mapCouponError(rawMessage: String?): String {
    val msg = rawMessage.orEmpty()
    val upper = msg.uppercase(Locale.ROOT)
    return when {
      upper.contains("LOGIN_REQUIRED") ->
        "Please log in to apply a Spin & Win coupon."
      upper.contains("COUPON_USED") ->
        "This Spin & Win coupon has already been used."
      upper.contains("COUPON_EXPIRED") ->
        "This Spin & Win coupon has expired."
      upper.contains("COUPON_MIN_ORDER") -> {
        val minAmount = extractDetailAfterPrefix(msg, "COUPON_MIN_ORDER:")
          .replace("[^0-9.]".toRegex(), "")
        if (minAmount.isNotBlank()) {
          "Minimum order of Rs. $minAmount is required for this Spin & Win coupon."
        } else {
          "Minimum order amount not met for this Spin & Win coupon."
        }
      }
      upper.contains("COUPON_INVALID") ->
        "Invalid Spin & Win coupon code."
      isNetworkError(upper) ->
        "Network error while validating coupon. Please check your connection."
      else ->
        "Could not validate this Spin & Win coupon. Please try again."
    }
  }

  private fun extractDetailAfterPrefix(raw: String, prefix: String): String {
    val idx = raw.indexOf(prefix, ignoreCase = true)
    if (idx < 0) return ""
    return raw.substring(idx + prefix.length)
      .lineSequence()
      .firstOrNull()
      ?.trim()
      ?.trim('"', '\'', '}')
      .orEmpty()
  }

  private fun isNetworkError(upper: String): Boolean {
    return upper.contains("UNKNOWNHOST") ||
      upper.contains("FAILED TO CONNECT") ||
      upper.contains("TIMEOUT") ||
      upper.contains("NETWORK") ||
      upper.contains("UNABLE TO RESOLVE HOST")
  }
}
