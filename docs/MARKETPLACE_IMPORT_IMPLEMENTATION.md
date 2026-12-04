# Marketplace import and shipment finance integration

- Shopee uses its observed orders export headers.
- TikTok Shop and Tokopedia share the same OrderSKUList parser; when Purchase Channel or Order Channel identifies Tokopedia, the channel is retained as TOKOPEDIA.
- Both TikTok Shop and Tokopedia use the shared TIKTOK_SHOP marketplace fee settings and tiktok listing-price field.
- A scanned tracking number can include multiple marketplace orders. All pending orders for the same tracking number and same marketplace are combined into one financial transaction.
- The flat service fee is charged once for the complete tracking number, not once per order or product line.
- If one tracking number unexpectedly spans multiple marketplace settings, financial processing is held for review rather than applying the wrong fee rules.
- Mapping changes update only PENDING order lines; historical SHIPPED lines and immutable financial snapshots are never rewritten.
