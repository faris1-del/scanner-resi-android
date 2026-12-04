package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingOrderDao {
    @Query("SELECT * FROM pending_orders WHERE trackingNumber = :trackingNumber AND status = 'PENDING' ORDER BY importedAt DESC")
    fun findPendingByTrackingNumber(trackingNumber: String): List<PendingOrderEntity>

    @Query("SELECT * FROM pending_orders WHERE marketplace = :marketplace AND orderId = :orderId LIMIT 1")
    fun findByMarketplaceAndOrderId(marketplace: String, orderId: String): PendingOrderEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOrder(order: PendingOrderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertLines(lines: List<PendingOrderLineEntity>)

    @Query("SELECT * FROM pending_order_lines WHERE orderKey = :orderKey ORDER BY lineKey")
    fun getLinesForOrder(orderKey: String): List<PendingOrderLineEntity>

    @Query("UPDATE pending_orders SET trackingNumber = :trackingNumber, importedAt = :importedAt, sourceFingerprint = :fingerprint WHERE orderKey = :orderKey AND status = 'PENDING'")
    fun refreshPendingOrder(orderKey: String, trackingNumber: String?, importedAt: Long, fingerprint: String)

    @Query("DELETE FROM pending_order_lines WHERE orderKey = :orderKey")
    fun deleteLinesForOrder(orderKey: String)

    @Query("UPDATE pending_orders SET status = 'SHIPPED' WHERE orderKey = :orderKey")
    fun markShipped(orderKey: String)
}
