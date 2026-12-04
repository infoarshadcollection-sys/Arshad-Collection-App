package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.AdMobBanner
import com.example.ui.components.ArshadTopBar
import com.example.ui.components.ProductComparisonDialog
import com.example.util.localizedString
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel

data class NavItem(
  val title: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val badgeCount: Int = 0
)

@Composable
fun MainScreen(
  viewModel: ShopViewModel = viewModel()
) {
  val currentScreen by viewModel.currentScreen.collectAsState()
  val selectedTab by viewModel.selectedTab.collectAsState()
  val wishlistItems by viewModel.wishlistItems.collectAsState()
  val cartItems by viewModel.cartItems.collectAsState()
  val notifications by viewModel.notifications.collectAsState()
  val isUserLoggedIn by viewModel.isUserLoggedIn.collectAsState()
  val authSuccessMessage by viewModel.authSuccessMessage.collectAsState()
  val isAiAssistantOpen by viewModel.isAiAssistantOpen.collectAsState()
  val spinStatus by viewModel.spinStatus.collectAsState()
  val isSpinPopupOpen by viewModel.isSpinPopupOpen.collectAsState()

  val totalCartCount = remember(cartItems) { cartItems.sumOf { it.quantity } }
  val wishlistCount = remember(wishlistItems) { wishlistItems.size }
  val compareProducts by viewModel.compareProducts.collectAsState()
  val isCompareModalOpen by viewModel.isCompareModalOpen.collectAsState()
  val appLanguage by viewModel.appLanguage.collectAsState()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var loginPrefilledEmail by remember { mutableStateOf("") }

  LaunchedEffect(currentScreen) {
    if (currentScreen == "main") {
      viewModel.refreshSpinStatus()
    }
  }

  LaunchedEffect(authSuccessMessage) {
    authSuccessMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearAuthMessages()
    }
  }

  // Screen level back handling
  BackHandler(enabled = currentScreen != "main") {
    when (currentScreen) {
      "product_detail", "checkout", "order_confirmation", "flash_sale" -> {
        viewModel.currentScreen.value = "main"
      }
      "orders" -> {
        viewModel.currentScreen.value = "main"
        viewModel.selectedTab.value = 4 // Account tab
      }
      "order_detail" -> {
        viewModel.currentScreen.value = "orders"
      }
      "register", "forgot_password" -> {
        viewModel.currentScreen.value = "login"
      }
      "login" -> {
        viewModel.currentScreen.value = "main"
      }
      else -> {
        viewModel.currentScreen.value = "main"
      }
    }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    when (currentScreen) {
      "splash" -> {
        SplashScreen(
          onSplashFinished = {
            if (isUserLoggedIn) {
              viewModel.currentScreen.value = "main"
            } else if (viewModel.isOnboardingCompleted.value) {
              viewModel.currentScreen.value = "main"
            } else {
              viewModel.currentScreen.value = "onboarding"
            }
          }
        )
      }

      "onboarding" -> {
        OnboardingScreen(
          onFinishOnboarding = {
            viewModel.setOnboardingCompleted()
            viewModel.currentScreen.value = if (isUserLoggedIn) "main" else "login"
          }
        )
      }

    "login" -> {
      LoginScreen(
        viewModel = viewModel,
        onNavigateToRegister = { viewModel.currentScreen.value = "register" },
        onLoginSuccess = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        },
        onContinueAsGuest = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        },
        prefilledEmail = loginPrefilledEmail
      )
    }

    "register" -> {
      RegisterScreen(
        viewModel = viewModel,
        onNavigateToLogin = { viewModel.currentScreen.value = "login" },
        onRegisterSuccess = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        },
        onContinueAsGuest = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        }
      )
    }

    "forgot_password" -> {
      ForgotPasswordScreen(
        viewModel = viewModel,
        onNavigateToLogin = { prefilledEmail ->
          loginPrefilledEmail = prefilledEmail
          viewModel.currentScreen.value = "login"
        }
      )
    }

    "flash_sale" -> {
      FlashSaleScreen(
        viewModel = viewModel,
        onBackClick = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        },
        onProductClick = { viewModel.selectProduct(it) },
        onCartClick = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 3
        },
        onWishlistClick = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 4
        },
        onSearchClick = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 2
        }
      )
    }

    "product_detail" -> {
      ProductDetailScreen(
        viewModel = viewModel,
        onBackClick = { viewModel.currentScreen.value = "main" },
        onCartClick = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 3 // Cart tab
        },
        onBuyNowClick = {
          viewModel.currentScreen.value = "checkout"
        }
      )
    }

    "checkout" -> {
      CheckoutScreen(
        viewModel = viewModel,
        onBackClick = { viewModel.currentScreen.value = "main"; viewModel.selectedTab.value = 3 }
      )
    }

    "order_confirmation" -> {
      OrderConfirmationScreen(
        viewModel = viewModel,
        onContinueShopping = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        },
        onViewOrders = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 4
        }
      )
    }

    "order_detail" -> {
      OrderDetailScreen(
        viewModel = viewModel,
        onBackClick = {
          viewModel.currentScreen.value = "orders"
        }
      )
    }

    "orders" -> {
      OrdersScreen(
        viewModel = viewModel,
        onOrderClick = { ord ->
          viewModel.selectedOrder.value = ord
          viewModel.currentScreen.value = "order_detail"
        },
        onExploreProducts = {
          viewModel.currentScreen.value = "main"
          viewModel.selectedTab.value = 0
        }
      )
    }

    "main" -> {
      val navItems = listOf(
        NavItem(localizedString("nav_home"), Icons.Filled.Home, Icons.Outlined.Home),
        NavItem(localizedString("nav_categories"), Icons.Filled.GridView, Icons.Outlined.GridView),
        NavItem(localizedString("nav_search"), Icons.Filled.Search, Icons.Outlined.Search),
        NavItem(localizedString("nav_cart"), Icons.Filled.ShoppingBag, Icons.Outlined.ShoppingBag, badgeCount = totalCartCount),
        NavItem(localizedString("nav_account"), Icons.Filled.Person, Icons.Outlined.Person)
      )

      Scaffold(
        containerColor = PureWhite,
        snackbarHost = {
          SnackbarHost(
            hostState = snackbarHostState,
            snackbar = { data ->
              Snackbar(
                snackbarData = data,
                containerColor = PureBlack,
                contentColor = PureWhite,
                actionColor = GoldPrimary,
                shape = RoundedCornerShape(10.dp)
              )
            }
          )
        },
        topBar = {
          ArshadTopBar(
            title = when (selectedTab) {
              0 -> null // Shows luxury Brand Title + Subtitle
              1 -> "CATEGORIES"
              2 -> "SEARCH CATALOG"
              3 -> "MY SHOPPING CART"
              4 -> "MY ACCOUNT & SUPPORT"
              else -> "ARSHAD COLLECTION"
            },
            wishlistCount = wishlistCount,
            cartCount = totalCartCount,
            onSearchClick = { viewModel.selectedTab.value = 2 },
            onWishlistClick = { viewModel.selectedTab.value = 4 },
            onCartClick = { viewModel.selectedTab.value = 3 },
            onNotificationClick = {
              viewModel.selectedTab.value = 4
              viewModel.openNotificationsInbox()
            }
          )
        },
        bottomBar = {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(PureWhite)
          ) {
            AdMobBanner(
              adUnitId = "ca-app-pub-2503424820673070/9507910575",
              modifier = Modifier.fillMaxWidth()
            )
            HorizontalDivider(color = LightDivider, thickness = 1.dp)
            NavigationBar(
              containerColor = PureWhite,
              tonalElevation = 0.dp,
              modifier = Modifier.fillMaxWidth()
            ) {
              navItems.forEachIndexed { index, item ->
                val isSelected = selectedTab == index

                NavigationBarItem(
                  selected = isSelected,
                  onClick = { viewModel.selectedTab.value = index },
                  icon = {
                    BadgedBox(
                      badge = {
                        if (item.badgeCount > 0) {
                          Badge(
                            containerColor = GoldPrimary,
                            contentColor = PureBlack
                          ) {
                            Text("${item.badgeCount}", fontWeight = FontWeight.Bold, fontSize = 9.sp)
                          }
                        }
                      }
                    ) {
                      Icon(
                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = item.title,
                        tint = if (isSelected) GoldPrimary else PureBlack,
                        modifier = Modifier.size(22.dp)
                      )
                    }
                  },
                  alwaysShowLabel = true,
                  label = {
                    Text(
                      text = item.title,
                      fontSize = 9.sp,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      color = if (isSelected) GoldPrimary else PureBlack,
                      maxLines = 1,
                      softWrap = false,
                      letterSpacing = (-0.5).sp,
                      textAlign = TextAlign.Center,
                      overflow = TextOverflow.Ellipsis
                    )
                  },
                  colors = NavigationBarItemDefaults.colors(
                    indicatorColor = GoldPrimary.copy(alpha = 0.14f),
                    selectedIconColor = GoldPrimary,
                    unselectedIconColor = PureBlack,
                    selectedTextColor = GoldPrimary,
                    unselectedTextColor = PureBlack
                  )
                )
              }
            }
          }
        }
      ) { paddingValues ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
        ) {
          when (selectedTab) {
            0 -> HomeScreen(
              viewModel = viewModel,
              onProductClick = { viewModel.selectProduct(it) },
              onCategoryClick = {
                viewModel.selectedTab.value = 1
              },
              onViewAllClick = { section ->
                if (section.equals("Flash Sale", ignoreCase = true)) {
                  viewModel.currentScreen.value = "flash_sale"
                } else {
                  viewModel.selectedTab.value = 2
                }
              }
            )

            1 -> CategoriesScreen(
              viewModel = viewModel,
              onProductClick = { viewModel.selectProduct(it) }
            )

            2 -> SearchScreen(
              viewModel = viewModel,
              onProductClick = { viewModel.selectProduct(it) }
            )

            3 -> CartScreen(
              viewModel = viewModel,
              onProceedToCheckout = {
                viewModel.currentScreen.value = "checkout"
              },
              onExploreProducts = {
                viewModel.selectedTab.value = 0
              }
            )

            4 -> AccountScreen(
              viewModel = viewModel,
              onNavigateToOrders = {
                viewModel.currentScreen.value = "orders"
              },
              onNavigateToWishlist = {
                viewModel.selectedTab.value = 2 // Search/Wishlist explore
              }
            )
          }

          val showSpinFloatingButton = selectedTab == 0 && spinStatus.enabled && spinStatus.showOnHomepage

          // Floating Comparison Badge (Offset above Spin & Win button when both are visible)
          if (compareProducts.isNotEmpty()) {
            Surface(
              onClick = { viewModel.isCompareModalOpen.value = true },
              shape = RoundedCornerShape(20.dp),
              color = GoldPrimary,
              shadowElevation = 6.dp,
              modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = if (showSpinFloatingButton) 76.dp else 16.dp)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(Icons.Outlined.Compare, contentDescription = null, tint = PureBlack, modifier = Modifier.size(18.dp))
                Text("Compare (${compareProducts.size})", color = PureBlack, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
              }
            }
          }

          // Floating Spin & Win Button (Bottom-LEFT above bottom navigation bar on Home tab)
          if (showSpinFloatingButton) {
            FloatingSpinAndWinButton(
              onClick = { viewModel.openSpinPopup() },
              modifier = Modifier.align(Alignment.BottomStart)
            )
          }

          // Floating AI Assistant Button (Shown ONLY on the App Home Screen)
          if (currentScreen == "main" && selectedTab == 0) {
            FloatingAiAssistantButton(
              onClick = { viewModel.openAiAssistant() },
              modifier = Modifier.align(Alignment.BottomEnd)
            )
          }
        }
      }
    }
  }

  // Interactive AI Assistant Modal Overlay (Root level safe insets viewport)
  AnimatedVisibility(
    visible = isAiAssistantOpen,
    enter = fadeIn(animationSpec = tween(220)) + slideInVertically(
      initialOffsetY = { it / 3 },
      animationSpec = tween(260, easing = FastOutSlowInEasing)
    ),
    exit = fadeOut(animationSpec = tween(180)) + slideOutVertically(
      targetOffsetY = { it / 3 },
      animationSpec = tween(200, easing = FastOutSlowInEasing)
    )
  ) {
    AiAssistantDialog(
      viewModel = viewModel,
      onDismiss = { viewModel.closeAiAssistant() },
      onProductClick = { product ->
        viewModel.selectProduct(product)
      }
    )
  }

  // Product Comparison Dialog Overlay (Requirement 6)
  if (isCompareModalOpen) {
    ProductComparisonDialog(
      products = compareProducts,
      onDismiss = { viewModel.isCompareModalOpen.value = false },
      onAddToCart = { product ->
        viewModel.addToCart(product)
        Toast.makeText(context, "${product.name} added to cart!", Toast.LENGTH_SHORT).show()
      },
      onRemoveProduct = { id ->
        viewModel.removeFromCompare(id)
      },
      onClearAll = {
        viewModel.clearCompare()
      }
    )
  }
  // Spin & Win Wheel Popup
  if (isSpinPopupOpen) {
    SpinAndWinPopup(viewModel = viewModel)
  }
}
}
