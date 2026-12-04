package com.faris1del.scannerresi

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.FinancePeriodSummary
import com.faris1del.scannerresi.data.PrimeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FinanceDashboardActivity : AppCompatActivity() {
    private lateinit var content: LinearLayout
    private lateinit var periodLabel: TextView
    private val database by lazy { PrimeDatabase.getInstance(applicationContext) }
    private var selectedPeriod = "DAY"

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
        val now = Date()
        val (pattern, label) = when (selectedPeriod) {
            "MONTH" -> SimpleDateFormat("yyyy-MM", Locale.US).format(now) + "%" to SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(now)
            "YEAR" -> SimpleDateFormat("yyyy", Locale.US).format(now) + "%" to SimpleDateFormat("yyyy", Locale.US).format(now)
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now) + "%" to SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID")).format(now)
        }
        periodLabel.text = "PERIODE: $label"
        content.removeAllViews()
        content.addView(TextView(this).apply { text = "Menghitung transaksi..."; textSize = 14f })
        lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) { database.shipmentLineDao().getPeriodSummary(pattern) }
            render(summary)
        }
    }

    private fun render(s: FinancePeriodSummary) {
        content.removeAllViews()
        addMetric("OMZET KOTOR", rupiah(s.grossRevenue), true)
        addMetric("OMZET BERSIH", rupiah(s.netRevenue), true)
        addMetric("LABA BERSIH", rupiah(s.netProfit), true)
        addMetric("HPP PRODUK", rupiah(s.hppTotal))
        addMetric("BIAYA PACKING", rupiah(s.packingTotal))
        addMetric("PPh", rupiah(s.pphTotal))
        addMetric("BIAYA LAYANAN", rupiah(s.serviceFeeTotal))
        addMetric("AFFILIATE", rupiah(s.affiliateTotal))
        addMetric("POTONGAN LAIN", rupiah(s.otherFeeTotal))
        addMetric("RESI TERSCAN", s.shipmentCount.toString())
        addMetric("RESI SUDAH DIHITUNG", s.financialShipmentCount.toString())
        addMetric("PRODUK TERJUAL", s.productUnits.toString())
        if (s.shipmentCount > s.financialShipmentCount) {
            content.addView(TextView(this).apply {
                text = "Ada ${s.shipmentCount - s.financialShipmentCount} resi belum memiliki transaksi keuangan. Periksa impor pesanan, pengaturan marketplace, dan pemetaan SKU."
                textSize = 12f
                setTextColor(0xFF9A5B12.toInt())
                setPadding(0, dp(10), 0, dp(10))
            })
        }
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
