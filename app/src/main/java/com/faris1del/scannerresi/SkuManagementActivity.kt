package com.faris1del.scannerresi

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.faris1del.scannerresi.data.PrimeDatabase
import com.faris1del.scannerresi.data.SkuEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SkuManagementActivity : AppCompatActivity() {
    private lateinit var database: PrimeDatabase
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        database = PrimeDatabase.getInstance(applicationContext)
        buildScreen()
        loadSkus()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFFF5F7FB.toInt())
        }
        root.addView(TextView(this).apply {
            text = "MANAJEMEN SKU"
            textSize = 22f
            setTextColor(0xFF102B58.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Master produk PRIME BEVERAGE • harga per marketplace"
            textSize = 12f
            setTextColor(0xFF718096.toInt())
            setPadding(0, dp(4), 0, dp(14))
        })
        root.addView(Button(this).apply {
            text = "+ TAMBAH SKU"
            isAllCaps = false
            setOnClickListener { showSkuForm(null) }
        }, LinearLayout.LayoutParams(-1, dp(48)))
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })
        root.addView(Button(this).apply {
            text = "KEMBALI KE SCANNER"
            isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        setContentView(root)
    }

    private fun loadSkus() {
        lifecycleScope.launch {
            val skus = withContext(Dispatchers.IO) { database.skuDao().getAll() }
            list.removeAllViews()
            if (skus.isEmpty()) {
                list.addView(TextView(this@SkuManagementActivity).apply {
                    text = "Belum ada SKU. Tekan TAMBAH SKU untuk membuat produk pertama."
                    textSize = 14f
                    setTextColor(0xFF718096.toInt())
                    setPadding(dp(8), dp(18), dp(8), dp(18))
                })
            }
            skus.forEach { sku ->
                val card = LinearLayout(this@SkuManagementActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    setBackgroundColor(0xFFFFFFFF.toInt())
                }
                card.addView(TextView(this@SkuManagementActivity).apply {
                    text = sku.productName + if (sku.active) "" else " • NONAKTIF"
                    textSize = 16f
                    setTextColor(0xFF102B58.toInt())
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                })
                card.addView(TextView(this@SkuManagementActivity).apply {
                    text = "SKU: ${sku.skuCode}\nHPP: ${money(sku.hpp)} • Packing: ${money(sku.packingCost)}\nShopee: ${money(sku.shopeeListingPrice)} • TikTok: ${money(sku.tiktokListingPrice)}\nTarget profit: ${money(sku.targetNetProfit)} • Margin: ${sku.targetNetMarginPercent}%"
                    textSize = 12f
                    setTextColor(0xFF53647A.toInt())
                    setPadding(0, dp(5), 0, dp(8))
                })
                val actions = LinearLayout(this@SkuManagementActivity).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(Button(this@SkuManagementActivity).apply {
                    text = "EDIT"
                    isAllCaps = false
                    setOnClickListener { showSkuForm(sku) }
                }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(5) })
                actions.addView(Button(this@SkuManagementActivity).apply {
                    text = if (sku.active) "NONAKTIFKAN" else "AKTIFKAN"
                    isAllCaps = false
                    setOnClickListener { toggleActive(sku) }
                }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(5) })
                card.addView(actions)
                list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
            }
        }
    }

    private fun showSkuForm(existing: SkuEntity?) {
        val fields = listOf(
            "Kode SKU" to (existing?.skuCode ?: ""),
            "Nama produk" to (existing?.productName ?: ""),
            "HPP (rupiah)" to (existing?.hpp?.toString() ?: ""),
            "Biaya packing per SKU (rupiah)" to (existing?.packingCost?.toString() ?: "0"),
            "Harga jual Shopee (rupiah)" to (existing?.shopeeListingPrice?.toString() ?: "0"),
            "Harga jual TikTok Shop (rupiah)" to (existing?.tiktokListingPrice?.toString() ?: "0"),
            "Target laba bersih (rupiah)" to (existing?.targetNetProfit?.toString() ?: "0"),
            "Target margin bersih (%)" to (existing?.targetNetMarginPercent?.toString() ?: "0")
        )
        val inputs = fields.mapIndexed { index, pair ->
            val input = EditText(this).apply {
                hint = pair.first
                setSingleLine(true)
                setText(pair.second)
                inputType = if (index == 0 || index == 1) InputType.TYPE_CLASS_TEXT
                    else InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
            input
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }
        inputs.forEach { input ->
            container.addView(input, LinearLayout.LayoutParams(-1, dp(48)))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Tambah SKU" else "Edit SKU")
            .setView(ScrollView(this).apply { addView(container) })
            .setNegativeButton("BATAL", null)
            .setPositiveButton("SIMPAN", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = inputs[0].text.toString().trim().uppercase()
                val name = inputs[1].text.toString().trim()
                fun amount(index: Int): Long? = inputs[index].text.toString().trim().replace(",", "").toLongOrNull()
                val hpp = amount(2)
                val packing = amount(3)
                val shopee = amount(4)
                val tiktok = amount(5)
                val targetProfit = amount(6)
                val margin = inputs[7].text.toString().trim().replace(",", ".").toDoubleOrNull()
                if (code.isBlank() || name.isBlank() || hpp == null || packing == null ||
                    shopee == null || tiktok == null || targetProfit == null || margin == null ||
                    listOf(hpp, packing, shopee, tiktok, targetProfit).any { it < 0L } ||
                    margin < 0.0 || margin > 100.0
                ) {
                    Toast.makeText(this, "Lengkapi data dengan angka yang valid. Margin 0–100%.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (existing != null && code != existing.skuCode) {
                    Toast.makeText(this, "Kode SKU yang sudah ada tidak dapat diganti. Buat SKU baru jika kodenya berbeda.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val sku = SkuEntity(
                    skuCode = code,
                    productName = name,
                    hpp = hpp,
                    packingCost = packing,
                    targetNetProfit = targetProfit,
                    targetNetMarginPercent = margin,
                    shopeeListingPrice = shopee,
                    tiktokListingPrice = tiktok,
                    active = true
                )
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { database.skuDao().save(sku) }
                        dialog.dismiss()
                        loadSkus()
                    } catch (error: Exception) {
                        Toast.makeText(this@SkuManagementActivity, "Gagal menyimpan SKU: ${error.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun toggleActive(sku: SkuEntity) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                if (sku.active) database.skuDao().deactivate(sku.skuCode)
                else database.skuDao().save(sku.copy(active = true))
            }
            loadSkus()
        }
    }

    private fun money(value: Long): String = "Rp " + String.format("%,d", value).replace(',', '.')

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) loadSkus()
    }
}
