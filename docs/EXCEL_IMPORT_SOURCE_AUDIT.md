# Marketplace Excel Import — Source Audit and Mapping

## Source files inspected

### Shopee — `Order.shipping.20261024_20261123(2).xlsx`

- Worksheet: `orders`
- 74 data rows and 49 columns.
- 63 distinct order IDs.
- 63 distinct non-empty tracking numbers.
- Several orders occupy multiple rows because one order/resi contains multiple product lines. Rows must be grouped by order ID and/or tracking number; they must not be treated as separate shipments.
- The export includes the fields needed for the first import mapper:
  - `No. Pesanan`
  - `Status Pesanan`
  - `No. Resi`
  - `SKU Induk`
  - `Nama Produk`
  - `Jumlah`
  - `Harga Setelah Diskon`
- In the inspected sample, `SKU Induk` is blank for product rows. Product-to-PRIME-SKU mapping therefore remains a required follow-up step; do not invent SKU codes from product names.
- Tracking numbers must be read as text. One observed tracking value begins with zero (`004690323342`); numeric conversion would corrupt it.
- The observed statuses include `Sedang Dikirim` and `Telah Dikirim`. The import workflow must not infer that an order has physically shipped just because its marketplace status says so: PRIME's rule remains that only a tracking number actually scanned by the app counts as shipped.

### Tokopedia / TikTok Shop — `Untuk Dikirim pesanan-2026-12-06-01_49(1).xlsx`

- The workbook available in this upload exposes only one column, `Order ID`, with a platform-description row and one identifier.
- It does not expose tracking number, product, SKU, quantity, price, or order status columns.
- This file is insufficient to implement or verify the shared Tokopedia/TikTok Shop order parser. Per the product decision, those two channels will share one parser once a complete export with the actual order columns is supplied.
- Do not guess the missing schema or silently import the identifier as a complete order.

## Initial mapper contract

`ShopeeOrderRowMapper` maps one already-extracted worksheet row to a validated line model. It:
- requires the seven source columns listed above (SKU Induk is read when present but may be blank);
- preserves order IDs and tracking numbers as text;
- parses Indonesian thousands separators in `Harga Setelah Diskon`;
- accepts the observed shipment-workflow statuses `Sedang Dikirim` and `Telah Dikirim`;
- returns explicit Invalid/Skipped outcomes rather than guessing.

This is the row-mapping layer only. It is not yet the XLSX workbook reader, Android file-picker UI, Room import transaction, pending-order reconciliation, or scan-to-finance end-to-end integration.

## Required next implementation steps

1. Add a robust XLSX reader and Android Storage Access Framework file picker.
2. Group Shopee product rows by order and preserve multiple SKU lines under one shipment.
3. Add product-name / marketplace-SKU to PRIME-SKU mapping, because the sample's SKU Induk cells are blank.
4. Make re-import idempotent, preserve pending orders omitted from partial exports, and never overwrite completed financial snapshots.
5. Add the shared Tokopedia/TikTok Shop parser after a complete export is provided.
6. Run unit tests and CI; then test import, scan matching, and persistence on an Android device.

No PR in this stack should be merged solely because CI is green.
