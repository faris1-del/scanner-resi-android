package com.faris1del.scannerresi.finance

import com.faris1del.scannerresi.data.MarketplaceSettingsEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class FinancialCalculatorTest {
    @Test
    fun calculatesExampleWithFlatFeeOnce() {
        val result = FinancialCalculator.calculate(
            trackingNumber = "RESI-001",
            inputs = listOf(
                FinancialLineInput("line-1", "SKU-A", "Produk A", 1, 100_000L, 40_000L, 1_000L)
            ),
            settings = MarketplaceSettingsEntity(
                marketplace = "SHOPEE",
                pphPercent = 1.0,
                serviceFeePerShipment = 1_250L,
                affiliatePercent = 2.0,
                otherFeePercent = 0.0,
                updatedAt = 1L
            )
        )

        assertEquals(100_000L, result.grossRevenue)
        assertEquals(1_000L, result.pphTotal)
        assertEquals(1_250L, result.serviceFeeTotal)
        assertEquals(2_000L, result.affiliateTotal)
        assertEquals(95_750L, result.netRevenue)
        assertEquals(54_750L, result.netProfit)
        assertEquals(1_250L, result.lines.single().snapshot.serviceFeeAllocationSnapshot)
    }

    @Test
    fun allocatesOneShipmentServiceFeeAcrossMultipleSkuLines() {
        val result = FinancialCalculator.calculate(
            trackingNumber = "RESI-002",
            inputs = listOf(
                FinancialLineInput("line-a", "SKU-A", "Produk A", 1, 60_000L, 20_000L, 500L),
                FinancialLineInput("line-b", "SKU-B", "Produk B", 2, 20_000L, 10_000L, 250L)
            ),
            settings = MarketplaceSettingsEntity(
                marketplace = "TIKTOK_SHOP",
                pphPercent = 1.0,
                serviceFeePerShipment = 1_251L,
                affiliatePercent = 2.0,
                otherFeePercent = 0.5,
                updatedAt = 1L
            )
        )

        assertEquals(100_000L, result.grossRevenue)
        assertEquals(1_251L, result.serviceFeeTotal)
        assertEquals(1_251L, result.lines.sumOf { it.snapshot.serviceFeeAllocationSnapshot })
        assertEquals(result.grossRevenue - result.pphTotal - result.serviceFeeTotal -
            result.affiliateTotal - result.otherFeeTotal, result.netRevenue)
        assertEquals(result.netRevenue - result.hppTotal - result.packingTotal, result.netProfit)
    }
}
