package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface SkuDao {
    @Query("SELECT * FROM skus ORDER BY active DESC, productName COLLATE NOCASE ASC")
    fun getAll(): List<SkuEntity>

    @Query("SELECT * FROM skus WHERE active = 1 ORDER BY productName COLLATE NOCASE ASC")
    fun getActive(): List<SkuEntity>

    @Query("SELECT * FROM skus WHERE skuCode = :skuCode LIMIT 1")
    fun findByCode(skuCode: String): SkuEntity?

    @Query("SELECT * FROM skus WHERE productName = :productName COLLATE NOCASE LIMIT 1")
    fun findByName(productName: String): SkuEntity?

    @Upsert
    fun save(sku: SkuEntity)

    @Query("UPDATE skus SET active = 0 WHERE skuCode = :skuCode")
    fun deactivate(skuCode: String)

    @Query("DELETE FROM skus WHERE skuCode = :skuCode")
    fun delete(skuCode: String)
}
