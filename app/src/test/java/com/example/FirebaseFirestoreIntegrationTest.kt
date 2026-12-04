package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.FirebaseCollections
import com.example.data.firebase.FirebaseErrorHandler
import com.example.data.firebase.FirebaseModelsMapper
import com.example.data.local.ArshadDatabase
import com.example.data.local.ProductEntity
import com.example.data.model.AppSettings
import com.example.data.model.Coupon
import com.example.data.model.DiscountType
import com.example.data.model.FlashSale
import com.example.data.model.FlashSaleItem
import com.example.data.model.HomeBanner
import com.example.data.model.User
import com.example.data.repository.ArshadRepository
import com.example.data.supabase.SupabaseConfig
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class FirebaseFirestoreIntegrationTest {

  private lateinit var context: Application
  private lateinit var customerDb1: ArshadDatabase
  private lateinit var customerDb2: ArshadDatabase
  private lateinit var sharedFirebase: FakeFirebaseOperationsDataSource
  private lateinit var customerRepo1: ArshadRepository
  private lateinit var customerRepo2: ArshadRepository

  private val customer1 = User(
    uid = "cust_uid_1",
    username = "Sana",
    email = "sana@example.com",
    role = "customer"
  )

  private val customer2 = User(
    uid = "cust_uid_2",
    username = "Zain",
    email = "zain@example.com",
    role = "customer"
  )

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    SupabaseConfig(context).clearCredentials()
    sharedFirebase = FakeFirebaseOperationsDataSource()

    customerDb1 = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java).allowMainThreadQueries().build()
    customerDb2 = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java).allowMainThreadQueries().build()

    customerRepo1 = ArshadRepository(customerDb1, context, firebaseDataSourceOverride = sharedFirebase)
    customerRepo2 = ArshadRepository(customerDb2, context, firebaseDataSourceOverride = sharedFirebase)
  }

  @After
  fun tearDown() {
    runBlocking {
      customerRepo1.disconnectRealtimeAndJoin()
      customerRepo2.disconnectRealtimeAndJoin()
    }
    customerDb1.close()
    customerDb2.close()
  }

  private suspend fun awaitUntil(
    description: String = "Firestore listener reconciliation",
    timeoutMs: Long = 8000L,
    predicate: suspend () -> Boolean
  ) {
    val start = System.currentTimeMillis()
    while (System.currentTimeMillis() - start < timeoutMs) {
      if (predicate()) return
      delay(40L)
    }
    assertTrue("Timed out after ${timeoutMs}ms waiting for: $description", predicate())
  }

  @Test
  fun firebaseConfigFilesAndCollectionNames_matchAndroidOnlyProvisioning() {
    val repoRoot = generateSequence(java.io.File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
      .firstOrNull { dir -> java.io.File(dir, "firestore.rules").isFile }
    assertNotNull("Workspace root containing firestore.rules must exist", repoRoot)

    val rulesText = java.io.File(repoRoot, "firestore.rules").readText()
    assertTrue(rulesText.contains(FirebaseCollections.FLASH_SALES))
    assertTrue(rulesText.contains(FirebaseCollections.BANNERS))
    assertTrue(rulesText.contains(FirebaseCollections.COUPONS))
    assertTrue(rulesText.contains(FirebaseCollections.APP_SETTINGS))
    assertTrue(rulesText.contains(FirebaseCollections.RETURN_EXCHANGE_REQUESTS))
    assertTrue(rulesText.contains(FirebaseCollections.ACCOUNT_DELETION_REQUESTS))
    assertTrue("Rules must enforce admin custom claim or admins registry", rulesText.contains("request.auth.token.isAdmin == true"))
    assertTrue("Rules must allow verified Google admin email fallback", rulesText.contains("isVerifiedAdminEmail"))

    val blueprintText = java.io.File(repoRoot, "firebase-blueprint.json").readText()
    assertTrue(blueprintText.contains(FirebaseCollections.FLASH_SALES))
    assertTrue(blueprintText.contains(FirebaseCollections.RETURN_EXCHANGE_REQUESTS))

    val firebaseJsonText = java.io.File(repoRoot, "firebase.json").readText()
    assertTrue(firebaseJsonText.contains("ai-studio-android-arshadco"))

    val xmlResId = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
    assertTrue("firebase_applet_config.xml should define firestore_database_id", xmlResId != 0)
    val dbId = context.getString(xmlResId)
    assertTrue(dbId.startsWith("ai-studio-android-arshadco"))
  }

  @Test
  fun webAdminWritesAcrossFlashSalesBannersCouponsAndSettings_reconcileAcrossCustomerDevicesAndPersistRestart() = runBlocking {
    customerRepo1.syncFirebaseAuthSession(customer1)
    customerRepo2.syncFirebaseAuthSession(customer2)

    val prodEntity = ProductEntity(
      id = 200L,
      supabaseId = "prod-fb-1",
      name = "Royal Silk Gharara",
      slug = "royal-silk-gharara",
      description = "Festive silk gharara",
      shortDescription = "Silk gharara",
      categoryId = "women",
      sku = "AC-RSG-01",
      price = 10_000.0,
      stock = 6,
      isActive = true
    )
    customerDb1.productDao().insertProduct(prodEntity)
    customerDb2.productDao().insertProduct(prodEntity.copy(id = 300L))

    // 1. Flash Sale written remotely by Admin
    val now = System.currentTimeMillis()
    val saleRes = sharedFirebase.upsertFlashSale(
      FlashSale(
        remoteId = "fs-eid-luxe",
        title = "Eid Midnight Drop",
        startTimeMs = now - 60_000L,
        endTimeMs = now + 3_600_000L,
        isManuallyActive = true,
        items = listOf(
          FlashSaleItem(
            productId = 200L,
            productSupabaseId = "prod-fb-1",
            productName = "Royal Silk Gharara",
            originalPrice = 10_000.0,
            discountPercent = 30,
            salePrice = 7_000.0
          )
        )
      )
    )
    assertTrue(saleRes.isSuccess)

    // 2. Banner written remotely by Admin
    val bannerRes = sharedFirebase.upsertBanner(
      HomeBanner(
        remoteId = "banner-eid-luxe",
        title = "Eid Velvet Edit",
        subtitle = "Android Exclusive Preview",
        buttonText = "Shop Velvet",
        targetCategory = "women",
        imageResName = "https://cdn.example.com/velvet.jpg",
        sortOrder = 1,
        isActive = true
      )
    )
    assertTrue(bannerRes.isSuccess)

    // 3. Discount Coupon written remotely by Admin
    val couponRes = sharedFirebase.upsertCoupon(
      Coupon(
        code = "EIDANDROID25",
        discountType = DiscountType.PERCENTAGE,
        discountValue = 25.0,
        minOrderAmount = 3000.0,
        maxDiscount = 2500.0,
        expiryDate = "31 Dec 2027",
        usageLimit = 50,
        isActive = true
      )
    )
    assertTrue(couponRes.isSuccess)

    // 4. App Store Settings written remotely by Admin
    val settingsRes = sharedFirebase.upsertAppSettings(
      AppSettings(
        whatsappNumber = "03413399629",
        supportEmail = "info@arshadcollection.store",
        defaultDeliveryFee = 350.0,
        freeDeliveryThreshold = 6000.0,
        isFreeDeliveryEnabled = true,
        isJazzCashEnabled = true,
        jazzCashNumber = "03413399629",
        jazzCashAccountTitle = "Arshad Collection"
      )
    )
    assertTrue(settingsRes.isSuccess)

    // Both customer devices receive all updates automatically via Firestore listeners
    awaitUntil {
      customerRepo1.activeBanners.first().size == 1 &&
        customerRepo2.activeBanners.first().size == 1 &&
        customerRepo1.allFlashSales.first().size == 1 &&
        customerRepo2.allFlashSales.first().size == 1 &&
        customerRepo1.appSettings.first().defaultDeliveryFee == 350.0 &&
        customerRepo2.appSettings.first().freeDeliveryThreshold == 6000.0
    }

    assertEquals("Eid Velvet Edit", customerRepo1.activeBanners.first()[0].title)
    assertEquals("Shop Velvet", customerRepo2.activeBanners.first()[0].buttonText)
    assertEquals(7_000.0, customerRepo1.allActiveProducts.first().first().currentPrice, 0.01)
    assertEquals(7_000.0, customerRepo2.allActiveProducts.first().first().currentPrice, 0.01)

    // Customer validates Admin Coupon via Firebase lookup
    val (valid, discount) = customerRepo1.validateCoupon("eidandroid25", 8_000.0)
    assertTrue(valid)
    assertEquals(2_000.0, discount, 0.01)

    // Deleting Banner, Flash Sale & Coupon propagates to both customer devices
    assertTrue(sharedFirebase.deleteBanner("banner-eid-luxe").isSuccess)
    assertTrue(sharedFirebase.deleteFlashSale("fs-eid-luxe").isSuccess)
    assertTrue(sharedFirebase.deleteCoupon("EIDANDROID25").isSuccess)

    awaitUntil {
      customerRepo1.activeBanners.first().isEmpty() &&
        customerRepo2.activeBanners.first().isEmpty() &&
        customerRepo1.allFlashSales.first().isEmpty() &&
        customerRepo2.allFlashSales.first().isEmpty()
    }

    val (afterDeleteValid, _) = customerRepo2.validateCoupon("EIDANDROID25", 8_000.0)
    assertFalse("Deleted coupon must immediately become invalid", afterDeleteValid)

    // Simulate app restart (new fresh Room database connecting to same Firebase datasource)
    val restartedDb = Room.inMemoryDatabaseBuilder(context, ArshadDatabase::class.java).allowMainThreadQueries().build()
    val restartedRepo = ArshadRepository(restartedDb, context, firebaseDataSourceOverride = sharedFirebase)
    try {
      awaitUntil { restartedRepo.appSettings.first().defaultDeliveryFee == 350.0 }
      assertEquals(6000.0, restartedRepo.appSettings.first().freeDeliveryThreshold, 0.01)
    } finally {
      restartedRepo.disconnectRealtimeAndJoin()
      restartedDb.close()
    }
  }

  @Test
  fun returnAndAccountDeletionWorkflows_areScopedPerCustomerAndSyncAdminUpdates() = runBlocking {
    customerRepo1.syncFirebaseAuthSession(customer1)
    customerRepo2.syncFirebaseAuthSession(customer2)

    // Customer 1 submits a Return/Exchange request and Account Deletion request
    val retRes = customerRepo1.submitReturnExchangeRequest(
      orderNumber = "AC-ORD-7788",
      customerName = "Sana Khan",
      customerPhone = "03001112233",
      customerEmail = customer1.email,
      requestType = "EXCHANGE",
      reason = "Incorrect Size Sent",
      details = "Need Medium instead of Small",
      userId = customer1.uid
    )
    assertTrue("Customer return request should succeed: ${retRes.exceptionOrNull()?.message}", retRes.isSuccess)
    val retRemoteId = retRes.getOrThrow().remoteId

    val delRes = customerRepo1.submitAccountDeletionRequest(
      userId = customer1.uid,
      userEmail = customer1.email,
      username = customer1.username,
      reason = "Switching phone"
    )
    assertTrue("Customer deletion request should succeed: ${delRes.exceptionOrNull()?.message}", delRes.isSuccess)
    val delRemoteId = delRes.getOrThrow().remoteId

    assertEquals(1, sharedFirebase.syncSnapshot.value.returnRequestsCount)
    assertEquals(1, sharedFirebase.syncSnapshot.value.deletionRequestsCount)

    // Customer 2 must NOT see Customer 1's requests
    delay(150L)
    assertEquals(0, customerRepo2.allReturnExchangeRequests.first().size)
    assertEquals(0, customerRepo2.allAccountDeletionRequests.first().size)

    // Web/Cloud Admin approves Return Request -> Customer 1 receives updated status & admin note in real time
    assertTrue(sharedFirebase.updateReturnRequestStatus(retRemoteId, "APPROVED", "TCS pickup scheduled").isSuccess)
    assertTrue(sharedFirebase.updateAccountDeletionStatus(delRemoteId, "APPROVED", "Ready for purge").isSuccess)

    awaitUntil("Customer 1 receives APPROVED return (${customerRepo1.allReturnExchangeRequests.first().firstOrNull()?.status}) and deletion (${customerRepo1.allAccountDeletionRequests.first().firstOrNull()?.status})") {
      customerRepo1.allReturnExchangeRequests.first().firstOrNull()?.status == "APPROVED" &&
        customerRepo1.allAccountDeletionRequests.first().firstOrNull()?.status == "APPROVED"
    }
    assertEquals("TCS pickup scheduled", customerRepo1.allReturnExchangeRequests.first().first().adminNotes)
  }

  @Test
  fun firebaseErrorsAndZeroTrustGuards_areHandledCleanlyWithoutSilentlyFakingSuccess() = runBlocking {
    // 1. Unauthenticated / empty userId return submission fails cleanly and does NOT write to Room
    val unauthRet = customerRepo1.submitReturnExchangeRequest(
      orderNumber = "AC-ORD-9999",
      customerName = "Guest",
      customerPhone = "03001111111",
      customerEmail = "guest@example.com",
      requestType = "RETURN",
      reason = "Damaged",
      details = "Broken clasp",
      userId = ""
    )
    assertTrue("Guest without authenticated Firebase userId must be rejected cleanly", unauthRet.isFailure)
    assertEquals(0, customerRepo1.allReturnExchangeRequests.first().size)

    // 2. Simulated Firestore PERMISSION_DENIED translates into actionable message
    sharedFirebase.simulatedWriteError = FirebaseFirestoreException(
      "Missing or insufficient permissions.",
      FirebaseFirestoreException.Code.PERMISSION_DENIED
    )
    val deniedRes = customerRepo1.submitReturnExchangeRequest(
      orderNumber = "AC-ORD-9998",
      customerName = "Sana Khan",
      customerPhone = "03001111111",
      customerEmail = customer1.email,
      requestType = "RETURN",
      reason = "Damaged",
      details = "Broken clasp",
      userId = customer1.uid
    )
    assertTrue(deniedRes.isFailure)
    val errMsg = deniedRes.exceptionOrNull()?.message.orEmpty()
    assertTrue("Error should surface user-facing permission hint, got: $errMsg", errMsg.contains("permission denied", ignoreCase = true))

    // 3. Error handler maps quota & offline errors cleanly
    val quotaMsg = FirebaseErrorHandler.formatUserFacingError(
      FirebaseFirestoreException("Quota exceeded", FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED),
      "fallback"
    )
    assertTrue(quotaMsg.contains("quota", ignoreCase = true))

    val offlineMsg = FirebaseErrorHandler.formatUserFacingError(
      FirebaseFirestoreException("Unavailable", FirebaseFirestoreException.Code.UNAVAILABLE),
      "fallback"
    )
    assertTrue(offlineMsg.contains("offline", ignoreCase = true))

    // 5. Coupon normalization helper
    assertEquals("EID2027", FirebaseModelsMapper.normalizeCouponCode("  eid2027 "))
  }
}
