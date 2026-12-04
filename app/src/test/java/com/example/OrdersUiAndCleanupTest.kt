package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.local.OrderEntity
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.supabase.SupabaseConfig
import com.example.ui.components.ProfessionalOrderTracker
import com.example.ui.screens.OrderDetailScreen
import com.example.ui.screens.OrdersScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class OrdersUiAndCleanupTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var db: ArshadDatabase

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    clearAllPrefs()
    db = ArshadDatabase.getDatabase(app)
  }

  @After
  fun tearDown() {
    clearAllPrefs()
  }

  private fun clearAllPrefs() {
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences(AuthSessionManager.CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_session_crypto_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    SupabaseConfig(app).clearCredentials()
  }

  @Test
  fun ordersScreen_pendingAndDeliveredChips_renderOnSingleLineWithoutWrappingOnCompactWidth() {
    val viewModel = ShopViewModel(app)
    runBlocking {
      db.orderDao().insertOrder(
        OrderEntity(
          id = 101L,
          orderNumber = "AC-2026-1001",
          userId = "guest",
          customerName = "Ali Raza",
          phone = "03001112233",
          email = "ali@example.com",
          shippingAddress = "House 1, Street 2",
          city = "Lahore",
          area = "Model Town",
          deliveryInstructions = "",
          itemsJson = "[]",
          subtotal = 3000.0,
          deliveryFee = 200.0,
          discount = 0.0,
          total = 3200.0,
          paymentMethod = "Cash on Delivery",
          paymentStatus = "Pending",
          orderStatus = OrderStatus.PENDING.name,
          trackingNumber = "",
          courier = "",
          createdAt = 1700000000000L
        )
      )
      db.orderDao().insertOrder(
        OrderEntity(
          id = 102L,
          orderNumber = "AC-2026-1002",
          userId = "guest",
          customerName = "Sara Ahmed",
          phone = "03009998877",
          email = "sara@example.com",
          shippingAddress = "Flat 4, Block B",
          city = "Karachi",
          area = "Clifton",
          deliveryInstructions = "",
          itemsJson = "[]",
          subtotal = 4500.0,
          deliveryFee = 0.0,
          discount = 0.0,
          total = 4500.0,
          paymentMethod = "Cash on Delivery",
          paymentStatus = "Paid",
          orderStatus = OrderStatus.DELIVERED.name,
          trackingNumber = "TCS-112233",
          courier = "TCS",
          createdAt = 1700000100000L
        )
      )
    }

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        Box(modifier = Modifier.width(340.dp)) {
          OrdersScreen(
            viewModel = viewModel,
            onOrderClick = {},
            onExploreProducts = {}
          )
        }
      }
    }
    composeRule.waitForIdle()

    val pendingBounds = composeRule.onNodeWithTag("order_filter_pending").getUnclippedBoundsInRoot()
    val deliveredBounds = composeRule.onNodeWithTag("order_filter_delivered").getUnclippedBoundsInRoot()

    val pendingHeight = (pendingBounds.bottom - pendingBounds.top).value
    val deliveredHeight = (deliveredBounds.bottom - deliveredBounds.top).value

    assertTrue("Pending filter chip should stay single-line (height <= 42dp, got $pendingHeight)", pendingHeight <= 42f)
    assertTrue("Delivered filter chip should stay single-line (height <= 42dp, got $deliveredHeight)", deliveredHeight <= 42f)
    composeRule.onNodeWithTag("order_filter_pending").assertIsDisplayed()
    composeRule.onNodeWithTag("order_filter_delivered").assertIsDisplayed()
  }

  @Test
  fun orderDetailAndTracker_removeViewInvoicePdfInvoiceAndOrderAgain_whileKeepingCoreFeatures() {
    val viewModel = ShopViewModel(app)
    val order = CustomerOrder(
      id = 55L,
      orderNumber = "AC-2026-5501",
      customerName = "Usman Tariq",
      phone = "03019998877",
      email = "usman@example.com",
      shippingAddress = "House 14, Block C, Gulberg",
      city = "Lahore",
      area = "Gulberg",
      items = listOf(
        OrderItem(
          productId = 10L,
          productName = "Embroidered Royal Kurta",
          sku = "AC-K-10",
          quantity = 1,
          unitPrice = 4200.0,
          size = "L",
          color = "Black"
        )
      ),
      subtotal = 4200.0,
      deliveryFee = 0.0,
      discount = 0.0,
      total = 4200.0,
      paymentMethod = "Cash on Delivery",
      paymentStatus = "Paid",
      orderStatus = OrderStatus.DELIVERED,
      courier = "TCS",
      trackingNumber = "TCS-77441122",
      trackingUrl = "https://www.tcsexpress.com/track/"
    )
    viewModel.selectedOrder.value = order

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        OrderDetailScreen(
          viewModel = viewModel,
          onBackClick = {}
        )
      }
    }
    composeRule.waitForIdle()

    // Removed buttons must not exist
    composeRule.onAllNodesWithText("View Invoice").assertCountEquals(0)
    composeRule.onAllNodesWithText("PDF Invoice").assertCountEquals(0)
    composeRule.onAllNodesWithText("Order Again").assertCountEquals(0)

    // Core features & branding remain intact
    composeRule.onNodeWithText("DELIVERED").assertIsDisplayed()
    composeRule.onNodeWithText("Courier Details").assertIsDisplayed()
    composeRule.onNodeWithText("Request 7-Day Return / Exchange").assertIsDisplayed()
  }

  @Test
  fun professionalOrderTracker_singleLineStatusPill_onNarrowWidth() {
    val sampleOrder = CustomerOrder(
      id = 77L,
      orderNumber = "AC-2026-LONG-998877",
      customerName = "Test User",
      phone = "03001234567",
      email = "test@example.com",
      shippingAddress = "Street 1",
      city = "Lahore",
      area = "Gulberg",
      items = emptyList(),
      subtotal = 3500.0,
      total = 3700.0,
      paymentMethod = "Cash on Delivery",
      paymentStatus = "Pending",
      orderStatus = OrderStatus.PENDING
    )

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        Box(modifier = Modifier.width(320.dp)) {
          ProfessionalOrderTracker(order = sampleOrder)
        }
      }
    }
    composeRule.waitForIdle()

    val pillBounds = composeRule.onNodeWithText("PENDING").getUnclippedBoundsInRoot()
    val pillHeight = (pillBounds.bottom - pillBounds.top).value
    assertTrue("PENDING status pill must stay single-line (height <= 32dp, got $pillHeight)", pillHeight <= 32f)
    composeRule.onAllNodesWithText("View Invoice").assertCountEquals(0)
    composeRule.onAllNodesWithText("PDF Invoice").assertCountEquals(0)
    composeRule.onAllNodesWithText("Order Again").assertCountEquals(0)
  }
}
