package com.faris1del.scannerresi.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ShipmentEntity::class,
        SkuEntity::class,
        MarketplaceSettingsEntity::class,
        PendingOrderEntity::class,
        PendingOrderLineEntity::class,
        ShipmentLineEntity::class,
        ImportBatchEntity::class,
        MarketplaceSkuMappingEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class PrimeDatabase : RoomDatabase() {
    abstract fun shipmentDao(): ShipmentDao
    abstract fun skuDao(): SkuDao
    abstract fun marketplaceSettingsDao(): MarketplaceSettingsDao
    abstract fun shipmentLineDao(): ShipmentLineDao
    abstract fun pendingOrderDao(): PendingOrderDao
    abstract fun marketplaceSkuMappingDao(): MarketplaceSkuMappingDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE skus ADD COLUMN shopeeListingPrice INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE skus ADD COLUMN tiktokListingPrice INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shipment_lines ADD COLUMN pphAmountSnapshot INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shipment_lines ADD COLUMN affiliateAmountSnapshot INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shipment_lines ADD COLUMN otherFeeAmountSnapshot INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS marketplace_sku_mappings (
                        marketplace TEXT NOT NULL,
                        externalKey TEXT NOT NULL,
                        primeSkuCode TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(marketplace, externalKey)
                    )
                """.trimIndent())
            }
        }

        @Volatile private var INSTANCE: PrimeDatabase? = null

        fun getInstance(context: Context): PrimeDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrimeDatabase::class.java,
                    "prime_business.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
            }
    }
}
