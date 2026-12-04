package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Product
import com.example.ui.theme.*
import com.example.util.CurrencyFormatter

@Composable
fun ProductComparisonDialog(
  products: List<Product>,
  onDismiss: () -> Unit,
  onAddToCart: (Product) -> Unit,
  onRemoveProduct: (Long) -> Unit,
  onClearAll: () -> Unit
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.96f)
        .fillMaxHeight(0.88f)
        .clip(RoundedCornerShape(16.dp))
        .border(1.dp, GoldPrimary.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
      color = PureWhite
    ) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(16.dp)
      ) {
        // Top Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Outlined.Compare, contentDescription = null, tint = GoldPrimary)
            Text(
              "Product Comparison (${products.size}/4)",
              fontWeight = FontWeight.Bold,
              color = PureBlack,
              fontSize = 17.sp
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (products.isNotEmpty()) {
              TextButton(onClick = onClearAll) {
                Text("Clear All", color = TextSecondaryLight, fontSize = 12.sp)
              }
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Default.Close, contentDescription = "Close", tint = PureBlack)
            }
          }
        }

        HorizontalDivider(color = LightDivider, modifier = Modifier.padding(vertical = 10.dp))

        if (products.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
            contentAlignment = Alignment.Center
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(Icons.Outlined.Compare, contentDescription = null, tint = TextMutedLight, modifier = Modifier.size(48.dp))
              Text("No products selected for comparison", color = PureBlack, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
              Text("Tap 'Compare' on any product page to see side-by-side details.", color = TextMutedLight, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
          }
        } else {
          // Comparison Table
          val hScroll = rememberScrollState()
          val vScroll = rememberScrollState()

          Column(
            modifier = Modifier
              .weight(1f)
              .verticalScroll(vScroll)
              .horizontalScroll(hScroll)
          ) {
            // Header Row with Images & Remove Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              Box(modifier = Modifier.width(110.dp).padding(top = 20.dp)) {
                Text("Feature", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
              }

              products.forEach { p ->
                Column(
                  modifier = Modifier.width(160.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  Box(
                    modifier = Modifier
                      .size(110.dp)
                      .clip(RoundedCornerShape(8.dp))
                      .background(LightSurfaceVariant)
                  ) {
                    ProductImageView(
                      imageSource = p.images.firstOrNull() ?: "",
                      contentDescription = p.name,
                      modifier = Modifier.fillMaxSize()
                    )

                    IconButton(
                      onClick = { onRemoveProduct(p.id) },
                      modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(24.dp)
                        .background(PureWhite.copy(alpha = 0.9f), RoundedCornerShape(4.dp))
                    ) {
                      Icon(Icons.Default.Close, contentDescription = "Remove", tint = PureBlack, modifier = Modifier.size(14.dp))
                    }
                  }

                  Text(
                    p.name,
                    color = PureBlack,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center
                  )
                }
              }
            }

            HorizontalDivider(color = LightDivider, modifier = Modifier.padding(vertical = 8.dp))

            // Compare Attributes
            ComparisonRow(label = "Price", products = products) { p ->
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(CurrencyFormatter.format(p.currentPrice), color = GoldDark, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                if (p.discountPercent > 0) {
                  Text("${p.discountPercent}% OFF", color = Color(0xFF065F46), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
              }
            }

            ComparisonRow(label = "Stock Status", products = products) { p ->
              val inStock = p.stock > 0
              Surface(
                color = if (inStock) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                shape = RoundedCornerShape(4.dp)
              ) {
                Text(
                  if (inStock) "In Stock (${p.stock})" else "Out of Stock",
                  color = if (inStock) Color(0xFF065F46) else RedDiscount,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }

            ComparisonRow(label = "Customer Rating", products = products) { p ->
              if (p.reviewCount > 0 && p.rating > 0f) {
                val formatted = String.format(java.util.Locale.US, "%.1f", p.rating)
                val label = if (p.reviewCount == 1) "review" else "reviews"
                Text("★ $formatted (${p.reviewCount} $label)", color = PureBlack, fontSize = 11.sp)
              } else {
                Text("No reviews yet", color = TextMutedLight, fontSize = 11.sp)
              }
            }

            ComparisonRow(label = "Sizes", products = products) { p ->
              Text(
                if (p.sizes.isNotEmpty()) p.sizes.joinToString(", ") else "Standard Size",
                color = TextSecondaryLight,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
              )
            }

            ComparisonRow(label = "Available Colors", products = products) { p ->
              Text(
                if (p.colors.isNotEmpty()) p.colors.joinToString(", ") else "Single Color",
                color = TextSecondaryLight,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
              )
            }

            ComparisonRow(label = "Category", products = products) { p ->
              Text(p.categoryId.replace("_", " ").capitalize(), color = TextSecondaryLight, fontSize = 11.sp)
            }

            ComparisonRow(label = "Description", products = products) { p ->
              Text(
                p.shortDescription.ifBlank { p.description.take(50) + "..." },
                color = TextMutedLight,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp
              )
            }

            HorizontalDivider(color = LightDivider, modifier = Modifier.padding(vertical = 8.dp))

            // Action Row: Add to Cart
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
              Box(modifier = Modifier.width(110.dp)) {
                Text("Action", color = GoldDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              }
              products.forEach { p ->
                Box(modifier = Modifier.width(160.dp)) {
                  Button(
                    onClick = { onAddToCart(p) },
                    enabled = p.stock > 0,
                    colors = ButtonDefaults.buttonColors(
                      containerColor = GoldPrimary,
                      contentColor = PureBlack
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().height(36.dp)
                  ) {
                    Icon(Icons.Outlined.ShoppingCart, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add to Cart", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ComparisonRow(
  label: String,
  products: List<Product>,
  content: @Composable (Product) -> Unit
) {
  Row(
    modifier = Modifier
      .padding(vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = label,
      color = PureBlack,
      fontWeight = FontWeight.SemiBold,
      fontSize = 12.sp,
      modifier = Modifier.width(110.dp)
    )

    products.forEach { p ->
      Box(
        modifier = Modifier.width(160.dp),
        contentAlignment = Alignment.Center
      ) {
        content(p)
      }
    }
  }
  HorizontalDivider(color = LightDivider)
}
