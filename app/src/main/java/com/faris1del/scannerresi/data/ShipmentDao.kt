package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ShipmentDao {
    /** Returns -1 when this tracking number has already been recorded. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertIfNew(shipment: ShipmentEntity): Long

    @Query("SELECT trackingNumber FROM shipments")
    fun getAllTrackingNumbers(): List<String>

    @Query("SELECT trackingNumber FROM shipments WHERE shippedDate = :date ORDER BY scannedAt DESC")
    fun getTrackingNumbersForDate(date: String): List<String>

    @Query("UPDATE shipments SET marketplace = :marketplace, orderId = :orderId WHERE trackingNumber = :trackingNumber")
    fun updateMarketplaceForShipment(trackingNumber: String, marketplace: String, orderId: String?)

    @Query("SELECT COUNT(*) FROM shipments WHERE shippedDate = :date")
    fun countForDate(date: String): Int

    @Query("SELECT * FROM shipments WHERE trackingNumber = :trackingNumber LIMIT 1")
    fun findByTrackingNumber(trackingNumber: String): ShipmentEntity?

    @Query("SELECT * FROM shipments WHERE shippedDate = :date ORDER BY scannedAt DESC")
    fun getShipmentsForDate(date: String): List<ShipmentEntity>

    @Query("SELECT * FROM shipments ORDER BY scannedAt DESC")
    fun getAllShipments(): List<ShipmentEntity>

    @Query("SELECT COUNT(*) FROM shipments WHERE shippedDate LIKE :periodPattern")
    fun countForPeriod(periodPattern: String): Int

    @Query("""
        UPDATE pending_orders SET status = 'PENDING'
        WHERE status = 'SHIPPED' AND trackingNumber IN (
            SELECT trackingNumber FROM shipments WHERE shippedDate LIKE :periodPattern
        )
    """)
    fun reopenOrdersForPeriod(periodPattern: String): Int

    @Query("""
        DELETE FROM shipment_lines WHERE trackingNumber IN (
            SELECT trackingNumber FROM shipments WHERE shippedDate LIKE :periodPattern
        )
    """)
    fun deleteShipmentLinesForPeriod(periodPattern: String): Int

    @Query("DELETE FROM shipments WHERE shippedDate LIKE :periodPattern")
    fun deleteShipmentsForPeriod(periodPattern: String): Int
}
