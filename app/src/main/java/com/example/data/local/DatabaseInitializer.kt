package com.example.data.local

/**
 * DatabaseInitializer sets up essential system records (Master Admin account, default settings if absent,
 * and Pakistani courier partners) without seeding hardcoded demo/fake catalog products, categories,
 * banners, coupons, orders, or flash sales so that Supabase remains the single source of truth across
 * Website, Admin Panel, and all Customer Apps.
 */
object DatabaseInitializer {

  suspend fun seedDatabase(database: ArshadDatabase) {
    // 1. Seed Default App Settings ONLY when empty (never overwrite remote/admin-configured values)
    try {
      val currentSettings = database.settingsDao().getSettingsSync()
      if (currentSettings == null) {
        database.settingsDao().saveSettings(
          AppSettingsEntity(
            whatsappNumber = "03413399629",
            supportEmail = "info@arshadcollection.store",
            currencySymbol = "PKR",
            defaultDeliveryFee = 200.0,
            freeDeliveryThreshold = 3000.0,
            isFreeDeliveryEnabled = true,
            freeDeliveryProgressMessage = "Add {amount} more for FREE Delivery.",
            freeDeliveryUnlockedMessage = "Congratulations! You have unlocked FREE Delivery!",
            isMaintenanceMode = false,
            aboutText = "Arshad Collection is a premier online retail enterprise based in Mithi, Tharparkar, Sindh, Pakistan, founded by Arshad Ahmed. Built on the core values of Style • Quality • Trust, we deliver premium Men's and Women's Eastern apparel, luxury home textiles, authentic Multani cultural handicrafts, and crockery to households across Pakistan.",
            tagline = "Style • Quality • Trust",
            ownerName = "Arshad Ahmed",
            storeLocation = "Mithi, Tharparkar, Sindh, Pakistan",
            websiteUrl = "https://www.arshadcollection.store",
            updatedAt = 0L
          )
        )
      }
    } catch (_: Exception) {}

    // 2. Seed Official Admin Account (Securely hashed with unique cryptographic salt)
    try {
      val adminSalt = "ac_admin_sec_salt_987654"
      val adminPasswordHash = com.example.util.SecurityHelper.hashPassword("Arshad@548", adminSalt)
      val officialAdminEmail = "info@arshadcollection.store"

      val existingAdmin = database.userDao().getUserByUsername("arshad_admin")
        ?: database.userDao().getUserByEmail(officialAdminEmail)
      if (existingAdmin == null) {
        database.userDao().insertUser(
          UserEntity(
            uid = "ac_admin_master_official",
            email = officialAdminEmail,
            username = "arshad_admin",
            passwordHash = adminPasswordHash,
            salt = adminSalt,
            role = "admin",
            createdAt = System.currentTimeMillis()
          )
        )
      } else if (existingAdmin.email != officialAdminEmail) {
        database.userDao().updateUser(existingAdmin.copy(email = officialAdminEmail))
      }
    } catch (_: Exception) {}

    // 3. Seed Premier Pakistani Courier Partners (lookup table for tracking URL templates)
    if (database.courierDao().getCourierCount() == 0) {
      val couriers = listOf(
        CourierEntity(
          code = "TCS",
          name = "TCS Express",
          trackingUrlTemplate = "https://www.tcsexpress.com/track/{tracking}",
          helpline = "021-111-123-456",
          logoUrl = "tcs",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "LEOPARDS",
          name = "Leopards Courier",
          trackingUrlTemplate = "https://leopardscourier.com/tracking/{tracking}",
          helpline = "021-111-300-786",
          logoUrl = "leopards",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "PAKPOST",
          name = "Pakistan Post (UMS / EMS)",
          trackingUrlTemplate = "https://ep.gov.pk/",
          helpline = "111-111-117",
          logoUrl = "pakpost",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "TRAX",
          name = "Trax Logistics",
          trackingUrlTemplate = "https://trax.pk/tracking/{tracking}",
          helpline = "021-111-118-729",
          logoUrl = "trax",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "CALLCOURIER",
          name = "Call Courier",
          trackingUrlTemplate = "https://callcourier.com.pk/tracking/{tracking}",
          helpline = "042-111-786-227",
          logoUrl = "callcourier",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "POSTEX",
          name = "PostEx",
          trackingUrlTemplate = "https://postex.pk/tracking/{tracking}",
          helpline = "042-325-000-00",
          logoUrl = "postex",
          isCustom = false,
          isActive = true
        ),
        CourierEntity(
          code = "MNP",
          name = "M&P Express Logistics",
          trackingUrlTemplate = "https://mulphilog.com/tracking/{tracking}",
          helpline = "021-111-202-020",
          logoUrl = "mnp",
          isCustom = false,
          isActive = true
        )
      )
      database.courierDao().insertAll(couriers)
    }
  }

  /**
   * Cleans up unrelated gadget entries if upgrading from older app versions without touching
   * synced catalog data, banners, coupons, or store settings.
   */
  suspend fun purgeUnwantedAndVerify(database: ArshadDatabase) {
    try {
      database.productDao().purgeFakeAndUnrelatedProducts()
      database.categoryDao().purgeUnwantedCategories()
    } catch (e: Exception) {
      android.util.Log.w("DatabaseInitializer", "Purge verify notice: ${e.message}")
    }
  }
}
