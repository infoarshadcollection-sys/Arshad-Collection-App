package com.example.util

data class DeliveryEstimate(
  val city: String,
  val isCodAvailable: Boolean = true,
  val estimatedDays: String,
  val courierPartner: String = "TCS Express & Leopard Courier",
  val deliveryFee: Double = 200.0,
  val freeDeliveryEligible: Boolean = false,
  val notes: String = "Doorstep Cash on Delivery available"
)

object DeliveryAvailabilityChecker {

  private val majorPakistaniHubs = mapOf(
    "Karachi" to DeliveryEstimate(
      city = "Karachi",
      isCodAvailable = true,
      estimatedDays = "1 - 2 Business Days",
      courierPartner = "TCS Express (Same-Day / Next-Day)",
      deliveryFee = 200.0,
      notes = "Fast local dispatch from Arshad Collection Karachi Hub"
    ),
    "Lahore" to DeliveryEstimate(
      city = "Lahore",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Air Express & Leopard",
      deliveryFee = 200.0,
      notes = "Direct air cargo dispatch"
    ),
    "Islamabad" to DeliveryEstimate(
      city = "Islamabad",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0,
      notes = "Capital territory fast courier route"
    ),
    "Rawalpindi" to DeliveryEstimate(
      city = "Rawalpindi",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0,
      notes = "Direct twin-cities route"
    ),
    "Faisalabad" to DeliveryEstimate(
      city = "Faisalabad",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express",
      deliveryFee = 200.0,
      notes = "Industrial hub priority transit"
    ),
    "Multan" to DeliveryEstimate(
      city = "Multan",
      isCodAvailable = true,
      estimatedDays = "2 - 4 Business Days",
      courierPartner = "Leopard Courier & TCS",
      deliveryFee = 200.0,
      notes = "South Punjab courier transit"
    ),
    "Peshawar" to DeliveryEstimate(
      city = "Peshawar",
      isCodAvailable = true,
      estimatedDays = "3 - 4 Business Days",
      courierPartner = "TCS Express & Trax",
      deliveryFee = 200.0,
      notes = "KPK provincial courier delivery"
    ),
    "Quetta" to DeliveryEstimate(
      city = "Quetta",
      isCodAvailable = true,
      estimatedDays = "3 - 4 Business Days",
      courierPartner = "TCS Express Air",
      deliveryFee = 200.0,
      notes = "Balochistan air transit route"
    ),
    "Sialkot" to DeliveryEstimate(
      city = "Sialkot",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express",
      deliveryFee = 200.0
    ),
    "Gujranwala" to DeliveryEstimate(
      city = "Gujranwala",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0
    ),
    "Hyderabad" to DeliveryEstimate(
      city = "Hyderabad",
      isCodAvailable = true,
      estimatedDays = "1 - 2 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0,
      notes = "Sindh regional corridor route"
    ),
    "Bahawalpur" to DeliveryEstimate(
      city = "Bahawalpur",
      isCodAvailable = true,
      estimatedDays = "3 - 4 Business Days",
      courierPartner = "TCS Express",
      deliveryFee = 200.0
    ),
    "Sargodha" to DeliveryEstimate(
      city = "Sargodha",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express",
      deliveryFee = 200.0
    ),
    "Abbottabad" to DeliveryEstimate(
      city = "Abbottabad",
      isCodAvailable = true,
      estimatedDays = "3 - 4 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0
    ),
    "Sukkur" to DeliveryEstimate(
      city = "Sukkur",
      isCodAvailable = true,
      estimatedDays = "2 - 3 Business Days",
      courierPartner = "TCS Express & Leopard",
      deliveryFee = 200.0
    )
  )

  fun checkCity(cityInput: String, orderAmount: Double = 0.0): DeliveryEstimate {
    val clean = cityInput.trim()
    val match = majorPakistaniHubs.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value

    val isFree = orderAmount >= 3000.0
    val base = match ?: DeliveryEstimate(
      city = if (clean.isNotBlank()) clean else "All Cities Across Pakistan",
      isCodAvailable = true,
      estimatedDays = "2 - 4 Business Days",
      courierPartner = "TCS Express & Leopard Courier",
      deliveryFee = 200.0,
      notes = "Nationwide doorstep Cash on Delivery (COD)"
    )

    return base.copy(
      deliveryFee = if (isFree) 0.0 else 200.0,
      freeDeliveryEligible = isFree
    )
  }

  fun getAllMajorCities(): List<String> = majorPakistaniHubs.keys.toList()
}
