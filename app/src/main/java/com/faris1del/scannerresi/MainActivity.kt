package com.faris1del.scannerresi

import android.Manifest
import android.content.pm.PackageManager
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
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
    private val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private val numbers = linkedSetOf<String>()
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
        val prefs = getSharedPreferences("prime_scanner", MODE_PRIVATE)
        numbers.addAll(prefs.getString("numbers", "").orEmpty().lines().filter { it.isNotBlank() })
        mode = prefs.getInt("mode", 2)
        buildUi()
        refresh()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }
    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) tts.language = Locale("id", "ID")
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setBackgroundColor(0xFFF8FAFC.toInt())
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(16), bars.top + dp(10), dp(16), bars.bottom + dp(10))
            insets
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = ImageView(this).apply { setImageResource(R.drawable.prime_logo); scaleType = ImageView.ScaleType.FIT_CENTER }
        header.addView(logo, LinearLayout.LayoutParams(dp(66), dp(50)))
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "PRIME SCANNER"; textSize = 20f; setTextColor(0xFF14264D.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        brand.addView(TextView(this).apply {
            text = "BEVERAGE DISTRIBUTION"; textSize = 9f; letterSpacing = .15f; setTextColor(0xFF987331.toInt())
        })
        header.addView(brand)
        root.addView(header)
        root.addView(TextView(this).apply {
            text = "Pilih jenis kode sebelum memindai"; textSize = 13f
            setTextColor(0xFF64748B.toInt()); setPadding(0, dp(5), 0, dp(5))
        })
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qrButton = Button(this).apply { text = "QR CODE"; isAllCaps = false; setOnClickListener { setMode(1) } }
        barcodeButton = Button(this).apply { text = "BARCODE"; isAllCaps = false; setOnClickListener { setMode(2) } }
        modes.addView(qrButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(5) })
        modes.addView(barcodeButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginStart = dp(5) })
        root.addView(modes)
        updateModes()
        cameraView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        root.addView(cameraView, LinearLayout.LayoutParams(-1, 0, 1.2f).apply { topMargin = dp(8); bottomMargin = dp(8) })
        countView = TextView(this).apply {
            textSize = 18f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF14264D.toInt()); setPadding(0, dp(4), 0, dp(6))
        }
        root.addView(countView)
        val scroll = ScrollView(this)
        outputView = TextView(this).apply {
            textSize = 15f; setTextColor(0xFF172033.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(0xFFEFF3F8.toInt())
        }
        scroll.addView(outputView)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, .85f).apply { bottomMargin = dp(8) })
        finishButton = Button(this).apply {
            text = "SELESAI SCAN"; isAllCaps = false; setTextColor(-1)
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF14264D.toInt())
            setOnClickListener { finishScan() }
        }
        root.addView(finishButton, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(5) })
        exportButton = Button(this).apply {
            text = "SIMPAN HASIL KE EXCEL"; isAllCaps = false; setTextColor(-1)
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF987331.toInt())
            visibility = View.GONE
            setOnClickListener {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                createExcel.launch("PRIME_Scanner_Resi_" + stamp + ".xlsx")
            }
        }
        root.addView(exportButton, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(5) })
        resetButton = Button(this).apply {
            text = "RESET / MULAI SCAN BARU"; isAllCaps = false; visibility = View.GONE
            setOnClickListener { confirmReset() }
        }
        root.addView(resetButton, LinearLayout.LayoutParams(-1, dp(46)))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }
    private fun updateModes() {
        val active = 0xFF14264D.toInt()
        val idle = 0xFFE2E8F0.toInt()
        qrButton.backgroundTintList = android.content.res.ColorStateList.valueOf(if (mode == 1) active else idle)
        qrButton.setTextColor(if (mode == 1) -1 else 0xFF334155.toInt())
        barcodeButton.backgroundTintList = android.content.res.ColorStateList.valueOf(if (mode == 2) active else idle)
        barcodeButton.setTextColor(if (mode == 2) -1 else 0xFF334155.toInt())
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
            if (numbers.add(value)) {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 320)
                outputView.text = "SCAN BERHASIL ✓\n" + value + "\n\n" + numbers.toList().asReversed().joinToString("\n")
                saveNumbers()
                refreshCount()
            } else {
                tone.startTone(ToneGenerator.TONE_SUP_ERROR, 550)
                if (ttsReady) tts.speak("Resi double", TextToSpeech.QUEUE_FLUSH, null, "duplicate")
                outputView.text = "RESI DOUBLE! ✕\n" + value + "\nTidak ditambahkan lagi.\n\n" +
                    numbers.toList().asReversed().joinToString("\n")
            }
        }
    }
    private fun saveNumbers() {
        getSharedPreferences("prime_scanner", MODE_PRIVATE).edit().putString("numbers", numbers.joinToString("\n")).apply()
    }
    private fun refreshCount() { countView.text = "JUMLAH RESI UNIK: " + numbers.size }
    private fun refresh() {
        refreshCount()
        outputView.text = if (numbers.isEmpty()) "Belum ada resi. Pilih QR CODE atau BARCODE, lalu arahkan kamera ke label."
        else numbers.toList().asReversed().joinToString("\n")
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
                outputView.text = "SESI SCAN SELESAI ✓\nTotal " + numbers.size + " resi unik.\nTekan SIMPAN HASIL KE EXCEL."
            }.show()
    }
    private fun confirmReset() {
        AlertDialog.Builder(this).setTitle("Reset daftar resi?")
            .setMessage("Semua nomor pada sesi ini akan dihapus. Ekspor dulu jika masih diperlukan.")
            .setNegativeButton("BATAL", null)
            .setPositiveButton("RESET") { _, _ -> newBatch() }.show()
    }
    private fun newBatch() {
        numbers.clear()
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
        Toast.makeText(this, "Daftar direset. Siap scan baru.", Toast.LENGTH_SHORT).show()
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
                append("""<row r="1"><c r="A1" t="inlineStr"><is><t>No.</t></is></c><c r="B1" t="inlineStr"><is><t>Nomor Resi</t></is></c></row>""")
                data.forEachIndexed { index, number ->
                    val row = index + 2
                    append("<row r=\"" + row + "\"><c r=\"A" + row + "\" t=\"n\"><v>" + (index + 1) +
                        "</v></c><c r=\"B" + row + "\" t=\"inlineStr\"><is><t>" + esc(number) +
                        "</t></is></c></row>")
                }
                append("</sheetData></worksheet>")
            }
            entry("xl/worksheets/sheet1.xml", sheet)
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
    }
}