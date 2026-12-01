# CR #33 — Brand Management Backoffice

## Recommended scope and baseline

Implement the authenticated `/brands` list and one shared Create/Edit side drawer in the current Backoffice, backed by the merged #32 APIs. Reuse existing Category interaction conventions, shared controls, session/CSRF transport, Sonner notifications and upload-only Media capabilities. Keep Brand state and rules in `features/brands`; do not import Category internals or legacy Backoffice code.

- Request: https://github.com/XdpsX/ecommerce/issues/33 (no comments at inspection).
- Target: `phase/2-catalog-management`.
- Inspected working branch: `feat/33-brand-management-backoffice-draft`, clean; HEAD and local phase ref both `49d50fed9c5a9e833f046e3d7cdcb931a8231aa2`.
- Dependency #32 is merged via PR #34: https://github.com/XdpsX/ecommerce/pull/34. No dependency cherry-pick or branch mutation is needed for planning. Recheck phase head before implementation if it advances.
- Important scope correction: issue #33 says name/slug 200, but merged #32 deliberately implements **100**. Recommend name 1–100 Unicode code points after trim/NFC, slug max 100 ASCII characters, description max 4000; search q remains max 200. The issue explicitly directs using the actual merged contract. Do not expand the backend as part of this UI CR.
- Default state: INACTIVE + PRIVATE. Status and Visibility are independently editable, including PUBLIC while INACTIVE; effective visibility is ACTIVE AND PUBLIC. Explain this in localized field help. No Product cascade.

## Evidence and current gaps

Paths below are relative to repository root.

| Evidence | Current behavior / implication |
| --- | --- |
| `contracts/openapi/ecommerce.yaml` (`/brands`, `/brands/slug-suggestion`, `/brands/{id}`, Brand schemas) | Six operations already exist: list, create, suggest, detail, update, delete. List uses page/size/q/status/visibility/sortBy/sortDirection; default createdAt DESC with id ASC tie-breaker. PUT fully replaces writable metadata; PUT/DELETE require expectedVersion. |
| `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/web/BrandController.java` and `brand/application/service/BrandService.java` | Actual transport and validation agree with the contract. Create may omit slug for server generation. Update requires a valid explicit slug. Logo actions KEEP/REMOVE reject a supplied non-null asset ID; SET requires it. |
| `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/exception/BrandException.java`, `shared/error/GlobalExceptionHandler.java` | Current codes: BRAND_NOT_FOUND, BRAND_NAME_CONFLICT, BRAND_SLUG_CONFLICT, BRAND_VERSION_CONFLICT, BRAND_SLUG_SUGGESTION_UNAVAILABLE. No implemented BRAND_IN_USE path; Product reference protection belongs to P3. |
| `contracts/openapi/backoffice-bff.yaml` and `web/backoffice/src/shared/api/generated/` | Browser endpoints currently expose Category and Media, with Brand models already emitted from schema refs. Brand request functions and endpoint parameter models still need generation from added browser paths. |
| `services/backoffice-bff/src/main/java/com/ecommerce/backoffice/config/GatewayConfiguration.java` | Existing `/api/ecommerce/**` rewrite + TokenRelay covers Brands. No new Java route or broader Media allowlist is required. |
| `web/backoffice/src/app/router/{router,CategoryRoutes}.tsx`, `app/layout/components/PrimaryNavigation.tsx`, `app/i18n.ts` | No Brands route/navigation/namespace yet. Existing protected lazy routes and desktop/mobile navigation are the integration points. |
| `web/backoffice/src/features/categories/pages/CategoryListPage.tsx`, `model/categorySearch.ts`, `api/categories.ts` | Existing URL validation, applied filter drafts, server paging/sorting, out-of-range correction, table states, mutations and cache conventions are useful references. Hierarchy filters/tree queries do not belong in Brands. |
| `web/backoffice/src/features/categories/components/CategoryFormDialog.tsx`, `model/categoryDraft.ts` | Existing drawer, focus, navigation/logout discard guards, audit and version recovery patterns can be reused conceptually. Category currently disables Visibility while INACTIVE; do not carry this into Brand. Latest-field names alone are insufficient for reviewed resubmission; show actual base/latest/draft values. |
| `web/backoffice/src/features/categories/components/CategoryImage{Field,Thumbnail}.tsx`, `features/media/index.ts`, `features/media/hooks/useDirectUpload.ts` | Upload hook already verifies READY, cancels stale generations and supports uncertain-upload recovery. Image presentation is currently Category-owned/localized, so Brands should not deep-import it. |
| `web/backoffice/src/features/media/api/media.ts`, `contracts/openapi/media.yaml`, `services/media/README.md` | Existing private CATEGORY_THUMBNAIL (96px) and CATEGORY_PREVIEW (480px) variants are bounded transformations, usable by asset ID without a Category relationship. Reuse these wire values; no new Brand variants/backend migration is required. Upload needs media:upload; previews need media:read, independently of Brand permissions. |
| `web/backoffice/src/shared/api/client.ts`, `features/auth`, `shared/lib/navigationGuard.ts`, `app/providers/AppToaster.tsx` | Existing same-origin cookie/CSRF, session generation, cancellation, downstream-401 reconciliation, cache isolation and app notifications must remain the single transport/session path. No unsafe automatic replay. |
| `.github/workflows/backoffice-ci.yml` | CI checks frozen install, formatting, generation drift, lint, tests and build, including changes to the composed browser/Ecommerce schemas. |

## Ownership, contract and compatibility

- Data owner/producer: Ecommerce #32; consumer: Backoffice through BFF. Identity owns existing brand:read/write/delete permissions; Media owns assets and independent lifecycle.
- Add browser paths `/api/ecommerce/admin/brands`, `/api/ecommerce/admin/brands/slug-suggestion`, `/api/ecommerce/admin/brands/{id}`. Mirror all six actual operations, parameter bounds, shared schema refs, status responses and no-store semantics. Mark POST/PUT/DELETE as CSRF-protected and include BFF-specific CSRF/unavailable failures. Preserve literal-route precedence and unique operation IDs.
- Regenerate with Orval; never hand-edit generated functions/models. Include every emitted changed/new file and check repeat-generation content/path stability, including untracked generated files.
- UI uses server authorization; session currently exposes identity/profile, not a permission matrix. Show a localized forbidden state/action result on authoritative 403 without logging out. Do not parse JWTs or add Identity/session capabilities to pre-hide buttons.
- No database migration, new permission, dependency library, BFF executable change or event change is expected. Existing Category consumers must retain behavior.
- Deploy the #32 backend/migrations and obtain renewed permission tokens first; then deploy browser contract/client/UI. Media direct-upload production release gates remain independent.

## Ordered implementation

1. **Browser contract/client.** Add the three Brand paths and six operations to `contracts/openapi/backoffice-bff.yaml`, referencing Ecommerce schemas rather than duplicating them. Generate `web/backoffice/src/shared/api/generated/**`; inspect URLs, query/body types, logo union and expectedVersion requirements.
2. **Brand models and server-state policy.** Add `features/brands/model/brandSearch.ts`, `brandDraft.ts` and `api/brands.ts`. Validate URL inputs (page >= 0, size 1–100, q <= 200, enum allowlists), default page 0/size 20/createdAt desc. Use query keys containing all applied inputs; cancellable list/detail reads; explicit Brand-only invalidation. Pure draft transformations implement create and PUT logo semantics without asset IDs for KEEP/REMOVE. Count normalized name code points rather than relying on HTML UTF-16 maxLength alone. Let server uniqueness/normalization remain authoritative.
3. **Minimal Media UI reuse.** Extract only the existing reusable image field/thumbnail behavior into Media-owned components exposed through `features/media/index.ts`; supply feature copy/accessible IDs via props or a Media-owned locale namespace registered centrally. Retain thin Category wrappers as needed to preserve its existing text and behavior. Brand composes the same upload/preview workflow with logo copy and icon placeholders. Do not extract a generic CRUD framework, refactor Category forms/tree, or put feature-aware Media API calls into shared presentation primitives. Reuse existing bounded profile wire names. Preserve Category regression coverage around this extraction.
4. **Route/list/navigation.** Add `app/router/BrandRoutes.tsx`, `/brands` registration, a direct Brands navigation link (no Structure tab/group), and `features/brands/pages/BrandListPage.tsx`. Reuse native responsive table and shared SearchInput/SelectField/Button patterns; no new table library is needed. Columns: logo/placeholder, name+slug, status, visibility, updated timestamp and row actions. Support server name/updatedAt header sorting and backend default ordering. Applied search/filter/sort resets page 0; back/forward restores applied filters; invalid/out-of-range page is replaced with the last valid page. Distinguish empty/no-results/loading/error/403 and isolate logo failures from rows. Open edits from fresh detail data, not a stale list row; late detail responses cannot reopen a superseded editor. On save/delete, invalidate Brand list/detail and correct page after refetch; delete removes stale detail. Success uses existing app Sonner toaster.
5. **Create/Edit drawer.** Add `features/brands/components/BrandFormDialog.tsx`, separate coherent form/navigation hooks only where useful. Match Category desktop/mobile bounded dialog, scrollable body, persistent actions, focus trap/return focus, Escape and discard confirmation across close/backdrop/SPA/history/unload/logout. Include name, editable slug, description, logo, status, visibility and read-only audit on edit. Debounce/cancel create slug suggestions, fence by draft/name generation and manual edits; rename in edit keeps stored slug. A failed suggestion leaves manual input available and does not make a non-reserving suggestion authoritative. Create may omit an empty slug for backend generation; edit requires a valid explicit slug. Audit uses current verified displayName only for matching subject, otherwise localized Unknown; timestamps use current locale. Disable duplicate submits while pending; pending exit does not imply request rollback. Never persist drafts, actor UUID labels or expiring Media URLs in local storage.
6. **Safe errors/conflict/delete.** Add `BrandDeleteDialog.tsx` and localized Brand error mapping. Keep inline field/form errors for validation, name/slug conflicts and permission failures; focus the first actionable error. Preserve draft on 403/conflict. On version conflict, fetch latest separately without replacing draft or changing its baseline version automatically; show changed values (base/latest/draft, including logo intent). Offer explicit discard-and-load-latest or reviewed resubmission using that displayed version; another conflict repeats the review. Delete confirmation captures the displayed version; a conflict refreshes the displayed record and requires a new confirmation. 404 displays removal and refreshes affected data without claiming this request deleted it. Pending/network/server outcomes may be uncertain: preserve draft, show uncertainty, offer explicit read-only reconciliation; never automatically resend POST/PUT/DELETE or treat abort as rollback. Reads can show current state, but cannot prove a timed-out create failed; explain duplicate risk before an explicit new attempt. Do not add idempotency APIs in this CR. Include a fixture-only future resource-in-use branch (e.g. BRAND_IN_USE), clearly identified as not emitted/guaranteed by #32; unknown 409s still get a safe localized fallback. Never cascade or call Media delete.
7. **Locales/docs/verification.** Add Brand EN/VI namespace, navigation strings and narrowly scoped Media shared copy if extracted. Update `web/backoffice/README.md` for routes, fields, independent visibility, shared Media entry points and conflict workflow; update BFF README browser-contract description if needed. Keep current service ownership/release-gate links. No ADR or phase-status duplication is needed.

## Meaningful tests and commands

Colocate focused Vitest/RTL/MSW tests with Brands, with shared mock fixtures only when reusable:

- URL/query behavior: defaults/invalid input, search by name/slug, AND filters, sort/pagination, Search/Enter, page reset, history navigation, last-page deletion correction; loading/empty/error/403 states and placeholder isolation.
- Drawer payload/validation: normalized-name 100/101 code-point boundaries (including supplementary/decomposed Unicode), ASCII slug 100/101 and pattern, description boundary, defaults, independent INACTIVE+PUBLIC, rename keeps slug, clear description, correct expectedVersion and KEEP/SET/REMOVE body omission rules.
- Slug races: delayed prior-name or manually superseded responses cannot overwrite; unavailable/exhausted suggestion remains recoverable; explicit manual slug and save-time conflicts.
- CRUD/error flows: success toaster + list/detail invalidation, double-submit protection, machine-code field mapping, preserved draft on 403/version conflict, visible latest values + explicit reviewed resubmission, second conflict, 404, future in-use fixture, uncertain create/update/delete with no automatic replay or false success.
- Logo: only independently verified READY mediaId reaches SET; current/new preview, replace/remove/keep; unavailable Media or missing permission permits metadata save; after failed upload the user can explicitly clear it and continue. Cover cancel/resume, stale ready/preview responses, old editor/unmounted state and session changes. Assert no multipart/library/Media-delete calls. Preserve Category image behavior after scoped extraction.
- Navigation/accessibility: keyboard/focus, dialog close/escape, discard acceptance/cancel across route/back/logout, pending/upload/recovery guards, EN/VI copy, session-unavailable recovery and 401 reconciliation without a blank screen. Old-session responses must not refill another user's state/cache/toasts.

From `web/backoffice`, implementation verification:

```text
corepack pnpm install --frozen-lockfile
corepack pnpm generate:api
corepack pnpm generate:api  (repeat; compare all generated paths/content)
corepack pnpm format:check
corepack pnpm lint
corepack pnpm test
corepack pnpm build
```

Inspect full diff/untracked output and run `git diff --check`. Validate changed local Markdown links. Backend suites need not be rerun solely for frontend/browser-contract additions; if implementation finds a real routing/security change, reassess scope first and run the affected BFF suite with its documented Identity-package prerequisite. Existing BFF IT uses a test downstream and is not proof of real Brand integration.

Manually verify real browser → BFF → Identity/Ecommerce: renewed permissions, list/filter/CRUD, two-editor conflict, 401 versus 403, logout/account switch, responsive drawer/table and keyboard behavior. Verify actual provider upload/READY and preview only when configured/release prerequisites permit; otherwise report it unexecuted, with mocked coverage identified separately. Product in-use remains fixture-only until P3. Formal E2E belongs in the separate repository.

## Risks, assumptions and open decisions

- Adopt merged name/slug limit 100; changing it to 200 would require a separate approved backend/DB/contract expansion. No remaining blocking API decision if this plan is approved as written.
- Scoped Media UI extraction is the main regression risk; retain existing Category semantics/tests. Existing profile names are technical compatibility values; renaming them is an optional future Media contract change, not required here.
- Status/Visibility independence is explicit for Brand, even though Category disables its Visibility field. Avoid copying that UX rule.
- No current product-reference protection/in-use producer; do not present fixture handling as actual safety enforcement.
- Full metadata PUT can overwrite latest fields after reviewed resubmission; show concrete differences and require explicit intent. No silent version rebasing.
- Request timeout/cancellation cannot establish write failure. Keep reconciliation/user intent explicit; server idempotency would be a separate contract change.
- Signed Media links are short-lived bearer capabilities; keep them in bounded transient state only, with bounded refresh/fallback and no logging.
- This pass performs source/contract/history inspection only. No application checks, generators, formatter, service startup, backend mutation or provider operation ran. Only this ignored local plan artifact is written; no application source or Git state is changed.
