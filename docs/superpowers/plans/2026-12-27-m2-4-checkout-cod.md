# M2.4 — Checkout and COD Order Placement Implementation Plan

**Goal:** Authenticated single-Shop COD checkout with atomic Order/reservation/cart consumption, safe replay and immediate private confirmation/access.

**Architecture:** Extend the existing Order feature; preserve Owner processing and Inventory/after-sales semantics. Add customer-owned source/binding and scoped read APIs, relay through the existing Storefront BFF, and compose checkout in the existing Next.js Storefront.

**Stack:** Existing Spring Boot/Security, PostgreSQL/Flyway/jOOQ/JPA, Redis-backed BFF and Next.js/React/Node tests. No dependency, framework, service or generic orchestration layer added.

**Spec:** [Checkout/COD design](../specs/2026-12-27-m2-4-checkout-cod-design.md).

**Status:** Implemented locally against `dfb1f05`. Deployment and owner acceptance remain open. Evidence below separates automated checks, local experiments and manual gaps. Commit steps remain deferred at the owner's request.

## Constraints and review focus

- Read the spec and affected app AGENTS/PRODUCT/DESIGN, [testing](../../06-development/testing.md), [persistence](../../06-development/persistence.md), [clean-code decisions](../../06-development/clean-code-decisions.md) and [workflow](../../06-development/workflow.md). TDD optional. Use Impeccable for Cart/checkout composition and current installed docs/Context7 for version-sensitive API work.
- Execute six tasks sequentially. Keep each scoped change buildable and verified; local commit steps apply only after implementation authorization/workspace consent. Do not push, merge or start M2.5.
- Enforce 1–50 distinct SKUs, quantities 1–999, exact VND including zero. Whole cart, one Shop, no extra charges. No guest checkout, reservation-before-submit, expiry, shipping provider, address book, payment integration or customer cancellation/return implementation.
- Five primary risks: wrong-account callbacks (Tasks 2/4/5); ambiguous placement/duplicate UUIDs (Tasks 2/5); cart/stock concurrency and commit rollback (Tasks 2/3); historical Owner Orders accidentally exposed as customer Orders (Tasks 1/3); stale prices/Unicode/PII storage or logging (Tasks 2/5/6).
- No receipt or customer Order read may call Owner APIs, require current Shop/public catalog eligibility or expose Owner command DTOs.

## Contract and reusable seams

Extend `contracts/openapi/storefront.yaml`; preserve all M2.2/3 contracts. Ecommerce `/api/customer` routes map to BFF `/api/storefront/customer` with identical suffixes. Cookie/CSRF security is documented separately from upstream bearer security.

| Method/path under `/api/customer` | Input/output and permission |
| --- | --- |
| `POST /shops/{shopId}/orders` | `CustomerPlacement {orderId, expectedCartVersion, recipientName, phone, address, note?, lines:[{skuId,quantity,expectedUnitPrice}]}` → `PlacementReceipt {orderId,shopId,placedAt,total,currency,status:PLACED,paymentStatus:UNCOLLECTED}`; `customer-order:create`; 201 first placement, 200 exact replay |
| `GET /shops/{shopId}/orders/{orderId}/placement` | Original own placement acknowledgement; `customer-order:read`; 404 means no visible receipt, not proof of rollback |
| `GET /shops/{shopId}/orders/{orderId}` | Dedicated own Order detail from immutable snapshots plus current status/payment; `customer-order:read` |
| `GET /orders?page=0` | Minimal own summary index, 24/page, `(createdAt DESC,shopId,orderId)` stable order and `hasNext`; same read permission; no phone/address/note |

Keep body customer/source/total/status fields forbidden. Existing `X-Storefront-Subject`, CSRF and Origin protections apply to placement; use subject on private reads to detect context changes. Errors: 400 structural/normalization validation; 401/403 authentication/capability; 404 scoped unknown resource; 409 cart stale/content mismatch, price/eligibility/stock conflict, reused command or `CHECKOUT_ALREADY_PLACED`. Retain existing error conventions; do not make every database error a client conflict. Unknown commit/timeout remains uncertain regardless of the HTTP wrapper status.

Add only real feature seams: existing `OrderService` gains a customer entry point with explicit source/ownership rules and shared line/reservation mechanics; no Strategy/BaseCheckout/command bus. `CartService` exposes a narrow transaction-mandatory checkout lock/verify/consume operation over the existing repository. Customer read projections remain in Order. Browser `checkout-model.ts` owns the small attempt state; the UI is not a generic recovery consumer.

---

### Task 1 — Customer Order binding, migration and grants

**Files:** Create `services/ecommerce/src/main/resources/db/migration/V15__customer_orders.sql`, `services/identity/src/main/resources/db/migration/V17__customer_order_permissions.sql`. Modify `services/ecommerce/src/main/java/com/ecommerce/api/order/repository/OrderRepository.java` for source-aware insertion/replay while retaining its existing public behavior. Tests: new `services/ecommerce/src/test/java/com/ecommerce/api/order/CustomerOrderMigrationIT.java`, affected Identity migration/token tests and existing Owner Order IT.

**Produces:** Immutable nullable customer/cart-version columns for historical rows, source checks, unique customer/Shop/cart-version key and customer-create/read grants for `storefront-api`.

- [x] Recheck migration slots and applied schema. Add columns/checks/index; leave existing Orders `BACKOFFICE_API` with null customer fields. Verify existing JSON-based immutability trigger also protects new columns; adapt only if necessary. No rewrite of applied migrations or fabricated customer ownership.
- [x] Seed `customer-order:create/read` and grant CUSTOMER only. Preserve existing role grants and Storefront-only audiences; no Owner permission codes or management access. Prepare existing source-aware repository calls so Owner placement compiles and behaves unchanged.
- [x] Test fresh/upgrade databases containing Orders, reservations and after-sales; reject inconsistent source/customer fields, rebinding and duplicate checkout cart versions while allowing historical rows. Test new claims after token renewal and unchanged existing entitlements.
- [x] Run `./tooling/scripts/codegen-identity.ps1`, then `./tooling/scripts/codegen-ecommerce.ps1`; verify affected migration/Owner tests and deterministic generated output.
- [ ] Commit after approval: `feat(order): add customer ownership and checkout bindings`.

### Task 2 — Atomic customer placement and shared Order rules

**Files:** Modify `services/ecommerce/src/main/java/com/ecommerce/api/order/service/OrderService.java`, `order/repository/OrderRepository.java`, `order/dto/OrderInput.java`, `order/exception/OrderError.java`, `cart/CartService.java`, `cart/CartRepository.java` and Shop repository only for a narrow non-Owner sale lock. Create `order/dto/CustomerPlacement.java` and `order/dto/CustomerPlacementReceipt.java`. Reuse `OrderInput` normalization/constraints without custom duplicate validation. Tests: `order/CustomerOrderPlacementIT.java`, `order/CustomerOrderConcurrencyIT.java` and affected Owner/Inventory tests.

**Interfaces:** `placeCustomer(shopId, CustomerPlacement, subject) -> PlacementResult(receipt,replayed)`; `CartService.lockForCheckout(subject,shopId) -> CheckoutSnapshot(version, List<CartInput.Line>)` and `consumeForCheckout(subject,shopId,expectedVersion)` both require the existing transaction (MANDATORY). Order compares that snapshot with the submitted complete SKU/quantity set; Cart never imports Order DTOs. Consumption clears its locked lines and advances its version once. Existing `place` remains the protected Owner entry point. No customer call impersonates an Owner.

- [x] Implement strict normalized request binding and source/customer-scoped replay before current cart/catalog/stock validation. Same UUID/different normalized payload conflicts. Reconstruct original normalized input including cart version from immutable Order data; do not create a parallel command journal unnecessarily.
- [x] Implement the spec's lock sequence: Shop share → sorted Products → customer Cart → Order claim → sorted Inventory. Validate exact complete cart/version under its root lock, one pricing instant and exact expected prices. Extract only shared snapshot/line/reservation logic needed by the two entry points; preserve Owner authorization/replay checks.
- [x] Create customer Order, PLACE receipt, reservation and cart clearing/version advancement atomically; never clear Cart in an after-commit browser call. Capture source/customer/version explicitly. Enforce stable lock/statement/transaction limits; observe commit exceptions outside transaction execution. On identified uniqueness races, recover only after rollback with fresh scoped reads.
- [x] Test exact replay after consumed cart, changed price, hidden Shop/Product and later fulfillment; foreign/Owner ID collisions; same UUID race; different UUID/same cart-version race; concurrent cart update/import; competing customer/Owner stock reservations and manual adjustment. Assert full rollback of Order/receipt/reservation/cart on shortage, late constraint or injected failure; never double-reserve or lose newly added cart items.
- [x] Test zero/large money, sale boundary, Vietnamese NFC/combining/supplementary recipient strings and exact limits. Existing line snapshot and total semantics remain unchanged. Run targeted placement/concurrency/Owner/Inventory IT.
- [ ] Commit: `feat(checkout): place customer COD orders atomically`.

### Task 3 — Customer confirmation, receipt and minimum recovery index

**Files:** Create `services/ecommerce/src/main/java/com/ecommerce/api/order/adapter/web/CustomerOrderController.java`, `order/dto/CustomerOrderView.java`; add narrowly scoped read methods to existing Order repository/service. Modify `config/CustomerSecurityConfiguration.java`, `contracts/openapi/storefront.yaml` and existing contract test. Tests: `order/CustomerOrderAccessIT.java`.

**Interfaces:** Produces the four contract routes. Read queries use subject + source + Shop/Order predicates directly; no application-side filtering of Owner DTOs. Index pagination is bounded to 24 with `hasNext`.

- [x] Implement dedicated acknowledgement, detail and minimal index projections. Detail uses placed snapshots and present Order status/payment; no current-catalog fetch, Owner actors/timeline/internal notes or after-sales case IDs. Index exists now so losing a browser recovery key does not strand the purchase.
- [x] Add exact permissions in the existing Storefront-audience chain and subject precondition before placement. Cover independent create/read and absence of cart-read; normal UI capabilities remain a separate presentation check. POST replay needs create, GET receipt/detail/index need read.
- [x] Test two customers/two Shops, swapped IDs, legacy Backoffice Orders and same-principal Owner/customer accounts; creation does not grant arbitrary customer reads or Owner processing. Test private reads after Shop deactivation/Product unpublication and full input-field/DTO disclosure boundaries. Missing/foreign IDs look alike.
- [x] Run affected contract/access tests. EXPLAIN representative customer index, detail and receipt queries with realistic data; justify indexes from those predicates and sort, not speculation.
- [ ] Commit: `feat(order): expose private customer confirmation and recovery reads`.

### Task 4 — BFF relay, capabilities and safe navigation

**Files:** Create `services/storefront-bff/src/main/java/com/ecommerce/storefront/order/CustomerOrderRelayController.java`; reuse the existing bounded customer-token relay behavior rather than copy an entire transport. Modify BFF security/session controllers and safe return-path resolver as needed; modify `web/storefront/bff.ts`, existing API proxy and `contracts/openapi/storefront.yaml`. Extend `CustomerSessionIT`, BFF relay tests and `web/storefront/page.test.mjs`.

**Interfaces:** Produces exact Storefront equivalents of Task 3 routes and authoritative session capabilities. Existing Cart/discovery/OAuth/logout contracts remain compatible.

- [x] Allowlist only explicit customer Order methods/paths and the `page` parameter. Keep fixed upstream origin, no management relay/browser bearer, 32 KiB body limit, 4 MiB JSON response limit, four-second upstream deadline and no automatic write retry. Preserve structured client conflicts and classify timeout/refresh ambiguity as uncertain for placement.
- [x] Check the captured subject against both selected BFF principal/token and verified Ecommerce JWT subject. Test shared-cookie A→B change before POST and stale responses after a context switch. Expose only the required capabilities via session discovery, no token/complete privileged claim dump.
- [x] Extend both Next and BFF safe login return allowlists to strict locale checkout/own-order/index routes. Preserve no-store/noindex/CSRF/Origin, known redirect destinations and logout callbacks; do not replace the existing safe return-path gate with arbitrary URLs.
- [x] Run BFF `mvnw.cmd verify` and Storefront build/HTTP fixture tests. Cover 401/403/409, bad Origin/CSRF, hostile path/return URL, lost upstream response and unaffected Cart/login/logout flows.
- [ ] Commit: `feat(storefront): relay customer checkout and order access`.

### Task 5 — Checkout, confirmation and explicit recovery UX

**Files:** Create `web/storefront/checkout-model.ts`, `checkout.test.ts`, `checkout.tsx`; extend `cart-api.ts` only for genuinely reusable transport/session access. Modify `cart.tsx`, `app/[lang]/[[...path]]/page.tsx`, `store.css`, `package.json`, `page.test.mjs`, `PRODUCT.md`, `DESIGN.md`. Keep existing routing style; no form/state/testing library added.

**Interfaces:** `Checkout`, `CustomerOrder` and `CustomerOrders` compositions; checkout-specific typed state `EDITING | PENDING | UNCERTAIN | REJECTED | CONFIRMED`. A frozen attempt contains UUID, subject, Shop, original version and normalized request; transport consumes it unchanged.

- [x] Add strict routes/metadata and a functional cart-to-checkout action. Resolve pending Cart import/unknown writes first, fetch current complete cart and require normal checkout capabilities. Add labelled recipient inputs and exact reviewed COD summary with no extra charges, no delivery promises and no claim that cart stock is held.
- [x] Implement validation/normalization parity and current-price review; a later backend price/cart/stock conflict requires explicit correction/review. Do not silently remove unavailable lines, trim quantities, rebase a command or alter a pending body.
- [x] Persist one bounded unresolved attempt to sessionStorage before POST, exactly as the spec's explicit privacy exception; no recipient data in localStorage/query strings/logs. On denied storage show reduced-recovery warning. Validate stored schema/subject and bind restore to the authenticated account. Clear sensitive attempts on confirmed success, logout/account switch and observed expiry; no automatic resubmit after reload/sign-in.
- [x] Implement receipt-first checking and explicit exact retry after ambiguity, including 401/403/5xx/timeouts. Differentiate historical placement success from current Order state. Confirmation opens private own detail and minimal order index; response loss after commit does not create another Order or clear a newer cart. Returning from a completed flow must not repost.
- [x] Add Node tests for frozen payload/state transitions, no new UUID/reprice on uncertainty, context fences, Unicode normalization and exact money, storage corruption/denial and receipt recovery. Extend production-build HTTP checks for routes/locales/noindex/unknown IDs; browser interaction proof is Task 6. Run `pnpm build`, `pnpm test`, `pnpm format:check` with new tests discovered.
- [x] Apply the linked Impeccable brief, existing light theme/VI-EN and responsive layout. Focus first invalid field, announce pending/error/success without duplicate submission, retain corrections after rejection and distinguish auth loss from confirmed failure.
- [ ] Commit: `feat(storefront): add COD checkout and order confirmation`.

### Task 6 — Integrated verification and rollout handoff

**Files:** Update `docs/03-architecture/{ecommerce-order.md,ecommerce-cart.md}`, affected service/Storefront READMEs, `docs/06-development/{bootstrap.md,environment-variables.md}` only if setup changes, relevant CI path filters and this plan's evidence. Link existing canonical rules rather than copy them. No extra QA framework or disposable review report.

- [x] Run Identity/Ecommerce migration/codegen verification, affected full service checks, BFF verification and Storefront build/test/format. Include preserved Owner fulfillment/after-sales and Cart regressions. Record actual commands, failures/corrections and skipped checks; do not disable tests to pass.
- [x] Using real Identity registration/code/refresh tokens and BFF/Redis/Ecommerce, place an Order and process it in Backoffice through existing supported COD fulfillment. Verify one reservation, correct release/consume behavior and immutable snapshots. Prove actual customer/customer/Shop/management isolation and independent capabilities, not only mocked claims.
- [ ] Manually cover guest sign-in/import → checkout, two tabs/devices, stale cart/price, zero price, insufficient/unverified stock, commit followed by dropped response/reload/exact recovery, read after catalog hiding, session expiry/account switch and logout privacy. Verify cart consumption is atomic and another Shop/newer cart survives. Minimal own-order index must recover a placed Order without its local key.
- [ ] Check VI/EN, 360/768/1280px, keyboard, screen-reader feedback and 200% zoom; inspect private cache headers and PII/credential logging/storage. Distinguish unit/HTTP-fixture/DB/real-token/browser/hosted-CI evidence. Unperformed checks remain open.
- [ ] Document Identity grants/token renewal → Ecommerce V15/API → BFF/UI enablement; verify counted opening stock and reservation-aware writers. After customer Orders exist, do not roll back to code that cannot preserve their source/ownership; pause writes and fix forward. Keep no-extra-charge policy explicit. Owner review covers sessionStorage privacy and actual deployment acceptance; M1/P7/M2.6 remain separate.
- [ ] Commit after approval: `docs(checkout): record verification and rollout requirements`. Stop for owner acceptance; no M2.5 implementation, push, PR or merge.

## Evidence at planning time

Read-only repository inspection only; no build, tests, migrations, browser, actual-token or CI verification performed. Documentation records intended behavior, not completion. No unresolved amount policy: owner chose no additional charges. Implementation must preserve the specified local transaction and privacy limits; any requested shipping charge or persistent server-side checkout-draft feature requires a revised decision.

## Local implementation evidence — 2026-12-28

The independent Identity, Ecommerce and test work overlapped. The integrated checks used a disposable PostgreSQL and Redis, registered local clients and synthetic recipients. No hosted deployment, commit or M2.5 changes.

- Identity V17 and Ecommerce V15 migration checks passed. Two jOOQ generations per service produced identical hashes across 29 Identity and 55 Ecommerce sources. Identity verification via `codegen-identity.ps1` passed 21 unit and 44 integration tests.
- Ecommerce `mvnw.cmd -o spotless:apply verify` passed 37 unit tests including 8 contracts and 221 integration tests including 17 customer Order tests. Corrected an Owner query that selected V15 columns during pre-upgrade fixture creation, a cart-ordering assumption and formatting. PostgreSQL tests cover shortage, missing opening stock, rollback, cart edit/import races and competing reservations. Local EXPLAIN ANALYZE with 50,000 synthetic Orders used orders_customer_recent for paging, orders_pk for the scoped lookup and orders_checkout_unique for replay.
- Storefront BFF `mvnw.cmd -o spotless:apply verify` passed 3 unit and 6 integration tests with Redis. Identity rotates its ID token on refresh. Using the login token caused HTTP 400 on logout. The BFF now consumes the latest hint, verified with a signed fixture and a successful real refresh followed by logout. A second tab now hides private details immediately instead of racing cookie invalidation.
- Next.js `pnpm build`, `pnpm test` (15 tests including production HTTP fixtures), `pnpm format:check` and TypeScript passed after formatting. The customer index returned private, no-store. Tab storage cleared on confirmation, cross-tab logout and observed session expiry.
- Local Chrome exercised guest add, registration, import, a stale price changing to zero, explicit review, positive and zero COD, a dropped 201 with receipt recovery after reload, an offline POST with byte-identical explicit retry and a second tab linking to the original Order. Repeated dropped-response recovery on the final service jars. Verified the index and immutable details after hiding the Product. Checked VI/EN checkout widths at 360, 768 and 1280, first invalid focus and Tab navigation.
- Real issued tokens gave a second customer an empty index, 404 on another customer's Order and 401 on management. Wrong Shop gave 404. Removing create in the disposable fixture allowed reads but denied POST. Removing Order read and cart read denied those GETs but allowed exact replay. The existing Owner API confirmed, shipped and delivered an Order, moving on-hand stock from 4 to 3 and reserved from 1 to 0. Cancelling another released exactly one reservation with on-hand unchanged.

### Remaining acceptance

Follow the [rollout sequence](../../../services/ecommerce/README.md#customer-cod-rollout) and review the [tab privacy limit](../../../web/storefront/README.md#cod-checkout-and-recovery) before enabling writes. Confirm production opening counts and writers. Screen-reader output, native 200% zoom, separate devices, hosted CI and deployment are unverified. Insufficient/unverified stock and competing cart writes used PostgreSQL integration tests. Fulfillment used the Backoffice API, without a Backoffice UI walkthrough.
