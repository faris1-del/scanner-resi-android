package com.faris1del.scannerresi

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var resultView: TextView
    private lateinit var countView: TextView
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val scanner by lazy {
        BarcodeScanning.getClient()
    }
    private val savedNumbers = linkedSetOf<String>()
    @Volatile private var lastDetected = ""

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else resultView.text =
            "Izin kamera diperlukan untuk memindai nomor resi."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedNumbers.addAll(
            getSharedPreferences("scanner_resi", MODE_PRIVATE)
                .getString("numbers", "")
                .orEmpty()
                .lines()
                .filter { it.isNotBlank() }
        )
        buildScreen()
        refreshResults()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 18, 16, 12)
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
            setPadding(0, 6, 0, 12)
        }
        root.addView(subtitle, LinearLayout.LayoutParams(-1, -2))

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(
            previewView,
            LinearLayout.LayoutParams(-1, 0, 1f).apply {
                bottomMargin = 12
            }
        )

        countView = TextView(this).apply {
            textSize = 16f
            setTextColor(0xFF111827.toInt())
            setPadding(0, 8, 0, 8)
        }
        root.addView(countView, LinearLayout.LayoutParams(-1, -2))

        resultView = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF111827.toInt())
            setPadding(10, 10, 10, 10)
            setBackgroundColor(0xFFF1F5F9.toInt())
            text = "Hasil scan akan muncul di sini."
        }
        root.addView(
            resultView,
            LinearLayout.LayoutParams(-1, 0, 0.7f).apply {
                bottomMargin = 10
            }
        )

        val clearButton = Button(this).apply {
            text = "HAPUS DAFTAR"
            setOnClickListener {
                savedNumbers.clear()
                lastDetected = ""
                saveNumbers()
                refreshResults()
            }
        }
        root.addView(clearButton, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    imageProxy.close()
                } else {
                    val image = InputImage.fromMediaImage(
                        mediaImage,
                        imageProxy.imageInfo.rotationDegrees
                    )
                    scanner.process(image)
                        .addOnSuccessListener { barcodes ->
                            barcodes.forEach { barcode ->
                                val number = extractTrackingNumber(barcode)
                                if (number.isNotBlank()) addNumber(number)
                            }
                        }
                        .addOnCompleteListener {
                            imageProxy.close()
                        }
                }
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            } catch (error: Exception) {
                resultView.text = "Kamera tidak bisa dijalankan: ${error.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun extractTrackingNumber(barcode: Barcode): String {
        val raw = barcode.rawValue?.trim().orEmpty()
        if (raw.isBlank()) return ""

        // QR tertentu berisi tautan; ambil parameter yang memang menunjukkan nomor resi.
        try {
            val uri = Uri.parse(raw)
            val keys = listOf("awb", "waybill", "tracking", "tracking_number", "resi", "code")
            for (key in keys) {
                val value = uri.getQueryParameter(key)?.trim().orEmpty()
                if (isTrackingCandidate(value)) return normalize(value)
            }
        } catch (_: Exception) {
        }

        val candidates = Regex("[A-Za-z0-9]{8,30}")
            .findAll(raw.uppercase())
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
        value.uppercase().filter { it.isLetterOrDigit() }

    private fun addNumber(number: String) {
        if (number == lastDetected) return
        lastDetected = number
        runOnUiThread {
            if (savedNumbers.add(number)) {
                saveNumbers()
                refreshResults()
            } else {
                resultView.text = "Nomor sudah pernah discan:\n$number"
            }
        }
    }

    private fun saveNumbers() {
        getSharedPreferences("scanner_resi", MODE_PRIVATE)
            .edit()
            .putString("numbers", savedNumbers.joinToString("\n"))
            .apply()
    }

    private fun refreshResults() {
        countView.text = "Jumlah resi tersimpan: ${savedNumbers.size}"
        resultView.text = if (savedNumbers.isEmpty()) {
            "Belum ada nomor resi. Arahkan kamera ke barcode atau QR."
        } else {
            savedNumbers.toList().asReversed().take(30).joinToString("\n")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scanner.close()
        cameraExecutor.shutdown()
    }
}
