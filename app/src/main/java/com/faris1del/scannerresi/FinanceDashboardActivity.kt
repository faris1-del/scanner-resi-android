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
import com.faris1del.scannerresi.data.FinanceTrendPoint
import com.faris1del.scannerresi.data.MarketplaceFinanceSummary
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.data.ShipmentEntity
import com.faris1del.scannerresi.data.ShipmentLineEntity
import com.faris1del.scannerresi.data.SkuFinanceSummary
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
        val trendStart = now.clone() as Calendar
        val trendEnd = now.clone() as Calendar
        val monthlyTrend = selectedPeriod == "YEAR"
        when (selectedPeriod) {
            "YEAR" -> trendStart.set(Calendar.MONTH, Calendar.JANUARY)
            "MONTH" -> trendStart.set(Calendar.DAY_OF_MONTH, 1)
            else -> trendStart.add(Calendar.DAY_OF_YEAR, -6)
        }
        trendStart.set(Calendar.HOUR_OF_DAY, 0)
        trendStart.set(Calendar.MINUTE, 0)
        trendStart.set(Calendar.SECOND, 0)
        trendStart.set(Calendar.MILLISECOND, 0)
        val trendStartKey = SimpleDateFormat(if (monthlyTrend) "yyyy-MM" else "yyyy-MM-dd", Locale.US).format(trendStart.time)
        val trendEndKey = SimpleDateFormat(if (monthlyTrend) "yyyy-MM" else "yyyy-MM-dd", Locale.US).format(trendEnd.time)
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
                val trend = if (monthlyTrend) dao.getMonthlyTrend(trendStartKey, trendEndKey)
                    else dao.getDailyTrend(trendStartKey, trendEndKey)
                Pair(
                    Triple(dao.getPeriodSummary(pattern), dao.getPreviousPeriodSummary(previousPattern), dao.getMarketplaceSummary(pattern)),
                    Pair(trend, dao.getSkuPerformance(pattern))
                )
            }
            render(summaries.first.first, summaries.first.second, previousLabel, summaries.first.third, summaries.second.first, summaries.second.second)
        }
    }

    private fun render(s: FinancePeriodSummary, previous: FinancePeriodSummary, previousLabel: String, marketplaces: List<MarketplaceFinanceSummary>, trend: List<FinanceTrendPoint>, skuPerformance: List<SkuFinanceSummary>) {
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
        addSectionTitle("PERFORMA PRODUK / SKU")
        if (skuPerformance.isEmpty()) {
            addMetric("BELUM ADA DATA SKU", "Transaksi dengan rincian produk belum tersedia pada periode ini.")
        } else {
            skuPerformance.forEachIndexed { index, item ->
                val margin = if (item.grossRevenue == 0L) 0.0 else item.netProfit.toDouble() * 100.0 / item.grossRevenue.toDouble()
                val skuLabel = item.skuCode?.takeIf { it.isNotBlank() } ?: "SKU belum dipetakan"
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setBackgroundColor(0xFFFFFFFF.toInt())
                }
                row.addView(TextView(this).apply {
                    text = "${index + 1}. $skuLabel • ${item.productName}"
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(0xFF102B58.toInt())
                })
                row.addView(TextView(this).apply {
                    text = "${item.productUnits} unit • ${item.shipmentCount} resi"
                    textSize = 11f
                    setTextColor(0xFF64748B.toInt())
                    setPadding(0, dp(3), 0, 0)
                })
                row.addView(TextView(this).apply {
                    text = "Omzet ${rupiah(item.grossRevenue)}"
                    textSize = 11f
                    setTextColor(0xFF53647A.toInt())
                    setPadding(0, dp(5), 0, 0)
                })
                row.addView(TextView(this).apply {
                    text = "Laba ${rupiah(item.netProfit)} • Margin ${String.format(Locale.US, "%.1f%%", margin)}"
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(if (item.netProfit < 0) 0xFFC62828.toInt() else 0xFF16845B.toInt())
                    setPadding(0, dp(2), 0, 0)
                })
                content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            }
        }

        addSectionTitle(if (selectedPeriod == "YEAR") "TREN OMZET & LABA • BULANAN" else "TREN OMZET & LABA • HARIAN")
        content.addView(TrendChartView(trend), LinearLayout.LayoutParams(-1, dp(220)).apply { bottomMargin = dp(10) })
        addSectionTitle(if (selectedPeriod == "YEAR") "TREN PRODUK & RESI • BULANAN" else "TREN PRODUK & RESI • HARIAN")
        content.addView(TrendChartView(trend, volumeMode = true), LinearLayout.LayoutParams(-1, dp(190)).apply { bottomMargin = dp(10) })
        if (trend.isNotEmpty()) {
            addMetric("TOTAL PRODUK TERJUAL PADA GRAFIK", trend.sumOf { it.productUnits }.toString())
            addMetric("TOTAL RESI PADA GRAFIK", trend.sumOf { it.shipmentCount }.toString())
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



    private inner class TrendChartView(private val points: List<FinanceTrendPoint>, private val volumeMode: Boolean = false) : android.view.View(this) {
        private val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF64748B.toInt()
            textSize = dp(10).toFloat()
        }
        private val grossPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1769AA.toInt()
            strokeWidth = dp(3).toFloat()
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        private val profitPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF15966A.toInt()
            strokeWidth = dp(3).toFloat()
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        private val gridPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE2E8F0.toInt()
            strokeWidth = dp(1).toFloat()
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(android.graphics.Color.WHITE)
            if (points.isEmpty()) {
                canvas.drawText("Belum ada transaksi pada rentang grafik ini", dp(14).toFloat(), height / 2f, textPaint)
                return
            }
            val left = dp(14).toFloat()
            val right = width - dp(14).toFloat()
            val top = dp(28).toFloat()
            val bottom = height - dp(34).toFloat()
            val maxValue = points.maxOf { if (volumeMode) maxOf(it.productUnits, it.shipmentCount.toLong()) else maxOf(it.grossRevenue, it.netProfit) }.coerceAtLeast(1L).toDouble()
            for (i in 0..3) {
                val y = top + (bottom - top) * i / 3f
                canvas.drawLine(left, y, right, y, gridPaint)
            }
            fun drawSeries(value: (FinanceTrendPoint) -> Long, paint: android.graphics.Paint) {
                val path = android.graphics.Path()
                points.forEachIndexed { index, point ->
                    val x = if (points.size == 1) (left + right) / 2f else left + (right - left) * index / (points.size - 1).toFloat()
                    val y = bottom - ((value(point).coerceAtLeast(0L).toDouble() / maxValue).toFloat() * (bottom - top))
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    canvas.drawCircle(x, y, dp(3).toFloat(), android.graphics.Paint(paint).apply { style = android.graphics.Paint.Style.FILL })
                }
                canvas.drawPath(path, paint)
            }
            if (volumeMode) {
                drawSeries({ it.productUnits }, grossPaint)
                drawSeries({ it.shipmentCount.toLong() }, profitPaint)
                canvas.drawLine(left, dp(12).toFloat(), left + dp(14), dp(12).toFloat(), grossPaint)
                canvas.drawText("Produk", left + dp(19), dp(16).toFloat(), textPaint)
                canvas.drawLine(left + dp(82), dp(12).toFloat(), left + dp(96), dp(12).toFloat(), profitPaint)
                canvas.drawText("Resi", left + dp(101), dp(16).toFloat(), textPaint)
            } else {
                drawSeries({ it.grossRevenue }, grossPaint)
                drawSeries({ it.netProfit }, profitPaint)
                canvas.drawLine(left, dp(12).toFloat(), left + dp(14), dp(12).toFloat(), grossPaint)
                canvas.drawText("Omzet kotor", left + dp(19), dp(16).toFloat(), textPaint)
                canvas.drawLine(left + dp(105), dp(12).toFloat(), left + dp(119), dp(12).toFloat(), profitPaint)
                canvas.drawText("Laba bersih", left + dp(124), dp(16).toFloat(), textPaint)
            }
            val first = points.first().periodKey.takeLast(if (selectedPeriod == "YEAR") 2 else 5)
            val last = points.last().periodKey.takeLast(if (selectedPeriod == "YEAR") 2 else 5)
            canvas.drawText(first, left, height - dp(10).toFloat(), textPaint)
            val lastWidth = textPaint.measureText(last)
            canvas.drawText(last, right - lastWidth, height - dp(10).toFloat(), textPaint)
        }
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
