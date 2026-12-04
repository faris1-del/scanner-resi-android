# PR #6 — Scan-to-Finance Integration

## What is implemented
- Adds a Room DAO to locate pending marketplace orders by tracking number and read their order lines.
- Adds direct SKU lookup so imported order lines can resolve their PRIME SKU.
- Adds a transactional processor invoked after a new tracking number is successfully persisted by the scanner.
- A single matching pending order is converted into immutable financial line snapshots using the existing financial calculator.
- Marketplace-specific listing prices are preferred; the imported order-line price is used when the configured marketplace SKU price is zero.
- The flat service fee continues to be applied once per shipment by the financial calculator.
- Existing financial snapshots are never overwritten; processing is idempotent.

## Safe outcomes
- No matching pending order: the resi remains saved, but no financial transaction is fabricated.
- More than one pending order for the same tracking number: processing is held for review.
- Empty order details, unmapped SKU, or missing marketplace settings: no partial financial lines are written.
- A database transaction protects the complete set of financial lines.

## Important limitation
The marketplace Excel import/parser is not implemented in this PR. Until imported orders populate `pending_orders` and `pending_order_lines`, a scanned resi will correctly report that its marketplace order was not found. Shopee and TikTok file parsing remains a separate next step and must be built against the user's actual marketplace exports.

## Validation
CI build is required before this PR is considered ready. A green APK build proves compilation and packaging, not on-device end-to-end behavior.
