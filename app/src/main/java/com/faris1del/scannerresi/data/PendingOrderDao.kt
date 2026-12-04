package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Query

@Dao
interface PendingOrderDao {
    @Query("SELECT * FROM pending_orders WHERE trackingNumber = :trackingNumber AND status = 'PENDING' ORDER BY importedAt DESC")
    fun findPendingByTrackingNumber(trackingNumber: String): List<PendingOrderEntity>

    @Query("SELECT * FROM pending_order_lines WHERE orderKey = :orderKey ORDER BY lineKey")
    fun getLinesForOrder(orderKey: String): List<PendingOrderLineEntity>

    @Query("UPDATE pending_orders SET status = 'SHIPPED' WHERE orderKey = :orderKey")
    fun markShipped(orderKey: String)
}
