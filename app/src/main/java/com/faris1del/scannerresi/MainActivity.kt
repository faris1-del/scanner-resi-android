package com.faris1del.scannerresi

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.mlkit.vision.barcode.*
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.data.ShipmentEntity
import com.faris1del.scannerresi.finance.ShipmentFinancialProcessor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var cameraView: PreviewView
    private lateinit var outputView: TextView
    private lateinit var countView: TextView
    private lateinit var finishButton: Button
    private lateinit var exportButton: Button
    private lateinit var resetButton: Button
    private lateinit var qrButton: Button
    private lateinit var barcodeButton: Button
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var scanner: BarcodeScanner? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val databaseExecutor = Executors.newSingleThreadExecutor()
    private val pendingWrites = ConcurrentHashMap.newKeySet<String>()
    private lateinit var database: PrimeDatabase
    private val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private val numbers = linkedSetOf<String>()
    // Permanent set of tracking numbers that have already been shipped.
    // This is deliberately not cleared by daily rollover or the session reset button.
    private val shippedHistory = linkedSetOf<String>()
    private var batchDate = ""
    private var databaseLoaded = false
    @Volatile private var lastDetected = ""
    @Volatile private var accepted = false
    private var mode = 2
    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startCamera() else Toast.makeText(this, "Izin kamera diperlukan.", Toast.LENGTH_LONG).show()
    }
    private val createExcel = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> if (uri != null) saveExcel(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = 0xFFF8FAFC.toInt()
        window.navigationBarColor = 0xFFF8FAFC.toInt()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true
        tts = TextToSpeech(this, this)
        database = PrimeDatabase.getInstance(applicationContext)
        val prefs = getSharedPreferences("prime_scanner", MODE_PRIVATE)
        val today = todayKey()
        val legacyBatchDate = prefs.getString("batch_date", today) ?: today
        batchDate = today
        mode = prefs.getInt("mode", 2)
        buildUi()
        outputView.text = "Menyiapkan database PRIME BUSINESS..."

        // Import the previous SharedPreferences history once, then use Room as the source of truth.
        databaseExecutor.execute {
            try {
                val dao = database.shipmentDao()
                val legacyHistory = prefs.getString("shipped_history", "").orEmpty()
                    .lines().map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
                val legacyToday = if (legacyBatchDate == today) {
                    prefs.getString("numbers", "").orEmpty().lines()
                        .map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
                } else emptySet()

                legacyToday.forEach { tracking ->
                    dao.insertIfNew(ShipmentEntity(tracking, legacyBatchDate, System.currentTimeMillis(), "legacy"))
                }
                (legacyHistory - legacyToday).forEach { tracking ->
                    dao.insertIfNew(ShipmentEntity(tracking, "legacy", System.currentTimeMillis(), "legacy"))
                }

                val allTracking = dao.getAllTrackingNumbers()
                val todaysTracking = dao.getTrackingNumbersForDate(today)
                runOnUiThread {
                    shippedHistory.clear()
                    shippedHistory.addAll(allTracking)
                    numbers.clear()
                    numbers.addAll(todaysTracking)
                    databaseLoaded = true
                    saveNumbers()
                    refresh()
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
                    else cameraPermission.launch(Manifest.permission.CAMERA)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    outputView.text = "Database gagal dibuka. Pemindaian dihentikan agar riwayat resi tidak berisiko hilang.\n" + error.message
                    Toast.makeText(this, "Gagal membuka database PRIME BUSINESS.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts.language = Locale("id", "ID")
    }
    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun panel(color: Int, radius: Float = 18f, stroke: Int = 0): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius.toInt()).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }
    }

    private fun buildUi() {
        window.statusBarColor = 0xFFF5F7FB.toInt()
        window.navigationBarColor = 0xFFF5F7FB.toInt()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(18), bars.top + dp(8), dp(18), bars.bottom + dp(8))
            insets
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(7))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.prime_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(58), dp(54)))
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "PRIME BUSINESS"
            textSize = 19f
            letterSpacing = .035f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        })
        brand.addView(TextView(this).apply {
            text = "BY PRIME BEVERAGE"
            textSize = 9f
            letterSpacing = .18f
            setTextColor(0xFFB58A3A.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "● DATA LOKAL"
            textSize = 9f
            letterSpacing = .06f
            setTextColor(0xFF16877D.toInt())
            setPadding(dp(9), dp(7), dp(9), dp(7))
            background = panel(0xFFE5F5F1.toInt(), 20f)
        })
        root.addView(header, LinearLayout.LayoutParams(-1, dp(61)))

        val intro = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        intro.addView(TextView(this).apply {
            text = "Pemindaian Resi"
            textSize = 21f
            setTextColor(0xFF14264D.toInt())
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        })
        intro.addView(TextView(this).apply {
            text = "Pilih jenis kode, lalu arahkan kamera ke label resi."
            textSize = 11f
            setTextColor(0xFF718096.toInt())
        })
        root.addView(intro, LinearLayout.LayoutParams(-1, dp(49)).apply { bottomMargin = dp(8) })

        val skuButton = Button(this).apply {
            text = "MANAJEMEN SKU  •  PRODUK & HARGA"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFE8EEF7.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, SkuManagementActivity::class.java)) }
        }
        root.addView(skuButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val importButton = Button(this).apply {
            text = "IMPORT PESANAN  •  EXCEL MARKETPLACE"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = panel(0xFF16877D.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, MarketplaceImportActivity::class.java)) }
        }
        root.addView(importButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val ordersButton = Button(this).apply {
            text = "DATA PESANAN  •  PENDING & TERKIRIM"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFE0F2FE.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, OrderDataActivity::class.java)) }
        }
        root.addView(ordersButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val dataButton = Button(this).apply {
            text = "DATA & BACKUP  •  HAPUS RIWAYAT"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFFCE7E7.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, DataManagementActivity::class.java)) }
        }
        root.addView(dataButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val financeButton = Button(this).apply {
            text = "KEUANGAN  •  OMZET & LABA"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFFFEBC2.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, FinanceDashboardActivity::class.java)) }
        }
        root.addView(financeButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val marketplaceButton = Button(this).apply {
            text = "POTONGAN MARKETPLACE  •  SHOPEE & TIKTOK"
            isAllCaps = false
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFE8EEF7.toInt(), 13f)
            setOnClickListener { startActivity(Intent(this@MainActivity, MarketplaceSettingsActivity::class.java)) }
        }
        root.addView(marketplaceButton, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(8) })

        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF102B58.toInt(), 0xFF193D70.toInt())
            ).apply { cornerRadius = dp(18).toFloat() }
        }
        summary.addView(TextView(this).apply {
            text = "TOTAL RESI TERSIMPAN"
            textSize = 9f
            letterSpacing = .14f
            setTextColor(0xFFD8E2F0.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        countView = TextView(this).apply {
            textSize = 24f
            setTextColor(0xFFFFD98A.toInt())
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        summary.addView(countView)
        root.addView(summary, LinearLayout.LayoutParams(-1, dp(67)).apply { bottomMargin = dp(9) })

        val modeLabel = TextView(this).apply {
            text = "MODE PEMINDAIAN"
            textSize = 9f
            letterSpacing = .12f
            setTextColor(0xFF64748B.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        root.addView(modeLabel, LinearLayout.LayoutParams(-1, dp(18)))
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qrButton = Button(this).apply {
            text = "QR CODE"; isAllCaps = false; textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setOnClickListener { setMode(1) }
        }
        barcodeButton = Button(this).apply {
            text = "BARCODE"; isAllCaps = false; textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setOnClickListener { setMode(2) }
        }
        modes.addView(qrButton, LinearLayout.LayoutParams(0, dp(43), 1f).apply { marginEnd = dp(5) })
        modes.addView(barcodeButton, LinearLayout.LayoutParams(0, dp(43), 1f).apply { marginStart = dp(5) })
        root.addView(modes, LinearLayout.LayoutParams(-1, dp(43)).apply { bottomMargin = dp(8) })
        updateModes()

        val cameraCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = panel(0xFFFFFFFF.toInt(), 18f, 0xFFE4EAF2.toInt())
        }
        val cameraTitle = TextView(this).apply {
            text = "AREA KAMERA  •  ARAHKAN KE KODE RESI"
            textSize = 9f
            letterSpacing = .07f
            setTextColor(0xFF53647A.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        cameraCard.addView(cameraTitle)
        cameraView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        cameraCard.addView(cameraView, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(cameraCard, LinearLayout.LayoutParams(-1, 0, 1.18f).apply { bottomMargin = dp(8) })

        val listHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listHeader.addView(TextView(this).apply {
            text = "DAFTAR RESI"
            textSize = 10f
            letterSpacing = .12f
            setTextColor(0xFF14264D.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, dp(22), 1f))
        listHeader.addView(TextView(this).apply {
            text = "TERSIMPAN OTOMATIS"
            textSize = 8f
            setTextColor(0xFF16877D.toInt())
        })
        root.addView(listHeader)
        val scroll = ScrollView(this).apply {
            background = panel(0xFFFFFFFF.toInt(), 14f, 0xFFE4EAF2.toInt())
            clipToPadding = false
        }
        outputView = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF25364D.toInt())
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        scroll.addView(outputView)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, .72f).apply { topMargin = dp(3); bottomMargin = dp(8) })

        finishButton = Button(this).apply {
            text = "SELESAI SCAN"
            isAllCaps = false
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt())
            background = panel(0xFF102B58.toInt(), 15f)
            setOnClickListener { finishScan() }
        }
        root.addView(finishButton, LinearLayout.LayoutParams(-1, dp(47)).apply { bottomMargin = dp(4) })
        exportButton = Button(this).apply {
            text = "SIMPAN HASIL KE EXCEL"
            isAllCaps = false
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            background = panel(0xFFFFD98A.toInt(), 15f)
            visibility = View.GONE
            setOnClickListener {
                createExcel.launch("PRIME_Scanner_Resi_" + batchDate.replace("-", "") + ".xlsx")
            }
        }
        root.addView(exportButton, LinearLayout.LayoutParams(-1, dp(47)).apply { bottomMargin = dp(4) })
        resetButton = Button(this).apply {
            text = "RESET / MULAI SCAN BARU"
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFF53647A.toInt())
            background = panel(0xFFE8EDF4.toInt(), 14f)
            visibility = View.GONE
            setOnClickListener { confirmReset() }
        }
        root.addView(resetButton, LinearLayout.LayoutParams(-1, dp(42)))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun updateModes() {
        val active = 0xFF102B58.toInt()
        val idle = 0xFFFFFFFF.toInt()
        qrButton.background = panel(if (mode == 1) active else idle, 13f, if (mode == 1) 0 else 0xFFD9E1EC.toInt())
        qrButton.setTextColor(if (mode == 1) 0xFFFFFFFF.toInt() else 0xFF53647A.toInt())
        barcodeButton.background = panel(if (mode == 2) active else idle, 13f, if (mode == 2) 0 else 0xFFD9E1EC.toInt())
        barcodeButton.setTextColor(if (mode == 2) 0xFFFFFFFF.toInt() else 0xFF53647A.toInt())
    }
    private fun setMode(value: Int) {
        if (accepted || mode == value) return
        mode = value
        getSharedPreferences("prime_scanner", MODE_PRIVATE).edit().putInt("mode", mode).apply()
        lastDetected = ""
        makeScanner()
        updateModes()
        outputView.text = if (mode == 1) "Mode QR aktif." else "Mode barcode aktif."
    }
    private fun makeScanner() {
        val formats = if (mode == 1) Barcode.FORMAT_QR_CODE else
            Barcode.FORMAT_CODE_128 or Barcode.FORMAT_CODE_39 or Barcode.FORMAT_CODE_93 or
            Barcode.FORMAT_CODABAR or Barcode.FORMAT_EAN_13 or Barcode.FORMAT_EAN_8 or
            Barcode.FORMAT_ITF or Barcode.FORMAT_UPC_A or Barcode.FORMAT_UPC_E
        val next = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(formats).build())
        val old = scanner
        scanner = next
        old?.close()
    }
    private fun startCamera() {
        makeScanner()
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            cameraProvider = provider
            val cameraPreview = Preview.Builder().build().also { it.setSurfaceProvider(cameraView.surfaceProvider) }
            val useCase = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis = useCase
            useCase.setAnalyzer(executor) { image ->
                val media = image.image
                val activeScanner = scanner
                if (media == null || accepted || activeScanner == null) image.close()
                else activeScanner.process(InputImage.fromMediaImage(media, image.imageInfo.rotationDegrees))
                    .addOnSuccessListener { codes ->
                        if (codes.isEmpty()) lastDetected = ""
                        codes.forEach { code -> extract(code).takeIf { it.isNotBlank() }?.let { addNumber(it) } }
                    }
                    .addOnFailureListener { lastDetected = "" }
                    .addOnCompleteListener { image.close() }
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, useCase)
            } catch (e: Exception) { Toast.makeText(this, "Kamera gagal: " + e.message, Toast.LENGTH_LONG).show() }
        }, ContextCompat.getMainExecutor(this))
    }
    private fun extract(code: Barcode): String {
        val raw = code.rawValue?.trim().orEmpty()
        if (raw.isBlank()) return ""
        return Regex("[A-Za-z0-9]{8,30}").findAll(raw.uppercase(Locale.ROOT))
            .map { it.value }.filter { it.any(Char::isDigit) }.maxByOrNull { it.length }.orEmpty()
    }
    private fun addNumber(value: String) {
        if (accepted || value == lastDetected) return
        lastDetected = value
        runOnUiThread {
            if (accepted) return@runOnUiThread
            if (shippedHistory.contains(value)) {
                showDuplicate(value)
                return@runOnUiThread
            }
            if (!pendingWrites.add(value)) return@runOnUiThread

            // Persist first. The UI only reports success after Room confirms the insert.
            databaseExecutor.execute {
                val inserted = try {
                    database.shipmentDao().insertIfNew(
                        ShipmentEntity(
                            trackingNumber = value,
                            shippedDate = batchDate,
                            scannedAt = System.currentTimeMillis(),
                            scanMode = if (mode == 1) "QR" else "BARCODE"
                        )
                    )
                } catch (_: Exception) {
                    -1L
                }
                val financeMessage = if (inserted >= 0L) {
                    try {
                        ShipmentFinancialProcessor(database).process(value).message
                    } catch (error: Exception) {
                        "Resi tersimpan, tetapi proses keuangan gagal: " + (error.message ?: "kesalahan database")
                    }
                } else ""
                runOnUiThread {
                    pendingWrites.remove(value)
                    if (inserted >= 0L) {
                        shippedHistory.add(value)
                        numbers.add(value)
                        tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 320)
                        outputView.text = "SCAN BERHASIL ✓\n" + value + "\n" + financeMessage + "\n\n" + numbers.toList().asReversed().joinToString("\n")
                        saveNumbers()
                        refreshCount()
                    } else {
                        // Either a concurrent duplicate or a database write error; never claim success.
                        val exists = shippedHistory.contains(value)
                        if (exists) showDuplicate(value)
                        else {
                            lastDetected = ""
                            outputView.text = "GAGAL MENYIMPAN RESI\n$value\nSilakan coba lagi. Data belum dihitung."
                            Toast.makeText(this, "Resi belum tersimpan ke database.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun showDuplicate(value: String) {
        tone.startTone(ToneGenerator.TONE_SUP_ERROR, 550)
        if (ttsReady) tts.speak("Resi double", TextToSpeech.QUEUE_FLUSH, null, "duplicate")
        outputView.text = "RESI DOUBLE! ✕\n" + value + "\nSudah pernah dikirim sebelumnya dan tidak ditambahkan.\n\n" +
            numbers.toList().asReversed().joinToString("\n")
    }
    private fun saveNumbers() {
        // Scan history now lives in Room; preferences retain only lightweight UI settings.
        getSharedPreferences("prime_scanner", MODE_PRIVATE).edit()
            .putString("batch_date", batchDate)
            .putInt("mode", mode)
            .apply()
    }
    private fun refreshCount() { countView.text = "JUMLAH RESI UNIK: " + numbers.size }
    private fun refresh() {
        refreshCount()
        outputView.text = if (numbers.isEmpty()) {
            "REKAP HARI INI • $batchDate\nBelum ada resi yang discan. Pesanan yang belum dikirim tetap diproses pada hari berikutnya dari data marketplace."
        } else {
            "REKAP PENGIRIMAN HARI INI • $batchDate\n" + numbers.toList().asReversed().joinToString("\n")
        }
    }
    private fun finishScan() {
        if (numbers.isEmpty()) {
            Toast.makeText(this, "Belum ada resi yang discan.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this).setTitle("Selesaikan sesi scan?")
            .setMessage("Total " + numbers.size + " resi unik. Kamera akan dijeda dan hasil siap disimpan.")
            .setNegativeButton("LANJUT SCAN", null)
            .setPositiveButton("SELESAI") { _, _ ->
                accepted = true
                lastDetected = ""
                finishButton.visibility = View.GONE
                qrButton.isEnabled = false
                barcodeButton.isEnabled = false
                exportButton.visibility = View.VISIBLE
                resetButton.visibility = View.VISIBLE
                analysis?.clearAnalyzer()
                outputView.text = "PENGIRIMAN HARI INI SELESAI ✓\nTanggal: " + batchDate + "\nTotal " + numbers.size + " resi unik.\nExcel hanya berisi resi yang discan hari ini."
            }.show()
    }
    private fun confirmReset() {
        AlertDialog.Builder(this).setTitle("Reset daftar resi?")
            .setMessage("Daftar sesi hari ini akan dikosongkan, tetapi riwayat resi yang sudah pernah dikirim tetap disimpan agar tidak bisa discan ulang.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("RESET") { _, _ -> newBatch() }.show()
    }
    private fun newBatch() {
        // Keep today's permanent shipment list; resetting the camera session must not erase shipped data.
        saveNumbers()
        accepted = false
        lastDetected = ""
        finishButton.visibility = View.VISIBLE
        qrButton.isEnabled = true
        barcodeButton.isEnabled = true
        exportButton.visibility = View.GONE
        resetButton.visibility = View.GONE
        refresh()
        startCamera()
        Toast.makeText(this, "Daftar hari ini direset. Riwayat pengiriman tetap aman.", Toast.LENGTH_SHORT).show()
    }
    private fun saveExcel(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.use { writeXlsx(it, numbers.toList()) }
                ?: throw IllegalStateException("File tidak bisa ditulis.")
            Toast.makeText(this, "Excel berhasil disimpan.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { Toast.makeText(this, "Gagal menyimpan Excel: " + e.message, Toast.LENGTH_LONG).show() }
    }
    private fun writeXlsx(output: java.io.OutputStream, data: List<String>) {
        ZipOutputStream(output).use { zip ->
            fun entry(path: String, value: String) {
                zip.putNextEntry(ZipEntry(path)); zip.write(value.toByteArray(Charsets.UTF_8)); zip.closeEntry()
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
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Hasil Scan Resi" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
            val sheet = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                append("""<row r="1"><c r="A1" t="inlineStr"><is><t>Tanggal Kirim</t></is></c><c r="B1" t="inlineStr"><is><t>No.</t></is></c><c r="C1" t="inlineStr"><is><t>Nomor Resi</t></is></c></row>""")
                data.forEachIndexed { index, number ->
                    val row = index + 2
                    append("<row r=\"" + row + "\"><c r=\"A" + row + "\" t=\"inlineStr\"><is><t>" + batchDate +
                        "</t></is></c><c r=\"B" + row + "\" t=\"n\"><v>" + (index + 1) +
                        "</v></c><c r=\"C" + row + "\" t=\"inlineStr\"><is><t>" + esc(number) +
                        "</t></is></c></row>")
                }
                append("</sheetData></worksheet>")
            }
            entry("xl/worksheets/sheet1.xml", sheet)
        }
    }
    override fun onResume() {
        super.onResume()
        if (!databaseLoaded || !::database.isInitialized) return
        accepted = true
        databaseExecutor.execute {
            try {
                val allTracking = database.shipmentDao().getAllTrackingNumbers()
                val todaysTracking = database.shipmentDao().getTrackingNumbersForDate(todayKey())
                runOnUiThread {
                    shippedHistory.clear()
                    shippedHistory.addAll(allTracking)
                    numbers.clear()
                    numbers.addAll(todaysTracking)
                    accepted = false
                    refresh()
                }
            } catch (_: Exception) {
                runOnUiThread { accepted = false }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraProvider?.unbindAll()
        scanner?.close()
        tts.stop()
        tts.shutdown()
        tone.release()
        executor.shutdown()
        databaseExecutor.shutdown()
    }
}
