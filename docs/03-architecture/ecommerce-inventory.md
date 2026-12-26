# Shop inventory

Ecommerce tracks physical units per immutable [SKU](ecommerce-product.md). [Shop ownership](ecommerce-shop.md) is rechecked on every request, including replay. Identity V13 grants SHOP_OWNER independent `inventory:read` and `inventory:write` permissions for ecommerce-api. Shop discovery still needs shop:read. Known inventory routes require neither discovery nor Product or Media rights. Platform roles confer no bypass.

## Reading stock

The [Ecommerce contract](../../contracts/openapi/ecommerce.yaml) defines the SKU list, detail, history, adjustment and receipt under `/api/shops/{shopId}/inventory`. The [BFF](../../contracts/openapi/backoffice-bff.yaml) relays these with its existing session and CSRF checks. Readers see minimal Product metadata and paginated history in descending Inventory version. A missing balance means zero, version 0 and no verified opening count. Recorded zero has audit data and a positive version. Both match the zero filter.

## Recording stock

Submit one signed delta and the original Inventory version. RESTOCK adds units, DAMAGE and LOSS subtract units. CORRECTION can move either way. Only a physically counted opening zero allows a zero CORRECTION at version 0. It records a 0→0 receipt at version 1. Notes are trimmed and NFC-normalized, blank becomes null and the limit is 500 Unicode code points. Physical stock must remain within 0–2,147,483,647.

V10 initializes a balance lazily, locks that SKU, checks replay again and advances the version once with an immutable receipt in the same transaction. Reused Shop/command UUIDs must match SKU, original version, delta, reason and normalized note. Replay returns the original actor and receipt even after later adjustments. A cross-SKU UUID collision rolls back the losing transaction before fresh authorization and lookup. Correct errors by making a new adjustment.

Backoffice freezes the UUID and payload on submission. A missing receipt after a timeout can mean the command is still running. Check again or explicitly retry the exact command. A later authorization failure cannot disprove a previous commit. A definitive version conflict requires review and a new command. Write-only users supply a known SKU and version and receive only their command receipt. Readers refresh current stock separately. Leaving the editor can lose the in-memory command.

Stock survives changes to SKU activation, option compatibility, Product publication and Shop visibility. These states do not restrict physical adjustments. Inventory takes no Product root lock and changes no catalog audit, version or visibility.

## Rollout and P5 prerequisites

Deploy Identity V13 and Ecommerce V10 with regenerated jOOQ before Backoffice. Renew existing tokens for the new claims. No bulk initialization or Media readiness step is required. Operators must record actual opening counts through CORRECTION and retain owner-reviewed evidence of the covered SKU set, including counted zeros. A positive version alone cannot certify accuracy.

Before reservations, reject fulfillment consumption of version-0 SKUs including new ones. Extend every manual decrease to enforce `0 <= reserved <= onHand`, drain incompatible writers and test concurrent decreases against reserve, release and consume with atomic audit and version checks. Acquire Product roots by UUID before balances by SKU UUID, with no network calls under lock.

P5 should check eligibility and prices at order creation and reserve bounded lines atomically with stable identities. Available units then equal on-hand minus reserved. Release affects reserved only. Consume reduces both once when goods leave stock. Payment callbacks must not deduct twice. Hold expiry and order, payment and fulfillment transitions remain P5 decisions. P4 includes no reservations or checkout.
