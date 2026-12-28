# M2.4 — Checkout and COD Order Placement

**Status:** Proposed design for owner review; planning only. The owner explicitly approved COD equal to the merchandise total with no extra charges in M2.4. Implementation, branches and Git operations are not authorized by this document.

**Sources:** [M2 phases](../../01-product/milestones/m2-phases.md), [Cart](../../03-architecture/ecommerce-cart.md), [Order](../../03-architecture/ecommerce-order.md), [Inventory](../../03-architecture/ecommerce-inventory.md), [Storefront PRODUCT](../../../web/storefront/PRODUCT.md), [DESIGN](../../../web/storefront/DESIGN.md), [testing](../../06-development/testing.md).

## Outcome and scope

An authenticated customer reviews one complete Shop cart, enters recipient details and places a COD Order. Ecommerce atomically creates the customer-owned Order, snapshots commercial/recipient facts, reserves Inventory and consumes that exact cart version. Backoffice processes it through the existing fulfillment/after-sales flow. Customers immediately receive a private confirmation, current own-order detail and a small own-order index for recovery.

Keep 1–50 distinct SKUs, quantities 1–999, whole VND and valid zero prices. COD is exactly the merchandise total: no shipping fee, separate tax, surcharge or amount left for later negotiation. The UI says no additional charges for this slice without promising delivery dates, carriers or service areas that have not been defined. COD zero keeps existing Order semantics. No payment provider, stock hold before placement, reservation expiry, carrier integration, guest checkout, address book, email/SMS receipt, promotion, partial-cart selection, cancellation/return request, full order-history tooling or M2.5 work.

## Approach

- **Selected:** extend the existing Order feature and local transaction, with distinct customer entry points/ownership and shared snapshot/reservation rules. This preserves P5/P6 invariants without a second Order implementation.
- A customer wrapper calling the current Owner endpoint cannot work: `OrderService.place` requires Shop ownership and the schema only allows `BACKOFFICE_API`.
- A separate checkout service, remote placement saga or durable generic command engine adds unnecessary failure boundaries. Do not introduce these.

Base inspected: `dfb1f05`. Identity V17 and Ecommerce V15 are the next migration slots; recheck before execution. Existing `orders` are historical Backoffice Orders and must never be assigned to a customer by `created_by`, recipient phone or matching usernames.

## Authorization and data

Seed independent `customer-order:create` and `customer-order:read` permissions for `CUSTOMER`, audience `storefront-api`, scope `storefront.api`. These distinct codes avoid the globally unique existing Owner `order:create/read` codes. Keep the existing separate resource-server chain, BFF CSRF/origin/subject precondition and management denial. No Owner/Platform role bypass. Renew tokens for new grants.

| Capability | Read checkout cart | Place known complete cart | Read own Order/receipt/index |
| --- | --- | --- | --- |
| `cart:read` only | Yes | No | No |
| `customer-order:create` only | No hidden read | Yes, known version, complete lines and expected prices | No GET; exact POST replay returns minimal placement acknowledgement |
| `customer-order:read` only | No | No | Yes |
| Normal CUSTOMER role | Yes | Yes | Yes |

Placement's cart consumption is an explicitly defined effect of `customer-order:create`, not an implicit grant of arbitrary `cart:write`. A usable normal UI needs cart read + order create + order read; enforce capability presentation from authoritative session capabilities, not role-name guesses. API permissions remain independent. No token/identity evidence from body headers other than the existing subject equality precondition.

Add immutable `customer_subject` and `checkout_cart_version` to `orders`. `source` permits `BACKOFFICE_API` or `STOREFRONT_CART`; checks require null customer fields for historical/Owner Orders and both fields for Storefront Orders. Add a unique customer/Shop/cart-version key for Storefront Orders, preventing two tabs with different order UUIDs from buying the same cart version twice. Keep `(shop_id,id)` identity and existing Order/line/command immutability, Inventory links and exact total constraints. No cross-service customer FK or destructive backfill.

Input is `orderId`, `expectedCartVersion`, recipient name/phone/address/optional note, and the complete expected SKU/quantity/unit-price set. Reuse existing text normalization and constraints: NFC, blank handling, single-line control restrictions where currently applied; 100/32/500/500 Unicode code-point limits respectively. Password/login behavior is untouched. Prices are canonical VND digit strings within existing 12-digit price bounds; exact integer totals remain strings. Normalize before validation/equality; do not create stricter Vietnamese-only phone/address rules.

Confirmation/detail use dedicated customer DTOs, never owner DTO serialization. Return own recipient details, frozen Product/variant labels, quantities/prices/total/currency, placement time and present status/payment. Do not include Owner UUIDs, internal command history/reasons/notes, after-sales identifiers or unrelated customer data. Current catalog/Shop visibility must not remove access to an already owned Order. An Order UUID alone grants nothing; every query predicates customer subject + Shop + Order + Storefront source, including receipts. Foreign/missing/legacy IDs have the same not-found behavior.

## Transaction and concurrency protocol

Customer placement uses the existing explicit `TransactionTemplate`, READ_COMMITTED, 10-second transaction and existing local lock/statement limits. Do not call the existing public transactional wrapper inside a second transaction or make remote calls while locks are held.

1. Check authenticated capabilities/subject and attempt a source/customer-bound exact replay **before** current Shop eligibility, cart version/content or stock. Replay must still succeed after cart consumption, later catalog changes and Order transitions.
2. For a new attempt: lock Shop FOR SHARE (without Owner authorization), Product roots in UUID order using submitted SKUs, then the customer's Shop Cart root, then claim Order identity, then Inventory balances in SKU UUID order. Recheck replay after waiting where required. Verify the cart version and complete SKU/quantity set while its root is locked. Empty/partial/extra/foreign cart lines fail atomically.
3. Recheck Shop ACTIVE/PUBLIC, Product publication, SKU active/compatible/priced facts at one server pricing instant. Category/Brand visibility is not a condition. Compare every expected unit price; never silently reprice. Existing Inventory reservation verifies positive opening version and sufficient unreserved stock under its locks.
4. Persist source/customer/cart binding, recipient and line snapshots, PLACE receipt, reservation effects and clear only that same Cart in this transaction. Advance Cart version exactly once. Any validation/price/stock/version/unique/timeout failure rolls everything back. Cart edits/imports and checkout serialize on the same root.
5. Translate known aborts outside transaction execution so commit-time failures are visible. Handle only identified uniqueness conflicts, then perform fresh scoped recovery after rollback. A lost response/unknown commit is uncertain, not rollback proof. No automatic mutation retry or new command UUID.

Existing Owner placement keeps Shop → Product → Order → Inventory; processing keeps Order → Inventory. Cart edits/imports lock Cart then perform ordinary catalog reads, never FOR UPDATE/SHARE catalog locks. Product/Shop writers must not acquire Cart/Order locks in reverse order. Inspect actual paths before execution and concurrency-test the combined protocol; do not add a lock framework.

Exact POST replay binds the same source, customer, Shop, Order UUID, original cart version, normalized recipient and expected lines/prices, returning the original minimal receipt. Another body with that UUID conflicts. Another UUID for an already consumed cart version returns a scoped `CHECKOUT_ALREADY_PLACED` conflict with the customer's original Order ID only; never replay another purchase as success. Lookup/replay must not expose or adopt historical Owner Orders. Existing Owner replay must likewise respect its source.

## UX and uncertain-response recovery

Impeccable mode is Operate inside the existing light Storefront world: warm paper/pine, editorial headings, Arial controls, current photos, VI/EN and 44px controls. No redesign/new imagery. Routes are `/{locale}/shops/{shopId}/checkout`, `/{locale}/shops/{shopId}/orders/{orderId}` and a minimal `/{locale}/orders` index. All are private/no-store/noindex. Extend strict routing, BFF proxy allowlists and safe login return allowlists together.

```text
Shop name / Checkout
Recipient: name · phone · address · optional note
Complete cart: variant · quantity · reviewed unit price · line total
COD: merchandise total; no additional charges
“Stock is reserved only when your order is placed.”
[Place COD order]
→ Confirmation: Order ID · exact COD · recipient · items · status
→ My orders (minimal recovery index)
```

Revalidate the cart on entering/resuming checkout. Pending guest import, empty/unavailable/insufficient cart or unresolved cart write blocks placement. Show current price differences; the final reviewed snapshot becomes the expected prices, and backend changes after review produce a conflict. Keep recipient input for correction without silently rebasing a pending command. Stock failures never imply a partial Order.

Keep a small checkout-specific state machine: EDITING → PENDING → CONFIRMED / REJECTED / UNCERTAIN. Freeze UUID, subject, Shop, cart version and normalized payload on submit. Disable resubmission/editing while pending/uncertain. Subject preconditions in BFF and Ecommerce reject shared-cookie A→B races before mutation; client fences also discard stale callbacks across account/Shop changes. Session capabilities must allow the selected action; login is explicit and preserves the validated local destination.

For reload recovery, store **only the one unresolved checkout command** in tab-scoped `sessionStorage`, bound to subject + Shop + Order ID. This is an intentional exception for the frozen checkout request, not a persistent account-cart cache: recipient data never enters localStorage, URLs or logs. Validate/bound this record to 32 KiB, never list it to another subject, clear it on confirmed success, explicit logout/account switch, or definitive abandonment after rejection; best-effort cleanup on observing session expiry. Do not promise browser storage is encrypted or survives closing the tab/browser. If storage is denied, allow the active in-memory flow with an explicit reload-recovery warning. No background auto-submit on reload or re-login.

On uncertain response, query the own placement receipt first; exact retry uses the frozen UUID/payload and requires an explicit action. A missing receipt can mean an in-flight transaction. On confirmed success clear the local attempt and read current own Order separately. Never clear/refill a later Cart in the browser: the backend already consumed the original version atomically. A rejected price/cart/stock change requires fresh review and a new command, while the rejected one cannot later succeed. Network/5xx/401/403 alone is not definitive rejection. If local recovery is lost, the authenticated minimal own-order index is the fallback; do not guess failure and automatically place again. The unique cart-version binding adds server-side protection across tabs/devices.

Recipient data remaining in a crashed/restored tab's sessionStorage is a documented privacy limit; public/shared-device deployment needs owner review. M2.4 must not present storage cleanup as a guarantee against XSS or browser session restoration.

## Verification and release

Cover real PostgreSQL atomicity, rollback, two customers/two Shops, actual OIDC token capabilities, replay after fulfillment, same/different UUID races, checkout/cart edit/import races, reservation vs manual adjustments/Owner placement, zero/large prices, sale boundaries, Vietnamese/combining/supplementary text and migration preservation. Execute representative query plans for customer indexes and scoped lookup. Use current Node/HTTP tests and targeted manual browser checks; no new E2E framework/dependency.

Deploy Identity grants and Ecommerce schema/API before BFF/UI enablement; renew claims. Keep public discovery and Owner processing compatible, with no customer backfill or old-writer rollback after Storefront Orders exist. Verify actual opening-stock evidence and reservation-aware writers before customer fulfillment. Existing M1/P7, hosting, privacy and real-provider gates remain separate; mocks/local passing tests are not release acceptance. M2.5 adds richer tracking and cancellation/return requests, not the minimum confirmation/access required here.
