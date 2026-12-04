package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.ui.components.ArshadBrandLogo
import com.example.ui.components.ArshadTopBar
import com.example.ui.components.ProductImageView
import com.example.ui.theme.*
import android.widget.Toast
import com.example.ui.components.ProductCard
import com.example.util.localizedString
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CurrencyFormatter
import com.example.util.WhatsAppHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
  viewModel: ShopViewModel,
  onBackClick: () -> Unit,
  onCartClick: () -> Unit,
  onBuyNowClick: () -> Unit
) {
  val selectedProductState = viewModel.selectedProduct.collectAsState().value
  val selectedSize by viewModel.selectedSize.collectAsState()
  val selectedColor by viewModel.selectedColor.collectAsState()
  val selectedQuantity by viewModel.selectedQuantity.collectAsState()
  val reviews by viewModel.productReviews.collectAsState()
  val wishlistItems by viewModel.wishlistItems.collectAsState()
  val cartItems by viewModel.cartItems.collectAsState()
  val allProducts by viewModel.allProducts.collectAsState()
  val homepageFlashSaleState by viewModel.homepageFlashSaleState.collectAsState()
  val flashSaleSeconds by viewModel.flashSaleSecondsLeft.collectAsState()
  val recentlyViewed by viewModel.recentlyViewed.collectAsState()
  val compareProducts by viewModel.compareProducts.collectAsState()
  val userAlerts by viewModel.userAlerts.collectAsState()
  val appSettings by viewModel.appSettings.collectAsState()
  val product = remember(selectedProductState, allProducts) {
    selectedProductState?.let { sel -> allProducts.find { it.id == sel.id } ?: sel }
  }
  val isOnActiveFlashSale = remember(product, homepageFlashSaleState) {
    product != null && homepageFlashSaleState.products.any { it.id == product.id }
  }

  val context = LocalContext.current

  if (product == null) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(PureWhite),
      contentAlignment = Alignment.Center
    ) {
      Text("Product not found", color = PureBlack)
    }
    return
  }

  val isWishlisted = remember(wishlistItems, product) {
    wishlistItems.any { it.product.id == product.id }
  }
  val isCompared = remember(compareProducts, product) {
    compareProducts.any { it.id == product.id }
  }
  val hasPriceAlert = remember(userAlerts, product) {
    userAlerts.any { it.productId == product.id && it.alertType == "PRICE_DROP" }
  }
  val hasStockAlert = remember(userAlerts, product) {
    userAlerts.any { it.productId == product.id && it.alertType == "BACK_IN_STOCK" }
  }
  val wishlistedIds = remember(wishlistItems) { wishlistItems.map { it.product.id }.toSet() }

  val recommendedProducts = remember(allProducts, product) {
    allProducts.filter { it.categoryId == product.categoryId && it.id != product.id }.take(6)
  }
  val otherRecentlyViewed = remember(recentlyViewed, product) {
    recentlyViewed.filter { it.id != product.id }.take(6)
  }

  var activeImageIndex by remember { mutableStateOf(0) }
  var showWriteReviewDialog by remember { mutableStateOf(false) }
  var showSizeGuideDialog by remember { mutableStateOf(false) }
  var addedToCartSnackbar by remember { mutableStateOf(false) }

  // Review Dialog form state
  var reviewerName by remember { mutableStateOf("") }
  var reviewRating by remember { mutableStateOf(5f) }
  var reviewText by remember { mutableStateOf("") }

  Scaffold(
    containerColor = PureWhite,
    topBar = {
      ArshadTopBar(
        title = product.name,
        showBackButton = true,
        onBackClick = onBackClick,
        wishlistCount = wishlistItems.size,
        cartCount = cartItems.sumOf { it.quantity },
        onWishlistClick = { viewModel.selectedTab.value = 4 },
        onCartClick = onCartClick
      )
    },
    bottomBar = {
      // Bottom Action Bar: WhatsApp Inquiry + Add to Cart + Buy Now
      Surface(
        color = PureWhite,
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, LightDivider),
        modifier = Modifier.fillMaxWidth()
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          // WhatsApp Inquiry
          IconButton(
            onClick = {
              val msg = WhatsAppHelper.createProductInquiryMessage(
                productName = product.name,
                sku = product.sku,
                size = selectedSize,
                color = selectedColor,
                quantity = selectedQuantity,
                price = product.currentPrice * selectedQuantity
              )
              WhatsAppHelper.openWhatsApp(context, msg, appSettings.whatsappNumber.ifBlank { "03413399629" })
            },
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(WhatsAppGreen.copy(alpha = 0.15f))
              .border(1.dp, WhatsAppGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
          ) {
            Icon(
              imageVector = Icons.Default.Chat,
              contentDescription = "WhatsApp Inquiry",
              tint = WhatsAppGreen
            )
          }

          // Add to Cart
          Button(
            onClick = {
              viewModel.addToCart(product, selectedSize, selectedColor, selectedQuantity)
              addedToCartSnackbar = true
            },
            enabled = product.isInStock,
            modifier = Modifier
              .weight(1f)
              .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = LightGoldTint,
              contentColor = PureBlack
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
          ) {
            Icon(
              imageVector = Icons.Outlined.AddShoppingCart,
              contentDescription = null,
              tint = GoldDark,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Add to Cart",
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
          }

          // Buy Now
          Button(
            onClick = {
              viewModel.addToCart(product, selectedSize, selectedColor, selectedQuantity)
              onBuyNowClick()
            },
            enabled = product.isInStock,
            modifier = Modifier
              .weight(1f)
              .height(48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = GoldPrimary,
              contentColor = PureBlack
            )
          ) {
            Text(
              text = "Buy Now",
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
          }
        }
      }
    }
  ) { paddingValues ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .padding(paddingValues),
      contentPadding = PaddingValues(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      // 1. Added to Cart Toast Banner
      if (addedToCartSnackbar) {
        item {
          Surface(
            color = Color(0xFFECFDF5),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF10B981)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(imageVector = Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(16.dp))
                Text("Item added to cart!", color = Color(0xFF065F46), fontSize = 12.sp, fontWeight = FontWeight.Bold)
              }
              Text(
                text = "View Cart",
                color = GoldDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onCartClick() }
              )
            }
          }
        }
      }

      // 2. Large Image Showcase
      item {
        val currentImageName = product.images.getOrNull(activeImageIndex) ?: product.images.firstOrNull() ?: ""

        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .background(LightSurfaceVariant)
        ) {
          ProductImageView(
            imageSource = currentImageName,
            contentDescription = product.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
          )

          // Discount Tag
          if (product.discountPercent > 0) {
            Surface(
              color = RedDiscount,
              shape = RoundedCornerShape(bottomEnd = 12.dp),
              modifier = Modifier.align(Alignment.TopStart)
            ) {
              Text(
                text = "SAVE ${product.discountPercent}%",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
              )
            }
          }

          // Wishlist Heart button
          IconButton(
            onClick = { viewModel.toggleWishlist(product.id) },
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(12.dp)
              .size(40.dp)
              .background(PureWhite.copy(alpha = 0.92f), CircleShape)
              .border(1.dp, LightCardBorder, CircleShape)
          ) {
            Icon(
              imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
              contentDescription = "Wishlist",
              tint = if (isWishlisted) RedDiscount else PureBlack,
              modifier = Modifier.size(22.dp)
            )
          }
        }
      }

      // 3. Thumbnails Row (if multiple images)
      if (product.images.size > 1) {
        item {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            items(product.images.indices.toList()) { index ->
              val thumbName = product.images[index]

              Box(
                modifier = Modifier
                  .size(60.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .border(
                    width = if (activeImageIndex == index) 2.dp else 1.dp,
                    color = if (activeImageIndex == index) GoldPrimary else LightCardBorder,
                    shape = RoundedCornerShape(8.dp)
                  )
                  .clickable { activeImageIndex = index }
              ) {
                ProductImageView(
                  imageSource = thumbName,
                  contentDescription = null,
                  modifier = Modifier.fillMaxSize(),
                  contentScale = ContentScale.Crop
                )
              }
            }
          }
        }
      }

      // 4. Product Title, Brand, SKU, Price & Stock
      item {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = product.brand.uppercase(),
              style = MaterialTheme.typography.labelMedium,
              color = GoldDark,
              fontWeight = FontWeight.Bold,
              letterSpacing = 1.sp
            )

            Text(
              text = "SKU: ${product.sku}",
              style = MaterialTheme.typography.labelSmall,
              color = TextMutedLight
            )
          }

          Text(
            text = product.name,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            color = PureBlack
          )

          // Rating Row (shown ONLY when genuine customer reviews exist)
          val displayReviewCount = if (reviews.isNotEmpty()) reviews.size else product.reviewCount
          val displayRating = remember(reviews, product.rating, product.reviewCount) {
            when {
              reviews.isNotEmpty() -> {
                val avg = reviews.map { it.rating.toDouble() }.average()
                (kotlin.math.round(avg * 10.0) / 10.0).toFloat()
              }
              product.reviewCount > 0 && product.rating > 0f -> product.rating
              else -> 0f
            }
          }
          if (displayReviewCount > 0 && displayRating > 0f) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.testTag("product_detail_rating_row")
            ) {
              Icon(imageVector = Icons.Default.Star, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(16.dp))
              Text(
                String.format(java.util.Locale.US, "%.1f", displayRating),
                color = PureBlack,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
              )
              Text(
                if (displayReviewCount == 1) "(1 customer review)" else "($displayReviewCount customer reviews)",
                color = TextSecondaryLight,
                fontSize = 13.sp
              )
            }
          }

          Spacer(modifier = Modifier.height(4.dp))

          // Price and Stock
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Text(
                text = CurrencyFormatter.format(product.currentPrice),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = PureBlack
              )

              if (product.salePrice != null && product.salePrice < product.price) {
                Text(
                  text = CurrencyFormatter.format(product.price),
                  style = MaterialTheme.typography.titleMedium,
                  textDecoration = TextDecoration.LineThrough,
                  color = TextMutedLight
                )
              }
            }

            // Stock Badge
            if (product.stock > 0) {
              Surface(
                color = if (product.isLowStock) Color(0xFFFFF7ED) else Color(0xFFECFDF5),
                shape = RoundedCornerShape(6.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, if (product.isLowStock) OrangeWarning else Color(0xFF10B981))
              ) {
                Text(
                  text = if (product.isLowStock) "Only ${product.stock} Left" else "In Stock (${product.stock})",
                  color = if (product.isLowStock) Color(0xFFC2410C) else Color(0xFF065F46),
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
              }
            } else {
              Surface(
                color = Color(0xFFFEF2F2),
                shape = RoundedCornerShape(6.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount)
              ) {
                Text(
                  text = "Out of Stock",
                  color = RedDiscount,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
              }
            }
          }

          if (isOnActiveFlashSale && flashSaleSeconds > 0) {
            Surface(
              color = LightGoldTint,
              shape = RoundedCornerShape(8.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.FlashOn,
                  contentDescription = null,
                  tint = GoldPrimary,
                  modifier = Modifier.size(16.dp)
                )
                Text(
                  text = "${homepageFlashSaleState.title.ifBlank { "Flash Sale" }} • Ends in ${com.example.data.model.FlashSaleCalculator.formatCountdownHhMmSs(flashSaleSeconds.toLong())}",
                  color = GoldDark,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold
                )
              }
            }
          }
        }
      }

      // 4.5 Interactive Action Bar: Compare & Alerts (Price Drop & Back-in-Stock)
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          // Compare Toggle
          OutlinedButton(
            onClick = {
              val added = viewModel.toggleCompareProduct(product)
              Toast.makeText(
                context,
                if (added) "Added to Compare (${viewModel.compareProducts.value.size}/4)" else "Removed from comparison",
                Toast.LENGTH_SHORT
              ).show()
            },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = if (isCompared) LightGoldTint else PureWhite,
              contentColor = if (isCompared) GoldDark else PureBlack
            ),
            border = androidx.compose.foundation.BorderStroke(
              1.dp,
              if (isCompared) GoldPrimary else LightCardBorder
            ),
            modifier = Modifier.weight(1f).height(38.dp)
          ) {
            Icon(
              imageVector = if (isCompared) Icons.Filled.Compare else Icons.Outlined.Compare,
              contentDescription = null,
              tint = if (isCompared) GoldPrimary else PureBlack,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              if (isCompared) "In Compare" else "Compare",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold
            )
          }

          // Price Drop Alert
          OutlinedButton(
            onClick = {
              viewModel.toggleAlert(product, "PRICE_DROP") { added ->
                Toast.makeText(
                  context,
                  if (added) "Price drop alert set for ${product.name}!" else "Price alert removed.",
                  Toast.LENGTH_SHORT
                ).show()
              }
            },
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = if (hasPriceAlert) LightGoldTint else PureWhite,
              contentColor = if (hasPriceAlert) GoldDark else PureBlack
            ),
            border = androidx.compose.foundation.BorderStroke(
              1.dp,
              if (hasPriceAlert) GoldPrimary else LightCardBorder
            ),
            modifier = Modifier.weight(1f).height(38.dp)
          ) {
            Icon(
              imageVector = if (hasPriceAlert) Icons.Filled.NotificationsActive else Icons.Outlined.Notifications,
              contentDescription = null,
              tint = if (hasPriceAlert) GoldPrimary else PureBlack,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              if (hasPriceAlert) "Alert Set" else "Price Alert",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold
            )
          }

          // Back in Stock Alert (if low stock or out of stock)
          if (product.stock <= 5) {
            OutlinedButton(
              onClick = {
                viewModel.toggleAlert(product, "BACK_IN_STOCK") { added ->
                  Toast.makeText(
                    context,
                    if (added) "Back-in-stock alert set! We will notify you." else "Restock alert removed.",
                    Toast.LENGTH_SHORT
                  ).show()
                }
              },
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (hasStockAlert) Color(0xFFECFDF5) else PureWhite,
                contentColor = if (hasStockAlert) Color(0xFF065F46) else PureBlack
              ),
              border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (hasStockAlert) Color(0xFF10B981) else LightCardBorder
              ),
              modifier = Modifier.weight(1f).height(38.dp)
            ) {
              Icon(
                imageVector = Icons.Outlined.Inventory2,
                contentDescription = null,
                tint = if (hasStockAlert) Color(0xFF059669) else PureBlack,
                modifier = Modifier.size(16.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                if (hasStockAlert) "Restock On" else "Restock Alert",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
              )
            }
          }
        }
      }

      // 5. Size Selection
      if (product.sizes.isNotEmpty()) {
        item {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text("Select Size / Variant", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
              Text(
                text = "Size Guide",
                color = GoldDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                  .clickable { showSizeGuideDialog = true }
                  .padding(horizontal = 4.dp, vertical = 4.dp)
                  .testTag("product_size_guide_button")
              )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              items(product.sizes) { size ->
                val isSelected = selectedSize == size
                Surface(
                  onClick = { viewModel.selectedSize.value = size },
                  shape = RoundedCornerShape(8.dp),
                  color = if (isSelected) GoldPrimary else LightSurfaceVariant,
                  border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else LightCardBorder),
                  modifier = Modifier.height(40.dp)
                ) {
                  Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                  ) {
                    Text(
                      text = size,
                      color = PureBlack,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      fontSize = 13.sp
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 6. Color Selection
      if (product.colors.isNotEmpty()) {
        item {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("Select Color: $selectedColor", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              items(product.colors) { color ->
                val isSelected = selectedColor == color
                Surface(
                  onClick = { viewModel.selectedColor.value = color },
                  shape = RoundedCornerShape(8.dp),
                  color = if (isSelected) GoldPrimary else LightSurfaceVariant,
                  border = androidx.compose.foundation.BorderStroke(1.dp, if (isSelected) GoldPrimary else LightCardBorder),
                  modifier = Modifier.height(38.dp)
                ) {
                  Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                  ) {
                    Text(
                      text = color,
                      color = PureBlack,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      fontSize = 13.sp
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 7. Quantity Selector
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Quantity", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)

          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .background(LightSurfaceVariant)
              .border(1.dp, LightCardBorder, RoundedCornerShape(8.dp))
          ) {
            IconButton(
              onClick = {
                if (selectedQuantity > 1) viewModel.selectedQuantity.value--
              },
              modifier = Modifier.size(36.dp)
            ) {
              Icon(imageVector = Icons.Default.Remove, contentDescription = "Decrease", tint = PureBlack, modifier = Modifier.size(16.dp))
            }

            Text(
              text = "$selectedQuantity",
              color = PureBlack,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 12.dp)
            )

            IconButton(
              onClick = {
                if (selectedQuantity < product.stock) viewModel.selectedQuantity.value++
              },
              modifier = Modifier.size(36.dp)
            ) {
              Icon(imageVector = Icons.Default.Add, contentDescription = "Increase", tint = PureBlack, modifier = Modifier.size(16.dp))
            }
          }
        }
      }

      // 8. Description & Highlights Card
      item {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
          shape = RoundedCornerShape(12.dp)
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("Product Overview", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(
              text = product.description,
              color = TextSecondaryLight,
              style = MaterialTheme.typography.bodyMedium,
              lineHeight = 22.sp
            )
          }
        }
      }

      // 9. Customer Reviews Section
      item {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Customer Reviews (${reviews.size})", color = PureBlack, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)

            Button(
              onClick = { showWriteReviewDialog = true },
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.buttonColors(
                containerColor = LightGoldTint,
                contentColor = GoldDark
              ),
              border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              modifier = Modifier.height(32.dp)
            ) {
              Text("Write Review", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
          }

          if (reviews.isEmpty()) {
            Text("No customer reviews yet. Be the first to leave a review!", color = TextMutedLight, fontSize = 13.sp)
          } else {
            reviews.forEach { rev ->
              Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
                shape = RoundedCornerShape(10.dp)
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                      Text(rev.customerName, fontWeight = FontWeight.Bold, color = PureBlack, fontSize = 13.sp)
                      if (rev.isVerifiedPurchase) {
                        Surface(
                          color = Color(0xFFECFDF5),
                          shape = RoundedCornerShape(4.dp)
                        ) {
                          Text("Verified Buyer", color = Color(0xFF065F46), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                      }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                      repeat(rev.rating.toInt()) {
                        Icon(imageVector = Icons.Default.Star, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(12.dp))
                      }
                    }
                  }

                  Text(rev.reviewText, color = TextSecondaryLight, fontSize = 13.sp, lineHeight = 18.sp)
                }
              }
            }
          }
        }
      }

      // 11. Personalized Recommendations Carousel
      if (recommendedProducts.isNotEmpty()) {
        item {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text(
              text = "You May Also Like",
              color = PureBlack,
              fontWeight = FontWeight.Bold,
              style = MaterialTheme.typography.titleMedium,
              modifier = Modifier.padding(horizontal = 16.dp)
            )

            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              items(recommendedProducts) { recProduct ->
                ProductCard(
                  product = recProduct,
                  isWishlisted = wishlistedIds.contains(recProduct.id),
                  onProductClick = { viewModel.selectProduct(recProduct) },
                  onWishlistToggle = { viewModel.toggleWishlist(recProduct.id) },
                  onAddToCart = { viewModel.addToCart(recProduct) },
                  modifier = Modifier.width(170.dp)
                )
              }
            }
          }
        }
      }

      // 12. Recently Viewed Products Carousel
      if (otherRecentlyViewed.isNotEmpty()) {
        item {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Text(
              text = "Recently Viewed",
              color = PureBlack,
              fontWeight = FontWeight.Bold,
              style = MaterialTheme.typography.titleMedium,
              modifier = Modifier.padding(horizontal = 16.dp)
            )

            LazyRow(
              contentPadding = PaddingValues(horizontal = 16.dp),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              items(otherRecentlyViewed) { recentProduct ->
                ProductCard(
                  product = recentProduct,
                  isWishlisted = wishlistedIds.contains(recentProduct.id),
                  onProductClick = { viewModel.selectProduct(recentProduct) },
                  onWishlistToggle = { viewModel.toggleWishlist(recentProduct.id) },
                  onAddToCart = { viewModel.addToCart(recentProduct) },
                  modifier = Modifier.width(170.dp)
                )
              }
            }
          }
        }
      }
    }
  }

  // Write Review Dialog
  if (showWriteReviewDialog) {
    AlertDialog(
      onDismissRequest = { showWriteReviewDialog = false },
      containerColor = PureWhite,
      title = {
        Text("Write a Review", color = PureBlack, fontWeight = FontWeight.Bold)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          OutlinedTextField(
            value = reviewerName,
            onValueChange = { reviewerName = it },
            label = { Text("Your Name (e.g. Tariq from Lahore)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              unfocusedBorderColor = LightCardBorder,
              focusedTextColor = PureBlack,
              unfocusedTextColor = PureBlack
            )
          )

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text("Rating:", color = PureBlack)
            (1..5).forEach { star ->
              IconButton(onClick = { reviewRating = star.toFloat() }, modifier = Modifier.size(32.dp)) {
                Icon(
                  imageVector = if (star <= reviewRating) Icons.Default.Star else Icons.Outlined.StarBorder,
                  contentDescription = null,
                  tint = GoldPrimary
                )
              }
            }
          }

          OutlinedTextField(
            value = reviewText,
            onValueChange = { reviewText = it },
            label = { Text("Your Feedback & Experience") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              unfocusedBorderColor = LightCardBorder,
              focusedTextColor = PureBlack,
              unfocusedTextColor = PureBlack
            )
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (reviewText.isNotBlank()) {
              viewModel.submitReview(product.id, reviewerName, reviewRating, reviewText)
              showWriteReviewDialog = false
              reviewerName = ""
              reviewText = ""
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
        ) {
          Text("Submit Review", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showWriteReviewDialog = false }) {
          Text("Cancel", color = TextSecondaryLight)
        }
      }
    )
  }

  // Size Guide Modal
  if (showSizeGuideDialog) {
    AlertDialog(
      onDismissRequest = { showSizeGuideDialog = false },
      containerColor = PureWhite,
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(Icons.Outlined.Straighten, contentDescription = null, tint = GoldPrimary)
          Text("Arshad Collection Size Guide", color = PureBlack, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Eastern Apparel (Shalwar Kameez / Kurta / Abaya)", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
          Surface(
            color = LightSurfaceVariant,
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("• Small (S): Chest 38\" | Length 39\" | Shoulder 17\"", color = PureBlack, fontSize = 11.sp)
              Text("• Medium (M): Chest 40\" | Length 40\" | Shoulder 18\"", color = PureBlack, fontSize = 11.sp)
              Text("• Large (L): Chest 42\" | Length 41\" | Shoulder 19\"", color = PureBlack, fontSize = 11.sp)
              Text("• XL: Chest 44\" | Length 42\" | Shoulder 20\"", color = PureBlack, fontSize = 11.sp)
            }
          }
          Text("Luxury Home Textiles (Bedsheets & Curtains)", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
          Surface(
            color = LightSurfaceVariant,
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LightCardBorder),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("• Single: 60\" x 90\" + 1 Pillow Cover", color = PureBlack, fontSize = 11.sp)
              Text("• Queen: 90\" x 98\" + 2 Pillow Covers", color = PureBlack, fontSize = 11.sp)
              Text("• King: 96\" x 108\" + 2 Pillow Covers", color = PureBlack, fontSize = 11.sp)
            }
          }
          Text("Traditional Footwear (Peshawari Chappal & Khussa)", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
          Text("• Standard PK/EU sizes 39 to 44 (Fits true to size).", color = TextSecondaryLight, fontSize = 11.sp)
        }
      },
      confirmButton = {
        Button(
          onClick = { showSizeGuideDialog = false },
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = PureBlack)
        ) {
          Text("Got it", fontWeight = FontWeight.Bold)
        }
      }
    )
  }
}
