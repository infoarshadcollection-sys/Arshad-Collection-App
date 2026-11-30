package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ArshadDatabase
import com.example.data.local.AuthSessionManager
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseClient
import com.example.data.supabase.SupabaseConfig
import com.example.ui.screens.SplashScreen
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
    app.getSharedPreferences(AuthSessionManager.ADMIN_SESSION_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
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
  fun `admin login persists across app close and reopen until manual logout`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val repo = ArshadRepository(db, app)
    repo.ensureAdminAccountSeeded()

    // Session 1: Admin logs in
    val vm1 = ShopViewModel(app)
    waitUntil { vm1.currentScreen.value.isNotBlank() }

    vm1.login(
      email = "info@arshadcollection.store",
      username = "arshad_admin",
      password = "Arshad@548"
    )
    waitUntil { vm1.isUserLoggedIn.value && vm1.isAdminLoggedIn.value }
    assertEquals("admin", vm1.currentUser.value?.role)
    assertEquals("info@arshadcollection.store", vm1.currentUser.value?.email)

    // Simulate app close & reopen by creating a brand new ShopViewModel instance
    val vmReopened = ShopViewModel(app)
    // Restored synchronously at construction AND preserved after async reconciliation
    assertTrue("Admin session must be active immediately on reopen", vmReopened.isUserLoggedIn.value)
    assertTrue("Admin privileges must be active immediately on reopen", vmReopened.isAdminLoggedIn.value)
    assertEquals("admin", vmReopened.currentUser.value?.role)
    assertEquals("info@arshadcollection.store", vmReopened.currentUser.value?.email)

    // Wait for async init coroutine to complete reconciliation & verify still logged in
    waitUntil { vmReopened.currentUser.value?.id ?: 0L > 0L }
    Shadows.shadowOf(Looper.getMainLooper()).idle()
    assertTrue(vmReopened.isUserLoggedIn.value)
    assertTrue(vmReopened.isAdminLoggedIn.value)
    assertEquals("ac_admin_master_official", vmReopened.currentUser.value?.uid)

    // Reopen a third time (e.g., phone reboot) without ever touching logout
    val vmAfterReboot = ShopViewModel(app)
    assertTrue(vmAfterReboot.isUserLoggedIn.value)
    assertTrue(vmAfterReboot.isAdminLoggedIn.value)

    // Only manual Logout clears the session
    vmAfterReboot.logout()
    assertFalse(vmAfterReboot.isUserLoggedIn.value)
    assertFalse(vmAfterReboot.isAdminLoggedIn.value)
    assertNull(vmAfterReboot.currentUser.value)
    assertEquals("login", vmAfterReboot.currentScreen.value)

    // Reopening after manual Logout keeps Admin logged out
    val vmAfterLogoutReopen = ShopViewModel(app)
    repeat(5) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      delay(40)
    }
    assertFalse(vmAfterLogoutReopen.isUserLoggedIn.value)
    assertFalse(vmAfterLogoutReopen.isAdminLoggedIn.value)
    assertNull(vmAfterLogoutReopen.currentUser.value)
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
    assertFalse(vm1.isAdminLoggedIn.value)
    assertEquals("customer", vm1.currentUser.value?.role)
    val registeredUid = vm1.currentUser.value!!.uid

    // App closed and reopened (Customer stays logged in)
    val vmReopened = ShopViewModel(app)
    assertTrue("Customer session must restore synchronously on reopen", vmReopened.isUserLoggedIn.value)
    assertFalse(vmReopened.isAdminLoggedIn.value)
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
  fun `admin and customer sessions remain strictly separate and resist tampering`() {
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
    val adminPrefs = app.getSharedPreferences(AuthSessionManager.ADMIN_SESSION_PREFS, Context.MODE_PRIVATE)

    assertEquals("ac_user_cust123", customerPrefs.getString("uid", null))
    assertNull("Admin session store must not receive customer data", adminPrefs.getString("uid", null))

    // Attempt privilege escalation: customer claims admin email or role without allowlist/HMAC
    val spoofed = customer.copy(role = "admin")
    sessionManager.saveSession(spoofed)
    val restoredSpoof = sessionManager.restoreActiveSession()
    assertNotNull(restoredSpoof)
    assertEquals("customer", restoredSpoof!!.user.role)
    assertNull(adminPrefs.getString("uid", null))

    // Tamper stored role directly in SharedPreferences -> HMAC must reject!
    customerPrefs.edit().putString("role", "admin").commit()
    assertNull("Tampered session must fail HMAC verification", sessionManager.restoreActiveSession())

    // Save genuine Admin session in separate Admin store
    val admin = User(
      id = 1L,
      uid = "ac_admin_master_official",
      email = "info@arshadcollection.store",
      username = "arshad_admin",
      role = "admin",
      createdAt = 2000L
    )
    sessionManager.saveSession(admin)
    val restoredAdmin = sessionManager.restoreActiveSession()
    assertNotNull(restoredAdmin)
    assertEquals("admin", restoredAdmin!!.user.role)
    assertEquals("ac_admin_master_official", adminPrefs.getString("uid", null))

    // Clearing Admin session does not elevate Customer or leak Admin session
    sessionManager.clearAdminSession()
    assertNull(sessionManager.restoreActiveSession())
    assertNull(sessionManager.restoreAdminSession())
  }

  @Test
  fun `legacy active_user_uid session migrates cleanly on app reopen`() = runBlocking {
    val db = ArshadDatabase.getDatabase(app)
    val repo = ArshadRepository(db, app)
    repo.ensureAdminAccountSeeded()

    // Simulate pre-upgrade install with only legacy active_user_uid in arshad_auth_prefs
    app.getSharedPreferences(AuthSessionManager.AUTH_INDEX_PREFS, Context.MODE_PRIVATE)
      .edit()
      .putString(AuthSessionManager.KEY_ACTIVE_UID, "ac_admin_master_official")
      .commit()

    val vm = ShopViewModel(app)
    waitUntil { vm.isUserLoggedIn.value && vm.isAdminLoggedIn.value }
    assertEquals("info@arshadcollection.store", vm.currentUser.value?.email)

    // Subsequent reopen restores synchronously via upgraded AuthSessionManager
    val vmNext = ShopViewModel(app)
    assertTrue(vmNext.isUserLoggedIn.value)
    assertTrue(vmNext.isAdminLoggedIn.value)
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
}
