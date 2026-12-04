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
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importWorkbook(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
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
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun importWorkbook(uri: Uri) {
        resultView.text = "Membaca dan menyimpan pesanan..."
        lifecycleScope.launch {
            val report = runCatching {
                withContext(Dispatchers.IO) {
                    val workbook = XlsxWorkbookReader.read(contentResolver, uri)
                    val format = MarketplaceOrderParser.detect(workbook.headers)
                        ?: error("Format Excel tidak dikenali. Gunakan ekspor Shopee atau TikTok Shop/Tokopedia.")
                    val missing = MarketplaceOrderParser.validateHeaders(workbook.headers)
                    if (missing.isNotEmpty()) error("Kolom wajib belum ditemukan: ${missing.joinToString()}")
                    val valid = mutableListOf<com.faris1del.scannerresi.importing.ImportedMarketplaceLine>()
                    var skipped = 0
                    val errors = mutableListOf<String>()
                    workbook.rows.forEachIndexed { index, row ->
                        when (val mapped = MarketplaceOrderParser.map(format, row)) {
                            is RowMappingResult.Success -> valid += mapped.line
                            is RowMappingResult.Skipped -> skipped++
                            is RowMappingResult.Invalid -> if (errors.size < 8) errors += "Baris ${index + 2}: ${mapped.reason}"
                        }
                    }
                    var inserted = 0
                    var updated = 0
                    var alreadyShipped = 0
                    var unchanged = 0
                    val now = System.currentTimeMillis()
                    database.withTransaction {
                        val dao = database.pendingOrderDao()
                        valid.groupBy { it.marketplace to it.orderId }.forEach { (identity, lines) ->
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
                                // Identical pending order from a repeated marketplace export:
                                // leave its timestamp and product lines untouched.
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
                    // A resi may have been scanned before its Excel import. Retry those
                    // already-scanned shipments now that their pending order data exists.
                    var financeRecorded = 0
                    database.shipmentDao().getAllShipments().forEach { shipment ->
                        if (ShipmentFinancialProcessor(database).process(shipment.trackingNumber) is com.faris1del.scannerresi.finance.ShipmentFinanceStatus.Recorded) {
                            financeRecorded++
                        }
                    }
                    buildString {
                        append("IMPORT SELESAI\n\n")
                        append("Format: ${if (format == MarketplaceOrderParser.Format.SHOPEE) "Shopee" else "TikTok Shop / Tokopedia"}\n")
                        append("Baris produk valid: ${valid.size}\n")
                        append("Pesanan baru disimpan: $inserted\n")
                        append("Pesanan pending diperbarui: $updated\n")
                        append("Pesanan identik dilewati (anti-duplikat): $unchanged\n")
                        append("Pesanan sudah selesai dilewati: $alreadyShipped\n")
                        append("Transaksi keuangan berhasil dibuat dari resi yang sudah discan: $financeRecorded\n")
                        append("Baris dilewati: $skipped\n")
                        append("Kesalahan baris: ${errors.size}\n")
                        append("\nPesanan yang tidak muncul dalam file tidak dihapus. Data SHIPPED dan snapshot keuangan tidak ditimpa.")
                        if (errors.isNotEmpty()) append("\n\nContoh masalah:\n" + errors.joinToString("\n"))
                    }
                }
            }.getOrElse { "Gagal mengimpor Excel: ${it.message ?: "format file tidak didukung"}" }
            resultView.text = report
            Toast.makeText(this@MarketplaceImportActivity, if (report.startsWith("IMPORT SELESAI")) "Import selesai" else "Import gagal", Toast.LENGTH_LONG).show()
        }
    }
}
