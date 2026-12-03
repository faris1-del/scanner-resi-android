# PRIME BUSINESS

Aplikasi operasional dan keuangan PRIME BEVERAGE untuk Android. Proyek ini dikembangkan dari PRIME SCANNER dengan pendekatan offline-first.

## Acuan produk

Baca [PRIME BUSINESS Product & Technical Blueprint](docs/PRIME_BUSINESS_BLUEPRINT.md) untuk aturan bisnis, alur marketplace, rumus keuangan, arsitektur data, dan tahapan implementasi.

## Modul target

- Dashboard dan grafik penjualan/growth
- Scanner resi QR/barcode
- Data pesanan dan rekonsiliasi Excel marketplace
- Manajemen SKU, harga listing per marketplace, HPP, packing, target margin/laba
- Keuangan: omzet kotor, omzet bersih, potongan, laba bersih
- Laporan harian/bulanan/tahunan
- Import/export Excel dan arsip data

## Status pengembangan

- [x] Blueprint produk dan teknis disusun.
- [x] Fondasi Room/SQLite dan entitas inti ditambahkan pada PR #2.
- [x] Riwayat scan dipindahkan ke penyimpanan Room dengan migrasi awal dari SharedPreferences.
- [ ] Build CI dan pengujian pada perangkat Android harus lulus sebelum rilis tahap ini.
- [ ] Modul SKU, import marketplace, perhitungan keuangan, dashboard, dan laporan masih dalam tahap berikutnya.

Fitur tidak dinyatakan selesai hanya karena kode sudah dikomit. Setiap tahap perlu build dan pengujian yang sesuai.
