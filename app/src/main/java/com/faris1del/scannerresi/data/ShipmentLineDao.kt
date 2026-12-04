package com.faris1del.scannerresi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

data class MarketplaceFinanceSummary(
    val marketplace: String?,
    val shipmentCount: Int,
    val grossRevenue: Long,
    val netProfit: Long
)

data class SkuFinanceSummary(
    val skuCode: String?,
    val productName: String,
    val productUnits: Long,
    val shipmentCount: Int,
    val grossRevenue: Long,
    val netProfit: Long
)

data class FinanceTrendPoint(
    val periodKey: String,
    val grossRevenue: Long,
    val netProfit: Long,
    val productUnits: Long,
    val shipmentCount: Int
)

data class FinancePeriodSummary(
    val shipmentCount: Int,
    val financialShipmentCount: Int,
    val productUnits: Long,
    val grossRevenue: Long,
    val pphTotal: Long,
    val serviceFeeTotal: Long,
    val affiliateTotal: Long,
    val otherFeeTotal: Long,
    val netRevenue: Long,
    val hppTotal: Long,
    val packingTotal: Long,
    val netProfit: Long
)

@Dao
interface ShipmentLineDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSnapshots(lines: List<ShipmentLineEntity>): List<Long>

    @Query("SELECT * FROM shipment_lines WHERE trackingNumber = :trackingNumber ORDER BY lineKey")
    fun getLinesForShipment(trackingNumber: String): List<ShipmentLineEntity>

    @Query("SELECT * FROM shipment_lines ORDER BY trackingNumber, lineKey")
    fun getAllLines(): List<ShipmentLineEntity>

    @Query("SELECT COUNT(*) FROM shipment_lines WHERE trackingNumber = :trackingNumber")
    fun countForShipment(trackingNumber: String): Int

    @Query("""
        SELECT
          COUNT(DISTINCT s.trackingNumber) AS shipmentCount,
          COUNT(DISTINCT l.trackingNumber) AS financialShipmentCount,
          COALESCE(SUM(l.quantity), 0) AS productUnits,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.pphAmountSnapshot), 0) AS pphTotal,
          COALESCE(SUM(l.serviceFeeAllocationSnapshot), 0) AS serviceFeeTotal,
          COALESCE(SUM(l.affiliateAmountSnapshot), 0) AS affiliateTotal,
          COALESCE(SUM(l.otherFeeAmountSnapshot), 0) AS otherFeeTotal,
          COALESCE(SUM(
            l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot
            - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot
            - l.otherFeeAmountSnapshot
          ), 0) AS netRevenue,
          COALESCE(SUM(l.hppSnapshot * l.quantity), 0) AS hppTotal,
          COALESCE(SUM(l.packingCostSnapshot * l.quantity), 0) AS packingTotal,
          COALESCE(SUM(
            l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot
            - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot
            - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity
            - l.packingCostSnapshot * l.quantity
          ), 0) AS netProfit
        FROM shipments s
        LEFT JOIN shipment_lines l ON l.trackingNumber = s.trackingNumber
        WHERE s.shippedDate LIKE :periodPattern
    """)
    fun getPeriodSummary(periodPattern: String): FinancePeriodSummary

    @Query("""
        SELECT
          COUNT(DISTINCT s.trackingNumber) AS shipmentCount,
          COUNT(DISTINCT l.trackingNumber) AS financialShipmentCount,
          COALESCE(SUM(l.quantity), 0) AS productUnits,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.pphAmountSnapshot), 0) AS pphTotal,
          COALESCE(SUM(l.serviceFeeAllocationSnapshot), 0) AS serviceFeeTotal,
          COALESCE(SUM(l.affiliateAmountSnapshot), 0) AS affiliateTotal,
          COALESCE(SUM(l.otherFeeAmountSnapshot), 0) AS otherFeeTotal,
          COALESCE(SUM(
            l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot
            - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot
            - l.otherFeeAmountSnapshot
          ), 0) AS netRevenue,
          COALESCE(SUM(l.hppSnapshot * l.quantity), 0) AS hppTotal,
          COALESCE(SUM(l.packingCostSnapshot * l.quantity), 0) AS packingTotal,
          COALESCE(SUM(
            l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot
            - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot
            - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity
            - l.packingCostSnapshot * l.quantity
          ), 0) AS netProfit
        FROM shipments s
        LEFT JOIN shipment_lines l ON l.trackingNumber = s.trackingNumber
        WHERE s.shippedDate LIKE :periodPattern
    """)
    fun getPreviousPeriodSummary(periodPattern: String): FinancePeriodSummary
    @Query("""
        SELECT s.marketplace AS marketplace,
          COUNT(DISTINCT s.trackingNumber) AS shipmentCount,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity - l.packingCostSnapshot * l.quantity), 0) AS netProfit
        FROM shipments s
        LEFT JOIN shipment_lines l ON l.trackingNumber = s.trackingNumber
        WHERE s.shippedDate LIKE :periodPattern
        GROUP BY s.marketplace
        ORDER BY grossRevenue DESC
    """)
    fun getMarketplaceSummary(periodPattern: String): List<MarketplaceFinanceSummary>


    @Query("""
        SELECT l.skuCode AS skuCode,
          l.productName AS productName,
          COALESCE(SUM(l.quantity), 0) AS productUnits,
          COUNT(DISTINCT l.trackingNumber) AS shipmentCount,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity - l.packingCostSnapshot * l.quantity), 0) AS netProfit
        FROM shipment_lines l
        INNER JOIN shipments s ON s.trackingNumber = l.trackingNumber
        WHERE s.shippedDate LIKE :periodPattern
        GROUP BY l.skuCode, l.productName
        ORDER BY netProfit DESC, grossRevenue DESC
        LIMIT 50
    """)
    fun getSkuPerformance(periodPattern: String): List<SkuFinanceSummary>

    @Query("""
        SELECT substr(s.shippedDate, 1, 10) AS periodKey,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity - l.packingCostSnapshot * l.quantity), 0) AS netProfit,
          COALESCE(SUM(l.quantity), 0) AS productUnits,
          COUNT(DISTINCT s.trackingNumber) AS shipmentCount
        FROM shipments s
        LEFT JOIN shipment_lines l ON l.trackingNumber = s.trackingNumber
        WHERE substr(s.shippedDate, 1, 10) BETWEEN :startDate AND :endDate
        GROUP BY substr(s.shippedDate, 1, 10)
        ORDER BY periodKey ASC
    """)
    fun getDailyTrend(startDate: String, endDate: String): List<FinanceTrendPoint>

    @Query("""
        SELECT substr(s.shippedDate, 1, 7) AS periodKey,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity), 0) AS grossRevenue,
          COALESCE(SUM(l.listingPriceSnapshot * l.quantity
            - l.pphAmountSnapshot - l.serviceFeeAllocationSnapshot
            - l.affiliateAmountSnapshot - l.otherFeeAmountSnapshot
            - l.hppSnapshot * l.quantity - l.packingCostSnapshot * l.quantity), 0) AS netProfit,
          COALESCE(SUM(l.quantity), 0) AS productUnits,
          COUNT(DISTINCT s.trackingNumber) AS shipmentCount
        FROM shipments s
        LEFT JOIN shipment_lines l ON l.trackingNumber = s.trackingNumber
        WHERE substr(s.shippedDate, 1, 7) BETWEEN :startMonth AND :endMonth
        GROUP BY substr(s.shippedDate, 1, 7)
        ORDER BY periodKey ASC
    """)
    fun getMonthlyTrend(startMonth: String, endMonth: String): List<FinanceTrendPoint>

}
