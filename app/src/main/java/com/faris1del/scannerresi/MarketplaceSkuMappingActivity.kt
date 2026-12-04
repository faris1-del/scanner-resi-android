package com.faris1del.scannerresi

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.MarketplaceSkuMappingEntity
import com.faris1del.scannerresi.data.MappedMarketplaceSku
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.finance.ShipmentFinancialProcessor
import com.faris1del.scannerresi.finance.ShipmentFinanceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MarketplaceSkuMappingActivity : AppCompatActivity() {
    private lateinit var list: LinearLayout
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        root.addView(TextView(this).apply {
            text = "PEMETAAN SKU MARKETPLACE"
            textSize = 21f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Cocokkan SKU/nama produk marketplace ke kode SKU PRIME. Pemetaan disimpan untuk impor berikutnya."
            textSize = 13f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(8), 0, dp(14))
        })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "SELESAI"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        setContentView(root)
        loadCandidates()
    }

    private fun loadCandidates() {
        lifecycleScope.launch {
            val (candidates, mappings) = withContext(Dispatchers.IO) {
                database.marketplaceSkuMappingDao().getUnmappedCandidates() to database.marketplaceSkuMappingDao().getAllMappings()
            }
            list.removeAllViews()
            list.addView(sectionTitle("BELUM DIPETAKAN (${candidates.size})"))
            if (candidates.isEmpty()) {
                list.addView(TextView(this@MarketplaceSkuMappingActivity).apply {
                    text = "Semua produk pending sudah dipetakan ke SKU PRIME."
                    textSize = 14f
                    setPadding(0, dp(8), 0, dp(14))
                })
            }
            candidates.forEach { candidate ->
                list.addView(Button(this@MarketplaceSkuMappingActivity).apply {
                    isAllCaps = false
                    text = "${candidate.marketplace}\n${candidate.productName}\nSKU marketplace: ${candidate.externalKey} • ${candidate.lineCount} baris\nTEKAN UNTUK PILIH SKU PRIME"
                    setOnClickListener { choosePrimeSku(candidate.marketplace, candidate.externalKey, candidate.productName) }
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
            list.addView(sectionTitle("PEMETAAN TERSIMPAN (${mappings.size})"))
            if (mappings.isEmpty()) {
                list.addView(TextView(this@MarketplaceSkuMappingActivity).apply {
                    text = "Belum ada pemetaan tersimpan."
                    textSize = 13f
                    setPadding(0, dp(8), 0, dp(12))
                })
            }
            mappings.forEach { mapping ->
                list.addView(Button(this@MarketplaceSkuMappingActivity).apply {
                    isAllCaps = false
                    text = "${mapping.marketplace}\\n${mapping.externalKey} → ${mapping.primeSkuCode}\\n${mapping.primeProductName}\\nTEKAN UNTUK UBAH PEMETAAN"
                    setOnClickListener { choosePrimeSku(mapping.marketplace, mapping.externalKey, mapping.externalKey) }
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        }
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(0xFF102B58.toInt())
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(0, dp(14), 0, dp(8))
    }

    private fun choosePrimeSku(marketplace: String, externalKey: String, productName: String) {
        lifecycleScope.launch {
            val skus = withContext(Dispatchers.IO) { database.skuDao().getActive() }
            if (skus.isEmpty()) {
                Toast.makeText(this@MarketplaceSkuMappingActivity, "Buat SKU PRIME aktif terlebih dahulu di Manajemen SKU.", Toast.LENGTH_LONG).show()
                return@launch
            }
            val labels = skus.map { "${it.skuCode} — ${it.productName}" }.toTypedArray()
            AlertDialog.Builder(this@MarketplaceSkuMappingActivity)
                .setTitle("Pilih SKU PRIME")
                .setItems(labels) { _, which ->
                    val selected = skus[which]
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            database.runInTransaction {
                                database.marketplaceSkuMappingDao().save(
                                    MarketplaceSkuMappingEntity(marketplace, externalKey, selected.skuCode, System.currentTimeMillis())
                                )
                                database.marketplaceSkuMappingDao().applyToPendingLines(marketplace, externalKey, selected.skuCode)
                            }
                            var recorded = 0
                            database.shipmentDao().getAllShipments().forEach { shipment ->
                                if (ShipmentFinancialProcessor(database).process(shipment.trackingNumber) is ShipmentFinanceStatus.Recorded) {
                                    recorded++
                                }
                            }
                            recorded
                        }
                        Toast.makeText(this@MarketplaceSkuMappingActivity, "$productName dipetakan ke ${selected.skuCode}. Transaksi keuangan baru: $result", Toast.LENGTH_LONG).show()
                        loadCandidates()
                    }
                }
                .setNegativeButton("BATAL", null)
                .show()
        }
    }
}
