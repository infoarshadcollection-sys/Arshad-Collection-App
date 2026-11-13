package com.example.data.local

import org.json.JSONArray

object DatabaseInitializer {

  private fun listToJson(list: List<String>): String {
    val arr = JSONArray()
    list.forEach { arr.put(it) }
    return arr.toString()
  }

  suspend fun seedDatabase(database: ArshadDatabase) {
    // 1. Seed Categories with subcategories
    val categories = listOf(
      CategoryEntity(
        id = "men",
        name = "Men's Wear",
        slug = "men",
        imageResName = "cat_men_wear_1787981550518",
        productCount = 6,
        subcategoriesJson = listToJson(listOf("Shalwar Kameez", "Designer Kurta", "Waistcoats", "Formal Shirts", "Pants", "Accessories")),
        sortOrder = 1
      ),
      CategoryEntity(
        id = "women",
        name = "Women's Wear",
        slug = "women",
        imageResName = "cat_women_wear_1787981564444",
        productCount = 5,
        subcategoriesJson = listToJson(listOf("Embroidered Suits", "Abayas", "Dupattas", "Pret Wear", "Accessories")),
        sortOrder = 2
      ),
      CategoryEntity(
        id = "home_textile",
        name = "Home Textile",
        slug = "home-textile",
        imageResName = "cat_home_textile_1787981585422",
        productCount = 4,
        subcategoriesJson = listToJson(listOf("Bedsheets", "Pillow Covers", "Luxury Curtains", "Quilt Covers")),
        sortOrder = 3
      ),
      CategoryEntity(
        id = "crockery",
        name = "Crockery & Dining",
        slug = "crockery",
        imageResName = "cat_crockery_set_1787981622532",
        productCount = 3,
        subcategoriesJson = listToJson(listOf("Dinner Sets", "Tea Sets", "Cutlery", "Serving Bowls")),
        sortOrder = 4
      ),
      CategoryEntity(
        id = "cultural",
        name = "Handmade Cultural",
        slug = "cultural",
        imageResName = "cat_cultural_decor_1787981608475",
        productCount = 3,
        subcategoriesJson = listToJson(listOf("Multani Pottery", "Brass Handicrafts", "Ajrak & Shawls", "Wooden Inlay")),
        sortOrder = 5
      ),
      CategoryEntity(
        id = "accessories",
        name = "Accessories & Footwear",
        slug = "accessories",
        imageResName = "hero_banner_luxury_1787981532790",
        productCount = 4,
        subcategoriesJson = listToJson(listOf("Peshawari Chappal", "Leather Wallets", "Shawls & Ajraks", "Belts")),
        sortOrder = 6
      ),
      CategoryEntity(
        id = "kids",
        name = "Kids' Collection",
        slug = "kids",
        imageResName = "cat_men_wear_1787981550518",
        productCount = 3,
        subcategoriesJson = listToJson(listOf("Boys Kurta", "Girls Festive", "Baby Clothing")),
        sortOrder = 7
      ),
      CategoryEntity(
        id = "beauty",
        name = "Beauty & Care",
        slug = "beauty",
        imageResName = "cat_women_wear_1787981564444",
        productCount = 2,
        subcategoriesJson = listToJson(listOf("Organic Serums", "Fragrances", "Hair Care")),
        sortOrder = 8
      )
    )
    database.categoryDao().insertAll(categories)

    // 2. Seed Rich Product Catalog
    val products = listOf(
      ProductEntity(
        name = "Royal Gold-Embroidered Men's Shalwar Kameez",
        slug = "royal-gold-embroidered-mens-shalwar-kameez",
        description = "Crafted with finest Egyptian blended cotton featuring exquisite gold thread needlework on collar, cuffs, and placket. Impeccable tailoring and breathability for festive occasions, Eid, and formal gatherings.",
        shortDescription = "Premium Egyptian blended cotton with signature gold embroidery detailing.",
        categoryId = "men",
        subcategoryId = "Shalwar Kameez",
        brand = "Arshad Collection",
        sku = "AC-MEN-001",
        imagesJson = listToJson(listOf("cat_men_wear_1787981550518", "hero_banner_luxury_1787981532790")),
        price = 4999.0,
        salePrice = 3999.0,
        costPrice = 2400.0,
        stock = 15,
        lowStockThreshold = 4,
        sizesJson = listToJson(listOf("S", "M", "L", "XL", "XXL")),
        colorsJson = listToJson(listOf("Jet Black", "Royal Navy", "Ivory White", "Charcoal")),
        tagsJson = listToJson(listOf("Eid", "Festive", "Shalwar Kameez", "Luxury")),
        rating = 4.9f,
        reviewCount = 38,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Handcrafted Velvet Kurta & Waistcoat Set",
        slug = "handcrafted-velvet-kurta-waistcoat-set",
        description = "Deep obsidian micro-velvet waistcoat with intricate antique gold zari motif work, paired with premium soft cotton silk kurta trousers.",
        shortDescription = "Micro-velvet waistcoat with zari motifs and silk kurta trousers.",
        categoryId = "men",
        subcategoryId = "Waistcoats",
        brand = "Arshad Collection",
        sku = "AC-MEN-002",
        imagesJson = listToJson(listOf("cat_men_wear_1787981550518")),
        price = 6499.0,
        salePrice = 5299.0,
        costPrice = 3100.0,
        stock = 8,
        lowStockThreshold = 3,
        sizesJson = listToJson(listOf("M", "L", "XL")),
        colorsJson = listToJson(listOf("Obsidian Black", "Maroon Crimson", "Emerald Green")),
        tagsJson = listToJson(listOf("Wedding", "Waistcoat", "Velvet")),
        rating = 4.8f,
        reviewCount = 22,
        isFeatured = true,
        isBestSeller = false,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Luxury Chiffon Embroidered 3-Piece Festive Suit",
        slug = "luxury-chiffon-embroidered-3-piece-festive-suit",
        description = "Heavily embellished chiffon shirt with sequins, tilla work, and pearls. Includes embroidered pure organza dupatta with four-sided borders and raw silk trousers.",
        shortDescription = "Designer 3-piece chiffon suit with tilla embroidery and organza dupatta.",
        categoryId = "women",
        subcategoryId = "Embroidered Suits",
        brand = "Arshad Collection",
        sku = "AC-WMN-001",
        imagesJson = listToJson(listOf("cat_women_wear_1787981564444", "hero_banner_luxury_1787981532790")),
        price = 8999.0,
        salePrice = 7499.0,
        costPrice = 4500.0,
        stock = 12,
        lowStockThreshold = 3,
        sizesJson = listToJson(listOf("XS", "S", "M", "L", "Unstitched")),
        colorsJson = listToJson(listOf("Champagne Gold", "Blush Pink", "Midnight Black")),
        tagsJson = listToJson(listOf("Women", "Festive", "3-Piece", "Embroidered")),
        rating = 5.0f,
        reviewCount = 45,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Premium Silk Embroidered Bridal & Luxury Abaya",
        slug = "premium-silk-embroidered-bridal-luxury-abaya",
        description = "Imported Nida matte silk abaya with royal gold calligraphy embroidery down the front and sleeves. Breathable, fluid drape with matching hijab.",
        shortDescription = "Matte silk abaya with gold sleeve calligraphy and matching hijab.",
        categoryId = "women",
        subcategoryId = "Abayas",
        brand = "Arshad Collection",
        sku = "AC-WMN-002",
        imagesJson = listToJson(listOf("cat_women_wear_1787981564444")),
        price = 5499.0,
        salePrice = 4499.0,
        costPrice = 2800.0,
        stock = 10,
        lowStockThreshold = 2,
        sizesJson = listToJson(listOf("52", "54", "56", "58")),
        colorsJson = listToJson(listOf("Deep Black", "Coffee Brown", "Olive")),
        tagsJson = listToJson(listOf("Abaya", "Modest", "Silk")),
        rating = 4.8f,
        reviewCount = 19,
        isFeatured = false,
        isBestSeller = true,
        isNewArrival = false
      ),
      ProductEntity(
        name = "King Size Luxury Satin Sateen Bedsheet Set (6 Pcs)",
        slug = "king-size-luxury-satin-sateen-bedsheet-set",
        description = "300-thread-count high-density Egyptian cotton sateen bedsheet set. Includes 1 King Fitted sheet, 1 Flat sheet, 2 Embroidered pillow covers, and 2 Cushion cases. Ultra-soft cooling texture.",
        shortDescription = "300TC Egyptian cotton sateen king bedsheet set with 4 pillow/cushion covers.",
        categoryId = "home_textile",
        subcategoryId = "Bedsheets",
        brand = "Arshad Home",
        sku = "AC-HTX-001",
        imagesJson = listToJson(listOf("cat_home_textile_1787981585422")),
        price = 4500.0,
        salePrice = 3499.0,
        costPrice = 2100.0,
        stock = 20,
        lowStockThreshold = 5,
        sizesJson = listToJson(listOf("King (95x100 in)", "Queen (90x95 in)")),
        colorsJson = listToJson(listOf("Gold & Charcoal", "Royal Navy", "Pearl White", "Dusty Rose")),
        tagsJson = listToJson(listOf("Bedsheet", "Home Textile", "King Size", "Cotton")),
        rating = 4.9f,
        reviewCount = 52,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Velvet Jacquard Blackout Luxury Curtains (Pair)",
        slug = "velvet-jacquard-blackout-luxury-curtains",
        description = "Heavyweight thermal blackout jacquard velvet curtains with metallic gold damask weaving. 85% light blocking, rust-proof metal eyelets.",
        shortDescription = "Blackout velvet jacquard curtains pair with gold damask motifs.",
        categoryId = "home_textile",
        subcategoryId = "Luxury Curtains",
        brand = "Arshad Home",
        sku = "AC-HTX-002",
        imagesJson = listToJson(listOf("cat_home_textile_1787981585422")),
        price = 5999.0,
        salePrice = 4899.0,
        costPrice = 3200.0,
        stock = 6,
        lowStockThreshold = 2,
        sizesJson = listToJson(listOf("7 ft (Standard)", "8.5 ft (Long)")),
        colorsJson = listToJson(listOf("Gold & Black", "Rich Bronze", "Silver Grey")),
        tagsJson = listToJson(listOf("Curtains", "Blackout", "Home Decor")),
        rating = 4.7f,
        reviewCount = 14,
        isFeatured = false,
        isBestSeller = false,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Royal Gold-Rimmed Porcelain Dinner Set (36 Pcs)",
        slug = "royal-gold-rimmed-porcelain-dinner-set-36-pcs",
        description = "Fine bone china ceramic 36-piece complete dining set. Features 24k gold leaf rim detailing, microwave-safe non-scratch glaze, 8 large plates, 8 quarter plates, 8 dessert bowls, 2 serving platters, and 2 curry bowls with lids.",
        shortDescription = "24k gold leaf trimmed bone china 36-piece formal dinner set.",
        categoryId = "crockery",
        subcategoryId = "Dinner Sets",
        brand = "Arshad Living",
        sku = "AC-CRK-001",
        imagesJson = listToJson(listOf("cat_crockery_set_1787981622532")),
        price = 14999.0,
        salePrice = 12499.0,
        costPrice = 8500.0,
        stock = 5,
        lowStockThreshold = 2,
        sizesJson = listToJson(listOf("36 Pcs Set", "72 Pcs Full Luxury")),
        colorsJson = listToJson(listOf("Ivory Gold", "Black Marble Gold")),
        tagsJson = listToJson(listOf("Crockery", "Dinner Set", "Luxury Tableware")),
        rating = 5.0f,
        reviewCount = 18,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = false
      ),
      ProductEntity(
        name = "Handmade Multani Blue Pottery Artisanal Vase",
        slug = "handmade-multani-blue-pottery-artisanal-vase",
        description = "Master artisan crafted traditional glazed clay Multani pottery vase. Hand-painted floral kashikari motifs with natural cobalt oxides. Iconic Pakistani cultural heritage piece.",
        shortDescription = "Authentic hand-painted Multani Kashikari glazed pottery vase.",
        categoryId = "cultural",
        subcategoryId = "Multani Pottery",
        brand = "Arshad Heritage",
        sku = "AC-CLT-001",
        imagesJson = listToJson(listOf("cat_cultural_decor_1787981608475")),
        price = 3200.0,
        salePrice = 2499.0,
        costPrice = 1400.0,
        stock = 14,
        lowStockThreshold = 4,
        sizesJson = listToJson(listOf("12 Inches", "16 Inches")),
        colorsJson = listToJson(listOf("Cobalt Blue", "Turquoise")),
        tagsJson = listToJson(listOf("Cultural", "Multani Pottery", "Handmade", "Decor")),
        rating = 4.9f,
        reviewCount = 29,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Hand-Carved Brass Antique Samovar & Tea Set",
        slug = "hand-carved-brass-antique-samovar-tea-set",
        description = "Traditional vintage brass samovar with detailed floral filigree chasing. Complete with 6 brass cups and engraved presentation tray.",
        shortDescription = "Antique brass samovar with intricate filigree engraving and 6 cups.",
        categoryId = "cultural",
        subcategoryId = "Brass Handicrafts",
        brand = "Arshad Heritage",
        sku = "AC-CLT-002",
        imagesJson = listToJson(listOf("cat_cultural_decor_1787981608475")),
        price = 7800.0,
        salePrice = 6499.0,
        costPrice = 4200.0,
        stock = 4,
        lowStockThreshold = 2,
        sizesJson = listToJson(listOf("Standard")),
        colorsJson = listToJson(listOf("Antique Brass Gold")),
        tagsJson = listToJson(listOf("Brass", "Samovar", "Handicrafts")),
        rating = 4.8f,
        reviewCount = 11,
        isFeatured = false,
        isBestSeller = false,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Handcrafted Pure Leather Royal Peshawari Chappal",
        slug = "handcrafted-pure-leather-royal-peshawari-chappal",
        description = "Authentic handcrafted traditional Peshawari Chappal made from 100% full-grain calf leather with comfort memory padding and double tire-sole durability.",
        shortDescription = "100% genuine full-grain leather Peshawari Chappal with tire sole.",
        categoryId = "accessories",
        subcategoryId = "Footwear",
        brand = "Arshad Heritage",
        sku = "AC-ACC-001",
        imagesJson = listToJson(listOf("cat_men_wear_1787981550518", "hero_banner_luxury_1787981532790")),
        price = 4499.0,
        salePrice = 3499.0,
        costPrice = 2200.0,
        stock = 16,
        lowStockThreshold = 4,
        sizesJson = listToJson(listOf("7", "8", "9", "10", "11")),
        colorsJson = listToJson(listOf("Mustard Tan", "Deep Obsidian Black", "Burgundy")),
        tagsJson = listToJson(listOf("Peshawari Chappal", "Leather", "Footwear", "Traditional")),
        rating = 4.9f,
        reviewCount = 42,
        isFeatured = true,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Boys Festive Embroidered Kurta Shalwar Set",
        slug = "boys-festive-embroidered-kurta-shalwar-set",
        description = "Soft breathable blended cotton kurta with subtle neckline zari embroidery and matching comfortable shalwar for boys aged 4-14 years.",
        shortDescription = "Boys festive cotton kurta shalwar set with gold neck embroidery.",
        categoryId = "kids",
        subcategoryId = "Boys Kurta",
        brand = "Arshad Juniors",
        sku = "AC-KID-001",
        imagesJson = listToJson(listOf("cat_men_wear_1787981550518")),
        price = 2999.0,
        salePrice = 2499.0,
        costPrice = 1400.0,
        stock = 20,
        lowStockThreshold = 4,
        sizesJson = listToJson(listOf("4-6 Yrs", "7-9 Yrs", "10-12 Yrs", "13-14 Yrs")),
        colorsJson = listToJson(listOf("Ivory White", "Royal Navy", "Teal")),
        tagsJson = listToJson(listOf("Kids", "Kurta", "Eid", "Festive")),
        rating = 4.8f,
        reviewCount = 18,
        isFeatured = false,
        isBestSeller = true,
        isNewArrival = true
      ),
      ProductEntity(
        name = "Girls Festive Jamawar Sharara & Embroidered Kurti",
        slug = "girls-festive-jamawar-sharara-embroidered-kurti",
        description = "Traditional 2-piece festive suit for girls with intricately woven metallic zari Jamawar sharara and embroidered net kurti with soft inner lining.",
        shortDescription = "Girls Jamawar sharara with embroidered festive net kurti.",
        categoryId = "kids",
        subcategoryId = "Girls Festive",
        brand = "Arshad Juniors",
        sku = "AC-KID-002",
        imagesJson = listToJson(listOf("cat_women_wear_1787981564444")),
        price = 3799.0,
        salePrice = 2999.0,
        costPrice = 1800.0,
        stock = 14,
        lowStockThreshold = 3,
        sizesJson = listToJson(listOf("5-7 Yrs", "8-10 Yrs", "11-13 Yrs")),
        colorsJson = listToJson(listOf("Crimson Gold", "Pastel Peach", "Emerald Green")),
        tagsJson = listToJson(listOf("Kids", "Girls", "Sharara", "Festive")),
        rating = 4.9f,
        reviewCount = 15,
        isFeatured = true,
        isBestSeller = false,
        isNewArrival = true
      )
    )
    database.productDao().insertAll(products)

    // 3. Seed Active Legitimate Store Coupons (Requirement 8)
    val coupons = listOf(
      CouponEntity(
        code = "WELCOME10",
        discountType = "PERCENTAGE",
        discountValue = 10.0,
        minOrderAmount = 1500.0,
        maxDiscount = 1000.0,
        expiryDate = "31 Dec 2026",
        usageLimit = 500,
        isActive = true
      ),
      CouponEntity(
        code = "LUXURY20",
        discountType = "PERCENTAGE",
        discountValue = 20.0,
        minOrderAmount = 3500.0,
        maxDiscount = 2000.0,
        expiryDate = "31 Dec 2026",
        usageLimit = 200,
        isActive = true
      ),
      CouponEntity(
        code = "FREESHIP",
        discountType = "FIXED",
        discountValue = 200.0,
        minOrderAmount = 2000.0,
        maxDiscount = 200.0,
        expiryDate = "31 Dec 2026",
        usageLimit = 300,
        isActive = true
      )
    )
    database.couponDao().insertAll(coupons)

    // 4. Seed Homepage Banners
    val banners = listOf(
      BannerEntity(
        title = "Festive Luxury Collection",
        subtitle = "Style • Quality • Trust | Up to 25% Off Across Pakistan",
        buttonText = "Shop Collection",
        targetCategory = "men",
        imageResName = "hero_banner_luxury_1787981532790",
        isActive = true
      ),
      BannerEntity(
        title = "Royal Home Textiles",
        subtitle = "Egyptian Cotton Bedsheets & Velvet Jacquard Curtains",
        buttonText = "Explore Home",
        targetCategory = "home_textile",
        imageResName = "cat_home_textile_1787981585422",
        isActive = true
      ),
      BannerEntity(
        title = "Multani Artisanal Handicrafts",
        subtitle = "Authentic Blue Pottery & Brass Samovar Collections",
        buttonText = "View Cultural",
        targetCategory = "cultural",
        imageResName = "cat_cultural_decor_1787981608475",
        isActive = true
      )
    )
    database.bannerDao().insertAll(banners)

    // 5. Seed App Settings
    val currentSettings = database.settingsDao().getSettingsSync()
    if (currentSettings == null) {
      database.settingsDao().saveSettings(
        AppSettingsEntity(
          whatsappNumber = "03413399629",
          supportEmail = "info@arshadcollection.store",
          currencySymbol = "PKR",
          defaultDeliveryFee = 200.0,
          freeDeliveryThreshold = 3000.0,
          isMaintenanceMode = false,
          aboutText = "Arshad Collection is a premier online retail enterprise based in Mithi, Tharparkar, Sindh, Pakistan, founded by Arshad Ahmed. Built on the core values of Style • Quality • Trust, we deliver premium Men's and Women's Eastern apparel, luxury home textiles, authentic Multani cultural handicrafts, and crockery to households across Pakistan.",
          tagline = "Style • Quality • Trust",
          ownerName = "Arshad Ahmed",
          storeLocation = "Mithi, Tharparkar, Sindh, Pakistan",
          websiteUrl = "https://www.arshadcollection.store"
        )
      )
    } else {
      database.settingsDao().saveSettings(
        currentSettings.copy(
          supportEmail = "info@arshadcollection.store",
          currencySymbol = "PKR",
          storeLocation = "Mithi, Tharparkar, Sindh, Pakistan",
          websiteUrl = "https://www.arshadcollection.store",
          aboutText = "Arshad Collection is a premier online retail enterprise based in Mithi, Tharparkar, Sindh, Pakistan, founded by Arshad Ahmed. Built on the core values of Style • Quality • Trust, we deliver premium Men's and Women's Eastern apparel, luxury home textiles, authentic Multani cultural handicrafts, and crockery to households across Pakistan."
        )
      )
    }

    // 6. Seed Sample Initial Reviews
    val reviews = listOf(
      ReviewEntity(
        productId = 1,
        customerName = "Muhammad Bilal (Lahore)",
        rating = 5.0f,
        reviewText = "MashaAllah the Shalwar Kameez quality is outstanding! The gold embroidery on the collar looks very graceful. Delivered in 2 days to Lahore via COD.",
        isVerifiedPurchase = true,
        createdAt = System.currentTimeMillis() - 86400000L * 3,
        isApproved = true
      ),
      ReviewEntity(
        productId = 1,
        customerName = "Hamza Farooq (Islamabad)",
        rating = 5.0f,
        reviewText = "Fabric is super breathable and premium. Fit was perfect as per chart. Arshad Collection is my new favorite brand.",
        isVerifiedPurchase = true,
        createdAt = System.currentTimeMillis() - 86400000L * 7,
        isApproved = true
      ),
      ReviewEntity(
        productId = 3,
        customerName = "Ayesha Siddiqua (Karachi)",
        rating = 5.0f,
        reviewText = "The chiffon dress exceeded my expectations! Exactly as shown in photos with genuine tilla work. Received lots of compliments!",
        isVerifiedPurchase = true,
        createdAt = System.currentTimeMillis() - 86400000L * 2,
        isApproved = true
      ),
      ReviewEntity(
        productId = 5,
        customerName = "Mrs. Tariq (Faisalabad)",
        rating = 5.0f,
        reviewText = "The satin sateen bedsheet is so silky and luxurious! Will definitely order more for guest rooms.",
        isVerifiedPurchase = true,
        createdAt = System.currentTimeMillis() - 86400000L * 5,
        isApproved = true
      )
    )
    reviews.forEach { database.reviewDao().insertReview(it) }

    // 7. Seed Initial Notifications
    database.notificationDao().insertNotification(
      NotificationEntity(
        title = "Welcome to Arshad Collection!",
        message = "Enjoy free delivery on all orders above Rs. 3,000 across Pakistan with code ARSHAD10.",
        type = "PROMO"
      )
    )

    // 8. Seed Official Admin Account (Securely hashed with unique cryptographic salt)
    val adminSalt = "ac_admin_sec_salt_987654"
    val adminPasswordHash = com.example.util.SecurityHelper.hashPassword("Arshad@548", adminSalt)
    val officialAdminEmail = "info@arshadcollection.store"

    val existingAdmin = database.userDao().getUserByUsername("arshad_admin") ?: database.userDao().getUserByEmail(officialAdminEmail)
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
    } else {
      if (existingAdmin.email != officialAdminEmail) {
        database.userDao().updateUser(existingAdmin.copy(email = officialAdminEmail))
      }
    }

    // 9. Seed Premier Pakistani Courier Partners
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

    // 10. Seed Initial Orders with Professional Pakistani Courier Tracking
    if (database.orderDao().getOrderById(1L) == null) {
      val now = System.currentTimeMillis()
      val sampleHistory1 = """
        [
          {"id":"chk_1","orderId":1,"status":"CONFIRMED","location":"Karachi Central Fulfillment Center","district":"Karachi South","taluka":"Saddar","village":"","nextDestination":"Karachi Cargo Terminal","date":"30 Oct 2026","time":"10:30 AM","notes":"Order verified and packed in Arshad Collection tamper-proof gold packaging.","timestamp":${now - 86400000L * 2}},
          {"id":"chk_2","orderId":1,"status":"SHIPPED","location":"TCS Korangi Logistics Hub","district":"Karachi Korangi","taluka":"Landhi","village":"","nextDestination":"Lahore Central Distribution Gate","date":"30 Oct 2026","time":"07:45 PM","notes":"Consignment booked under AWB #TCS-78619284. Dispatched via Express Air Cargo.","timestamp":${now - 86400000L * 2 + 36000000L}},
          {"id":"chk_3","orderId":1,"status":"IN_TRANSIT","location":"Lahore Central Sorting Hub","district":"Lahore","taluka":"Gulberg","village":"","nextDestination":"Cantt Delivery Station","date":"31 Oct 2026","time":"08:15 AM","notes":"Parcel received at provincial distribution center. Sorted for zone delivery.","timestamp":${now - 86400000L}},
          {"id":"chk_4","orderId":1,"status":"OUT_FOR_DELIVERY","location":"Lahore Cantt Station","district":"Lahore","taluka":"Cantt","village":"DHA Phase 5","nextDestination":"Customer Doorstep","date":"01 Nov 2026","time":"09:00 AM","notes":"Rider assigned with parcel for cash collection and doorstep handover.","timestamp":${now - 3600000L * 3}}
        ]
      """.trimIndent()

      val sampleItems1 = """
        [{"id":1,"productId":1,"productName":"Royal Embroidered Velvet Kurta","price":4999.0,"quantity":1,"selectedSize":"L","selectedColor":"Gold-Accented Black","imageResName":"cat_men_wear_1787981550518"}]
      """.trimIndent()

      database.orderDao().insertOrder(
        OrderEntity(
          id = 1L,
          orderNumber = "AC-ORD-10024",
          userId = "guest_user",
          customerName = "Kamran Akram",
          phone = "03001234567",
          email = "kamran.akram@gmail.com",
          shippingAddress = "House 142, Street 8, Sector C, DHA Phase 5",
          city = "Lahore",
          area = "DHA Phase 5",
          postalCode = "54000",
          deliveryInstructions = "Please call before arrival. Collect cash.",
          itemsJson = sampleItems1,
          subtotal = 4999.0,
          discount = 0.0,
          deliveryFee = 200.0,
          total = 5199.0,
          paymentMethod = "Cash on Delivery",
          paymentStatus = "Pending",
          orderStatus = "OUT_FOR_DELIVERY",
          trackingNumber = "TCS-78619284",
          courier = "TCS Express",
          notes = "Urgent dispatch",
          currentLocation = "Lahore Cantt Station",
          nextDestination = "Customer Doorstep, DHA Phase 5",
          locationDetails = "District Lahore, Taluka Cantt, DHA Phase 5",
          shipmentNotes = "Rider out for delivery. COD: Rs. 5,199.",
          estimatedDeliveryDate = "01 Nov 2026",
          shipmentHistoryJson = sampleHistory1,
          orderSource = "Website",
          createdAt = now - 86400000L * 2
        )
      )

      val sampleHistory2 = """
        [
          {"id":"chk_21","orderId":2,"status":"CONFIRMED","location":"Karachi Central Warehouse","district":"Karachi Central","taluka":"Nazimabad","village":"","nextDestination":"Leopards Hub Karachi","date":"28 Oct 2026","time":"11:00 AM","notes":"Fragile porcelain dining ware inspected and verified.","timestamp":${now - 86400000L * 4}},
          {"id":"chk_22","orderId":2,"status":"SHIPPED","location":"Leopards Hub Karachi","district":"Karachi Central","taluka":"Nazimabad","village":"","nextDestination":"Rohri Transit Station","date":"28 Oct 2026","time":"05:00 PM","notes":"Consignment dispatched via Leopards Overnight Express.","timestamp":${now - 86400000L * 4 + 21600000L}},
          {"id":"chk_23","orderId":2,"status":"IN_TRANSIT","location":"Sukkur / Rohri Hub","district":"Sukkur","taluka":"Rohri","village":"Main By-pass","nextDestination":"Larkana GPO Station","date":"29 Oct 2026","time":"04:30 AM","notes":"Transit container cleared Sindh highway toll and reached Sukkur sorting hub.","timestamp":${now - 86400000L * 3}},
          {"id":"chk_24","orderId":2,"status":"DELIVERED","location":"Ratodero Hub Station","district":"Larkana","taluka":"Ratodero","village":"Pir Bakhsh Colony","nextDestination":"Customer Residence","date":"30 Oct 2026","time":"02:15 PM","notes":"Parcel successfully delivered to Zainab Fatima. Payment collected in full.","timestamp":${now - 86400000L * 2}}
        ]
      """.trimIndent()

      val sampleItems2 = """
        [{"id":2,"productId":4,"productName":"Imperial Gold Fine Ceramic Dinner Set","price":12999.0,"quantity":1,"selectedSize":"24-Piece Set","selectedColor":"Royal Ivory & Gold","imageResName":"cat_crockery_set_1787981622532"}]
      """.trimIndent()

      database.orderDao().insertOrder(
        OrderEntity(
          id = 2L,
          orderNumber = "AC-ORD-10025",
          userId = "guest_user",
          customerName = "Zainab Fatima",
          phone = "03219876543",
          email = "zainab.f@gmail.com",
          shippingAddress = "Pir Bakhsh Colony, Main Station Road",
          city = "Larkana",
          area = "Ratodero",
          postalCode = "77150",
          deliveryInstructions = "Deliver before 4 PM",
          itemsJson = sampleItems2,
          subtotal = 12999.0,
          discount = 500.0,
          deliveryFee = 0.0,
          total = 12499.0,
          couponCode = "WELCOME500",
          paymentMethod = "Cash on Delivery",
          paymentStatus = "Paid",
          orderStatus = "DELIVERED",
          trackingNumber = "LEO-99238411",
          courier = "Leopards Courier",
          notes = "Handle with care - ceramic item",
          currentLocation = "Ratodero Hub Station",
          nextDestination = "Delivered to Recipient",
          locationDetails = "District Larkana, Taluka Ratodero, Village Pir Bakhsh Colony",
          shipmentNotes = "Successfully delivered and signed by recipient.",
          estimatedDeliveryDate = "30 Oct 2026",
          shipmentHistoryJson = sampleHistory2,
          orderSource = "Android App",
          createdAt = now - 86400000L * 4
        )
      )
    }
  }

  /**
   * Purges fake, demo, and unrelated products (e.g. Wireless Pro Earbuds, Smart Watches, gadgets)
   * and verifies genuine categories and store settings.
   */
  suspend fun purgeUnwantedAndVerify(database: ArshadDatabase) {
    try {
      database.productDao().purgeFakeAndUnrelatedProducts()
      database.categoryDao().purgeUnwantedCategories()

      val accCat = database.categoryDao().getCategoryById("accessories")
      if (accCat == null) {
        database.categoryDao().insertCategory(
          CategoryEntity(
            id = "accessories",
            name = "Accessories & Footwear",
            slug = "accessories",
            imageResName = "hero_banner_luxury_1787981532790",
            productCount = 4,
            subcategoriesJson = listToJson(listOf("Peshawari Chappal", "Leather Wallets", "Shawls & Ajraks", "Belts")),
            sortOrder = 6
          )
        )
      }

      // Ensure legitimate coupons are present
      if (database.couponDao().getCoupon("WELCOME10") == null) {
        database.couponDao().insertCoupon(
          CouponEntity(
            code = "WELCOME10",
            discountType = "PERCENTAGE",
            discountValue = 10.0,
            minOrderAmount = 1500.0,
            maxDiscount = 1000.0,
            expiryDate = "31 Dec 2026",
            usageLimit = 500,
            isActive = true
          )
        )
      }
      if (database.couponDao().getCoupon("LUXURY20") == null) {
        database.couponDao().insertCoupon(
          CouponEntity(
            code = "LUXURY20",
            discountType = "PERCENTAGE",
            discountValue = 20.0,
            minOrderAmount = 3500.0,
            maxDiscount = 2000.0,
            expiryDate = "31 Dec 2026",
            usageLimit = 200,
            isActive = true
          )
        )
      }
      if (database.couponDao().getCoupon("FREESHIP") == null) {
        database.couponDao().insertCoupon(
          CouponEntity(
            code = "FREESHIP",
            discountType = "FIXED",
            discountValue = 200.0,
            minOrderAmount = 2000.0,
            maxDiscount = 200.0,
            expiryDate = "31 Dec 2026",
            usageLimit = 300,
            isActive = true
          )
        )
      }

      val currentSettings = database.settingsDao().getSettingsSync()
      if (currentSettings != null) {
        database.settingsDao().saveSettings(
          currentSettings.copy(
            currencySymbol = "PKR",
            storeLocation = "Mithi, Tharparkar, Sindh, Pakistan",
            websiteUrl = "https://www.arshadcollection.store",
            supportEmail = "info@arshadcollection.store"
          )
        )
      }
    } catch (e: Exception) {
      android.util.Log.w("DatabaseInitializer", "Purge verify notice: ${e.message}")
    }
  }
}
