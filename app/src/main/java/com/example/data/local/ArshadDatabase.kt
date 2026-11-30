package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
  entities = [
    ProductEntity::class,
    CategoryEntity::class,
    CartItemEntity::class,
    WishlistItemEntity::class,
    OrderEntity::class,
    ReviewEntity::class,
    CouponEntity::class,
    BannerEntity::class,
    NotificationEntity::class,
    AppSettingsEntity::class,
    UserEntity::class,
    ReturnExchangeEntity::class,
    AccountDeletionEntity::class,
    PasswordResetEntity::class,
    SavedAddressEntity::class,
    ProductAlertEntity::class,
    CourierEntity::class,
    FlashSaleEntity::class
  ],
  version = 15,
  exportSchema = false
)
@TypeConverters(Converters::class)
abstract class ArshadDatabase : RoomDatabase() {
  abstract fun productDao(): ProductDao
  abstract fun categoryDao(): CategoryDao
  abstract fun cartDao(): CartDao
  abstract fun wishlistDao(): WishlistDao
  abstract fun orderDao(): OrderDao
  abstract fun courierDao(): CourierDao
  abstract fun reviewDao(): ReviewDao
  abstract fun couponDao(): CouponDao
  abstract fun bannerDao(): BannerDao
  abstract fun notificationDao(): NotificationDao
  abstract fun settingsDao(): SettingsDao
  abstract fun userDao(): UserDao
  abstract fun returnExchangeDao(): ReturnExchangeDao
  abstract fun accountDeletionDao(): AccountDeletionDao
  abstract fun passwordResetDao(): PasswordResetDao
  abstract fun savedAddressDao(): SavedAddressDao
  abstract fun productAlertDao(): ProductAlertDao
  abstract fun flashSaleDao(): FlashSaleDao

  companion object {
    @Volatile
    private var INSTANCE: ArshadDatabase? = null

    val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE orders ADD COLUMN orderSource TEXT NOT NULL DEFAULT 'Android App'")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN storeLocation TEXT NOT NULL DEFAULT 'Mithi, Tharparkar, Sindh, Pakistan'")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN websiteUrl TEXT NOT NULL DEFAULT 'https://www.arshadcollection.store'")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE notifications ADD COLUMN imageUrl TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE notifications ADD COLUMN actionLink TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE notifications ADD COLUMN deliveryStatus TEXT NOT NULL DEFAULT 'DELIVERED'")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE notifications ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE notifications ADD COLUMN dedupKey TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE orders ADD COLUMN trackingUrl TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `flash_sales` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `remoteId` TEXT NOT NULL DEFAULT '',
              `title` TEXT NOT NULL DEFAULT 'Flash Sale',
              `startTimeMs` INTEGER NOT NULL,
              `endTimeMs` INTEGER NOT NULL,
              `isManuallyActive` INTEGER NOT NULL DEFAULT 1,
              `itemsJson` TEXT NOT NULL DEFAULT '[]',
              `createdAt` INTEGER NOT NULL,
              `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
          )
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN isFreeDeliveryEnabled INTEGER NOT NULL DEFAULT 1")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN freeDeliveryProgressMessage TEXT NOT NULL DEFAULT 'Add {amount} more for FREE Delivery.'")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN freeDeliveryUnlockedMessage TEXT NOT NULL DEFAULT 'Congratulations! You have unlocked FREE Delivery!'")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE app_settings ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
      override fun migrate(db: SupportSQLiteDatabase) {
        try {
          db.execSQL("ALTER TABLE banners ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE banners ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        } catch (_: Exception) {}
        try {
          db.execSQL("ALTER TABLE banners ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        } catch (_: Exception) {}
      }
    }

    val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
      override fun migrate(db: SupportSQLiteDatabase) {
        val alterStatements = listOf(
          "ALTER TABLE app_settings ADD COLUMN isCodEnabled INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE app_settings ADD COLUMN isBankTransferEnabled INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE app_settings ADD COLUMN isJazzCashEnabled INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE app_settings ADD COLUMN isEasyPaisaEnabled INTEGER NOT NULL DEFAULT 1",
          "ALTER TABLE app_settings ADD COLUMN bankName TEXT NOT NULL DEFAULT 'Meezan Bank / HBL / UBL'",
          "ALTER TABLE app_settings ADD COLUMN bankAccountTitle TEXT NOT NULL DEFAULT 'Arshad Collection'",
          "ALTER TABLE app_settings ADD COLUMN bankAccountNumber TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE app_settings ADD COLUMN bankIban TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE app_settings ADD COLUMN jazzCashNumber TEXT NOT NULL DEFAULT '0341-3399629'",
          "ALTER TABLE app_settings ADD COLUMN jazzCashAccountTitle TEXT NOT NULL DEFAULT 'Arshad Collection'",
          "ALTER TABLE app_settings ADD COLUMN easyPaisaNumber TEXT NOT NULL DEFAULT '0341-3399629'",
          "ALTER TABLE app_settings ADD COLUMN easyPaisaAccountTitle TEXT NOT NULL DEFAULT 'Arshad Collection'",
          "ALTER TABLE app_settings ADD COLUMN paymentInstructions TEXT NOT NULL DEFAULT 'WhatsApp payment screenshot for instant verification.'",
          "ALTER TABLE reviews ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE return_exchange_requests ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''",
          "ALTER TABLE account_deletion_requests ADD COLUMN remoteId TEXT NOT NULL DEFAULT ''"
        )
        alterStatements.forEach { sql ->
          try {
            db.execSQL(sql)
          } catch (_: Exception) {}
        }
      }
    }

    fun getDatabase(context: Context, scope: CoroutineScope = CoroutineScope(Dispatchers.IO)): ArshadDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          ArshadDatabase::class.java,
          "arshad_collection_db"
        )
          .addMigrations(
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15
          )
          .fallbackToDestructiveMigration()
          .addCallback(object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
              super.onCreate(db)
              scope.launch {
                INSTANCE?.let { database ->
                  DatabaseInitializer.seedDatabase(database)
                }
              }
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
              super.onOpen(db)
              scope.launch {
                INSTANCE?.let { database ->
                  DatabaseInitializer.purgeUnwantedAndVerify(database)
                }
              }
            }
          })
          .build()
        INSTANCE = instance
        instance
      }
    }
  }
}
