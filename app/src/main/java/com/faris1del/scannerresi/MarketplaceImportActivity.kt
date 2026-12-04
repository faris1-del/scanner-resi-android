package com.faris1del.scannerresi

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.faris1del.scannerresi.importing.RowMappingResult
import com.faris1del.scannerresi.importing.ShopeeOrderRowMapper
import com.faris1del.scannerresi.importing.XlsxWorkbookReader
import java.util.concurrent.Executors

class MarketplaceImportActivity : AppCompatActivity() {
    private lateinit var resultView: TextView
    private val worker = Executors.newSingleThreadExecutor()
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) inspectWorkbook(uri)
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
            text = "Pilih file XLSX marketplace untuk membaca dan memeriksa baris pesanan."
            textSize = 14f
            setPadding(0, 16, 0, 20)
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

    private fun inspectWorkbook(uri: Uri) {
        resultView.text = "Membaca workbook..."
        worker.execute {
            val report = runCatching {
                val workbook = XlsxWorkbookReader.read(contentResolver, uri)
                val missing = ShopeeOrderRowMapper.validateHeaders(workbook.headers)
                if (missing.isNotEmpty()) {
                    "Format belum dikenali sebagai ekspor Shopee. Kolom belum ditemukan: ${missing.joinToString()}"
                } else {
                    var valid = 0
                    var skipped = 0
                    val errors = mutableListOf<String>()
                    workbook.rows.forEachIndexed { index, row ->
                        when (val mapped = ShopeeOrderRowMapper.map(row)) {
                            is RowMappingResult.Success -> valid++
                            is RowMappingResult.Skipped -> skipped++
                            is RowMappingResult.Invalid -> if (errors.size < 8) {
                                errors += "Baris ${index + 2}: ${mapped.reason}"
                            }
                        }
                    }
                    buildString {
                        append("PEMERIKSAAN SELESAI\n")
                        append("Baris data: ${workbook.rows.size}\n")
                        append("Baris valid: $valid\n")
                        append("Dilewati: $skipped\n")
                        append("Perlu diperiksa: ${workbook.rows.size - valid - skipped}\n\n")
                        append("Data belum disimpan ke database pada tahap ini.")
                        if (errors.isNotEmpty()) append("\n\nContoh masalah:\n" + errors.joinToString("\n"))
                    }
                }
            }.getOrElse { "Gagal membaca Excel: ${it.message ?: "format file tidak didukung"}" }
            runOnUiThread { resultView.text = report }
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
