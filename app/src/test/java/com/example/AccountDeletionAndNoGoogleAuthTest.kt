package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.FirebaseAuthBridge
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.local.UserEntity
import com.example.data.model.CustomerOrder
import com.example.data.model.OrderItem
import com.example.data.model.OrderStatus
import com.example.data.model.User
import com.example.data.supabase.SupabaseConfig
import com.example.ui.components.AccountDeletionDialog
import com.example.ui.components.ReturnExchangePolicyDialog
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class AccountDeletionAndNoGoogleAuthTest {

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

  private fun waitUntilIdle(condition: () -> Boolean, timeoutMs: Long = 5000L) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (!condition() && System.currentTimeMillis() < deadline) {
      ShadowLooper.idleMainLooper()
      Thread.sleep(20)
    }
    ShadowLooper.idleMainLooper()
  }

  @Test
  fun accountDeletionDialog_hasNoGoogleAuthSection_andSubmitsWithoutGoogleLogin() {
    var submittedReason: String? = null

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        AccountDeletionDialog(
          userEmail = "customer@arshadcollection.store",
          onDismiss = {},
          onConfirmDeletion = { reason -> submittedReason = reason }
        )
      }
    }
    composeRule.waitForIdle()

    // Google Firebase Authorization section and Sign in with Google button must be completely gone
    composeRule.onAllNodesWithText("Google Firebase Authorization").assertCountEquals(0)
    composeRule.onAllNodesWithText("Firebase Cloud Authorized").assertCountEquals(0)
    composeRule.onAllNodesWithText("Sign in with Google").assertCountEquals(0)
    composeRule.onAllNodesWithTag("deletion_dialog_google_auth_button").assertCountEquals(0)

    // Account deletion form & validation still work properly
    composeRule.onNodeWithText("Delete My Account").assertIsDisplayed()
    composeRule.onNodeWithText("Submit Deletion Request").assertIsNotEnabled()

    composeRule.onNodeWithText("Reason for deletion (Optional)").performTextInput("No longer using account")
    composeRule.onNodeWithText("I understand the consequences and confirm my deletion request.").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Submit Deletion Request").assertIsEnabled()
    composeRule.onNodeWithText("Submit Deletion Request").performClick()
    composeRule.waitForIdle()

    assertEquals("No longer using account", submittedReason)
  }

  @Test
  fun returnExchangeDialog_hasNoGoogleAuthSection_whileKeepingFormIntact() {
    val sampleOrder = CustomerOrder(
      id = 12L,
      orderNumber = "AC-2026-1200",
      customerName = "Amina Tariq",
      phone = "03001112233",
      email = "amina@example.com",
      shippingAddress = "Street 5",
      city = "Karachi",
      area = "Clifton",
      items = listOf(
        OrderItem(
          productId = 1L,
          productName = "Luxury Lawn Suit",
          sku = "AC-1",
          quantity = 1,
          unitPrice = 4500.0
        )
      ),
      subtotal = 4500.0,
      total = 4500.0,
      orderStatus = OrderStatus.DELIVERED
    )

    composeRule.setContent {
      ArshadCollectionTheme(darkTheme = false) {
        ReturnExchangePolicyDialog(
          orders = listOf(sampleOrder),
          userRequests = emptyList(),
          customerDefaultName = "Amina Tariq",
          customerDefaultPhone = "03001112233",
          customerDefaultEmail = "amina@example.com",
          onDismiss = {},
          onSubmitRequest = { _, _, _, _, _, _, _, _, _ -> }
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Submit Form").performClick()
    composeRule.waitForIdle()

    composeRule.onAllNodesWithText("Google Firebase Authorization").assertCountEquals(0)
    composeRule.onAllNodesWithText("Sign in with Google").assertCountEquals(0)
    composeRule.onAllNodesWithTag("return_dialog_google_auth_button").assertCountEquals(0)
    composeRule.onNodeWithText("Submit Return / Exchange Request").assertIsDisplayed()
  }

  @Test
  fun submitAccountDeletionRequest_worksEndToEndWithoutGoogleLogin_andFirebaseBridgeRetainsSecurity() {
    val viewModel = ShopViewModel(app)
    val user = User(
      id = 5L,
      uid = "cust_no_google_5",
      username = "Bilal Ahmed",
      email = "bilal@arshadcollection.store"
    )
    runBlocking {
      db.userDao().insertUser(
        UserEntity(
          id = user.id,
          uid = user.uid,
          username = user.username,
          email = user.email,
          passwordHash = "hash",
          salt = "salt"
        )
      )
    }
    viewModel.currentUser.value = user
    viewModel.isUserLoggedIn.value = true

    var succeeded = false
    var errorMsg: String? = null
    viewModel.submitAccountDeletionRequest(
      reason = "Closing account",
      onSuccess = { succeeded = true },
      onError = { errorMsg = it }
    )

    waitUntilIdle({ succeeded || errorMsg != null })
    assertTrue("Account deletion submission should succeed without Google login (error=$errorMsg)", succeeded)

    var req: com.example.data.model.AccountDeletionRequest? = null
    val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate).launch {
      viewModel.userDeletionRequest.collect { req = it }
    }
    waitUntilIdle({ req != null })
    collectJob.cancel()

    assertNotNull(req)
    assertEquals("PENDING_REVIEW", req?.status)
    assertEquals("bilal@arshadcollection.store", req?.userEmail)

    // Essential Firebase backend authentication security checks remain enforced without Google Sign-In prompts
    val bridge = FirebaseAuthBridge(app, SupabaseConfig(app), null)
    val authResult = runBlocking { bridge.ensureAuthenticated() }
    assertTrue(authResult.isFailure)
    val msg = authResult.exceptionOrNull()?.message.orEmpty()
    assertFalse("Backend error messages must not ask customer to Sign in with Google: $msg", msg.contains("Sign in with Google", ignoreCase = true))
  }
}
