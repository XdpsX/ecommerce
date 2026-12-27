# Whole-order returns and COD refunds

A Shop owner opens a case at their discretion with a reason and the current [Order](ecommerce-order.md) version. There is no deadline or deduction by cause. Partial, missing, wrong or lost goods and external collections inconsistent with the order require separate reconciliation. Never invent a delivery, receipt or transfer to clear them.

| Original evidence | OPEN | RECEIVE all units | RECORD_REFUND |
| --- | --- | --- | --- |
| SHIPPED, UNCOLLECTED, shipment receipt, consumed allocations | Confirm no actual collection | Confirm no collection again and close | Unavailable |
| DELIVERED, COLLECTED, matching full collection receipt, zero total | Customer return | Close without transfer | Unavailable |
| Same evidence, positive total | Customer return | RECEIVED, full refund due | Record completed external transfer and close |

An OPEN case can be cancelled before receipt. Start a subsequent attempt with a new UUID. Every other non-cancelled case keeps the order unique permanently. Recorded eligibility binds the P5 command, actor, time and version to the original order and immutable line totals. The manual record attests a completed full refund outside Ecommerce. It moves no money and verifies no provider. Do not record payment details beyond a safe reference and note. A timeout must never prompt a second transfer.

## Consistency and access

The BFF relays the [Ecommerce contract](../../contracts/openapi/ecommerce.yaml). Identity grants independent `after-sales:read` and `after-sales:write` rights. Authenticate, verify the current owner and scope the resource before replay. Read permits inbox, redacted order context, case history and exact receipt. Write permits known-ID/version commands without discovery or read access. Order readers get only disposition. Inventory readers see return effects without financial references. Other rights grant no implicit access.

All commands lock Order then existing case. Only a physical receipt adding positive quantities locks [Inventory](ecommerce-inventory.md) balances in ascending SKU order. A new P5 DELIVER checks the gate under the Order lock after exact replay. Preserve original collection, order audit/version, consumed allocations and receipts. Neither product visibility nor SKU activity can invalidate a historical return.

Each original SKU gets an immutable inspection of the entire quantity. Only its sellable subset increases on-hand, leaving reserved unchanged. All damage still requires full refund for a positive collected total. No zero event or version bump. Overflow or any failed line rolls back the entire operation with its receipt.

The OPEN ID doubles as command ID. Later IDs are unique within Shop across all cases and actions. Exact canonical payload and target replay the original result before version checks. A changed payload conflicts. Keep the same ID and payload after lost acknowledgement. A missing receipt or subsequent authorization failure is inconclusive. Check the exact receipt or retry identically after verifying external records. Review current state separately. Browser recovery lives in memory only. Retain identifiers before leaving an unresolved action.

## Deployment and acceptance

1. Back up consistent data and retain the P5 opening-count gate. Rehearse V12 to V13 against populated data. Compare all orders, lines, receipts, allocations, balances and manual and reservation effects. Expect no synthetic cases. Stop on disagreement.
2. Apply Identity V15, renew tokens and verify grants. Drain every old Order writer before enabling case commands. Apply Ecommerce V13 and deploy P6-aware Ecommerce plus updated Order and Inventory consumers. Check delivery blocking and activity with renewed credentials before exposing controls.
3. Walk through failed delivery, normal and all-damaged returns, manual refund and lost-response recovery with the owner. Verify external payment and physical facts independently. Automated synthetic journeys cannot sign off on real transfers.
4. Once cases exist, pause affected writes on incident. Fix forward or use an explicitly approved consistent restore. Never restart ungated P5 writers or rewrite historical rows.

See [local query evidence](../09-quality/phase-6-query-evidence.md).
