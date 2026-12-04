package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingOrderDao {
    @Query("SELECT * FROM pending_orders WHERE trackingNumber = :trackingNumber AND status = 'PENDING' ORDER BY importedAt DESC")
    fun findPendingByTrackingNumber(trackingNumber: String): List<PendingOrderEntity>

    @Query("SELECT * FROM pending_order_lines WHERE orderKey = :orderKey ORDER BY lineKey")
    fun getLinesForOrder(orderKey: String): List<PendingOrderLineEntity>

    @Query("SELECT * FROM pending_orders WHERE marketplace = :marketplace AND orderId = :orderId LIMIT 1")
    fun findByMarketplaceOrder(marketplace: String, orderId: String): PendingOrderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOrder(order: PendingOrderEntity): Long

    @Query("UPDATE pending_orders SET trackingNumber = :trackingNumber, status = :status, importedAt = :importedAt, sourceFingerprint = :fingerprint WHERE orderKey = :orderKey")
    fun updatePendingOrder(orderKey: String, trackingNumber: String?, status: String, importedAt: Long, fingerprint: String)

    @Query("DELETE FROM pending_order_lines WHERE orderKey = :orderKey")
    fun deleteLinesForOrder(orderKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertLines(lines: List<PendingOrderLineEntity>)

    @Query("UPDATE pending_orders SET status = 'SHIPPED' WHERE orderKey = :orderKey")
    fun markShipped(orderKey: String)

    @Query("""
        SELECT p.orderKey AS orderKey, p.marketplace AS marketplace, p.orderId AS orderId,
               p.trackingNumber AS trackingNumber, p.status AS status, p.importedAt AS importedAt,
               COUNT(l.lineKey) AS lineCount, COALESCE(SUM(l.quantity), 0) AS units,
               COALESCE(SUM(CASE WHEN l.primeSkuCode IS NULL OR TRIM(l.primeSkuCode) = '' THEN 1 ELSE 0 END), 0) AS unmappedLines
        FROM pending_orders p
        LEFT JOIN pending_order_lines l ON l.orderKey = p.orderKey
        WHERE (:status = 'ALL' OR p.status = :status)
        GROUP BY p.orderKey
        ORDER BY p.importedAt DESC
    """)
    fun getOrderOverview(status: String): List<OrderOverview>
}
