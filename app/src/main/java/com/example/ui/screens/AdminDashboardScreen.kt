package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import com.example.ui.components.ProductImageView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.ShopViewModel
import com.example.util.CourierTrackingUtils
import com.example.util.CurrencyFormatter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
  viewModel: ShopViewModel,
  onExitAdmin: () -> Unit
) {
  val isAdmin by viewModel.isAdminLoggedIn.collectAsState()
  val adminTab by viewModel.adminSelectedTab.collectAsState()
  val allProducts by viewModel.allProductsAdmin.collectAsState()
  val allOrders by viewModel.customerOrders.collectAsState()
  val allCategories by viewModel.categoriesAdmin.collectAsState()
  val allBanners by viewModel.bannersAdmin.collectAsState()
  val allCoupons by viewModel.repository.allCouponsAdmin.collectAsState(emptyList())
  val appSettings by viewModel.appSettings.collectAsState()
  val allReturnRequests by viewModel.allReturnRequests.collectAsState()
  val allDeletionRequests by viewModel.allDeletionRequests.collectAsState()
  val allFlashSales by viewModel.allFlashSales.collectAsState()
  val flashSaleNowMs by viewModel.flashSaleNowMs.collectAsState()
  val allCustomers by viewModel.adminCustomers.collectAsState()
  val adminFeedback by viewModel.adminFeedbackMessage.collectAsState()
  val adminError by viewModel.adminErrorMessage.collectAsState()
  val firebaseAuthState by viewModel.firebaseAuthState.collectAsState()

  if (!isAdmin) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(BlackMain)
        .padding(24.dp),
      contentAlignment = Alignment.Center
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
      ) {
        Icon(
          imageVector = Icons.Default.Lock,
          contentDescription = null,
          tint = RedDiscount,
          modifier = Modifier.size(64.dp)
        )
        Text(
          "Access Denied",
          color = Color.White,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold
        )
        Text(
          "This portal is restricted to authorized store administrators.",
          color = TextSecondaryDark,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Button(
          onClick = onExitAdmin,
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
          shape = RoundedCornerShape(8.dp)
        ) {
          Text("Return to Store", fontWeight = FontWeight.Bold)
        }
      }
    }
    return
  }

  val totalRevenue = remember(allOrders) { allOrders.sumOf { it.total } }
  val pendingOrdersCount = remember(allOrders) { allOrders.count { it.orderStatus == OrderStatus.PENDING } }
  val deliveredOrdersCount = remember(allOrders) { allOrders.count { it.orderStatus == OrderStatus.DELIVERED } }
  val lowStockCount = remember(allProducts) { allProducts.count { it.isLowStock || !it.isInStock } }
  val pendingReturnsCount = remember(allReturnRequests) { allReturnRequests.count { it.status == "PENDING" } }
  val pendingDeletionsCount = remember(allDeletionRequests) { allDeletionRequests.count { it.status == "PENDING_REVIEW" } }
  val activeFlashSalesCount = remember(allFlashSales, flashSaleNowMs) {
    allFlashSales.count { it.statusAt(flashSaleNowMs) == com.example.data.model.FlashSaleStatus.ACTIVE }
  }

  var showAddProductDialog by remember { mutableStateOf(false) }
  var productToEdit by remember { mutableStateOf<Product?>(null) }
  var showAddCategoryDialog by remember { mutableStateOf(false) }
  var categoryToEdit by remember { mutableStateOf<Category?>(null) }
  var showAddBannerDialog by remember { mutableStateOf(false) }
  var bannerToEdit by remember { mutableStateOf<HomeBanner?>(null) }
  var showAddCouponDialog by remember { mutableStateOf(false) }
  var couponToEdit by remember { mutableStateOf<Coupon?>(null) }

  val adminSections = remember(pendingOrdersCount, pendingReturnsCount, pendingDeletionsCount, lowStockCount, activeFlashSalesCount, allBanners.size, allCustomers.size) {
    listOf(
      AdminNavSection(0, "Overview", Icons.Default.Dashboard, "CORE"),
      AdminNavSection(1, "Products", Icons.Default.Inventory2, "CORE"),
      AdminNavSection(2, "Categories", Icons.Default.Category, "CORE"),
      AdminNavSection(14, "Customers", Icons.Default.People, "CORE", allCustomers.size, GoldPrimary),
      AdminNavSection(3, "Orders", Icons.Default.ShoppingBag, "LOGISTICS", pendingOrdersCount, OrangeWarning),
      AdminNavSection(5, "Returns & Exchanges", Icons.Outlined.AssignmentReturn, "LOGISTICS", pendingReturnsCount, OrangeWarning),
      AdminNavSection(6, "Account Deletions", Icons.Outlined.DeleteSweep, "LOGISTICS", pendingDeletionsCount, RedDiscount),
      AdminNavSection(7, "Inventory", Icons.Default.Warehouse, "INVENTORY", lowStockCount, RedDiscount),
      AdminNavSection(4, "Flash Sales", Icons.Default.FlashOn, "MARKETING", activeFlashSalesCount, GoldPrimary),
      AdminNavSection(13, "Banners", Icons.Default.ViewCarousel, "MARKETING", allBanners.count { it.isActive }, GoldPrimary),
      AdminNavSection(8, "Coupons", Icons.Default.ConfirmationNumber, "MARKETING"),
      AdminNavSection(12, "Notifications", Icons.Default.Campaign, "MARKETING"),
      AdminNavSection(9, "Supabase Cloud", Icons.Default.CloudDone, "SYSTEM"),
      AdminNavSection(10, "Store Settings", Icons.Default.Settings, "SYSTEM"),
      AdminNavSection(11, "Tax Invoices", Icons.Default.ReceiptLong, "FINANCE")
    )
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(BlackMain)
  ) {
    val isWideScreen = maxWidth >= 760.dp
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    if (isWideScreen) {
      // Desktop & Tablet (>= 760dp): Fixed Left Sidebar + Main Workspace
      Row(modifier = Modifier.fillMaxSize()) {
        AdminSidebar(
          currentTab = adminTab,
          sections = adminSections,
          onSelectSection = { viewModel.adminSelectedTab.value = it },
          onExitAdmin = onExitAdmin
        )

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.background)
        ) {
          AdminDesktopTopBar(
            currentSection = adminSections.firstOrNull { it.id == adminTab } ?: adminSections[0],
            pendingOrdersCount = pendingOrdersCount,
            onExitAdmin = onExitAdmin
          )

          AdminFeedbackBanner(
            feedbackMessage = adminFeedback,
            errorMessage = adminError,
            onDismiss = { viewModel.clearAdminFeedback() },
            onRetryAutoHeal = { viewModel.runAutomaticSelfHealingSync() },
            onOpenSupabase = { viewModel.adminSelectedTab.value = 9 }
          )

          if (adminTab in setOf(4, 5, 6, 8, 10, 13)) {
            FirebaseGoogleAuthBanner(
              firebaseAuthState = firebaseAuthState,
              requireAdminPrivileges = true,
              onAuthCompleted = { viewModel.onFirebaseGoogleAuthCompleted() },
              onSignOutFirebase = { viewModel.signOutFirebaseGoogle() },
              buttonTestTag = "admin_desktop_google_firebase_auth_button",
              compact = true,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
          }

          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AdminTabContent(
              adminTab = adminTab,
              viewModel = viewModel,
              totalRevenue = totalRevenue,
              allOrders = allOrders,
              pendingOrdersCount = pendingOrdersCount,
              deliveredOrdersCount = deliveredOrdersCount,
              allProducts = allProducts,
              lowStockCount = lowStockCount,
              pendingReturnsCount = pendingReturnsCount,
              pendingDeletionsCount = pendingDeletionsCount,
              allCategories = allCategories,
              allBanners = allBanners,
              allCoupons = allCoupons,
              allReturnRequests = allReturnRequests,
              allDeletionRequests = allDeletionRequests,
              allFlashSales = allFlashSales,
              flashSaleNowMs = flashSaleNowMs,
              allCustomers = allCustomers,
              appSettings = appSettings,
              onAddProduct = { showAddProductDialog = true },
              onEditProduct = { productToEdit = it },
              onAddCategory = { showAddCategoryDialog = true },
              onEditCategory = { categoryToEdit = it },
              onAddBanner = { showAddBannerDialog = true },
              onEditBanner = { bannerToEdit = it },
              onAddCoupon = { showAddCouponDialog = true },
              onEditCoupon = { couponToEdit = it }
            )
          }
        }
      }
    } else {
      // Mobile (< 760dp): Modal Navigation Drawer + Styled Pill Bar
      ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
          ModalDrawerSheet(
            drawerContainerColor = BlackSurface,
            drawerContentColor = Color.White,
            modifier = Modifier.width(280.dp)
          ) {
            AdminDrawerContent(
              currentTab = adminTab,
              sections = adminSections,
              onSelectSection = { tabId ->
                viewModel.adminSelectedTab.value = tabId
                coroutineScope.launch {
                  drawerState.close()
                }
              },
              onExitAdmin = onExitAdmin
            )
          }
        }
      ) {
        Scaffold(
          topBar = {
            TopAppBar(
              title = {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  ArshadBrandLogo(size = 32)
                  Column {
                    Text(
                      adminSections.firstOrNull { it.id == adminTab }?.title ?: "Admin Portal",
                      fontWeight = FontWeight.Bold,
                      color = GoldPrimary,
                      fontSize = 15.sp,
                      maxLines = 1
                    )
                    Text("Arshad Collection Management", color = TextSecondaryDark, fontSize = 10.sp)
                  }
                }
              },
              navigationIcon = {
                IconButton(onClick = {
                  coroutineScope.launch {
                    drawerState.open()
                  }
                }) {
                  Icon(imageVector = Icons.Default.Menu, contentDescription = "Menu", tint = GoldPrimary)
                }
              },
              actions = {
                IconButton(onClick = onExitAdmin) {
                  Icon(imageVector = Icons.Default.Close, contentDescription = "Exit Admin", tint = GoldPrimary)
                }
              },
              colors = TopAppBarDefaults.topAppBarColors(containerColor = BlackSurface)
            )
          }
        ) { paddingValues ->
          Column(
            modifier = Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .padding(paddingValues)
          ) {
            // Horizontal Clean Pill Row with Leading Icons (No overlapping tabs)
            LazyRow(
              modifier = Modifier
                .fillMaxWidth()
                .background(BlackSurface)
                .padding(vertical = 8.dp),
              contentPadding = PaddingValues(horizontal = 12.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              items(adminSections) { section ->
                val isSelected = adminTab == section.id
                FilterChip(
                  selected = isSelected,
                  onClick = { viewModel.adminSelectedTab.value = section.id },
                  leadingIcon = {
                    Icon(
                      imageVector = section.icon,
                      contentDescription = null,
                      modifier = Modifier.size(15.dp),
                      tint = if (isSelected) BlackMain else GoldPrimary
                    )
                  },
                  label = {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                      Text(
                        section.title,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                      )
                      if (section.badgeCount > 0) {
                        Surface(
                          color = if (isSelected) BlackMain else section.badgeColor,
                          shape = CircleShape
                        ) {
                          Text(
                            text = "${section.badgeCount}",
                            color = if (isSelected) GoldPrimary else Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                          )
                        }
                      }
                    }
                  },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GoldPrimary,
                    selectedLabelColor = BlackMain,
                    containerColor = BlackCard,
                    labelColor = Color.White
                  ),
                  border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = BlackCardBorder,
                    selectedBorderColor = GoldPrimary
                  )
                )
              }
            }

            Divider(color = BlackDivider)

            AdminFeedbackBanner(
              feedbackMessage = adminFeedback,
              errorMessage = adminError,
              onDismiss = { viewModel.clearAdminFeedback() },
              onRetryAutoHeal = { viewModel.runAutomaticSelfHealingSync() },
              onOpenSupabase = { viewModel.adminSelectedTab.value = 9 }
            )

            if (adminTab in setOf(4, 5, 6, 8, 10, 13)) {
              FirebaseGoogleAuthBanner(
                firebaseAuthState = firebaseAuthState,
                requireAdminPrivileges = true,
                onAuthCompleted = { viewModel.onFirebaseGoogleAuthCompleted() },
                onSignOutFirebase = { viewModel.signOutFirebaseGoogle() },
                buttonTestTag = "admin_mobile_google_firebase_auth_button",
                compact = true,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
              )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              AdminTabContent(
                adminTab = adminTab,
                viewModel = viewModel,
                totalRevenue = totalRevenue,
                allOrders = allOrders,
                pendingOrdersCount = pendingOrdersCount,
                deliveredOrdersCount = deliveredOrdersCount,
                allProducts = allProducts,
                lowStockCount = lowStockCount,
                pendingReturnsCount = pendingReturnsCount,
                pendingDeletionsCount = pendingDeletionsCount,
                allCategories = allCategories,
                allBanners = allBanners,
                allCoupons = allCoupons,
                allReturnRequests = allReturnRequests,
                allDeletionRequests = allDeletionRequests,
                allFlashSales = allFlashSales,
                flashSaleNowMs = flashSaleNowMs,
                allCustomers = allCustomers,
                appSettings = appSettings,
                onAddProduct = { showAddProductDialog = true },
                onEditProduct = { productToEdit = it },
                onAddCategory = { showAddCategoryDialog = true },
                onEditCategory = { categoryToEdit = it },
                onAddBanner = { showAddBannerDialog = true },
                onEditBanner = { bannerToEdit = it },
                onAddCoupon = { showAddCouponDialog = true },
                onEditCoupon = { couponToEdit = it }
              )
            }
          }
        }
      }
    }
  }

  // Add Product Dialog
  if (showAddProductDialog) {
    ProductFormDialog(
      initialProduct = null,
      categories = allCategories,
      viewModel = viewModel,
      onDismiss = { showAddProductDialog = false },
      onSave = { newProd ->
        viewModel.adminSaveProduct(newProd)
        showAddProductDialog = false
      }
    )
  }

  // Edit Product Dialog
  productToEdit?.let { prod ->
    ProductFormDialog(
      initialProduct = prod,
      categories = allCategories,
      viewModel = viewModel,
      onDismiss = { productToEdit = null },
      onSave = { updatedProd ->
        viewModel.adminSaveProduct(updatedProd)
        productToEdit = null
      }
    )
  }

  // Add Category Dialog
  if (showAddCategoryDialog) {
    CategoryFormDialog(
      initialCategory = null,
      viewModel = viewModel,
      onDismiss = { showAddCategoryDialog = false },
      onSave = { newCat ->
        viewModel.adminSaveCategory(newCat)
        showAddCategoryDialog = false
      }
    )
  }

  // Edit Category Dialog
  categoryToEdit?.let { cat ->
    CategoryFormDialog(
      initialCategory = cat,
      viewModel = viewModel,
      onDismiss = { categoryToEdit = null },
      onSave = { updatedCat ->
        viewModel.adminSaveCategory(updatedCat)
        categoryToEdit = null
      }
    )
  }

  // Add Banner Dialog
  if (showAddBannerDialog) {
    BannerFormDialog(
      initialBanner = null,
      categories = allCategories,
      viewModel = viewModel,
      onDismiss = { showAddBannerDialog = false },
      onSave = { newBanner ->
        viewModel.adminSaveBanner(newBanner)
        showAddBannerDialog = false
      }
    )
  }

  // Edit Banner Dialog
  bannerToEdit?.let { banner ->
    BannerFormDialog(
      initialBanner = banner,
      categories = allCategories,
      viewModel = viewModel,
      onDismiss = { bannerToEdit = null },
      onSave = { updatedBanner ->
        viewModel.adminSaveBanner(updatedBanner)
        bannerToEdit = null
      }
    )
  }

  // Create / Edit Coupon Dialog
  if (showAddCouponDialog || couponToEdit != null) {
    EnhancedCouponDialog(
      initialCoupon = couponToEdit,
      onDismiss = {
        showAddCouponDialog = false
        couponToEdit = null
      },
      onSave = { savedCpn ->
        viewModel.adminSaveCoupon(savedCpn)
        showAddCouponDialog = false
        couponToEdit = null
      }
    )
  }
}

data class AdminNavSection(
  val id: Int,
  val title: String,
  val icon: androidx.compose.ui.graphics.vector.ImageVector,
  val category: String,
  val badgeCount: Int = 0,
  val badgeColor: Color = GoldPrimary
)

@Composable
fun AdminSidebar(
  currentTab: Int,
  sections: List<AdminNavSection>,
  onSelectSection: (Int) -> Unit,
  onExitAdmin: () -> Unit
) {
  Surface(
    color = BlackSurface,
    modifier = Modifier.width(260.dp).fillMaxHeight(),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(14.dp),
      verticalArrangement = Arrangement.SpaceBetween
    ) {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Logo & Brand Header
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          ArshadBrandLogo(size = 36)
          Column {
            Text("ARSHAD COLLECTION", color = GoldPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 0.5.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(GreenStock))
              Text("Admin System • Live", color = TextSecondaryDark, fontSize = 10.sp)
            }
          }
        }

        Divider(color = BlackDivider)

        // Grouped Navigation Items
        val grouped = sections.groupBy { it.category }
        LazyColumn(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
          verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          grouped.forEach { (cat, items) ->
            item {
              Text(
                cat,
                color = TextMutedDark,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp)
              )
            }
            items(items) { sec ->
              val isSelected = currentTab == sec.id
              Surface(
                color = if (isSelected) GoldPrimary.copy(alpha = 0.15f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
                border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)) else null,
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { onSelectSection(sec.id) }
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                      imageVector = sec.icon,
                      contentDescription = null,
                      tint = if (isSelected) GoldPrimary else TextSecondaryDark,
                      modifier = Modifier.size(17.dp)
                    )
                    Text(
                      sec.title,
                      color = if (isSelected) GoldPrimary else Color.White,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                      fontSize = 12.sp
                    )
                  }

                  if (sec.badgeCount > 0) {
                    Surface(
                      color = sec.badgeColor,
                      shape = CircleShape
                    ) {
                      Text(
                        "${sec.badgeCount}",
                        color = if (sec.badgeColor == GoldPrimary) BlackMain else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Exit Button
      OutlinedButton(
        onClick = onExitAdmin,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().height(42.dp),
        shape = RoundedCornerShape(8.dp)
      ) {
        Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Exit to Store", fontSize = 11.sp, fontWeight = FontWeight.Bold)
      }
    }
  }
}

@Composable
fun AdminDesktopTopBar(
  currentSection: AdminNavSection,
  pendingOrdersCount: Int,
  onExitAdmin: () -> Unit
) {
  Surface(
    color = BlackSurface,
    modifier = Modifier.fillMaxWidth().height(56.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(currentSection.icon, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
        Text(currentSection.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("• Arshad Collection E-Commerce Management", color = TextSecondaryDark, fontSize = 11.sp)
      }

      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (pendingOrdersCount > 0) {
          Surface(
            color = OrangeWarning.copy(alpha = 0.15f),
            shape = RoundedCornerShape(6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, OrangeWarning)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(OrangeWarning))
              Text("$pendingOrdersCount Pending COD Orders", color = OrangeWarning, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
          }
        }

        IconButton(onClick = onExitAdmin) {
          Icon(Icons.Default.Close, contentDescription = "Exit", tint = GoldPrimary)
        }
      }
    }
  }
}

@Composable
fun AdminDrawerContent(
  currentTab: Int,
  sections: List<AdminNavSection>,
  onSelectSection: (Int) -> Unit,
  onExitAdmin: () -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(BlackSurface)
      .padding(16.dp),
    verticalArrangement = Arrangement.SpaceBetween
  ) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ArshadBrandLogo(size = 36)
        Column {
          Text("Arshad Admin", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          Text("Management Portal", color = TextSecondaryDark, fontSize = 10.sp)
        }
      }

      Divider(color = BlackDivider)

      LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(sections) { sec ->
          val isSelected = currentTab == sec.id
          Surface(
            color = if (isSelected) GoldPrimary.copy(alpha = 0.2f) else Color.Transparent,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .clickable { onSelectSection(sec.id) }
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                  imageVector = sec.icon,
                  contentDescription = null,
                  tint = if (isSelected) GoldPrimary else TextSecondaryDark,
                  modifier = Modifier.size(18.dp)
                )
                Text(
                  sec.title,
                  color = if (isSelected) GoldPrimary else Color.White,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                  fontSize = 13.sp
                )
              }
              if (sec.badgeCount > 0) {
                Surface(color = sec.badgeColor, shape = CircleShape) {
                  Text(
                    "${sec.badgeCount}",
                    color = if (sec.badgeColor == GoldPrimary) BlackMain else Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
            }
          }
        }
      }
    }

    OutlinedButton(
      onClick = onExitAdmin,
      colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
      border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
      modifier = Modifier.fillMaxWidth().height(44.dp)
    ) {
      Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Exit to Customer Store", fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
fun AdminFeedbackBanner(
  feedbackMessage: String?,
  errorMessage: String?,
  onDismiss: () -> Unit,
  onRetryAutoHeal: () -> Unit = {},
  onOpenSupabase: () -> Unit = {}
) {
  if (feedbackMessage == null && errorMessage == null) return
  val isError = errorMessage != null
  val bg = if (isError) Color(0xFF331515) else Color(0xFF132B1B)
  val border = if (isError) RedDiscount.copy(alpha = 0.6f) else GreenStock.copy(alpha = 0.6f)
  val textColor = if (isError) Color(0xFFFFB4AB) else Color(0xFF8CF49C)
  val message = errorMessage ?: feedbackMessage.orEmpty()
  val isBackendRecoveryIssue = isError && (
    message.contains("PGRST205", ignoreCase = true) ||
      message.contains("PGRST204", ignoreCase = true) ||
      message.contains("42501", ignoreCase = true) ||
      message.contains("schema cache", ignoreCase = true) ||
      message.contains("auto-recovery", ignoreCase = true)
    )

  Surface(
    color = bg,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, border),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = if (isError) Icons.Default.ErrorOutline else Icons.Default.CloudDone,
          contentDescription = null,
          tint = if (isError) RedDiscount else GreenStock,
          modifier = Modifier.size(18.dp)
        )
        Text(
          text = message,
          color = textColor,
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Dismiss notification",
            tint = textColor,
            modifier = Modifier.size(16.dp)
          )
        }
      }
      if (isBackendRecoveryIssue) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = onRetryAutoHeal,
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            shape = RoundedCornerShape(6.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier.height(32.dp)
          ) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Retry Auto-Heal", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
          OutlinedButton(
            onClick = onOpenSupabase,
            shape = RoundedCornerShape(6.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            modifier = Modifier.height(32.dp)
          ) {
            Text("Cloud Diagnostics", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }
}

@Composable
fun AdminTabContent(
  adminTab: Int,
  viewModel: ShopViewModel,
  totalRevenue: Double,
  allOrders: List<CustomerOrder>,
  pendingOrdersCount: Int,
  deliveredOrdersCount: Int,
  allProducts: List<Product>,
  lowStockCount: Int,
  pendingReturnsCount: Int,
  pendingDeletionsCount: Int,
  allCategories: List<Category>,
  allBanners: List<HomeBanner>,
  allCoupons: List<Coupon>,
  allReturnRequests: List<ReturnExchangeRequest>,
  allDeletionRequests: List<AccountDeletionRequest>,
  allFlashSales: List<com.example.data.model.FlashSale>,
  flashSaleNowMs: Long,
  allCustomers: List<CustomerProfileSummary>,
  appSettings: AppSettings,
  onAddProduct: () -> Unit,
  onEditProduct: (Product) -> Unit,
  onAddCategory: () -> Unit,
  onEditCategory: (Category) -> Unit,
  onAddBanner: () -> Unit,
  onEditBanner: (HomeBanner) -> Unit,
  onAddCoupon: () -> Unit,
  onEditCoupon: (Coupon) -> Unit
) {
  var selectedCustomerOrderForInvoice by remember { mutableStateOf<CustomerOrder?>(null) }
  when (adminTab) {
    0 -> AdminOverviewView(
      totalRevenue = totalRevenue,
      ordersCount = allOrders.size,
      pendingCount = pendingOrdersCount,
      deliveredCount = deliveredOrdersCount,
      productsCount = allProducts.size,
      lowStockCount = lowStockCount,
      pendingReturnsCount = pendingReturnsCount,
      pendingDeletionsCount = pendingDeletionsCount,
      onTabSelect = { viewModel.adminSelectedTab.value = it }
    )
    1 -> AdminProductsView(
      products = allProducts,
      onAddProduct = onAddProduct,
      onEditProduct = onEditProduct,
      onDeleteProduct = { viewModel.adminDeleteProduct(it) }
    )
    2 -> AdminCategoriesView(
      categories = allCategories,
      viewModel = viewModel,
      onAddCategory = onAddCategory,
      onEditCategory = onEditCategory,
      onDeleteCategory = { viewModel.adminDeleteCategory(it) }
    )
    3 -> AdminOrdersView(
      orders = allOrders,
      onSaveCourierDetails = { orderId, courier, trackingNumber, trackingUrl, newStatus, onSaved ->
        viewModel.adminUpdateOrderCourierDetails(
          orderId = orderId,
          courier = courier,
          trackingNumber = trackingNumber,
          trackingUrl = trackingUrl,
          orderStatus = newStatus,
          onSuccess = onSaved
        )
      },
      onEditOrder = { updatedOrder, logNote ->
        viewModel.adminUpdateFullOrder(updatedOrder, logNote)
      },
      onDeleteOrder = { order ->
        viewModel.adminDeleteOrder(order)
      },
      onCleanTestOrders = { testOrders ->
        viewModel.adminCleanTestOrders(testOrders)
      },
      onSyncLiveOrders = { onDone ->
        viewModel.syncLiveOrders(onDone)
      }
    )
    4 -> AdminFlashSalesView(
      flashSales = allFlashSales,
      allProducts = allProducts,
      allCategories = allCategories,
      nowMs = flashSaleNowMs,
      onSaveFlashSale = { sale, onSuccess, onError ->
        viewModel.adminSaveFlashSale(sale, onSuccess, onError)
      },
      onToggleActive = { sale, active ->
        viewModel.adminToggleFlashSaleActive(sale, active)
      },
      onDeleteFlashSale = { sale ->
        viewModel.adminDeleteFlashSale(sale)
      }
    )
    5 -> AdminReturnRequestsView(
      requests = allReturnRequests,
      onUpdateStatus = { id, st, notes ->
        viewModel.adminUpdateReturnStatus(id, st, notes)
      }
    )
    6 -> AdminDeletionRequestsView(
      requests = allDeletionRequests,
      onUpdateStatus = { id, st, notes ->
        viewModel.adminUpdateDeletionStatus(id, st, notes)
      },
      onProcessDeletion = { req ->
        viewModel.adminProcessAccountDeletion(req)
      }
    )
    7 -> AdminInventoryView(
      products = allProducts,
      onUpdateStock = { id, stock -> viewModel.adminUpdateStock(id, stock) }
    )
    8 -> AdminCouponsView(
      coupons = allCoupons,
      onAddCoupon = onAddCoupon,
      onEditCoupon = onEditCoupon,
      onToggleCouponActive = { coupon, active -> viewModel.adminToggleCouponActive(coupon, active) },
      onDeleteCoupon = { viewModel.adminDeleteCoupon(it) }
    )
    9 -> AdminSupabaseView(
      viewModel = viewModel
    )
    10 -> AdminSettingsView(
      settings = appSettings,
      viewModel = viewModel,
      onSaveSettings = { viewModel.adminUpdateSettings(it) }
    )
    11 -> AdminInvoicesView(
      orders = allOrders
    )
    12 -> AdminNotificationsView(
      viewModel = viewModel
    )
    13 -> AdminBannersView(
      banners = allBanners,
      onAddBanner = onAddBanner,
      onEditBanner = onEditBanner,
      onToggleBannerActive = { banner, active ->
        viewModel.adminSaveBanner(banner.copy(isActive = active))
      },
      onDeleteBanner = { id -> viewModel.adminDeleteBanner(id) }
    )
    14 -> AdminCustomersView(
      customers = allCustomers,
      orders = allOrders,
      onViewOrderInvoice = { ord -> selectedCustomerOrderForInvoice = ord }
    )
  }

  selectedCustomerOrderForInvoice?.let { ord ->
    OrderInvoiceDialog(
      order = ord,
      onDismiss = { selectedCustomerOrderForInvoice = null }
    )
  }
}

@Composable
fun AdminOverviewView(
  totalRevenue: Double,
  ordersCount: Int,
  pendingCount: Int,
  deliveredCount: Int,
  productsCount: Int,
  lowStockCount: Int,
  pendingReturnsCount: Int = 0,
  pendingDeletionsCount: Int = 0,
  onTabSelect: (Int) -> Unit
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Text("Business Overview", fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AdminStatCard(title = "Total Sales", value = CurrencyFormatter.format(totalRevenue), icon = Icons.Default.AttachMoney, color = GoldPrimary, modifier = Modifier.weight(1f))
        AdminStatCard(title = "Total Orders", value = "$ordersCount", icon = Icons.Default.Receipt, color = Color.White, modifier = Modifier.weight(1f))
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AdminStatCard(title = "Pending Orders", value = "$pendingCount", icon = Icons.Default.HourglassEmpty, color = OrangeWarning, modifier = Modifier.weight(1f))
        AdminStatCard(title = "Delivered", value = "$deliveredCount", icon = Icons.Default.CheckCircle, color = GreenStock, modifier = Modifier.weight(1f))
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AdminStatCard(title = "Active Products", value = "$productsCount", icon = Icons.Default.ShoppingBag, color = Color.White, modifier = Modifier.weight(1f))
        AdminStatCard(title = "Low / Out of Stock", value = "$lowStockCount", icon = Icons.Default.Warning, color = RedDiscount, modifier = Modifier.weight(1f))
      }
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AdminStatCard(
          title = "Return Requests",
          value = "$pendingReturnsCount",
          icon = Icons.Outlined.AssignmentReturn,
          color = if (pendingReturnsCount > 0) OrangeWarning else GoldPrimary,
          modifier = Modifier.weight(1f)
        )
        AdminStatCard(
          title = "Account Deletions",
          value = "$pendingDeletionsCount",
          icon = Icons.Outlined.DeleteSweep,
          color = if (pendingDeletionsCount > 0) RedDiscount else Color.White,
          modifier = Modifier.weight(1f)
        )
      }
    }

    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Quick Operations", fontWeight = FontWeight.Bold, color = GoldPrimary, fontSize = 14.sp)
          Button(
            onClick = { onTabSelect(3) }, // Orders tab
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Manage Orders ($pendingCount Pending)", fontWeight = FontWeight.Bold)
          }

          OutlinedButton(
            onClick = { onTabSelect(11) }, // Invoices tab
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldLight),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Tax Invoices & Billing (${ordersCount} Orders)", fontWeight = FontWeight.Bold)
          }

          if (pendingReturnsCount > 0) {
            OutlinedButton(
              onClick = { onTabSelect(5) }, // Returns tab
              colors = ButtonDefaults.outlinedButtonColors(contentColor = OrangeWarning),
              border = androidx.compose.foundation.BorderStroke(1.dp, OrangeWarning),
              modifier = Modifier.fillMaxWidth().height(42.dp),
              shape = RoundedCornerShape(8.dp)
            ) {
              Text("Review Return / Exchange Requests ($pendingReturnsCount)", fontWeight = FontWeight.Bold)
            }
          }

          if (pendingDeletionsCount > 0) {
            OutlinedButton(
              onClick = { onTabSelect(6) }, // Deletions tab
              colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDiscount),
              border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount),
              modifier = Modifier.fillMaxWidth().height(42.dp),
              shape = RoundedCornerShape(8.dp)
            ) {
              Text("Review Account Deletion Requests ($pendingDeletionsCount)", fontWeight = FontWeight.Bold)
            }
          }

          OutlinedButton(
            onClick = { onTabSelect(4) }, // Flash Sales tab
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(Icons.Default.FlashOn, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Manage Flash Sales & Deals", fontWeight = FontWeight.Bold)
          }

          OutlinedButton(
            onClick = { onTabSelect(7) }, // Inventory tab
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(8.dp)
          ) {
            Icon(Icons.Default.Warehouse, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Manage Stock & Restock Alerts ($lowStockCount Low)", fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
fun AdminStatCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier = Modifier) {
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
      Text(title, color = TextSecondaryDark, fontSize = 11.sp)
      Text(value, fontWeight = FontWeight.ExtraBold, color = color, fontSize = 16.sp)
    }
  }
}

@Composable
fun AdminProductsView(
  products: List<Product>,
  onAddProduct: () -> Unit,
  onEditProduct: (Product) -> Unit,
  onDeleteProduct: (Long) -> Unit
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text("Product Catalog (${products.size})", fontWeight = FontWeight.Bold, color = Color.White)
          Text("Manage items, stock, and multiple images", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Button(onClick = onAddProduct, colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Add Product", fontWeight = FontWeight.Bold)
        }
      }
    }

    items(products, key = { it.id }) { product ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Product Thumbnail
          Box(
            modifier = Modifier
              .size(52.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(BlackSurfaceVariant)
              .border(1.dp, BlackCardBorder, RoundedCornerShape(8.dp))
          ) {
            ProductImageView(
              imageSource = product.images.firstOrNull().orEmpty(),
              contentDescription = product.name,
              modifier = Modifier.fillMaxSize()
            )
          }

          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Text(
                product.name,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Surface(
                color = if (product.isActive) GreenStock.copy(alpha = 0.16f) else OrangeWarning.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp)
              ) {
                Text(
                  text = if (product.isActive) "PUBLISHED" else "DRAFT",
                  color = if (product.isActive) GreenStock else OrangeWarning,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
              }
            }
            Text("SKU: ${product.sku} | Cat: ${product.categoryId} | Stock: ${product.stock}", color = TextSecondaryDark, fontSize = 11.sp)
            Text(CurrencyFormatter.format(product.currentPrice), fontWeight = FontWeight.Bold, color = GoldPrimary, fontSize = 12.sp)
          }

          Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(onClick = { onEditProduct(product) }) {
              Icon(imageVector = Icons.Default.Edit, contentDescription = "Edit Product", tint = GoldPrimary)
            }
            IconButton(onClick = { onDeleteProduct(product.id) }) {
              Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Product", tint = RedDiscount)
            }
          }
        }
      }
    }
  }
}

@Composable
fun AdminCategoriesView(
  categories: List<Category>,
  viewModel: ShopViewModel,
  onAddCategory: () -> Unit,
  onEditCategory: (Category) -> Unit,
  onDeleteCategory: (String) -> Unit
) {
  val context = LocalContext.current
  var categoryForUpload by remember { mutableStateOf<Category?>(null) }
  var categoryToDelete by remember { mutableStateOf<Category?>(null) }
  val isUploading by viewModel.isUploadingImage.collectAsState()
  val uploadMsg by viewModel.uploadMessage.collectAsState()
  val uploadErr by viewModel.uploadError.collectAsState()

  val categoryImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    uri?.let {
      categoryForUpload?.let { cat ->
        viewModel.uploadImage(it, context, folder = "categories") { uploadedUrl ->
          viewModel.adminSaveCategory(cat.copy(imageResName = uploadedUrl))
          categoryForUpload = null
        }
      }
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Category Management (${categories.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Upload and customize category images across store", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Button(
          onClick = onAddCategory,
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
          shape = RoundedCornerShape(8.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          modifier = Modifier.height(38.dp)
        ) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Add Category", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
    }

    if (isUploading) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant)
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = GoldPrimary, strokeWidth = 2.dp)
            Text(uploadMsg ?: "Uploading category image...", color = GoldPrimary, fontSize = 12.sp)
          }
        }
      }
    }

    if (uploadErr != null) {
      item {
        Text(uploadErr ?: "", color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.Bold)
      }
    }

    items(categories, key = { it.id }) { category ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          // Top Section: Category Avatar + Full-width Title & Details
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            // Category Avatar with quick upload camera badge
            Box(
              modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, GoldPrimary.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                .clickable {
                  categoryForUpload = category
                  categoryImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
              contentAlignment = Alignment.Center
            ) {
              ProductImageView(
                imageSource = category.imageResName,
                contentDescription = category.name,
                modifier = Modifier.fillMaxSize()
              )
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.PhotoCamera,
                  contentDescription = "Upload Image",
                  tint = Color.White.copy(alpha = 0.9f),
                  modifier = Modifier.size(16.dp)
                )
              }
            }

            // Category Text: Given full space so names never break into letters
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
              Text(
                category.name,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Surface(
                  color = BlackSurfaceVariant,
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    "#${category.id}",
                    color = GoldLight,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
                Surface(
                  color = BlackSurfaceVariant,
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    "${category.productCount} products",
                    color = TextSecondaryDark,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
                Surface(
                  color = if (category.isActive) GreenStock.copy(alpha = 0.16f) else RedDiscount.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    if (category.isActive) "Active" else "Hidden",
                    color = if (category.isActive) GreenStock else RedDiscount,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }
            }

            Switch(
              checked = category.isActive,
              onCheckedChange = { active -> viewModel.adminToggleCategoryActive(category, active) },
              colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
            )
          }

          HorizontalDivider(color = BlackDivider)

          // Bottom Action Bar: Upload, Edit, Reset, Delete with clear touch targets
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              // Upload Image Button
              TextButton(
                onClick = {
                  categoryForUpload = category
                  categoryImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp)
              ) {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = GoldLight, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Upload", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
              }

              // Reset Image Button (if custom)
              if (category.imageResName.startsWith("http") || category.imageResName.startsWith("file") || category.imageResName.startsWith("/")) {
                TextButton(
                  onClick = {
                    val resetRes = when (category.id) {
                      "men" -> "cat_men_wear_1787981550518"
                      "women" -> "cat_women_wear_1787981564444"
                      "kids" -> "cat_men_wear_1787981550518"
                      "home_textile" -> "cat_home_textile_1787981585422"
                      "crockery" -> "cat_crockery_set_1787981622532"
                      "cultural" -> "cat_cultural_decor_1787981608475"
                      "accessories" -> "cat_cultural_decor_1787981608475"
                      else -> ""
                    }
                    viewModel.adminSaveCategory(category.copy(imageResName = resetRes))
                  },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.height(34.dp)
                ) {
                  Icon(Icons.Default.HideImage, contentDescription = null, tint = OrangeWarning, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Reset", color = OrangeWarning, fontSize = 11.sp)
                }
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              // Edit Category
              OutlinedButton(
                onClick = { onEditCategory(category) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier.height(34.dp),
                shape = RoundedCornerShape(6.dp)
              ) {
                Icon(Icons.Default.Edit, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Edit", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }

              // Delete Category (with confirmation)
              OutlinedButton(
                onClick = { categoryToDelete = category },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount.copy(alpha = 0.5f)),
                modifier = Modifier.height(34.dp),
                shape = RoundedCornerShape(6.dp)
              ) {
                Icon(Icons.Default.Delete, contentDescription = null, tint = RedDiscount, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete", color = RedDiscount, fontSize = 11.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }

  // Category Delete Confirmation Dialog
  categoryToDelete?.let { cat ->
    AlertDialog(
      onDismissRequest = { categoryToDelete = null },
      containerColor = BlackSurface,
      title = {
        Text("Delete Category '${cat.name}'?", color = GoldPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Text("Are you sure you want to delete this category? Products inside this category will remain preserved in your catalog.", color = TextSecondaryDark, fontSize = 12.sp)
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteCategory(cat.id)
            categoryToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White)
        ) {
          Text("Delete Category", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { categoryToDelete = null }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOrdersView(
  orders: List<CustomerOrder>,
  onSaveCourierDetails: (
    orderId: Long,
    courier: String,
    trackingNumber: String,
    trackingUrl: String,
    newStatus: OrderStatus?,
    onSaved: (CustomerOrder) -> Unit
  ) -> Unit,
  onEditOrder: (CustomerOrder, String) -> Unit = { _, _ -> },
  onDeleteOrder: (CustomerOrder) -> Unit = {},
  onCleanTestOrders: (List<CustomerOrder>) -> Unit = {},
  onSyncLiveOrders: (((Boolean, String) -> Unit)?) -> Unit = {}
) {
  val context = LocalContext.current
  var selectedOrderForEdit by remember { mutableStateOf<CustomerOrder?>(null) }
  var selectedOrderForInvoice by remember { mutableStateOf<CustomerOrder?>(null) }
  var orderToDelete by remember { mutableStateOf<CustomerOrder?>(null) }
  var showCleanTestDialog by remember { mutableStateOf(false) }
  var orderFilterQuery by remember { mutableStateOf("") }
  var selectedStatusFilter by remember { mutableStateOf<OrderStatus?>(null) }
  var selectedSourceFilter by remember { mutableStateOf<String>("All") } // "All", "Website", "Android App"
  var isSyncingLiveOrders by remember { mutableStateOf(false) }
  var syncToastMessage by remember { mutableStateOf<String?>(null) }

  val testOrders = remember(orders) { orders.filter { isTestOrder(it) } }

  val filteredOrders = remember(orders, orderFilterQuery, selectedStatusFilter, selectedSourceFilter) {
    orders.filter { ord ->
      val matchesStatus = selectedStatusFilter == null || ord.orderStatus == selectedStatusFilter
      val matchesSource = when (selectedSourceFilter) {
        "Website" -> ord.orderSource.contains("Web", ignoreCase = true)
        "Android App" -> ord.orderSource.contains("App", ignoreCase = true) || ord.orderSource.contains("Android", ignoreCase = true)
        else -> true
      }
      val query = orderFilterQuery.trim()
      val matchesQuery = query.isBlank() ||
        ord.orderNumber.contains(query, ignoreCase = true) ||
        ord.customerName.contains(query, ignoreCase = true) ||
        ord.phone.contains(query, ignoreCase = true) ||
        ord.city.contains(query, ignoreCase = true) ||
        ord.courier.contains(query, ignoreCase = true) ||
        ord.trackingNumber.contains(query, ignoreCase = true) ||
        ord.orderSource.contains(query, ignoreCase = true)

      matchesStatus && matchesSource && matchesQuery
    }
  }

  val pendingCount = remember(orders) { orders.count { it.orderStatus == OrderStatus.PENDING } }
  val inTransitCount = remember(orders) { orders.count { it.orderStatus == OrderStatus.SHIPPED || it.orderStatus == OrderStatus.IN_TRANSIT || it.orderStatus == OrderStatus.OUT_FOR_DELIVERY } }
  val deliveredCount = remember(orders) { orders.count { it.orderStatus == OrderStatus.DELIVERED } }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    // 1. Header Banner & Quick Counters
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Order Management (${orders.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Manage orders, statuses, courier details & customer invoices", color = TextSecondaryDark, fontSize = 11.sp)
        }

        OutlinedButton(
          onClick = {
            isSyncingLiveOrders = true
            onSyncLiveOrders { success, message ->
              isSyncingLiveOrders = false
              syncToastMessage = message
            }
          },
          enabled = !isSyncingLiveOrders,
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
          shape = RoundedCornerShape(8.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.height(34.dp)
        ) {
          if (isSyncingLiveOrders) {
            CircularProgressIndicator(color = GoldPrimary, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Syncing...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          } else {
            Icon(Icons.Default.Sync, contentDescription = "Sync", tint = GoldPrimary, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Sync Orders", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }
      }

      if (syncToastMessage != null) {
        Surface(
          color = BlackSurfaceVariant,
          shape = RoundedCornerShape(6.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(syncToastMessage ?: "", color = GoldLight, fontSize = 11.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = { syncToastMessage = null }, modifier = Modifier.size(20.dp)) {
              Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = TextMutedDark, modifier = Modifier.size(14.dp))
            }
          }
        }
      }
    }

    // Quick Stats Bar
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        AdminMiniStatCard("Total", "${orders.size}", GoldPrimary, Modifier.weight(1f))
        AdminMiniStatCard("Pending", "$pendingCount", OrangeWarning, Modifier.weight(1f))
        AdminMiniStatCard("In Transit", "$inTransitCount", Color(0xFF3B82F6), Modifier.weight(1f))
        AdminMiniStatCard("Delivered", "$deliveredCount", GreenStock, Modifier.weight(1f))
      }
    }

    // Fake / Demo / Test Orders Cleanup Banner (if detected)
    if (testOrders.isNotEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackSurfaceVariant),
          border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
        ) {
          Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Icon(Icons.Default.CleaningServices, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
              Column {
                Text("${testOrders.size} Test / Demo Order(s) Detected", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Clean dummy test orders safely while preserving genuine customer records.", color = TextSecondaryDark, fontSize = 10.sp)
              }
            }
            Button(
              onClick = { showCleanTestDialog = true },
              colors = ButtonDefaults.buttonColors(containerColor = RedDiscount.copy(alpha = 0.2f), contentColor = RedDiscount),
              shape = RoundedCornerShape(6.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              modifier = Modifier.height(34.dp),
              border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount)
            ) {
              Text("Clean Test Orders", fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
          }
        }
      }
    }

    // 2. Search Field
    item {
      OutlinedTextField(
        value = orderFilterQuery,
        onValueChange = { orderFilterQuery = it },
        placeholder = { Text("Search by Order #, Customer, Phone, City, Courier, or Tracking #", fontSize = 12.sp) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (orderFilterQuery.isNotBlank()) {
            IconButton(onClick = { orderFilterQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TextMutedDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp)
      )
    }

    // 3. Source Filter Chips (All, Website, Android App)
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        val webCount = remember(orders) { orders.count { it.orderSource.contains("Web", ignoreCase = true) } }
        val appCount = remember(orders) { orders.count { it.orderSource.contains("App", ignoreCase = true) || it.orderSource.contains("Android", ignoreCase = true) } }

        FilterChip(
          selected = selectedSourceFilter == "All",
          onClick = { selectedSourceFilter = "All" },
          label = { Text("All Sources (${orders.size})", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
        )
        FilterChip(
          selected = selectedSourceFilter == "Website",
          onClick = { selectedSourceFilter = "Website" },
          label = { Text("🌐 Website ($webCount)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF3B82F6), selectedLabelColor = Color.White)
        )
        FilterChip(
          selected = selectedSourceFilter == "Android App",
          onClick = { selectedSourceFilter = "Android App" },
          label = { Text("📱 App ($appCount)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
        )
      }
    }

    // 4. Status Filter Chips (All 11 states)
    item {
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
      ) {
        item {
          FilterChip(
            selected = selectedStatusFilter == null,
            onClick = { selectedStatusFilter = null },
            label = { Text("All (${orders.size})", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
        }
        items(OrderStatus.values()) { st ->
          val count = orders.count { it.orderStatus == st }
          FilterChip(
            selected = selectedStatusFilter == st,
            onClick = { selectedStatusFilter = if (selectedStatusFilter == st) null else st },
            label = { Text("${st.displayName} ($count)", fontSize = 11.sp) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
          )
        }
      }
    }

    // 4. Orders List
    if (filteredOrders.isEmpty()) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text("No orders match your filter criteria.", color = TextMutedDark, fontSize = 13.sp)
        }
      }
    } else {
      items(filteredOrders, key = { it.id }) { order ->
        val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
        val formattedDate = remember(order.createdAt) { dateFormatter.format(Date(order.createdAt)) }
        val isThisOrderTest = remember(order) { isTestOrder(order) }

        var isCourierExpanded by remember(order.id) { mutableStateOf(false) }
        val initialPreset = remember(order.id, order.courier) { CourierTrackingUtils.resolvePresetOption(order.courier) }
        var selectedCourierPreset by remember(order.id, order.courier) { mutableStateOf(initialPreset) }
        var customCourierName by remember(order.id, order.courier) {
          mutableStateOf(if (initialPreset == "Other" && !order.courier.equals("Other", ignoreCase = true)) order.courier else "")
        }
        var trackingIdInput by remember(order.id, order.trackingNumber) { mutableStateOf(order.trackingNumber) }
        var trackingUrlInput by remember(order.id, order.trackingUrl) {
          mutableStateOf(
            order.trackingUrl.ifBlank {
              if (order.courier.isNotBlank()) CourierTrackingUtils.defaultTrackingUrlForPreset(initialPreset) else ""
            }
          )
        }
        var courierSaveFeedback by remember(order.id) { mutableStateOf<String?>(null) }

        val savedTrackUrl = remember(order.trackingUrl) { CourierTrackingUtils.normalizeTrackingUrl(order.trackingUrl) }
        val hasSavedTrackingUrl = remember(savedTrackUrl) { CourierTrackingUtils.isValidTrackingUrl(savedTrackUrl) }

        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = androidx.compose.foundation.BorderStroke(1.dp, if (isThisOrderTest) RedDiscount.copy(alpha = 0.5f) else BlackCardBorder)
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header Row: Order ID, Status Badge, Source, Date, Total COD
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(order.orderNumber, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                  Surface(
                    color = when (order.orderStatus) {
                      OrderStatus.DELIVERED -> GreenStock.copy(alpha = 0.2f)
                      OrderStatus.CANCELLED, OrderStatus.RETURNED, OrderStatus.FAILED_DELIVERY -> RedDiscount.copy(alpha = 0.2f)
                      OrderStatus.OUT_FOR_DELIVERY, OrderStatus.IN_TRANSIT, OrderStatus.SHIPPED -> Color(0xFF3B82F6).copy(alpha = 0.2f)
                      else -> GoldPrimary.copy(alpha = 0.2f)
                    },
                    shape = RoundedCornerShape(4.dp),
                    border = androidx.compose.foundation.BorderStroke(
                      1.dp,
                      when (order.orderStatus) {
                        OrderStatus.DELIVERED -> GreenStock
                        OrderStatus.CANCELLED, OrderStatus.RETURNED, OrderStatus.FAILED_DELIVERY -> RedDiscount
                        OrderStatus.OUT_FOR_DELIVERY, OrderStatus.IN_TRANSIT, OrderStatus.SHIPPED -> Color(0xFF3B82F6)
                        else -> GoldPrimary
                      }
                    )
                  ) {
                    Text(
                      order.orderStatus.displayName,
                      color = when (order.orderStatus) {
                        OrderStatus.DELIVERED -> GreenStock
                        OrderStatus.CANCELLED, OrderStatus.RETURNED, OrderStatus.FAILED_DELIVERY -> RedDiscount
                        OrderStatus.OUT_FOR_DELIVERY, OrderStatus.IN_TRANSIT, OrderStatus.SHIPPED -> Color(0xFF60A5FA)
                        else -> GoldPrimary
                      },
                      fontSize = 10.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                  }

                  val isWebOrder = order.orderSource.contains("Web", ignoreCase = true)
                  Surface(
                    color = if (isWebOrder) Color(0xFF1E3A8A).copy(alpha = 0.4f) else GoldPrimary.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isWebOrder) Color(0xFF3B82F6) else GoldPrimary.copy(alpha = 0.6f))
                  ) {
                    Text(
                      text = if (isWebOrder) "Website" else "App",
                      color = if (isWebOrder) Color(0xFF93C5FD) else GoldLight,
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                  }

                  if (isThisOrderTest) {
                    Surface(
                      color = RedDiscount.copy(alpha = 0.15f),
                      shape = RoundedCornerShape(4.dp)
                    ) {
                      Text("TEST", color = RedDiscount, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                  }
                }
                Text("${order.customerName} • ${order.phone} • ${order.city}", color = TextSecondaryDark, fontSize = 12.sp)
                Text(formattedDate, color = TextMutedDark, fontSize = 10.sp)
              }

              Column(horizontalAlignment = Alignment.End) {
                Text("COD Amount", color = TextSecondaryDark, fontSize = 10.sp)
                Text(CurrencyFormatter.format(order.total), fontWeight = FontWeight.ExtraBold, color = GoldPrimary, fontSize = 15.sp)
              }
            }

            HorizontalDivider(color = BlackDivider)

            // Ordered items preview
            Text(
              "${order.items.size} item(s): " + order.items.joinToString(", ") { "${it.productName} (x${it.quantity})" },
              color = TextMutedDark,
              fontSize = 11.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis
            )

            // Simple Per-Order Courier Details Section (Requirement 4 & 5)
            Surface(
              color = BlackSurfaceVariant,
              shape = RoundedCornerShape(10.dp),
              border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (isCourierExpanded) GoldPrimary.copy(alpha = 0.7f) else BlackCardBorder
              ),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isCourierExpanded = !isCourierExpanded },
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.LocalShipping, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(16.dp))
                    Text("Courier Details", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      text = if (isCourierExpanded) "Hide" else if (order.courier.isNotBlank() || order.trackingNumber.isNotBlank()) "Edit" else "Add Courier",
                      color = GoldLight,
                      fontSize = 11.sp,
                      fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                      imageVector = if (isCourierExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                      contentDescription = null,
                      tint = GoldLight,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                }

                // Summary when courier details exist
                if (order.courier.isNotBlank() || order.trackingNumber.isNotBlank() || hasSavedTrackingUrl) {
                  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (order.courier.isNotBlank()) {
                      Text("Courier: ${order.courier}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (order.trackingNumber.isNotBlank()) {
                      Text("Tracking ID: ${order.trackingNumber}", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (hasSavedTrackingUrl) {
                      Text(
                        text = "Website: $savedTrackUrl ↗",
                        color = GoldPrimary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { CourierTrackingUtils.openTrackingWebsite(context, savedTrackUrl) }
                      )
                    }
                  }
                } else if (!isCourierExpanded) {
                  Text(
                    "No courier details assigned yet. Tap 'Add Courier' to enter Courier Name, Tracking ID & Tracking Website URL.",
                    color = TextMutedDark,
                    fontSize = 10.sp
                  )
                }

                if (isCourierExpanded) {
                  HorizontalDivider(color = BlackDivider)

                  Text("Courier Name", color = GoldLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                  FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                  ) {
                    CourierTrackingUtils.COURIER_PRESETS.forEach { preset ->
                      val isSelected = selectedCourierPreset == preset
                      FilterChip(
                        selected = isSelected,
                        onClick = {
                          val prevDefault = CourierTrackingUtils.defaultTrackingUrlForPreset(selectedCourierPreset)
                          selectedCourierPreset = preset
                          val nextDefault = CourierTrackingUtils.defaultTrackingUrlForPreset(preset)
                          if (trackingUrlInput.isBlank() || trackingUrlInput.trim() == prevDefault) {
                            trackingUrlInput = nextDefault
                          }
                        },
                        label = { Text(preset, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                          selectedContainerColor = GoldPrimary,
                          selectedLabelColor = BlackMain,
                          containerColor = BlackCard,
                          labelColor = Color.White
                        )
                      )
                    }
                  }

                  if (selectedCourierPreset == "Other") {
                    OutlinedTextField(
                      value = customCourierName,
                      onValueChange = { customCourierName = it },
                      label = { Text("Custom Courier Name *", fontSize = 11.sp) },
                      placeholder = { Text("e.g. M&P Express, Daewoo FastEx") },
                      singleLine = true,
                      modifier = Modifier.fillMaxWidth()
                    )
                  }

                  OutlinedTextField(
                    value = trackingIdInput,
                    onValueChange = { trackingIdInput = it },
                    label = { Text("Tracking ID / Consignment Number", fontSize = 11.sp) },
                    placeholder = { Text("e.g. TCS-88192045") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                  )

                  OutlinedTextField(
                    value = trackingUrlInput,
                    onValueChange = { trackingUrlInput = it },
                    label = { Text("Courier Tracking Website URL", fontSize = 11.sp) },
                    placeholder = { Text("https://www.tcsexpress.com/track/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                  )

                  if (courierSaveFeedback != null) {
                    Text(courierSaveFeedback!!, color = GreenStock, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                  }

                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    OutlinedButton(
                      onClick = {
                        val finalCourier = CourierTrackingUtils.resolveFinalCourierName(selectedCourierPreset, customCourierName)
                        val cleanUrl = CourierTrackingUtils.normalizeTrackingUrl(trackingUrlInput)
                        val targetStatus = if (order.orderStatus == OrderStatus.PENDING || order.orderStatus == OrderStatus.CONFIRMED || order.orderStatus == OrderStatus.PACKED) {
                          OrderStatus.SHIPPED
                        } else null
                        onSaveCourierDetails(order.id, finalCourier, trackingIdInput.trim(), cleanUrl, targetStatus) {
                          courierSaveFeedback = "Courier details saved for ${order.orderNumber}."
                        }
                      },
                      colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                      border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                      modifier = Modifier.weight(0.9f).height(40.dp),
                      shape = RoundedCornerShape(8.dp)
                    ) {
                      Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("Save", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }

                    Button(
                      onClick = {
                        val finalCourier = CourierTrackingUtils.resolveFinalCourierName(selectedCourierPreset, customCourierName)
                        val cleanUrl = CourierTrackingUtils.normalizeTrackingUrl(trackingUrlInput)
                        val targetStatus = if (order.orderStatus == OrderStatus.PENDING || order.orderStatus == OrderStatus.CONFIRMED || order.orderStatus == OrderStatus.PACKED) {
                          OrderStatus.SHIPPED
                        } else null
                        onSaveCourierDetails(order.id, finalCourier, trackingIdInput.trim(), cleanUrl, targetStatus) { updatedOrder ->
                          courierSaveFeedback = "Saved & sharing with customer..."
                          CourierTrackingUtils.shareCourierDetailsWithCustomer(context, updatedOrder)
                        }
                      },
                      colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                      modifier = Modifier.weight(1.4f).height(40.dp),
                      shape = RoundedCornerShape(8.dp)
                    ) {
                      Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("Save & Share", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                  }
                }
              }
            }

            // Order Action Row: Edit, Invoice & Delete
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Button(
                onClick = { selectedOrderForEdit = order },
                colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 6.dp)
              ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Edit Order", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              OutlinedButton(
                onClick = { selectedOrderForInvoice = order },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldLight),
                border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 6.dp)
              ) {
                Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Invoice", fontWeight = FontWeight.Bold, fontSize = 11.sp)
              }

              OutlinedButton(
                onClick = { orderToDelete = order },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDiscount),
                border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount.copy(alpha = 0.5f)),
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(0.dp)
              ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RedDiscount, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }
    }
  }

  // 1. Edit Order Dialog
  selectedOrderForEdit?.let { ord ->
    AdminEditOrderDialog(
      order = ord,
      onDismiss = { selectedOrderForEdit = null },
      onSave = { updated, log ->
        onEditOrder(updated, log)
        selectedOrderForEdit = null
      }
    )
  }

  // 2. Invoice Dialog (View, Print, WhatsApp)
  selectedOrderForInvoice?.let { ord ->
    OrderInvoiceDialog(
      order = ord,
      onDismiss = { selectedOrderForInvoice = null }
    )
  }

  // 4. Order Delete Confirmation Dialog
  orderToDelete?.let { ord ->
    AlertDialog(
      onDismissRequest = { orderToDelete = null },
      containerColor = BlackSurface,
      title = {
        Text("Delete Order #${ord.orderNumber}?", color = GoldPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Are you sure you want to delete this order? This action will permanently remove it from the system.", color = TextSecondaryDark, fontSize = 12.sp)
          Text("Customer: ${ord.customerName} (${ord.phone})", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          Text("Amount: ${CurrencyFormatter.format(ord.total)}", color = GoldLight, fontSize = 11.sp)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteOrder(ord)
            orderToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White)
        ) {
          Text("Delete Order", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { orderToDelete = null }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }

  // 5. Clean Test Orders Confirmation Dialog
  if (showCleanTestDialog) {
    AlertDialog(
      onDismissRequest = { showCleanTestDialog = false },
      containerColor = BlackSurface,
      title = {
        Text("Clean ${testOrders.size} Test/Demo Orders?", color = GoldPrimary, fontWeight = FontWeight.Bold)
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("This will permanently remove ${testOrders.size} identified demo and test orders from the database.", color = Color.White, fontSize = 12.sp)
          Text("• Genuine customer orders are strictly preserved.\n• Both local and cloud test records will be cleaned.", color = TextSecondaryDark, fontSize = 11.sp)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onCleanTestOrders(testOrders)
            showCleanTestDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = RedDiscount, contentColor = Color.White)
        ) {
          Text("Confirm Cleanup", fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        OutlinedButton(onClick = { showCleanTestDialog = false }) {
          Text("Cancel", color = TextSecondaryDark)
        }
      }
    )
  }
}

@Composable
fun AdminMiniStatCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = BlackCard),
    border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
  ) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text(title, color = TextSecondaryDark, fontSize = 9.sp)
      Text(value, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
  }
}

@Composable
fun AdminInventoryView(
  products: List<Product>,
  onUpdateStock: (Long, Int) -> Unit
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    item {
      Text("Inventory & Stock Level Controller", fontWeight = FontWeight.Bold, color = Color.White)
    }

    items(products, key = { it.id }) { product ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(product.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
            Text("SKU: ${product.sku}", color = TextSecondaryDark, fontSize = 11.sp)
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            IconButton(
              onClick = { if (product.stock > 0) onUpdateStock(product.id, product.stock - 1) },
              modifier = Modifier.size(28.dp).background(BlackSurfaceVariant, RoundedCornerShape(4.dp))
            ) {
              Icon(imageVector = Icons.Default.Remove, contentDescription = "-", tint = Color.White, modifier = Modifier.size(14.dp))
            }

            Text(
              text = "${product.stock}",
              fontWeight = FontWeight.Bold,
              color = if (product.stock <= product.lowStockThreshold) RedDiscount else Color.White,
              modifier = Modifier.padding(horizontal = 8.dp)
            )

            IconButton(
              onClick = { onUpdateStock(product.id, product.stock + 1) },
              modifier = Modifier.size(28.dp).background(BlackSurfaceVariant, RoundedCornerShape(4.dp))
            ) {
              Icon(imageVector = Icons.Default.Add, contentDescription = "+", tint = Color.White, modifier = Modifier.size(14.dp))
            }
          }
        }
      }
    }
  }
}

@Composable
fun AdminCouponsView(
  coupons: List<Coupon>,
  onAddCoupon: () -> Unit,
  onEditCoupon: (Coupon) -> Unit,
  onToggleCouponActive: (Coupon, Boolean) -> Unit,
  onDeleteCoupon: (String) -> Unit
) {
  var searchQuery by remember { mutableStateOf("") }
  var statusFilter by remember { mutableStateOf("ALL") } // ALL, ACTIVE, PAUSED

  val filteredCoupons = remember(coupons, searchQuery, statusFilter) {
    val q = searchQuery.trim()
    coupons.filter { coupon ->
      val matchesStatus = when (statusFilter) {
        "ACTIVE" -> coupon.isActive
        "PAUSED" -> !coupon.isActive
        else -> true
      }
      val matchesQuery = q.isBlank() ||
        coupon.code.contains(q, ignoreCase = true) ||
        coupon.discountValue.toString().contains(q)
      matchesStatus && matchesQuery
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Discount Coupons (${coupons.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Android Admin Coupons via Firebase Firestore (Spin & Win coupons use Supabase)", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Button(
          onClick = onAddCoupon,
          modifier = Modifier.heightIn(min = 48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
          shape = RoundedCornerShape(8.dp)
        ) {
          Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("New Coupon", fontWeight = FontWeight.Bold)
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        label = { Text("Search coupon code...") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondaryDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilterChip(
          selected = statusFilter == "ALL",
          onClick = { statusFilter = "ALL" },
          label = { Text("All (${coupons.size})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
        )
        FilterChip(
          selected = statusFilter == "ACTIVE",
          onClick = { statusFilter = "ACTIVE" },
          label = { Text("Active (${coupons.count { it.isActive }})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenStock, selectedLabelColor = Color.White)
        )
        FilterChip(
          selected = statusFilter == "PAUSED",
          onClick = { statusFilter = "PAUSED" },
          label = { Text("Paused (${coupons.count { !it.isActive }})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RedDiscount, selectedLabelColor = Color.White)
        )
      }
    }

    if (filteredCoupons.isEmpty()) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(32.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            text = if (coupons.isEmpty()) "No coupons created yet. Tap New Coupon to publish one via Firebase Firestore."
            else "No coupons match your filter.",
            color = TextSecondaryDark,
            fontSize = 13.sp
          )
        }
      }
    }

    items(filteredCoupons, key = { it.code }) { coupon ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (coupon.isActive) GoldPrimary.copy(alpha = 0.4f) else BlackCardBorder)
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(coupon.code, fontWeight = FontWeight.Bold, color = GoldPrimary, fontSize = 14.sp)
                Surface(
                  color = if (coupon.isActive) GreenStock.copy(alpha = 0.16f) else RedDiscount.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(4.dp)
                ) {
                  Text(
                    if (coupon.isActive) "ACTIVE" else "PAUSED",
                    color = if (coupon.isActive) GreenStock else RedDiscount,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                  )
                }
              }
              Text(
                text = "Discount: ${if (coupon.discountType == DiscountType.PERCENTAGE) "${coupon.discountValue.toInt()}%" else CurrencyFormatter.format(coupon.discountValue)} | Min: ${CurrencyFormatter.format(coupon.minOrderAmount)}",
                color = TextSecondaryDark,
                fontSize = 11.sp
              )
              val extraInfo = listOfNotNull(
                if (coupon.maxDiscount > 0.0 && coupon.discountType == DiscountType.PERCENTAGE) "Max cap: ${CurrencyFormatter.format(coupon.maxDiscount)}" else null,
                if (coupon.expiryDate.isNotBlank()) "Exp: ${coupon.expiryDate}" else null,
                "Uses left: ${coupon.usageLimit}"
              ).joinToString(" • ")
              Text(extraInfo, color = TextMutedDark, fontSize = 10.sp)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = coupon.isActive,
                onCheckedChange = { active -> onToggleCouponActive(coupon, active) },
                colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
              )
              IconButton(
                onClick = { onEditCoupon(coupon) },
                modifier = Modifier.size(48.dp)
              ) {
                Icon(imageVector = Icons.Default.Edit, contentDescription = "Edit Coupon", tint = GoldPrimary)
              }
              IconButton(
                onClick = { onDeleteCoupon(coupon.code) },
                modifier = Modifier.size(48.dp)
              ) {
                Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete Coupon", tint = RedDiscount)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun AdminSettingsView(
  settings: AppSettings,
  viewModel: ShopViewModel,
  onSaveSettings: (AppSettings) -> Unit
) {
  var whatsapp by remember(settings) { mutableStateOf(settings.whatsappNumber) }
  var email by remember(settings) { mutableStateOf(settings.supportEmail) }
  var storeLocation by remember(settings) { mutableStateOf(settings.storeLocation) }
  var websiteUrl by remember(settings) { mutableStateOf(settings.websiteUrl) }
  var isFreeDeliveryEnabled by remember(settings) { mutableStateOf(settings.isFreeDeliveryEnabled) }
  var deliveryFee by remember(settings) { mutableStateOf(settings.defaultDeliveryFee.toLong().toString()) }
  var freeThreshold by remember(settings) { mutableStateOf(settings.freeDeliveryThreshold.toLong().toString()) }
  var progressMsg by remember(settings) { mutableStateOf(settings.freeDeliveryProgressMessage) }
  var unlockedMsg by remember(settings) { mutableStateOf(settings.freeDeliveryUnlockedMessage) }

  var isCodEnabled by remember(settings) { mutableStateOf(settings.isCodEnabled) }
  var isBankTransferEnabled by remember(settings) { mutableStateOf(settings.isBankTransferEnabled) }
  var isJazzCashEnabled by remember(settings) { mutableStateOf(settings.isJazzCashEnabled) }
  var isEasyPaisaEnabled by remember(settings) { mutableStateOf(settings.isEasyPaisaEnabled) }
  var bankName by remember(settings) { mutableStateOf(settings.bankName) }
  var bankAccountTitle by remember(settings) { mutableStateOf(settings.bankAccountTitle) }
  var bankAccountNumber by remember(settings) { mutableStateOf(settings.bankAccountNumber) }
  var bankIban by remember(settings) { mutableStateOf(settings.bankIban) }
  var jazzCashNumber by remember(settings) { mutableStateOf(settings.jazzCashNumber) }
  var jazzCashAccountTitle by remember(settings) { mutableStateOf(settings.jazzCashAccountTitle) }
  var easyPaisaNumber by remember(settings) { mutableStateOf(settings.easyPaisaNumber) }
  var easyPaisaAccountTitle by remember(settings) { mutableStateOf(settings.easyPaisaAccountTitle) }
  var paymentInstructions by remember(settings) { mutableStateOf(settings.paymentInstructions) }

  val adminError by viewModel.adminErrorMessage.collectAsState()
  val adminFeedback by viewModel.adminFeedbackMessage.collectAsState()
  var saveAttempted by remember { mutableStateOf(false) }
  val savedSuccess = saveAttempted && adminError == null && adminFeedback != null

  var showAdminChangePasswordDialog by remember { mutableStateOf(false) }
  var passwordNotice by remember { mutableStateOf<String?>(null) }

  val saveCombinedSettings: () -> Unit = {
    saveAttempted = true
    onSaveSettings(
      settings.copy(
        whatsappNumber = whatsapp.trim().ifBlank { settings.whatsappNumber },
        supportEmail = email.trim().ifBlank { settings.supportEmail },
        defaultDeliveryFee = (deliveryFee.toDoubleOrNull() ?: settings.defaultDeliveryFee).coerceAtLeast(0.0),
        freeDeliveryThreshold = (freeThreshold.toDoubleOrNull() ?: settings.freeDeliveryThreshold).coerceAtLeast(0.0),
        isFreeDeliveryEnabled = isFreeDeliveryEnabled,
        freeDeliveryProgressMessage = progressMsg.trim().ifBlank { DeliveryCalculator.DEFAULT_PROGRESS_MESSAGE },
        freeDeliveryUnlockedMessage = unlockedMsg.trim().ifBlank { DeliveryCalculator.DEFAULT_UNLOCKED_MESSAGE },
        storeLocation = storeLocation.trim().ifBlank { settings.storeLocation },
        websiteUrl = websiteUrl.trim().ifBlank { settings.websiteUrl },
        isCodEnabled = isCodEnabled,
        isBankTransferEnabled = isBankTransferEnabled,
        isJazzCashEnabled = isJazzCashEnabled,
        isEasyPaisaEnabled = isEasyPaisaEnabled,
        bankName = bankName.trim(),
        bankAccountTitle = bankAccountTitle.trim(),
        bankAccountNumber = bankAccountNumber.trim(),
        bankIban = bankIban.trim(),
        jazzCashNumber = jazzCashNumber.trim(),
        jazzCashAccountTitle = jazzCashAccountTitle.trim(),
        easyPaisaNumber = easyPaisaNumber.trim(),
        easyPaisaAccountTitle = easyPaisaAccountTitle.trim(),
        paymentInstructions = paymentInstructions.trim()
      )
    )
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    item {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("App Store, Shipping & Payment Settings", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
        Text("Android-specific settings synced via Firebase Firestore", color = TextSecondaryDark, fontSize = 11.sp)
      }
    }

    // 1. Store & Shipping Settings Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("Shipping & Free Delivery Settings", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Enable Free Delivery Promotion", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
              Text("Applies to Cart progress bar & Checkout across Android Apps", color = TextSecondaryDark, fontSize = 11.sp)
            }
            Switch(
              checked = isFreeDeliveryEnabled,
              onCheckedChange = { isFreeDeliveryEnabled = it; saveAttempted = false },
              colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GoldPrimary)
            )
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = deliveryFee,
              onValueChange = { deliveryFee = it; saveAttempted = false },
              label = { Text("Standard Fee (PKR)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )

            OutlinedTextField(
              value = freeThreshold,
              onValueChange = { freeThreshold = it; saveAttempted = false },
              label = { Text("Free Threshold (PKR)") },
              singleLine = true,
              enabled = isFreeDeliveryEnabled,
              modifier = Modifier.weight(1f)
            )
          }

          OutlinedTextField(
            value = progressMsg,
            onValueChange = { progressMsg = it; saveAttempted = false },
            label = { Text("Progress Bar Message ({amount} placeholder)") },
            singleLine = true,
            enabled = isFreeDeliveryEnabled,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = unlockedMsg,
            onValueChange = { unlockedMsg = it; saveAttempted = false },
            label = { Text("Unlocked Free Delivery Message") },
            singleLine = true,
            enabled = isFreeDeliveryEnabled,
            modifier = Modifier.fillMaxWidth()
          )

          HorizontalDivider(color = BlackDivider)
          Text("Store Contact & Display Details", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)

          OutlinedTextField(
            value = whatsapp,
            onValueChange = { whatsapp = it; saveAttempted = false },
            label = { Text("Official WhatsApp Number") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = email,
            onValueChange = { email = it; saveAttempted = false },
            label = { Text("Support Email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = storeLocation,
            onValueChange = { storeLocation = it; saveAttempted = false },
            label = { Text("Store Location") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          OutlinedTextField(
            value = websiteUrl,
            onValueChange = { websiteUrl = it; saveAttempted = false },
            label = { Text("Official Store Website URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )

          Button(
            onClick = saveCombinedSettings,
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
          ) {
            Text("Save App Settings to Firebase", fontWeight = FontWeight.Bold)
          }

          if (saveAttempted && !adminError.isNullOrBlank()) {
            Text(adminError.orEmpty(), color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
          } else if (savedSuccess) {
            Text("App settings saved & synced via Firebase Firestore!", color = GreenStock, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    }

    // 1.5 Payment Gateway Settings Card
    item {
      AdminPaymentSettingsCard(
        isCodEnabled = isCodEnabled,
        onCodEnabledChange = { isCodEnabled = it; saveAttempted = false },
        isBankTransferEnabled = isBankTransferEnabled,
        onBankTransferEnabledChange = { isBankTransferEnabled = it; saveAttempted = false },
        isJazzCashEnabled = isJazzCashEnabled,
        onJazzCashEnabledChange = { isJazzCashEnabled = it; saveAttempted = false },
        isEasyPaisaEnabled = isEasyPaisaEnabled,
        onEasyPaisaEnabledChange = { isEasyPaisaEnabled = it; saveAttempted = false },
        bankName = bankName,
        onBankNameChange = { bankName = it; saveAttempted = false },
        bankAccountTitle = bankAccountTitle,
        onBankAccountTitleChange = { bankAccountTitle = it; saveAttempted = false },
        bankAccountNumber = bankAccountNumber,
        onBankAccountNumberChange = { bankAccountNumber = it; saveAttempted = false },
        bankIban = bankIban,
        onBankIbanChange = { bankIban = it; saveAttempted = false },
        jazzCashNumber = jazzCashNumber,
        onJazzCashNumberChange = { jazzCashNumber = it; saveAttempted = false },
        jazzCashAccountTitle = jazzCashAccountTitle,
        onJazzCashAccountTitleChange = { jazzCashAccountTitle = it; saveAttempted = false },
        easyPaisaNumber = easyPaisaNumber,
        onEasyPaisaNumberChange = { easyPaisaNumber = it; saveAttempted = false },
        easyPaisaAccountTitle = easyPaisaAccountTitle,
        onEasyPaisaAccountTitleChange = { easyPaisaAccountTitle = it; saveAttempted = false },
        paymentInstructions = paymentInstructions,
        onPaymentInstructionsChange = { paymentInstructions = it; saveAttempted = false },
        onSaveAllSettings = saveCombinedSettings,
        savedSuccess = savedSuccess
      )
    }

    // 2. Administrator Credentials & Safe Password Reset Section
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldPrimary)
            Text("Administrator Credentials & Security", color = GoldPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          }

          Divider(color = BlackDivider)

          SummaryRow("Admin Username", "arshad_admin", valueColor = GoldLight)
          SummaryRow("Admin Email", "info@arshadcollection.store", valueColor = Color.White)
          SummaryRow("Security Status", "Encrypted & Salted SHA-256", valueColor = GreenStock)

          Text(
            "To reset or change your administrative password safely, enter your current password and choose a new secure password below.",
            color = TextSecondaryDark,
            fontSize = 11.sp,
            lineHeight = 16.sp
          )

          OutlinedButton(
            onClick = { showAdminChangePasswordDialog = true },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
            modifier = Modifier.fillMaxWidth()
          ) {
            Icon(Icons.Default.LockReset, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Change Admin Password", fontWeight = FontWeight.Bold)
          }

          if (passwordNotice != null) {
            Text(passwordNotice!!, color = GreenStock, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }

  if (showAdminChangePasswordDialog) {
    ChangePasswordDialog(
      onDismiss = { showAdminChangePasswordDialog = false },
      onChangePassword = { oldPass, newPass ->
        viewModel.changeUserPassword(
          oldPass = oldPass,
          newPass = newPass,
          onSuccess = {
            showAdminChangePasswordDialog = false
            passwordNotice = "Admin password updated successfully!"
          },
          onError = { err ->
            passwordNotice = err
          }
        )
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductFormDialog(
  initialProduct: Product? = null,
  categories: List<Category>,
  viewModel: ShopViewModel,
  onDismiss: () -> Unit,
  onSave: (Product) -> Unit
) {
  val context = LocalContext.current
  val isEditMode = initialProduct != null

  var name by remember { mutableStateOf(initialProduct?.name ?: "") }
  var sku by remember { mutableStateOf(initialProduct?.sku ?: "") }
  var price by remember { mutableStateOf(initialProduct?.price?.let { if (it > 0) it.toLong().toString() else "" } ?: "") }
  var salePrice by remember { mutableStateOf(initialProduct?.salePrice?.let { if (it > 0) it.toLong().toString() else "" } ?: "") }
  var stock by remember { mutableStateOf((initialProduct?.stock ?: 10).toString()) }
  var lowStockThreshold by remember { mutableStateOf((initialProduct?.lowStockThreshold ?: 3).toString()) }
  var brand by remember { mutableStateOf(initialProduct?.brand ?: "Arshad Collection") }
  var selectedCategory by remember { mutableStateOf(initialProduct?.categoryId ?: categories.firstOrNull()?.id ?: "men") }
  var subcategoryId by remember { mutableStateOf(initialProduct?.subcategoryId ?: "") }
  var sizesInput by remember { mutableStateOf(initialProduct?.sizes?.joinToString(", ") ?: "") }
  var colorsInput by remember { mutableStateOf(initialProduct?.colors?.joinToString(", ") ?: "") }
  var tagsInput by remember { mutableStateOf(initialProduct?.tags?.joinToString(", ") ?: "") }
  var description by remember { mutableStateOf(initialProduct?.description ?: "") }
  var images by remember { mutableStateOf(initialProduct?.images ?: emptyList()) }
  var isActive by remember { mutableStateOf(initialProduct?.isActive ?: true) }
  var isFeatured by remember { mutableStateOf(initialProduct?.isFeatured ?: false) }
  var isNewArrival by remember { mutableStateOf(initialProduct?.isNewArrival ?: !isEditMode) }
  var isBestSeller by remember { mutableStateOf(initialProduct?.isBestSeller ?: false) }
  var imageIndexToReplace by remember { mutableStateOf<Int?>(null) }
  var manualUrl by remember { mutableStateOf("") }
  var formError by remember { mutableStateOf<String?>(null) }

  val isUploading by viewModel.isUploadingImage.collectAsState()
  val uploadMsg by viewModel.uploadMessage.collectAsState()
  val uploadErr by viewModel.uploadError.collectAsState()

  // Android Photo Picker for replacing an existing image
  val replaceImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    uri?.let {
      val targetIndex = imageIndexToReplace
      if (targetIndex != null) {
        viewModel.uploadImage(it, context, folder = "products") { uploadedUrl ->
          if (targetIndex in images.indices) {
            val list = images.toMutableList()
            list[targetIndex] = uploadedUrl
            images = list
          }
          imageIndexToReplace = null
        }
      }
    }
  }

  // Android Photo Picker for single image addition
  val singleImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    uri?.let {
      viewModel.uploadImage(it, context, folder = "products") { uploadedUrl ->
        images = (images + uploadedUrl).distinct()
      }
    }
  }

  // Android Photo Picker for multiple image addition
  val multipleImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
  ) { uris ->
    uris.forEach { uri ->
      viewModel.uploadImage(uri, context, folder = "products") { uploadedUrl ->
        images = (images + uploadedUrl).distinct()
      }
    }
  }

  AlertDialog(
    onDismissRequest = {
      viewModel.clearUploadStatus()
      onDismiss()
    },
    containerColor = BlackSurface,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = if (isEditMode) Icons.Default.Edit else Icons.Default.Add,
          contentDescription = null,
          tint = GoldPrimary
        )
        Text(
          text = if (isEditMode) "Edit Product" else "Add New Product",
          color = GoldPrimary,
          fontWeight = FontWeight.Bold
        )
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it; formError = null },
            label = { Text("Product Name *") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          OutlinedTextField(
            value = sku,
            onValueChange = { sku = it },
            label = { Text("SKU Code (e.g. AC-MEN-005) *") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = price,
              onValueChange = { price = it; formError = null },
              label = { Text("Price (PKR) *") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = salePrice,
              onValueChange = { salePrice = it },
              label = { Text("Sale Price") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = stock,
              onValueChange = { stock = it },
              label = { Text("Stock Qty") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = lowStockThreshold,
              onValueChange = { lowStockThreshold = it },
              label = { Text("Low Stock Alert") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = brand,
              onValueChange = { brand = it },
              label = { Text("Brand") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
              value = subcategoryId,
              onValueChange = { subcategoryId = it },
              label = { Text("Subcategory (Optional)") },
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
          }
        }

        item {
          OutlinedTextField(
            value = sizesInput,
            onValueChange = { sizesInput = it },
            label = { Text("Sizes (comma-separated, e.g. S, M, L, XL)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          OutlinedTextField(
            value = colorsInput,
            onValueChange = { colorsInput = it },
            label = { Text("Colors (comma-separated, e.g. Black, Gold, Ivory)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          OutlinedTextField(
            value = tagsInput,
            onValueChange = { tagsInput = it },
            label = { Text("Tags (comma-separated, e.g. embroidered, festive)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        // Category selection chips
        item {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Category *", color = TextSecondaryDark, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(categories) { cat ->
                val isSel = selectedCategory == cat.id
                FilterChip(
                  selected = isSel,
                  onClick = { selectedCategory = cat.id },
                  label = { Text(cat.name, fontSize = 11.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = GoldPrimary,
                    selectedLabelColor = BlackMain,
                    containerColor = BlackSurfaceVariant,
                    labelColor = Color.White
                  )
                )
              }
            }
          }
        }

        // Product Images Gallery Section
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text("Product Images (${images.size})", fontWeight = FontWeight.Bold, color = GoldLight, fontSize = 12.sp)
                if (images.isNotEmpty()) {
                  TextButton(
                    onClick = { images = emptyList() },
                    contentPadding = PaddingValues(0.dp)
                  ) {
                    Text("Clear All", color = RedDiscount, fontSize = 10.sp)
                  }
                }
              }

              // Image Preview Carousel with Replace & Delete actions
              if (images.isNotEmpty()) {
                LazyRow(
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                  itemsIndexed(images) { index, img ->
                    Box(
                      modifier = Modifier
                        .size(86.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BlackSurfaceVariant)
                        .border(
                          width = if (index == 0) 2.dp else 1.dp,
                          color = if (index == 0) GoldPrimary else BlackCardBorder,
                          shape = RoundedCornerShape(10.dp)
                        )
                    ) {
                      ProductImageView(
                        imageSource = img,
                        contentDescription = "Image ${index + 1}",
                        modifier = Modifier.fillMaxSize()
                      )

                      // Primary Badge on main image
                      if (index == 0) {
                        Surface(
                          color = GoldPrimary,
                          shape = RoundedCornerShape(bottomEnd = 6.dp),
                          modifier = Modifier.align(Alignment.TopStart)
                        ) {
                          Text(
                            text = "MAIN",
                            color = BlackMain,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                          )
                        }
                      }

                      // Action bar overlay (Replace, Make Main, Delete)
                      Row(
                        modifier = Modifier
                          .align(Alignment.BottomCenter)
                          .fillMaxWidth()
                          .background(Color.Black.copy(alpha = 0.75f))
                          .padding(horizontal = 2.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                      ) {
                        // Replace button
                        IconButton(
                          onClick = {
                            imageIndexToReplace = index
                            replaceImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                          },
                          modifier = Modifier.size(20.dp)
                        ) {
                          Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Replace Image",
                            tint = GoldPrimary,
                            modifier = Modifier.size(13.dp)
                          )
                        }

                        // Make primary (if not already main)
                        if (index != 0) {
                          IconButton(
                            onClick = {
                              val list = images.toMutableList()
                              val item = list.removeAt(index)
                              list.add(0, item)
                              images = list
                            },
                            modifier = Modifier.size(20.dp)
                          ) {
                            Icon(
                              imageVector = Icons.Default.Star,
                              contentDescription = "Set Primary",
                              tint = GoldWarm,
                              modifier = Modifier.size(13.dp)
                            )
                          }
                        }

                        // Remove button
                        IconButton(
                          onClick = {
                            images = images.filterIndexed { i, _ -> i != index }
                          },
                          modifier = Modifier.size(20.dp)
                        ) {
                          Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove Image",
                            tint = RedDiscount,
                            modifier = Modifier.size(13.dp)
                          )
                        }
                      }
                    }
                  }
                }
              } else {
                Text(
                  "No images attached. Select from gallery or add image URL.",
                  color = TextMutedDark,
                  fontSize = 11.sp
                )
              }

              // Upload Action Buttons (Multiple & Single Gallery Pickers)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Button(
                  onClick = {
                    multipleImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                  modifier = Modifier.weight(1.2f)
                ) {
                  Icon(imageVector = Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Upload Gallery", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                  onClick = {
                    singleImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary),
                  border = androidx.compose.foundation.BorderStroke(1.dp, GoldPrimary),
                  modifier = Modifier.weight(1f)
                ) {
                  Icon(imageVector = Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Add Single", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }

              // Validation & Specs hint
              Text(
                text = "✓ Supported: JPEG, PNG, WebP (Max 10MB per image). Saved to persistent storage.",
                color = TextSecondaryDark,
                fontSize = 10.sp
              )

              // Manual URL entry fallback
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                OutlinedTextField(
                  value = manualUrl,
                  onValueChange = { manualUrl = it },
                  placeholder = { Text("https://example.com/image.jpg", fontSize = 10.sp) },
                  singleLine = true,
                  modifier = Modifier.weight(1f)
                )
                Button(
                  onClick = {
                    if (manualUrl.isNotBlank()) {
                      images = (images + manualUrl.trim()).distinct()
                      manualUrl = ""
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = BlackSurfaceVariant, contentColor = GoldPrimary)
                ) {
                  Text("Add URL", fontSize = 11.sp)
                }
              }

              // Upload status / feedback
              if (isUploading) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(GoldPrimary.copy(alpha = 0.1f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GoldPrimary, strokeWidth = 2.dp)
                  Text(uploadMsg ?: "Uploading image to persistent storage...", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
              }

              if (uploadErr != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(RedDiscount.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RedDiscount, modifier = Modifier.size(16.dp))
                  Text(uploadErr ?: "", color = RedDiscount, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }

              if (uploadMsg != null && !isUploading) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(GreenStock.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  Icon(Icons.Default.CheckCircle, contentDescription = null, tint = GreenStock, modifier = Modifier.size(16.dp))
                  Text(uploadMsg ?: "", color = GreenStock, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }

        item {
          OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Short Description") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackCard),
            border = BorderStroke(1.dp, BlackCardBorder)
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Visibility & Merchandising Flags", color = GoldLight, fontWeight = FontWeight.Bold, fontSize = 12.sp)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Published (Visible to Customers)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                  Text("Unpublish to hide from Website & Customer Apps", color = TextSecondaryDark, fontSize = 10.sp)
                }
                Switch(
                  checked = isActive,
                  onCheckedChange = { isActive = it },
                  colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
                )
              }
              LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                  FilterChip(
                    selected = isFeatured,
                    onClick = { isFeatured = !isFeatured },
                    label = { Text("Featured", fontSize = 11.sp) }
                  )
                }
                item {
                  FilterChip(
                    selected = isNewArrival,
                    onClick = { isNewArrival = !isNewArrival },
                    label = { Text("New Arrival", fontSize = 11.sp) }
                  )
                }
                item {
                  FilterChip(
                    selected = isBestSeller,
                    onClick = { isBestSeller = !isBestSeller },
                    label = { Text("Best Seller", fontSize = 11.sp) }
                  )
                }
              }
            }
          }
        }

        if (formError != null) {
          item {
            Text(formError ?: "", color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (name.isBlank()) {
            formError = "Please enter product name."
            return@Button
          }
          val parsedPrice = price.toDoubleOrNull()
          if (parsedPrice == null || parsedPrice <= 0) {
            formError = "Please enter a valid regular price."
            return@Button
          }
          val parsedSalePrice = salePrice.trim().takeIf { it.isNotBlank() }?.toDoubleOrNull()
          if (salePrice.isNotBlank() && (parsedSalePrice == null || parsedSalePrice <= 0.0 || parsedSalePrice >= parsedPrice)) {
            formError = "Sale price must be greater than 0 and less than regular price."
            return@Button
          }

          fun parseCsv(input: String): List<String> =
            input.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()

          viewModel.clearUploadStatus()
          onSave(
            Product(
              id = initialProduct?.id ?: 0L,
              supabaseId = initialProduct?.supabaseId.orEmpty(),
              name = name.trim(),
              slug = initialProduct?.slug?.ifBlank { name.trim().lowercase().replace("[^a-z0-9]+".toRegex(), "-") }
                ?: name.trim().lowercase().replace("[^a-z0-9]+".toRegex(), "-"),
              sku = sku.ifBlank { "AC-ITEM-${System.currentTimeMillis() % 1000}" }.trim(),
              price = parsedPrice,
              salePrice = parsedSalePrice,
              costPrice = initialProduct?.costPrice,
              stock = (stock.toIntOrNull() ?: 10).coerceAtLeast(0),
              lowStockThreshold = (lowStockThreshold.toIntOrNull() ?: 3).coerceAtLeast(0),
              categoryId = selectedCategory,
              subcategoryId = subcategoryId.trim(),
              brand = brand.trim().ifBlank { "Arshad Collection" },
              description = description.ifBlank { name }.trim(),
              shortDescription = description.ifBlank { name }.trim(),
              images = images,
              sizes = parseCsv(sizesInput),
              colors = parseCsv(colorsInput),
              tags = parseCsv(tagsInput),
              rating = initialProduct?.rating ?: 4.8f,
              reviewCount = initialProduct?.reviewCount ?: 0,
              isFeatured = isFeatured,
              isBestSeller = isBestSeller,
              isNewArrival = isNewArrival,
              isActive = isActive,
              createdAt = initialProduct?.createdAt ?: System.currentTimeMillis()
            )
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
      ) {
        Text(if (isEditMode) "Save Changes" else "Add Product", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = {
        viewModel.clearUploadStatus()
        onDismiss()
      }) {
        Text("Cancel", color = TextSecondaryDark)
      }
    }
  )
}

@Composable
fun CategoryFormDialog(
  initialCategory: Category? = null,
  viewModel: ShopViewModel,
  onDismiss: () -> Unit,
  onSave: (Category) -> Unit
) {
  val context = LocalContext.current
  val isEditMode = initialCategory != null

  var name by remember { mutableStateOf(initialCategory?.name ?: "") }
  var id by remember { mutableStateOf(initialCategory?.id ?: "") }
  var subcategoriesInput by remember { mutableStateOf(initialCategory?.subcategories?.joinToString(", ") ?: "") }
  var sortOrder by remember { mutableStateOf((initialCategory?.sortOrder ?: 0).toString()) }
  var isActive by remember { mutableStateOf(initialCategory?.isActive ?: true) }
  var imageResName by remember { mutableStateOf(initialCategory?.imageResName ?: "") }
  var manualUrl by remember { mutableStateOf("") }
  var formError by remember { mutableStateOf<String?>(null) }

  val isUploading by viewModel.isUploadingImage.collectAsState()
  val uploadMsg by viewModel.uploadMessage.collectAsState()
  val uploadErr by viewModel.uploadError.collectAsState()

  val categoryImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    uri?.let {
      viewModel.uploadImage(it, context, folder = "categories") { uploadedUrl ->
        imageResName = uploadedUrl
      }
    }
  }

  AlertDialog(
    onDismissRequest = {
      viewModel.clearUploadStatus()
      onDismiss()
    },
    containerColor = BlackSurface,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Icon(
          imageVector = if (isEditMode) Icons.Default.Edit else Icons.Default.Category,
          contentDescription = null,
          tint = GoldPrimary
        )
        Text(
          text = if (isEditMode) "Edit Category" else "Add New Category",
          color = GoldPrimary,
          fontWeight = FontWeight.Bold
        )
      }
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item {
          OutlinedTextField(
            value = name,
            onValueChange = {
              name = it
              formError = null
              if (!isEditMode && id.isBlank()) {
                id = it.trim().lowercase().replace(" ", "_").replace("'", "")
              }
            },
            label = { Text("Category Name * (e.g. Kids Wear)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          OutlinedTextField(
            value = id,
            onValueChange = { id = it },
            label = { Text("Category Identifier / Slug *") },
            singleLine = true,
            enabled = !isEditMode,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          OutlinedTextField(
            value = subcategoriesInput,
            onValueChange = { subcategoriesInput = it },
            label = { Text("Subcategories (comma-separated, Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            OutlinedTextField(
              value = sortOrder,
              onValueChange = { sortOrder = it },
              label = { Text("Sort Order") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.weight(1f)
            )
            Row(
              modifier = Modifier.weight(1f),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text("Active", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
              Switch(
                checked = isActive,
                onCheckedChange = { isActive = it },
                colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
              )
            }
          }
        }

        // Image Upload Section
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = BlackCard),
            border = androidx.compose.foundation.BorderStroke(1.dp, BlackCardBorder)
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              Text("Category Image", fontWeight = FontWeight.Bold, color = GoldLight, fontSize = 12.sp)

              // Image preview circle
              Box(
                modifier = Modifier
                  .size(76.dp)
                  .clip(CircleShape)
                  .background(BlackSurfaceVariant)
                  .border(2.dp, GoldPrimary, CircleShape),
                contentAlignment = Alignment.Center
              ) {
                if (imageResName.isNotBlank()) {
                  ProductImageView(
                    imageSource = imageResName,
                    contentDescription = name,
                    modifier = Modifier.fillMaxSize()
                  )
                } else {
                  Icon(imageVector = Icons.Default.Category, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(36.dp))
                }
              }

              // Upload Buttons
              // Upload / Replace & Remove Buttons
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Button(
                  onClick = {
                    categoryImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
                  modifier = Modifier.weight(1f)
                ) {
                  Icon(imageVector = Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(
                    text = if (imageResName.isNotBlank()) "Replace Image" else "Upload Image",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                  )
                }

                if (imageResName.isNotBlank()) {
                  OutlinedButton(
                    onClick = { imageResName = "" },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RedDiscount),
                    border = androidx.compose.foundation.BorderStroke(1.dp, RedDiscount),
                    modifier = Modifier.weight(0.7f)
                  ) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Remove", fontSize = 11.sp)
                  }
                }
              }

              // Validation & Specs hint
              Text(
                text = "✓ Supported: JPEG, PNG, WebP (Max 10MB). Saved persistently to database & cloud.",
                color = TextSecondaryDark,
                fontSize = 10.sp
              )

              // Manual URL entry
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                OutlinedTextField(
                  value = manualUrl,
                  onValueChange = { manualUrl = it },
                  placeholder = { Text("https://example.com/cat.jpg", fontSize = 10.sp) },
                  singleLine = true,
                  modifier = Modifier.weight(1f)
                )
                Button(
                  onClick = {
                    if (manualUrl.isNotBlank()) {
                      imageResName = manualUrl.trim()
                      manualUrl = ""
                    }
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = BlackSurfaceVariant, contentColor = GoldPrimary)
                ) {
                  Text("Set URL", fontSize = 11.sp)
                }
              }

              // Upload status / feedback
              if (isUploading) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(GoldPrimary.copy(alpha = 0.1f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GoldPrimary, strokeWidth = 2.dp)
                  Text(uploadMsg ?: "Uploading category image...", color = GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
              }

              if (uploadErr != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(RedDiscount.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RedDiscount, modifier = Modifier.size(16.dp))
                  Text(uploadErr ?: "", color = RedDiscount, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }

              if (uploadMsg != null && !isUploading) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .background(GreenStock.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .padding(8.dp)
                ) {
                  Icon(Icons.Default.CheckCircle, contentDescription = null, tint = GreenStock, modifier = Modifier.size(16.dp))
                  Text(uploadMsg ?: "", color = GreenStock, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }

        if (formError != null) {
          item {
            Text(formError ?: "", color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (name.isBlank()) {
            formError = "Please enter category name."
            return@Button
          }
          val finalId = if (id.isNotBlank()) id.trim() else name.trim().lowercase().replace(" ", "_")
          val parsedSubcategories = subcategoriesInput.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
          viewModel.clearUploadStatus()
          onSave(
            Category(
              id = finalId,
              name = name.trim(),
              slug = finalId,
              imageResName = imageResName.ifBlank { initialCategory?.imageResName ?: "cat_men_wear_1787981550518" },
              productCount = initialCategory?.productCount ?: 0,
              subcategories = parsedSubcategories,
              sortOrder = sortOrder.toIntOrNull() ?: (initialCategory?.sortOrder ?: 0),
              isActive = isActive
            )
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
      ) {
        Text(if (isEditMode) "Save Changes" else "Add Category", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = {
        viewModel.clearUploadStatus()
        onDismiss()
      }) {
        Text("Cancel", color = TextSecondaryDark)
      }
    }
  )
}

@Composable
fun AddCouponDialog(
  onDismiss: () -> Unit,
  onSave: (Coupon) -> Unit
) {
  EnhancedCouponDialog(initialCoupon = null, onDismiss = onDismiss, onSave = onSave)
}

@Composable
fun AdminNotificationsView(
  viewModel: ShopViewModel
) {
  val isAdmin by viewModel.isAdminLoggedIn.collectAsState()
  if (!isAdmin) return

  val notifications: List<NotificationItem> by viewModel.notifications.collectAsState()
  val registeredDeviceCount by viewModel.registeredDeviceCount.collectAsState()
  val lastBroadcastStatus by viewModel.lastBroadcastStatus.collectAsState()

  LaunchedEffect(isAdmin) {
    if (isAdmin) {
      viewModel.refreshRegisteredDeviceCount()
    }
  }

  var title by remember { mutableStateOf("") }
  var message by remember { mutableStateOf("") }
  var selectedType by remember { mutableStateOf("PROMO") } // PROMO, ANNOUNCEMENT, SYSTEM
  var selectedProductSlug by remember { mutableStateOf("") }
  var customLink by remember { mutableStateOf("") }
  var isSending by remember { mutableStateOf(false) }
  var statusMessage by remember { mutableStateOf<String?>(null) }
  var isError by remember { mutableStateOf(false) }

  val promoCount = remember(notifications) { notifications.count { it.type == "PROMO" } }
  val newProductCount = remember(notifications) { notifications.count { it.type == "NEW_PRODUCT" || it.type == "PRODUCT_UPDATE" } }
  val orderCount = remember(notifications) { notifications.count { it.type == "ORDER" } }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column {
          Text(
            "Customer Notification Management",
            style = MaterialTheme.typography.titleLarge,
            color = GoldPrimary,
            fontWeight = FontWeight.Bold
          )
          Text(
            "Broadcast store alerts, offers, and manage automated push notifications",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondaryDark
          )
        }
      }
    }

    // Stats Overview Cards
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Card(
          modifier = Modifier.weight(1f),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.3f))
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text("Total Broadcasts", color = TextSecondaryDark, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text("${notifications.size}", color = GoldPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
          }
        }
        Card(
          modifier = Modifier.weight(1f),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.2f))
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text("Promos & Alerts", color = TextSecondaryDark, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text("$promoCount", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
          }
        }
        Card(
          modifier = Modifier.weight(1f),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.2f))
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text("Product Updates", color = TextSecondaryDark, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text("$newProductCount", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
          }
        }
        Card(
          modifier = Modifier.weight(1f),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.25f))
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text("Push Devices", color = TextSecondaryDark, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              registeredDeviceCount?.toString() ?: "—",
              color = GoldPrimary,
              fontSize = 20.sp,
              fontWeight = FontWeight.Bold
            )
          }
        }
      }
    }

    // Broadcast Composer Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f))
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(imageVector = Icons.Default.Campaign, contentDescription = null, tint = GoldPrimary)
            Text(
              "Create & Broadcast Push Notification",
              color = GoldPrimary,
              fontWeight = FontWeight.Bold,
              fontSize = 16.sp
            )
          }

          Text(
            "Deliver instant alerts to all customer devices with real push notifications and in-app activity logs.",
            color = TextSecondaryDark,
            fontSize = 12.sp
          )

          // Type Selector Tabs
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            listOf(
              "PROMO" to "Promotional Offer",
              "ANNOUNCEMENT" to "Important Alert",
              "SYSTEM" to "Store Update"
            ).forEach { (typeKey, label) ->
              val isSelected = selectedType == typeKey
              Surface(
                modifier = Modifier
                  .weight(1f)
                  .clickable { selectedType = typeKey },
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) GoldPrimary else BlackSurface,
                border = BorderStroke(1.dp, if (isSelected) GoldPrimary else TextSecondaryDark.copy(alpha = 0.3f))
              ) {
                Box(modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                  Text(
                    label,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) BlackMain else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
              }
            }
          }

          // Input Title
          OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Notification Title * (e.g. 🌙 Eid Festive Sale Live!)") },
            placeholder = { Text("Special announcement title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              cursorColor = GoldPrimary
            )
          )

          // Input Message
          OutlinedTextField(
            value = message,
            onValueChange = { message = it },
            label = { Text("Message Body * (e.g. Enjoy up to 25% off luxury menswear & perfumes...)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5,
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              cursorColor = GoldPrimary
            )
          )

          // Action Link or Product Link
          OutlinedTextField(
            value = customLink,
            onValueChange = { customLink = it },
            label = { Text("Action Link / Website URL (optional)") },
            placeholder = { Text("https://www.arshadcollection.store/products/...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = GoldPrimary,
              focusedLabelColor = GoldPrimary,
              cursorColor = GoldPrimary
            )
          )

          // Feedback Status
          val displayedFeedback = if (isError) statusMessage else (lastBroadcastStatus ?: statusMessage)
          displayedFeedback?.let { msg ->
            Text(
              msg,
              color = if (isError) RedDiscount else Color(0xFF4CAF50),
              fontSize = 12.sp,
              fontWeight = FontWeight.Medium
            )
          }

          // Send Button
          Button(
            onClick = {
              if (title.isBlank() || message.isBlank()) {
                statusMessage = "Please enter both a title and message."
                isError = true
                return@Button
              }
              isSending = true
              statusMessage = null
              viewModel.broadcastAdminAnnouncement(
                title = title.trim(),
                message = message.trim(),
                actionLink = customLink.trim(),
                type = selectedType,
                onSuccess = {
                  isSending = false
                  statusMessage = "✓ Broadcast dispatched to all customer devices!"
                  isError = false
                  title = ""
                  message = ""
                  customLink = ""
                  viewModel.refreshRegisteredDeviceCount()
                },
                onError = { err ->
                  isSending = false
                  statusMessage = "Error: $err"
                  isError = true
                }
              )
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
            enabled = !isSending && title.isNotBlank() && message.isNotBlank(),
            shape = RoundedCornerShape(8.dp)
          ) {
            if (isSending) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BlackMain, strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(8.dp))
              Text("Broadcasting...", fontWeight = FontWeight.Bold)
            } else {
              Icon(imageVector = Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Send Push Notification to All Customers", fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // Automated Triggers Info
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackSurface),
        border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.2f))
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Icon(imageVector = Icons.Default.NotificationsActive, contentDescription = null, tint = GoldPrimary)
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "Automated Push Triggers Active",
              color = Color.White,
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
            Text(
              "• New Product: Automatically dispatched upon adding a new product.\n• Product Update: Automatically dispatched upon updating prices or inventory.\n• Order Sync: Instant alert sent when customers place orders via the app.",
              color = TextSecondaryDark,
              fontSize = 11.sp
            )
          }
        }
      }
    }

    // Notification History Section Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          "Notification History & Log (${notifications.size})",
          style = MaterialTheme.typography.titleMedium,
          color = GoldPrimary,
          fontWeight = FontWeight.Bold
        )
      }
    }

    if (notifications.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard)
        ) {
          Box(modifier = Modifier.padding(32.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("No notification history yet.", color = TextSecondaryDark, fontSize = 13.sp)
          }
        }
      }
    } else {
      items(notifications, key = { it.id }) { item ->
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(0.5.dp, GoldPrimary.copy(alpha = 0.2f))
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Box(
              modifier = Modifier
                .size(38.dp)
                .background(GoldPrimary.copy(alpha = 0.15f), CircleShape),
              contentAlignment = Alignment.Center
            ) {
              val icon = when (item.type) {
                "NEW_PRODUCT", "PRODUCT_UPDATE" -> Icons.Default.Inventory2
                "ORDER" -> Icons.Default.LocalShipping
                "PROMO" -> Icons.Default.ConfirmationNumber
                else -> Icons.Default.Campaign
              }
              Icon(imageVector = icon, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  item.title,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                  fontSize = 14.sp
                )
                // Delivery Status Pill
                Surface(
                  shape = RoundedCornerShape(4.dp),
                  color = when (item.deliveryStatus.uppercase()) {
                    "DELIVERED" -> Color(0xFF1B5E20)
                    "SENT" -> Color(0xFF0D47A1)
                    else -> BlackSurface
                  }
                ) {
                  Text(
                    item.deliveryStatus.ifBlank { "DELIVERED" },
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                  )
                }
              }

              Text(
                item.message,
                color = TextSecondaryDark,
                fontSize = 12.sp
              )

              if (item.actionLink.isNotBlank()) {
                Text(
                  "🔗 ${item.actionLink}",
                  color = GoldPrimary,
                  fontSize = 11.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis
                )
              }

              val timeStr = remember(item.timestamp) {
                try {
                  val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
                  sdf.format(Date(item.timestamp))
                } catch (e: Exception) {
                  ""
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(timeStr, color = TextSecondaryDark.copy(alpha = 0.7f), fontSize = 10.sp)
                IconButton(
                  onClick = { viewModel.adminDeleteNotification(item.id) },
                  modifier = Modifier.size(28.dp)
                ) {
                  Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete",
                    tint = RedDiscount,
                    modifier = Modifier.size(18.dp)
                  )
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
fun AdminBannersView(
  banners: List<HomeBanner>,
  onAddBanner: () -> Unit,
  onEditBanner: (HomeBanner) -> Unit,
  onToggleBannerActive: (HomeBanner, Boolean) -> Unit,
  onDeleteBanner: (Long) -> Unit
) {
  var searchQuery by remember { mutableStateOf("") }
  var statusFilter by remember { mutableStateOf("ALL") } // ALL, ACTIVE, PAUSED

  val filteredBanners = remember(banners, searchQuery, statusFilter) {
    val q = searchQuery.trim()
    banners.filter { banner ->
      val matchesStatus = when (statusFilter) {
        "ACTIVE" -> banner.isActive
        "PAUSED" -> !banner.isActive
        else -> true
      }
      val matchesQuery = q.isBlank() ||
        banner.title.contains(q, ignoreCase = true) ||
        banner.subtitle.contains(q, ignoreCase = true) ||
        banner.targetCategory.contains(q, ignoreCase = true)
      matchesStatus && matchesQuery
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Homepage Banners (${banners.size})", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
          Text("Synced live across Android Customer Apps via Firebase Firestore", color = TextSecondaryDark, fontSize = 11.sp)
        }
        Button(
          onClick = onAddBanner,
          modifier = Modifier.heightIn(min = 48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain),
          shape = RoundedCornerShape(8.dp)
        ) {
          Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Add Banner", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        label = { Text("Search banner title or category...") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GoldPrimary) },
        trailingIcon = {
          if (searchQuery.isNotBlank()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextSecondaryDark)
            }
          }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilterChip(
          selected = statusFilter == "ALL",
          onClick = { statusFilter = "ALL" },
          label = { Text("All (${banners.size})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GoldPrimary, selectedLabelColor = BlackMain)
        )
        FilterChip(
          selected = statusFilter == "ACTIVE",
          onClick = { statusFilter = "ACTIVE" },
          label = { Text("Active (${banners.count { it.isActive }})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = GreenStock, selectedLabelColor = Color.White)
        )
        FilterChip(
          selected = statusFilter == "PAUSED",
          onClick = { statusFilter = "PAUSED" },
          label = { Text("Paused (${banners.count { !it.isActive }})", fontSize = 11.sp) },
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = RedDiscount, selectedLabelColor = Color.White)
        )
      }
    }

    if (filteredBanners.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(containerColor = BlackCard),
          border = BorderStroke(1.dp, BlackCardBorder)
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Default.ViewCarousel, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(36.dp))
            Text(
              text = if (banners.isEmpty()) "No Promotional Banners Yet" else "No Matching Banners",
              color = Color.White,
              fontWeight = FontWeight.Bold
            )
            Text(
              text = if (banners.isEmpty()) {
                "Create a hero banner here to publish it exclusively across every Android customer's Home screen via Firebase Firestore."
              } else {
                "Try clearing your search or status filter."
              },
              color = TextSecondaryDark,
              fontSize = 12.sp,
              textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
          }
        }
      }
    }

    items(filteredBanners, key = { it.id }) { banner ->
      Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = BlackCard),
        border = BorderStroke(1.dp, BlackCardBorder)
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            Box(
              modifier = Modifier
                .size(width = 88.dp, height = 56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(BlackSurfaceVariant)
                .border(1.dp, BlackCardBorder, RoundedCornerShape(8.dp))
            ) {
              ProductImageView(
                imageSource = banner.imageResName,
                contentDescription = banner.title,
                modifier = Modifier.fillMaxSize()
              )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(banner.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
              if (banner.subtitle.isNotBlank()) {
                Text(banner.subtitle, color = TextSecondaryDark, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Text("Category: ${banner.targetCategory} • Order: ${banner.sortOrder}", color = GoldPrimary, fontSize = 10.sp)
            }
            Switch(
              checked = banner.isActive,
              onCheckedChange = { onToggleBannerActive(banner, it) },
              colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = { onEditBanner(banner) },
              modifier = Modifier.heightIn(min = 48.dp)
            ) {
              Icon(Icons.Default.Edit, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Edit", color = GoldPrimary, fontSize = 12.sp)
            }
            TextButton(
              onClick = { onDeleteBanner(banner.id) },
              modifier = Modifier.heightIn(min = 48.dp)
            ) {
              Icon(Icons.Default.Delete, contentDescription = null, tint = RedDiscount, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Delete", color = RedDiscount, fontSize = 12.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
fun BannerFormDialog(
  initialBanner: HomeBanner?,
  categories: List<Category>,
  viewModel: ShopViewModel,
  onDismiss: () -> Unit,
  onSave: (HomeBanner) -> Unit
) {
  val context = LocalContext.current
  var title by remember { mutableStateOf(initialBanner?.title ?: "") }
  var subtitle by remember { mutableStateOf(initialBanner?.subtitle ?: "") }
  var buttonText by remember { mutableStateOf(initialBanner?.buttonText ?: "Shop Now") }
  var targetCategory by remember { mutableStateOf(initialBanner?.targetCategory ?: categories.firstOrNull()?.id ?: "men") }
  var imageUrl by remember { mutableStateOf(initialBanner?.imageResName ?: "") }
  var sortOrder by remember { mutableStateOf((initialBanner?.sortOrder ?: 0).toString()) }
  var isActive by remember { mutableStateOf(initialBanner?.isActive ?: true) }
  var formError by remember { mutableStateOf<String?>(null) }

  val isUploading by viewModel.isUploadingImage.collectAsState()

  val bannerImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    uri?.let {
      viewModel.uploadImage(it, context, folder = "banners") { uploadedUrl ->
        imageUrl = uploadedUrl
      }
    }
  }

  AlertDialog(
    onDismissRequest = {
      viewModel.clearUploadStatus()
      onDismiss()
    },
    containerColor = BlackSurface,
    title = {
      Text(
        text = if (initialBanner != null) "Edit Promo Banner" else "Add Promo Banner",
        color = GoldPrimary,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        item {
          OutlinedTextField(
            value = title,
            onValueChange = { title = it; formError = null },
            label = { Text("Banner Headline *") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
        item {
          OutlinedTextField(
            value = subtitle,
            onValueChange = { subtitle = it },
            label = { Text("Subtitle / Offer Details") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = buttonText,
              onValueChange = { buttonText = it },
              label = { Text("Button Label") },
              singleLine = true,
              modifier = Modifier.weight(1.4f)
            )
            OutlinedTextField(
              value = sortOrder,
              onValueChange = { sortOrder = it },
              label = { Text("Order") },
              singleLine = true,
              modifier = Modifier.weight(0.6f)
            )
          }
        }
        item {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Target Category", color = TextSecondaryDark, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(categories) { cat ->
                FilterChip(
                  selected = targetCategory == cat.id,
                  onClick = { targetCategory = cat.id },
                  label = { Text(cat.name, fontSize = 11.sp) }
                )
              }
            }
          }
        }
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = imageUrl,
              onValueChange = { imageUrl = it },
              label = { Text("Banner Image URL") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
            Button(
              onClick = {
                bannerImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
              },
              colors = ButtonDefaults.buttonColors(containerColor = BlackSurfaceVariant, contentColor = GoldPrimary),
              border = BorderStroke(1.dp, GoldPrimary.copy(alpha = 0.5f)),
              modifier = Modifier.fillMaxWidth()
            ) {
              if (isUploading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = GoldPrimary, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Uploading Banner...")
              } else {
                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Upload Banner Image from Gallery")
              }
            }
          }
        }
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Banner Active on Home Screen", color = Color.White, fontSize = 13.sp)
            Switch(
              checked = isActive,
              onCheckedChange = { isActive = it },
              colors = SwitchDefaults.colors(checkedThumbColor = BlackMain, checkedTrackColor = GreenStock)
            )
          }
        }
        if (formError != null) {
          item {
            Text(formError!!, color = RedDiscount, fontSize = 12.sp, fontWeight = FontWeight.Bold)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (title.isBlank()) {
            formError = "Please enter a banner headline."
            return@Button
          }
          viewModel.clearUploadStatus()
          onSave(
            HomeBanner(
              id = initialBanner?.id ?: 0L,
              remoteId = initialBanner?.remoteId.orEmpty(),
              title = title.trim(),
              subtitle = subtitle.trim(),
              buttonText = buttonText.trim().ifBlank { "Shop Now" },
              targetCategory = targetCategory.ifBlank { "men" },
              imageResName = imageUrl.trim(),
              sortOrder = sortOrder.toIntOrNull() ?: 0,
              isActive = isActive
            )
          )
        },
        colors = ButtonDefaults.buttonColors(containerColor = GoldPrimary, contentColor = BlackMain)
      ) {
        Text(if (initialBanner != null) "Save Banner" else "Publish Banner", fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = {
        viewModel.clearUploadStatus()
        onDismiss()
      }) {
        Text("Cancel", color = TextSecondaryDark)
      }
    }
  )
}


