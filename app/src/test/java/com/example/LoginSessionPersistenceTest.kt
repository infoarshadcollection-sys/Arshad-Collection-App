package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.RegisterScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.ArshadCollectionTheme
import com.example.ui.viewmodel.ShopViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoginSessionPersistenceTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var app: Application

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    clearAllAuthAndPrefs()
  }

  @After
  fun tearDown() {
    clearAllAuthAndPrefs()
  }

  private fun clearAllAuthAndPrefs() {
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences(AuthSessionManager.CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    app.getSharedPreferences("arshad_session_crypto_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    SupabaseConfig(app).clearCredentials()
  }

  private suspend fun waitUntil(timeoutMs: Long = 8000L, condition: suspend () -> Boolean) {
    val start = System.currentTimeMillis()
    while (true) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      if (System.currentTimeMillis() - start > timeoutMs) {
        throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
      }
      delay(30)
    }
  }

  @Test
  fun `customer-only app does not seed admin account and blocks admin portal login`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    com.example.data.local.DatabaseInitializer.seedDatabase(db)

    assertNull("Customer-only app must never seed arshad_admin", db.userDao().getUserByUsername("arshad_admin"))
    assertNull("Customer-only app must never seed admin email", db.userDao().getUserByEmail("info@arshadcollection.store"))

    val vm = ShopViewModel(app)
    vm.login(
      email = "info@arshadcollection.store",
      username = "arshad_admin",
      password = "Arshad@548"
    )
    waitUntil { !vm.authLoading.value && vm.authError.value != null }
    assertFalse("Admin login must not succeed in customer-only app", vm.isUserLoggedIn.value)
    assertNull(vm.currentUser.value)
  }

  @Test
  fun `customer registration and login persist across app close and reopen until manual logout`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val repo = ArshadRepository(db, app)
    val custEmail = "ayesha.persist@example.com"
    val custUser = "ayesha99"
    val custPass = "Password@123"

    // Clean any pre-existing user with that email
    db.userDao().getUserByEmail(custEmail)?.let { db.userDao().deleteUserById(it.id) }

    // Session 1: Customer registers
    val vm1 = ShopViewModel(app)
    vm1.register(
      email = custEmail,
      username = custUser,
      password = custPass
    )
    waitUntil { vm1.isUserLoggedIn.value && vm1.currentUser.value?.email == custEmail }
    assertEquals("customer", vm1.currentUser.value?.role)
    val registeredUid = vm1.currentUser.value!!.uid

    // App closed and reopened (Customer stays logged in)
    val vmReopened = ShopViewModel(app)
    assertTrue("Customer session must restore synchronously on reopen", vmReopened.isUserLoggedIn.value)
    assertEquals(custEmail, vmReopened.currentUser.value?.email)
    assertEquals("customer", vmReopened.currentUser.value?.role)
    assertEquals(registeredUid, vmReopened.currentUser.value?.uid)

    // Also test explicit logout -> login -> close -> reopen -> Room row reconciliation
    vmReopened.logout()
    assertFalse(vmReopened.isUserLoggedIn.value)

    val vmAfterLogout = ShopViewModel(app)
    repeat(5) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      delay(40)
    }
    assertFalse("Customer must stay logged out after manual logout", vmAfterLogout.isUserLoggedIn.value)

    // Login again as customer
    vmAfterLogout.login(email = custEmail, username = custUser, password = custPass)
    waitUntil { vmAfterLogout.isUserLoggedIn.value }
    assertEquals("customer", vmAfterLogout.currentUser.value?.role)

    // Simulate Room row missing across DB upgrade while persisted session remains valid
    db.userDao().deleteUserByUid(registeredUid)
    val vmRecovered = ShopViewModel(app)
    assertTrue(vmRecovered.isUserLoggedIn.value)
    waitUntil { repo.getUserByUid(registeredUid) != null }
    assertTrue(vmRecovered.isUserLoggedIn.value)
    assertEquals(custEmail, vmRecovered.currentUser.value?.email)
    assertEquals("customer", vmRecovered.currentUser.value?.role)
  }

  @Test
  fun `customer session resists role spoofing and HMAC tampering`() {
    val sessionManager = AuthSessionManager(app)
    val customer = User(
      id = 10L,
      uid = "ac_user_cust123",
      email = "customer@example.com",
      username = "cust_user",
      role = "customer",
      createdAt = 1000L
    )
    sessionManager.saveSession(customer)

    val customerPrefs = app.getSharedPreferences(AuthSessionManager.CUSTOMER_SESSION_PREFS, Context.MODE_PRIVATE)
    assertEquals("ac_user_cust123", customerPrefs.getString("uid", null))

    // Attempt privilege escalation: customer claims admin role -> coerced to "customer"
    val spoofed = customer.copy(role = "admin")
    sessionManager.saveSession(spoofed)
    val restoredSpoof = sessionManager.restoreActiveSession()
    assertNotNull(restoredSpoof)
    assertEquals("customer", restoredSpoof!!.user.role)

    // Tamper stored role directly in SharedPreferences -> HMAC must reject!
    customerPrefs.edit().putString("role", "admin").commit()
    assertNull("Tampered session must fail HMAC verification", sessionManager.restoreActiveSession())

    // Clearing active session clears customer session cleanly
    sessionManager.saveSession(customer)
    assertNotNull(sessionManager.restoreActiveSession())
    sessionManager.clearActiveSession()
    assertNull(sessionManager.restoreActiveSession())
  }

  @Test
  fun `legacy active_user_uid session migrates cleanly on app reopen`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val legacyUid = "ac_user_legacy_cust_001"
    val legacyEmail = "legacy.customer@example.com"
    db.userDao().getUserByEmail(legacyEmail)?.let { db.userDao().deleteUserById(it.id) }
    val salt = com.example.util.SecurityHelper.generateSalt()
    db.userDao().insertUser(
      com.example.data.local.UserEntity(
        uid = legacyUid,
        email = legacyEmail,
        username = "legacycust",
        passwordHash = com.example.util.SecurityHelper.hashPassword("Password@123", salt),
        salt = salt,
        role = "customer"
      )
    )

    // Simulate pre-upgrade install with only legacy active_user_uid in arshad_auth_prefs
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE)
      .edit()
      .putString(AuthSessionManager.KEY_ACTIVE_UID, legacyUid)
      .commit()

    val vm = ShopViewModel(app)
    waitUntil { vm.isUserLoggedIn.value }
    assertEquals(legacyEmail, vm.currentUser.value?.email)
    assertEquals("customer", vm.currentUser.value?.role)

    // Subsequent reopen restores synchronously via upgraded AuthSessionManager
    val vmNext = ShopViewModel(app)
    assertTrue(vmNext.isUserLoggedIn.value)
    assertEquals(legacyEmail, vmNext.currentUser.value?.email)
  }

  @Test
  fun `supabase auth session stays active and refreshes expired JWT automatically`() = runBlocking {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/auth/v1/token") { ex ->
      val payload = """
        {
          "access_token": "fresh-jwt-token-xyz",
          "refresh_token": "rotated-refresh-token-456",
          "expires_in": 3600,
          "user": { "id": "sb_admin_1", "email": "info@arshadcollection.store" }
        }
      """.trimIndent().toByteArray(StandardCharsets.UTF_8)
      ex.responseHeaders.add("Content-Type", "application/json")
      ex.sendResponseHeaders(200, payload.size.toLong())
      ex.responseBody.use { it.write(payload) }
    }
    server.start()
    try {
      val config = SupabaseConfig(app)
      config.saveCredentials("http://127.0.0.1:${server.address.port}", "anon-key", "products")
      // Save an already-expired access token alongside a valid refresh token
      config.saveAuthSession(
        accessToken = "stale-jwt-token",
        refreshToken = "valid-refresh-token-123",
        expiresInSeconds = 60L,
        email = "info@arshadcollection.store"
      )
      // Simulate clock past access token expiry
      app.getSharedPreferences("arshad_supabase_config", Context.MODE_PRIVATE)
        .edit()
        .putLong("supabase_auth_expires_at_ms", System.currentTimeMillis() - 60_000L)
        .commit()

      assertFalse(config.hasValidAuthToken())
      assertTrue("Refreshable session must remain authenticated across restarts", config.hasAuthenticatedSession())

      val client = SupabaseClient(config)
      assertTrue(client.refreshSessionIfNeeded())
      assertEquals("fresh-jwt-token-xyz", config.getAuthAccessToken())
      assertEquals("rotated-refresh-token-456", config.getAuthRefreshToken())
      assertTrue(config.hasValidAuthToken())
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun `splashScreen routes using updated login state when session finishes restoring`() {
    val isLoggedInState = mutableStateOf(false)
    var routedDestination = ""

    composeTestRule.setContent {
      val isLoggedIn = isLoggedInState.value
      SplashScreen(
        onSplashFinished = {
          routedDestination = if (isLoggedIn) "main" else "login"
        }
      )
    }

    // Update login state after SplashScreen already entered composition & apply recomposition
    composeTestRule.runOnIdle {
      isLoggedInState.value = true
    }
    composeTestRule.waitForIdle()

    // Advance Compose main clock past SplashScreen's 2400ms delay
    composeTestRule.mainClock.advanceTimeBy(2600L)
    composeTestRule.waitForIdle()

    assertEquals("main", routedDestination)
  }

  @Test
  fun `registerScreen shows only Full Name, Email Address, Password and registers cleanly`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val email1 = "ayesha.khan@example.com"
    val email2 = "ayesha.khan.2@example.com"
    db.userDao().getUserByEmail(email1)?.let { db.userDao().deleteUserById(it.id) }
    db.userDao().getUserByEmail(email2)?.let { db.userDao().deleteUserById(it.id) }

    val vm = ShopViewModel(app)
    var registeredCount = 0

    composeTestRule.setContent {
      ArshadCollectionTheme {
        RegisterScreen(
          viewModel = vm,
          onNavigateToLogin = {},
          onRegisterSuccess = { registeredCount++ },
          onContinueAsGuest = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    // Official logo + required fields & buttons exist
    composeTestRule.onNodeWithTag("register_official_logo").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Full Name").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Email Address").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Password").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("register_create_account_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("register_to_login_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("register_guest_button").performScrollTo().assertIsDisplayed()

    // Removed fields/buttons must NOT exist
    composeTestRule.onAllNodesWithText("Username", substring = true, ignoreCase = true).assertCountEquals(0)
    composeTestRule.onAllNodesWithText("Confirm Password", substring = true, ignoreCase = true).assertCountEquals(0)
    composeTestRule.onAllNodesWithText("Suggest Strong Password", substring = true, ignoreCase = true).assertCountEquals(0)

    // Register with Full Name containing spaces
    composeTestRule.onNodeWithTag("register_fullname_input").performScrollTo().performTextInput("Ayesha Khan")
    composeTestRule.onNodeWithTag("register_email_input").performScrollTo().performTextInput(email1)
    composeTestRule.onNodeWithTag("register_password_input").performScrollTo().performTextInput("StrongPass123")
    composeTestRule.onNodeWithTag("register_create_account_button").performScrollTo().performClick()

    waitUntil { vm.isUserLoggedIn.value && registeredCount == 1 }
    assertEquals("Ayesha Khan", vm.currentUser.value?.username)
    assertEquals(email1, vm.currentUser.value?.email)

    // Second customer with same Full Name and different email can also sign up
    vm.logout()
    val vm2 = ShopViewModel(app)
    val repo2 = ArshadRepository(db, app)
    val secondResult = repo2.registerUser(email2, "Ayesha Khan", "StrongPass123")
    assertTrue("Same Full Name with unique email should succeed", secondResult.isSuccess)
    assertFalse(vm2.isUserLoggedIn.value)
  }

  @Test
  fun `loginScreen shows only Email Address and Password and logs in existing user without username`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val repo = ArshadRepository(db, app)
    val email = "sara.malik@example.com"
    val password = "Password@456"
    db.userDao().getUserByEmail(email)?.let { db.userDao().deleteUserById(it.id) }
    val createRes = repo.registerUser(email, "Sara Malik", password)
    assertTrue(createRes.isSuccess)

    val vm = ShopViewModel(app)
    var loginSuccess = false
    var createAccountClicked = false
    var guestClicked = false

    composeTestRule.setContent {
      ArshadCollectionTheme {
        LoginScreen(
          viewModel = vm,
          onNavigateToRegister = { createAccountClicked = true },
          onLoginSuccess = { loginSuccess = true },
          onContinueAsGuest = { guestClicked = true }
        )
      }
    }
    composeTestRule.waitForIdle()

    // Official logo + required fields & links exist
    composeTestRule.onNodeWithTag("login_official_logo").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Email Address").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Password").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("login_forgot_password_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("login_to_register_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("login_guest_button").performScrollTo().assertIsDisplayed()

    // Username field must NOT exist on LoginScreen
    composeTestRule.onAllNodesWithText("Username", substring = true, ignoreCase = true).assertCountEquals(0)

    // Login using Email + Password only
    composeTestRule.onNodeWithTag("login_email_input").performScrollTo().performTextInput(email)
    composeTestRule.onNodeWithTag("login_password_input").performScrollTo().performTextInput(password)
    composeTestRule.onNodeWithTag("login_submit_button").performScrollTo().performClick()

    waitUntil { vm.isUserLoggedIn.value && loginSuccess }
    assertEquals("Sara Malik", vm.currentUser.value?.username)
    assertEquals(email, vm.currentUser.value?.email)

    // Verify secondary navigation actions remain clickable
    composeTestRule.onNodeWithTag("login_to_register_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("login_guest_button").performScrollTo().performClick()
    assertTrue(createAccountClicked)
    assertTrue(guestClicked)
  }
}
