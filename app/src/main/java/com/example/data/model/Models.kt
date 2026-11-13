package com.example.data.model

data class Product(
  val id: Long = 0,
  val supabaseId: String = "",
  val name: String,
  val slug: String,
  val description: String,
  val shortDescription: String,
  val categoryId: String,
  val subcategoryId: String = "",
  val brand: String = "Arshad Collection",
  val sku: String,
  val images: List<String> = emptyList(),
  val price: Double,
  val salePrice: Double? = null,
  val costPrice: Double? = null,
  val stock: Int = 10,
  val lowStockThreshold: Int = 3,
  val sizes: List<String> = emptyList(),
  val colors: List<String> = emptyList(),
  val tags: List<String> = emptyList(),
  val rating: Float = 4.8f,
  val reviewCount: Int = 12,
  val isFeatured: Boolean = false,
  val isBestSeller: Boolean = false,
  val isNewArrival: Boolean = false,
  val isActive: Boolean = true,
  val createdAt: Long = System.currentTimeMillis()
) {
  val currentPrice: Double
    get() = salePrice ?: price

  val discountPercent: Int
    get() {
      val sale = salePrice ?: return 0
      if (price <= 0 || sale >= price) return 0
      return (((price - sale) / price) * 100).toInt()
    }

  val isInStock: Boolean
    get() = stock > 0

  val isLowStock: Boolean
    get() = stock in 1..lowStockThreshold
}

data class Category(
  val id: String,
  val name: String,
  val slug: String,
  val imageResName: String,
  val productCount: Int = 0,
  val subcategories: List<String> = emptyList(),
  val sortOrder: Int = 0,
  val isActive: Boolean = true
)

data class CartItem(
  val id: Long = 0,
  val product: Product,
  val selectedSize: String = "",
  val selectedColor: String = "",
  val quantity: Int = 1
) {
  val itemTotal: Double
    get() = product.currentPrice * quantity
}

data class WishlistItem(
  val id: Long = 0,
  val product: Product,
  val addedAt: Long = System.currentTimeMillis()
)

data class OrderItem(
  val productId: Long,
  val productName: String,
  val sku: String,
  val size: String = "",
  val color: String = "",
  val quantity: Int,
  val unitPrice: Double,
  val imageResName: String = ""
) {
  val totalPrice: Double
    get() = unitPrice * quantity
}

enum class OrderStatus(val displayName: String, val stepIndex: Int) {
  PENDING("Pending", 0),
  CONFIRMED("Confirmed", 1),
  PROCESSING("Processing", 2),
  PACKED("Packed", 3),
  SHIPPED("Shipped", 4),
  IN_TRANSIT("In Transit", 5),
  OUT_FOR_DELIVERY("Out for Delivery", 6),
  DELIVERED("Delivered", 7),
  FAILED_DELIVERY("Failed Delivery", -3),
  CANCELLED("Cancelled", -1),
  RETURNED("Returned", -2)
}

data class CourierCompany(
  val id: Long = 0,
  val code: String,
  val name: String,
  val trackingUrlTemplate: String = "",
  val logoUrl: String = "",
  val helpline: String = "",
  val isCustom: Boolean = false,
  val isActive: Boolean = true
)

data class ShipmentCheckpoint(
  val id: String = java.util.UUID.randomUUID().toString(),
  val orderId: Long = 0,
  val status: OrderStatus = OrderStatus.IN_TRANSIT,
  val location: String = "",
  val district: String = "",
  val taluka: String = "",
  val village: String = "",
  val nextDestination: String = "",
  val date: String = "",
  val time: String = "",
  val notes: String = "",
  val timestamp: Long = System.currentTimeMillis()
) {
  val fullLocationDisplay: String
    get() {
      val parts = listOf(village, taluka, district, location).filter { it.isNotBlank() }
      return if (parts.isNotEmpty()) parts.joinToString(", ") else location.ifBlank { "In Transit" }
    }
}

data class CustomerOrder(
  val id: Long = 0,
  val orderNumber: String,
  val userId: String = "guest_user",
  val customerName: String,
  val phone: String,
  val email: String = "",
  val shippingAddress: String,
  val city: String,
  val area: String,
  val postalCode: String = "",
  val deliveryInstructions: String = "",
  val items: List<OrderItem>,
  val subtotal: Double,
  val discount: Double = 0.0,
  val deliveryFee: Double = 200.0,
  val total: Double,
  val couponCode: String = "",
  val paymentMethod: String = "Cash on Delivery",
  val paymentStatus: String = "Pending",
  val orderStatus: OrderStatus = OrderStatus.PENDING,
  val trackingNumber: String = "",
  val courier: String = "TCS Express",
  val notes: String = "",
  val currentLocation: String = "",
  val nextDestination: String = "",
  val locationDetails: String = "",
  val shipmentNotes: String = "",
  val estimatedDeliveryDate: String = "",
  val shipmentHistory: List<ShipmentCheckpoint> = emptyList(),
  val orderSource: String = "Android App",
  val createdAt: Long = System.currentTimeMillis()
)

data class ReturnExchangeRequest(
  val id: Long = 0,
  val orderNumber: String,
  val customerName: String,
  val customerPhone: String,
  val customerEmail: String,
  val requestType: String = "EXCHANGE", // RETURN or EXCHANGE
  val reason: String,
  val details: String = "",
  val status: String = "PENDING", // PENDING, APPROVED, REJECTED, COMPLETED
  val adminNotes: String = "",
  val createdAt: Long = System.currentTimeMillis()
)

data class AccountDeletionRequest(
  val id: Long = 0,
  val userId: String,
  val userEmail: String,
  val username: String,
  val reason: String = "",
  val status: String = "PENDING_REVIEW", // PENDING_REVIEW, APPROVED, COMPLETED, REJECTED
  val adminNotes: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val reviewedAt: Long? = null
)


data class Review(
  val id: Long = 0,
  val productId: Long,
  val customerName: String,
  val rating: Float,
  val reviewText: String,
  val isVerifiedPurchase: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
  val isApproved: Boolean = true
)

enum class DiscountType {
  PERCENTAGE, FIXED
}

data class Coupon(
  val code: String,
  val discountType: DiscountType,
  val discountValue: Double,
  val minOrderAmount: Double = 0.0,
  val maxDiscount: Double = 0.0,
  val expiryDate: String = "31 Dec 2026",
  val usageLimit: Int = 100,
  val isActive: Boolean = true
)

data class HomeBanner(
  val id: Long = 0,
  val title: String,
  val subtitle: String,
  val buttonText: String,
  val targetCategory: String,
  val imageResName: String,
  val isActive: Boolean = true
)

data class NotificationItem(
  val id: Long = 0,
  val title: String,
  val message: String,
  val type: String = "PROMO", // ORDER, PROMO, SYSTEM, NEW_PRODUCT, PRODUCT_UPDATE, ANNOUNCEMENT
  val imageUrl: String = "",
  val actionLink: String = "",
  val deliveryStatus: String = "DELIVERED", // SENT, DELIVERED, PENDING
  val timestamp: Long = System.currentTimeMillis(),
  val isRead: Boolean = false
)

data class AppSettings(
  val whatsappNumber: String = "03413399629",
  val supportEmail: String = "info@arshadcollection.store",
  val currencySymbol: String = "PKR",
  val defaultDeliveryFee: Double = 200.0,
  val freeDeliveryThreshold: Double = 3000.0,
  val isMaintenanceMode: Boolean = false,
  val aboutText: String = "Arshad Collection is a premier online retail enterprise based in Mithi, Tharparkar, Sindh, Pakistan, founded by Arshad Ahmed. Built on the core values of Style • Quality • Trust, we deliver premium Men's and Women's Eastern apparel, luxury home textiles, authentic Multani cultural handicrafts, and crockery to households across Pakistan.",
  val tagline: String = "Style • Quality • Trust",
  val ownerName: String = "Arshad Ahmed",
  val storeLocation: String = "Mithi, Tharparkar, Sindh, Pakistan",
  val websiteUrl: String = "https://www.arshadcollection.store"
)

data class User(
  val id: Long = 0,
  val uid: String = "",
  val email: String = "",
  val username: String = "",
  val role: String = "CUSTOMER",
  val createdAt: Long = System.currentTimeMillis()
)

data class PasswordResetInitiation(
  val email: String,
  val message: String,
  val token: String,
  val expiresAt: Long
)

data class SavedAddress(
  val id: Long = 0,
  val userUid: String = "",
  val fullName: String = "",
  val phone: String = "",
  val email: String = "",
  val address: String = "",
  val city: String = "Karachi",
  val area: String = "",
  val postalCode: String = "",
  val isDefault: Boolean = true,
  val updatedAt: Long = System.currentTimeMillis()
)

data class ProductAlert(
  val id: Long = 0,
  val productId: Long,
  val productName: String,
  val userUid: String = "guest_user",
  val alertType: String = "PRICE_DROP", // "PRICE_DROP" or "BACK_IN_STOCK"
  val targetPrice: Double = 0.0,
  val currentPrice: Double = 0.0,
  val createdAt: Long = System.currentTimeMillis(),
  val isActive: Boolean = true
)

data class LoyaltyAccount(
  val userUid: String = "",
  val pointsBalance: Int = 150,
  val referralCode: String = "",
  val totalSavedPkr: Double = 350.0,
  val referralCount: Int = 2
)



