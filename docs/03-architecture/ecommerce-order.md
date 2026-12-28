# Shop orders and fulfillment

[Shop ownership](ecommerce-shop.md) and the operation permission apply on every request, including replay. Identity V14 grants SHOP_OWNER three independent permissions under ecommerce-api. Use [Ecommerce](../../contracts/openapi/ecommerce.yaml) under `/api/shops/{shopId}/orders` or the [BFF relay](../../contracts/openapi/backoffice-bff.yaml) with its session and CSRF checks.

- `order:create` places a COD order through the protected API. Owner placement remains API-only.
- `order:read` lists orders, opens details and reads historical command receipts. Lists omit phone, address and note. Treat recipient filters as sensitive and exclude query strings from access logs.
- `order:write` processes a known order and version. Neither write permission implies read access. Discovery requires Shop read. Platform roles do not override ownership.

## Customer checkout

The [Storefront contract](../../contracts/openapi/storefront.yaml) exposes a separate customer surface. Ecommerce checks the Storefront audience, scope, operation grant and signed subject against the captured subject header. The usual checkout UI needs `cart:read`, `customer-order:create` and `customer-order:read`. Only create authorizes placement and exact replay. Only read authorizes the subject’s own receipt, current detail and paged index.

Checkout places the entire reviewed [account cart](ecommerce-cart.md) for one Shop. COD equals the merchandise total with no extra charges. After locking the Shop and Products, lock the customer cart and recheck the complete SKU set, quantities and version. Claim the Order and reserve stock as below. Clear the cart and advance its version once in that transaction. A failure rolls back all three effects.

V15 leaves existing Orders as `BACKOFFICE_API`. A `STOREFRONT_CART` Order binds one immutable subject, Shop and consumed cart version. A second UUID for that version returns `CHECKOUT_ALREADY_PLACED` with the scoped original ID. An exact replay returns the original placement receipt even after fulfillment. Read current state separately. Private reads use frozen snapshots regardless of later catalog visibility and exclude Owner command data.

## Placement and processing

A placement covers 1–50 distinct SKUs from one Shop, 1–999 units each. The Shop must be active and public, the Product published, and each SKU active, compatible and priced. The server compares whole VND expected prices against one pricing instant and sums line totals exactly. Zero is a valid price. Each SKU needs a recorded opening and enough available stock.

Placement locks the owned Shop for share and Product roots in UUID order. One statement reads all SKU and dictionary labels. The transaction claims the order ID before locking balances by SKU UUID. Commercial facts, recipient details, command, allocations and stock effects commit together. Later catalog edits do not change the snapshots or block processing. Processing locks the Order first, then sorted balances only when stock changes. No remote calls occur under these locks.

| Operation | Result | COD | Stock |
| --- | --- | --- | --- |
| Place | PLACED v0 | UNCOLLECTED | Reserve all lines |
| Confirm placed order | CONFIRMED | UNCOLLECTED | Keep reserved |
| Ship confirmed order | SHIPPED | UNCOLLECTED | Deduct on-hand and reserved at full handover |
| Deliver shipped order | DELIVERED | COLLECTED | No further change |
| Cancel placed or confirmed order with reason | CANCELLED | VOIDED | Release all lines |

Delivery attests full delivery and collection of the exact total from the customer. It says nothing about carrier remittance or settlement. Reservations never expire automatically. Review placed and confirmed orders oldest first. Failed shipments remain SHIPPED. Do not attest a false delivery to clear them. A non-cancelled [after-sales case](ecommerce-after-sales.md) blocks new delivery. Post-shipment cancellation and discrepancy reconciliation remain unsupported.

## Retry and rollout

Keep the original order UUID for placement and a distinct command UUID for each action. Retry only the identical normalized payload, including the original expected version. A successful replay returns the original actor, time and result. Read the exact command receipt (placement uses the order UUID), then refresh current state separately. A missing receipt while the request is in flight cannot establish rollback. Review a definitive conflict before issuing a new command.

Deploy Identity V14, renew claims and apply Ecommerce V11–V12. V11 checks existing Inventory history before enabling reservations. Drain every P4 writer and verify the manual reserved-stock floor before accepting orders. Deploy the reservation-aware API and Inventory UI before enabling Orders. Retain owner-reviewed physical counts, including zeros, for every fulfillment SKU and repeat for new SKUs. A positive version alone cannot certify a physical count.

After allocations exist, never roll back to a P4 writer. Pause Order and Inventory writes at the deployment boundary, preserve data and fix forward or restore an explicitly approved consistent backup. Never clear allocations or replay effects independently. See [Inventory](ecommerce-inventory.md) and [query evidence](../09-quality/phase-5-query-evidence.md).
