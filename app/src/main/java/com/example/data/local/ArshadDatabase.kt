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
    CourierEntity::class
  ],
  version = 9,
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

    fun getDatabase(context: Context, scope: CoroutineScope = CoroutineScope(Dispatchers.IO)): ArshadDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance = Room.databaseBuilder(
          context.applicationContext,
          ArshadDatabase::class.java,
          "arshad_collection_db"
        )
          .addMigrations(MIGRATION_7_8, MIGRATION_8_9)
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
