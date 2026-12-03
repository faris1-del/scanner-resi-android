package com.faris1del.scannerresi.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ShipmentEntity::class,
        SkuEntity::class,
        MarketplaceSettingsEntity::class,
        PendingOrderEntity::class,
        PendingOrderLineEntity::class,
        ShipmentLineEntity::class,
        ImportBatchEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PrimeDatabase : RoomDatabase() {
    abstract fun shipmentDao(): ShipmentDao

    companion object {
        @Volatile private var INSTANCE: PrimeDatabase? = null

        fun getInstance(context: Context): PrimeDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PrimeDatabase::class.java,
                    "prime_business.db"
                ).build().also { INSTANCE = it }
            }
    }
}
