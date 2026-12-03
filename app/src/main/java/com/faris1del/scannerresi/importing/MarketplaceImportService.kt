package com.faris1del.scannerresi.importing

import com.faris1del.scannerresi.data.ImportBatchEntity
import com.faris1del.scannerresi.data.PendingOrderEntity
import com.faris1del.scannerresi.data.PendingOrderLineEntity
import com.faris1del.scannerresi.data.PrimeDatabase
import java.io.ByteArrayInputStream
import java.security.MessageDigest

data class ImportSummary(
    val insertedOrders: Int,
    val refreshedOrders: Int,
    val skippedRows: Int,
    val invalidRows: Int,
    val duplicateFile: Boolean,
    val errors: List<String>
)

class MarketplaceImportService(private val database: PrimeDatabase) {
    fun importShopee(bytes: ByteArray): ImportSummary {
        require(bytes.isNotEmpty()) { "File Excel kosong." }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val marketplace = "SHOPEE"
        if (database.importBatchDao().find(marketplace, fingerprint) != null) {
            return ImportSummary(0, 0, 0, 0, true, emptyList())
        }

        val table = XlsxWorkbookReader.read(ByteArrayInputStream(bytes))
        val missing = ShopeeOrderRowMapper.validateHeaders(table.headers)
        require(missing.isEmpty()) { "Format Shopee tidak cocok. Kolom yang belum ada: ${missing.joinToString()}" }
        require(table.rows.isNotEmpty()) { "File hanya berisi header; belum ada baris pesanan untuk diimpor." }

        val valid = mutableListOf<ImportedMarketplaceLine>()
        var skipped = 0
        var invalid = 0
        val errors = mutableListOf<String>()
        table.rows.forEachIndexed { index, row ->
            when (val result = ShopeeOrderRowMapper.map(row)) {
                is RowMappingResult.Success -> valid += result.line
                is RowMappingResult.Skipped -> skipped++
                is RowMappingResult.Invalid -> {
                    invalid++
                    if (errors.size < 8) errors += "Baris ${index + 2}: ${result.reason}"
                }
            }
        }
        require(valid.isNotEmpty()) {
            "Tidak ada baris pesanan valid. ${errors.firstOrNull().orEmpty()}"
        }

        val grouped = valid.groupBy { it.orderId }
        var inserted = 0
        var refreshed = 0
        val importedAt = System.currentTimeMillis()
        database.runInTransaction {
            val orders = database.pendingOrderDao()
            grouped.forEach { (orderId, lines) ->
                val trackingNumbers = lines.mapNotNull { it.trackingNumber }.distinct()
                if (trackingNumbers.size > 1) {
                    invalid++
                    if (errors.size < 8) errors += "Pesanan $orderId memiliki lebih dari satu nomor resi."
                    return@forEach
                }
                val tracking = trackingNumbers.firstOrNull()
                val orderKey = "$marketplace:$orderId"
                val existing = orders.findByMarketplaceAndOrderId(marketplace, orderId)
                if (existing?.status == "SHIPPED") {
                    skipped++
                    return@forEach
                }
                val newOrder = PendingOrderEntity(
                    orderKey = orderKey,
                    marketplace = marketplace,
                    orderId = orderId,
                    trackingNumber = tracking,
                    status = "PENDING",
                    importedAt = importedAt,
                    sourceFingerprint = fingerprint
                )
                if (existing == null) {
                    orders.insertOrder(newOrder)
                    inserted++
                } else {
                    orders.refreshPendingOrder(orderKey, tracking, importedAt, fingerprint)
                    refreshed++
                }
                val previousMappings = existing?.let { orders.getLinesForOrder(orderKey) }.orEmpty()
                    .associateBy { it.marketplaceSku.orEmpty() + "|" + it.externalProductName }
                orders.deleteLinesForOrder(orderKey)
                orders.insertLines(lines.mapIndexed { index, line ->
                    val mappingKey = line.marketplaceSku.orEmpty() + "|" + line.productName
                    PendingOrderLineEntity(
                        lineKey = "$orderKey:$index",
                        orderKey = orderKey,
                        marketplaceSku = line.marketplaceSku,
                        externalProductName = line.productName,
                        primeSkuCode = previousMappings[mappingKey]?.primeSkuCode,
                        quantity = line.quantity,
                        listingPrice = line.listingPrice
                    )
                })
            }
            database.importBatchDao().insert(
                ImportBatchEntity(
                    marketplace = marketplace,
                    fingerprint = fingerprint,
                    importedAt = importedAt,
                    insertedCount = inserted,
                    updatedCount = refreshed,
                    skippedCount = skipped + invalid
                )
            )
        }
        return ImportSummary(inserted, refreshed, skipped, invalid, false, errors)
    }
}
