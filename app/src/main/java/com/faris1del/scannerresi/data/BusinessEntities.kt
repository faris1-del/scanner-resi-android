package com.faris1del.scannerresi.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A tracking number is a globally unique proof of a shipment. */
@Entity(tableName = "shipments", indices = [Index(value = ["trackingNumber"], unique = true), Index(value = ["shippedDate"])])
data class ShipmentEntity(
    @PrimaryKey val trackingNumber: String,
    val shippedDate: String,
    val scannedAt: Long,
    val scanMode: String,
    val marketplace: String? = null,
    val orderId: String? = null
)

@Entity(tableName = "skus")
data class SkuEntity(
    @PrimaryKey val skuCode: String,
    val productName: String,
    val hpp: Long,
    val packingCost: Long,
    val targetNetProfit: Long,
    val targetNetMarginPercent: Double,
    @ColumnInfo(defaultValue = "0") val shopeeListingPrice: Long = 0L,
    @ColumnInfo(defaultValue = "0") val tiktokListingPrice: Long = 0L,
    val active: Boolean = true
)

@Entity(tableName = "marketplace_settings")
data class MarketplaceSettingsEntity(
    @PrimaryKey val marketplace: String,
    val pphPercent: Double = 0.0,
    val serviceFeePerShipment: Long = 0L,
    val affiliatePercent: Double = 0.0,
    val otherFeePercent: Double = 0.0,
    val updatedAt: Long
)

@Entity(tableName = "pending_orders", indices = [Index(value = ["marketplace", "orderId"], unique = true), Index(value = ["trackingNumber"])])
data class PendingOrderEntity(
    @PrimaryKey val orderKey: String,
    val marketplace: String,
    val orderId: String,
    val trackingNumber: String?,
    val status: String,
    val importedAt: Long,
    val sourceFingerprint: String
)

@Entity(tableName = "pending_order_lines", indices = [Index(value = ["orderKey"])])
data class PendingOrderLineEntity(
    @PrimaryKey val lineKey: String,
    val orderKey: String,
    val marketplaceSku: String?,
    val externalProductName: String,
    val primeSkuCode: String?,
    val quantity: Int,
    val listingPrice: Long
)

/** Financial inputs and deductions are immutable snapshots for historical reporting. */
@Entity(tableName = "shipment_lines", indices = [Index(value = ["trackingNumber"])])
data class ShipmentLineEntity(
    @PrimaryKey val lineKey: String,
    val trackingNumber: String,
    val skuCode: String?,
    val productName: String,
    val quantity: Int,
    val listingPriceSnapshot: Long,
    val hppSnapshot: Long,
    val packingCostSnapshot: Long,
    val pphPercentSnapshot: Double,
    @ColumnInfo(defaultValue = "0") val pphAmountSnapshot: Long = 0L,
    val serviceFeeAllocationSnapshot: Long,
    val affiliatePercentSnapshot: Double,
    @ColumnInfo(defaultValue = "0") val affiliateAmountSnapshot: Long = 0L,
    val otherFeePercentSnapshot: Double,
    @ColumnInfo(defaultValue = "0") val otherFeeAmountSnapshot: Long = 0L
)

@Entity(tableName = "import_batches", indices = [Index(value = ["marketplace", "fingerprint"], unique = true)])
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val marketplace: String,
    val fingerprint: String,
    val importedAt: Long,
    val insertedCount: Int,
    val updatedCount: Int,
    val skippedCount: Int
)


@Entity(tableName = "marketplace_sku_mappings", primaryKeys = ["marketplace", "externalKey"])
data class MarketplaceSkuMappingEntity(
    val marketplace: String,
    val externalKey: String,
    val primeSkuCode: String,
    val updatedAt: Long
)

data class UnmappedMarketplaceSku(
    val marketplace: String,
    val externalKey: String,
    val productName: String,
    val lineCount: Long
)

data class MappedMarketplaceSku(
    val marketplace: String,
    val externalKey: String,
    val primeSkuCode: String,
    val primeProductName: String
)

data class OrderOverview(
    val orderKey: String,
    val marketplace: String,
    val orderId: String,
    val trackingNumber: String?,
    val status: String,
    val importedAt: Long,
    val lineCount: Int,
    val units: Int,
    val unmappedLines: Int
)
