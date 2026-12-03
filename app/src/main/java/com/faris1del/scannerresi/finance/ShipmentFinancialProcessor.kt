package com.faris1del.scannerresi.finance

import com.faris1del.scannerresi.data.PrimeDatabase
import java.util.concurrent.Callable

sealed class ShipmentFinanceStatus(val message: String) {
    object Recorded : ShipmentFinanceStatus("Transaksi keuangan berhasil dibuat.")
    object AlreadyRecorded : ShipmentFinanceStatus("Transaksi keuangan untuk resi ini sudah ada.")
    object OrderNotFound : ShipmentFinanceStatus("Resi tersimpan; data pesanan marketplace belum ditemukan.")
    object AmbiguousOrder : ShipmentFinanceStatus("Ada lebih dari satu pesanan dengan resi ini; transaksi ditahan agar tidak salah hitung.")
    object EmptyOrder : ShipmentFinanceStatus("Pesanan ditemukan, tetapi detail SKU kosong.")
    object UnmappedSku : ShipmentFinanceStatus("Pesanan ditemukan, tetapi ada SKU yang belum dipetakan ke SKU PRIME.")
    object SettingsMissing : ShipmentFinanceStatus("Pengaturan marketplace belum tersedia; transaksi keuangan ditahan.")
}

/**
 * Converts an already-persisted scanned shipment into immutable financial snapshots.
 * The operation is transactional and idempotent: it never overwrites existing lines.
 */
class ShipmentFinancialProcessor(private val database: PrimeDatabase) {
    fun process(trackingNumber: String): ShipmentFinanceStatus =
        database.runInTransaction(Callable {
            val existing = database.shipmentLineDao().countForShipment(trackingNumber)
            if (existing > 0) return@Callable ShipmentFinanceStatus.AlreadyRecorded

            val orders = database.pendingOrderDao().findPendingByTrackingNumber(trackingNumber)
            if (orders.isEmpty()) return@Callable ShipmentFinanceStatus.OrderNotFound
            if (orders.size > 1) return@Callable ShipmentFinanceStatus.AmbiguousOrder

            val order = orders.single()
            val importedLines = database.pendingOrderDao().getLinesForOrder(order.orderKey)
            if (importedLines.isEmpty()) return@Callable ShipmentFinanceStatus.EmptyOrder

            val marketplace = order.marketplace.trim().uppercase()
            val settings = database.marketplaceSettingsDao().get(marketplace)
                ?: return@Callable ShipmentFinanceStatus.SettingsMissing

            val mapped = importedLines.map { imported ->
                val skuCode = imported.primeSkuCode?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@Callable ShipmentFinanceStatus.UnmappedSku
                val sku = database.skuDao().findByCode(skuCode)
                    ?: return@Callable ShipmentFinanceStatus.UnmappedSku
                val configuredPrice = when (marketplace) {
                    "SHOPEE" -> sku.shopeeListingPrice
                    "TIKTOK_SHOP" -> sku.tiktokListingPrice
                    else -> 0L
                }
                val listingPrice = if (configuredPrice > 0L) configuredPrice else imported.listingPrice
                FinancialLineInput(
                    lineKey = "${order.orderKey}:${imported.lineKey}",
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
            database.pendingOrderDao().markShipped(order.orderKey)
            ShipmentFinanceStatus.Recorded
        })
}
