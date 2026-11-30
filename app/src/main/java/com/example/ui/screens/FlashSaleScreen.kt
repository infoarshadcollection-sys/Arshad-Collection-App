package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Product
import com.example.ui.components.ArshadTopBar
import com.example.ui.components.ProductCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import java.util.Locale

@Composable
fun FlashSaleScreen(
  viewModel: ShopViewModel,
  onBackClick: () -> Unit,
  onProductClick: (Product) -> Unit,
  onCartClick: () -> Unit,
  onWishlistClick: () -> Unit,
  onSearchClick: () -> Unit
) {
  val flashState by viewModel.homepageFlashSaleState.collectAsState()
  val flashSaleSeconds by viewModel.flashSaleSecondsLeft.collectAsState()
  val wishlistItems by viewModel.wishlistItems.collectAsState()
  val cartItems by viewModel.cartItems.collectAsState()

  val wishlistedIds = remember(wishlistItems) { wishlistItems.map { it.product.id }.toSet() }
  val totalCartCount = remember(cartItems) { cartItems.sumOf { it.quantity } }

  val hours = (flashSaleSeconds / 3600).coerceAtLeast(0)
  val minutes = ((flashSaleSeconds % 3600) / 60).coerceAtLeast(0)
  val seconds = (flashSaleSeconds % 60).coerceAtLeast(0)

  Scaffold(
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      ArshadTopBar(
        title = flashState.title.ifBlank { "Flash Sale" },
        showBackButton = true,
        onBackClick = onBackClick,
        onSearchClick = onSearchClick,
        onWishlistClick = onWishlistClick,
        onCartClick = onCartClick,
        wishlistCount = wishlistItems.size,
        cartCount = totalCartCount
      )
    }
  ) { paddingValues ->
    if (flashState.products.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(paddingValues)
          .padding(24.dp),
        contentAlignment = Alignment.Center
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Icon(
            imageVector = Icons.Default.FlashOff,
            contentDescription = null,
            tint = GoldPrimary.copy(alpha = 0.7f),
            modifier = Modifier.size(48.dp)
          )
          Text(
            text = "No Active Flash Sale Right Now",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
          )
          Text(
            text = "Check back soon for limited-time luxury deals or browse our full catalog.",
            color = TextSecondaryDark,
            fontSize = 13.sp,
            textAlign = TextAlign.Center
          )
          Button(
            onClick = onBackClick,
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            shape = RoundedCornerShape(10.dp)
          ) {
            Text("Continue Shopping", fontWeight = FontWeight.Bold)
          }
        }
      }
    } else {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 165.dp),
        modifier = Modifier
          .fillMaxSize()
          .padding(paddingValues)
          .testTag("flash_sale_view_all_grid"),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          Surface(
            color = BlackSurfaceVariant.copy(alpha = 0.7f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
              ) {
                Icon(
                  imageVector = Icons.Default.FlashOn,
                  contentDescription = null,
                  tint = GoldWarm,
                  modifier = Modifier.size(22.dp)
                )
                Column {
                  Text(
                    text = flashState.title.ifBlank { "Flash Sale" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                  )
                  Text(
                    text = "${flashState.products.size} limited-time offers",
                    color = TextSecondaryDark,
                    fontSize = 11.sp
                  )
                }
              }

              Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                TimerBox(String.format(Locale.US, "%02d", hours))
                Text(":", color = GoldPrimary, fontWeight = FontWeight.Bold)
                TimerBox(String.format(Locale.US, "%02d", minutes))
                Text(":", color = GoldPrimary, fontWeight = FontWeight.Bold)
                TimerBox(String.format(Locale.US, "%02d", seconds))
              }
            }
          }
        }

        items(flashState.products, key = { it.id }) { product ->
          ProductCard(
            product = product,
            isWishlisted = wishlistedIds.contains(product.id),
            onProductClick = { onProductClick(product) },
            onWishlistToggle = { viewModel.toggleWishlist(product.id) },
            onAddToCart = { viewModel.addToCart(product) },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("flash_sale_view_all_item_${product.id}")
          )
        }
      }
    }
  }
}
