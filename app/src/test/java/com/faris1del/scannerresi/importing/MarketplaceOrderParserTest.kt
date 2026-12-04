package com.faris1del.scannerresi.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketplaceOrderParserTest {
    @Test fun mapsShopeePendingOrderAndOptionalTracking() {
        val row = mapOf(
            "No. Pesanan" to "261109TP2U8PW9",
            "Status Pesanan" to "Perlu Dikirim",
            "No. Resi" to "SPXID06873588650B",
            "Nama Produk" to "Good Day Latte",
            "Jumlah" to "2",
            "Harga Setelah Diskon" to "20.990",
            "SKU Induk" to "",
            "Nomor Referensi SKU" to ""
        )
        val result = MarketplaceOrderParser.map(MarketplaceOrderParser.Format.SHOPEE, row) as RowMappingResult.Success
        assertEquals("SHOPEE", result.line.marketplace)
        assertEquals(20990L, result.line.listingPrice)
        assertEquals("SPXID06873588650B", result.line.trackingNumber)
    }

    @Test fun mapsTikTokAndTokopediaSharedLayout() {
        val row = mapOf(
            "Order ID" to "587549047582131997",
            "Order Status" to "Perlu dikirim",
            "Product Name" to "Teh Poci",
            "Quantity" to "1",
            "Tracking ID" to "JY2499975326",
            "SKU Unit Original Price" to "16500",
            "Seller SKU" to "SKU-TEH"
        )
        val result = MarketplaceOrderParser.map(MarketplaceOrderParser.Format.TIKTOK_TOKOPEDIA, row) as RowMappingResult.Success
        assertEquals("TIKTOK_SHOP", result.line.marketplace)
        assertEquals("SKU-TEH", result.line.marketplaceSku)
        assertEquals(16500L, result.line.listingPrice)
    }

    @Test fun identifiesTokopediaChannelWithoutChangingSharedParser() {
        val row = mapOf(
            "Order ID" to "TOKO-1",
            "Order Status" to "Perlu dikirim",
            "Product Name" to "Teh Poci",
            "Quantity" to "1",
            "Tracking ID" to "JY2499975326",
            "SKU Unit Original Price" to "16500",
            "Seller SKU" to "SKU-TEH",
            "Purchase Channel" to "Tokopedia"
        )
        val result = MarketplaceOrderParser.map(MarketplaceOrderParser.Format.TIKTOK_TOKOPEDIA, row) as RowMappingResult.Success
        assertEquals("TOKOPEDIA", result.line.marketplace)
    }

    @Test fun skipsTikTokDescriptionRowAndCancelledRows() {
        val row = mapOf("Order ID" to "Platform unique order ID.", "Order Status" to "Current order status.")
        assertTrue(MarketplaceOrderParser.map(MarketplaceOrderParser.Format.TIKTOK_TOKOPEDIA, row) is RowMappingResult.Skipped)
        assertTrue(MarketplaceOrderParser.map(MarketplaceOrderParser.Format.TIKTOK_TOKOPEDIA, row + mapOf(
            "Product Name" to "Tea", "Quantity" to "1", "Tracking ID" to "", "SKU Unit Original Price" to "1000", "Order Status" to "Cancelled"
        )) is RowMappingResult.Skipped)
    }

    @Test fun detectsBothMarketplaceHeaders() {
        assertEquals(MarketplaceOrderParser.Format.SHOPEE, MarketplaceOrderParser.detect(listOf("No. Pesanan")))
        assertEquals(MarketplaceOrderParser.Format.TIKTOK_TOKOPEDIA, MarketplaceOrderParser.detect(listOf("Order ID")))
    }
}
