# Phase 6.6 — Backoffice feature adoption

**Goal:** Bring existing Backoffice business screens into the owner-approved visual language, using the accepted 6.5 foundation without changing business behavior.

**Status:** Implementation is present for Brand, Category, Variant Option/Value, Platform Shop and Home/integration. The full frontend checks passed on 2026-12-12: 200 tests/41 files, lint, build, format, API generation with no generated-client diff, and scoped whitespace. Targeted Brand Chrome checks are recorded below. Remaining acceptance: full EN/VI x Light/Dark responsive browser review of Category/Variant/Shop/Home, native zoom/text resize, screen-reader review, real BFF/Media journeys and owner acceptance of the complete feature set. No commit or push.

**Authority:** [Master sequence](2026-12-07-phase-6-master.md), [accepted foundation](2026-12-11-phase-6-5-frontend-foundation.md), [frontend conventions](../../06-development/frontend.md), [clean-code decisions](../../06-development/clean-code-decisions.md), [testing policy](../../06-development/testing.md), [Backoffice PRODUCT](../../../web/backoffice/PRODUCT.md), [DESIGN](../../../web/backoffice/DESIGN.md) and the retained [prototype](../../refactoring/prototype/index.html). Existing source and generated browser contracts define actual workflows; prototype interactions do not replace them.

**Workflow:** Superpowers for execution and review, Impeccable for feature design analysis/refinement/critique, Ponytail for necessity and reuse. Superpowers/Impeccable are currently absent from the available skill catalog/cache; recheck before execution and disclose any continued use of the repository's direct-inspection fallback. Do not install tooling automatically or claim a workflow ran when unavailable. Confirm workspace/worktree choice before application edits and preserve the dirty tree.

## Scope and sequence

| Unit | Screens and behavior retained | Design gate |
| --- | --- | --- |
| 6.6.1 Brand pilot | List/filter/sort/page, create/edit/logo, delete, conflict and uncertain-save recovery | Apply the approved Brand prototype; review the resulting functional implementation before wider adoption |
| 6.6.2 Category | List/editor/image/parent picker, Structure draft/move/reorder/batch save | Review List/Structure and hierarchy-specific composition before implementation |
| 6.6.3 Variant Option/Value | Option list/detail, create/edit options and values, value ordering and recovery | Review detail/value/order composition before implementation |
| 6.6.4 Platform Shop | Registry, create/edit, Identity owner picker, explicit activation and recovery | Review registry/editor/picker/activation composition before implementation |
| 6.6.5 Home and integration | Existing greeting, route errors/loading/denied feedback and remaining affected surfaces | Review restrained compositions; no invented metrics or capabilities |

This is the implementation plan for the whole of 6.6, not just Brand. Review all composition proposals below together before implementing the remaining units; no separate planning round is required for each feature when this complete scope is approved. Execute inline and sequentially, one reviewed feature at a time. Keep the implementation review checkpoint between units; return for a design decision only if source discovery requires a material deviation from the approved plan. Brand acceptance alone does not approve these unprototyped compositions. Keep feature-specific policy within its feature and share only demonstrated business-independent behavior.

## Composition proposal for the full feature set

These are proposed compositions for owner review, derived from the current screens and approved Brand visual language. They are not claims that new screens were prototyped or accepted. Preserve existing operations and page routes; no new data/API capability is implied.

| Composition | Desktop/tablet arrangement | Mobile and interaction treatment |
| --- | --- | --- |
| Category List | Page breadcrumb/title and create action, followed by the existing labeled filters, results table, audit information and pagination. Retain the Structure destination in navigation and existing page links. | Stack filters and actions without document overflow; keep table scrolling local and audit/actions reachable. Preserve draft/applied search and Back/Forward. |
| Category editor | Brand-style 600px right editor with metadata, parent selection, existing image workflow and audit/recovery sections. Parent search remains its existing picker; status/visibility help stays contextual. | Full-width through 760px, internally scrolling body and persistent header/footer. Keep nested picker/help inside the modal layer, protect dirty navigation and retain photo/upload recovery. |
| Category Structure | Page heading and link to List; a wrapping toolbar shows revision, projection and existing edit/refresh or Save/Cancel controls. Below it, one bordered hierarchical working surface contains expanders, names, visibility/state and contextual move/order/delete controls. | Retain indentation and expand/collapse context; constrain horizontal scrolling to the hierarchy region if needed. Wrap actions, keep Move/Up/Down keyboard alternatives and existing move/discard dialogs. No second tree preview, new drag library or new auto-save mode. |
| Variant Option List | Existing list/filter/pagination composition using the shared table language. Code/name/status and available audit information remain recognizable; create uses its existing modal form. | Stack filters, retain table-region scrolling and accessible row actions. Preserve the route back to the same applied list state. |
| Variant Option Detail/Values | Keep the current detail page: back link, heading/code/status/audit, metadata section, then value list and ordering section. Existing inline metadata/value editors remain within those sections; place conflict and uncertain-write review next to the operation they affect. | Stack the same sections; keep edit/save/cancel and reorder controls reachable. Preserve value context and keyboard ordering. Do not convert every inline editor into a drawer or create a second metadata copy. |
| Platform Shop registry | Existing filters and table, exposing lifecycle/visibility and audit context. Keep Edit and Activate distinct; keep activation confirmation/reconciliation near the selected record. | Table-region scrolling and wrapped filters/actions. A user must still explicitly confirm activation; never merge it into Save or a status select. |
| Shop editor/owner picker | 600px right editor with the existing owner search/selection on create, then name/slug/description and existing visibility controls. Ownership on edit stays immutable; retain lifecycle/currency context and operation-specific recovery. | Full-width through 760px, independently scrolling content and persistent actions. Owner search/results/detail/eligibility feedback stay within the editor; no standalone account page or workspace selector. |
| Home and common route states | Keep the existing greeting/content with the shared title, surface and spacing roles. Route errors, loading and denied states use localized feedback and the existing recovery actions. | Simple single-column content and reachable retry/navigation actions. No dashboard metrics, charts or placeholder business cards. |

Across all compositions: use the accepted semantic tokens and type scale; preserve independent status/visibility where applicable and feature-specific lifecycle values. Red required markers, inline field errors, code-point-consistent counters and focus/hover/click help use the existing controls. Keep available actor IDs rather than inventing historical names or adding per-row account lookups. Borders distinguish necessary controls from structural separators.

## Boundaries

- EN/VI, Light/Dark and desktop-first responsive behavior throughout. Retain the prototype as a visual reference; do not rebuild or silently redesign it.
- No backend, API schema, database migration, dependency/lockfile, permission or business-rule changes. Do not add multi-column sorting, global function search, bulk actions, KPIs, Owner workspace or Shop switching.
- Identity login and coordinated BFF authentication UX remain 6.7. Preserve existing login/retry/logout/return-path behavior; report a cross-service dependency instead of patching one side here.
- Existing controls, generated Orval client, shared transport, Query/Router/i18next and Media capabilities remain the foundations. No generic CRUD/editor/base form framework, API wrapper per method or mandatory component per visual fragment.
- Existing filters and sort remain API-compatible, including feature-specific defaults. Do not infer new behavior from the prototype's sample data, disabled destinations or review-state selector.

## Task 0 — Carry forward approved colors and open 6.5 checks

**Files:** `web/backoffice/src/index.css`, existing shared controls, affected feature controls, `web/backoffice/DESIGN.md`.

- [x] Confirm the baseline and preserve existing changes. Brand baseline passed (4 files/20 tests); latest full evidence is 190 tests/40 files, lint/build and scoped whitespace passing. Full Prettier initially flagged only `DESIGN.md`; fixed with the installed formatter without changing design values.
- [ ] Preserve `--input: #858B96` in Light and `#777F8B` in Dark: both are already implemented and owner-approved. Audit feature inputs/selects/textareas, secondary/Clear buttons and their focus/error/hover states for actual use of the necessary control-boundary role. Fix remaining mismatches during each feature slice; do not replace structural separators with the stronger border.
- [ ] Keep quiet separators at their approved values. Measure actual adjacent colors, including surfaces and overlays, rather than assuming one token guarantees all states. Preserve the corrected primary hover, typography and long-account behavior from 6.5.
- [x] Resolve the existing DESIGN.md formatting issue using the installed formatter without changing approved design rules. This is documentation cleanup, not a redesign or dependency update.
- [ ] Track the outstanding native zoom/text-resize, relevant screen-reader and real BFF session checks as acceptance requirements. Run them in the affected feature journey where available; unavailable evidence remains open and is not waived by visual approval.

## Task 1 — Brand functional pilot

**Source:** `src/features/brands/pages/BrandListPage.tsx`, `components/BrandFormDialog.tsx`, `components/BrandDeleteDialog.tsx`, `model/brandDraft.ts`, `model/brandSearch.ts`, `api/brands.ts`, feature locales and colocated tests. Paths below are relative to `web/backoffice`.

- [x] Trace list URL/draft/applied state, editor initialization/reset, mutation/cache handling, version conflicts, uncertain results and real logo upload/recovery before editing. Retain session/generation guards and permission states.
- [x] Apply approved filter spacing, visible labels, outlined Clear, table density/scrolling and matching pencil/trash actions with record-specific localized accessible names. Show updating actor/date using existing response fields. Do not invent account names or add per-row Identity lookup calls; use available identifiers when no display name exists.
- [x] Adopt the right-side editor composition: 600px desktop width and full width at viewport widths up to 760px, scrolling body and persistent heading/actions. Keep contextual help inside the native dialog using the existing Base UI popup primitive and viewport collision handling. Preserve native modal semantics, focus restoration and existing portals. Do not replace working dialog behavior solely to match a component name.
- [x] Use red required markers, contextual question-mark help for independent Status/Visibility that opens on hover, click and keyboard focus, and a live description character count consistent with the backend's 4,000 Unicode code-point limit. Do not use UTF-16 `maxLength`; cap input/paste by code point. Remove redundant Optional text without changing optionality. Create slug remains optional; edit slug remains required. Preserve suggestion/manual override behavior and exact defaults.
- [x] Clean backdrop/Escape closes; dirty close/navigation uses the existing discard protection; a pointer gesture starting inside must not dismiss. Help/Select Escape dismisses the inner popup before the editor. Preserve pending/uncertain-write restrictions and upload cancellation/recovery.
- [x] Use RHF/Zod where they simplify ownership of ordinary form values, validation and submit state. If adopting them here, replace the former parallel state/validation rather than keeping two sources of truth. Keep server authority, feature transformations, comparison baselines, upload and recovery responsibilities explicit; avoid a form rewrite justified only by size.
- [x] Keep applied URL state owned by Router and draft filters local. Remove manual `popstate` synchronization only after proving Back/Forward, reset, preserved editor navigation and draft/applied behavior. Keep Query as server-state owner; narrow invalidation only when equivalent behavior is verified.
- [ ] Verify through existing Brand draft/search, form/delete, Media and navigation/session tests, adding only regressions for changed interactions. Manually review the functional Brand screen in both themes/languages and responsive layouts. Stop for owner review before copying the pilot to Category. **Automated checks passed; full manual matrix and owner acceptance remain open.**

**Pilot handoff (2026-12-12):** Final review found no remaining concrete finding. Full verification passed 196 tests/41 files, lint, build, formatting and source whitespace. Targeted Chrome checks confirmed Tab opens help without moving trigger focus, pointer exit preserves focused help, Escape closes help before the editor, tooltip escapes clipping, the editor fills 700px mobile width, and descriptions accept 3000 emoji and cap at 4000 code points. This does not certify a full screen-reader or real BFF/Media journey. The remaining features below are planned together but have not been implemented; owner acceptance of Brand and the remaining design proposals is still required.

## Task 2 — Category List and Structure

**Source:** `src/features/categories/pages/{CategoryListPage,CategoryStructurePage}.tsx`, `components/*`, `model/{categoryDraft,categorySearch,structureDraft,categoryTree}.ts`, `api/categories.ts`, `hooks/useCategoryParentSearch.ts`, locales and existing tests.

- [x] Use the Category compositions in the joint review above. Keep List/Structure as distinct real destinations under the expandable Categories navigation; resolve any concrete review comments before implementation.
- [x] Apply the reviewed list/editor treatment while retaining parent search, image selection/upload/recovery, slug rules, status/visibility/effective visibility and audit fields. Adapt Brand's visual pattern without copying Brand-specific limits or rules.
- [x] Preserve Structure projections ALL/EFFECTIVELY_VISIBLE, hidden sibling positions, hierarchy context, cycle/depth restrictions, keyboard alternatives to pointer actions, local dirty draft and explicit batch save/cancel. Do not turn the batch workflow into immediate per-row writes.
- [x] Retain expected versions/structure revision, conflict feedback, stale-data comparison, atomicity expectations and failed/uncertain-save handling. Navigation or session changes must not apply a late callback to another draft.
- [x] Review source responsibility before extracting: keep tree transformations in existing feature models and parent search in its focused hook. No generic tree engine or cross-feature editor controller.
- [x] Run relevant Category structure/form/delete/image/parent-search/navigation/mutation feedback tests and review the implemented unit before proceeding. **All current feature tests pass; manual browser review remains open below.**

**Implementation order and completion cases:**

 1. [x] Apply the list/filter/audit/actions treatment in `CategoryListPage.tsx`, retaining `categorySearch.ts` defaults and existing hierarchy filters. Verify filtered-empty versus truly-empty results, applied URL state and refresh/error/denied behavior.
 2. [x] Adapt `CategoryFormDialog.tsx`, `CategoryParentPicker.tsx` and `CategoryImageField.tsx`; reuse the corrected Brand popup/counter/dismissal mechanics where appropriate, without importing Brand-private types or policies. Retain parent-search cancellation and create/edit/reset behavior. Exercise stale parent results, incompatible/invalid parent choices, image dependency failures and dirty backdrop/Escape/navigation.
 3. [x] Refine `CategoryStructurePage.tsx` and `CategoryTreeRows.tsx` without changing draft algorithms. Keep `categoryTree.ts` and `structureDraft.ts` as the transformation owners. Verify expand/collapse, all/effectively-visible projections, hidden sibling slots, move/reorder, Save/Cancel, stale revision and rejected batch behavior. No partial mutation may be presented as a successful batch save.
 4. [x] Run existing `CategoryStructurePage`, `CategoryFormDialog`, `CategoryDeleteDialog`, `CategoryFormNavigation`, `CategoryImageField`, `CategoryImageThumbnail`, `CategoryMutationFeedback`, `useCategoryParentSearch` and tree/draft tests. Add focused regressions only where changed behavior is not covered. **The full suite passes; browser review of List, editor, picker and Structure remains open.**

## Task 3 — Variant Option and Value

**Source:** `src/features/variant-options/pages/{VariantOptionListPage,VariantOptionDetailPage}.tsx`, `model/{variantOptionDraft,variantOptionSearch,variantValueOrder}.ts`, `api/variantOptions.ts`, locales and colocated tests.

- [x] Use the list/detail/value compositions in the joint review above. Resolve concrete review comments before coding, keeping option context and the existing order workflow.
- [x] Preserve immutable codes, creation-only code suggestion/allocation and omitted-versus-explicit code behavior. Do not add slug/visibility controls or copy Brand validation into Option/Value forms.
- [x] Preserve per-option expected versions, no-op behavior, value ordering, conflicts, uncertain mutation reconciliation and explicit retry. Pending and read-only states must remain actionable and localized where appropriate.
- [x] Separate form, ordering and recovery responsibilities only where it clarifies real behavior; reuse current draft/order models and feature API. Keep the option route/search context and session fencing intact.
- [x] Retain list/detail/router-flow and draft/order tests. **Full suite passed; interactive browser focus/keyboard review remains open below.**

**Implementation order and completion cases:**

 1. [x] Refine `VariantOptionListPage.tsx` and its create dialog: visible filters, code/name/status, audit and localized actions. Preserve `variantOptionSearch.ts`, API sorting/defaults, empty/error/denied feedback and list return state.
 2. [x] Refine the existing metadata and value-edit sections of `VariantOptionDetailPage.tsx`. Keep `variantOptionDraft.ts`, `variantValueOrder.ts` and the feature API as behavior owners. Extract a feature component/hook only for a coherent editing/order/recovery responsibility; no split based solely on line count and no generic aggregate editor.
 3. [x] Verify create with omitted versus explicit code, immutable code display after creation, metadata editing, add/edit value, save-and-add-another, canceled edits and ordering. Cover stale aggregate version and ambiguous-result reconciliation without an automatic retry. Preserve explicit rebuild/review/current-record actions already implemented.
 4. [x] Retain `VariantOptionListPage`, `VariantOptionDetailPage`, `VariantOptionRouterFlow` and draft/search/value-order tests. **Full suite passed; browser review of keyboard ordering, dirty navigation, narrow lists, errors and focus announcements remains open.**

## Task 4 — Platform Shop registry

**Source:** `src/features/shops/pages/ShopListPage.tsx`, `components/ShopEditorDialog.tsx`, `model/{shopDraft,shopSearch}.ts`, `api/shops.ts`, locales and existing owner-picker/editor/activation recovery tests.

- [x] Use the registry/editor/owner-picker/activation compositions in the joint review above. Resolve concrete review comments before coding. Keep Platform scope; no Owner workspace or context switcher.
- [x] Apply list/filter/audit and editor patterns while preserving VND, PENDING/ACTIVE lifecycle, visibility, immutable ownership and slug/manual-edit semantics. Status is not interchangeable with Brand's ACTIVE/INACTIVE control.
- [x] Keep Identity owner eligibility feedback, picker search/detail failures and unavailable states. Existing read calls remain through the BFF; do not expose tokens or add a standalone account-management screen.
- [x] Keep activation a separate explicit action with confirmation and its own pending/conflict/uncertain-result recovery. A failed/ambiguous response is not proof of rollback and must not trigger an automatic repeated write.
- [x] Retain owner-picker, editor recovery, activation recovery and draft tests, including stale callbacks/session changes. **Full suite passed; browser review of the registry/editor/picker/activation and late session changes remains open.**

**Implementation order and completion cases:**

 1. [x] Refine `ShopListPage.tsx` and existing table/filter/audit cells. Preserve `shopSearch.ts`, query keys and applied URL behavior; do not replace PENDING/ACTIVE with a shared catalog status control.
 2. [x] Adapt `ShopEditorDialog.tsx` to the reviewed drawer composition, preserving `shopDraft.ts` and `api/shops.ts`. Verify create owner search, selection/detail eligibility, canceled/late searches, owner-dependency 401/403/unavailable feedback, edit with immutable owner, slug conflict, no-op save and stale-version comparison.
 3. [x] Keep activation controls and recovery in the existing Shop page workflow. Verify confirm/cancel, pending lockout, state/version conflict, ambiguous activation response, read-only reconciliation and explicit next action. Do not invent eligibility rules or accept an outdated picker result as a current server guarantee.
 4. [x] Retain `ShopOwnerPicker`, `ShopEditorRecovery`, `ShopActivationRecovery` and `shopDraft` tests; add a focused routed list/editor regression if changed route or filter behavior lacks coverage. **Full suite passed; browser review of the registry/editor/owner picker/activation remains open.**

## Task 5 — Home, integration and acceptance

**Source:** `src/features/home/pages/HomePage.tsx`, `src/app/router/RouteStates.tsx`, the existing feature state sections/locales, and necessary shell integration only. Use the Home/common-state proposal in the joint design review; no additional Home design-planning phase is required once approved.

- [x] Review and refine `src/features/home/pages/HomePage.tsx` and remaining existing loading/error/denied states to fit the shared visual language. Keep the existing greeting/content; no fictional metrics, data or destinations.
- [x] Verify page-level breadcrumbs/titles, menu active states and long localized text across real routes, including Variant detail and Category Structure. Make only necessary shell integration changes; do not introduce a routing registry for cosmetic reuse.
- [x] Recheck modified shared atoms against all feature consumers, especially nested help/Select/editor portals, table action reachability, actor/date formatting and disabled/read-only state. **Native zoom/text resize remains open under the manual acceptance matrix.**
- [x] Run the full existing frontend checks after the final shared change, matching CI:

```powershell
corepack pnpm format:check
corepack pnpm lint
corepack pnpm test
corepack pnpm build
corepack pnpm generate:api
git diff --exit-code -- src/shared/api/generated
```

- [x] Check scoped whitespace, unchanged dependencies/contracts/migrations and final diff. Never hand-edit generated files; investigate unexpected generated differences before accepting them. No automatic full Sonar scan or finding-status changes; use available read-only findings as advisory.
- [ ] Manual matrix for each affected composition: EN/VI x Light/Dark, narrow/mobile/tablet/desktop (representative 360/760/1024/1440px and relevant edges), long values, keyboard-only, popup dismissal/focus, table-region scrolling, pending/error/empty/denied and actual recovery states. Show result announcements and preserve focus after sorting/paging/language changes. No automated visual/E2E suite or exhaustive styling tests.
- [x] Use existing MSW and behavior tests for repeatable UI checks; preserve session/API cancellation, dirty-navigation, Media lifecycle and late-response protections. **Mocked behavior tests pass; real BFF/Ecommerce/Identity/Media journeys remain open.**
- [x] Record outcomes, unavailable checks and unresolved decisions in progress; keep durable product/design rules canonical rather than copying them into every feature. Owner reviews each slice and the final feature set. Completing 6.6 does not complete Phase 6: supporting-service/auth work remains 6.7 and final cleanup/integration remains 6.8.

**Whole-phase handoff:** All five units must be implemented and independently reviewed, with the shared color/control audit complete across their consumers. The final frontend checks and codegen reproducibility must pass on the resulting tree; unexecuted AT, zoom or real-service verification stays explicitly pending. Carry forward only named residual work, not an implicit assumption that Brand test results cover Category, Variant Option or Shop. Obtain owner acceptance of the completed 6.6 feature set before marking this phase complete.

**Implementation handoff (2026-12-12):** The current source implements the five feature units and retains their existing state, API, version/recovery, ownership and route behavior. The full CI-matching frontend commands passed with the locally installed pnpm 12.9.1 (the pinned Corepack binary could not be downloaded because registry access is unavailable). Format, lint, all 200 tests/41 files, build, Orval generation, generated-client no-diff and scoped whitespace passed. Review fixes also portal Category help and Shop visibility inside their native dialogs, use the shared Unicode code-point counter/limit for Brand, Category and Shop descriptions, and anchor DataTable's screen-reader-only content inside its horizontal scroll region. Do not claim final 6.6 acceptance yet: broad cross-feature browser matrix, native zoom/text resizing, screen-reader checks, real BFF/Ecommerce/Identity/Media journeys and owner acceptance remain open. No dependencies, generated API artifacts, backend contracts, migrations, commit or push changed.
