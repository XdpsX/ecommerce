# Issue #41 — Shop Product Metadata Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans or superpowers:subagent-driven-development to implement this plan task-by-task. Follow the repository testing policy; TDD is optional.

**Goal:** A Shop Owner can create, find, inspect and edit DRAFT Product metadata within an owned Shop, using Platform Category/Brand definitions safely.

**Architecture:** Ecommerce owns Product and its transactions. Use a concrete service, JPA entity lifecycle/versioning and jOOQ list projections; retain the BFF gateway and generated browser client. Add read-only catalog lookup for the real Product consumer, without granting Platform management access.

**Tech Stack:** Existing Java/Spring Boot, PostgreSQL/Flyway, JPA/jOOQ, React/TypeScript, TanStack Router/Query/Table, Orval, RHF/Zod and i18next. No new dependencies.

**Spec:** [Issue #41](https://github.com/XdpsX/ecommerce/issues/41), refined by the approved [Shop architecture](../../03-architecture/ecommerce-shop.md#master-data-assignment-and-discovery) and [P3 boundaries](../../01-product/milestones/m1-phases.md#p3--product-sku--pricing-management). The detailed choices below are proposals for owner review, not implemented behavior.

## Global constraints

- Planning only until owner review; no application implementation, Git synchronization, commit or push is performed by creating this plan.
- Target one full-stack PR into `phase/3-product-sku-pricing`. Check P2.5 acceptance and synchronize P3 with `develop` through a separately authorized normal merge before implementation; preserve existing branches/history.
- One immutable Shop per Product. Global UUID; slug unique per Shop. Current ownership, audience/scope and operation permission are mandatory. Platform Admin has no implicit override; PENDING Shops permit preparation.
- Category and its entire ancestor chain must be ACTIVE for a new association; visibility does not restrict assignment. Optional Brand must be ACTIVE; PRIVATE is allowed. Unchanged associations survive deactivation and hierarchy/visibility changes.
- DRAFT creation requires no SKU. No Product hard delete, SKU/option selection, prices, gallery/uploads, publication commands, inventory, Storefront, Media Library or Shop lifecycle expansion.
- Follow canonical [conventions](../../06-development/conventions.md), [organization](../../06-development/code-organization.md), [persistence](../../06-development/persistence.md), [frontend](../../06-development/frontend.md), [testing](../../06-development/testing.md) and [HTTP errors](../../04-contracts/http-errors.md). Do not duplicate validation in services or add service interfaces, duplicate command/data models, a generic CRUD framework or speculative ports.
- UI authority is [Backoffice PRODUCT](../../../web/backoffice/PRODUCT.md) and [DESIGN](../../../web/backoffice/DESIGN.md): Operate register, existing atoms, EN/VI, explicit Light/Dark, responsive keyboard access. No redesign or dependency installation.

## Evidence and scope reconciliation

- Inspected local HEAD `d1ba503787d616e0441c022988d988af37aa5e6a`, branch `feat/41-product-management-draft`; no Product runtime or Product OpenAPI exists. Ecommerce migrations end at V6, Identity at V11. Preserve unrelated `.serena/project.yml` changes.
- GitHub `develop` is `2d2e4fedf9642431f175611a605a2305bb27a9c0`, merging P2.5 through PR #55; the remote P3 branch points to `d1ba503`. Recheck refs/ancestry and acceptance evidence at execution time; a merge alone does not prove manual acceptance.
- The older issue's generic “admin” and unique slug wording is refined by approved Shop ownership and per-Shop uniqueness. Category/Brand lookup, its actual permissions/client and Product integration are explicitly deferred from P2.5 to #41.
- Existing `ShopService.ownedDetail`, Shop workspace/profile isolation, Brand/Category editors, `PageResponse`, `CurrentActor`, `SlugSupport`, HTTP errors and generated clients are reusable references. Do not copy their incidental complexity.
- `ResourceServerSecurityConfiguration.shopAuthorizationRules` currently matches GET `/api/shops/**`; `GlobalExceptionHandler` classifies all `/api/shops...` persistence conflicts as Shop errors. Both need explicit Product treatment, with regression coverage.
- The issue references retired `cr-plan`/`cr-implement`/`cr-review` names, which are not installed here. Current repository workflow uses Superpowers and repository-local review/documentation skills.
- Compared legacy [Product input](https://github.com/XdpsX/ecommerce-be/blob/develop/src/main/java/com/xdpsx/ecommerce/catalog/product/api/dto/ProductCreateRequest.java) and [entity](https://github.com/XdpsX/ecommerce-be/blob/develop/src/main/java/com/xdpsx/ecommerce/catalog/product/domain/Product.java): retain the metadata use case, not numeric IDs, globally unique slugs, mandatory Brand, gallery cascade or publication boolean. They are discovery references, not approved new rules.

## Proposed contract and design decisions

### Data and mutation semantics

| Concern | Proposed decision |
| --- | --- |
| Name | Required, trim + NFC, 1–200 Unicode code points; names need not be unique |
| Slug | Required explicit value on create/update, trim, 1–200 lowercase ASCII URL-safe characters using existing `SlugSupport.PATTERN`; database unique `(shop_id, slug)` |
| Description | Plain text, trim blank to null, maximum 4000 code points; render as text, no rich-text editor |
| References | Required `categoryId`, nullable `brandId`; clearing Brand uses explicit null in the full update body |
| Lifecycle | Server-owned `publicationStatus: DRAFT`; no request field or endpoint can change publication state |
| Concurrency | Update requires nonnegative `expectedVersion`; stale writes return `409 PRODUCT_VERSION_CONFLICT`, including stale no-op requests |
| Audit/no-op | Server actor UUID/timestamps, immutable creation metadata; effective no-op preserves audit/version but still verifies expected version |
| Response | `ProductSummary` omits description; `ProductView` includes it. Both expose Shop, DRAFT, audit/version and minimal Category/Brand display data; never serialize JPA entities |

Use named FKs `products_shop_fk`, `products_category_fk`, `products_brand_fk`, all RESTRICT; `products_shop_slug_unique`; required columns and length/slug/version/DRAFT checks. Add an immutable-identity trigger following the existing Shop precedent for Product ID, Shop and creation audit. Do not create placeholder SKU/pricing/gallery tables or future publication states.

### APIs and permissions

Paths below are Ecommerce paths; the existing BFF exposes the same suffix after `/api/ecommerce`.

| Method/path | Operation ID | Permission, in addition to `ecommerce.api` and current Shop ownership |
| --- | --- | --- |
| GET `/api/shops/{shopId}/products` | `listProducts` | `product:read` |
| POST `/api/shops/{shopId}/products` | `createProduct` | `product:write` |
| GET `/api/shops/{shopId}/products/slug-suggestion` | `suggestProductSlug` | `product:write` |
| GET `/api/shops/{shopId}/products/{productId}` | `getProduct` | `product:read` |
| PUT `/api/shops/{shopId}/products/{productId}` | `updateProduct` | `product:write` |
| GET `/api/shops/{shopId}/catalog/categories` | `listAssignableCategories` | `catalog-lookup:read` |
| GET `/api/shops/{shopId}/catalog/brands` | `listAssignableBrands` | `catalog-lookup:read` |

- Grant these three new permissions to `SHOP_OWNER` only, audience `ecommerce-api`; preserve all existing grants. Do not grant Category/Brand management or add OAuth scopes/authentication infrastructure. Refresh authorization after deployment so old access-token snapshots do not look like a broken rollout.
- All Product operations, including list/count/exact-slug recovery and suggestions, first verify current ownership. Product repositories always constrain both Shop and Product IDs. Foreign Shop/resource IDs return scoped 404; missing scope/permission returns 403 and anonymous requests 401.
- Narrow existing Shop GET matchers to their implemented leaf routes (`/api/shops`, `/api/shops/*`, `/api/shops/*/access`); explicitly match new operations before deny-all. Do not rely on ordering between independent broad customizer beans.
- List: page default 0, nonnegative integer; size default 20, maximum 100; `q` maximum 200 code points searches literal name/slug; exact `slug` filter supports recovery; optional `categoryId`/`brandId` filters. Filters combine with AND. `sortBy=name|createdAt|updatedAt`, `sortDirection=asc|desc`, default createdAt desc, always UUID asc tie-breaker. Use existing Unicode search conventions, bound SQL parameters and overflow-safe offsets. No new multi-sort framework or refactor of existing catalog list contracts.
- Suggestion: required name, same name limit; reuse `SlugSupport`, check base then suffixes 1–100 within this Shop with a bounded query, trim base to fit each suffix. Empty transliteration returns validation error; exhausted candidates return `PRODUCT_SLUG_SUGGESTION_UNAVAILABLE`. Suggestions do not reserve slugs; unique constraint handles races.
- Lookup lists are paginated (0/20 defaults, maximum 100), bounded `q` 200, name/UUID deterministic order. Return only currently assignable entries; Category supplies breadcrumb and checks every ancestor ACTIVE. Minimal IDs/names/path only, no Platform audit/management metadata or Media API calls. Existing inactive selection display comes from Product detail, not an eligibility bypass parameter. Lookups are permission-protected internal assignment discovery, not public catalog discovery.
- Product detail includes current reference names, Category breadcrumb and assignment eligibility for displaying retained inactive selections. A Product's stored reference remains authoritative even if it is absent from eligible picker pages. No live Media dependency or picker image preview in this slice.
- Errors: existing validation envelope for malformed fields; `PRODUCT_NOT_FOUND`, `PRODUCT_SLUG_CONFLICT`, `PRODUCT_VERSION_CONFLICT`; catalog-owned `CATEGORY_NOT_ASSIGNABLE` / `BRAND_NOT_ASSIGNABLE` (409) for missing or currently ineligible assignments; new `BRAND_IN_USE` and existing `CATEGORY_IN_USE` for 409 delete rejection. Category/Brand services must not import Product exceptions. Unknown database failures remain safe 500, not blanket 409. Product paths must not produce `SHOP_VERSION_CONFLICT`.

### Assignment concurrency and deletion

Use local database transactions and existing locks, not distributed coordination:

1. On create or an actual Category change, acquire the existing `category_structure_state` singleton row lock before reading the current chain. Category status updates, moves/batches and deletion take the same lock before reading decision state. Product assignment does **not** increment the structure revision. Keep existing structural expected-revision/version behavior.
2. On a new/changed non-null Brand, hold a shared row lock on that Brand through Product flush/commit. This must conflict with ordinary Brand UPDATE/DELETE, not merely protect its key from deletion. Re-read status under the lock. Clearing or retaining Brand does not require ACTIVE status.
3. When both are needed, acquire Category coordination before Brand lock. Keep transactions short and free of remote HTTP calls. Reuse existing application services as the intentional cross-feature assignment boundary; Product must not manipulate Category/Brand persistence directly.
4. Linearization rule: assignment committed before deactivation/move may survive it; assignment attempted after the lock-protected disqualifying change must fail. Existing references and unrelated metadata edits remain valid. Cover both scheduling orders; application-level prechecks alone are insufficient.
5. Category/Brand delete performs a cheap Product-reference existence check for a friendly in-use response; FK RESTRICT is authoritative for concurrent assignments. Do not disclose referencing Shop/Product names or counts to a Platform dictionary manager. Category hierarchy/order changes roll back entirely if FK protection rejects deletion.

The Category singleton serializes only short assignment validation and Category writes; this is the simplest reuse of existing hierarchy coordination. Do not add a global lock service, cache, events, triggers that revalidate all Product references, or automatic cascades. Measure before replacing this with finer-grained locking.

### UX brief — proposed composition within the approved design

- Audience/job: Shop Owner maintaining a DRAFT in a verified selected Shop. Use full pages for create/detail/edit, existing list/filter/table atoms and audit cells. No modal stack, decorative images or invented metrics.
- Routes: `/shops/$shopId/products`, `/shops/$shopId/products/new`, `/shops/$shopId/products/$productId`, `/shops/$shopId/products/$productId/edit`. Add Products to the selected-Shop navigation, alongside Profile; Platform navigation remains separate. Profile-only Shop detection in the current switcher must recognize Product routes too.
- List: Shop breadcrumb/title, New Product when permitted, search/Category/Brand filters, bordered Apply/Clear, DRAFT badge, audit and view/edit actions. Keep filter/page/sort in validated URL state. Table scroll stays inside its region on mobile.
- Editor: name, editable slug with explicit suggestion action, description counter, required Category and optional clearable Brand. Reuse a suitable existing picker pattern, including paginated search, keyboard focus, pending/empty/retry states and stale-search cancellation. Do not assume loading the first page is the complete dictionary.
- Slug suggestions may initialize an untouched create slug; a late suggestion cannot overwrite a typed slug. Never regenerate a saved slug on name changes. Show retained inactive references with a clear warning and allow unchanged values to save.
- Detail: metadata, DRAFT, selected references and audit; Edit only with capability. No Publish, SKU, Price, Image or Delete placeholder controls.
- Keep loading, empty/no-results, forbidden/not-found, error/retry, field errors, slug conflict, dirty leave cancellation, save-pending, conflict comparison and uncertain-result recovery. Use existing page breadcrumbs, localized labels, required markers, focus/error announcement and Light/Dark tokens. Verify 390px, tablet and desktop without document overflow, with long Vietnamese labels/names.
- Partition keys and editor lifetimes by subject/session, Shop, Product and entry; include lookup search/page/filter. Switching Shop or session fences requests, drafts, mutation callbacks, notifications and reconciliation. Cancellation does not promise server rollback.
- Conflicts: retain original/draft, fetch scoped latest, compare and require explicit reviewed resubmission with its version. Never silently adopt the latest version or replay writes.
- Uncertain update: scoped GET and compare original/submitted/latest; preserve ambiguity if intervening edits prevent confirmation. Uncertain create: scoped exact-slug read may locate a candidate; let the Owner inspect it. A matching slug/value alone does not prove which request created it. Failed/empty recovery does not authorize automatic POST retry. Clearly distinguish unknown outcome from a confirmed failed write.

## Review focus

1. A valid Product permission or a guessed ID must not expose another Shop, including two Shops owned by the same principal (Task 4).
2. An ACTIVE child under an INACTIVE ancestor is not newly assignable; retained references remain editable, even after a hierarchy move (Tasks 2–3).
3. Assignment/deactivation/deletion races produce a valid serial outcome and stable errors, without cascading deletion or partial structure writes (Tasks 2–3).
4. Old broad Shop matchers and path-based exception mapping must not bypass Product permissions or mislabel its conflicts (Task 4).
5. Slow pickers/suggestions/writes from Shop A must not affect Shop B or a new login; recovery must not duplicate an uncertain create (Task 6).

## File ownership map

New Product backend files use `services/ecommerce/src/main/java/com/ecommerce/api/product/` (abbreviated `product/` below): `controller`, `service`, `repository`, `entity`, `dto`, `exception`, following current organization conventions. No duplicate domain/Data layer is required.

Existing Category/Brand collaboration stays in each feature's current `application/service`, `application/model`, `adapter/web`, `adapter/persistence` packages. Feature DTOs are top-level; mapping may live on response records. Each test belongs beside the corresponding mirrored package; do not create a test per helper.

## Task 1 — Product schema, validated API and Identity entitlements

**Files:** Create `services/ecommerce/src/main/resources/db/migration/V7__products.sql`, `services/identity/src/main/resources/db/migration/V12__ecommerce_product_permissions.sql`; modify `contracts/openapi/ecommerce.yaml`, `contracts/openapi/backoffice-bff.yaml`; extend `services/ecommerce/src/test/java/com/ecommerce/api/contract/EcommerceOpenApiContractTest.java` and relevant Identity entitlement tests. Recheck free migration numbers after branch synchronization; never edit applied migrations.

**Interfaces:** Define operation IDs, request/response schemas, pagination and error codes exactly as above. `ProductCreateRequest(name, slug, description, categoryId, brandId)`; update adds `expectedVersion`, never Shop/actor/status/audit input. Server returns created Location within the current Shop.

- [ ] Add the products table, named constraints/indexes for Shop/default pagination and Category/Brand reference existence checks; retain existing rows/tables and all P2 checksums.
- [ ] Add narrow entitlement grants and document token renewal; do not assign Owner roles to accounts or silently change client registrations.
- [ ] Update both contracts with the Product/lookup operations, minimal reference display schemas, bounded queries, expectedVersion, 201/200 and applicable Problem Details responses. Keep BFF path/Location behavior consistent with existing proxy conventions.
- [ ] Regenerate Identity and Ecommerce jOOQ through existing tooling. Verify fresh migrations and an upgrade from the current schema in disposable PostgreSQL, preserving existing Shop/catalog data and grants. Put Product fixture cleanup before Shop/catalog cleanup in affected ITs; new FKs must not break old suites' teardown.
- [ ] Verify schema/contract/entitlement behavior, then make one scoped local commit when implementation is authorized.

## Task 2 — Read-only assignment lookup and safe assignment boundary

**Files:** Modify Category/Brand application services, error enums and persistence repositories; create their `adapter/web/CategoryLookupController.java`, `BrandLookupController.java` and lookup DTOs/queries under each `application/model`. Modify `category/adapter/persistence/CategoryQueryRepository.java` for the singleton lock and bounded hierarchy-aware lookup; add Brand lookup to its query repository. Extend `category/application/CategoryManagementIT.java` and `brand/application/BrandManagementIT.java` under Ecommerce tests.

**Interfaces:** `CategoryService.requireAssignable(UUID categoryId)` and `BrandService.requireAssignable(UUID brandId)` run inside the calling transaction and retain the locks described above until commit. Lookup services consume `(shopId, actorId, page, size, q)` and return `Page<CategoryLookupItem>` / `Page<BrandLookupItem>` after `ShopService.ownedDetail(shopId, actorId)`. Do not load/truncate the entire dictionary for a paginated API.

- [ ] Implement bounded eligible lookup using current ACTIVE chain/Brand status, independently of PUBLIC/PRIVATE; return only minimal assignment display fields.
- [ ] Implement the two assignment methods and coordinate Category status/move/delete paths with the same singleton lock. Preserve Category revision/no-op and Brand version behavior; avoid unrelated feature rewrites.
- [ ] Verify ACTIVE PRIVATE selections succeed, inactive ancestors reject, selected child moved beneath inactive ancestor rejects on a new association, and empty/error/paginated search results remain distinct. Test literal wildcard input and hierarchy bounds without recursive unbounded work or N+1 lookups.
- [ ] Exercise lock-protected eligibility with concurrent deactivation/move in both orders. Use barriers/latches and finite waits; do not assert only that a particular SQL string ran.
- [ ] Run focused catalog ITs, then commit the scoped lookup/coordination change.

## Task 3 — Product use cases, persistence and referential integrity

**Files:** Create `product/entity/ProductEntity.java`, `product/repository/ProductRepository.java`, `ProductQueryRepository.java`, `product/service/ProductService.java`; DTOs `ProductCreateRequest`, `ProductUpdateRequest`, `ProductListQuery`, `ProductNameQuery`, `ProductSummary`, `ProductView` under `product/dto`; `product/exception/ProductError.java`. Modify Category/Brand delete paths and add `BRAND_IN_USE`. Create `services/ecommerce/src/test/java/com/ecommerce/api/product/service/ProductManagementIT.java`.

**Interfaces:** `ProductService.create(UUID shopId, ProductCreateRequest input, UUID actor) -> ProductView`; `update(UUID shopId, UUID productId, ProductUpdateRequest input, UUID actor) -> ProductView`; `get(UUID shopId, UUID productId, UUID actor) -> ProductView`; `list(UUID shopId, ProductListQuery query, UUID actor) -> Page<ProductSummary>`; `suggest(UUID shopId, ProductNameQuery query, UUID actor) -> String`. Repositories never expose unscoped Product reads/writes to use cases.

- [ ] Declare normalization and structural constraints once on ingress DTOs; use existing text/slug helpers. Implement concrete service transactions with current ownership and changed-reference validation through Task 2's methods.
- [ ] Use JPA `@Version` for ordinary Product writes and a real optimistic check for effective no-op. Do not add ProductEntity ↔ ProductData duplication; map summary/detail deliberately and avoid lazy/N+1 serialization.
- [ ] Implement Shop-scoped parameterized list/count/filter/sort, exact-slug recovery and bounded suggestions; append deterministic UUID ordering. Join reference display data without a Media network call.
- [ ] Add friendly Category/Brand in-use checks and translate the named FK race failures safely. Never count/disclose other Shops' Products in dictionary-management errors. Flush where required so failures are translated outside a failed transaction, without retrying unsafe writes.
- [ ] Verify create/edit/no-op/audit, Unicode normalization/limits, nullable Brand clearing, saved slug preservation, same-Shop slug collision races, same slug allowed across Shops, stale writes and deterministic pagination.
- [ ] Verify direct FK rejection and endpoint-facing delete errors; concurrent delete/assignment; full rollback of Category reorder state on rejected deletion. Confirm no-op/unrelated edits preserve inactive references, changing references enforces current eligibility, and no Product delete/publication command exists.
- [ ] Run focused Product/catalog ITs and commit.

## Task 4 — HTTP authorization, workspace projection and conflict mapping

**Files:** Create `product/controller/ProductController.java`; modify `config/ResourceServerSecurityConfiguration.java`, `workspace/WorkspaceCapabilities.java`, `workspace/adapter/web/WorkspaceController.java`, `shared/error/GlobalExceptionHandler.java` under Ecommerce. Extend `services/ecommerce/src/test/java/com/ecommerce/api/adapter/web/ResourceServerSecurityIT.java`; add `product/controller/ProductApiIT.java`. Extend `services/backoffice-bff/src/test/java/com/ecommerce/backoffice/BffFlowIT.java` only where existing proxy/CSRF coverage does not establish the new path behavior.

**Interfaces:** Task 1 operations delegate to Task 3. Add boolean workspace projection fields `productRead`, `productWrite`, `catalogLookupRead` from actual scope/permissions; they are navigation hints, never ownership evidence. Retain `PageResponse`, `SlugSuggestionResponse`, `CurrentActor` and shared Problem Details.

- [ ] Implement validated query/body binding, scoped controllers and explicit security matchers; narrow existing broad Shop routes. Mutation actors always come from the verified principal.
- [ ] Add precise Product constraint/version and Category/Brand FK mappings. Match Product routes before generic Shop path classification; preserve logs/redaction and existing errors without building a new exception framework.
- [ ] Exercise real issued tokens with the existing resource-server integration harness: two Shops owned by the same Owner, a third Shop owned by someone else, a non-owning Platform Admin, and missing/wrong permissions/scope/audience. Verify Product IDs under the wrong Shop, list totals/search/suggestions, lookups and writes; current ownership is checked on each request.
- [ ] Prove a token with `shop:read` alone cannot read Product/lookup routes; `product:read` cannot mutate; Product permissions do not unlock Platform catalog writes; retained private/inactive references are not exposed through a global Product-ID shortcut.
- [ ] Verify payload validation and machine-readable 401/403/404/409, denied writes leave no data/audit, BFF token relay/CSRF rejects unsafe anonymous/forged requests, and Product conflicts never become Shop conflicts. Report fixture JWT tests separately from real-issued-token evidence.
- [ ] Run security/contract/Product ITs and applicable BFF tests, then commit.

## Task 5 — Generated client, routes and usable Product list/detail

**Files:** Generate `web/backoffice/src/shared/api/generated/**` using Orval; create `features/products/api/products.ts`, `model/productSearch.ts`, `pages/ProductListPage.tsx`, `pages/ProductDetailPage.tsx`, `locales/en.json`, `vi.json`, and `app/router/ProductRoutes.tsx`. Modify `app/router/router.tsx`, `app/i18n.ts`, `app/layout/components/PrimaryNavigation.tsx`, `features/shops/components/WorkspaceSwitcher.tsx` and shared locale navigation labels. Add `features/products/pages/ProductRouterFlow.test.tsx`.

**Interfaces:** Product routes use generated operation types and scoped keys `['products', sessionGeneration, subject, shopId, ...]`; editor/detail entry keys additionally include Product and entry identity. Reuse existing session reset/fencing rather than adding another global state system. Context comes from validated route/session, not a default Shop. New navigation reads Task 4 projection.

- [ ] Run `pnpm --dir web/backoffice generate:api`; never hand-edit generated files. Add feature query options only where they carry scoping/cancellation behavior.
- [ ] Add routes and Shop navigation while preserving discovery/Profile behavior and dirty switching. Verify the switcher recognizes every Product route and retains an off-page selected Shop label.
- [ ] Implement list/detail with the approved design atoms, URL filters, bounded pagination, audit, DRAFT and permission states; reserve no unimplemented actions. Reuse read-only picker presentation for list filters without confusing eligible assignment data with existing inactive associations: show a selected filter's label from loaded Product data when available, otherwise its UUID, and keep the ID filter usable if it is not in eligible results.
- [ ] Test route validation, deep links, list/filter/page/back navigation, detail not-found versus denied, read-only capability, loading/empty/error and late list/detail results after a Shop switch. Confirm exact-slug recovery queries remain Shop-scoped.
- [ ] Run focused frontend tests, lint/type build and commit.

## Task 6 — Product editor, lookup UX and safe recovery

**Files:** Create `features/products/pages/ProductCreatePage.tsx`, `ProductEditPage.tsx`, `components/ProductForm.tsx`, `CategoryPicker.tsx`, `BrandPicker.tsx`, `model/productDraft.ts`, and `features/products/components/ProductEditorFlow.test.tsx`; extend Product API/locales/routes from Task 5. Extract a feature recovery hook only if it keeps the form materially clearer; no generic editor framework.

**Interfaces:** Form owns normalized metadata drafts and explicit create/update intents; pickers use the generated lookup operations; errors and recovery use Task 4 codes. Guard every asynchronous result with the owning session/Shop/editor lifetime.

- [ ] Build the full-page form and paginated search pickers using existing atoms. Keep required markers, counter, clear Brand, current inactive labels, editable slug and its explicit suggestion action; no Optional label or speculative image preview.
- [ ] Preserve drafts and focus on field/slug errors. Prevent a slow suggestion from overwriting user input and prevent a background refetch from replacing a dirty draft.
- [ ] Implement dirty leave/back/switch cancellation, explicit conflict comparison/resubmit and read-only uncertain create/update reconciliation as specified above. No automatic mutation retry or implicit resubmit when authentication recovers.
- [ ] Test create→detail→edit, unchanged inactive associations, new ineligible selection rejection, late search pages/suggestions, slug collision, stale version and uncertain POST/PUT outcomes. Ensure failed recovery and empty candidate results preserve the draft and uncertainty.
- [ ] Test same-principal Shop A→B switching and session replacement during lookup, submit, conflict fetch and recovery: late callbacks must not change B, invalidate its caches, navigate or show A's success toast. Test cancelling the switch keeps A's draft intact.
- [ ] Verify EN/VI, keyboard picker selection, focus on submit errors and route transitions, both themes and mobile/tablet/desktop layout manually. Add focused behavior assertions, not styling snapshots or automated E2E infrastructure; then commit.

## Task 7 — Integrated verification and durable P3 handoff

**Files:** Create concise `docs/03-architecture/ecommerce-product.md`; modify affected sections of `docs/03-architecture/ecommerce-shop.md`, `README.md`, `services/ecommerce/README.md`, `services/identity/README.md`, `web/backoffice/README.md`, `web/backoffice/PRODUCT.md` and `docs/03-architecture/README.md` only for implemented boundaries. Keep DESIGN tokens unchanged; add no separate research report. Record shared P3 baseline here/by link, leaving later CR details undecided.

- [ ] Document Product ownership/slug uniqueness, lookup versus Platform permissions, assignment retention/concurrency, FK errors, API/UI entry points and rollout order; link canonical rules instead of duplicating them. Clarify SKU remains the sole sellable unit and #41 DRAFT Products require none.
- [ ] Deploy/migrate Identity and Ecommerce before the frontend; renew authorization for new claims. Verify existing P2 clients remain compatible and existing data survives. A rollback must not drop Products or remove reference guards blindly; roll back the application compatibly or restore a verified backup under an approved procedure.
- [ ] From repo root with Docker/PostgreSQL prerequisites, run `pwsh -File tooling/scripts/codegen-ecommerce.ps1` (Identity generation/package, Ecommerce generation and verify). Verify that affected ITs actually execute and report test counts; no skipped/commented new failures.
- [ ] Run Identity full verification using `services/identity/mvnw.cmd -B --no-transfer-progress -f services/identity/pom.xml verify`; BFF using `services/backoffice-bff/mvnw.cmd -B --no-transfer-progress -f services/backoffice-bff/pom.xml verify`. Reuse the existing Identity codegen/package prerequisite from the preceding script.
- [ ] Run `pnpm --dir web/backoffice generate:api`, check generated diff, then `pnpm --dir web/backoffice test`, `lint`, `format:check`, and `build`. On the final staged candidate, regeneration must introduce no drift. Use existing CI deterministic jOOQ checks; do not commit target output or change CI caching in this CR.
- [ ] Manually verify a real browser→BFF→Ecommerce journey with an Owner: PENDING Shop create/find/edit, Category/Brand choice, duplicate slug, dirty cancellation, conflict and safe recovery. Check a second same-Owner Shop and a foreign Owner, plus Platform Category/Brand in-use deletion. Distinguish this evidence from MSW and service tests.
- [ ] Review the complete PR diff against synchronized P3. Report actual checks, unavailable real-token/browser evidence, remaining risks and advisory quality findings; never equate mocks or compilation with integrated acceptance. Obtain owner acceptance and authorization before push/PR/merge.

## Owner review before implementation

The following are proposals requiring review of this plan, not prior approvals: 200-character name/slug and 4000-character description; required explicit create slug; full-page detail/create/edit; narrow `catalog-lookup:read` permission; text-only pickers; existing single-column sort contract; and local singleton/Brand row-lock assignment coordination. They preserve the approved Shop architecture and keep gallery/publication work in later CRs.

**Execution prerequisites:** owner review of this plan, including the proposed Product screen composition; check recorded P2.5 acceptance evidence and report any missing integration checks; separately authorized P3/develop synchronization with ancestry rechecked. Do not ask to approve already accepted P2.5 work again. No live provider operation, new infrastructure or issue-scope expansion is needed. Planning did not run application tests or claim implementation readiness.
