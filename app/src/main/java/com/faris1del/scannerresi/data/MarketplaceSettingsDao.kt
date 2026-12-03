package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface MarketplaceSettingsDao {
    @Query("SELECT * FROM marketplace_settings WHERE marketplace = :marketplace LIMIT 1")
    fun get(marketplace: String): MarketplaceSettingsEntity?

    @Query("SELECT * FROM marketplace_settings ORDER BY marketplace")
    fun getAll(): List<MarketplaceSettingsEntity>

    @Upsert
    fun save(settings: MarketplaceSettingsEntity)
}
