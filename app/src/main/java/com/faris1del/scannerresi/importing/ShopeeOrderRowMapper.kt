package com.faris1del.scannerresi.importing

/**
 * Maps one row from Shopee's "Order.shipping" export into the app's import model.
 *
 * XLSX cell extraction is intentionally kept separate so the mapper can be unit-tested
 * without Android or workbook dependencies. Header matching is exact after trimming;
 * missing required columns fail with a useful message instead of silently importing
 * incorrect order data.
 */
data class ImportedMarketplaceLine(
    val marketplace: String,
    val orderId: String,
    val trackingNumber: String?,
    val orderStatus: String,
    val marketplaceSku: String?,
    val productName: String,
    val quantity: Int,
    val listingPrice: Long
)

sealed class RowMappingResult {
    data class Success(val line: ImportedMarketplaceLine) : RowMappingResult()
    data class Skipped(val reason: String) : RowMappingResult()
    data class Invalid(val reason: String) : RowMappingResult()
}

object ShopeeOrderRowMapper {
    private const val MARKETPLACE = "SHOPEE"

    private val requiredHeaders = listOf(
        "No. Pesanan",
        "Status Pesanan",
        "No. Resi",
        "Nama Produk",
        "Jumlah",
        "Harga Setelah Diskon"
    )

    fun validateHeaders(headers: Collection<String>): List<String> {
        val normalized = headers.map { it.trim() }.toSet()
        return requiredHeaders.filterNot { it in normalized }
    }

    fun map(row: Map<String, String>): RowMappingResult {
        fun value(header: String) = row.entries
            .firstOrNull { it.key.trim() == header }
            ?.value
            ?.trim()
            .orEmpty()

        val missing = validateHeaders(row.keys)
        if (missing.isNotEmpty()) {
            return RowMappingResult.Invalid("Kolom wajib tidak ditemukan: ${missing.joinToString()}")
        }

        val orderId = value("No. Pesanan")
        val productName = value("Nama Produk")
        val status = value("Status Pesanan")
        val tracking = value("No. Resi").takeIf { it.isNotBlank() }
        if (orderId.isBlank()) return RowMappingResult.Invalid("No. Pesanan kosong.")
        if (productName.isBlank()) return RowMappingResult.Invalid("Nama Produk kosong untuk pesanan $orderId.")
        if (status.isBlank()) return RowMappingResult.Invalid("Status Pesanan kosong untuk pesanan $orderId.")

        // Only orders still in the shipment workflow are candidates for pending import.
        if (status !in setOf("Perlu Dikirim", "Perlu dikirim", "Sedang Dikirim", "Telah Dikirim")) {
            return RowMappingResult.Skipped("Status '$status' tidak termasuk alur pengiriman.")
        }

        val quantity = value("Jumlah").toIntOrNull()
            ?: return RowMappingResult.Invalid("Jumlah tidak valid untuk pesanan $orderId.")
        if (quantity <= 0) return RowMappingResult.Invalid("Jumlah harus lebih dari nol untuk pesanan $orderId.")

        val price = parseRupiah(value("Harga Setelah Diskon"))
            ?: return RowMappingResult.Invalid("Harga Setelah Diskon tidak valid untuk pesanan $orderId.")
        if (price < 0L) return RowMappingResult.Invalid("Harga tidak boleh negatif untuk pesanan $orderId.")

        return RowMappingResult.Success(
            ImportedMarketplaceLine(
                marketplace = MARKETPLACE,
                orderId = orderId,
                trackingNumber = tracking,
                orderStatus = status,
                marketplaceSku = value("SKU Induk").takeIf { it.isNotBlank() },
                productName = productName,
                quantity = quantity,
                listingPrice = price
            )
        )
    }

    /**
     * Shopee exports rupiah values as e.g. "16.500" or "330.000".
     * Remove thousands separators; decimals are not used in this export.
     */
    private fun parseRupiah(raw: String): Long? {
        val cleaned = raw.trim()
            .replace("Rp", "", ignoreCase = true)
            .replace(" ", "")
            .replace(".", "")
            .replace(",", "")
        if (cleaned.isBlank()) return null
        return cleaned.toLongOrNull()
    }
}
