package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class ProductEntity(
  @PrimaryKey val id: Long = 0,
  val supabaseId: String = "",
  val name: String,
  val slug: String,
  val description: String,
  val shortDescription: String,
  val categoryId: String,
  val subcategoryId: String = "",
  val brand: String = "Arshad Collection",
  val sku: String,
  val imagesJson: String = "[]",
  val price: Double,
  val salePrice: Double? = null,
  val costPrice: Double? = null,
  val stock: Int = 10,
  val lowStockThreshold: Int = 3,
  val sizesJson: String = "[]",
  val colorsJson: String = "[]",
  val tagsJson: String = "[]",
  val rating: Float = 4.8f,
  val reviewCount: Int = 12,
  val isFeatured: Boolean = false,
  val isBestSeller: Boolean = false,
  val isNewArrival: Boolean = false,
  val isActive: Boolean = true,
  val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "categories")
data class CategoryEntity(
  @PrimaryKey val id: String,
  val name: String,
  val slug: String,
  val imageResName: String,
  val productCount: Int = 0,
  val subcategoriesJson: String = "[]",
  val sortOrder: Int = 0,
  val isActive: Boolean = true
)

@Entity(tableName = "cart_items")
data class CartItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val productId: Long,
  val selectedSize: String = "",
  val selectedColor: String = "",
  val quantity: Int = 1,
  val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "wishlist_items")
data class WishlistItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val productId: Long,
  val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "orders")
data class OrderEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
  val itemsJson: String = "[]",
  val subtotal: Double,
  val discount: Double = 0.0,
  val deliveryFee: Double = 200.0,
  val total: Double,
  val couponCode: String = "",
  val paymentMethod: String = "Cash on Delivery",
  val paymentStatus: String = "Pending",
  val orderStatus: String = "PENDING",
  val trackingNumber: String = "",
  val courier: String = "",
  val trackingUrl: String = "",
  val notes: String = "",
  val currentLocation: String = "",
  val nextDestination: String = "",
  val locationDetails: String = "",
  val shipmentNotes: String = "",
  val estimatedDeliveryDate: String = "",
  val shipmentHistoryJson: String = "[]",
  val orderSource: String = "Android App",
  val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "couriers")
data class CourierEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val code: String,
  val name: String,
  val trackingUrlTemplate: String = "",
  val logoUrl: String = "",
  val helpline: String = "",
  val isCustom: Boolean = false,
  val isActive: Boolean = true
)

@Entity(tableName = "reviews")
data class ReviewEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
  val productId: Long,
  val customerName: String,
  val rating: Float,
  val reviewText: String,
  val isVerifiedPurchase: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
  val isApproved: Boolean = true
)

@Entity(tableName = "coupons")
data class CouponEntity(
  @PrimaryKey val code: String,
  val discountType: String = "PERCENTAGE", // PERCENTAGE or FIXED
  val discountValue: Double,
  val minOrderAmount: Double = 0.0,
  val maxDiscount: Double = 0.0,
  val expiryDate: String = "31 Dec 2026",
  val usageLimit: Int = 100,
  val isActive: Boolean = true
)

@Entity(tableName = "banners")
data class BannerEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
  val title: String,
  val subtitle: String,
  val buttonText: String,
  val targetCategory: String,
  val imageResName: String,
  val sortOrder: Int = 0,
  val isActive: Boolean = true,
  val updatedAt: Long = 0L
)

@Entity(tableName = "notifications")
data class NotificationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
  val dedupKey: String = "",
  val title: String,
  val message: String,
  val type: String = "PROMO",
  val imageUrl: String = "",
  val actionLink: String = "",
  val deliveryStatus: String = "DELIVERED",
  val timestamp: Long = System.currentTimeMillis(),
  val isRead: Boolean = false
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
  @PrimaryKey val id: Int = 1,
  val whatsappNumber: String = "03413399629",
  val supportEmail: String = "info@arshadcollection.store",
  val currencySymbol: String = "PKR",
  val defaultDeliveryFee: Double = 200.0,
  val freeDeliveryThreshold: Double = 3000.0,
  val isFreeDeliveryEnabled: Boolean = true,
  val freeDeliveryProgressMessage: String = "Add {amount} more for FREE Delivery.",
  val freeDeliveryUnlockedMessage: String = "Congratulations! You have unlocked FREE Delivery!",
  val isMaintenanceMode: Boolean = false,
  val aboutText: String = "Arshad Collection is a premier online retail enterprise based in Mithi, Tharparkar, Sindh, Pakistan, founded by Arshad Ahmed. Built on the core values of Style • Quality • Trust, we deliver premium Men's and Women's Eastern apparel, luxury home textiles, authentic Multani cultural handicrafts, and crockery to households across Pakistan.",
  val tagline: String = "Style • Quality • Trust",
  val ownerName: String = "Arshad Ahmed",
  val storeLocation: String = "Mithi, Tharparkar, Sindh, Pakistan",
  val websiteUrl: String = "https://www.arshadcollection.store",
  val isCodEnabled: Boolean = true,
  val isBankTransferEnabled: Boolean = true,
  val isJazzCashEnabled: Boolean = true,
  val isEasyPaisaEnabled: Boolean = true,
  val bankName: String = "Meezan Bank / HBL / UBL",
  val bankAccountTitle: String = "Arshad Collection",
  val bankAccountNumber: String = "",
  val bankIban: String = "",
  val jazzCashNumber: String = "0341-3399629",
  val jazzCashAccountTitle: String = "Arshad Collection",
  val easyPaisaNumber: String = "0341-3399629",
  val easyPaisaAccountTitle: String = "Arshad Collection",
  val paymentInstructions: String = "WhatsApp payment screenshot for instant verification.",
  val updatedAt: Long = 0L
)

@Entity(
  tableName = "users",
  indices = [
    androidx.room.Index(value = ["email"], unique = true),
    androidx.room.Index(value = ["username"], unique = true)
  ]
)
data class UserEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val uid: String,
  val email: String,
  val username: String,
  val passwordHash: String,
  val salt: String,
  val role: String = "CUSTOMER",
  val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "return_exchange_requests")
data class ReturnExchangeEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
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

@Entity(tableName = "account_deletion_requests")
data class AccountDeletionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
  val userId: String,
  val userEmail: String,
  val username: String,
  val reason: String = "",
  val status: String = "PENDING_REVIEW", // PENDING_REVIEW, APPROVED, COMPLETED, REJECTED
  val adminNotes: String = "",
  val createdAt: Long = System.currentTimeMillis(),
  val reviewedAt: Long? = null
)

@Entity(tableName = "password_resets")
data class PasswordResetEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val email: String,
  val otpCode: String,
  val token: String,
  val expiresAt: Long,
  val isUsed: Boolean = false,
  val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_addresses")
data class SavedAddressEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val userUid: String,
  val fullName: String,
  val phone: String,
  val email: String,
  val address: String,
  val city: String = "Karachi",
  val area: String = "",
  val postalCode: String = "",
  val isDefault: Boolean = true,
  val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "product_alerts")
data class ProductAlertEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val productId: Long,
  val productName: String,
  val userUid: String = "guest_user",
  val alertType: String = "PRICE_DROP", // "PRICE_DROP" or "BACK_IN_STOCK"
  val targetPrice: Double = 0.0,
  val currentPrice: Double = 0.0,
  val createdAt: Long = System.currentTimeMillis(),
  val isActive: Boolean = true
)

@Entity(tableName = "flash_sales")
data class FlashSaleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val remoteId: String = "",
  val title: String = "Flash Sale",
  val startTimeMs: Long,
  val endTimeMs: Long,
  val isManuallyActive: Boolean = true,
  val itemsJson: String = "[]",
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis()
)
