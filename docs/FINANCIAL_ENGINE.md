# PRIME BUSINESS Financial Engine

This phase adds a deterministic, local calculation core. It is not yet connected to marketplace spreadsheet parsing or the scanner completion flow.

## Definitions

- Gross revenue = sum of listing price multiplied by quantity.
- PPh, affiliate, and other percentage deductions are calculated from shipment gross revenue.
- Marketplace service fee is charged once per tracking number, never once per SKU line.
- Percentage deductions and the single service fee are allocated to product lines in proportion to each line's gross value.
- Allocation uses the largest-remainder method so allocated line amounts add up exactly to the shipment-level deduction.
- Net revenue = gross revenue minus PPh, service fee, affiliate, and other marketplace deductions.
- Net profit = net revenue minus HPP and packing costs (both multiplied by quantity).

## Historical integrity

Each saved shipment line stores listing price, HPP, packing cost, percentage settings, and the exact allocated nominal deductions. Later changes to SKU master data or marketplace settings therefore do not rewrite historical calculations.

## Example

For gross revenue Rp100,000, PPh 1%, service fee Rp1,250 per shipment, affiliate 2%, HPP Rp40,000, and packing Rp1,000:

- PPh: Rp1,000
- Affiliate: Rp2,000
- Net revenue: Rp95,750
- Net profit: Rp54,750

The unit tests cover this example and a shipment containing multiple SKU lines.
