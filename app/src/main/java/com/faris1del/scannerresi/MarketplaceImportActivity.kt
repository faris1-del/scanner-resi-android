package com.faris1del.scannerresi

import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.room.withTransaction
import com.faris1del.scannerresi.data.PendingOrderEntity
import com.faris1del.scannerresi.data.PendingOrderLineEntity
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.finance.ShipmentFinancialProcessor
import com.faris1del.scannerresi.importing.MarketplaceOrderParser
import com.faris1del.scannerresi.importing.RowMappingResult
import com.faris1del.scannerresi.importing.XlsxWorkbookReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

class MarketplaceImportActivity : AppCompatActivity() {
    private lateinit var resultView: TextView
    private lateinit var confirmImportButton: Button
    private lateinit var cancelImportButton: Button
    private lateinit var content: LinearLayout
    private data class ImportPreview(
        val format: MarketplaceOrderParser.Format,
        val valid: List<com.faris1del.scannerresi.importing.ImportedMarketplaceLine>,
        val skipped: Int,
        val invalidCount: Int,
        val errors: List<String>
    )
    private var pendingPreview: ImportPreview? = null
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importWorkbook(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 24)
        }
        content.addView(TextView(this).apply {
            text = "IMPORT PESANAN"
            textSize = 22f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        content.addView(TextView(this).apply {
            text = "Impor pesanan Shopee atau TikTok Shop/Tokopedia. Baris produk dalam satu pesanan akan digabung berdasarkan ID pesanan."
            textSize = 14f
            setPadding(0, 16, 0, 20)
        })
        content.addView(Button(this).apply {
            text = "PEMETAAN SKU PRIME"
            setOnClickListener { startActivity(Intent(this@MarketplaceImportActivity, MarketplaceSkuMappingActivity::class.java)) }
        })
        content.addView(Button(this).apply {
            text = "PILIH FILE EXCEL (.XLSX)"
            setOnClickListener {
                picker.launch(arrayOf(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/octet-stream"
                ))
            }
        })
        resultView = TextView(this).apply {
            text = "Belum ada file dipilih."
            textSize = 14f
            setTextColor(0xFF334155.toInt())
            setPadding(0, 20, 0, 0)
        }
        content.addView(resultView)
        confirmImportButton = Button(this).apply {
            text = "KONFIRMASI & SIMPAN PESANAN"
            visibility = android.view.View.GONE
            setOnClickListener { confirmImport() }
        }
        cancelImportButton = Button(this).apply {
            text = "BATALKAN IMPOR"
            visibility = android.view.View.GONE
            setOnClickListener {
                pendingPreview = null
                confirmImportButton.visibility = android.view.View.GONE
                cancelImportButton.visibility = android.view.View.GONE
                resultView.text = "Impor dibatalkan. Tidak ada data yang disimpan."
            }
        }
        content.addView(confirmImportButton)
        content.addView(cancelImportButton)
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun importWorkbook(uri: Uri) {
        pendingPreview = null
        confirmImportButton.visibility = android.view.View.GONE
        cancelImportButton.visibility = android.view.View.GONE
        resultView.text = "Membaca Excel untuk pratinjau... database belum diubah."
        lifecycleScope.launch {
            val previewResult = runCatching {
                withContext(Dispatchers.IO) {
                    val workbook = XlsxWorkbookReader.read(contentResolver, uri)
                    val format = MarketplaceOrderParser.detect(workbook.headers)
                        ?: error("Format Excel tidak dikenali. Gunakan ekspor Shopee atau TikTok Shop/Tokopedia.")
                    val missing = MarketplaceOrderParser.validateHeaders(workbook.headers)
                    if (missing.isNotEmpty()) error("Kolom wajib belum ditemukan: ${missing.joinToString()}")
                    val valid = mutableListOf<com.faris1del.scannerresi.importing.ImportedMarketplaceLine>()
                    val errors = mutableListOf<String>()
                    var skipped = 0
                    var invalidCount = 0
                    workbook.rows.forEachIndexed { index, row ->
                        when (val mapped = MarketplaceOrderParser.map(format, row)) {
                            is RowMappingResult.Success -> valid += mapped.line
                            is RowMappingResult.Skipped -> skipped++
                            is RowMappingResult.Invalid -> {
                                invalidCount++
                                if (errors.size < 8) errors += "Baris ${index + 2}: ${mapped.reason}"
                            }
                        }
                    }
                    ImportPreview(format, valid, skipped, invalidCount, errors)
                }
            }
            previewResult.onSuccess { preview ->
                pendingPreview = preview
                val groupedOrders = preview.valid.groupBy { it.marketplace to it.orderId }
                val uniqueOrders = groupedOrders.size
                val missingTrackingOrders = groupedOrders.values.count { orderLines ->
                    orderLines.none { !it.trackingNumber.isNullOrBlank() }
                }
                val marketplaceSummary = preview.valid.groupBy { it.marketplace }.toSortedMap()
                resultView.text = buildString {
                    append("PREVIEW IMPORT EXCEL\n\n")
                    append("Format: ${if (preview.format == MarketplaceOrderParser.Format.SHOPEE) "Shopee" else "TikTok Shop / Tokopedia"}\n")
                    append("Baris produk valid: ${preview.valid.size}\n")
                    append("Pesanan unik: $uniqueOrders\n")
                    append("Pesanan tanpa nomor resi: $missingTrackingOrders\n")
                    if (marketplaceSummary.isNotEmpty()) {
                        append("\\nRINGKASAN PER MARKETPLACE\\n")
                        marketplaceSummary.forEach { (marketplace, lines) ->
                            val orderCount = lines.map { it.orderId }.distinct().size
                            val units = lines.sumOf { it.quantity }
                            val trackingCount = lines.mapNotNull { it.trackingNumber?.takeIf(String::isNotBlank) }.distinct().size
                            append("$marketplace: $orderCount pesanan • ${lines.size} baris • $units unit • $trackingCount resi\\n")
                        }
                    }
                    append("Baris dilewati: ${preview.skipped}\n")
                    append("Baris bermasalah: ${preview.invalidCount}\n")
                    if (preview.errors.isNotEmpty()) append("\nContoh masalah:\n" + preview.errors.joinToString("\n"))
                    append("\nBelum ada data yang disimpan. Periksa ringkasan, lalu pilih KONFIRMASI untuk melanjutkan.")
                }
                confirmImportButton.visibility = android.view.View.VISIBLE
                cancelImportButton.visibility = android.view.View.VISIBLE
                confirmImportButton.isEnabled = preview.valid.isNotEmpty()
                if (preview.valid.isEmpty()) resultView.append("\n\nTidak ada baris valid untuk disimpan.")
            }.onFailure { error ->
                resultView.text = "Gagal membaca Excel: ${error.message ?: "format file tidak didukung"}"
                Toast.makeText(this@MarketplaceImportActivity, "Preview gagal", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmImport() {
        val preview = pendingPreview ?: return
        confirmImportButton.isEnabled = false
        cancelImportButton.isEnabled = false
        resultView.text = "Menyimpan pesanan sesuai preview..."
        lifecycleScope.launch {
            val report = runCatching {
                withContext(Dispatchers.IO) {
                    var inserted = 0
                    var updated = 0
                    var alreadyShipped = 0
                    var unchanged = 0
                    val now = System.currentTimeMillis()
                    database.withTransaction {
                        val dao = database.pendingOrderDao()
                        preview.valid.groupBy { it.marketplace to it.orderId }.forEach { (identity, lines) ->
                            val (marketplace, orderId) = identity
                            val key = "$marketplace:$orderId"
                            val tracking = lines.firstNotNullOfOrNull { it.trackingNumber }
                            val fingerprintInput = buildString {
                                append("tracking=").append(tracking.orEmpty()).append('\n')
                                lines.map { "${it.marketplaceSku.orEmpty()}:${it.productName}:${it.quantity}:${it.listingPrice}" }
                                    .sorted()
                                    .forEach { append(it).append('\n') }
                            }
                            val fingerprint = MessageDigest.getInstance("SHA-256")
                                .digest(fingerprintInput.toByteArray(Charsets.UTF_8))
                                .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
                            val existing = dao.findByMarketplaceOrder(marketplace, orderId)
                            if (existing != null && existing.status != "PENDING") {
                                alreadyShipped++
                            } else if (existing != null && existing.sourceFingerprint == fingerprint) {
                                unchanged++
                            } else {
                                if (existing == null) {
                                    val created = dao.insertOrder(PendingOrderEntity(
                                        orderKey = key,
                                        marketplace = marketplace,
                                        orderId = orderId,
                                        trackingNumber = tracking,
                                        status = "PENDING",
                                        importedAt = now,
                                        sourceFingerprint = fingerprint
                                    ))
                                    if (created < 0L) {
                                        alreadyShipped++
                                        return@forEach
                                    }
                                    inserted++
                                } else {
                                    dao.updatePendingOrder(key, tracking, "PENDING", now, fingerprint)
                                    dao.deleteLinesForOrder(key)
                                    updated++
                                }
                                dao.insertLines(lines.mapIndexed { lineIndex, line ->
                                    val externalKey = line.marketplaceSku?.takeIf { it.isNotBlank() } ?: line.productName
                                    val savedMapping = database.marketplaceSkuMappingDao().find(marketplace, externalKey)
                                    val exactCodeMatch = line.marketplaceSku?.let { database.skuDao().findByCode(it) }
                                    val exactNameMatch = database.skuDao().findByName(line.productName)
                                    val primeCode = savedMapping?.primeSkuCode ?: exactCodeMatch?.skuCode ?: exactNameMatch?.skuCode
                                    PendingOrderLineEntity(
                                        lineKey = "$key:$lineIndex",
                                        orderKey = key,
                                        marketplaceSku = line.marketplaceSku,
                                        externalProductName = line.productName,
                                        primeSkuCode = primeCode,
                                        quantity = line.quantity,
                                        listingPrice = line.listingPrice
                                    )
                                })
                            }
                        }
                    }
                    var financeRecorded = 0
                    database.shipmentDao().getAllShipments().forEach { shipment ->
                        if (ShipmentFinancialProcessor(database).process(shipment.trackingNumber) is com.faris1del.scannerresi.finance.ShipmentFinanceStatus.Recorded) {
                            financeRecorded++
                        }
                    }
                    buildString {
                        append("IMPORT SELESAI\n\n")
                        append("Format: ${if (preview.format == MarketplaceOrderParser.Format.SHOPEE) "Shopee" else "TikTok Shop / Tokopedia"}\n")
                        append("Baris produk valid: ${preview.valid.size}\n")
                        append("Pesanan baru disimpan: $inserted\n")
                        append("Pesanan pending diperbarui: $updated\n")
                        append("Pesanan identik dilewati (anti-duplikat): $unchanged\n")
                        append("Pesanan sudah selesai dilewati: $alreadyShipped\n")
                        append("Transaksi keuangan berhasil dibuat dari resi yang sudah discan: $financeRecorded\n")
                        append("Baris dilewati: ${preview.skipped}\n")
                        append("Kesalahan baris: ${preview.invalidCount}\n")
                        append("\nPesanan yang tidak muncul dalam file tidak dihapus. Data SHIPPED dan snapshot keuangan tidak ditimpa.")
                        if (preview.errors.isNotEmpty()) append("\n\nContoh masalah:\n" + preview.errors.joinToString("\n"))
                    }
                }
            }.getOrElse { "Gagal menyimpan impor: ${it.message ?: "kesalahan tidak diketahui"}" }
            pendingPreview = null
            confirmImportButton.visibility = android.view.View.GONE
            cancelImportButton.visibility = android.view.View.GONE
            resultView.text = report
            confirmImportButton.isEnabled = true
            cancelImportButton.isEnabled = true
            Toast.makeText(this@MarketplaceImportActivity, if (report.startsWith("IMPORT SELESAI")) "Import selesai" else "Import gagal", Toast.LENGTH_LONG).show()
        }
    }
}
