package com.faris1del.scannerresi.finance

import com.faris1del.scannerresi.data.PrimeDatabase
import java.util.concurrent.Callable

sealed class ShipmentFinanceStatus(val message: String) {
    object Recorded : ShipmentFinanceStatus("Transaksi keuangan berhasil dibuat.")
    object AlreadyRecorded : ShipmentFinanceStatus("Transaksi keuangan untuk resi ini sudah ada.")
    object OrderNotFound : ShipmentFinanceStatus("Resi tersimpan; data pesanan marketplace belum ditemukan.")
    object AmbiguousOrder : ShipmentFinanceStatus("Resi terhubung ke beberapa marketplace; transaksi ditahan untuk pemeriksaan.")
    object EmptyOrder : ShipmentFinanceStatus("Pesanan ditemukan, tetapi detail SKU kosong.")
    object UnmappedSku : ShipmentFinanceStatus("Pesanan ditemukan, tetapi ada SKU yang belum dipetakan ke SKU PRIME.")
    object SettingsMissing : ShipmentFinanceStatus("Pengaturan marketplace belum tersedia; transaksi keuangan ditahan.")
}

/**
 * Creates one immutable financial transaction per scanned tracking number.
 * Multiple marketplace orders sharing a tracking number are combined, so the
 * flat service fee is charged once for the whole shipment.
 */
class ShipmentFinancialProcessor(private val database: PrimeDatabase) {
    fun process(trackingNumber: String): ShipmentFinanceStatus =
        database.runInTransaction(Callable {
            if (database.shipmentLineDao().countForShipment(trackingNumber) > 0) {
                return@Callable ShipmentFinanceStatus.AlreadyRecorded
            }

            val orders = database.pendingOrderDao().findPendingByTrackingNumber(trackingNumber)
            if (orders.isEmpty()) return@Callable ShipmentFinanceStatus.OrderNotFound

            val marketplaces = orders.map { it.marketplace.trim().uppercase() }.distinct()
            if (marketplaces.size != 1) return@Callable ShipmentFinanceStatus.AmbiguousOrder
            val marketplace = marketplaces.single()
            val settingsKey = if (marketplace == "TOKOPEDIA") "TIKTOK_SHOP" else marketplace
            val settings = database.marketplaceSettingsDao().get(settingsKey)
                ?: return@Callable ShipmentFinanceStatus.SettingsMissing

            val importedLines = orders.flatMap { order ->
                database.pendingOrderDao().getLinesForOrder(order.orderKey).map { order.orderKey to it }
            }
            if (importedLines.isEmpty()) return@Callable ShipmentFinanceStatus.EmptyOrder

            val mapped = importedLines.map { (orderKey, imported) ->
                val skuCode = imported.primeSkuCode?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@Callable ShipmentFinanceStatus.UnmappedSku
                val sku = database.skuDao().findByCode(skuCode)
                    ?: return@Callable ShipmentFinanceStatus.UnmappedSku
                val configuredPrice = when (marketplace) {
                    "SHOPEE" -> sku.shopeeListingPrice
                    "TIKTOK_SHOP", "TOKOPEDIA" -> sku.tiktokListingPrice
                    else -> 0L
                }
                val listingPrice = if (configuredPrice > 0L) configuredPrice else imported.listingPrice
                FinancialLineInput(
                    lineKey = "$orderKey:${imported.lineKey}",
                    skuCode = sku.skuCode,
                    productName = sku.productName,
                    quantity = imported.quantity,
                    listingPrice = listingPrice,
                    hpp = sku.hpp,
                    packingCostPerUnit = sku.packingCost
                )
            }

            val result = FinancialCalculator.calculate(trackingNumber, mapped, settings)
            val inserted = database.shipmentLineDao().insertSnapshots(result.lines.map { it.snapshot })
            if (inserted.size != result.lines.size || inserted.any { it < 0L }) {
                throw IllegalStateException("Snapshot transaksi tidak tersimpan lengkap.")
            }
            val orderIds = orders.map { it.orderId }.distinct()
            database.shipmentDao().updateMarketplaceForShipment(
                trackingNumber = trackingNumber,
                marketplace = marketplace,
                orderId = orderIds.singleOrNull()
            )
            orders.forEach { database.pendingOrderDao().markShipped(it.orderKey) }
            ShipmentFinanceStatus.Recorded
        })
}
