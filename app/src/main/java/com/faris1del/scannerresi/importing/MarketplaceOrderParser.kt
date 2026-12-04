package com.faris1del.scannerresi.importing

/** One parser for the observed TikTok Shop and Tokopedia OrderSKUList export layout. */
object MarketplaceOrderParser {
    enum class Format { SHOPEE, TIKTOK_TOKOPEDIA }

    fun detect(headers: Collection<String>): Format? = when {
        "No. Pesanan" in headers.map { it.trim() } -> Format.SHOPEE
        "Order ID" in headers.map { it.trim() } -> Format.TIKTOK_TOKOPEDIA
        else -> null
    }

    fun validateHeaders(headers: Collection<String>): List<String> {
        val normalized = headers.map { it.trim() }.toSet()
        val required = when (detect(headers)) {
            Format.SHOPEE -> listOf("No. Pesanan", "Status Pesanan", "No. Resi", "Nama Produk", "Jumlah", "Harga Setelah Diskon")
            Format.TIKTOK_TOKOPEDIA -> listOf("Order ID", "Order Status", "Product Name", "Quantity", "Tracking ID", "SKU Unit Original Price")
            null -> return listOf("Format marketplace tidak dikenali")
        }
        return required.filterNot { it in normalized }
    }

    fun map(format: Format, row: Map<String, String>): RowMappingResult {
        fun value(key: String) = row.entries.firstOrNull { it.key.trim() == key }?.value?.trim().orEmpty()
        val orderId = value(if (format == Format.SHOPEE) "No. Pesanan" else "Order ID")
        val status = value(if (format == Format.SHOPEE) "Status Pesanan" else "Order Status")
        if (format == Format.TIKTOK_TOKOPEDIA &&
            (orderId.equals("Platform unique order ID.", true) || status.equals("Current order status.", true))) {
            return RowMappingResult.Skipped("Baris keterangan kolom TikTok/Tokopedia.")
        }
        val missing = validateHeadersFor(format, row.keys)
        if (missing.isNotEmpty()) return RowMappingResult.Invalid("Kolom wajib tidak ditemukan: ${missing.joinToString()}")
        val product = value(if (format == Format.SHOPEE) "Nama Produk" else "Product Name")
        val qtyText = value(if (format == Format.SHOPEE) "Jumlah" else "Quantity")
        val tracking = value(if (format == Format.SHOPEE) "No. Resi" else "Tracking ID").takeIf { it.isNotBlank() }
        if (orderId.isBlank() || product.isBlank()) return RowMappingResult.Invalid("ID pesanan atau nama produk kosong.")
        if (!isPendingStatus(status)) return RowMappingResult.Skipped("Status '$status' bukan pesanan yang perlu dikirim.")
        val quantity = qtyText.toIntOrNull()?.takeIf { it > 0 }
            ?: return RowMappingResult.Invalid("Jumlah tidak valid untuk pesanan $orderId.")
        val priceText = if (format == Format.SHOPEE) value("Harga Setelah Diskon") else value("SKU Unit Original Price")
        val price = parseMoney(priceText)
            ?: return RowMappingResult.Invalid("Harga SKU tidak valid untuk pesanan $orderId.")
        val sku = if (format == Format.SHOPEE) {
            value("SKU Induk").ifBlank { value("Nomor Referensi SKU") }
        } else value("Seller SKU").ifBlank { value("SKU ID") }
        val marketplace = if (format == Format.SHOPEE) "SHOPEE" else detectTiktokChannel(row)
        return RowMappingResult.Success(
            ImportedMarketplaceLine(
                marketplace = marketplace,
                orderId = orderId,
                trackingNumber = tracking,
                orderStatus = status,
                marketplaceSku = sku.takeIf { it.isNotBlank() },
                productName = product,
                quantity = quantity,
                listingPrice = price
            )
        )
    }

    /** Keep channel identity where the export supplies it, while both use shared settings/parser. */
    private fun detectTiktokChannel(row: Map<String, String>): String {
        val channel = row.entries.firstOrNull {
            it.key.trim().equals("Purchase Channel", true) || it.key.trim().equals("Order Channel", true)
        }?.value?.trim().orEmpty().lowercase()
        return if ("tokopedia" in channel) "TOKOPEDIA" else "TIKTOK_SHOP"
    }

    private fun validateHeadersFor(format: Format, headers: Collection<String>): List<String> {
        val required = if (format == Format.SHOPEE) {
            listOf("No. Pesanan", "Status Pesanan", "Nama Produk", "Jumlah", "Harga Setelah Diskon")
        } else {
            listOf("Order ID", "Order Status", "Product Name", "Quantity", "SKU Unit Original Price")
        }
        val normalized = headers.map { it.trim() }.toSet()
        return required.filterNot { it in normalized }
    }

    private fun isPendingStatus(status: String): Boolean {
        val normalized = status.trim().lowercase()
        return normalized in setOf("perlu dikirim", "sedang dikirim", "awaiting shipment", "to ship")
    }

    private fun parseMoney(raw: String): Long? {
        val cleaned = raw.trim().replace("Rp", "", ignoreCase = true).replace(" ", "")
            .replace(".", "").replace(",", "")
        if (cleaned.isBlank()) return null
        return cleaned.toLongOrNull()
    }
}
