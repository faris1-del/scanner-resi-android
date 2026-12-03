package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ShipmentLineDao {
    /** Immutable transaction snapshots: never replace an existing financial line. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSnapshots(lines: List<ShipmentLineEntity>): List<Long>

    @Query("SELECT * FROM shipment_lines WHERE trackingNumber = :trackingNumber ORDER BY lineKey")
    fun getLinesForShipment(trackingNumber: String): List<ShipmentLineEntity>

    @Query("SELECT * FROM shipment_lines ORDER BY trackingNumber, lineKey")
    fun getAllLines(): List<ShipmentLineEntity>

    @Query("SELECT COUNT(*) FROM shipment_lines WHERE trackingNumber = :trackingNumber")
    fun countForShipment(trackingNumber: String): Int
}
