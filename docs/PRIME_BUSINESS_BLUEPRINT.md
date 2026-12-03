# PRIME BUSINESS — Product & Technical Blueprint

Dokumen ini adalah acuan utama pengembangan aplikasi PRIME BEVERAGE. Fitur scanner yang sudah ada harus dipertahankan dan dikembangkan secara bertahap menjadi sistem bisnis terpadu. Jangan menyatakan fitur selesai sebelum kode, build, dan pengujian membuktikannya.

## 1. Tujuan dan ruang lingkup

PRIME BUSINESS adalah aplikasi operasional dan keuangan untuk PRIME BEVERAGE, digunakan melalui HP Android. Modul manajemen pengiriman terpisah tidak dibuat; pemindaian resi tetap menjadi cara utama menetapkan pesanan yang benar-benar dikirim.

Menu utama:
1. Dashboard
2. Scanner Resi
3. Data Pesanan
4. Manajemen SKU
5. Keuangan
6. Laporan
7. Import / Export Excel
8. Settings

Marketplace awal: Shopee dan TikTok Shop. Siapkan parser terpisah per marketplace. Tokopedia dapat ditambahkan kemudian setelah format file dan aturan biayanya dipastikan.

## 2. Aturan inti operasional

- Nomor resi yang dipindai adalah bukti bahwa pesanan dikirim pada tanggal pemindaian.
- Upload Excel marketplace hanya memasukkan/memperbarui pesanan yang menunggu proses; keberadaan pesanan dalam Excel tidak otomatis berarti sudah dikirim.
- Pesanan belum discan tetap berstatus menunggu proses dan harus tetap tersedia saat file hari berikutnya diimpor.
- Setelah resi discan, pesanan menjadi terkirim dan masuk laporan pada tanggal scan.
- Resi yang sudah dikirim tidak boleh dihitung ulang pada import berikutnya.
- Import file yang sama berulang kali tidak boleh menggandakan transaksi (pilihan pengguna: A, lewati data yang sudah pernah masuk).
- Jika ada beberapa baris Excel dengan nomor resi sama, satukan pada satu pesanan/resi, tetapi pertahankan semua rincian SKU dan kuantitas yang berbeda. Jangan menggandakan biaya flat per resi.
- Perubahan pada pesanan yang masih menunggu proses boleh memperbarui rincian. Transaksi yang sudah selesai harus tetap immutable.
- Resi hasil scan yang tidak ditemukan di data Excel harus ditandai untuk pemeriksaan, bukan diam-diam dihitung sebagai transaksi lengkap.
- Pesanan Excel yang belum dipindai harus terlihat sebagai belum dikirim.

## 3. Scanner resi

- Pilihan mode QR-only dan barcode-only yang benar-benar membatasi format kode yang diterima.
- Fokus mengambil nomor resi; tidak mewajibkan pemilihan kurir.
- Mendukung berbagai label/kurir melalui ekstraksi nomor yang dapat diuji, tidak mengunci pada satu kurir.
- Cegah duplikasi dalam hari yang sama maupun terhadap riwayat resi yang sudah dikirim.
- Beri bunyi sukses saat scan diterima dan peringatan suara “Resi double” untuk duplikasi.
- Offline-first; data scan tersimpan lokal dan tetap ada setelah aplikasi ditutup/restart.
- Ganti tanggal otomatis membuat batch harian baru, tanpa menghapus arsip pengiriman sebelumnya.
- Reset batch harian harus punya konfirmasi dan tidak menghapus arsip permanen.
- Ekspor hasil scan harian ke XLSX melalui Android Storage Access Framework.
- Perbaiki tata letak agar tidak tertutup status/navigation bar.
- Branding PRIME BEVERAGE: navy, gold, turquoise, putih; logo di aplikasi dan launcher.

## 4. Impor marketplace dan pencocokan

Parser Shopee dan TikTok Shop terpisah. Jangan mengasumsikan nama kolom atau skema potongan identik.

Alur:
1. Pengguna mengimpor file marketplace.
2. Parser membaca identitas pesanan, nomor resi, nama produk/SKU, kuantitas, dan harga yang relevan.
3. Baris dengan resi sama dikelompokkan sebagai satu pesanan; seluruh baris SKU dipertahankan.
4. Pesanan pending disimpan/diperbarui secara idempotent.
5. Scanner mencatat resi yang benar-benar dikirim.
6. Mesin rekonsiliasi mencocokkan resi scan dengan pesanan pending.
7. Hasil status: cocok/terkirim, belum discan/menunggu, resi scan tidak ditemukan di Excel, atau perlu pemeriksaan.
8. Hanya transaksi terkirim yang masuk omzet dan laba pengiriman.

File contoh Shopee yang pernah dibahas memiliki kolom seperti No. Pesanan, No. Resi, Nama Produk, SKU Induk, Nomor Referensi SKU, Harga Setelah Diskon, Jumlah, Subtotal Pesanan, dan Total Pembayaran. Dalam contoh sebelumnya kolom SKU kosong, sehingga perlu pemetaan nama produk ke SKU PRIME. Jangan mengandalkan contoh ini sebagai kontrak format permanen; validasi header pada setiap file impor.

## 5. Manajemen SKU

Setiap SKU memiliki:
- Kode SKU unik
- Nama produk
- Pemetaan nama produk marketplace ke SKU PRIME (bila SKU marketplace kosong/berbeda)
- Harga listing per marketplace
- HPP
- Biaya packing nominal
- Target keuntungan bersih nominal
- Target margin bersih persentase
- Status aktif/nonaktif
- Riwayat perubahan harga/HPP/biaya

Harga listing Matcha di Shopee boleh berbeda dari harga Matcha di TikTok Shop. SKU yang sama harus dikenali konsisten saat impor.

## 6. Pengaturan potongan per marketplace

Shopee dan TikTok Shop memiliki setelan terpisah:
- PPh: persentase
- Biaya layanan: nominal flat per resi (dihitung sekali per nomor resi, bukan per item/baris)
- Affiliate: persentase, opsional
- Biaya marketplace lainnya: persentase bila diperlukan
- Biaya packing: nominal per SKU, dikonfigurasi pada SKU

Semua setelan yang dipakai transaksi harus disimpan sebagai snapshot pada transaksi. Perubahan setelan hanya berlaku untuk transaksi berikutnya.

## 7. Definisi dan perhitungan

Omzet kotor:
  SUM(harga listing marketplace SKU × kuantitas)

Harga listing berasal dari setelan SKU untuk marketplace terkait, bukan total pembayaran pembeli. Contoh: 1 Matcha × Rp21.500 + 1 Krampul × Rp10.000 = Rp31.500 omzet kotor.

Omzet bersih:
  omzet kotor dikurangi potongan marketplace dan pajak yang dikonfigurasi.

Laba bersih:
  omzet bersih dikurangi HPP seluruh SKU dan biaya packing serta biaya lain yang memang ditetapkan sebagai biaya usaha.

Biaya layanan flat dikenakan satu kali per resi. Untuk pelaporan keuntungan tiap SKU, alokasikan biaya flat tersebut secara proporsional berdasarkan nilai jual SKU di dalam resi agar total alokasi sama dengan satu biaya layanan dan tidak terduplikasi.

Simpan nilai perhitungan per transaksi sebagai snapshot: harga listing, HPP, packing, persentase/nominal potongan, marketplace, kuantitas, dan hasil. Perubahan harga atau HPP di masa depan tidak boleh mengubah laporan historis.

Target margin dan target laba per SKU ditampilkan terpisah dari hasil aktual. Jangan menganggap target nominal dan target persentase sebagai satu nilai yang sama.

## 8. Dashboard dan laporan

Periode harian, bulanan, tahunan:
- Omzet kotor
- Omzet bersih
- Laba bersih
- Total resi terkirim
- Total produk terjual
- Total potongan/biaya marketplace
- Grafik omzet kotor, omzet bersih, laba bersih, jumlah produk, jumlah resi
- Growth penjualan persentase dibanding periode sebelumnya

Tanggal mengikuti kalender lokal perangkat dan zona waktu yang dapat diatur. Saat hari/bulan/tahun berganti, periode dashboard berubah otomatis; arsip periode lama tetap dapat dibuka.

## 9. Import, export, dan pengelolaan arsip

- Upload Excel harian, bulanan, tahunan.
- Riwayat impor.
- Rekap transaksi dan rincian keuntungan.
- Export Excel yang mencakup nomor resi, marketplace, SKU, nama produk, kuantitas, harga listing, HPP, PPh, layanan, affiliate, packing, omzet kotor, omzet bersih, dan laba bersih.
- Penghapusan data per hari, per bulan, per tahun, atau seluruh data aplikasi.
- Penghapusan harus memerlukan konfirmasi kedua dan menawarkan backup Excel terlebih dahulu.
- Hapus tahun tertentu tidak boleh memengaruhi tahun lain.

## 10. Prinsip arsitektur teknis

Bangun offline-first dengan database lokal terstruktur (Room/SQLite) dan repository/data layer. Hindari menjadikan satu SharedPreferences string sebagai penyimpanan transaksi utama.

Entitas inti yang disarankan:
- Marketplace
- Sku
- MarketplaceSkuMapping
- MarketplaceSettings (versioned)
- PendingOrder
- PendingOrderLine
- Shipment (unique tracking number, shipped date, marketplace/order relation)
- ShipmentLine
- FinancialSnapshot / Transaction
- ImportBatch (file fingerprint, marketplace, import date, counts, result)
- Daily/period summaries (bisa dihitung dari transaksi; cache hanya bila aman)

Aturan integritas:
- Tracking number unik secara global untuk status shipped, dengan normalisasi whitespace/case yang konsisten.
- Import idempotent menggunakan identitas marketplace + order ID / tracking number + fingerprint/versi data; jangan menghapus pesanan pending hanya karena tidak muncul pada file parsial tanpa aturan yang jelas.
- Transaksi selesai immutable.
- Foreign keys dan database transactions untuk proses impor, rekonsiliasi, dan posting keuangan.
- Backup/restore dan ekspor sebelum penghapusan.
- Jangan menghapus riwayat shipped saat reset batch.

## 11. Tahapan implementasi dan kriteria selesai

Tahap 0 — Audit dan stabilisasi scanner:
- Periksa build Gradle, resource logo, launcher icon, scanner mode, duplicate logic, suara, tanggal lokal, persistensi, XLSX.
- Perbaiki bug sebelum menambah fitur baru.
- Lulus build debug dan uji pada HP Android.

Tahap 1 — Database Room dan arsip:
- Migrasikan scan harian dan riwayat resi ke Room.
- Migrasi data lama tanpa kehilangan nomor.
- Uji tutup/buka aplikasi, pergantian hari, reset, duplikat, dan backup.

Tahap 2 — SKU dan settings:
- CRUD SKU, mapping produk, harga listing per marketplace, HPP, packing, target laba/margin.
- Settings potongan marketplace dengan versioning.

Tahap 3 — Import dan rekonsiliasi:
- Parser berdasarkan file nyata Shopee dan TikTok Shop.
- Pending orders, multi-SKU per resi, import ulang, pending order carry-forward, scan matching.

Tahap 4 — Mesin keuangan:
- Kalkulasi per SKU dan per resi, flat service fee once per shipment, snapshot historis.
- Uji dengan kasus hitung manual yang dapat diverifikasi.

Tahap 5 — Dashboard dan laporan:
- Daily/monthly/yearly, grafik, growth, Excel export, arsip dan delete per periode dengan backup.

Tahap 6 — QA dan rilis:
- Uji seluruh alur di Android; build APK release/debug yang dapat dipasang.
- Jangan menyatakan fitur selesai tanpa hasil build dan uji yang sesuai.

## 12. Hal yang masih membutuhkan file nyata/konfirmasi

- File ekspor TikTok Shop terbaru untuk memetakan header dan aturan.
- File Shopee yang masih berlaku untuk menguji parser aktual (contoh sebelumnya telah dibahas; minta unggah ulang jika tidak tersedia di sesi kerja).
- Zona waktu: default gunakan zona waktu perangkat; sediakan pengaturan bila pengguna ingin mengubah.
- Pastikan definisi setiap potongan marketplace mengikuti nilai yang pengguna masukkan; jangan mengarang tarif.
