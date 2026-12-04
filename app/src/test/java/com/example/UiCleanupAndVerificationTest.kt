package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.local.ProductEntity
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.Product
import com.example.data.model.User
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.ui.components.ProductCard
import com.example.ui.components.ProductComparisonDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.CartScreen
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.OrderConfirmationScreen
import com.example.ui.screens.ProductDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class UiCleanupAndVerificationTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var db: ArshadDatabase

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    clearAllPrefs()
    db = ArshadDatabase.getDatabase(app)
    runBlocking {
      db.cartDao().clearCart()
    }
  }

  @After
  fun tearDown() {
    runBlocking {
      db.cartDao().clearCart()
    }
    clearAllPrefs()
  }

  private fun clearAllPrefs() {
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences(AuthSessionManager.CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_session_crypto_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    SupabaseConfig(app).clearCredentials()
  }

  private suspend fun waitUntil(timeoutMs: Long = 6000L, predicate: suspend () -> Boolean) {
    val start = System.currentTimeMillis()
    while (true) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      composeRule.waitForIdle()
      if (predicate()) return
      if (System.currentTimeMillis() - start > timeoutMs) {
        throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
      }
      delay(30L)
    }
  }

  private fun sampleProductEntity(
    id: Long = 9001L,
    name: String = "Signature Emerald Kurta",
    price: Double = 3500.0,
    stock: Int = 5,
    rating: Float = 0f,
    reviewCount: Int = 0
  ) = ProductEntity(
    id = id,
    supabaseId = "prod-test-$id",
    name = name,
    slug = "signature-emerald-kurta-$id",
    description = "Premium stitched cotton kurta with intricate collar detailing.",
    shortDescription = "Stitched cotton kurta",
    categoryId = "men",
    sku = "AC-TEST-$id",
    sizesJson = "[\"S\",\"M\",\"L\"]",
    colorsJson = "[\"Black\",\"Emerald\"]",
    price = price,
    salePrice = null,
    stock = stock,
    rating = rating,
    reviewCount = reviewCount,
    isFeatured = true,
    isActive = true
  )

  @Test
  fun `no fake 5_0 or 4_8 rating when zero reviews and accurate average shown when genuine reviews exist`() {
    runBlocking {
      // 1. Model defaults & Supabase JSON parsing must not emit fake rating when review_count == 0
      val defaultModel = Product(
        name = "Zero Review Item",
        slug = "zero-review-item",
        description = "Desc",
        shortDescription = "Short",
        categoryId = "men",
        sku = "SKU-0",
        price = 2000.0
      )
      assertEquals(0f, defaultModel.rating, 0.001f)
      assertEquals(0, defaultModel.reviewCount)

      val defaultEntity = ProductEntity(
        name = "Zero Review Item",
        slug = "zero-review-item",
        description = "Desc",
        shortDescription = "Short",
        categoryId = "men",
        sku = "SKU-0",
        price = 2000.0,
        stock = 4
      )
      assertEquals(0f, defaultEntity.rating, 0.001f)
      assertEquals(0, defaultEntity.reviewCount)

      val client = SupabaseClient(SupabaseConfig(app))
      val jsonWithFakeRatingZeroReviews = JSONObject()
        .put("id", "sb-zero-rev")
        .put("name", "Zero Review Item")
        .put("price", 2000.0)
        .put("stock", 4)
        .put("rating", 5.0)
        .put("review_count", 0)
      val parsedZero = client.parseProductFromJson(jsonWithFakeRatingZeroReviews)!!
      assertEquals(0, parsedZero.reviewCount)
      assertEquals(0f, parsedZero.rating, 0.001f)

      // 2. ProductCard + ProductComparisonDialog with 0 reviews must not show fake 5.0 / 4.8
      composeRule.setContent {
        ArshadCollectionTheme {
          androidx.compose.foundation.layout.Column {
            ProductCard(
              product = parsedZero.copy(id = 77L),
              isWishlisted = false,
              onProductClick = {},
              onWishlistToggle = {},
              onAddToCart = {}
            )
            ProductComparisonDialog(
              products = listOf(parsedZero.copy(id = 77L)),
              onDismiss = {},
              onAddToCart = {},
              onRemoveProduct = {},
              onClearAll = {}
            )
          }
        }
      }
      composeRule.waitForIdle()
      composeRule.onAllNodesWithText("5.0", substring = true).assertCountEquals(0)
      composeRule.onAllNodesWithText("4.8", substring = true).assertCountEquals(0)
      composeRule.onNodeWithTag("product_card_rating_77").assertDoesNotExist()
      composeRule.onNodeWithText("No reviews yet").assertIsDisplayed()

      // 3. Submit genuine reviews on a zero-review DB product -> accurate average (4 + 5) / 2 = 4.5
      val testId = 9102L
      db.productDao().insertProduct(sampleProductEntity(id = testId, rating = 0f, reviewCount = 0))
      db.reviewDao().getReviewsForProductSync(testId).forEach { db.reviewDao().deleteReview(it.id) }

      val vm = ShopViewModel(app)
      val insertedProduct = sampleProductEntity(id = testId).let { e ->
        Product(
          id = e.id,
          supabaseId = e.supabaseId,
          name = e.name,
          slug = e.slug,
          description = e.description,
          shortDescription = e.shortDescription,
          categoryId = e.categoryId,
          sku = e.sku,
          sizes = listOf("S", "M", "L"),
          colors = listOf("Black", "Emerald"),
          price = e.price,
          stock = e.stock,
          rating = 0f,
          reviewCount = 0
        )
      }
      vm.selectProduct(insertedProduct)
      composeRule.waitForIdle()

      vm.submitReview(testId, "Bilal", 4f, "Very neat stitching")
      vm.submitReview(testId, "Hina", 5f, "Lovely fabric quality")

      waitUntil {
        vm.productReviews.value.size == 2 &&
          (db.productDao().getProductById(testId)?.reviewCount ?: 0) == 2
      }
      val updatedEntity = db.productDao().getProductById(testId)!!
      assertEquals(2, updatedEntity.reviewCount)
      assertEquals(4.5f, updatedEntity.rating, 0.01f)
    }
  }

  @Test
  fun `orderConfirmationScreen removes Order Details and Continue Shopping buttons while keeping receipt and WhatsApp`() {
    val vm = ShopViewModel(app)
    vm.lastPlacedOrder.value = CustomerOrder(
      orderNumber = "AC-261202-CLEAN01",
      customerName = "Zara Ahmed",
      phone = "03001234567",
      email = "zara@example.com",
      shippingAddress = "House 10, Gulberg III",
      city = "Lahore",
      area = "Gulberg",
      items = listOf(
        OrderItem(
          productId = 1L,
          productName = "Royal Silk Kurta",
          sku = "AC-RSK-1",
          size = "M",
          quantity = 2,
          unitPrice = 3000.0
        )
      ),
      subtotal = 6000.0,
      deliveryFee = 0.0,
      total = 6000.0,
      paymentMethod = "Cash on Delivery (COD)",
      orderStatus = OrderStatus.PENDING
    )

    composeRule.setContent {
      ArshadCollectionTheme {
        OrderConfirmationScreen(
          viewModel = vm,
          onContinueShopping = {},
          onViewOrders = {}
        )
      }
    }
    composeRule.waitForIdle()

    // Receipt content exists
    composeRule.onNodeWithText("Shukriya! Order Confirmed").assertIsDisplayed()
    composeRule.onNodeWithText("AC-261202-CLEAN01", substring = false).assertIsDisplayed()
    composeRule.onNodeWithText("Zara Ahmed").assertIsDisplayed()

    // Scroll to WhatsApp CTA and verify it stays intact
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Get WhatsApp Order Updates"))
    composeRule.onNodeWithText("Get WhatsApp Order Updates").assertIsDisplayed()

    // Removed buttons must not exist anywhere on the confirmation screen
    composeRule.onAllNodesWithText("Order Details").assertCountEquals(0)
    composeRule.onAllNodesWithText("Continue Shopping").assertCountEquals(0)
  }

  @Test
  fun `accountScreen removes unwanted settings and policy items while remaining buttons work`() {
    val vm = ShopViewModel(app)
    vm.currentUser.value = User(
      id = 55L,
      uid = "cust-ui-55",
      email = "customer.ui@example.com",
      username = "Ayesha",
      role = "customer"
    )
    vm.isUserLoggedIn.value = true

    var ordersClicked = false
    var wishlistClicked = false

    composeRule.setContent {
      ArshadCollectionTheme {
        AccountScreen(
          viewModel = vm,
          onNavigateToOrders = { ordersClicked = true },
          onNavigateToWishlist = { wishlistClicked = true }
        )
      }
    }
    composeRule.waitForIdle()

    // Verify removed settings, coupons, AI assistant, and standalone WhatsApp/Email entries do NOT exist
    listOf(
      "Store Coupons & Vouchers",
      "Ask Arshad AI Assistant",
      "WhatsApp Support",
      "Official Email",
      "Saved Delivery Address",
      "Privacy & Data Preferences",
      "About Arshad Collection",
      "Return & Exchange Policy",
      "App Language",
      "High Contrast Text"
    ).forEach { removedLabel ->
      composeRule.onAllNodesWithText(removedLabel, substring = false).assertCountEquals(0)
    }

    // Verify quick stat cards work
    composeRule.onNodeWithText("My Orders").performClick()
    composeRule.onNodeWithText("Wishlist").performClick()
    assertTrue(ordersClicked)
    assertTrue(wishlistClicked)

    // Verify remaining Preferences & Tools work
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Theme Mode"))
    composeRule.onNodeWithTag("account_menu_theme_mode").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Select Theme").assertIsDisplayed()
    composeRule.onNodeWithText("Cancel").performClick()
    composeRule.waitForIdle()

    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("My Product Alerts"))
    composeRule.onNodeWithTag("account_menu_alerts").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("My Product Alerts (0)").assertIsDisplayed()
    composeRule.onNodeWithText("Close").performClick()
    composeRule.waitForIdle()

    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Product Comparison"))
    composeRule.onNodeWithTag("account_menu_compare").performClick()
    assertTrue(vm.isCompareModalOpen.value)

    // Verify combined Customer Support section shows WhatsApp & Email on click
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Customer Support"))
    composeRule.onNodeWithTag("account_menu_customer_support").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("WhatsApp").assertIsDisplayed()
    composeRule.onNodeWithText("https://wa.me/923413399629").assertIsDisplayed()
    composeRule.onNodeWithText("Email").assertIsDisplayed()
    composeRule.onNodeWithText("info@arshadcollection.store").assertIsDisplayed()

    composeRule.onNodeWithTag("customer_support_whatsapp_option").performClick()
    val whatsappIntent = Shadows.shadowOf(app).nextStartedActivity
    assertEquals(Intent.ACTION_VIEW, whatsappIntent?.action)
    assertEquals("https://wa.me/923413399629", whatsappIntent?.dataString)

    composeRule.onNodeWithTag("customer_support_email_option").performClick()
    val emailIntent = Shadows.shadowOf(app).nextStartedActivity
    assertEquals(Intent.ACTION_SENDTO, emailIntent?.action)
    assertEquals("mailto:info@arshadcollection.store", emailIntent?.dataString)

    composeRule.onNodeWithText("Close").performClick()
    composeRule.waitForIdle()

    // Extra FAQ option must be removed from Help & Customer Care
    composeRule.onAllNodesWithText("Frequently Asked Questions (FAQ)", substring = false).assertCountEquals(0)
    composeRule.onAllNodesWithTag("account_menu_faq").assertCountEquals(0)

    // Verify Website Information & Policies accordion starts collapsed (links hidden)
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Website Information & Policies"))
    composeRule.onNodeWithText("Website Information & Policies").assertIsDisplayed()

    val expectedWebsiteLinks = listOf(
      Triple("website_link_about", "About Us", "https://www.arshadcollection.store/about"),
      Triple("website_link_terms", "Terms & Conditions", "https://www.arshadcollection.store/terms"),
      Triple("website_link_faqs", "FAQs", "https://www.arshadcollection.store/faqs"),
      Triple("website_link_privacy", "Privacy Policy", "https://www.arshadcollection.store/privacy"),
      Triple("website_link_shipping", "Shipping & Delivery Policy", "https://www.arshadcollection.store/shipping"),
      Triple("website_link_returns", "Return & Refund Policy", "https://www.arshadcollection.store/returns")
    )

    expectedWebsiteLinks.forEach { (tag, _, _) ->
      composeRule.onAllNodesWithTag(tag).assertCountEquals(0)
    }

    // Expand accordion -> all 6 links appear and launch their exact URLs
    composeRule.onNodeWithTag("website_policies_accordion_header").performClick()
    composeRule.waitForIdle()

    expectedWebsiteLinks.forEach { (tag, label, expectedUrl) ->
      composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(label, substring = false))
      composeRule.onNodeWithTag(tag).assertIsDisplayed().performClick()
      val launched = Shadows.shadowOf(app).nextStartedActivity
      assertEquals(Intent.ACTION_VIEW, launched?.action)
      assertEquals(expectedUrl, launched?.dataString)
    }

    // Close accordion -> all 6 links hide cleanly
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Website Information & Policies"))
    composeRule.onNodeWithTag("website_policies_accordion_header").performClick()
    composeRule.waitForIdle()

    expectedWebsiteLinks.forEach { (tag, _, _) ->
      composeRule.onAllNodesWithTag(tag).assertCountEquals(0)
    }

    // Verify remaining Account Settings rows exist
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Change Account Password"))
    composeRule.onNodeWithTag("account_menu_change_password").assertIsDisplayed()
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Delete My Account"))
    composeRule.onNodeWithTag("account_menu_delete_account").assertIsDisplayed()
    composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Sign Out", substring = false))
    composeRule.onNodeWithTag("account_menu_sign_out").assertIsDisplayed()
  }

  @Test
  fun `productDetailScreen removes Delivery Availability Checker and fake rating while keeping core controls`() {
    val prodId = 9201L
    runBlocking {
      db.productDao().insertProduct(sampleProductEntity(id = prodId, rating = 0f, reviewCount = 0))
      db.reviewDao().getReviewsForProductSync(prodId).forEach { db.reviewDao().deleteReview(it.id) }
    }

    val vm = ShopViewModel(app)
    val prod = Product(
      id = prodId,
      supabaseId = "prod-test-$prodId",
      name = "Signature Emerald Kurta",
      slug = "signature-emerald-kurta-$prodId",
      description = "Premium stitched cotton kurta with intricate collar detailing.",
      shortDescription = "Stitched cotton kurta",
      categoryId = "men",
      sku = "AC-TEST-$prodId",
      sizes = listOf("S", "M", "L"),
      colors = listOf("Black", "Emerald"),
      price = 3500.0,
      stock = 5,
      rating = 0f,
      reviewCount = 0
    )
    vm.selectProduct(prod)

    composeRule.setContent {
      ArshadCollectionTheme {
        ProductDetailScreen(
          viewModel = vm,
          onBackClick = {},
          onCartClick = {},
          onBuyNowClick = {}
        )
      }
    }
    composeRule.waitForIdle()

    // Fake rating must not appear for 0 reviews
    composeRule.onNodeWithTag("product_detail_rating_row").assertDoesNotExist()
    composeRule.onAllNodesWithText("5.0", substring = true).assertCountEquals(0)
    composeRule.onAllNodesWithText("4.8", substring = true).assertCountEquals(0)

    // Delivery Availability Checker and all its child labels must NOT exist anywhere
    listOf(
      "Delivery Availability Checker",
      "Select City",
      "Estimated Delivery",
      "2-4 Days",
      "COD Fee",
      "TCS",
      "Leopards",
      "free delivery"
    ).forEach { removedText ->
      composeRule.onAllNodesWithText(removedText, substring = true, ignoreCase = true).assertCountEquals(0)
    }

    // Core Product Detail actions stay intact and functional
    composeRule.onAllNodesWithContentDescription("Wishlist").onFirst().assertIsDisplayed()
    composeRule.onNodeWithContentDescription("WhatsApp Inquiry").assertIsDisplayed()
    composeRule.onNodeWithText("Add to Cart").assertIsDisplayed()
    composeRule.onNodeWithText("Buy Now").assertIsDisplayed()

    // Select variant and add to cart works
    composeRule.onNodeWithText("M").performClick()
    composeRule.onNodeWithText("Add to Cart").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Item added to cart!").assertIsDisplayed()

    // Open & dismiss Size Guide dialog
    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Size Guide"))
    composeRule.onNodeWithTag("product_size_guide_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Arshad Collection Size Guide").assertIsDisplayed()
    composeRule.onNodeWithText("Got it").performClick()
    composeRule.waitForIdle()

    // Check Overview & Review button
    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Product Overview"))
    composeRule.onNodeWithText("Product Overview").assertIsDisplayed()
    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Write Review"))
    composeRule.onNodeWithText("Write Review").assertIsDisplayed().assertIsEnabled()

    // Submit a genuine review and confirm ProductDetailScreen header shows the real rating
    vm.submitReview(prodId, "Tariq", 4f, "Clean stitching and comfortable cotton")
    runBlocking {
      waitUntil { vm.productReviews.value.size == 1 }
    }
    composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("SKU: AC-TEST-$prodId"))
    composeRule.onNodeWithTag("product_detail_rating_row").assertIsDisplayed()
    composeRule.onNodeWithText("4.0").assertIsDisplayed()
    composeRule.onNodeWithText("(1 customer review)").assertIsDisplayed()
  }

  @Test
  fun `cartScreen quantity plus and minus controls update Room and display accurately`() {
    runBlocking {
      val prodId = 9301L
      val entity = sampleProductEntity(
        id = prodId,
        name = "Classic Silk Shawl",
        price = 2500.0,
        stock = 3
      )
      db.productDao().insertProduct(entity)

      val vm = ShopViewModel(app)
      val product = Product(
        id = prodId,
        supabaseId = entity.supabaseId,
        name = entity.name,
        slug = entity.slug,
        description = entity.description,
        shortDescription = entity.shortDescription,
        categoryId = entity.categoryId,
        sku = entity.sku,
        sizes = listOf("S", "M", "L"),
        colors = listOf("Black", "Emerald"),
        price = entity.price,
        stock = entity.stock
      )
      vm.addToCart(product, size = "M", color = "Black", quantity = 1)
      waitUntil { vm.cartItems.value.isNotEmpty() }
      val cartItemId = vm.cartItems.value.first().id

      var checkoutClicked = false
      var exploreClicked = false

      composeRule.setContent {
        ArshadCollectionTheme {
          CartScreen(
            viewModel = vm,
            onProceedToCheckout = { checkoutClicked = true },
            onExploreProducts = { exploreClicked = true }
          )
        }
      }
      composeRule.waitForIdle()

      // Initial quantity = 1
      composeRule.onNodeWithTag("cart_item_qty_$cartItemId").assertTextEquals("1")

      // Increment to 2
      composeRule.onNodeWithTag("cart_increase_qty_$cartItemId").assertIsEnabled().performClick()
      waitUntil { vm.cartItems.value.firstOrNull()?.quantity == 2 }
      composeRule.onNodeWithTag("cart_item_qty_$cartItemId").assertTextEquals("2")
      assertEquals(5000.0, vm.cartSummary.value.subtotal, 0.01)

      // Increment to 3 (stock cap = 3)
      composeRule.onNodeWithTag("cart_increase_qty_$cartItemId").assertIsEnabled().performClick()
      waitUntil { vm.cartItems.value.firstOrNull()?.quantity == 3 }
      composeRule.onNodeWithTag("cart_item_qty_$cartItemId").assertTextEquals("3")
      composeRule.onNodeWithTag("cart_increase_qty_$cartItemId").assertIsNotEnabled()
      assertEquals(7500.0, vm.cartSummary.value.subtotal, 0.01)

      // Decrement back to 2, then 1
      composeRule.onNodeWithTag("cart_decrease_qty_$cartItemId").performClick()
      waitUntil { vm.cartItems.value.firstOrNull()?.quantity == 2 }
      composeRule.onNodeWithTag("cart_item_qty_$cartItemId").assertTextEquals("2")

      composeRule.onNodeWithTag("cart_decrease_qty_$cartItemId").performClick()
      waitUntil { vm.cartItems.value.firstOrNull()?.quantity == 1 }
      composeRule.onNodeWithTag("cart_item_qty_$cartItemId").assertTextEquals("1")

      // Checkout button works before clearing cart
      composeRule.onNodeWithText("Checkout").performClick()
      assertTrue(checkoutClicked)

      // Decrement at 1 removes the item and renders the empty cart state
      composeRule.onNodeWithTag("cart_decrease_qty_$cartItemId").performClick()
      waitUntil { vm.cartItems.value.isEmpty() }
      composeRule.onNodeWithText("Your Shopping Cart is Empty").assertIsDisplayed()
      composeRule.onNodeWithText("Start Shopping").performClick()
      assertTrue(exploreClicked)
    }
  }

  @Test
  fun `searchScreen removes pre-populated fake entries and saves and clears real customer searches`() {
    runBlocking {
      db.productDao().insertProduct(sampleProductEntity(id = 9401L, name = "SilkFestive Suit", price = 4200.0))
    }

    val vm = ShopViewModel(app)
    assertTrue("Recent searches must start empty with no demo terms", vm.recentSearches.value.isEmpty())

    composeRule.setContent {
      ArshadCollectionTheme {
        SearchScreen(
          viewModel = vm,
          onProductClick = {}
        )
      }
    }
    composeRule.waitForIdle()

    // None of the 5 demo terms should be displayed
    listOf(
      "Shalwar Kameez",
      "Bedsheets",
      "Abaya",
      "Multani Pottery",
      "Peshawari Chappal"
    ).forEach { fakeTerm ->
      composeRule.onAllNodesWithText(fakeTerm, substring = false).assertCountEquals(0)
    }

    // Popular Searches & Explore Our Products remain visible
    composeRule.onNodeWithText("Popular Searches").assertIsDisplayed()
    composeRule.onNodeWithText("Explore Our Products").assertIsDisplayed()

    // Search a real keyword and submit via IME Search
    composeRule.onNodeWithTag("search_input_bar").performTextInput("SilkFestive")
    composeRule.onNodeWithTag("search_input_bar").performImeAction()
    composeRule.waitForIdle()

    // Search results still work normally
    composeRule.onNodeWithText("SilkFestive Suit").assertIsDisplayed()
    assertEquals(listOf("SilkFestive"), vm.recentSearches.value)

    // Clear query box -> Recent Searches now shows the real searched term + Clear button
    composeRule.onNodeWithTag("search_clear_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Recent Searches").assertIsDisplayed()
    composeRule.onNodeWithText("SilkFestive").assertIsDisplayed()
    composeRule.onNodeWithTag("recent_searches_clear_button").assertIsDisplayed()

    // Verify dynamic persistence across a new ViewModel instance
    val restoredVm = ShopViewModel(app)
    assertEquals(listOf("SilkFestive"), restoredVm.recentSearches.value)

    // Clicking Clear removes saved searches cleanly
    composeRule.onNodeWithTag("recent_searches_clear_button").performClick()
    composeRule.waitForIdle()
    assertTrue(vm.recentSearches.value.isEmpty())
    composeRule.onAllNodesWithText("Recent Searches").assertCountEquals(0)

    val clearedVm = ShopViewModel(app)
    assertTrue(clearedVm.recentSearches.value.isEmpty())
  }

  @Test
  fun `officialWebsiteWhiteBlackGoldThemeAndCategoriesGridAreApplied`() {
    val vm = ShopViewModel(app)
    assertEquals("LIGHT", vm.appThemeMode.value)

    var actualBg: Color? = null
    var actualSurface: Color? = null
    var actualOnBg: Color? = null
    var actualOnSurface: Color? = null
    var actualPrimary: Color? = null

    composeRule.setContent {
      ArshadCollectionTheme {
        actualBg = MaterialTheme.colorScheme.background
        actualSurface = MaterialTheme.colorScheme.surface
        actualOnBg = MaterialTheme.colorScheme.onBackground
        actualOnSurface = MaterialTheme.colorScheme.onSurface
        actualPrimary = MaterialTheme.colorScheme.primary

        CategoriesScreen(
          viewModel = vm,
          onProductClick = {}
        )
      }
    }
    composeRule.waitForIdle()

    assertEquals(Color(0xFFFFFFFF), actualBg)
    assertEquals(Color(0xFFFFFFFF), actualSurface)
    assertEquals(Color(0xFF000000), actualOnBg)
    assertEquals(Color(0xFF000000), actualOnSurface)
    assertEquals(Color(0xFFC49A45), actualPrimary)

    composeRule.onNodeWithText("All Categories").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
  }
}
