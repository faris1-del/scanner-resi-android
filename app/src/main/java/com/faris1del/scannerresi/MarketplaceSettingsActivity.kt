package com.faris1del.scannerresi

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.MarketplaceSettingsEntity
import com.faris1del.scannerresi.data.PrimeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MarketplaceSettingsActivity : AppCompatActivity() {
    private lateinit var database: PrimeDatabase
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = PrimeDatabase.getInstance(applicationContext)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "POTONGAN MARKETPLACE"
            textSize = 21f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Atur tarif masing-masing marketplace. Perubahan hanya dipakai untuk transaksi baru."
            textSize = 12f
            setTextColor(0xFF64748B.toInt())
            setPadding(0, dp(5), 0, dp(14))
        })
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply {
            text = "KEMBALI"
            isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })
        setContentView(root)
        load()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun load() {
        lifecycleScope.launch {
            val settings = withContext(Dispatchers.IO) { database.marketplaceSettingsDao().getAll() }
                .associateBy { it.marketplace }
            content.removeAllViews()
            listOf("SHOPEE", "TIKTOK_SHOP").forEach { key ->
                val item = settings[key] ?: MarketplaceSettingsEntity(key, updatedAt = 0L)
                val card = LinearLayout(this@MarketplaceSettingsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    setBackgroundColor(0xFFFFFFFF.toInt())
                }
                card.addView(TextView(this@MarketplaceSettingsActivity).apply {
                    text = if (key == "SHOPEE") "SHOPEE" else "TIKTOK SHOP"
                    textSize = 17f
                    setTextColor(0xFF102B58.toInt())
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(this@MarketplaceSettingsActivity).apply {
                    text = "Biaya layanan dihitung satu kali untuk setiap resi, bukan per SKU."
                    textSize = 11f
                    setTextColor(0xFF64748B.toInt())
                    setPadding(0, dp(3), 0, dp(8))
                })
                val fields = listOf(
                    "PPh (%)" to item.pphPercent.toString(),
                    "Biaya layanan per resi (Rp)" to item.serviceFeePerShipment.toString(),
                    "Affiliate (%)" to item.affiliatePercent.toString(),
                    "Potongan lainnya (%)" to item.otherFeePercent.toString()
                )
                val inputs = fields.map { (hint, value) ->
                    EditText(this@MarketplaceSettingsActivity).apply {
                        this.hint = hint
                        setSingleLine(true)
                        setText(value)
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    }
                }
                inputs.forEach { field -> card.addView(field, LinearLayout.LayoutParams(-1, dp(48))) }
                card.addView(Button(this@MarketplaceSettingsActivity).apply {
                    text = "SIMPAN " + if (key == "SHOPEE") "SHOPEE" else "TIKTOK SHOP"
                    isAllCaps = false
                    setOnClickListener {
                        fun decimal(index: Int): Double? = inputs[index].text.toString().trim().replace(",", ".").toDoubleOrNull()
                        val pph = decimal(0)
                        val service = inputs[1].text.toString().trim().toLongOrNull()
                        val affiliate = decimal(2)
                        val other = decimal(3)
                        if (pph == null || service == null || affiliate == null || other == null ||
                            pph !in 0.0..100.0 || affiliate !in 0.0..100.0 || other !in 0.0..100.0 || service < 0L) {
                            Toast.makeText(this@MarketplaceSettingsActivity, "Isi angka valid. Persentase harus 0–100 dan biaya tidak boleh negatif.", Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    database.marketplaceSettingsDao().save(
                                        MarketplaceSettingsEntity(key, pph, service, affiliate, other, System.currentTimeMillis())
                                    )
                                }
                                Toast.makeText(this@MarketplaceSettingsActivity, "Pengaturan tersimpan.", Toast.LENGTH_SHORT).show()
                            } catch (error: Exception) {
                                Toast.makeText(this@MarketplaceSettingsActivity, "Gagal menyimpan: ${error.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
                content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            }
        }
    }
}
