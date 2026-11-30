package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.FlashSaleEntity
import com.example.data.local.ProductEntity
import com.example.data.model.CartItem
import com.example.data.model.Category
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleCalculator
import com.example.data.model.FlashSaleItem
import com.example.data.model.FlashSaleStatus
import com.example.data.model.Product
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.ui.components.AdminFlashSalesView
import com.example.ui.screens.FlashSaleScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class FlashSaleManagementTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var db: ArshadDatabase
  private lateinit var repository: ArshadRepository

  private val adminUser = User(
    uid = "admin_1",
    username = "Store Admin",
    email = "admin@arshadcollection.store",
    role = "admin"
  )

  private val customerUser = User(
    uid = "cust_1",
    username = "Bilal",
    email = "bilal@example.com",
    role = "customer"
  )

  private fun sampleProduct(
    id: Long,
    name: String,
    price: Double,
    salePrice: Double? = null
  ): Product {
    return Product(
      id = id,
      supabaseId = id.toString(),
      name = name,
      slug = name.lowercase().replace(" ", "-"),
      description = "Description for $name",
      shortDescription = name,
      categoryId = "men",
      brand = "Arshad Collection",
      sku = "AC-$id",
      images = emptyList(),
      price = price,
      salePrice = salePrice,
      stock = 15,
      isActive = true
    )
  }

  @Before
  fun setup() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    db = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = ArshadRepository(db, null)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun calculator_computesBidirectionalDiscountAndSalePriceAccurately() {
    val salePrice = FlashSaleCalculator.computeSalePrice(originalPrice = 5000.0, discountPercent = 25)
    assertEquals(3750.0, salePrice, 0.01)

    val discountPct = FlashSaleCalculator.computeDiscountPercent(originalPrice = 5000.0, salePrice = 3750.0)
    assertEquals(25, discountPct)

    // Items JSON round-trip preserves values cleanly
    val items = listOf(
      FlashSaleItem(
        productId = 101L,
        productSupabaseId = "supa-101",
        productName = "Luxury Cotton Suit",
        originalPrice = 6000.0,
        discountPercent = 30,
        salePrice = 4200.0,
        isItemActive = true
      )
    )
    val json = FlashSaleCalculator.itemsToJson(items)
    val decoded = FlashSaleCalculator.jsonToItems(json)
    assertEquals(1, decoded.size)
    assertEquals(101L, decoded[0].productId)
    assertEquals(30, decoded[0].discountPercent)
    assertEquals(4200.0, decoded[0].salePrice, 0.01)
  }

  @Test
  fun flashSaleStatus_transitionsAutomaticallyAcrossUpcomingActiveExpiredAndPaused() {
    val start = 1_700_000_000_000L
    val end = start + 3_600_000L // +1h

    val sale = FlashSale(
      id = 1L,
      title = "Eid Special",
      startTimeMs = start,
      endTimeMs = end,
      isManuallyActive = true
    )

    assertEquals(FlashSaleStatus.UPCOMING, sale.statusAt(start - 1_000L))
    assertEquals(FlashSaleStatus.ACTIVE, sale.statusAt(start))
    assertEquals(FlashSaleStatus.ACTIVE, sale.statusAt(start + 1_800_000L))
    assertEquals(FlashSaleStatus.EXPIRED, sale.statusAt(end))
    assertEquals(FlashSaleStatus.EXPIRED, sale.statusAt(end + 50_000L))

    val paused = sale.copy(isManuallyActive = false)
    assertEquals(FlashSaleStatus.PAUSED, paused.statusAt(start + 1_800_000L))
    assertFalse(paused.isLiveAt(start + 1_800_000L))
  }

  @Test
  fun calculator_resolvesHomepageStateAndLowestPriceForOverlappingSales() {
    val now = 1_700_000_000_000L
    val p1 = sampleProduct(id = 1L, name = "Kurta A", price = 4000.0)
    val p2 = sampleProduct(id = 2L, name = "Shawl B", price = 3000.0)

    val expiredSale = FlashSale(
      id = 1L,
      title = "Old Sale",
      startTimeMs = now - 10_000_000L,
      endTimeMs = now - 1_000L,
      isManuallyActive = true,
      items = listOf(FlashSaleItem(productId = 1L, originalPrice = 4000.0, discountPercent = 50, salePrice = 2000.0))
    )
    val activeSaleA = FlashSale(
      id = 2L,
      title = "Weekend Flash Sale",
      startTimeMs = now - 60_000L,
      endTimeMs = now + 3_600_000L,
      isManuallyActive = true,
      items = listOf(FlashSaleItem(productId = 1L, originalPrice = 4000.0, discountPercent = 20, salePrice = 3200.0))
    )
    val activeSaleB = FlashSale(
      id = 3L,
      title = "Mega Flash",
      startTimeMs = now - 30_000L,
      endTimeMs = now + 7_200_000L,
      isManuallyActive = true,
      items = listOf(
        FlashSaleItem(productId = 1L, originalPrice = 4000.0, discountPercent = 35, salePrice = 2600.0),
        FlashSaleItem(productId = 2L, originalPrice = 3000.0, discountPercent = 10, salePrice = 2700.0)
      )
    )

    val state = FlashSaleCalculator.resolveHomepageFlashSaleState(
      products = listOf(p1, p2),
      sales = listOf(expiredSale, activeSaleA, activeSaleB),
      nowMs = now
    )

    assertEquals("Weekend Flash Sale", state.title)
    assertEquals(3600L, state.remainingSeconds)
    assertEquals(2, state.products.size)
    // Product 1 receives the better live discount (2600 instead of expired 2000 or 3200)
    assertEquals(2600.0, state.products.first { it.id == 1L }.salePrice!!, 0.01)
    assertEquals(2700.0, state.products.first { it.id == 2L }.salePrice!!, 0.01)

    // When active sales expire at now + 8_000_000L, homepage Flash Sale automatically empties
    val afterExpiry = FlashSaleCalculator.resolveHomepageFlashSaleState(
      products = listOf(p1, p2),
      sales = listOf(expiredSale, activeSaleA, activeSaleB),
      nowMs = now + 8_000_000L
    )
    assertTrue(afterExpiry.products.isEmpty())
    assertEquals(0L, afterExpiry.remainingSeconds)
  }

  @Test
  fun repository_enforcesAdminRole_persistsCrud_andAppliesLiveFlashSalePriceInOrders() = runBlocking {
    val prod = ProductEntity(
      id = 10L,
      supabaseId = "10",
      name = "Designer Sherwani",
      slug = "designer-sherwani",
      description = "Silk",
      shortDescription = "Silk",
      categoryId = "men",
      sku = "AC-SH-10",
      price = 10000.0,
      salePrice = null,
      stock = 8,
      isActive = true
    )
    db.productDao().insertProduct(prod)

    val now = System.currentTimeMillis()
    val candidate = FlashSale(
      title = "VIP Flash Deal",
      startTimeMs = now - 60_000L,
      endTimeMs = now + 3_600_000L,
      isManuallyActive = true,
      items = listOf(
        FlashSaleItem(
          productId = 10L,
          productSupabaseId = "10",
          productName = "Designer Sherwani",
          originalPrice = 10000.0,
          discountPercent = 30,
          salePrice = 7000.0
        )
      )
    )

    // Non-admin must be rejected
    val unauth = repository.saveFlashSale(candidate, customerUser)
    assertTrue(unauth.isFailure)
    assertTrue(unauth.exceptionOrNull() is SecurityException)

    // Admin can save
    val savedRes = repository.saveFlashSale(candidate, adminUser)
    assertTrue(savedRes.isSuccess)
    val savedSale = savedRes.getOrThrow()
    assertTrue(savedSale.id > 0L)

    // Active product stream immediately reflects Flash Sale price
    val liveProducts = repository.allActiveProducts.first()
    val liveSherwani = liveProducts.first { it.id == 10L }
    assertEquals(7000.0, liveSherwani.currentPrice, 0.01)

    // Order placed while Flash Sale is live uses 7000 PKR
    val orderResult = repository.placeOrder(
      customerName = "Tariq",
      phone = "03001234567",
      email = "tariq@example.com",
      address = "Clifton Block 5",
      city = "Karachi",
      area = "Clifton",
      postalCode = "75600",
      deliveryInstructions = "",
      itemsToPurchase = listOf(CartItem(product = liveSherwani, quantity = 1)),
      paymentMethod = "Cash on Delivery",
      userId = "cust_1"
    )
    assertTrue(orderResult.isSuccess)
    assertEquals(7000.0, orderResult.getOrThrow().subtotal, 0.01)

    // Manually deactivating reverts product price to 10000 PKR
    repository.toggleFlashSaleActive(savedSale, false, adminUser)
    val revertedProducts = repository.allActiveProducts.first()
    assertNull(revertedProducts.first { it.id == 10L }.salePrice)

    // Deleting removes Flash Sale cleanly
    repository.deleteFlashSale(savedSale, adminUser)
    assertEquals(0, repository.allFlashSales.first().size)
  }

  @Test
  fun adminFlashSalesView_filtersCampaigns_togglesActive_andCreatesNewFlashSaleViaDialog() {
    val now = System.currentTimeMillis()
    val activeSale = FlashSale(
      id = 1L,
      title = "Live Midnight Drop",
      startTimeMs = now - 60_000L,
      endTimeMs = now + 3_600_000L,
      isManuallyActive = true,
      items = listOf(FlashSaleItem(productId = 1L, productName = "Product One", originalPrice = 2000.0, discountPercent = 25, salePrice = 1500.0))
    )
    val upcomingSale = FlashSale(
      id = 2L,
      title = "Friday Mega Drop",
      startTimeMs = now + 7_200_000L,
      endTimeMs = now + 14_400_000L,
      isManuallyActive = true,
      items = listOf(FlashSaleItem(productId = 2L, productName = "Product Two", originalPrice = 4000.0, discountPercent = 15, salePrice = 3400.0))
    )
    val expiredSale = FlashSale(
      id = 3L,
      title = "Past Clearance",
      startTimeMs = now - 10_000_000L,
      endTimeMs = now - 5_000_000L,
      isManuallyActive = true,
      items = listOf(FlashSaleItem(productId = 1L, productName = "Product One", originalPrice = 2000.0, discountPercent = 10, salePrice = 1800.0))
    )

    val catalog = listOf(
      sampleProduct(id = 1L, name = "Luxury Mens Shalwar Kameez", price = 5000.0),
      sampleProduct(id = 2L, name = "Embroidered Lawn Suit", price = 4000.0)
    )
    val categories = listOf(Category(id = "men", name = "Men's Wear", slug = "men", imageResName = ""))

    var toggledPair: Pair<Long, Boolean>? = null
    var savedNewSale: FlashSale? = null

    composeTestRule.setContent {
      ArshadCollectionTheme {
        AdminFlashSalesView(
          flashSales = listOf(activeSale, upcomingSale, expiredSale),
          allProducts = catalog,
          allCategories = categories,
          nowMs = now,
          onSaveFlashSale = { sale, onOk, _ ->
            savedNewSale = sale
            onOk()
          },
          onToggleActive = { sale, active -> toggledPair = sale.id to active },
          onDeleteFlashSale = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Live Midnight Drop").assertIsDisplayed()
    composeTestRule.onNodeWithText("Friday Mega Drop").assertIsDisplayed()

    // Expired Flash Sale card must never expose an Active toggle switch
    composeTestRule.onNodeWithTag("admin_flash_sale_toggle_3").assertDoesNotExist()
    composeTestRule.onNodeWithTag("admin_flash_sale_expired_badge_3").assertExists()

    // Filter to Upcoming only
    composeTestRule.onNodeWithTag("admin_flash_sale_filter_upcoming").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Friday Mega Drop").assertIsDisplayed()

    // Back to All and toggle active switch on active card
    composeTestRule.onNodeWithTag("admin_flash_sale_filter_all").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("admin_flash_sale_toggle_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("admin_flash_sale_toggle_1").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1L to false, toggledPair)

    // Create new Flash Sale via dialog + pick catalog product + set 40% discount
    composeTestRule.onNodeWithTag("admin_flash_sales_create_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("flash_sale_title_input").performTextReplacement("Winter Flash Deal")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("flash_sale_pick_products_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("catalog_picker_row_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("catalog_picker_confirm_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("flash_sale_discount_input_1").performTextReplacement("40")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("flash_sale_save_button").performClick()
    composeTestRule.waitForIdle()

    assertTrue("New Flash Sale should be saved", savedNewSale != null)
    assertEquals("Winter Flash Deal", savedNewSale!!.title)
    assertEquals(1, savedNewSale!!.items.size)
    assertEquals(40, savedNewSale!!.items[0].discountPercent)
    assertEquals(3000.0, savedNewSale!!.items[0].salePrice, 0.01)
  }

  @Test
  fun flashSaleScreen_rendersViewAllProductsAndEmptyState() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ShopViewModel(app)

    composeTestRule.setContent {
      ArshadCollectionTheme {
        FlashSaleScreen(
          viewModel = viewModel,
          onBackClick = {},
          onProductClick = {},
          onCartClick = {},
          onWishlistClick = {},
          onSearchClick = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    // Initially empty or seeded from DB; either the grid or empty notice is safely displayed without crash
    val hasGrid = try {
      composeTestRule.onNodeWithTag("flash_sale_view_all_grid").assertExists()
      true
    } catch (_: AssertionError) {
      false
    }
    if (!hasGrid) {
      composeTestRule.onNodeWithText("No Active Flash Sale Right Now").assertIsDisplayed()
    }
  }

  @Test
  fun adminSupabaseView_displaysSelfHealingEngineWithoutManualSqlButtons() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = ShopViewModel(app)

    composeTestRule.setContent {
      ArshadCollectionTheme {
        com.example.ui.screens.AdminSupabaseView(viewModel = viewModel)
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auto_heal_sync_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("verify_supabase_schema_button").assertIsDisplayed()
    composeTestRule.onNodeWithText("Self-Healing & Auto-Migration").assertIsDisplayed()
    composeTestRule.onNodeWithText("Copy SQL Migration").assertDoesNotExist()
    composeTestRule.onNodeWithText("Copy SQL").assertDoesNotExist()
    composeTestRule.onNodeWithText("View SQL").assertDoesNotExist()
    composeTestRule.onNodeWithTag("view_sql_migration_button").assertDoesNotExist()
  }
}
