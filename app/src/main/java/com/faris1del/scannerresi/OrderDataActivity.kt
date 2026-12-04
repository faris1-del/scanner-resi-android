package com.faris1del.scannerresi

import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.data.OrderOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

class OrderDataActivity : AppCompatActivity() {
    private val dao by lazy { PrimeDatabase.getInstance(applicationContext).pendingOrderDao() }
    private lateinit var list: LinearLayout
    private lateinit var summary: TextView
    private lateinit var filter: Spinner
    private lateinit var marketplaceFilter: Spinner
    private lateinit var search: EditText

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "DATA PESANAN"
            textSize = 21f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Pantau pesanan marketplace, status pengiriman, dan SKU yang belum dipetakan."
            textSize = 12f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(5), 0, dp(10))
        })
        filter = Spinner(this)
        filter.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Semua pesanan", "PENDING • Belum dikirim", "SHIPPED • Sudah dikirim"))
        root.addView(filter, LinearLayout.LayoutParams(-1, dp(46)))
        marketplaceFilter = Spinner(this)
        marketplaceFilter.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Semua marketplace", "Shopee", "TikTok Shop", "Tokopedia"))
        root.addView(marketplaceFilter, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(5) })
        search = EditText(this).apply {
            hint = "Cari nomor pesanan atau resi"
            setSingleLine(true)
            textSize = 13f
            setPadding(dp(12), 0, dp(12), 0)
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(7) })
        summary = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFF53647A.toInt())
            setPadding(0, dp(10), 0, dp(8))
        }
        root.addView(summary)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "KEMBALI"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
        setContentView(root)
        filter.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) = loadOrders()
        }
        marketplaceFilter.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) = loadOrders()
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = loadOrders()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        loadOrders()
    }

    private fun loadOrders() {
        if (!::list.isInitialized || !::filter.isInitialized) return
        val status = when (filter.selectedItemPosition) { 1 -> "PENDING"; 2 -> "SHIPPED"; else -> "ALL" }
        val query = search.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val marketplace = when (marketplaceFilter.selectedItemPosition) {
            1 -> "SHOPEE"
            2 -> "TIKTOK_SHOP"
            3 -> "TOKOPEDIA"
            else -> "ALL"
        }
        lifecycleScope.launch {
            val rows = withContext(Dispatchers.IO) { dao.getOrderOverview(status) }
            val shown = rows.filter { row ->
                (marketplace == "ALL" || row.marketplace == marketplace) &&
                    (query.isBlank() || row.orderId.lowercase(Locale.ROOT).contains(query) ||
                        (row.trackingNumber ?: "").lowercase(Locale.ROOT).contains(query))
            }
            summary.text = "Menampilkan ${shown.size} dari ${rows.size} pesanan"
            list.removeAllViews()
            if (shown.isEmpty()) {
                list.addView(TextView(this@OrderDataActivity).apply {
                    text = "Belum ada pesanan untuk filter ini. Import file Excel marketplace untuk mulai mengisi data."
                    textSize = 13f
                    setTextColor(0xFF64748B.toInt())
                    gravity = Gravity.CENTER
                    setPadding(dp(22), dp(36), dp(22), dp(36))
                })
            }
            shown.forEach { row -> list.addView(orderCard(row)) }
        }
    }

    private fun orderCard(row: OrderOverview): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(11), dp(13), dp(11))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        val channel = when (row.marketplace) {
            "SHOPEE" -> "SHOPEE"
            "TOKOPEDIA" -> "TOKOPEDIA"
            "TIKTOK_SHOP" -> "TIKTOK SHOP"
            else -> row.marketplace
        }
        card.addView(TextView(this).apply {
            text = "$channel  •  ${row.status}"
            textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(if (row.status == "SHIPPED") 0xFF16877D.toInt() else 0xFFB7791F.toInt())
        })
        card.addView(TextView(this).apply {
            text = "Pesanan: ${row.orderId}"
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(0xFF102B58.toInt())
            setPadding(0, dp(4), 0, dp(2))
        })
        card.addView(TextView(this).apply {
            text = "Resi: ${row.trackingNumber?.takeIf { it.isNotBlank() } ?: "Belum tersedia"}"
            textSize = 12f
            setTextColor(0xFF53647A.toInt())
        })
        card.addView(TextView(this).apply {
            text = "${row.lineCount} baris produk  •  ${row.units} unit"
            textSize = 12f
            setTextColor(0xFF53647A.toInt())
        })
        if (row.unmappedLines > 0) card.addView(TextView(this).apply {
            text = "⚠ ${row.unmappedLines} baris belum dipetakan ke SKU PRIME"
            textSize = 11f
            setTextColor(0xFFC2410C.toInt())
            setPadding(0, dp(3), 0, 0)
        })
        val date = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date(row.importedAt))
        card.addView(TextView(this).apply {
            text = "Diimpor: $date  •  Ketuk untuk detail"
            textSize = 10f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(4), 0, 0)
        })
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8))
            addView(card)
            isClickable = true
            isFocusable = true
            setOnClickListener { showOrderDetails(row) }
        }
        return wrapper
    }

    private fun showOrderDetails(row: OrderOverview) {
        lifecycleScope.launch {
            val lines = withContext(Dispatchers.IO) { dao.getLinesForOrder(row.orderKey) }
            val rupiah = NumberFormat.getCurrencyInstance(Locale("id", "ID"))
            val date = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date(row.importedAt))
            val details = buildString {
                append("Marketplace: ${row.marketplace}\n")
                append("Status: ${row.status}\n")
                append("Nomor pesanan: ${row.orderId}\n")
                append("Nomor resi: ${row.trackingNumber?.takeIf { it.isNotBlank() } ?: "Belum tersedia"}\n")
                append("Waktu impor: $date\n")
                append("Total: ${row.lineCount} baris • ${row.units} unit\n")
                append("Belum dipetakan: ${row.unmappedLines} baris\n")
                append("\nRINCIAN PRODUK\n")
                if (lines.isEmpty()) append("Tidak ada rincian produk tersimpan.")
                lines.forEachIndexed { index, line ->
                    append("\n${index + 1}. ${line.externalProductName}\n")
                    append("   SKU marketplace: ${line.marketplaceSku?.takeIf { it.isNotBlank() } ?: "-"}\n")
                    append("   SKU PRIME: ${line.primeSkuCode?.takeIf { it.isNotBlank() } ?: "BELUM DIPETAKAN"}\n")
                    append("   Jumlah: ${line.quantity} • Harga listing/unit: ${rupiah.format(line.listingPrice)}\n")
                }
            }
            AlertDialog.Builder(this@OrderDataActivity)
                .setTitle("DETAIL PESANAN")
                .setMessage(details)
                .setPositiveButton("TUTUP", null)
                .show()
        }
    }
}
