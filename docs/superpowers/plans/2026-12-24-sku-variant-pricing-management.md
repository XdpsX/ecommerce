# SKU, Variant & Pricing Management Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver Shop-owned simple/variable SKUs, safe historical combinations and VND base/scheduled-sale pricing through Ecommerce and Backoffice for [issue #42](https://github.com/XdpsX/ecommerce/issues/42).

**Architecture:** Extend the existing Product feature, using concrete services, JPA for SKU lifecycle and jOOQ for configuration, scoped projections and aggregate coordination. One Product version and Product row lock coordinate option, SKU and price commands in one database transaction; no remote dependency, scheduler or new framework.

**Tech Stack:** Existing Java/Spring Boot, PostgreSQL/Flyway, JPA/jOOQ and React/TypeScript, TanStack, Orval, existing form/UI/i18n tooling. No new dependencies.

**Spec:** Issue #42 above; [Shop ownership and downstream boundaries](../../03-architecture/ecommerce-shop.md), [Product](../../03-architecture/ecommerce-product.md), [Variant definitions](../../03-architecture/ecommerce-variant-options.md), [Backoffice PRODUCT](../../../web/backoffice/PRODUCT.md) and [DESIGN](../../../web/backoffice/DESIGN.md).

**Status:** Implementation is present on the current branch. Unit/contract/frontend checks pass; Ecommerce PostgreSQL integration verification and real browser/token acceptance remain blocked by the unavailable Docker daemon and unperformed manual gates. The user explicitly requested no commit, so all changes remain uncommitted. Prices are included in #42; #43 was closed as not planned after consolidation. Gallery/publication remain outside this change.

**Inspected baseline:** Local `phase/3-product-sku-pricing` at `77186075183c618e33499b909e9c1420734a99f0`, with #41 merged. Product metadata and dictionary editors existed; SKU/pricing were implemented in this work. Preserve unrelated `.serena/project.yml`. No branch synchronization, commit, push, PR or merge was performed.

## Global Constraints

- Preserve immutable ownership, current Shop checks, independent permissions, audit/version, Problem Details, BFF session/CSRF and compatibility of existing consumers.
- Follow canonical [conventions](../../06-development/conventions.md), [persistence](../../06-development/persistence.md), [frontend](../../06-development/frontend.md) and pragmatic [testing policy](../../06-development/testing.md). Validate structure once at ingress; services own cross-field/state/concurrency rules. Simple reads may use JPA; do not force every query through jOOQ.
- No images, gallery, publication commands, inventory, imports, storefront, promotions, price history, multi-currency, generic CRUD/locking/recovery framework or automatic write replay.
- Existing Product creation remains metadata-only: do not create a default SKU automatically or change #41 request requirements. Simple means no configured dimensions and an explicitly created SKU with empty combination.
- Existing active SKUs survive dictionary deactivation; price/barcode edits and deactivation do not revalidate dictionary eligibility. No lifecycle cascade or hard SKU deletion.

## Owner decisions confirmed

The owner confirmed these choices before implementation:

| Decision | Recommendation and consequence |
| --- | --- |
| SKU code uniqueness conflict | **Per Shop**, matching accepted Shop architecture. Same normalized code in another Shop is allowed; migration, exact-code recovery and tests use this scope. The GitHub issue was not edited. |
| Price bounds and activation | VND integer amounts `0..999999999999`; new SKUs INACTIVE with nullable price. Activation requires base price; zero is valid. A complete expired sale may remain while other fields change. |
| UI composition | Extend Product detail with a Variants & pricing section: option configuration, selective combination builder, SKU list/history and focused edit panel. No global SKU menu or new visual system. |

The implementation follows these confirmed decisions.

## Decisions and interfaces

### Identity, options and history

- SKU UUID is global and immutable; Product and Shop are immutable. User supplies code, canonicalized with Java `trim()` then `Locale.ROOT` uppercase; accept ASCII `[A-Z0-9][A-Z0-9_-]{0,63}` only. Normalize before boundary constraints; reject unsupported text rather than transliterating it. No auto-code allocator or reservation API.
- Barcode is optional, Java-trimmed ASCII printable text of 1–128 characters, blank becomes null, case and leading zeroes retained. **No uniqueness constraint**, globally or per Shop; it is descriptive metadata rather than identity. Reject NUL, controls and non-ASCII with field errors. Frontend implements the same rules without numeric conversion.
- Product configuration is an ordered list of distinct Option UUIDs. All values of each option are potential selections; there is no extra Product-specific allowed-value dictionary. Maximum 10 dimensions per request/configuration, 100 new SKUs per batch; these are resource bounds, not a limit on lifetime SKU count. Page sizes are 1–100; use server paging for history and lookup.
- Canonical combination is the server-derived `optionUUID=valueUUID` pairs sorted by lowercase UUID text and joined by `;`; empty combination is `''`. Unique `(product_id, combination_key)` across ACTIVE and INACTIVE history. Client sends pairs, never an authoritative key. Exactly one value per current configured option, no duplicate/foreign/extra/missing pair; input order has no identity effect.
- Configuration may change only while DRAFT and every existing SKU is INACTIVE. No-op configuration retains version/audit; changes increment Product version once. Retained dimensions may be inactive; newly added dimensions must be ACTIVE. Existing SKU combinations never change or disappear when configuration changes.
- New SKU selection and INACTIVE→ACTIVE reactivation require current dimensions to match exactly and all selected Option/Value definitions ACTIVE. ACTIVE→ACTIVE no-op is not reactivation. An incompatible historical SKU stays visible but cannot reactivate. If a historical combination exists, return `SKU_COMBINATION_EXISTS`; user opens that UUID and explicitly reactivates it, preserving its code, barcode and price. Never silently overwrite/reuse it during batch creation.
- Historical rows render current dictionary names/codes plus explicit inactive/incompatible badges; no label snapshots or synthetic orphan definitions. Existing dictionary UUIDs/codes are immutable and hard deletion is absent. Add real FK protection for selections.

### Storage and version boundary

- Add Ecommerce `V8__sku_variant_pricing.sql`; do not edit V1–V7. Tables: `product_options(product_id, option_id, position)`, `skus`, `sku_option_values(sku_id, option_id, value_id)`.
- `product_options`: PK `(product_id, option_id)`, unique `(product_id, position)`, nonnegative position, Product/Option RESTRICT FKs. `skus`: UUID, Product FK, immutable canonical code/combination key, barcode, ACTIVE/INACTIVE, nullable base/sale/start/end, created/updated actor/time. Derive Shop through Product; enforce proposed code uniqueness using a stored immutable `shop_id` and a composite FK to `products(shop_id,id)` (add that candidate key).
- `sku_option_values`: PK `(sku_id, option_id)`, SKU FK and composite `(option_id,value_id)` FK to dictionary values; add the corresponding candidate key on `variant_option_values`. Do **not** FK history to current `product_options`: removing dimensions must preserve history.
- Named unique constraints cover scoped code and Product combination; database checks cover statuses, canonical ASCII code/barcode, prices and complete valid sale intervals. Product/Shop/code/combination/selection identity and creation audit are immutable, including raw SQL attempts; no delete endpoint. Owning migration triggers reject SKU deletion/identity changes and selection updates/deletion. A deferred constraint check on inserted SKU/selection rows compares the sorted stored pairs with the immutable key at commit, allowing header/children insertion in one transaction but rejecting missing/extra pairs. This also prevents later selection additions to a committed combination. Keep this integrity check local to these tables; no trigger framework.
- Derive key and selection rows from the same validated pair list, write atomically, and test round-trip consistency. Do not introduce JSON plus relational duplicates, hashes or combination IDs. Audit SKU data only when changed.
- **Single aggregate token:** Every command carries `expectedVersion` = current Product version. Any changed configuration/batch/SKU/barcode/status/price command increments it exactly once and updates Product audit. SKU responses carry current Product version; do not introduce an independent SKU version. Genuine no-op retains all audit/version after checking expected version under lock. This intentionally makes concurrent edits to different SKUs conflict and makes existing #41 metadata drafts stale.
- Keep Product metadata APIs backward compatible. SKU writes use an owning Product repository method to lock/check/advance the Product row with SQL; avoid loading that same row as a managed JPA entity in this use case. JPA owns SKU rows; flush them before dependent SQL/projection reads. Existing metadata JPA optimistic updates will conflict if their Product version was advanced.

### Transaction and lock protocol

1. Own one READ COMMITTED transaction through commit, using the existing Product transaction-template pattern. Check current Shop ownership and scoped Product ID **before** returning conflicts or dictionary details. Set existing local `lock_timeout=2s`, `statement_timeout=10s` and transaction timeout 10s.
2. Lock the requested Product row FOR UPDATE; read/check its current expected version and DRAFT state. Read current config/SKUs only after this lock. Reject non-DRAFT mutations in this slice; #44 will extend guards and serialize publication on the same Product row.
3. When introducing selections/reactivating, lock relevant Option roots FOR SHARE in sorted UUID order, then read Option/Value eligibility. Existing dictionary mutations run root `advance` UPDATE before child writes, so this protects values as well as parent status through Product commit. Put this collaboration on `VariantOptionService`, not direct dictionary writes from SKU repositories.
4. Persist all SKU/config/price changes, flush, then advance Product version/audit once for a changed command, construct its response and commit. Hold Product and Option locks until commit. Translate known named-constraint/optimistic failures outside transaction execution so flush **and commit** failures get the same domain conflict. Unexpected persistence failures remain unexpected; do not blanket-map them to duplicate code.

Existing metadata order is Category coordination → Brand share lock → Product update; new SKU/config/price paths must never acquire Category/Brand locks. Dictionary writes acquire only one Option root and do not call back into Product; configuration acquires Product then sorted Option roots. There is therefore no intended reverse edge. Do not move Product metadata locking ahead of Category/Brand as incidental cleanup. No automatic deadlock/serialization retry: lock timeout/deadlock returns a safe `SKU_WRITE_UNAVAILABLE` 503, draft retained, user reconciles before retry. Uniqueness and stale/state conflicts return 409.

### Prices and time

- Use nullable BigDecimal base/sale prices, never `double`. Wire amounts are **decimal strings**, e.g. `"120000"`; TypeScript forms and mutation payloads keep strings. Request DTO nullable strings use the existing boundary `@Pattern` with `^(0|[1-9][0-9]{0,11})$`, then convert validated nonnull values to BigDecimal once for business rules/storage. Thus fractions, signs, exponents and noncanonical leading zeroes are rejected rather than coerced. Use unconstrained PostgreSQL NUMERIC plus explicit integral/range checks so typmod never silently rounds fractional input. Serialize prices as strings on all responses.
- Sale is either all null or complete `{salePrice,saleStartsAt,saleEndsAt}` with base present, `0 <= salePrice < basePrice`, start < end. API accepts RFC3339 timestamps with explicit offset and at most 6 fractional digits, converts to UTC microseconds, rejects offset-free input. No time comparisons against 'now' for accepting stored schedules: past, current and future complete intervals remain editable; removing sale clears all three fields explicitly. Lowering base below retained sale is invalid. ACTIVE SKU cannot clear base.
- Capture one `Instant asOf` for each command/read projection, using an injectable Java Clock configured in Product composition. Sale applies exactly when `start <= asOf && asOf < end`; otherwise base. No job, stored effective price or per-row clock calls. Return `asOf`, currency `VND`, base/sale/effective price and sale interval/state.
- Product range is nullable `{min,max,currency,asOf}` over current-compatible **ACTIVE and priced** SKUs, using that same instant. Do not filter out an existing active SKU merely because definitions became inactive; dictionary flags do not alter current price eligibility. No inventory/publication/storefront eligibility in #42. Empty range is null, not zero. Calculate set-based without one query per SKU; Product list and detail get optional additive `priceRange` projection, using bounded page queries.
- UI uses text/inputMode decimal for exact amounts and localized display; no floating-point price comparison or arithmetic. Schedule entry explicitly uses the browser timezone shown beside fields; serialize to UTC. Reject invalid/nonexistent local times by round-trip; for ambiguous DST local times require an explicit numeric offset choice and show it before save. Use platform facilities/existing dependencies, no timezone package. Preview is informational, tied to server `asOf`; refetch while visible at the next returned schedule boundary and on focus with bounded timers. Server remains authoritative. Do not count down with a write or claim a cached value remains current indefinitely.

### HTTP, permissions and recovery

Producer root `/api/shops/{shopId}/products/{productId}`; BFF prepends `/api/ecommerce`. Reuse the existing gateway route, CSRF and no-store policy; no additional OAuth scope, token flow or Identity migration is needed.

| Method/path under Product root | Request → response | Permission |
| --- | --- | --- |
| GET `/options` | → `ProductOptionsView {productId,version,options}` | `product:read` |
| PUT `/options` | `ProductOptionsRequest {expectedVersion,optionIds}` → view | `product:write` |
| GET `/skus` | page/size, q (literal code/barcode), status, exactCode → page with `version,asOf` | `product:read` |
| POST `/skus/batch` | `SkuBatchCreateRequest {expectedVersion,items:[{code,barcode,selections}]}` → created rows, `version,asOf`; all INACTIVE, unpriced | `product:write` |
| GET `/skus/{skuId}` | → `SkuView`, current dimensions, compatibility, Product `version,asOf` | `product:read` |
| PUT `/skus/{skuId}` | `SkuUpdateRequest {expectedVersion,barcode,status}` → view | `product:write` |
| PUT `/skus/{skuId}/price` | `SkuPriceRequest {expectedVersion,basePrice,salePrice,saleStartsAt,saleEndsAt}` → view | `product:write` |

Shop-scoped catalog adds GET `/api/shops/{shopId}/catalog/variant-options` (q/page/size, ACTIVE options) and `/variant-options/{optionId}/values` (q/page/size, ACTIVE parent+values), guarded by `catalog-lookup:read` only and current Shop ownership. Existing config/history responses include their bounded selected labels/statuses even without lookup permission; no dictionary management metadata grant. Bound configuration to 10 dimensions; SKU page details load selections in one bounded additional query. Dictionary value discovery is paginated; never return all values for all definitions.

SKU list defaults to normalized code ascending with UUID tie-break; q is a literal case-insensitive code/barcode substring, not SQL wildcards. `exactCode` is normalized equality and cannot be combined with q. No arbitrary sort SQL or extra filter framework. List envelopes read version/count/rows/prices in one repeatable-read snapshot (capture asOf once); do not mix pages with a token sampled after a concurrent write. Option/config detail likewise returns a coherent root/config snapshot.

| Capability combination (all require `ecommerce.api` and current owner) | Behavior |
| --- | --- |
| Product read only | SKU/config/prices/history read-only; no dictionary search without lookup |
| Product write only, no read | Direct commands using known IDs/version allowed, mutation result returned; GET/config/list/recovery denied. No hidden detail fetch or UI grant. |
| Product read + write, no lookup | Existing SKU/barcode/status/price editing works; adding new dimensions/selections via UI disabled with explanation. Backend still validates supplied IDs; no implicit lookup requirement. |
| Lookup only | Narrow Option/Value discovery; no Product, SKU or pricing read/write |
| All three | Complete workflow |
| Platform/non-owner/foreign Shop or nested Product/SKU ID | No owner bypass; permission rejection 403, scoped missing resources 404; no global-code existence disclosure |

Do not add `sku:*` or `pricing:*` permissions without a separate requirement. Existing SHOP_OWNER grants from Identity V12 cover this Product-owned slice. Capabilities already expose these three flags; preserve them rather than adding synonymous booleans.

Use shared BAD_REQUEST/VALIDATION_FAILED, PRODUCT_NOT_FOUND/PRODUCT_VERSION_CONFLICT and feature-owned `SKU_NOT_FOUND`, `SKU_CODE_CONFLICT`, `SKU_COMBINATION_EXISTS`, `SKU_SELECTION_NOT_ELIGIBLE`, `SKU_CONFIGURATION_CONFLICT`, `SKU_PRICE_REQUIRED` and `SKU_WRITE_UNAVAILABLE`. Structured validation identifies item/pair indexes. A cross-Shop code collision under a global-code owner choice must return generic code conflict without disclosing Shop/Product/SKU.

Uncertain batch creation reconciles **each submitted normalized exact code within the selected Shop and Product**, never free-text search. Add a Shop-scoped exact-code lookup under `/api/shops/{shopId}/skus/by-code?code=...` (`product:read`) to distinguish a code occupied by another Product of the same Shop; do not implement a global SKU browsing screen. Matching rows are candidates until code, Product, combination and payload are compared. Never turn partial matches into batch success or automatically send a smaller replacement batch. Update/config/price recovery fetches current Product version and row state; 403/unavailable preserves draft and unknown outcome. Never replace expected version silently or auto-replay writes.

## Review Focus

1. In-flight option deactivation versus batch/reactivation: either the valid selection commits before deactivation or it is rejected after it; no partial batch. Task 3 pins both schedules.
2. Dimension remove/re-add with inactive historical SKUs: UUID/code/prices survive, no duplicate empty/variable combination, incompatible reactivation rejected. Tasks 2–3.
3. Metadata versus price/status/config concurrency and no-op: one current Product token, one winner for changed writes, no stale no-op success. Tasks 3–4.
4. Zero/max/fractional/expired-sale values and exact UTC boundaries: no rounding, no per-row time drift, no browser floating-point money. Tasks 4 and 6.
5. Same-principal Shop switch or permission loss during batch/recovery: no stale callback, leaked results, erased draft or unsafe retry. Tasks 5–6.

## File map

Paths below are relative to the repository. New Java files use the existing `services/ecommerce/src/main/java/com/ecommerce/api/` prefix, abbreviated **E/**; tests use `services/ecommerce/src/test/java/com/ecommerce/api/`, **ET/**. Frontend paths use `web/backoffice/src/`, **W/**. Names are explicit; do not add parallel Command/DTO/port/interface layers.

### Task 1: Add schema, wire contracts and security matchers

**Files:** Create `services/ecommerce/src/main/resources/db/migration/V8__sku_variant_pricing.sql`; modify `contracts/openapi/ecommerce.yaml`, `contracts/openapi/backoffice-bff.yaml`, `E/config/ResourceServerSecurityConfiguration.java`; test `ET/product/adapter/persistence/SkuMigrationIT.java`, existing `ET/contract/EcommerceOpenApiContractTest.java` and `ET/adapter/web/ResourceServerSecurityIT.java`.

**Interfaces:** Produces the three tables/constraints above and documented request/response schemas; no executable endpoint until its owning service task. Existing Product response additions must be additive, with nullable range semantics.

- [ ] Confirm owner decisions above; reserve current next migration number after checking baseline. Define exact request constraints, errors, decimal-string schemas, timestamps, root version and bounded pages in both OpenAPI files.
- [ ] Add additive schema and immutable identity checks. Test populated V7→V8 upgrade preserves Product/dictionary rows, FK ownership, history identity, price checks and both unique keys; do not add a test merely proving Flyway starts.
- [ ] Add explicit nested Product/SKU/exact-code and dictionary-lookup security matchers before broad Shop matchers; preserve deny-unknown behavior and numeric-enum rejection. Keep SKU matcher permission independent from lookup/read as in matrix.
- [ ] Run codegen and relevant schema/contract/security checks; generated jOOQ files remain untracked. Existing routes remain usable; nonimplemented new handlers may remain 404 at this commit.
- [ ] Commit scoped files: `feat(product): define SKU and pricing persistence contracts` (`Refs: #42`).

### Task 2: Implement narrow dictionary lookup and Product option configuration

**Files:** Modify `E/variantoption/application/service/VariantOptionService.java`, `E/variantoption/adapter/persistence/VariantOptionRepository.java`, `E/product/repository/ProductRepository.java`; create `E/variantoption/adapter/web/VariantOptionLookupController.java`, `E/variantoption/application/model/VariantOptionLookupQuery.java`, `E/variantoption/application/model/VariantOptionLookupItem.java`, `E/variantoption/application/model/VariantValueLookupItem.java`, `E/product/adapter/web/ProductOptionsController.java`, `E/product/service/ProductOptionsService.java`, `E/product/repository/ProductOptionsRepository.java`, `E/product/dto/ProductOptionsRequest.java`, `E/product/dto/ProductOptionsView.java`; test `ET/product/service/ProductOptionsIT.java` and extend existing dictionary IT.

**Interfaces:** `VariantOptionService.lockAssignableSelections(List<VariantSelection>)` joins the caller transaction (MANDATORY), locks sorted roots, checks actual value ownership/status. Its record lives in `E/variantoption/application/model/VariantSelection.java` (create). `lockAssignableOptions(List<UUID>)` protects newly added dimensions using the same sorted-root mechanism, without a value requirement. Product repository exposes `lockScoped(shopId,productId)` → scoped Product state under FOR UPDATE, and `advanceVersion(shopId,productId,expectedVersion,actor,now)` → new version; use these in Tasks 3–4. Options service `get(shopId,productId,actor)` and `update(shopId,productId,ProductOptionsRequest,actor)` produce the view above.

- [ ] Implement paginated active-only discovery under current Shop ownership without Platform dictionary read permission. Existing config projection retains inactive definitions without this lookup grant.
- [ ] Implement option read/update under Product lock and expected version; reject actual changes with any ACTIVE SKU or non-DRAFT Product. Replace bounded config rows atomically, preserving all historical SKU rows. Same ordered list is a no-op; order change is a real config edit.
- [ ] Test simple→variable→simple, inactive retained/new dimensions, foreign value/Shop IDs, stale/no-op versions and history retention. With a populated SKU fixture, show active SKU blocks config; Task 3 repeats through actual SKU commands.
- [ ] Verify existing Option writes still lock their root before any child mutation; test blocking through commit with latches/barriers, not sleeps. Do not refactor the whole dictionary feature.
- [ ] Run targeted IT and existing dictionary regressions; commit `feat(product): configure Product options with scoped lookup` (`Refs: #42`).

### Task 3: Implement SKU creation, historical reuse and status editing

**Files:** Create `E/product/adapter/web/SkuController.java`, `E/product/service/SkuService.java`, `E/product/entity/SkuEntity.java`, `E/product/repository/SkuRepository.java`, `E/product/repository/SkuQueryRepository.java`, `E/product/dto/SkuBatchCreateRequest.java`, `E/product/dto/SkuUpdateRequest.java`, `E/product/dto/SkuView.java`, `E/product/dto/SkuPage.java`, `E/product/dto/SkuListQuery.java`, `E/product/exception/SkuError.java`; private batch item/selection records may remain nested in their request. Modify `E/shared/error/GlobalExceptionHandler.java` only for precise new mappings, and `ET/ArchitectureBoundaryTest.java` only if its existing feature-error allowlist needs the new error type. Test `ET/product/service/SkuManagementIT.java`, `ET/product/adapter/web/SkuSecurityIT.java`.

**Interfaces:** `SkuService.createBatch(shopId,productId,SkuBatchCreateRequest,actor)`, `update(shopId,productId,skuId,SkuUpdateRequest,actor)`, scoped list/get and Shop-owned exact-code lookup. Return command/list envelopes with one Product version and asOf; no generic alternative page framework. Task 4 completes price projections/activation tests using real price commands; Task 3 activation requires persisted valid base and may use fixtures for that prerequisite.

- [ ] Implement input normalization/constraints once, server canonical combination, JPA lifecycle and bounded jOOQ projections; enforce all-or-nothing creation under the lock protocol. Detect duplicate normalized codes/combinations inside input and against all historical rows; translate a racing unique violation after rollback. Never expose the owning record from another Shop.
- [ ] Implement barcode/status edit with immutable identity and compatibility/active-definition checks only on reactivation. New rows start INACTIVE/unpriced; no hard delete. Reject ACTIVE with null base; deactivation and ordinary edits work with inactive definitions.
- [ ] Test successful simple and sparse variable batches, one bad row rolling back every row/version/audit, input permutation, duplicates, Unicode code rejection, barcode leading zeroes/duplicates, historical reopen and immutable fields. Test >100 rows/10 dimensions and bounded paging without Cartesian generation.
- [ ] Test concurrent batch/batch same code or combination, config/batch, config/reactivation, dictionary deactivation/batch and deactivation/reactivation in both lock schedules. Test metadata/SKU same token, stale no-op, sorted multi-Option locks, 2s lock timeout and rollback. Assert reached wait points, final row counts/version and later successful recovery; do not weaken existing race tests.
- [ ] Test actual nested resource ownership with two Shops of one owner, another owner, and non-owning Platform admin; missing scope and every permission combination. Extend real-issued-token fixtures for at least successful owner SKU read/write and rejected foreign nested IDs; mocked authorities are supplemental evidence.
- [ ] Run targeted PostgreSQL/security suites and existing Product/dictionary regressions; commit `feat(product): manage atomic SKU batches and historical combinations` (`Refs: #42`).

### Task 4: Implement versioned prices and coherent Product price ranges

**Files:** Create `E/product/dto/SkuPriceRequest.java`, `E/product/dto/ProductPriceRange.java`, `E/product/service/SkuPricingService.java`, `E/product/adapter/web/SkuPriceController.java`, `E/config/ProductTimeConfiguration.java`; modify `E/product/entity/SkuEntity.java`, `E/product/repository/SkuQueryRepository.java`, `E/product/repository/ProductQueryRepository.java`, `E/product/service/ProductService.java`, `E/product/dto/ProductView.java`, `E/product/dto/ProductSummary.java` and SKU projections; test `ET/product/service/SkuPricingIT.java` and relevant API contract tests. Keep pure effective-price policy in `E/product/service/SkuPrice.java` only if needed by both command and projection; do not add a pricing subsystem/interface hierarchy.

**Interfaces:** `SkuPricingService.update(shopId,productId,skuId,SkuPriceRequest,actor)` is a full replacement of base and sale tuple with expected Product version. Query repositories accept one captured `Instant asOf`; all page/detail range and row prices use it. Clock defaults to UTC and tests provide a fixed clock.

- [ ] Add exact wire parsing/serialization, cross-field business validation and complete sale removal. No rounding/coercion of fractional, overflow, nonfinite or invalid-offset input. Reuse boundary annotations where sufficient; add only a narrowly necessary cross-field/temporal parser.
- [ ] Serialize price and status commands through the same Product lock; ACTIVE cannot become unpriced, lowering base must preserve a valid sale, inactive dictionary does not block price editing. No-op normalizes decimal equality and retains version/audit. Exercise activation with a base set by the real price command.
- [ ] Implement bounded set-based range projection for existing Product list/detail and SKU pages, with nullable empty range and one asOf. Use equivalent Java/SQL conditions with tests at before/start/end/after and across a page; no stale effective-price column.
- [ ] Test zero/max/fractional/overflow, partial tuple, expired retained sale, remove sale, base/sale equality, UTC offsets/microseconds and offset-free rejection. Test concurrent price/status/config/metadata, stale/no-op recovery and full transaction rollback at flush/commit. Assert no dependency on master eligibility for unchanged historical active SKU prices.
- [ ] Run backend verify with real PostgreSQL; commit `feat(product): manage VND SKU prices and scheduled sales` (`Refs: #42`).

### Task 5: Build option selection, selective matrix and historical SKU workflow

**Files:** Generate `W/shared/api/generated/**` via Orval after Tasks 1–4; extend `W/features/products/api/products.ts`, `W/features/products/pages/ProductDetailPage.tsx`, `W/features/products/locales/en.json`, `W/features/products/locales/vi.json`; create `W/features/products/components/ProductVariants.tsx`, `ProductOptionsEditor.tsx`, `SkuBatchEditor.tsx`, `SkuEditorPanel.tsx`, `W/features/products/model/skuDraft.ts` and `skuMatrix.ts`. Test colocated `skuDraft.test.ts`, `skuMatrix.test.ts`, `components/ProductVariants.test.tsx`.

**Interfaces:** `ProductVariants({shopId,productId})` consumes generated config/list/detail APIs and reports current Product version to invalidate Product detail/list after changes. Query keys and every mutation/recovery callback include session generation, subject, Shop, Product and entry identity, following existing Product flows. Small draft/model functions own canonical code/barcode/combinations; no import from another feature's private internals.

- [ ] Apply approved Backoffice visual roles to an inline Variants & pricing section: configuration summary/editor first, SKU list with status/history next, batch/edit actions at section level. Table retains audit metadata, version feedback and horizontal scroll confined to its region; panel becomes full-width on narrow screens. No nested modal stack or new shell/navigation.
- [ ] Option/value picker uses narrow lookup and paging. User chooses candidate values and explicitly selects rows to create; show existing ACTIVE, historical-reactivatable and incompatible combinations separately. Never materialize an unbounded Cartesian product: compute candidate count first; require narrowed selection when >100 preview rows, with no silent truncation. No 'generate all' write and no silent overwrite.
- [ ] Use immutable code/combination displays for existing SKUs, editable barcode/status and explicit historical reopening. Refresh current config before reviewing a stale batch; keep draft and show differences. Reuse existing atoms and dirty/discard/recovery behavior, not a generic new editor engine.
- [ ] Reconcile uncertain creation using exact codes, compare every item and show unresolved/mismatched candidates; no automatic smaller batch/retry. Preserve all input on 403/offline recovery. Read-only and no-lookup variants follow the matrix; no hidden requests on write-only permission.
- [ ] Test sparse row selection, existing/history behavior, atomic validation display, dirty close/backdrop, keyboard matrix/pickers, batch limit, and stale/conflict/uncertain draft retention. Test same-principal Shop switch/session replacement with late lookup/create/recovery results and no cross-Shop notifications or cache pollution.
- [ ] Run Orval twice and verify no drift, targeted Vitest and existing Product regressions, lint/typecheck/build; commit `feat(backoffice): manage Product variants and SKU history` (`Refs: #42`).

### Task 6: Add exact-money and sale-schedule editing

**Files:** Create `W/features/products/components/SkuPriceEditor.tsx`, `W/features/products/model/skuPrice.ts` and colocated `SkuPriceEditor.test.tsx`, `skuPrice.test.ts`; modify `ProductVariants.tsx`, `SkuEditorPanel.tsx`, Product list/detail, product API module and both product locales from Task 5.

**Interfaces:** Pricing editor accepts current SkuView and Product version, saves the complete price tuple and consumes server price/asOf. Pure model retains string amounts, validates exact bounds, and converts explicit local-time/offset input to UTC; no JavaScript money math. Scheduled boundary refreshes only refetch reads and are cleaned up on unmount/context change.

- [ ] Add base amount, optional sale price/start/end and explicit 'remove sale' action, currency/timezone/offset labels and current effective-price summary. Preserve a complete expired tuple unless explicitly removed; do not send a partial schedule from toggling controls. Price range appears on Product list/detail with empty/unpriced distinction and localized display.
- [ ] Include accessible text for current/upcoming/expired sale, server-asOf and stale/unavailable refresh; client preview cannot certify activation or future publication. Test schedule boundaries using fake clocks, not waiting in real time. Cap long timers and avoid rapid retry loops after read failure.
- [ ] Test decimal-string round trips, zero/max/invalid fraction, unchanged expired schedules, base/sale consistency, timezone offset conversion and DST gap/overlap handling, server conflict, timeout/unknown result, denied recovery and no automatic write replay. Test keyboard error focus, EN/VI copy and long labels; preserve drafts when changing locale/theme.
- [ ] Run targeted and existing Product frontend tests, generate/drift, lint, formatting checks and production build; commit `feat(backoffice): edit SKU prices and sale schedules` (`Refs: #42`).

### Task 7: Verify integration and record the #44 handoff

**Files:** Update `docs/03-architecture/ecommerce-product.md`, `docs/03-architecture/ecommerce-variant-options.md`, `docs/03-architecture/ecommerce-shop.md`, `services/ecommerce/README.md`, `web/backoffice/README.md`, `web/backoffice/PRODUCT.md`; update this plan with actual evidence. Adjust existing Product/dictionary/security tests where new referential fixtures require ordered cleanup; never comment out failing tests. Do not revise DESIGN tokens or introduce an ADR.

**Interfaces:** Durable docs describe shipped tables/API/version/permissions/rollout and link canonical contracts. #44 consumes the Product serialization boundary, SKU compatibility/pricing rules and one-instant range calculation; it adds publication/last-active guards itself. No speculative lifecycle endpoint in #42.

- [ ] Review all issue acceptance criteria against actual code, generated artifacts and tests; verify existing Platform Option/Value and Product metadata flows remain usable. Reconcile the owner-selected code uniqueness rule in durable docs and this plan; identify stale issue wording without editing issues automatically.
- [ ] Run repository verification commands below once on the final implementation snapshot; inspect failures rather than blindly retrying suites or altering CI. Record exact runs, first failures/corrections and any unavailable Docker/token/browser prerequisites.
- [ ] Manually verify browser→BFF→Ecommerce with a real Owner token/session: simple SKU, sparse batch, price/sale save, activation, deactivate/change dimensions/reactivate history, stale edit and uncertain recovery. Exercise two same-owner Shops, foreign owner and Platform account. Review EN/VI, Light/Dark, keyboard/error/focus, 360/760/1280px and 200% zoom. This is separate from mocked frontend tests and service token IT.
- [ ] Document deploy order: additive Ecommerce V8/code first, Backoffice generated consumer second; no Identity grant migration, provider changes or backfill/default SKU creation. Existing products have empty config/no SKUs and null range. Preserve V7 data. Roll back to a schema-compatible application, not DROP of new history. Recheck next migration number if base advanced.
- [ ] Hand off open Product/gallery/publication integration and remaining P2.5/#41 manual evidence without calling it complete. #44 must retain existing active SKUs after dictionary deactivation, serialize publication with all Product writes, and handle last-active/price eligibility atomically.
- [ ] Commit reviewed durable docs/evidence: `docs(product): document SKU pricing and lifecycle handoff` (`Refs: #42`). Stop for owner review; no automatic finalization/push/PR/merge.

## Verification commands

Run from repository root with Docker and Java 25 available, and existing timezone guidance from the Ecommerce README. Do not install tools or dependencies merely to write this plan.

```powershell
# V8 requires regenerating jOOQ; this script also packages Identity and verifies Ecommerce.
./tooling/scripts/codegen-ecommerce.ps1
# Later incremental verification after authored code changes:
./services/ecommerce/mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress verify
# BFF existing relay/security regressions when validating the full browser contract:
./services/backoffice-bff/mvnw.cmd -f services/backoffice-bff/pom.xml -B --no-transfer-progress verify
pnpm --dir web/backoffice generate:api
git diff --exit-code -- web/backoffice/src/shared/api/generated
pnpm --dir web/backoffice test src/features/products
pnpm --dir web/backoffice lint
pnpm --dir web/backoffice format:check
pnpm --dir web/backoffice build
git diff --check
```

The generation drift check is against committed generated output after its owning commit; during development inspect/stage generated changes first, rerun generation and compare. Validate local OpenAPI references and contract tests as existing #41 tooling does. Do not claim real-token/browser/provider checks passed from MSW or mocked authorities. No automated E2E suite or Sonar scan is added.

## Implementation evidence and remaining gates

- Read live issues #42–#45, local Product/schema/lock/security code, dictionary root CAS behavior, BFF relay, frontend routes/query ownership and canonical application design/engineering docs. No live branch synchronization performed.
- Owner decisions are recorded above. Per-Shop SKU code uniqueness is reflected in the migration, exact-code recovery and tests; the GitHub issue was not edited.
- Implemented V8 persistence, Product-scoped option configuration, paginated dictionary lookup, SKU lifecycle/history, exact VND price and scheduled-sale commands, price-range projection, scoped security/contracts, generated BFF client and inline Backoffice workflow. Updated Product/Option/Shop architecture and application docs.
- `pnpm test src/features/products`: 27 tests passed. `pnpm lint`, `pnpm build`, `pnpm format:check`, and `pnpm generate:api` passed. A second Orval run produced identical generated output.
- Ecommerce `spotless:apply test-compile` passed (163 production and 25 test sources compiled). `EcommerceOpenApiContractTest`: 6 tests passed after correcting its assertion to the implemented `/skus/batch` path. Full `verify`: 30 unit tests passed; 14 Testcontainers IT classes could not start because Docker Desktop's Linux engine named pipe was unavailable.
- `git diff --check` passed. The build reports the existing >500 kB main-chunk advisory; it did not fail.
- Real-token browser journeys, two-Shop isolation, native accessibility/200% zoom and actual BFF integration remain unverified. Do not report those as accepted from unit tests or MSW.
- `.serena/project.yml` was already modified before this implementation and remains untouched. No commit, push, PR or merge was created.
