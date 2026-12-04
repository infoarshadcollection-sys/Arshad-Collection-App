package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import coil.compose.SubcomposeAsyncImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Category
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.ui.theme.*
import com.example.util.CurrencyFormatter

/**
 * Maps store category identifiers/names to website-matched Material Icons.
 * Defaults to the 4-square GridView icon used across arshadcollection.store.
 */
fun categoryIconFor(categoryId: String, categoryName: String): ImageVector {
  val key = "$categoryId $categoryName".lowercase()
  return when {
    key.contains("men") || key.contains("gent") || key.contains("kurta") ||
      key.contains("sherwani") || key.contains("waistcoat") ||
      key.contains("women") || key.contains("ladies") || key.contains("abaya") ||
      key.contains("lawn") || key.contains("shalwar") || key.contains("kameez") ||
      key.contains("fashion") || key.contains("apparel") || key.contains("cloth") ||
      key.contains("stitch") || key.contains("pret") || key.contains("bridal") -> Icons.Outlined.Checkroom

    key.contains("kid") || key.contains("child") || key.contains("baby") ||
      key.contains("boy") || key.contains("girl") -> Icons.Outlined.ChildCare

    key.contains("foot") || key.contains("shoe") || key.contains("chappal") ||
      key.contains("sandal") || key.contains("khussa") || key.contains("heel") ||
      key.contains("sneaker") -> Icons.Outlined.DirectionsRun

    key.contains("watch") || key.contains("time") -> Icons.Outlined.Watch

    key.contains("jewel") || key.contains("ring") || key.contains("bangle") ||
      key.contains("necklace") || key.contains("accessor") -> Icons.Outlined.Diamond

    key.contains("bag") || key.contains("purse") || key.contains("wallet") ||
      key.contains("clutch") || key.contains("luggage") -> Icons.Outlined.ShoppingBag

    key.contains("beauty") || key.contains("cosmetic") || key.contains("skin") ||
      key.contains("makeup") || key.contains("perfume") || key.contains("fragrance") ||
      key.contains("attar") -> Icons.Outlined.Spa

    key.contains("bed") || key.contains("sheet") || key.contains("curtain") ||
      key.contains("textile") || key.contains("linen") || key.contains("towel") ||
      key.contains("home") -> Icons.Outlined.Bed

    key.contains("crockery") || key.contains("kitchen") || key.contains("dining") ||
      key.contains("pottery") || key.contains("tea") || key.contains("handicraft") ||
      key.contains("cultural") || key.contains("heritage") || key.contains("decor") -> Icons.Outlined.LocalCafe

    key.contains("electron") || key.contains("tech") || key.contains("gadget") ||
      key.contains("mobile") || key.contains("phone") || key.contains("smart") -> Icons.Outlined.Devices

    key.contains("gift") || key.contains("deal") || key.contains("sale") ||
      key.contains("flash") || key.contains("bundle") -> Icons.Outlined.LocalOffer

    else -> Icons.Filled.GridView
  }
}

@Composable
fun ArshadBrandLogo(
  modifier: Modifier = Modifier,
  size: Int = 40
) {
  Box(
    modifier = modifier
      .size(size.dp)
      .aspectRatio(1f),
    contentAlignment = Alignment.Center
  ) {
    Image(
      painter = painterResource(id = com.example.R.drawable.arshad_official_logo),
      contentDescription = "Arshad Collection™ Official Logo",
      modifier = Modifier
        .fillMaxSize()
        .aspectRatio(1f),
      contentScale = ContentScale.Fit
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArshadTopBar(
  title: String? = null,
  showBackButton: Boolean = false,
  onBackClick: () -> Unit = {},
  wishlistCount: Int = 0,
  cartCount: Int = 0,
  notificationCount: Int = 0,
  onSearchClick: () -> Unit = {},
  onWishlistClick: () -> Unit = {},
  onCartClick: () -> Unit = {},
  onNotificationClick: () -> Unit = {}
) {
  Surface(
    color = PureWhite,
    tonalElevation = 0.dp,
    shadowElevation = 1.dp,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f)
        ) {
          if (showBackButton) {
            IconButton(
              onClick = onBackClick,
              modifier = Modifier.size(40.dp)
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = PureBlack
              )
            }
          }
          ArshadBrandLogo(size = 38)

          Column {
            Text(
              text = title ?: "ARSHAD COLLECTION™",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = PureBlack,
              letterSpacing = 0.5.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            if (title == null) {
              Text(
                text = "STYLE • QUALITY • TRUST",
                style = MaterialTheme.typography.labelSmall,
                color = GoldPrimary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          IconButton(
            onClick = onSearchClick,
            modifier = Modifier.size(40.dp)
          ) {
            Icon(
              imageVector = Icons.Default.Search,
              contentDescription = "Search",
              tint = PureBlack
            )
          }

          IconButton(
            onClick = onWishlistClick,
            modifier = Modifier.size(40.dp)
          ) {
            BadgedBox(
              badge = {
                if (wishlistCount > 0) {
                  Badge(
                    containerColor = GoldPrimary,
                    contentColor = PureBlack
                  ) {
                    Text(text = wishlistCount.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                  }
                }
              }
            ) {
              Icon(
                imageVector = if (wishlistCount > 0) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = "Wishlist",
                tint = if (wishlistCount > 0) RedDiscount else PureBlack
              )
            }
          }

          IconButton(
            onClick = onCartClick,
            modifier = Modifier.size(40.dp)
          ) {
            BadgedBox(
              badge = {
                if (cartCount > 0) {
                  Badge(
                    containerColor = GoldPrimary,
                    contentColor = PureBlack
                  ) {
                    Text(text = cartCount.toString(), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                  }
                }
              }
            ) {
              Icon(
                imageVector = Icons.Outlined.ShoppingBag,
                contentDescription = "Cart",
                tint = PureBlack
              )
            }
          }
        }
      }
      HorizontalDivider(color = LightDivider, thickness = 1.dp)
    }
  }
}

@Composable
fun ProductCard(
  product: Product,
  isWishlisted: Boolean = false,
  onProductClick: () -> Unit,
  onWishlistToggle: () -> Unit,
  onAddToCart: () -> Unit,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable { onProductClick() }
      .border(1.dp, LightCardBorder, RoundedCornerShape(14.dp)),
    colors = CardDefaults.cardColors(
      containerColor = PureWhite
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
  ) {
    Column(
      modifier = Modifier.fillMaxWidth()
    ) {
      // Product Image Container with Badges
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(170.dp)
          .background(LightSurfaceVariant)
      ) {
        ProductImageView(
          imageSource = product.images.firstOrNull() ?: "",
          contentDescription = product.name,
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop
        )

        // Discount Tag
        if (product.discountPercent > 0) {
          Surface(
            color = RedDiscount,
            shape = RoundedCornerShape(topStart = 0.dp, bottomEnd = 10.dp),
            modifier = Modifier.align(Alignment.TopStart)
          ) {
            Text(
              text = "-${product.discountPercent}%",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
          }
        }

        // Stock status badge
        if (!product.isInStock) {
          Surface(
            color = PureWhite.copy(alpha = 0.94f),
            shape = RoundedCornerShape(4.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount.copy(alpha = 0.4f)),
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(8.dp)
          ) {
            Text(
              text = "Out of Stock",
              color = RedDiscount,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        } else if (product.isLowStock) {
          Surface(
            color = OrangeWarning.copy(alpha = 0.95f),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
              .align(Alignment.BottomStart)
              .padding(8.dp)
          ) {
            Text(
              text = "Only ${product.stock} left",
              color = Color.White,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }

        // Wishlist Button
        IconButton(
          onClick = onWishlistToggle,
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .size(34.dp)
            .background(PureWhite.copy(alpha = 0.92f), CircleShape)
            .border(1.dp, LightCardBorder, CircleShape)
        ) {
          Icon(
            imageVector = if (isWishlisted) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = "Wishlist",
            tint = if (isWishlisted) RedDiscount else PureBlack,
            modifier = Modifier.size(18.dp)
          )
        }
      }

      // Product Details
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Text(
          text = product.brand,
          style = MaterialTheme.typography.labelSmall,
          color = GoldDark,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1
        )

        Text(
          text = product.name,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = PureBlack,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          minLines = 2
        )

        // Rating (shown only when genuine reviews exist)
        if (product.reviewCount > 0 && product.rating > 0f) {
          val formattedRating = String.format(java.util.Locale.US, "%.1f", product.rating)
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.testTag("product_card_rating_${product.id}")
          ) {
            Icon(
              imageVector = Icons.Default.Star,
              contentDescription = null,
              tint = GoldPrimary,
              modifier = Modifier.size(14.dp)
            )
            Text(
              text = formattedRating,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color = PureBlack
            )
            Text(
              text = "(${product.reviewCount})",
              fontSize = 11.sp,
              color = TextSecondaryLight
            )
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Price Row
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = CurrencyFormatter.format(product.currentPrice),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = PureBlack
          )

          if (product.salePrice != null && product.salePrice < product.price) {
            Text(
              text = CurrencyFormatter.format(product.price),
              style = MaterialTheme.typography.bodySmall,
              textDecoration = TextDecoration.LineThrough,
              color = TextMutedLight
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Quick Add to Cart button
        Button(
          onClick = onAddToCart,
          enabled = product.isInStock,
          modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = GoldPrimary,
            contentColor = PureBlack,
            disabledContainerColor = LightSurfaceVariant,
            disabledContentColor = TextMutedLight
          ),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
        ) {
          Icon(
            imageVector = Icons.Outlined.AddShoppingCart,
            contentDescription = null,
            modifier = Modifier.size(14.dp)
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = if (product.isInStock) "Add to Cart" else "Unavailable",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
fun CategoryChip(
  category: Category,
  isSelected: Boolean = false,
  onClick: () -> Unit
) {
  val catIcon = remember(category.id, category.name) {
    categoryIconFor(category.id, category.name)
  }
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .width(86.dp)
      .clickable { onClick() }
  ) {
    Box(
      modifier = Modifier.size(66.dp),
      contentAlignment = Alignment.Center
    ) {
      Box(
        modifier = Modifier
          .size(64.dp)
          .clip(CircleShape)
          .background(if (isSelected) LightGoldTint else LightSurfaceVariant)
          .border(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) GoldPrimary else LightCardBorder,
            shape = CircleShape
          ),
        contentAlignment = Alignment.Center
      ) {
        ProductImageView(
          imageSource = category.imageResName,
          contentDescription = category.name,
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
          fallbackIcon = catIcon
        )
      }

      // Website-matched category icon badge
      Box(
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .size(22.dp)
          .clip(CircleShape)
          .background(if (isSelected) GoldPrimary else PureWhite)
          .border(1.dp, GoldPrimary, CircleShape),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = catIcon,
          contentDescription = null,
          tint = if (isSelected) PureBlack else GoldDark,
          modifier = Modifier.size(12.dp)
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text(
      text = category.name,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
      color = if (isSelected) GoldDark else PureBlack,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 2,
      minLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 2.dp)
    )
  }
}

@Composable
fun CategoryCard(
  category: Category,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val catIcon = remember(category.id, category.name) {
    categoryIconFor(category.id, category.name)
  }
  Card(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable { onClick() }
      .border(1.dp, LightCardBorder, RoundedCornerShape(14.dp)),
    colors = CardDefaults.cardColors(containerColor = PureWhite),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Box(
        modifier = Modifier.size(72.dp),
        contentAlignment = Alignment.Center
      ) {
        Box(
          modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(LightSurfaceVariant)
            .border(1.5.dp, GoldPrimary, CircleShape),
          contentAlignment = Alignment.Center
        ) {
          ProductImageView(
            imageSource = category.imageResName,
            contentDescription = category.name,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            fallbackIcon = catIcon
          )
        }

        Box(
          modifier = Modifier
            .align(Alignment.BottomEnd)
            .size(24.dp)
            .clip(CircleShape)
            .background(GoldPrimary)
            .border(1.5.dp, PureWhite, CircleShape),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = catIcon,
            contentDescription = null,
            tint = PureBlack,
            modifier = Modifier.size(13.dp)
          )
        }
      }

      Text(
        text = category.name,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = PureBlack,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
      )

      Surface(
        color = LightGoldTint,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.35f))
      ) {
        Text(
          text = "${category.productCount} Items",
          color = GoldDark,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
      }
    }
  }
}

@Composable
fun OrderStatusTimeline(
  currentStatus: OrderStatus,
  modifier: Modifier = Modifier
) {
  val steps = listOf(
    OrderStatus.PENDING,
    OrderStatus.CONFIRMED,
    OrderStatus.PROCESSING,
    OrderStatus.PACKED,
    OrderStatus.SHIPPED,
    OrderStatus.OUT_FOR_DELIVERY,
    OrderStatus.DELIVERED
  )

  val activeIndex = currentStatus.stepIndex

  Column(modifier = modifier.fillMaxWidth()) {
    steps.forEachIndexed { index, step ->
      val isCompleted = activeIndex >= step.stepIndex && activeIndex >= 0
      val isCurrent = activeIndex == step.stepIndex
      val isCancelled = currentStatus == OrderStatus.CANCELLED || currentStatus == OrderStatus.RETURNED

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        // Step Icon Indicator
        Box(
          modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(
              when {
                isCancelled -> RedDiscount.copy(alpha = 0.14f)
                isCurrent -> GoldPrimary
                isCompleted -> GreenStock
                else -> LightSurfaceVariant
              }
            )
            .border(
              width = 1.dp,
              color = when {
                isCancelled -> RedDiscount
                isCurrent -> GoldPrimary
                isCompleted -> GreenStock
                else -> LightCardBorder
              },
              shape = CircleShape
            ),
          contentAlignment = Alignment.Center
        ) {
          if (isCompleted && !isCurrent) {
            Icon(
              imageVector = Icons.Default.Check,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(16.dp)
            )
          } else {
            Text(
              text = "${index + 1}",
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = if (isCurrent) PureBlack else TextSecondaryLight
            )
          }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = step.displayName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
            color = when {
              isCurrent -> GoldDark
              isCompleted -> PureBlack
              else -> TextMutedLight
            }
          )
        }

        if (isCurrent) {
          Surface(
            color = LightGoldTint,
            shape = RoundedCornerShape(6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.4f))
          ) {
            Text(
              text = "Current State",
              color = GoldDark,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
fun EmptyStateView(
  icon: ImageVector,
  title: String,
  subtitle: String,
  actionText: String? = null,
  onActionClick: () -> Unit = {},
  modifier: Modifier = Modifier
) {
  Box(
    modifier = modifier
      .fillMaxSize()
      .background(PureWhite)
      .padding(32.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center
    ) {
      Box(
        modifier = Modifier
          .size(88.dp)
          .clip(CircleShape)
          .background(LightGoldTint)
          .border(1.dp, GoldPrimary.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = GoldPrimary,
          modifier = Modifier.size(44.dp)
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = PureBlack,
        textAlign = TextAlign.Center
      )

      Spacer(modifier = Modifier.height(8.dp))

      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondaryLight,
        textAlign = TextAlign.Center
      )

      if (actionText != null) {
        Spacer(modifier = Modifier.height(24.dp))
        Button(
          onClick = onActionClick,
          colors = ButtonDefaults.buttonColors(
            containerColor = GoldPrimary,
            contentColor = PureBlack
          ),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
        ) {
          Text(text = actionText, fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}
