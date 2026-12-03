# XLSX import flow (Shopee first)

- Opens an XLSX file selected on Android using the Storage Access Framework.
- Reads the first worksheet, shared strings, inline strings, and cached cell values without converting tracking numbers to numbers.
- Maps Shopee shipping rows into pending orders and product lines.
- Orders remain PENDING until the matching tracking number is scanned and finance processing succeeds.
- Re-importing the same exact file is skipped using a SHA-256 fingerprint.
- Re-importing a changed file refreshes only PENDING orders; SHIPPED orders are immutable.
- Existing PRIME SKU mappings are preserved when a pending order is refreshed.
- Multi-line products under one order ID remain separate order lines under one order.
- A header-only workbook is rejected with a clear message.

The newly re-uploaded source workbooks available during this implementation contain only a header row. Therefore the parser is implemented for the Shopee column contract already documented in PR #7, but the import cannot be validated against populated rows from those newly uploaded files. The shared Tokopedia/TikTok Shop parser is deliberately deferred until a complete export with data rows is supplied.


Android file selection uses the system document picker; the selected workbook is read from its content URI on the database executor, not on the camera/UI thread.
