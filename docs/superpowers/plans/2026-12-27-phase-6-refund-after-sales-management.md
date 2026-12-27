# P6 — Refund & After-Sales Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** Implementation requested by the owner after design review. Implemented locally on the existing develop workspace from 9e8f310. Integrated acceptance and deployment remain separate. No commit or push.

## Implementation evidence

- Task 1. Identity V15 and independent workspace hints. Full Identity verify passed 18 unit and 40 integration tests. New issued-token coverage lives in ProductMediaTokenFlowIT.
- Tasks 2–4. Ecommerce V13, immutable cases and receipts, guarded P5 delivery, inspections, return effects and COD recording. Populated V12 upgrade and fresh PostgreSQL 18.6 rehearsed. Unknown acknowledgement simulated by throwing after commit, independently of proxy response loss.
- Task 5. See [query evidence](../../09-quality/phase-6-query-evidence.md). Scoped verify passed seven contract tests and 82 integration tests. Full Ecommerce verify subsequently passed 36 unit and 188 integration tests. A further reverse-order two-SKU concurrency scenario was added and the affected concurrency suites rerun. Final nullable response schemas were regenerated and seven contracts rechecked.
- Task 6. See [after-sales operations and rollout](../../03-architecture/ecommerce-after-sales.md). Local headless Chrome with real BFF, Identity, Ecommerce, PostgreSQL and Redis exercised a customer return with one sellable unit out of two and exact receipt recovery after an injected 504 following a committed 246 VND manual record. EN/VI, both themes, 360/640/760/1280 and keyboard return from the refund sheet were checked. Repeated with a Chrome profile at 200% default zoom, including a 100-character reference.
- Final local checks. The two concurrency classes passed 14 tests including reverse SKU input. Backoffice passed 307 tests across 55 files, lint, format and build. Vite reported the existing chunk-size warning. A final Chrome run also exercised no-collection failed delivery through closure and an all-damaged customer receipt leaving the full refund due. Implementation review corrected target-bound confirmation reset, order-only refund labels and read-only receipt recovery after removal of write permission.
- Open gates. Current ownership is a single immutable Shop owner. A second simultaneous authorized subject cannot be provisioned without changing that model. Replay excludes actor from equality and checks current ownership. No membership or ownership-transfer bypass was introduced. Owner walkthrough, independent physical and payment verification, screen reader evaluation, hosted CI and operational drain are outstanding. No real transfer took place.

The approval notes below describe planning history. Unchecked composite steps retain outstanding evidence or operational review.

**Goal:** Complete scoped whole-order failed-delivery returns and customer returns with audited sellable restocking and full manual COD refund recording.

**Architecture:** Extend Ecommerce's existing Order feature with independently versioned after-sales cases. Use the same local transaction for case commands and Inventory return effects; preserve all P5 fulfillment/payment snapshots and receipts. Existing BFF relays protected APIs; Identity supplies independent entitlements; Backoffice uses current atoms and feature-specific recovery.

**Tech Stack:** Existing Spring Boot/Java, PostgreSQL/Flyway, jOOQ/JPA by responsibility, Identity/OIDC/BFF, OpenAPI/Orval, React/TypeScript/TanStack, Vitest/MSW and PostgreSQL Testcontainers. No new dependency or framework.

**Spec:** [P6 design](../specs/2026-12-27-phase-6-refund-after-sales-design.md). Business rules, exact transition table, permission matrix, lock/replay protocol and UI brief are canonical there; read it before any task.

## Global constraints

- Baseline inspected: `develop` at `9e8f310`; P5 committed, `.serena/project.yml` unrelated and preserved. Recheck the actual base, migrations, permissions and generated consumers at execution.
- Owner selected whole-order failed-delivery/customer returns, manual COD refunds and physical receipt before sellable restocking. Remaining detailed design proposals require final approval.
- Owner subsequently confirmed F01/F03: full refund despite partial/all damage; no return window in P6; Shop decides acceptance with free-text reasons. Wrong/missing/lost goods and real money collected without P5 evidence require separate reconciliation, never a fabricated no-refund closure. These confirmations do not authorize implementation.
- Preserve immutable SKU/Shop identity, original Order/COD facts, independent versions, existing permission separation and historical receipts; no cascade deletion or catalog-driven denial of returns.
- No partial return/refund, external money movement, refund without receipt, carrier/Notification/Media integration, new infrastructure, dependency or generic workflow/recovery abstraction.
- Structural validation/normalization once at ingress; service enforces business/concurrency rules. Follow [clean-code decisions](../../06-development/clean-code-decisions.md), [persistence](../../06-development/persistence.md), [testing](../../06-development/testing.md) and [workflow](../../06-development/workflow.md). TDD optional; tests target actual risks, not library behavior.
- No branch/worktree/commit/push/PR/merge is authorized by preparing this plan. During later approved implementation follow repository execution/consent rules; each task can form a scoped local commit after verification.
- Execute Tasks **1 → 2 → 3 → 4 → 5 → 6 sequentially**. Do not parallelize backend work sharing schema, AfterSalesService or contracts. Each task stays buildable/testable and leaves later mutation endpoints disabled until their implementation is complete.

## Review focus

1. A delayed DELIVER races opening a failed-delivery return: exactly one wins under the Order lock; historical DELIVER replay still works (Tasks 2/4).
2. Damaged units or all-zero sellable quantities must not create fake stock effects or prevent full-refund obligations (Tasks 3/4/6).
3. Refund-record timeout must never prompt a second external payment; exact replay records once and remains separate from current projections (Tasks 4/6).
4. Later catalog/Shop lifecycle changes and mixed manual/reservation/return activity must not lose physical stock or corrupt version chains (Tasks 3/5).
5. Same Owner switches Shops/session while a command completes: no foreign receipt, stale invalidation or hidden protected read (Tasks 5/6).

## File and responsibility map

Paths are relative to the repository; backend `order`/`inventory` paths below use `services/ecommerce/src/main/java/com/ecommerce/api/`. Keep small records nested when private; no one-class-per-field scaffolding.

| Area | Create / modify |
| --- | --- |
| Identity | Create `services/identity/src/main/resources/db/migration/V15__ecommerce_after_sales_permissions.sql`; update `IdentityMigrationIT.java` |
| Workspace/security | Modify `workspace/WorkspaceCapabilities.java`, `workspace/adapter/web/WorkspaceController.java`, `config/ResourceServerSecurityConfiguration.java`, `shared/error/GlobalExceptionHandler.java` where new paths require classification |
| Database | Create `services/ecommerce/src/main/resources/db/migration/V13__order_after_sales.sql`; regenerate ignored jOOQ build output via existing harness |
| Order after-sales | Create `order/adapter/web/AfterSalesController.java`, `order/service/AfterSalesService.java`, `order/repository/AfterSalesRepository.java`, `order/dto/AfterSalesInput.java`, `AfterSalesView.java`, `AfterSalesListQuery.java`, `order/exception/AfterSalesError.java` |
| Existing Orders | Modify `order/service/OrderService.java`, `order/repository/OrderRepository.java`, `order/dto/OrderView.java` only for new-delivery gate and minimal disposition projections |
| Inventory | Create `inventory/service/InventoryReturns.java`, `inventory/repository/ReturnRepository.java`; modify `InventoryQueryRepository.java`, `dto/InventoryActivity.java` and existing Inventory DTO consumers as required |
| Contracts | Modify `contracts/openapi/ecommerce.yaml`, `contracts/openapi/backoffice-bff.yaml`; regenerate `web/backoffice/src/shared/api/generated/` with installed Orval |
| Backoffice | Create `web/backoffice/src/features/after-sales/{api/after-sales.ts,model/command.ts,model/search.ts,components/AfterSalesActionDialog.tsx,pages/AfterSalesListPage.tsx,pages/AfterSalesDetailPage.tsx,locales/en.json,locales/vi.json}`; create `src/app/router/AfterSalesRoutes.tsx` |
| Existing UI integration | Modify `src/app/router/{router.tsx,OrderRoutes.tsx}`, `src/app/i18n.ts`, `src/app/layout/components/{PrimaryNavigation.tsx,AppSidebar.tsx}`, `features/orders/{model/command.ts,pages/OrderDetailPage.tsx,pages/OrderListPage.tsx,locales/*}`, Inventory activity consumers/locales, workspace fixtures and generated models |
| Focused tests | Create `services/ecommerce/src/test/java/com/ecommerce/api/inventory/AfterSalesManagementIT.java`, `AfterSalesConcurrencyIT.java`, `AfterSalesMigrationIT.java` beside the existing package-private OrderFixture to reuse that harness without widening/moving it; extend current Order/Inventory/security/contract tests and `product/adapter/web/ProductMediaTokenFlowIT.java`; create `features/after-sales/AfterSalesFlow.test.tsx`, extend Order/Inventory feature tests |
| Handoff | Create `docs/03-architecture/ecommerce-after-sales.md`, `docs/09-quality/phase-6-query-evidence.md`; update architecture index, Order/Inventory docs, milestone P6, affected READMEs and Backoffice PRODUCT as implementation evidence warrants |

Verify existing exact file owners with `rg --files`; do not create parallel replacements because a directory varies. Migration numbers above are next at baseline, not permission to overwrite a newly added migration.

## Task 1 — Scoped entitlements and capability contracts

**Interfaces:** Produce `afterSalesRead` / `afterSalesWrite` Workspace hints from independent `after-sales:read` / `after-sales:write` Ecommerce claims. No existing permission implies either.

- [x] Add next Identity migration assigning both to SHOP_OWNER without changing unrelated roles/grants. Update workspace projections, OpenAPI capability schemas, generated types and existing fixtures together. Do not expose unfinished mutation routes.
- [ ] Extend actual entitlement/migration and workspace/security tests: read-only, write-only, both, neither, wrong scope/audience and Platform-only; independent rights never silently grant Order/Inventory read. Verify new entitlement survives existing DB upgrade and token renewal.
- [x] Run affected Identity tests, Ecommerce capability/security/contract tests and Backoffice typecheck. Each changed constructor/fixture/export must compile. Suggested commit: `feat(identity): add scoped after-sales entitlements`.

## Task 2 — Case persistence, scoped opening/cancellation and P5 delivery gate

**Files:** V13 migration; AfterSales input/view/query/repository/service/controller/error; existing Order service/repository/view; ResourceServerSecurityConfiguration/error classification; both contracts/generated consumers; management/migration tests.

**Interfaces:** Public service operations `open(UUID shopId, AfterSalesInput.Open input, UUID actor)` and `cancel(UUID shopId, UUID caseId, AfterSalesInput.Cancel input, UUID actor)` return `AfterSalesView.Receipt`. Repository `blocksDelivery(UUID shopId, UUID orderId)` is called only while that Order lock is held. Case version starts 0; opening caseId is its commandId. Public orchestration is outside an ambient transaction and catches errors outside `TransactionTemplate.execute`; the callback owns all writes, and execute must finish commit before success returns. Use this exact boundary for later RECEIVE/RECORD_REFUND too, with Inventory MANDATORY; never rely on an inner `@Transactional` catch to observe commit failures.

- [x] Add case/inspection/append-only command and Inventory-return-event schema together so all scoped FKs exist before codegen. Pin case identity `(shop_id,case_id)`, command identity `(shop_id,command_id)`, unique `(shop_id,case_id,resulting_version)` and the unique non-cancelled `(shop_id,order_id)` index. Name relevant constraints for exact collision mapping. Use scoped FKs, CHECKs and UNIQUE for expressible invariants; short local immutability/transition guards only where necessary. Cross-row rules use the locked transaction, not a trigger framework. Preserve P5 constraints/triggers.
- [x] Implement OPEN/CANCEL only at this task; no RECEIVE/REFUND endpoint enabled yet. Persist normalized canonical requests and original receipts; derive kind from locked P5 state, check expectedOrderVersion, retain cancelled attempts and allow a new UUID afterward. Handle same-ID/different-Order unique collisions after rollback without exposing foreign data.
- [x] Apply the spec's two eligibility rows independently: failed delivery requires SHIPPED/UNCOLLECTED plus original shipment/consumption evidence and explicit no-COD-collected confirmation; customer return requires DELIVERED/COLLECTED plus original full-collection DELIVER receipt. Persist financial provenance and confirmations; inconsistent evidence blocks eligibility. No return-age restriction or cause taxonomy; Owner accepts the whole-order case with free-text reason. Wrong/missing/lost goods or external collection discrepancies cannot enter a fabricated supported path.
- [x] Apply the shared command protocol from the start: permission/current ownership/scoped resource → Order then existing case lock → scoped receipt/binding comparison → exact replay or payload conflict → only then new-command version/eligibility checks. Same UUID in another Shop is independent; another case in the same Shop conflicts. Catch only recognized named collisions outside execute after confirmed rollback, then perform a fresh authorized read. Unknown commit/rollback acknowledgement cannot establish rejection or justify a new UUID.
- [x] Add new P5 DELIVER case gate **after** exact P5 receipt replay and under its existing Order lock. Expose minimal disposition to Order readers without private reason/reference. Preserve P5 snapshots, Order version/audit and receipt contract. Update UI known status-copy/actions enough to avoid claiming returned orders await ordinary delivery; full after-sales composition follows Task 6.
- [ ] Pin tests: `openingIsScopedVersionedAndReplayableAfterCancellation`, `differentPayloadOrOrderCannotReuseCaseId`, `cancelledAttemptAllowsNewCaseButAcceptedCaseIsUnique`, `deliveryAndReturnOpeningHaveOneSerialWinner`, `historicalP5ReplaySurvivesCaseOpening`. Include concurrent CANCEL-vs-RECEIVE and CANCEL-vs-DELIVER under the same Order-first protocol as those commands become available; rejected transactions leave no effects. Assert original P5 fields/version/receipts unchanged; direct SQL cannot hard-delete/rebind cases, mutate receipts or evade the unique active-case constraint. Include same-owner two-Shop and foreign-owner cases.
- [x] Rehearse fresh DB and populated V12→V13 with PLACED/CONFIRMED reservations, SHIPPED/DELIVERED/CANCELLED orders, counted zeros and mixed manual/P5 events. Compare IDs, balances, reserved, allocations, all original receipts and chains; no synthetic case/backfill.
- [x] Regenerate jOOQ with the existing disposable-PostgreSQL harness before compilation, regenerate Orval, run affected migration/management/P5 regression/contract tests. Suggested commit: `feat(order): add scoped after-sales cases and delivery protection`.

## Task 3 — Atomic whole receipt and sellable Inventory returns

**Files:** InventoryReturns/ReturnRepository, AfterSales receive input/service/repository/controller, Inventory activity query/DTO/UI labels, contracts/generated consumers; management/concurrency/Inventory tests.

**Interfaces:** `InventoryReturns.restock(UUID shopId, UUID orderId, UUID caseId, UUID commandId, Map<UUID,Integer> quantities, UUID actor, Instant at)` joins the caller transaction (MANDATORY), locks positive-quantity balances in UUID order and records additions once. Input map has already been checked against original Order lines; Inventory still owns arithmetic bounds and balance/effect consistency. `AfterSalesService.receive(UUID shopId, UUID caseId, AfterSalesInput.Receive input, UUID actor)` returns an immutable receipt with case outcome and per-line inspection/restock facts.

- [x] Implement whole physical receipt attestation, exact complete unique SKU set, required inspection note and 0..ordered sellable quantities. Persist separate immutable inspection lines with receivedQuantity equal to original orderedQuantity and independent restockQuantity; never infer physical receipt from stock effects. Read immutable Order lines in one bounded query; use existing consumed allocations as evidence, never re-resolve them. No current catalog eligibility checks or independent Inventory permission on this use case.
- [x] Under Order → case → sorted balances, persist inspection, RECEIVE receipt, positive stock effects and case outcome in one transaction. Failed/zero-total return closes with explicit no-refund reason; positive-total customer return enters RECEIVED. All-damaged goods produce no balance/version effects. Preserve reserved and enforce overflow before committing any line.
- [x] Reconfirm no COD actually collected before failed-delivery closure, in addition to persisted UNCOLLECTED status; false/missing confirmation blocks the command. Do not infer external cash from status or close unresolved discrepancies. CUSTOMER_RETURN remains full original refund regardless of sellable fraction/cause, including zero sellable units. Persist required full-receipt and kind-specific confirmations independently of stock effects.
- [x] Extend combined backend Inventory activity and generated/UI consumers for return source and optional case ID. Keep manual-only history and replay untouched. Links require after-sales read; activity exposes no recipient/refund reference. Do not reuse manual RESTOCK commands for this operation or tie return events to immutable P5 commands incorrectly.
- [ ] Tests: `wholeReceiptDistinguishesDamagedFromSellableUnits`, `allDamagedReceiptChangesNoInventoryVersion`, `foreignDuplicateMissingOrExcessLinesRejectAtomically`, `overflowOnOneLineRollsBackAllStockAndCaseEffects`, `returnReplayDoesNotRestockTwice`, `restockPreservesOtherReservationsAndCatalogHistory`. For all-damaged, assert receivedQuantity still equals every original quantity, inspection persists, no Inventory event/version/reserved change occurs and positive-total refund remains due. Assert exactly one positive event/version per changed SKU, allocations stay CONSUMED and mixed streams remain contiguous/match balances.
- [x] Verify actual V8/V10–V12 retained identity/FK/delete guards with direct SQL plus real lifecycle changes: attempted historical SKU/Product/Shop/balance deletion cannot discard order-linked history; Product unpublish/SKU inactivity/Shop inactive-private must still permit receipt against the original retained balance and snapshots. Missing historical balance is an integrity failure, never silently initialized/reset.
- [x] Add deterministic concurrent manual-vs-return and sale-reserve-vs-return tests with explicit barriers, including reverse submitted SKU order. Verify either serial outcome, existing stale adjustment/available-stock rules and rollback after injected audit/commit failure. Run new tests plus existing InventoryManagementIT/OrderManagementIT/OrderConcurrencyIT and FE InventoryFlow tests. Suggested commit: `feat(inventory): record atomic sellable order returns`.

## Task 4 — Full manual refund recording and exact recovery

**Files:** AfterSales refund input/service/repository/controller/view/errors, exact receipt endpoint, contracts/generated consumers; management/concurrency tests.

**Interfaces:** `recordRefund(UUID shopId, UUID caseId, AfterSalesInput.Refund input, UUID actor)` returns Receipt; `receipt(UUID shopId, UUID caseId, UUID commandId, UUID actor)` reads an exact historical result with after-sales read. Required refundCompleted=true/externalReference; server computes total/currency. Canonical receipt contains original actor/time, resulting case version/state, actual stock/refund facts and resource binding.

- [x] Implement only RECEIVED positive-total customer return → CLOSED with full original immutable Order total/currency. Validate persisted collection status plus the original scoped DELIVER/COLLECTED receipt, actor/time/version provenance; status DELIVERED alone is insufficient. Capture its reference/amount source when opening and verify consistency before recording. Preserve original COD/Order fields and Inventory. Reject missing/inconsistent collection evidence, amount/currency overrides, false attestation, zero/failed-case refunds, refund before receipt, second new refund and cancelled/closed transitions. Refund reference is bounded metadata, not provider verification or a new global uniqueness guarantee.
- [x] Pin the owner-confirmed policy in meaningful receipt/refund scenarios: full-sellable, partly damaged and all-damaged customer returns owe exactly the same original full total. Inspection affects only Inventory addition. No cause-of-damage deduction or age-based refund denial.
- [x] Complete exact canonical replay for all four actions, before stale/transition checks, including OPEN after closure/cancellation. Current permission/ownership applies even to replay; another authorized Shop principal receives the original actor's receipt. Reuse of an action UUID with changed normalized reference/note/lines/version/resource conflicts. No automatic retry and no external money call.
- [ ] Tests: `manualRefundUsesSnapshotTotalAndRecordsOnce`, `zeroAndUncollectedCasesNeverCreateRefund`, `missingOrInconsistentCollectionReceiptBlocksEligibility`, `timeoutRecoveryReturnsOriginalReceiptAfterLaterState`, `sameCommandByAnotherAuthorizedPrincipalKeepsOriginalActor`, `refundAndCancelRacesCannotEscapeStateMachine`. Same command UUID in two Shops succeeds independently; a different case/action in the same Shop conflicts without disclosure. Cover full-size exact VND totals/zero, NFC Vietnamese/combining/supplementary length boundaries and unknown/ordinal/fractional/overflow input rejection at HTTP ingress.
- [x] Fault-inject (a) known abort including deferred failure at execute's commit boundary, (b) successful commit with HTTP response loss, and (c) unknown commit acknowledgement. Assert (a) no partial case/refund/effects, (b) exact replay returns persisted result, and (c) no fabricated definitive rejection or new command ID; recovery accepts only durable evidence. Reuse current response-loss/transaction fault techniques, not a new failure-injection framework. Refund changes no Inventory. Run targeted IT and contracts. Suggested commit: `feat(order): record full manual COD refunds with replay protection`.

## Task 5 — Bounded inbox/context reads, isolation and query evidence

**Files:** AfterSales list/context/detail reads and projections, Order summary integration, security/capabilities/contracts, real-issued-token integration tests; query evidence document.

**Interfaces:** `list(UUID shopId, AfterSalesListQuery query, UUID actor)` → `Page<AfterSalesView.Summary>`; `context(UUID shopId, UUID orderId, UUID actor)` → `AfterSalesView.Context`; `detail(UUID shopId, UUID caseId, UUID actor)` → `AfterSalesView.Detail`. Multi-query reads use read-only REPEATABLE_READ. Defaults/bounds/sort/filter fields are pinned in the design.

- [x] Implement bounded joined/batched projections, stable UUID tie-break pagination, count consistency and minimal context without PII phone/address/note. Expose cancelled attempts via paginated inbox filters; do not append unlimited attempts to Order detail or leak refund metadata through order:read. No remote calls or per-line fetching.
- [ ] Security tests exercise **real-issued** read-only, write-only, both and neither claims, wrong audience/scope, Platform-only, another Owner and two Shops of one Owner; do not substitute mocked JWTs for this gate. Prove after-sales operations work without Order/Inventory/Product/Media rights and write-only performs known-ID commands with no GET authorization. Existing order/inventory roles alone must not access new APIs.
- [ ] Use the current real-token harness (ProductMediaTokenFlowIT) rather than duplicating OIDC infrastructure. Renew claims after grants change; restore fixtures. Test exact replay after write permission removal, wrong-Shop resource substitution, and authorized actor change retaining original actor: authorization/ownership always precedes receipt. Include scoped non-disclosure and existing CSRF/session relay boundaries. Distinguish mocked JWT HTTP tests, real-token service tests and real browser evidence.
- [x] Verify execution plans using representative multi-Shop orders/cases (including cancelled attempts and pending refunds) for primary state/kind/date/exact-ID, both sorts, count and pagination queries plus mixed Inventory activity. Record actual cardinalities/SQL/plans in `phase-6-query-evidence.md`; add indexes only with predicate/order evidence, not arbitrary load thresholds. Validate count/content consistency with interleaved writes under RR.
- [x] Run scoped read/security/real-token/contract/P5 regressions. Suggested commit: `feat(order): expose isolated after-sales reads and query evidence`.

## Task 6 — Backoffice after-sales flow and rollout handoff

**Files:** New feature/routes/navigation/i18n; existing Order/Inventory views and capability/session fixtures; generated client; AfterSalesFlow/OrderFlow/InventoryFlow tests; canonical architecture/product/operational docs.

**Interfaces:** Feature API wraps generated operations; public authorized invalidation entry points refresh current after-sales/Order/Inventory without private cross-feature key imports. Local command model freezes UUID, action, original version and canonical payload with `editing | pending | uncertain | rejected | resolved`; no shared command framework. AfterSales routes follow existing Workspace/session fences.

- [x] Implement approved Operate brief: inbox/filter/sort/pagination, minimal context-based opening, detail/timeline, separate whole-receipt/sellable-quantity input and record-manual-refund confirmation. Exact case/order UUID is copyable. Default sellable counts blank, no assumed refund or received goods. Required indicators/help/counters and existing field/dialog behavior follow DESIGN.
- [x] Show recorded COD evidence separately from the actor's actual no-collection attestation for failed deliveries; no prechecked confirmations. Explain that all-damaged customer returns still owe the full amount and there is no P6 return-window enforcement. Write-only actors explicitly identify the known case kind to supply its conditional confirmation; backend derives/verifies the true kind. Their refund form must not guess/fetch an unavailable amount: it records the independently verified full original total and the successful receipt shows the server-authoritative amount.
- [x] Integrate Order disposition and gated DELIVER/action entry; render historical collection and current return/refund clearly. Permission-specific links and query invalidation never fetch protected data without the relevant right. Write-only known-ID/version paths support all actions without automatic context/detail GET; readers can check exact receipts. Preserve no-right/read-only/loading/empty/error states.
- [x] Keep uncertain outcome in memory with the frozen command; in-flight receipt 404 or later 401/403 never proves failure. Explicit identical retry/check only; compare readable current state after definitive stale rejection before issuing a new UUID. Late replies after Shop/session/editor switches cannot update another context, toast or invalidate foreign data. Historical receipts never replace current cache.
- [ ] Tests `failedReturnClosesAfterPhysicalReceipt`, `deliveredReturnWaitsForRecordedFullRefund`, `allDamagedAndZeroTotalRemainHonest`, `uncertainRefundRecoveryNeverInitiatesPayment`, `writeOnlyDoesNotReadProtectedContext`, `staleDraftRequiresReviewAndNewCommand`, `shopAndSessionSwitchFenceLateResults`; assert no duplicate submissions and actual Order/Inventory refresh authorization. Exercise write-only OPEN/CANCEL/RECEIVE/REFUND, immutable RECEIVE line payload from explicitly known SKU quantities, same-POST recovery without GET, permission removal during an uncertain write, and late reads/mutations/receipts after both Shop and session changes. Extend current feature tests rather than snapshotting helpers.
- [ ] Verify EN/VI, Light/Dark, 360/760/1280px, 200% native zoom, keyboard/focus, announcements and long UUID/reference overflow. Test through real browser→BFF→Ecommerce with real Identity claims; record this separately from Vitest/MSW and backend IT. Manual external transfer/physical receipt attestations require owner review, not fabricated test claims.
- [x] Document implemented rules, exact rollout/drain order, token renewal, migration rehearsal evidence, remaining acceptance and unsupported partial/lost cases. No rollback to P5 writers after cases are enabled; pause writes and fix forward/approved consistent restore. Keep architecture rules canonical; link from milestone/PRODUCT/READMEs instead of duplicating this plan.
- [ ] Run final checks below; capture actual passes, skipped checks and blockers. Suggested commit: `feat(backoffice): add after-sales operations and rollout guidance`.

## Verification commands and exit gates

Use repository-root PowerShell unless stated; require Docker for disposable PostgreSQL. Recheck current Maven/CI discovery before executing. Do not count package with skipTests as verification.

```powershell
# Schema → ignored generated sources, existing same-container Flyway/codegen harness
./services/ecommerce/mvnw.cmd -B --no-transfer-progress -f tooling/jooq-codegen/pom.xml verify '-Dit.test=EcommerceJooqCodegenIT' "-Djooq.codegen.repoRoot=$PWD" "-Djooq.codegen.outputDir=$PWD/services/ecommerce/target/generated-sources/jooq"

# Affected application verification, plus the new real-token scenario
./services/ecommerce/mvnw.cmd -B --no-transfer-progress -f services/ecommerce/pom.xml '-Dtest=EcommerceOpenApiContractTest' '-Dit.test=AfterSalesManagementIT,AfterSalesConcurrencyIT,AfterSalesMigrationIT,OrderManagementIT,OrderConcurrencyIT,InventoryManagementIT,InventoryMigrationIT,ResourceServerSecurityIT,ProductMediaTokenFlowIT' verify
./services/identity/mvnw.cmd -B --no-transfer-progress -f services/identity/pom.xml '-Dit.test=IdentityMigrationIT' verify

# Run in web/backoffice; regenerate only after contract/schema changes
pnpm generate:api
pnpm exec vitest run src/features/after-sales/AfterSalesFlow.test.tsx src/features/orders/OrderFlow.test.tsx src/features/inventory/InventoryFlow.test.tsx
pnpm lint
pnpm format:check
pnpm build

# Repository root; only after edits are complete
git diff --check
```

Success requires discovered tests with zero failures/errors, generated contracts compiling, relevant CI green, representative query evidence, fresh/populated migration proof and owner integrated acceptance. A skipped/unavailable check remains explicitly open. Do not run full Sonar scans automatically; use available read-only findings as advisory when reviewing maintainability.

## Owner review before execution

F01/F03 business policies have been explicitly confirmed by the owner as recorded above. Final review of the combined spec/plan remains required, including whole physical receipt before refund, zero-total no-transfer closure, cancellation only before receipt/new attempts, and the explicit no-COD confirmation implementing the discrepancy boundary. Review both files before choosing implementation execution; inline execution is the simplest default for this tightly coupled six-task slice. No implementation starts as part of this revision.

## Review response — F01–F10

This plan and its linked design must be supplied together for final review; neither file is assumed available on the default branch until separately committed/published with authorization.

| ID | Resolution / implementation owner |
| --- | --- |
| F01 | Owner confirmed full original refund independent of sellability, including all-damaged; no cause/deduction mechanism, Tasks 3/4 |
| F02 | Separate locked Order/payment/command-evidence eligibility and kind-specific closure; physical receipt required for failed delivery, Task 2 |
| F03 | Owner confirmed no return window, discretionary Shop acceptance/free-text reason and excluded wrong/missing/lost/collection-discrepancy cases; no implicit age/automatic acceptance rule, Task 2 |
| F04 | All mutations use Order → existing case → ascending UUID balances; verify actual other writer paths and races, Tasks 2/3/4 |
| F05 | Catch outside TransactionTemplate.execute after commit/rollback; distinguish known abort, lost response and unknown acknowledgement, Tasks 2/3/4 |
| F06 | Immutable Order total/currency plus persisted collection status and scoped DELIVER/COLLECTED receipt; no status-only inference, Task 4 |
| F07 | Separate immutable per-line receivedQuantity/restockQuantity inspection, including all-damaged/no-stock-effect case, Task 3 |
| F08 | Verify retained V8/V10–V12 identities/delete guards and receipt after real catalog/Shop lifecycle changes, Task 3 |
| F09 | Shop-scoped unique command key, immutable target binding, authorization before replay before stale validation; cross-case and cross-Shop tests, Tasks 2/4 |
| F10 | Real-issued independent rights/revocation replay tests plus all write-only UI actions and Shop/session late-result fencing, Tasks 5/6 |
