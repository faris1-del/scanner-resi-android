package com.faris1del.scannerresi.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopeeOrderRowMapperTest {
    private fun row(
        status: String = "Sedang Dikirim",
        tracking: String = "SPXID06151364775B",
        quantity: String = "20",
        price: String = "16.500",
        sku: String = ""
    ) = mapOf(
        "No. Pesanan" to "2611112YCP2CSB",
        "Status Pesanan" to status,
        "No. Resi" to tracking,
        "SKU Induk" to sku,
        "Nama Produk" to "Teh Poci Pandan Vanilla",
        "Jumlah" to quantity,
        "Harga Setelah Diskon" to price
    )

    @Test fun mapsShopeeLineAndKeepsTrackingNumber() {
        val result = ShopeeOrderRowMapper.map(row())
        assertTrue(result is RowMappingResult.Success)
        val line = (result as RowMappingResult.Success).line
        assertEquals("SHOPEE", line.marketplace)
        assertEquals("2611112YCP2CSB", line.orderId)
        assertEquals("SPXID06151364775B", line.trackingNumber)
        assertEquals(20, line.quantity)
        assertEquals(16500L, line.listingPrice)
        assertEquals(null, line.marketplaceSku)
    }

    @Test fun preservesLeadingZeroInTrackingNumber() {
        val result = ShopeeOrderRowMapper.map(row(tracking = "004690323342"))
        assertEquals("004690323342", (result as RowMappingResult.Success).line.trackingNumber)
    }

    @Test fun skipsCancelledOrOtherStatuses() {
        assertTrue(ShopeeOrderRowMapper.map(row(status = "Dibatalkan")) is RowMappingResult.Skipped)
    }

    @Test fun rejectsMissingRequiredHeader() {
        val result = ShopeeOrderRowMapper.map(row().filterKeys { it != "No. Resi" })
        assertTrue(result is RowMappingResult.Invalid)
    }

    @Test fun rejectsInvalidQuantity() {
        assertTrue(ShopeeOrderRowMapper.map(row(quantity = "0")) is RowMappingResult.Invalid)
    }
}
