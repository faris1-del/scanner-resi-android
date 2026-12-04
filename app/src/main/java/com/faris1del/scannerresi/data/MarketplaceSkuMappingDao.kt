package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface MarketplaceSkuMappingDao {
    @Query("SELECT * FROM marketplace_sku_mappings WHERE marketplace = :marketplace AND externalKey = :externalKey LIMIT 1")
    fun find(marketplace: String, externalKey: String): MarketplaceSkuMappingEntity?

    @Upsert
    fun save(mapping: MarketplaceSkuMappingEntity)

    @Query("""
        SELECT p.marketplace AS marketplace,
               COALESCE(NULLIF(l.marketplaceSku, ''), l.externalProductName) AS externalKey,
               l.externalProductName AS productName,
               COUNT(*) AS lineCount
        FROM pending_order_lines l
        INNER JOIN pending_orders p ON p.orderKey = l.orderKey
        WHERE l.primeSkuCode IS NULL AND p.status = 'PENDING'
        GROUP BY p.marketplace, externalKey, l.externalProductName
        ORDER BY p.marketplace, l.externalProductName COLLATE NOCASE
    """)
    fun getUnmappedCandidates(): List<UnmappedMarketplaceSku>

    @Query("""
        SELECT m.marketplace AS marketplace, m.externalKey AS externalKey,
               m.primeSkuCode AS primeSkuCode,
               COALESCE(s.productName, 'SKU PRIME tidak ditemukan') AS primeProductName
        FROM marketplace_sku_mappings m
        LEFT JOIN skus s ON s.skuCode = m.primeSkuCode
        ORDER BY m.marketplace, m.externalKey COLLATE NOCASE
    """)
    fun getAllMappings(): List<MappedMarketplaceSku>

    @Query("""
        UPDATE pending_order_lines
        SET primeSkuCode = :primeSkuCode
        WHERE lineKey IN (
            SELECT l.lineKey FROM pending_order_lines l
            INNER JOIN pending_orders p ON p.orderKey = l.orderKey
            WHERE p.marketplace = :marketplace
              AND p.status = 'PENDING'
              AND COALESCE(NULLIF(l.marketplaceSku, ''), l.externalProductName) = :externalKey
        )
    """)
    fun applyToPendingLines(marketplace: String, externalKey: String, primeSkuCode: String): Int
}
