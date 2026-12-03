# Marketplace import implementation notes

## Observed export formats

- Shopee `orders`: `No. Pesanan`, `Status Pesanan`, `No. Resi`, `Nama Produk`, `Jumlah`, `Harga Setelah Diskon`.
- TikTok Shop / Tokopedia `OrderSKUList`: `Order ID`, `Order Status`, `Seller SKU`, `Product Name`, `Quantity`, `SKU Unit Original Price`, `Tracking ID`.
- TikTok Shop / Tokopedia export includes a second descriptive row below the headers; parser skips it.

## Persistence rules in this increment

- Group SKU rows by marketplace + order ID before writing to Room.
- Import only rows in the "Perlu Dikirim" / "Sedang Dikirim" workflow.
- Keep orders without a tracking number as pending.
- Re-import replaces line details only while the order remains PENDING.
- Orders marked SHIPPED are not overwritten by a later import.
- Orders absent from a partial export are not deleted.
- Marketplace SKU is retained as external SKU; PRIME SKU mapping is a separate next increment.

Import is not a final shipment/financial transaction. A shipment remains counted only after the existing scan workflow marks it shipped.
