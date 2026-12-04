package com.faris1del.scannerresi

import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.FinancePeriodSummary
import com.faris1del.scannerresi.data.MarketplaceFinanceSummary
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.data.ShipmentEntity
import com.faris1del.scannerresi.data.ShipmentLineEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FinanceDashboardActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private lateinit var periodLabel: TextView
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private var selectedPeriod = "DAY"
    private var exportRows: List<FinanceExportRow> = emptyList()
    private val createReport = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> if (uri != null) writeReport(uri) }
    private data class FinanceExportRow(val shipment: ShipmentEntity, val line: ShipmentLineEntity?)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun rupiah(value: Long) = "Rp " + String.format(Locale("id", "ID"), "%,d", value).replace(',', '.')

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "KEUANGAN PRIME BUSINESS"
            textSize = 21f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Rekap berdasarkan tanggal resi discan. Nilai transaksi memakai snapshot saat transaksi dibuat."
            textSize = 12f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(6), 0, dp(14))
        })
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("DAY" to "HARIAN", "MONTH" to "BULANAN", "YEAR" to "TAHUNAN").forEach { (key, label) ->
            tabs.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10f
                setOnClickListener {
                    selectedPeriod = key
                    refresh()
                }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        }
        root.addView(tabs, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(10) })
        periodLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF53647A.toInt())
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(periodLabel)
        root.addView(Button(this).apply {
            text = "EKSPOR LAPORAN KEUANGAN • EXCEL"
            isAllCaps = false
            textSize = 11f
            setOnClickListener { prepareExport() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(10) })
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "KEMBALI"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        setContentView(root)
        refresh()
    }

    private fun refresh() {
        val now = Calendar.getInstance()
        val previous = now.clone() as Calendar
        when (selectedPeriod) {
            "MONTH" -> previous.add(Calendar.MONTH, -1)
            "YEAR" -> previous.add(Calendar.YEAR, -1)
            else -> previous.add(Calendar.DAY_OF_YEAR, -1)
        }
        fun patternFor(calendar: Calendar): String = when (selectedPeriod) {
            "MONTH" -> SimpleDateFormat("yyyy-MM", Locale.US).format(calendar.time) + "%"
            "YEAR" -> SimpleDateFormat("yyyy", Locale.US).format(calendar.time) + "%"
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time) + "%"
        }
        val pattern = patternFor(now)
        val previousPattern = patternFor(previous)
        val label = when (selectedPeriod) {
            "MONTH" -> SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(now.time)
            "YEAR" -> SimpleDateFormat("yyyy", Locale.US).format(now.time)
            else -> SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(now.time)
        }
        val previousLabel = when (selectedPeriod) {
            "MONTH" -> SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(previous.time)
            "YEAR" -> SimpleDateFormat("yyyy", Locale.US).format(previous.time)
            else -> SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(previous.time)
        }
        periodLabel.text = "PERIODE: $label"
        content.removeAllViews()
        content.addView(TextView(this).apply { text = "Menghitung transaksi..."; textSize = 14f })
        lifecycleScope.launch {
            val summaries = withContext(Dispatchers.IO) {
                val dao = database.shipmentLineDao()
                Triple(dao.getPeriodSummary(pattern), dao.getPreviousPeriodSummary(previousPattern), dao.getMarketplaceSummary(pattern))
            }
            render(summaries.first, summaries.second, previousLabel, summaries.third)
        }
    }

    private fun render(s: FinancePeriodSummary, previous: FinancePeriodSummary, previousLabel: String, marketplaces: List<MarketplaceFinanceSummary>) {
        content.removeAllViews()
        addMetric("OMZET KOTOR", rupiah(s.grossRevenue), true)
        addMetric("OMZET BERSIH", rupiah(s.netRevenue), true)
        addMetric("LABA BERSIH", rupiah(s.netProfit), true)
        addMetric("PERBANDINGAN DENGAN $previousLabel", "Omzet kotor: "+growthText(s.grossRevenue, previous.grossRevenue)+"  •  Laba bersih: "+growthText(s.netProfit, previous.netProfit))
        addMetric("HPP PRODUK", rupiah(s.hppTotal))
        addMetric("BIAYA PACKING", rupiah(s.packingTotal))
        addMetric("PPh", rupiah(s.pphTotal))
        addMetric("BIAYA LAYANAN", rupiah(s.serviceFeeTotal))
        addMetric("AFFILIATE", rupiah(s.affiliateTotal))
        addMetric("POTONGAN LAIN", rupiah(s.otherFeeTotal))
        addMetric("RESI TERSCAN", s.shipmentCount.toString())
        addMetric("RESI SUDAH DIHITUNG", s.financialShipmentCount.toString())

        addMetric("PRODUK TERJUAL", s.productUnits.toString())
        addSectionTitle("PERFORMA PER MARKETPLACE")
        if (marketplaces.isEmpty()) {
            addMetric("BELUM ADA DATA", "Transaksi pada periode ini belum tersedia.")
        } else {
            val maxGross = marketplaces.maxOf { it.grossRevenue }.coerceAtLeast(1L)
            marketplaces.forEach { item ->
                val name = item.marketplace?.takeIf { it.isNotBlank() } ?: "Marketplace tidak diketahui"
                val percent = ((item.grossRevenue.toDouble() / maxGross.toDouble()) * 100).toInt().coerceIn(0, 100)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setBackgroundColor(0xFFFFFFFF.toInt())
                }
                row.addView(TextView(this).apply {
                    text = name + " • " + item.shipmentCount + " resi"
                    textSize = 13f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(0xFF102B58.toInt())
                })
                row.addView(android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = percent
                }, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) })
                row.addView(TextView(this).apply {
                    text = "Omzet " + rupiah(item.grossRevenue) + "  •  Laba " + rupiah(item.netProfit)
                    textSize = 11f
                    setTextColor(0xFF53647A.toInt())
                    setPadding(0, dp(5), 0, 0)
                })
                content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            }
        }
        if (s.shipmentCount > s.financialShipmentCount) {
            content.addView(TextView(this).apply {
                text = "Ada ${s.shipmentCount - s.financialShipmentCount} resi belum memiliki transaksi keuangan. Periksa impor pesanan, pengaturan marketplace, dan pemetaan SKU."
                textSize = 12f
                setTextColor(0xFF9A5B12.toInt())
                setPadding(0, dp(10), 0, dp(10))
            })
        }
    }


    private fun prepareExport() {
        Toast.makeText(this, "Menyiapkan laporan seluruh riwayat...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            exportRows = withContext(Dispatchers.IO) {
                val shipments = database.shipmentDao().getAllShipments()
                val lines = database.shipmentLineDao().getAllLines().groupBy { it.trackingNumber }
                shipments.flatMap { shipment ->
                    val shipmentLines = lines[shipment.trackingNumber].orEmpty()
                    if (shipmentLines.isEmpty()) listOf(FinanceExportRow(shipment, null))
                    else shipmentLines.map { FinanceExportRow(shipment, it) }
                }
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            createReport.launch("PRIME_Laporan_Keuangan_$stamp.xlsx")
        }
    }

    private fun writeReport(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.use { writeXlsx(it, exportRows) }
                ?: throw IllegalStateException("File tidak bisa ditulis.")
            Toast.makeText(this, "Laporan Excel berhasil disimpan.", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Gagal ekspor: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeXlsx(output: OutputStream, rows: List<FinanceExportRow>) {
        ZipOutputStream(output).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""")
            entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            entry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Laporan Keuangan" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            fun esc(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
            val headers = listOf("Tanggal Kirim","Nomor Resi","Marketplace","SKU PRIME","Nama Produk","Jumlah","Harga Listing","Omzet Kotor","HPP","Packing","PPh","Biaya Layanan","Affiliate","Potongan Lain","Omzet Bersih","Laba Bersih","Status Keuangan")
            val sheet = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                fun textCell(ref: String, value: String) {
                    append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value)}</t></is></c>")
                }
                fun numberCell(ref: String, value: Long) { append("<c r=\"$ref\" t=\"n\"><v>$value</v></c>") }
                append("<row r=\"1\">")
                headers.forEachIndexed { index, header -> textCell("${columnName(index + 1)}1", header) }
                append("</row>")
                rows.forEachIndexed { index, item ->
                    val rowNo = index + 2
                    val shipment = item.shipment
                    val line = item.line
                    val gross = line?.let { it.listingPriceSnapshot * it.quantity } ?: 0L
                    val pph = line?.pphAmountSnapshot ?: 0L
                    val service = line?.serviceFeeAllocationSnapshot ?: 0L
                    val affiliate = line?.affiliateAmountSnapshot ?: 0L
                    val other = line?.otherFeeAmountSnapshot ?: 0L
                    val net = gross - pph - service - affiliate - other
                    val hpp = line?.let { it.hppSnapshot * it.quantity } ?: 0L
                    val packing = line?.let { it.packingCostSnapshot * it.quantity } ?: 0L
                    val profit = net - hpp - packing
                    val strings = listOf(shipment.shippedDate, shipment.trackingNumber, shipment.marketplace.orEmpty(), line?.skuCode.orEmpty(), line?.productName.orEmpty())
                    append("<row r=\"$rowNo\">")
                    strings.forEachIndexed { col, value -> textCell("${columnName(col + 1)}$rowNo", value) }
                    numberCell("F$rowNo", (line?.quantity ?: 0).toLong())
                    numberCell("G$rowNo", line?.listingPriceSnapshot ?: 0L)
                    numberCell("H$rowNo", gross)
                    numberCell("I$rowNo", hpp)
                    numberCell("J$rowNo", packing)
                    numberCell("K$rowNo", pph)
                    numberCell("L$rowNo", service)
                    numberCell("M$rowNo", affiliate)
                    numberCell("N$rowNo", other)
                    numberCell("O$rowNo", net)
                    numberCell("P$rowNo", profit)
                    textCell("Q$rowNo", if (line == null) "Belum dihitung" else "Tersimpan")
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            entry("xl/worksheets/sheet1.xml", sheet)
        }
    }

    private fun columnName(number: Int): String {
        var value = number
        val result = StringBuilder()
        while (value > 0) {
            val remainder = (value - 1) % 26
            result.insert(0, ('A'.code + remainder).toChar())
            value = (value - 1) / 26
        }
        return result.toString()
    }


    private fun addSectionTitle(value: String) {
        content.addView(TextView(this).apply {
            text = value
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            setPadding(0, dp(12), 0, dp(8))
        })
    }

    private fun growthText(current: Long, previous: Long): String {
        if (previous == 0L) return if (current == 0L) "0%" else "baru"
        val percent = ((current - previous).toDouble() / kotlin.math.abs(previous).toDouble()) * 100.0
        val sign = if (percent > 0) "+" else ""
        return sign + String.format(Locale.US, "%.1f%%", percent)
    }

    private fun addMetric(label: String, value: String, highlight: Boolean = false) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(if (highlight) 0xFFE7EEF8.toInt() else 0xFFFFFFFF.toInt())
        }
        card.addView(TextView(this).apply {
            text = label
            textSize = 10f
            setTextColor(0xFF64748B.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = value
            textSize = if (highlight) 19f else 15f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
    }
}
