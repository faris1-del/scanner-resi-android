package com.faris1del.scannerresi

import android.app.DatePickerDialog
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.PrimeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DataManagementActivity : AppCompatActivity() {
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private var selectedDate = Calendar.getInstance()
    private var selectedScope = "DAY"
    private var pendingPattern = "%"
    private var pendingLabel = ""
    private var pendingCount = 0
    private lateinit var dateLabel: TextView
    private lateinit var backupCheck: CheckBox

    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) writeBackup(uri)
        else Toast.makeText(this, "Backup dibatalkan. Data tidak dihapus.", Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dateKey() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(selectedDate.time)
    private fun monthKey() = SimpleDateFormat("yyyy-MM", Locale.US).format(selectedDate.time)
    private fun yearKey() = SimpleDateFormat("yyyy", Locale.US).format(selectedDate.time)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "DATA & BACKUP"
            textSize = 21f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Hapus riwayat pengiriman berdasarkan hari, bulan, tahun, atau seluruh data pengiriman. Data SKU dan pengaturan marketplace tetap aman."
            textSize = 12f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(6), 0, dp(16))
        })
        root.addView(TextView(this).apply {
            text = "PILIH CAKUPAN PENGHAPUSAN"
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF53647A.toInt())
        })
        val scopeSpinner = Spinner(this)
        val options = listOf("Harian", "Bulanan", "Tahunan", "Semua riwayat pengiriman")
        scopeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, options)
        root.addView(scopeSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        dateLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF102B58.toInt())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                if (selectedScope != "ALL") {
                    DatePickerDialog(this@DataManagementActivity, { _, year, month, day ->
                        selectedDate.set(year, month, day)
                        updateDateLabel()
                    }, selectedDate.get(Calendar.YEAR), selectedDate.get(Calendar.MONTH), selectedDate.get(Calendar.DAY_OF_MONTH)).show()
                }
            }
        }
        root.addView(dateLabel, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        scopeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                selectedScope = listOf("DAY", "MONTH", "YEAR", "ALL")[position]
                dateLabel.alpha = if (selectedScope == "ALL") 0.5f else 1f
                updateDateLabel()
            }
        }
        backupCheck = CheckBox(this).apply {
            text = "Buat backup database sebelum menghapus (disarankan)"
            isChecked = true
            textSize = 12f
            setTextColor(0xFF102B58.toInt())
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(backupCheck)
        root.addView(TextView(this).apply {
            text = "Backup disimpan sebagai file ZIP berisi salinan database PRIME BUSINESS. Jika backup gagal atau dibatalkan, penghapusan tidak dijalankan."
            textSize = 11f
            setTextColor(0xFF64748B.toInt())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        })
        root.addView(Button(this).apply {
            text = "PERIKSA & HAPUS RIWAYAT"
            isAllCaps = false
            setOnClickListener { prepareDeletion() }
        }, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(14) })
        root.addView(Button(this).apply {
            text = "KEMBALI"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        setContentView(root)
        updateDateLabel()
    }

    private fun updateDateLabel() {
        dateLabel.text = when (selectedScope) {
            "DAY" -> "Tanggal: ${dateKey()} • ketuk untuk mengubah"
            "MONTH" -> "Bulan: ${monthKey()} • ketuk untuk memilih tanggal"
            "YEAR" -> "Tahun: ${yearKey()} • ketuk untuk memilih tanggal"
            else -> "Cakupan: seluruh riwayat pengiriman"
        }
    }

    private fun prepareDeletion() {
        pendingPattern = when (selectedScope) {
            "DAY" -> dateKey() + "%"
            "MONTH" -> monthKey() + "%"
            "YEAR" -> yearKey() + "%"
            else -> "%"
        }
        pendingLabel = when (selectedScope) {
            "DAY" -> "tanggal ${dateKey()}"
            "MONTH" -> "bulan ${monthKey()}"
            "YEAR" -> "tahun ${yearKey()}"
            else -> "SELURUH RIWAYAT PENGIRIMAN"
        }
        lifecycleScope.launch {
            pendingCount = withContext(Dispatchers.IO) {
                database.shipmentDao().countForPeriod(pendingPattern)
            }
            if (pendingCount == 0) {
                Toast.makeText(this@DataManagementActivity, "Tidak ada resi pada cakupan tersebut.", Toast.LENGTH_LONG).show()
                return@launch
            }
            AlertDialog.Builder(this@DataManagementActivity)
                .setTitle("Konfirmasi pertama")
                .setMessage("Ditemukan $pendingCount resi pada $pendingLabel. Rincian keuangannya juga akan dihapus. Pesanan terkait dikembalikan ke status PENDING agar dapat diproses ulang. Lanjut?")
                .setNegativeButton("BATAL", null)
                .setPositiveButton("LANJUT") { _, _ ->
                    if (backupCheck.isChecked) {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(java.util.Date())
                        createBackup.launch("PRIME_BUSINESS_BACKUP_$stamp.zip")
                    } else {
                        confirmFinalDeletion()
                    }
                }.show()
        }
    }

    private fun writeBackup(uri: Uri) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val db = database.openHelper.writableDatabase
                    db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                        if (cursor.moveToFirst() && cursor.getInt(0) != 0) {
                            throw IllegalStateException("Database sedang dipakai. Coba backup lagi.")
                        }
                    }
                    val dbFile = getDatabasePath("prime_business.db")
                    if (!dbFile.exists() || dbFile.length() == 0L) {
                        throw IllegalStateException("File database tidak ditemukan.")
                    }
                    contentResolver.openOutputStream(uri)?.use { output ->
                        ZipOutputStream(output).use { zip ->
                            zip.putNextEntry(ZipEntry("prime_business.db"))
                            dbFile.inputStream().use { input -> input.copyTo(zip) }
                            zip.closeEntry()
                        }
                    } ?: throw IllegalStateException("Lokasi backup tidak bisa ditulis.")
                }
                Toast.makeText(this@DataManagementActivity, "Backup berhasil dibuat.", Toast.LENGTH_LONG).show()
                confirmFinalDeletion()
            } catch (error: Exception) {
                Toast.makeText(this@DataManagementActivity, "Backup gagal: ${error.message}. Data tidak dihapus.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmFinalDeletion() {
        AlertDialog.Builder(this)
            .setTitle("KONFIRMASI KEDUA — HAPUS PERMANEN")
            .setMessage("Ini langkah terakhir. Hapus $pendingCount resi pada $pendingLabel beserta rincian keuangannya? Tindakan ini tidak dapat dibatalkan dari aplikasi.")
            .setNegativeButton("JANGAN HAPUS", null)
            .setPositiveButton("YA, HAPUS PERMANEN") { _, _ -> deleteSelectedPeriod() }
            .show()
    }

    private fun deleteSelectedPeriod() {
        lifecycleScope.launch {
            try {
                val deleted = withContext(Dispatchers.IO) {
                    var count = 0
                    database.runInTransaction {
                        database.shipmentDao().reopenOrdersForPeriod(pendingPattern)
                        database.shipmentDao().deleteShipmentLinesForPeriod(pendingPattern)
                        count = database.shipmentDao().deleteShipmentsForPeriod(pendingPattern)
                    }
                    count
                }
                Toast.makeText(this@DataManagementActivity, "$deleted resi berhasil dihapus.", Toast.LENGTH_LONG).show()
                finish()
            } catch (error: Exception) {
                Toast.makeText(this@DataManagementActivity, "Penghapusan gagal: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}
