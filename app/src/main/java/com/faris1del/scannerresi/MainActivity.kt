package com.faris1del.scannerresi

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var resultView: TextView
    private lateinit var countView: TextView
    private lateinit var acceptButton: Button
    private lateinit var downloadButton: Button
    private lateinit var clearButton: Button
    private lateinit var cameraProvider: ProcessCameraProvider
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
    private val savedNumbers = linkedSetOf<String>()
    @Volatile private var lastDetected = ""
    @Volatile private var accepted = false

    private val scanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else resultView.text =
            "Izin kamera diperlukan untuk memindai nomor resi."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refreshResults()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 12)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        val title = TextView(this).apply {
            text = "SCANNER RESI"
            textSize = 24f
            setTextColor(0xFF172554.toInt())
            gravity = Gravity.CENTER
        }
        root.addView(title, LinearLayout.LayoutParams(-1, -2))
        val subtitle = TextView(this).apply {
            text = "Arahkan kamera ke barcode atau QR resi"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 10)
        }
        root.addView(subtitle, LinearLayout.LayoutParams(-1, -2))

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, LinearLayout.LayoutParams(-1, 0, 1.25f))

        countView = TextView(this).apply {
            textSize = 16f
            setTextColor(0xFF111827.toInt())
            setPadding(0, 8, 0, 6)
        }
        root.addView(countView, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this)
        resultView = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF111827.toInt())
            setPadding(10, 10, 10, 10)
            setBackgroundColor(0xFFF1F5F9.toInt())
        }
        scroll.addView(resultView)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 0.8f).apply {
            bottomMargin = 8
        })

        acceptButton = Button(this).apply {
            text = "ACCEPT / SELESAI SCAN"
            setOnClickListener { acceptScans() }
        }
        root.addView(acceptButton, LinearLayout.LayoutParams(-1, -2))

        downloadButton = Button(this).apply {
            text = "DOWNLOAD EXCEL"
            visibility = View.GONE
            setOnClickListener { exportExcel() }
        }
        root.addView(downloadButton, LinearLayout.LayoutParams(-1, -2))

        clearButton = Button(this).apply {
            text = "MULAI SCAN BARU"
            visibility = View.GONE
            setOnClickListener { startNewBatch() }
        }
        root.addView(clearButton, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            cameraProvider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { proxy ->
                val mediaImage = proxy.image
                if (mediaImage == null || accepted) {
                    proxy.close()
                } else {
                    val input = InputImage.fromMediaImage(
                        mediaImage, proxy.imageInfo.rotationDegrees
                    )
                    scanner.process(input)
                        .addOnSuccessListener { barcodes ->
                            if (barcodes.isEmpty()) lastDetected = ""
                            barcodes.forEach { barcode ->
                                val number = extractTrackingNumber(barcode)
                                if (number.isNotBlank()) addNumber(number)
                            }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                )
            } catch (error: Exception) {
                resultView.text = "Kamera tidak bisa dijalankan: ${error.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun extractTrackingNumber(barcode: Barcode): String {
        val raw = barcode.rawValue?.trim().orEmpty()
        if (raw.isBlank()) return ""
        try {
            val uri = Uri.parse(raw)
            val keys = listOf("awb", "waybill", "tracking", "tracking_number", "resi", "code")
            for (key in keys) {
                val value = uri.getQueryParameter(key)?.trim().orEmpty()
                if (isTrackingCandidate(value)) return normalize(value)
            }
        } catch (_: Exception) { }

        val candidates = Regex("[A-Za-z0-9]{8,30}")
            .findAll(raw.uppercase(Locale.ROOT))
            .map { it.value }
            .filter { it.any(Char::isDigit) }
            .toList()
        return candidates.maxByOrNull { it.length }.orEmpty()
    }

    private fun isTrackingCandidate(value: String): Boolean {
        val cleaned = normalize(value)
        return cleaned.length in 8..30 && cleaned.any(Char::isDigit) &&
            cleaned.all { it.isLetterOrDigit() }
    }

    private fun normalize(value: String): String =
        value.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    private fun addNumber(number: String) {
        if (accepted || number == lastDetected) return
        lastDetected = number
        runOnUiThread {
            if (accepted) return@runOnUiThread
            if (savedNumbers.add(number)) {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 140)
                resultView.text = "BERHASIL DISCAN ✓\n$number\n\n" +
                    savedNumbers.toList().asReversed().joinToString("\n")
                refreshCount()
            } else {
                tone.startTone(ToneGenerator.TONE_PROP_NACK, 220)
                resultView.text = "RESI DUPLIKAT! TIDAK DITAMBAHKAN ✕\n$number\n\n" +
                    savedNumbers.toList().asReversed().joinToString("\n")
            }
        }
    }

    private fun refreshCount() {
        countView.text = "Jumlah resi unik: ${savedNumbers.size}"
    }

    private fun refreshResults() {
        refreshCount()
        resultView.text = if (savedNumbers.isEmpty()) {
            "Belum ada nomor resi. Arahkan kamera ke barcode atau QR."
        } else savedNumbers.toList().asReversed().joinToString("\n")
    }

    private fun acceptScans() {
        if (savedNumbers.isEmpty()) {
            Toast.makeText(this, "Belum ada resi yang discan.", Toast.LENGTH_SHORT).show()
            return
        }
        accepted = true
        lastDetected = ""
        acceptButton.visibility = View.GONE
        downloadButton.visibility = View.VISIBLE
        clearButton.visibility = View.VISIBLE
        resultView.text = "SCAN DITERIMA ✓\nTotal ${savedNumbers.size} resi unik.\nTekan DOWNLOAD EXCEL untuk menyimpan hasil."
        Toast.makeText(this, "Scan diterima. Siap download Excel.", Toast.LENGTH_LONG).show()
    }

    private fun startNewBatch() {
        savedNumbers.clear()
        accepted = false
        lastDetected = ""
        acceptButton.visibility = View.VISIBLE
        downloadButton.visibility = View.GONE
        clearButton.visibility = View.GONE
        refreshResults()
        Toast.makeText(this, "Daftar baru siap discan.", Toast.LENGTH_SHORT).show()
    }

    private fun exportExcel() {
        try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "Hasil_Scan_Resi_$stamp.xlsx"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Tidak bisa membuat file di folder Download")
            contentResolver.openOutputStream(uri)?.use { output ->
                writeXlsx(output, savedNumbers.toList())
            } ?: throw IllegalStateException("Tidak bisa menulis file Excel")
            Toast.makeText(this, "Excel tersimpan di folder Download: $fileName", Toast.LENGTH_LONG).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Gagal membuat Excel: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeXlsx(output: java.io.OutputStream, numbers: List<String>) {
        ZipOutputStream(output).use { zip ->
            fun entry(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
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
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")
            entry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Hasil Scan Resi" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            entry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""")
            val rows = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                fun cell(ref: String, value: String) {
                    val escaped = value.replace("&", "&amp;").replace("<", "&lt;")
                        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
                    append("""<row r="${ref.filter { it.isDigit() }}"><c r="$ref" t="inlineStr"><is><t xml:space="preserve">$escaped</t></is></c></row>""")
                }
                cell("A1", "No.")
                // Rewrite data rows as complete row elements below.
                append("</sheetData></worksheet>")
            }
            val sheet = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                fun xml(v: String) = v.replace("&", "&amp;").replace("<", "&lt;")
                    .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
                append("""<row r="1"><c r="A1" t="inlineStr"><is><t>No.</t></is></c><c r="B1" t="inlineStr"><is><t>Nomor Resi</t></is></c></row>""")
                numbers.forEachIndexed { index, number ->
                    val row = index + 2
                    append("""<row r="$row"><c r="A$row" t="n"><v>${index + 1}</v></c><c r="B$row" t="inlineStr"><is><t>${xml(number)}</t></is></c></row>""")
                }
                append("</sheetData></worksheet>")
            }
            entry("xl/worksheets/sheet1.xml", sheet)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scanner.close()
        tone.release()
        cameraExecutor.shutdown()
    }
}
