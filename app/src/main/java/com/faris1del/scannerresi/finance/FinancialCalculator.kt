package com.faris1del.scannerresi.finance

import com.faris1del.scannerresi.data.MarketplaceSettingsEntity
import com.faris1del.scannerresi.data.ShipmentLineEntity
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/** One marketplace order line after it has been mapped to a PRIME SKU. */
data class FinancialLineInput(
    val lineKey: String,
    val skuCode: String?,
    val productName: String,
    val quantity: Int,
    val listingPrice: Long,
    val hpp: Long,
    val packingCostPerUnit: Long
)

data class FinancialLineResult(
    val snapshot: ShipmentLineEntity,
    val grossRevenue: Long,
    val marketplaceDeductions: Long,
    val netRevenue: Long,
    val hppTotal: Long,
    val packingTotal: Long,
    val netProfit: Long
)

data class FinancialShipmentResult(
    val lines: List<FinancialLineResult>,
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

/**
 * Percentages apply to listing gross. Flat service fee is charged once per resi
 * and allocated by each product line's gross share. Largest-remainder rounding
 * keeps all allocated amounts exactly equal to their shipment-level totals.
 */
object FinancialCalculator {
    fun calculate(
        trackingNumber: String,
        inputs: List<FinancialLineInput>,
        settings: MarketplaceSettingsEntity
    ): FinancialShipmentResult {
        require(trackingNumber.isNotBlank()) { "Nomor resi wajib diisi." }
        require(inputs.isNotEmpty()) { "Minimal satu baris produk diperlukan." }
        require(settings.pphPercent in 0.0..100.0) { "PPh harus 0–100%." }
        require(settings.affiliatePercent in 0.0..100.0) { "Affiliate harus 0–100%." }
        require(settings.otherFeePercent in 0.0..100.0) { "Potongan lain harus 0–100%." }
        require(settings.serviceFeePerShipment >= 0L) { "Biaya layanan tidak boleh negatif." }

        inputs.forEach {
            require(it.quantity > 0) { "Jumlah produk harus lebih dari nol." }
            require(it.listingPrice >= 0L && it.hpp >= 0L && it.packingCostPerUnit >= 0L) {
                "Harga, HPP, dan packing tidak boleh negatif."
            }
        }

        val grossByLine = inputs.map { Math.multiplyExact(it.listingPrice, it.quantity.toLong()) }
        val grossTotal = grossByLine.fold(0L, Math::addExact)
        val pphTotal = percentOf(grossTotal, settings.pphPercent)
        val affiliateTotal = percentOf(grossTotal, settings.affiliatePercent)
        val otherTotal = percentOf(grossTotal, settings.otherFeePercent)
        val serviceTotal = settings.serviceFeePerShipment

        val pphAlloc = allocate(pphTotal, grossByLine)
        val serviceAlloc = allocate(serviceTotal, grossByLine)
        val affiliateAlloc = allocate(affiliateTotal, grossByLine)
        val otherAlloc = allocate(otherTotal, grossByLine)

        val results = inputs.indices.map { index ->
            val input = inputs[index]
            val gross = grossByLine[index]
            val pph = pphAlloc[index]
            val service = serviceAlloc[index]
            val affiliate = affiliateAlloc[index]
            val other = otherAlloc[index]
            val deductions = listOf(pph, service, affiliate, other).fold(0L, Math::addExact)
            val net = Math.subtractExact(gross, deductions)
            val hppTotal = Math.multiplyExact(input.hpp, input.quantity.toLong())
            val packingTotal = Math.multiplyExact(input.packingCostPerUnit, input.quantity.toLong())
            val profit = Math.subtractExact(Math.subtractExact(net, hppTotal), packingTotal)
            FinancialLineResult(
                snapshot = ShipmentLineEntity(
                    lineKey = input.lineKey,
                    trackingNumber = trackingNumber,
                    skuCode = input.skuCode,
                    productName = input.productName,
                    quantity = input.quantity,
                    listingPriceSnapshot = input.listingPrice,
                    hppSnapshot = input.hpp,
                    packingCostSnapshot = input.packingCostPerUnit,
                    pphPercentSnapshot = settings.pphPercent,
                    pphAmountSnapshot = pph,
                    serviceFeeAllocationSnapshot = service,
                    affiliatePercentSnapshot = settings.affiliatePercent,
                    affiliateAmountSnapshot = affiliate,
                    otherFeePercentSnapshot = settings.otherFeePercent,
                    otherFeeAmountSnapshot = other
                ),
                grossRevenue = gross,
                marketplaceDeductions = deductions,
                netRevenue = net,
                hppTotal = hppTotal,
                packingTotal = packingTotal,
                netProfit = profit
            )
        }

        return FinancialShipmentResult(
            lines = results,
            grossRevenue = grossTotal,
            pphTotal = pphTotal,
            serviceFeeTotal = serviceTotal,
            affiliateTotal = affiliateTotal,
            otherFeeTotal = otherTotal,
            netRevenue = results.sumExact { it.netRevenue },
            hppTotal = results.sumExact { it.hppTotal },
            packingTotal = results.sumExact { it.packingTotal },
            netProfit = results.sumExact { it.netProfit }
        )
    }

    private fun percentOf(amount: Long, percent: Double): Long =
        BigDecimal.valueOf(amount)
            .multiply(BigDecimal.valueOf(percent))
            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
            .longValueExact()

    /** Largest-remainder allocation guarantees allocated amounts sum exactly to the fee. */
    private fun allocate(total: Long, weights: List<Long>): List<Long> {
        if (weights.isEmpty()) return emptyList()
        val weightTotal = weights.fold(0L, Math::addExact)
        if (weightTotal == 0L) return List(weights.size) { if (it == 0) total else 0L }
        val denominator = BigInteger.valueOf(weightTotal)
        val shares = weights.map { weight ->
            val numerator = BigInteger.valueOf(total).multiply(BigInteger.valueOf(weight))
            val division = numerator.divideAndRemainder(denominator)
            division[0].longValueExact() to division[1]
        }
        val allocated = shares.map { it.first }.toMutableList()
        var remainder = total - allocated.fold(0L, Math::addExact)
        val order = shares.indices.sortedWith(
            compareByDescending<Int> { shares[it].second }.thenBy { it }
        )
        var cursor = 0
        while (remainder > 0L) {
            val target = order[cursor % order.size]
            allocated[target] = Math.addExact(allocated[target], 1L)
            remainder--
            cursor++
        }
        return allocated
    }

    private inline fun <T> List<T>.sumExact(selector: (T) -> Long): Long =
        fold(0L) { total, item -> Math.addExact(total, selector(item)) }
}
