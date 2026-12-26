# Phase 4 — Inventory Management

**Implementation status** — Implemented in the current workspace following the owner’s request, including the initial zero confirmation. The approval notes in the original plan below describe planning history. See [verification evidence](#implementation-evidence--27-december-2026) for the current review state. Phase acceptance remains with the owner.

**Goal:** An authorized Shop Owner can inspect SKU stock, make an explained adjustment, and inspect its history without negative balances, lost updates, duplicate adjustments or cross-Shop access.

**Architecture:** A small `inventory` feature in Ecommerce owns a per-SKU balance and an append-only adjustment history in the existing database. Inventory has its own version, independent of the Product aggregate. Backoffice consumes protected APIs through the existing BFF. Use the installed JPA/jOOQ stack by responsibility; these conditional mutations and projections can use jOOQ without an artificial JPA entity. No new service, framework or dependency.

**Canonical context:** [M1 phase plan](../../01-product/milestones/m1-phases.md#p4--inventory-management), [Shop ownership](../../03-architecture/ecommerce-shop.md), [Product/SKU](../../03-architecture/ecommerce-product.md), [persistence](../../06-development/persistence.md), [conventions](../../06-development/conventions.md), [frontend](../../06-development/frontend.md), [testing](../../06-development/testing.md), [delivery workflow](../../06-development/workflow.md), [Backoffice PRODUCT](../../../web/backoffice/PRODUCT.md) and [DESIGN](../../../web/backoffice/DESIGN.md).

## 1. Inspected baseline and delivery boundary

- Local `develop` at `b36db07`, containing #41 Product, #42 SKU/pricing and #44 gallery/publication; working tree was clean. P3 implementation is present. This does not certify its still-separate integrated/browser/provider acceptance.
- Ecommerce migrations currently end at V9; Identity at V12. There is no application stock/balance/reservation feature or Inventory permission. Existing maintenance code using the word “inventory” inventories Media references and is unrelated.
- SKU UUID, Shop, Product, code and combination are immutable; hard SKU deletion is prohibited. SKU/price/gallery/publication currently share Product version. `ShopService.ownedDetail` provides the existing ownership check. BFF already relays `/api/ecommerce/**` to Ecommerce.
- This plan does not change P3 publication prerequisites or `effectivelyVisible = Product PUBLISHED + Shop ACTIVE/PUBLIC`; quantity is not a visibility gate.
- Intended integration branch: `phase/4-inventory-management`, based on the accepted `develop` baseline. Creating branches/worktrees, implementing, committing, pushing, PRs and merges are separate authorized actions. Re-check the base and unused migration numbers when implementation starts.

## 2. Recommended business decisions

The owner accepted the overall direction. These clarified rules, including the opening-zero exception, are submitted for final approval; they are not inferred legacy requirements.

| Concern | Recommendation and reason |
| --- | --- |
| Stock scope | One physical stock pool per SKU, owned by that SKU's immutable Shop. No warehouses/locations or cross-Shop transfers in P4. |
| Identity/lifetime | SKU identity and Shop ownership remain immutable throughout Inventory's lifetime. Hard SKU deletion is prohibited. SKU activation, deactivation and other lifecycle operations must never delete, reset or recreate a balance/history; no cascade deletion through SKU or Product lifecycle operations. |
| Quantity | `onHand`: whole physical units, from 0 through 2,147,483,647. This is the PostgreSQL integer/storage limit, not a purchasing policy. No fractional stock, negative stock, backorders or overselling. |
| Initial stock | Every existing/new SKU reads as zero/version 0 until its first successful adjustment or explicit opening-zero confirmation. This means **unverified opening stock**, not a verified physical count. A missing balance row is this defined state, not a missing SKU. Create a row lazily in the command transaction; no SKU-create coupling or bulk zero-row backfill. |
| Adjustment | One SKU per command; signed nonzero `delta`, required reason, optional note. Preview `before + delta = after`. The sole zero exception is the first `CORRECTION` confirming a physically counted opening zero at version 0: record a 0→0 receipt and advance to version 1. Reject every other zero command. No unrestricted “set quantity” endpoint; correcting a count uses a reviewed delta. |
| Reasons | `RESTOCK` requires positive delta; `DAMAGE` and `LOSS` require negative delta; `CORRECTION` allows either sign plus the sole initial-zero exception. These are explanations, not procurement/refund workflows. |
| Opening/correction | Establish actual opening stock through a reviewed `CORRECTION`, including the one-time zero confirmation above; never fabricate +1/-1 movements to verify zero. Version 0/null audit means never adjusted/unverified; zero with version >0 and its receipt means explicitly recorded zero. Neither audit state guarantees perpetual physical accuracy. Notes are optional: trim and NFC-normalize, convert blank to null, then enforce at most 500 Unicode code points. No silent opening-stock import or assumed production balance. |
| History | Store committed before/after quantities, delta, reason, normalized note, actor, timestamp and resulting Inventory version. No editing/deleting history; correct a mistake with another adjustment. This is an audit trail, not event sourcing. |
| Concurrency | Require the original Inventory `expectedVersion`. An accepted quantity change or first opening-zero confirmation increments it once; stale commands conflict rather than silently rebasing. Rejected zero commands create neither row nor history/version changes. |
| Retry | A client-generated adjustment UUID identifies one immutable command. Same Shop + UUID + same normalized payload returns its original receipt after current ownership and write authorization. Replay is Shop-scoped, not creator-scoped; `created_by` stays the original actor's audit identity. Reusing the UUID for a different payload conflicts. No automatic browser retry of writes. |
| Catalog lifecycle | Receiving/correcting physical stock is allowed for INACTIVE/incompatible SKUs, DRAFT/ARCHIVED Products and PENDING/private owned Shops. These states do not erase physical stock. Deactivation/archive changes neither balance nor history. |
| Independence | An Inventory adjustment never changes Product/SKU/price/publication audit or version. A Product or price edit never invalidates an Inventory version. Zero stock does not unpublish a Product or reject SKU activation. |
| Reservations | P4 implements physical stock and documents the P5 reservation contract below. It does not implement carts, holds, reservation expiry, order deduction or workers. Do not expose a fake `reserved = 0` API or add unused reservation columns. |

**Why this scope:** A balance alone cannot explain adjustments or safely identify an uncertain write. A balance plus adjustment history meets those concrete needs. Multiple locations, a generic stock movement engine, distributed locks, queues, caches and an event/projection framework do not solve a current P4 requirement.

## 3. Data and transaction design

### Minimal schema

Use `V10__inventory_management.sql` if still the next migration. Keep Flyway canonical and regenerate jOOQ through the existing harness.

- Add `UNIQUE(shop_id, id)` to `skus` for scoped foreign keys; retain all existing SKU identity/history constraints and hard-delete prohibition throughout Inventory's lifetime. SKU/Product lifecycle code must not delete/reset Inventory rows. All SKU→balance→history foreign keys use RESTRICT/default NO ACTION, never ON DELETE CASCADE.
- `inventory_balances`: `sku_id` primary key, `shop_id`, `on_hand integer`, `version bigint`, `updated_at`, `updated_by`; scoped FK `(shop_id,sku_id)` to SKU, unique `(shop_id,sku_id)`, nonnegative balance/version checks. A persisted row starts at zero/version 0 inside its first adjustment transaction; a failed command rolls it back. Never reassign its Shop/SKU.
- `inventory_adjustments`: client-supplied `id UUID`, `shop_id`, `sku_id`, `delta integer`, `reason`, nullable `note`, `quantity_before`, `quantity_after`, `version_after`, `created_at`, `created_by`. Primary key `(shop_id,id)` gives a durable per-Shop command identity; unique `(sku_id,version_after)` prevents duplicate history for one balance version. FK `(shop_id,sku_id)` references its balance; no cascading deletion.
- Checks protect nonzero delta except `CORRECTION` with zero before/after and `version_after = 1`, valid reason/sign, quantity bounds, `version_after > 0`, note length and `quantity_after = quantity_before + delta`; perform the arithmetic as bigint before checking integer bounds. The service additionally requires the actual locked balance to be unadjusted/version 0 for that exception. A small trigger rejects UPDATE/DELETE of adjustment rows, following existing immutable-history practice. Do not build a generic audit subsystem.
- The response identifies the adjustment UUID within the selected Shop. UUIDs are generated with the platform API; no sequence/number service. History order within a SKU is `version_after DESC`; first inspect whether the required unique `(sku_id,version_after)` index already serves it. Add other query indexes only with the execution-plan evidence below; no retention/deletion job in P4.
- No `reserved`, warehouse, inventory status, price, Media reference or copied Product lifecycle columns. List metadata is joined locally. Balance rows are not the source of the SKU inventory: lists start from scoped SKUs and LEFT JOIN balances, so unadjusted SKUs appear.

### Adjustment algorithm

Implement one explicit Spring transaction per command (`READ_COMMITTED`, existing 2s lock and 10s statement/transaction budgets); catch persistence failures outside `TransactionTemplate.execute`, including commit failures.

1. HTTP authenticates and requires `inventory:write`. Validate structure at ingress; normalize note before constraints using existing text conventions. Java uses `long` for intermediate arithmetic; reject invalid reason/sign and out-of-range results without overflow. Zero is a business validation requiring the locked initial-state check below, not an unconditional annotation rejection.
2. Inside the transaction re-check current Shop ownership, then find the target SKU by Shop + UUID. Foreign/nonexistent Shop/SKU returns scoped 404. Do this before returning any replay receipt; a UUID is never authorization.
3. Look up an existing `(shopId, adjustmentId)`. If present, compare SKU, requested `expectedVersion` (original `version_after - 1`), delta, reason and normalized note. Exact match returns the original immutable receipt even after later adjustments; otherwise return `INVENTORY_COMMAND_CONFLICT`. Replay authorization is Shop-scoped: do not require `created_by == currentActor` or rewrite `created_by`; ownership and `inventory:write` remain mandatory on every attempt. Neither path changes stock/version/history.
4. Insert the zero balance `ON CONFLICT DO NOTHING`, then lock the scoped balance row `FOR UPDATE`. Repeat the command lookup after the lock: a waiting identical request may now have a committed receipt. Check command identity before stale-version rejection.
5. Check expected Inventory version, compute and validate the resulting quantity, update balance/version/audit and insert exactly one adjustment row in the same transaction. Accept zero only for `CORRECTION` on the locked never-adjusted zero/version-0 balance; that records explicit opening verification, not a quantity change. Every other zero is rejected and rolls back lazy initialization. Capture one UTC timestamp at microsecond precision. Commit both or neither.
6. Two requests reusing one command UUID for different SKUs can lock different balances. Let the per-Shop unique command key decide the race; the loser rolls back its entire transaction, including its balance update. For that named constraint only, perform a fresh authorized scoped receipt lookup outside the failed transaction: return a matching receipt or the command conflict. Never continue in an aborted transaction or retry the mutation automatically. Unexpected constraints/errors retain central handling.

Replay responses describe the original adjustment, **not necessarily the latest balance**. Never overwrite a newer cached balance with an old receipt. With read permission invalidate/refetch the current balance/history; without it show only the command receipt.

### Lock ordering and integration

- P4 locks only one Inventory balance per adjustment. SKU identity is immutable and SKU deletion is prohibited; management is allowed in all lifecycle states, so stock adjustment needs no Product root, Category, Brand, Option or Media lock and no network call.
- Existing Product writers remain unchanged except additive UI navigation. Do not reuse Product version/lock for stock or change existing `SkuView` to embed protected quantities.
- First-write races on the missing balance must use the unique SKU key plus row lock, never `SELECT`-then-unprotected-`INSERT`. Verify both commit and rollback schedules.
- If a later P5 use case needs catalog eligibility and several stock rows, define one shared order there: Product roots sorted by UUID, then Inventory rows sorted by SKU UUID, held through commit. No Inventory-then-Product path, remote calls while locked, or new lock framework. P4 single-row adjustments remain compatible with this order.

## 4. Protected contracts and capabilities

All operations require the existing validated Ecommerce audience/scope and current ownership. Add independent `inventory:read` / `inventory:write` permissions for audience `ecommerce-api`, granted to `SHOP_OWNER` by Identity V13 if that number remains available. No new scope/client/authentication infrastructure or Platform override. Existing access tokens need normal renewal/re-authorization for new claims.

**Replay actor semantics:** Authorization is Shop-scoped rather than bound to the creator. A different principal could replay only if it independently passed the same current ownership and `inventory:write` checks; today's single immutable-owner model permits no second owning principal, and permissions or Platform status cannot substitute for ownership. Do not add Membership/Staff, delegation or owner transfer to manufacture that case. `created_by` is immutable attribution, not an additional replay predicate. The ordinary receipt GET still requires `inventory:read`. Apply these rules both to normal lookup and post-rollback unique-conflict recovery.

| Actor/capability | Allowed | Not implied |
| --- | --- | --- |
| Owner + inventory read | Scoped stock list/detail/history and command-receipt GET | Adjustment, Product administration, Media access |
| Owner + inventory write only | Known SKU/version adjustment and matching Shop-authorized command replay/receipt | Stock list/detail/history/recovery GET |
| Owner + both | Complete Inventory UI | Other owners' Shops, even with a known SKU/command UUID |
| Product read/write only | Existing Product/SKU workflows | Inventory quantities/history or adjustment |
| Inventory read without Product read | Inventory's minimal SKU code/Product name/status projection | Product detail APIs; show Product links only with Product read |
| Same owner, different selected Shop | Only resources belonging to the requested Shop | Moving a SKU/receipt between owned Shops |
| Non-owning Platform Admin | No Shop Inventory access | Platform role bypass; operation permission alone is insufficient |

Shop discovery still follows existing `shop:read`; a known Inventory route/API must not silently acquire that additional permission. Add `inventoryRead`/`inventoryWrite` capability hints, update all constructors/fixtures/generated consumers, and keep server authorization authoritative.

| Method/path under `/api/shops/{shopId}` | Permission | Result |
| --- | --- | --- |
| `GET /inventory` | read | `PageResponse<InventoryItem>` from all scoped SKUs, including virtual zero balances |
| `GET /inventory/{skuId}` | read | `InventoryItem` |
| `GET /inventory/{skuId}/adjustments` | read | Paginated immutable receipts, newest Inventory version first |
| `POST /inventory/{skuId}/adjustments` | write | HTTP 200 original/new `InventoryAdjustmentView`; one stable body for both outcomes |
| `GET /inventory/adjustments/{adjustmentId}` | read | Exact scoped command receipt for uncertain-write recovery |

- `InventoryItem`: `skuId, productId, skuCode, productName, skuStatus, onHand, version, updatedAt, updatedBy`; never-adjusted audit is null, displayed explicitly as “Opening stock not verified / Chưa xác nhận tồn đầu kỳ”, alongside the defined zero. Zero at version >0 retains its adjustment audit/history and is visibly distinct. Derive the distinction from version/audit; no redundant status column or claim that a later balance is a fresh physical count. Detail/list refer to Inventory version, not Product version. No image or option-definition lookup is required.
- Command: `{adjustmentId: UUID, expectedVersion: nonnegative long, delta: integer, reason: enum, note: string|null}`. Delta range is -2,147,483,647 through +2,147,483,647; zero is permitted solely for initial `CORRECTION` at actual version 0 as defined above. Reject fractional/overflowing numbers and numeric enum ordinals. For notes, use existing normalization and Hibernate Validator `@CodePointLength`; match PostgreSQL `char_length` and frontend code-point counting on the NFC value. Reject database-invalid text at ingress rather than silently stripping it. No client actor/timestamp or arbitrary absolute balance.
- Receipt: `id, skuId, delta, reason, note, quantityBefore, quantityAfter, versionAfter, createdAt, createdBy`. Treat it as historical even on its first response. No redundant `replayed` flag or separate idempotency table is needed.
- List: validated `page` default 0, `size` default 20/max 100; optional literal `q` (max 200 normalized code points; SKU code or Product name), `productId`, `skuStatus`, `stockState=IN_STOCK|OUT_OF_STOCK`. Positive physical quantity defines IN_STOCK only; this is not a promise of checkout eligibility. Defaults include inactive/historical SKUs. Sort allowlist `skuCode|onHand|updatedAt`, `asc|desc`; default code ascending, stable SKU UUID tie-breaker, unadjusted audit sorts NULLS LAST. No dynamic SQL from raw sort inputs.
- History uses the same bounded page defaults; no export, totals dashboard or unbounded movement response. Use one read snapshot for a paginated response/count; a detail refresh is not a snapshot of all future history pages.
- **Query performance gate (Task 3):** On disposable PostgreSQL, seed representative multi-Shop data: a large selected Shop, smaller/empty Shops, common/rare search terms, mixed SKU states, many virtual-zero SKUs, adjusted zeros/nonzeros and skewed history. A practical starting fixture is 10,000 SKUs in the large Shop and 100,000 total adjustment rows; record actual row counts/distribution and increase it if intended use exceeds them. Run `ANALYZE`, then `EXPLAIN (ANALYZE, BUFFERS)` for actual primary list/search/filter combinations, every sort field/direction, count, first/deep pagination, scoped detail, history pagination and exact receipt lookup. Include the LEFT JOIN/COALESCE zero predicates and low-selectivity cases. Record timings, rows scanned/removed, join/sort strategy, buffer use and spills in the implementation verification evidence. Check existing indexes first; add a query index only with a named access path and before/after evidence. Required PK/unique integrity indexes remain required. A sequential scan can be correct; do not assert a particular plan, add trigram extensions/dependencies or build a benchmark framework. Material unexplained growth, repeated per-row queries or spills require correction or an explicit owner-reviewed limitation before acceptance.
- Existing error contract: 400 `VALIDATION_FAILED` for structural/sign/zero errors; 401/403 existing authentication/permission errors; 404 `INVENTORY_SKU_NOT_FOUND` / `INVENTORY_ADJUSTMENT_NOT_FOUND` with existing Shop not-found semantics; 409 `INVENTORY_VERSION_CONFLICT`, `INVENTORY_INSUFFICIENT_STOCK`, `INVENTORY_QUANTITY_LIMIT`, `INVENTORY_COMMAND_CONFLICT`; 503 existing `WRITE_CONTENTION`. Map only known conflicts, log unexpected errors centrally without notes/raw SQL/tokens.
- Update Ecommerce + BFF OpenAPI, regenerate Orval; keep BFF routing/CSRF/token handling unchanged unless a concrete failing contract proves a change necessary. All Inventory responses retain the existing no-store policy.

## 5. Backoffice composition and safe recovery

**Impeccable Shape brief — proposed:** Operate mode for a Shop Owner reviewing stock and making occasional explained corrections. Retain approved DESIGN tokens, existing sidebar, tables, controls and dialogs. The focal interaction is the clear before → change → after preview, not a new dashboard or visual system.

- Add “Inventory / Tồn kho” under the current Shop navigation. `/shops/{shopId}/inventory` lists Product name, SKU code/status, on-hand quantity, last adjustment actor/time and a detail action. Filters use existing draft/apply/outlined-clear behavior and URL state. Zero is a real value, not an empty state; version-0 zero must also carry the unverified-opening label in list/detail and adjustment preview. A physically confirmed/adjusted zero shows its version >0 and receipt. The zero-stock filter includes both and must not imply physical verification. No new navigation group of speculative warehouse screens.
- `/shops/{shopId}/inventory/{skuId}` shows the current physical quantity, Inventory version/audit, an Adjust action and paginated history. Add a capability-gated link from the existing SKU editor/table to this route; keep Product/SKU dirty-navigation protection. Product metadata links depend on Product read, not Inventory read.
- With write but no read, a known-SKU detail route shows only an explicit known-version adjustment form and returned receipts; no automatic GET, inferred balance, history or picker. Root navigation can offer a known-SKU UUID entry, without hidden discovery requests. Neither permission shows a denied state.
- Adjustment dialog: Increase/Decrease, positive whole-unit amount, reason and optional note with code-point counter. Send one signed delta. Constrain reason/direction consistently, show before/after when read access exists, and show the submitted delta/version explicitly in write-only mode. For a known version-0 opening only, allow `CORRECTION` with amount zero and an explicit “Confirm counted opening stock is zero” confirmation; this records a receipt/version through the same endpoint, not a new workflow. Reject all other zero/overflow/invalid submissions; the server remains authoritative. Use existing confirmation/focus/backdrop/dirty-dismiss behavior.
- Generate an adjustment UUID on first confirmed submission and freeze the normalized request while pending or uncertain. Disable mutation auto-retry. Block accidental double-submit; do not silently clear an unresolved result or replace its ID on a network error. A known rejected validation can be edited; any new payload gets a new UUID.
- On a definitive version conflict, retain the draft/original snapshot; with read access load current balance, compare the quantities and require explicit confirmation to submit against its version with a **new** UUID. Do not auto-apply the old delta to a newer balance.
- On timeout/offline/unknown 5xx, retain UUID + exact body and show “Check adjustment”. Read recovery uses the exact command endpoint first, not equality of current quantity. A 404 can mean the original transaction is still in flight; a failed/403 check is not proof of rollback. Offer only an explicit retry of the identical command/UUID until resolved or deliberately abandoned. Server uniqueness makes that retry safe. With no read, the identical write retry is available without a hidden GET. Show historical receipts as historical, then separately refresh current stock when permitted.
- After resolution a further deliberate adjustment gets a new UUID. Reload/navigation cannot promise to preserve a draft: use existing dirty/before-unload guards and warn before leaving an uncertain result. Do not add persistent browser storage of mutation payloads; history remains the durable recovery source for readers.
- Query/draft/recovery keys include session generation, subject, Shop, SKU and editor entry. Shop/session changes detach/abort old reads and fence late mutations, messages, receipts and cache updates. Never remount or reset a dirty editor solely because a background version changed.
- EN/VI and Light/Dark, 360/760/1280px and 200% zoom; page breadcrumbs, outlined secondary actions, accessible numeric labels/signs, keyboard dialog focus/return, announced save/conflict, and localized dates/reasons. Allow the table region to scroll; no document-wide overflow. No AI imagery is needed.

### Small Inventory-only recovery state machine

Use one explicit feature-owned discriminated state (or a focused reducer if that is clearer), with five states below. Keep the frozen command and original snapshot only where needed. Reuse existing API/dialog atoms, not a generic command orchestrator, recovery framework or new state-machine dependency.

| State | Allowed actions and transition |
| --- | --- |
| `editing` | Change draft. Confirm freezes normalized payload + UUID and enters `pending`; cancellation follows dirty-dialog rules. |
| `pending` | Disable edits and additional sends. Success or a matching immutable receipt → `resolved`; a proven rejection of this command → `rejected`; loss of response/ambiguous failure → `uncertain`. |
| `uncertain` | Preserve the exact UUID/body and original snapshot. Receipt lookup is read-only; matching receipt → `resolved`, while 404/failed/forbidden lookup stays `uncertain`. Explicit identical retry → `pending` with the same UUID/body. No edited/new-ID retry or silent rebase of this command. Deliberate abandonment warns it may have committed and uses existing leave guards. |
| `resolved` | Show the historical receipt. Fetch current stock separately when permitted; never replace newer stock with this receipt. A new deliberate adjustment → `editing` with a new command identity. |
| `rejected` | Show the definitive validation/business/authorization conflict and retain the attempted draft. A reviewed correction/new command → `editing`, then a new UUID on confirmation. A stale version requires explicit current-state comparison before resubmission. |

`rejected` means the result proves this command was not applied. After an uncertain attempt, a later 401/403, failed lookup or gateway error does not establish that earlier attempt rolled back: remain `uncertain`. A matching receipt resolves it; a server response with conclusive command rejection may reject it. Do not derive the workflow from independent `isError`/`hasReceipt`/`isPending` booleans that can contradict each other. Background reads and permission hints do not advance/rebase the frozen command.

## 6. P5 handoff: reservation contract, documentation only in P4

- `onHand` remains physical stock. P5 will add reserved quantity/hold identities when an actual order-creation consumer exists; then `available = onHand - reserved`, with `0 <= reserved <= onHand`. Do not name P4 `onHand` “available to sell” in APIs or UI.
- Recommend reserving in the local order-creation transaction after server-side eligibility/price checks, not on cart edits. Cross-Shop order lines are not assumed. Reserve a bounded set of lines atomically, with stable request/order identities; repeated reserve/release/consume must not change stock twice.
- Reservation changes reserved quantity only; consume decreases on-hand and reserved together; cancel/expire releases reserved only. “Consume” should occur when goods are confirmed to leave stock (the concrete fulfillment transition must be selected with P5). No double deduction on payment callbacks. A failed payment does not itself prove goods never left stock.
- P5 must set hold duration/expiry, order/payment/fulfillment transitions and bounded cleanup based on its chosen payment flow. Those are genuine P5 decisions, not an arbitrary TTL or payment provider introduced here.
- Before enabling any reservations, P5 must atomically extend the manual-adjustment guard so a decrease cannot take physical stock below outstanding reserved stock, and use the same Inventory version/lock protocol. Updating this writer and its concurrency tests is a release prerequisite, not optional later cleanup. Existing P4 writers may not continue after that invariant is introduced.
- **P5 enablement gates:** Establish and owner-review actual opening balances for every SKU included in fulfillment, explicitly confirming physically counted zero where relevant; version 0 is not verified stock. Preserve evidence of the covered SKU set and its corrections/confirmations. P5 must reject consumption at Inventory version 0, including for a SKU created later, until its opening stock is recorded. Version >0 establishes a recorded adjustment/confirmation, not independent proof of physical accuracy; the owner-reviewed opening-stock rollout gate remains mandatory. This future guard and the reserved-stock guard must be tested before enabling reservation operations: concurrent manual decrease versus reserve, consume and release must preserve `0 <= reserved <= onHand`, the Inventory version and atomic audit outcomes. Drain all incompatible old writers before enablement. P4's physical balance and independent Inventory version remain the foundation; no reservation column, placeholder API, checkout or worker is implemented in P4.
- Keep publication/visibility separate from stock. Checkout sellability will combine catalog/Shop eligibility and available quantity at the final write boundary; P4 neither creates a checkout API nor changes P3 eligibility.

## 7. Implementation tasks and verification

Implement sequentially after owner approval. Keep each task buildable/testable; tests follow repository risk policy, not one test class per helper. Do not hand-edit generated output, create extra dependencies or retrofit unrelated modules.

### Task 1 — Entitlements and capability plumbing

- Add Identity `V13__ecommerce_inventory_permissions.sql`; grant the two independent permissions only to `SHOP_OWNER` under existing Ecommerce audience/scope rules. Extend existing entitlement/issued-token tests, including unchanged old roles and fresh token behavior.
- Extend Ecommerce `workspace/WorkspaceCapabilities.java`, `WorkspaceController`, OpenAPI capability schemas and every affected fixture/consumer. Regenerate the browser model; retain existing permission combinations.
- Verify Identity permission tests, Ecommerce workspace/security contract tests and frontend typecheck. No Inventory HTTP routes are exposed without their explicit security matcher.
- Suggested commit: `feat(identity): add Shop inventory entitlements`.

### Task 2 — Atomic adjustments, schema and command receipts

- Add Ecommerce V10 schema and feature-owned `inventory/{adapter/web,service,repository,dto,exception}`. Start with concrete `InventoryService`, `InventoryRepository`, `InventoryController`, request/receipt DTOs and typed errors. Use jOOQ for the conditional/bounded SQL; no mandatory entity, service interface, duplicate command DTO or generic command runner.
- Implement POST adjustment + exact receipt GET, permission matchers and centralized known-conflict mapping. Keep authentication, ownership and read/write permissions distinct. Publish these contracts and generated clients as needed without UI exposure yet.
- PostgreSQL integration tests prove initial unverified zero/first adjustment, one-time counted-zero confirmation and rejection of subsequent zero commands, decrease/limits/sign rejection, exact replay before stale check, changed-payload ID conflict, rollback/commit failure, one audit row/version per change, and same-SKU/different-SKU concurrent command-key races. Replay attribution remains the original `created_by`; test current ownership/permission rejection on replay and post-rollback recovery. Barrier tests must demonstrate the contender reached the contested write.
- Rehearse populated V9→V10 preserving existing Product/SKU IDs, prices, Product versions, publication and gallery; verify both an existing and a subsequently created SKU appear logically at unverified zero without balance backfill. Include DB scope/FK, SKU hard-delete/identity and immutable-history protections; lifecycle regressions must prove balances/history are never reset or cascade-deleted. This is a meaningful data rehearsal, not a standalone “Flyway runs” test.
- Suggested commit: `feat(inventory): add atomic versioned stock adjustments`.

### Task 3 — Bounded stock/history reads and authorization

- Add `InventoryQueryRepository`, query models and views; implement list/detail/history using LEFT JOIN from scoped SKUs, deterministic pagination and local Product name. Reuse `PageResponse`; no Media, Identity account lookup or per-row query.
- Update both OpenAPI contracts; test list/count/filter/sort, virtual-zero audit semantics, history ordering, exact command lookup and independent Product/Inventory permission combinations. Ordinary reads never create balance rows.
- Execute the representative-data query-performance gate in section 4, including actual count/search/sort/deep-page queries and existing-index inspection. Record query plans and before/after evidence for any added index in the handoff; do not introduce speculative indexes or permanent performance infrastructure.
- Extend `ResourceServerSecurityIT` and reuse the real-issued Identity token fixture for at least one allowed Inventory command/read plus foreign-Shop and missing-permission rejection. Test two same-owner Shops, another owner, foreign SKU/receipt IDs and a non-owning Platform Admin. Token claims and HTTP authorization must both be exercised; frontend mocks are not this evidence.
- Verify Task 2 replay/rollback races remain correct with scoped reads. Suggested commit: `feat(inventory): expose scoped stock and adjustment history`.

### Task 4 — Read screens and existing SKU navigation

- Create `web/backoffice/src/features/inventory/{api,model,pages,components,locales}` only as needed: `InventoryListPage`, `InventoryDetailPage`, a focused history composition and search/query helpers.
- Update `app/router/router.tsx`, a focused Inventory route adapter following `ProductRoutes`, `PrimaryNavigation`, app i18n resources, generated clients and capability fixtures. Add a narrow Inventory link to Product SKU UI; no quantities in `SkuView`, private cross-feature imports or Product form reorganization.
- Verify independent permission modes, URL filters/back navigation, unverified opening zero versus explicitly adjusted zero, empty/loading/error states and same-owner Shop switching with existing page/component test tooling. Reuse current UI atoms and approved tokens. Suggested commit: `feat(backoffice): add Shop inventory views`.

### Task 5 — Adjustment dialog and explicit recovery

- Add `InventoryAdjustmentDialog` and a feature-specific draft/request model only where it carries the frozen UUID/body and original snapshot. Reuse existing dialog/form/error patterns; no generic CRUD/recovery framework.
- Implement the five-state Inventory-only recovery model in section 5, including write-only known-ID/version mode. Define what the user sees for insufficient stock, stale version, service contention and an unknown result separately; no generic orchestration/recovery framework.
- Tests cover meaningful state transitions, normal adjustment, opening-zero confirmation and other zero/fraction/sign/limit rejection, double click, background refetch preserving original version, response loss after commit, in-flight 404 receipt recovery, identical retry, ambiguous authorization failure after uncertainty, reviewed new command after stale rejection, historical replay not replacing newer stock, read-only/write-only access, and late results after Shop/session switch.
- Render/check both languages/themes and narrow/zoom/keyboard states. Suggested commit: `feat(backoffice): add safe stock adjustment and recovery`.

### Task 6 — Handoff, rollout and phase acceptance

- After implementation, add concise `docs/03-architecture/ecommerce-inventory.md` as canonical Inventory rules, link from the architecture index, and update affected Ecommerce/Backoffice READMEs/PRODUCT, Shop/Product handoff and M1 phase context where relevant. Keep proposed rules out of canonical implemented descriptions until then. Preserve ADR history and DESIGN tokens; no new ADR is required merely to document this feature.
- Rollout: Identity migration/claims and Ecommerce migration/API before new Backoffice. Existing P3 clients remain compatible; no startup dependency on Media/provider readiness is introduced. Existing SKUs start at unverified zero, not a claim that actual shelves are empty. Establish and document owner-reviewed actual opening balances, including explicit counted-zero confirmations, for the relevant SKU set as a mandatory P5 fulfillment-consumption prerequisite. P5 must implement the enablement/concurrency gates in section 6 before any reservation is enabled; this is not an optional operations note. No live data import/provider change is authorized by this plan.
- Run the QA cases below against an integrated browser→BFF→Ecommerce→Identity session and disposable representative data; report evidence, first failures, corrections and skipped checks. Accept P4 only after owner review of the results. Keep outstanding P3 integrated/provider evidence separate rather than claiming Inventory tests completed it.
- Suggested commit: `docs(inventory): document stock rules and P5 handoff`. Do not push, open issues/PRs or merge without separate authorization.

### Practical check commands

Use existing tooling; confirm the selected test names during implementation rather than adding a test merely to satisfy a command.

```powershell
# From repository root, after adding migrations: existing clean codegen + verification harness.
./tooling/scripts/codegen-ecommerce.ps1

# Relevant Identity suite after its generated output is current.
./services/identity/mvnw.cmd -B --no-transfer-progress -f services/identity/pom.xml verify

# Focused reruns should select the actual Inventory PostgreSQL, HTTP/security and contract tests.
# Before final handoff, normal Ecommerce verify includes the existing P3 regressions.
./services/ecommerce/mvnw.cmd -B --no-transfer-progress -f services/ecommerce/pom.xml verify

Push-Location web/backoffice
try {
    pnpm generate:api
    pnpm lint
    pnpm test
    pnpm build
    pnpm exec prettier --check src/features/inventory
} finally {
    Pop-Location
}
git diff --check
```

Generation must be deterministic; inspect regenerated drift instead of accepting it automatically. Keep test fixtures isolated and disposable. Run baseline checks first so inherited failures are identified; do not comment out failing tests or increase timeouts to hide races. Read existing Sonar findings if MCP is available during maintainability review; no automatic full scan. No automated E2E/visual-regression framework is added.

## 8. QA review corner — draft acceptance cases

**Feature/environment:** Proposed P4 against isolated integrated services; not executed. **Fixtures:** Owner A owns Shop A1/A2, Owner B owns Shop B1; one non-owning Platform Admin; adjustable permission variants; existing and new SKUs. Each case starts with its own SKU/data or an explicitly reset disposable fixture. UI notes use non-sensitive sample text. P0/P1 follow the [manual QA convention](../../09-quality/manual/README.md).

| ID | Scenario | Preconditions | Steps | Test data | Expected result | Priority | Type |
| --- | --- | --- | --- | --- | --- | --- | --- |
| INV-001 | Initial and received stock | Owned never-adjusted SKU; actual count verified by operator | 1. Open Inventory; 2. Open SKU; 3. Record opening count and confirm; 4. Refresh history | CORRECTION +10, version 0 | Before: zero/version 0/null audit and explicit unverified-opening label; after: 10/version 1, exactly one +10 receipt with current actor | P1 | Positive |
| INV-002 | Allowed decrease and recorded zero balance | Dedicated SKU at 10/version 1; another never-adjusted zero SKU | 1. Decrease by 10; 2. Compare list/detail/history of both zero SKUs | LOSS -10 | Adjusted SKU: zero/version 2 with receipt; other: zero/version 0/unverified label; zero-stock filter includes both without conflating verification; no publication/activation change | P1 | Boundary |
| INV-003 | Invalid quantities/signs | Dedicated SKU at 3 | 1. Submit invalid API bodies; 2. Check balance/history | Zero, fraction, DAMAGE +1, RESTOCK -1, LOSS -4 | Zero/fraction/sign errors rejected; insufficient stock returns named 409; no partial balance/audit/version changes | P0 | Negative |
| INV-004 | Maximum and overflow | Dedicated SKU at 2,147,483,647 | 1. Attempt +1; 2. Inspect balance/history; 3. Try an out-of-range JSON number | CORRECTION +1 | Limit returns named 409; invalid input returns 400; quantity never wraps or becomes negative | P1 | Boundary |
| INV-005 | Concurrent adjustments | Dedicated SKU at 10/version 1, two independent sessions | 1. Submit -7 from both using version 1 and distinct IDs; 2. Inspect receipts/history | Two LOSS -7 | One commit, one version conflict; final 3/version 2, one added receipt | P0 | Integration |
| INV-006 | Identical concurrent/repeated command and attribution | Dedicated owned SKU | 1. Send one command twice concurrently; 2. Repeat after a later independent adjustment and token renewal; 3. Try a different non-owning principal with write permission | Same UUID and normalized body | Authorized replays return original receipt/created_by with no extra mutation; different principal fails ownership before replay details are returned; no creator-only predicate substitutes for Shop checks | P0 | Integration |
| INV-007 | UUID reused for another command | Two dedicated SKUs in one owned Shop | 1. Submit different bodies/SKUs with one UUID, including concurrently; 2. Inspect both histories | Same UUID, different SKU/delta/note | At most one command commits; other returns command conflict; losing balance/version changes roll back | P0 | Negative |
| INV-008 | Lost response and in-flight receipt lookup | Read/write owner; proxy/test fixture can lose response or delay commit | 1. Submit; 2. Lose response; 3. Check receipt before/after commit; 4. Explicitly retry identical body/UUID | RESTOCK +5 | Draft/UUID retained; early 404 is not “failed”; at most one +5; later stock is separately refreshed | P0 | Integration |
| INV-009 | Shop/resource isolation | A1/A2 same owner and B1 another owner have stock/receipts | 1. Call list/count/detail/history/receipt/POST with foreign Shop/SKU/receipt combinations; 2. Try Platform principal | Valid operation permission, wrong resource scope | No foreign quantities, names, counts or receipts leak; scoped 404/403; no balance change in any foreign Shop | P0 | Security |
| INV-010 | Independent read/write rights | Four permission variants in an owned Shop | 1. Exercise read-only, write-only, neither, and Inventory-read/no-Product-read; 2. Inspect network calls | Known SKU/version and command UUID | Read-only cannot POST; write-only makes no protected GET and can retry its command; neither denied; Inventory read needs no Product/Media permission | P0 | Security |
| INV-011 | Immutable identity and lifecycle retention | Stocked SKU with adjustment history and valid Product/SKU setup | 1. Edit price; 2. Deactivate/reactivate or archive when allowed; 3. Attempt forbidden hard delete/reassignment in disposable DB test; 4. Adjust stock | Inventory CORRECTION +1 | SKU/Shop identity remains immutable; hard delete fails; no lifecycle action resets/deletes/cascades balance/history; stock edit preserves Product version/audit | P1 | Regression |
| INV-012 | Conflict and dirty-draft preservation | Two sessions, adjustment dialog open | 1. Change stock elsewhere; 2. Trigger refetch; 3. Submit draft; 4. Review latest; 5. Confirm a new command | Original version 1, current version 2 | Refetch does not rebase draft; stale rejection retains values; reviewed submission gets new UUID/current version | P1 | Integration |
| INV-013 | Same-owner Shop/session switch | Slow read/write/recovery response and a dirty dialog | 1. Attempt switch and cancel; 2. Confirm switch/logout; 3. Release old response | A1→A2, then another session | Cancel preserves draft; confirmed exit fences old callbacks/cache/messages; no receipt or stock enters new context | P0 | Security |
| INV-014 | History, Unicode and accessible UI | Owned SKU with several adjustments | 1. Enter Vietnamese combining text/emoji note; 2. Page history; 3. Use keyboard at narrow/zoom sizes in both themes/languages | Normalized note at/over 500 code points; 360/760/1280px; 200% zoom | Canonical limit matches API/database; clear before/delta/after, stable history order, no clipped actions/document overflow, focus restored and results announced | P1 | Positive |
| INV-015 | Explicit counted-zero opening | Dedicated never-adjusted SKU physically counted as zero | 1. Confirm opening zero; 2. Replay same command; 3. Submit a different zero command at current version | CORRECTION 0/version 0, same UUID retry, then new UUID/version 1 | First confirmation creates one 0→0 receipt/version 1; replay changes nothing; later zero is rejected; UI distinguishes confirmed opening zero from never-adjusted zero | P1 | Boundary |
| INV-016 | Representative query plans | Disposable multi-Shop representative data from section 4, statistics refreshed | 1. Run primary queries with EXPLAIN ANALYZE/BUFFERS; 2. Inspect count/search/filter/all sort/pagination cases; 3. Compare before/after any proposed query index | At least the recorded representative fixture; common/rare terms and first/deep pages | Evidence names actual queries/data, timings/scans/sorts/buffers/spills; existing integrity indexes reused where sufficient; no speculative index or unexplained material performance issue accepted | P1 | Integration |

**Evidence gaps:** These are proposed expected outcomes contingent on plan approval. Automated race tests need database barriers, not browser timing. Manual UI checks do not replace API authorization/transaction tests, and mocked tests do not establish an integrated session. No test above has been run for P4.

### Copyable prompt for an external QA/design review

> Review this revised P4 Inventory plan against the included repository baseline. Challenge correctness and unnecessary complexity; do not expand scope into warehouses, ERP, checkout or event infrastructure. In particular: (1) Can zero-row initialization, opening-zero confirmation, row locks and expectedVersion lose a command or confuse unverified with recorded stock? (2) Can the same adjustment UUID race across two SKUs or lost responses change stock twice? (3) Do the explicit Shop-scoped replay policy, immutable actor attribution and read/write boundaries preserve ownership? (4) Does the five-state Inventory-only recovery model preserve frozen commands and avoid replacing newer stock with old receipts or leaking across Shop switches? (5) Are execution-plan evidence and index choices tied to actual query requirements? (6) Are immutable SKU/history retention and the mandatory P5 opening-stock/reserved-stock gates explicit and concurrency-testable? Report blockers separately from optional improvements, with a concrete failing sequence and the smallest correction. The owner approved the overall architecture/scope/six tasks; final clarification approval, including the opening-zero exception, and all implementation/acceptance are still pending.

## Owner review summary

The accepted architecture/scope and all six task boundaries are unchanged. Clarifications make SKU/Shop identity and history retention permanent, define Shop-scoped replay with original actor attribution, require the five-state Inventory-only recovery model and measured query-plan verification, and make actual opening-stock establishment plus concurrency-tested reserved-stock protection mandatory P5 gates.

**Original final-approval point:** approve the narrow initial `CORRECTION` 0→0 confirmation so a real counted opening zero can be recorded without fake movements. It reuses the same command, history, version, permissions and recovery model; all other zero commands remain rejected. No other unresolved P4 business question is identified. Reservation TTL and concrete order/payment/fulfillment transitions remain intentionally deferred P5 decisions. No implementation, branch, issue, PR or commit is authorized until final approval.

## Implementation evidence — 27 December 2026

The implementation request includes the counted-zero refinement above. Acceptance is pending owner review. No production opening balances were imported.

### INV-016 query measurements

Disposable PostgreSQL 18.6, migrated schema, 4 MB work_mem, ANALYZE then EXPLAIN (ANALYZE, BUFFERS) on the repository query shapes. One Product per SKU. Large Shop has 10,000 SKUs (2,500 inactive, 6,000 virtual zeros, 800 recorded zeros, 3,200 positive), small Shop 100, third Shop empty. Of 100,000 receipts one SKU holds 18,020. Common name matches 9,999 rows in the large Shop and Rare matches one. Page size 20. Scans approximate base relation rows visited across loops, including filtered rows. Removed includes join filters. Buffer totals are root shared hits and reads. No temporary blocks written.

| Case and offset | ms | Scanned / removed | Hit / read | Plan operators |
| --- | ---: | ---: | ---: | --- |
| Code asc 0 | 0.168 | 63 / 0 | 129 / 0 | Incremental Sort, Nested Loop, Index Scan |
| Code asc 9000 | 14.546 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| Code desc 0 | 14.439 | 24300 / 300 | 474 / 0 | top-N heapsort, Hash Join, Seq Scan |
| Code desc 9000 | 19.149 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| On hand asc 0 | 13.992 | 24300 / 300 | 474 / 0 | top-N heapsort, Hash Join, Seq Scan |
| On hand asc 9000 | 20.326 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| On hand desc 0 | 11.939 | 24300 / 300 | 474 / 0 | top-N heapsort, Hash Join, Seq Scan |
| On hand desc 9000 | 17.612 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| Updated asc 0 | 17.65 | 24300 / 300 | 474 / 0 | top-N heapsort, Hash Join, Seq Scan |
| Updated asc 9000 | 25.127 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| Updated desc 0 | 16.539 | 24300 / 300 | 474 / 0 | top-N heapsort, Hash Join, Seq Scan |
| Updated desc 9000 | 16.164 | 24300 / 300 | 474 / 0 | quicksort, Hash Join, Seq Scan |
| All count | 5.584 | 20200 / 200 | 423 / 0 | Hash Join, Seq Scan |
| Common | 0.226 | 63 / 0 | 132 / 0 | Incremental Sort, Nested Loop, Index Scan |
| Common count | 18.718 | 20200 / 201 | 423 / 0 | Hash Join, Seq Scan |
| Rare | 15.356 | 20201 / 10199 | 426 / 0 | quicksort, Nested Loop, Hash Join, Seq Scan, Index Scan |
| Rare count | 16.658 | 20200 / 10199 | 423 / 0 | Hash Join, Seq Scan |
| Code | 15.51 | 20201 / 10199 | 426 / 0 | quicksort, Nested Loop, Hash Join, Seq Scan, Index Scan |
| Code count | 14.487 | 20200 / 10199 | 423 / 0 | Hash Join, Seq Scan |
| Product | 0.338 | 3 / 0 | 9 / 0 | Nested Loop, Index Scan |
| Product count | 0.081 | 2 / 0 | 6 / 0 | Nested Loop, Index Scan, Index Only Scan |
| Inactive | 0.202 | 126 / 63 | 130 / 0 | Incremental Sort, Nested Loop, Index Scan |
| Inactive count | 3.509 | 20200 / 7700 | 423 / 0 | Hash Join, Seq Scan |
| Positive | 0.212 | 73 / 5 | 144 / 0 | Incremental Sort, Nested Loop, Index Scan |
| Positive count | 9.284 | 24300 / 7100 | 474 / 0 | Hash Join, Seq Scan |
| Zero | 19.323 | 21000 / 3400 | 20650 / 0 | top-N heapsort, Nested Loop, Hash Join, Seq Scan, Index Scan |
| Zero count | 15.994 | 21000 / 3400 | 20650 / 0 | Nested Loop, Hash Join, Seq Scan, Index Scan |
| Combined | 12.278 | 19300 / 5100 | 15550 / 0 | top-N heapsort, Nested Loop, Hash Join, Seq Scan, Index Scan |
| Combined count | 14.696 | 19300 / 5100 | 15550 / 0 | Nested Loop, Hash Join, Seq Scan, Index Scan |
| Small | 0.269 | 141 / 1256 | 72 / 0 | Incremental Sort, Nested Loop, Index Scan, Bitmap Heap Scan, Bitmap Index Scan |
| Empty | 0.038 | 0 / 0 | 2 / 0 | Incremental Sort, Nested Loop, Index Scan |
| Detail | 0.142 | 3 / 0 | 9 / 0 | Nested Loop, Index Scan |
| Receipt | 0.033 | 1 / 0 | 4 / 0 | Index Scan |
| History count | 3.087 | 18020 / 0 | 404 / 0 | Bitmap Heap Scan, Bitmap Index Scan |
| History 0 | 0.031 | 20 / 0 | 4 / 0 | Index Scan |
| History 17000 | 5.626 | 18020 / 0 | 404 / 0 | quicksort, Bitmap Heap Scan, Bitmap Index Scan |

The existing Shop/code unique index serves the first code page. Quantity and audit ordering across unadjusted SKUs requires joining before sorting. Broad filters and deep offsets process much of this Shop. History reuses the SKU/version unique index and receipt lookup the Shop/command primary key. No additional query index was justified at this size. These are isolated samples, not production latency guarantees.

### Verification and handoff

- Identity V13 and Ecommerce V10 run before Backoffice. Both jOOQ generation and browser generation ran. Browser regeneration produced identical file hashes. The initial combined harness stopped at Spotless while DTOs were being written. Separate service verification followed formatting.
- Identity migration assertions now include exactly two more permission rows and verify both grants belong to SHOP_OWNER. ProductMigrationIT used a lexical comparison that included V10 among the pre-V7 migrations. Both checksum queries now target exactly V1–V6.
- Real session drill used temporary PostgreSQL 18.6 and Redis, a generated signing key, a test owner with two Shops, another owner's Shop and 25 SKUs. Chrome signed in via BFF and Identity, opened detail and submitted CORRECTION +10. UI displayed the receipt, PostgreSQL had 10 units, version 1 and one receipt. Escape returned focus to Adjust stock.
- Additional requests in that authenticated browser session confirmed list count 25, scoped 404s for a SKU and receipt under the other owned Shop and for the foreign Shop, 400 for invalid signs, fractions and repeat zero, and named conflicts for insufficient stock, reused ID and overflow. Two concurrent -7 commands at version 1 returned 200 and 409, leaving 3 units at version 2. A second SKU was confirmed zero, replayed, then raised to the integer limit. Replaying the original zero still returned the historical receipt and history remained at two entries.
- PostgreSQL tests separately cover commit failure, first-write waits, cross-SKU collision rollback, authorization on replay and immutable history. Real issued tokens cover owner, foreign, admin and write-permission removal. The UI suite uses mocked HTTP for lost responses, in-flight receipt 404, identical retry, write-only access, draft preservation across reconnect and a delayed response after Shop exit. A test initially left before the simulated POST reached its barrier. It now waits for the actual request.
- Browser layout checks use fixture HTTP responses. They do not certify native 200% zoom, a full assistive technology pass or all INV-001–016 cases through the integrated browser. No live imports, reservation writer, external publishing or P3 provider acceptance were performed.
- INV-008 integrated fault injection used a temporary loopback proxy. The proxy held the POST and returned 504 to Chrome. The first receipt check returned 404 and PostgreSQL still had no adjustment. Forwarding the original request once yielded 200. A second UI check resolved the receipt, with exactly one change and one history row. The isolated frontend test additionally covers forbidden retry after uncertainty.
- The production browser bundle with fixture data rendered 32 list/editor combinations across EN/VI, Light/Dark and 360/640/760/1280 CSS pixels. Document and viewport widths matched. The dialog content fit its scroll width and used full width through 760px, then 600px on desktop. The first sizing pass exposed an incorrect desktop width from competing responsive classes. The final measurement confirmed both sides of the breakpoint.

### Final local checks

- Identity Maven verify with Spotless passed 18 unit and 40 integration tests. Ecommerce Maven verify with Spotless passed 36 unit and 147 integration tests, including V9→V10, real issued tokens, PostgreSQL barriers and the corrected V1–V6 checksum assertion. Neither suite skipped tests.
- Backoffice passed lint, Inventory Prettier, production build and 280 tests across 53 files using two workers. Vite reported a large chunk. Two ShopEditorRecovery cases timed out on an intervening run with concurrent browser and backend checks. The final full run passed without timeout changes. The exact cause remains unconfirmed.
- Relative documentation links, locale key parity and git diff whitespace checks passed. No Sonar MCP findings were available. No commit, push or change to live data.
