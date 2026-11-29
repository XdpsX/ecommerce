# Issue #24 — Category Management UI implementation plan

Status: architecture and implementation scope approved with the mandatory revisions below. Ready for `$cr-implement`; this revision changes the plan only, not application code.
Issue: https://github.com/XdpsX/ecommerce/issues/24
Inspected: 2026-11-14. Target: `phase/2-catalog-management`.

## Recommended scope

Deliver Category List and Structure screens, a shared create/edit drawer, explicit move/reorder/delete interactions, and an upload-only Category image field integrated after the core Category workflows. Reuse the BFF session, CSRF transport, generated clients, TanStack Query, i18n and existing Base UI theme. Add only the backend/BFF contract support needed by these screens. No Media Library, attachment tracking, Product implementation, OAuth refresh redesign or general backend refactor.

The backend from #23 is available. This is not exclusively a frontend change: browser Media routing/scopes are missing, configurable maximum depth is not exposed, and arbitrary list sorting has no API support. The minimal backend/BFF extensions below are approved. Implement Category metadata and hierarchy flows first; neither Media availability nor its independent production release gate blocks those workflows.

## Branch and investigation evidence

- Working branch: `feat/24-category-management-backoffice-draft`, HEAD `9c764fc86495f0e085409d32535e4256b66c9a94` (`docs: add issue 24 plan`). Working tree was clean before this revision. That commit adds only `.temps/24-plan.md`; no Issue #24 application implementation exists yet.
- Local and remote-tracking target `phase/2-catalog-management`: `4aea4982796763ec1a0acb55709aeca02ad3d849` (PR #25 merge). `git rev-list --left-right --count origin/phase/2-catalog-management...HEAD`: `0 1` (target-only 0, working-only 1).
- Live read-only `git ls-remote` confirmed both target and draft remote SHAs above. Draft matches its remote and includes the target; no synchronization is needed. No fetch, sync, branch creation, checkout, commit or push performed.
- This revision is the only intended working-tree change. Keep this plan at the explicitly requested `.temps/24-plan.md`; do not update/delete other plan copies or commit this temporary artifact.
- Earlier issue inspection found it open with no comments or assigned milestone; issue metadata was not re-fetched for this file-only revision. User approvals below supersede earlier proposal alternatives. Do not change GitHub tracking.
- No nested AGENTS.md found under the affected frontend or BFF directories. Read root instructions, engineering/workflow/testing/code-organization guides and Backoffice, BFF, Ecommerce, Media and relevant Identity README sections.

| Source | Current behavior and implication |
| --- | --- |
| `contracts/openapi/ecommerce.yaml`; `services/ecommerce/.../category/adapter/web/CategoryController.java` | CRUD, flat complete structure, slug suggestion, move, reorder. Update uses entity version; delete uses entity version plus structure revision; move uses both; reorder uses structure revision. Create has no client revision. |
| `services/ecommerce/.../category/adapter/persistence/JpaCategoryPersistence.java:40` | Server list has filters/page/size but fixed `createdAt DESC, id ASC`; no sort parameter. Never sort only the current page as though it were the full result. |
| `services/ecommerce/.../category/application/service/CategoryService.java:174`; `:474` | Move appends to destination; no position field. Snapshot contains revision/categories, not configured max depth. |
| `web/backoffice/src/app/router/router.tsx`; `app/layout/components/PrimaryNavigation.tsx` | Only Dashboard/Login routes/navigation. No Category feature. |
| `web/backoffice/orval.config.ts`; `shared/api/client.ts` | Orval consumes only browser BFF contract. Mutator rejects cross-origin destinations, handles CSRF, cancellation and session generations. Do not use it for provider upload. |
| `services/backoffice-bff/.../config/{GatewayConfiguration,BffSecurityConfiguration}.java`; `application.yaml` | Only `/api/ecommerce/**` is relayed/authenticated; requested scopes are `openid,profile,ecommerce.api`. Media is not reachable through BFF. |
| `services/backoffice-bff/.../session/adapter/web/SessionController.java`; frontend `features/auth/session.ts` | Session exposes only subject; no permissions or actor-name lookup. Never infer access from roles or inspect JWT in browser. |
| `contracts/openapi/media.yaml`; `services/media/README.md` | Intent create/complete/status, metadata and private download-link exist; no asset-list/search API or FE upload implementation. Direct upload disabled by default, release checks outstanding. |
| Identity `authorization/adapter/oauth2/token/AccessTokenCustomizer.java:40`; Identity README | Both API scopes produce the appropriate audiences and audience-filtered permissions. Existing explicit `add-media-scope` CLI updates a registered client; existing sessions/tokens must be renewed. No new grant model required. |
| `docs/03-architecture/{ecommerce-category,media-service,media-direct-upload-security-operations}.md` | Independent image references. Missing assets get placeholders; READY does not imply attachment. Direct metadata residuals accepted, APNG excluded, replay/fanout controls remain required. |
| `.github/workflows/backoffice-ci.yml` | CI regenerates browser client and checks drift; currently does not trigger on Ecommerce/Media contract paths. Extend filters when these become generator inputs. |

Paths containing `...` above abbreviate the existing Java namespace, not proposed new directories.

## Approved decisions

1. **Sorting:** server `sortBy=createdAt|updatedAt|name` and `sortDirection=asc|desc`, default `createdAt DESC`, always `id ASC` tie-breaker. Validate allowlists, never arbitrary property/SQL expressions. Sort before pagination; update OpenAPI and tests. This minimal extension is approved; preserve domain rules, locking and schema.
2. **Move/reorder:** Move dialog selects only new parent/root and appends to the destination sibling group. No position picker. Reorder is separately confirmed, uses every sibling ID and the latest structure revision, and has keyboard-accessible Move Up/Down. No drag-and-drop dependency, chained calls presented as atomic move, or atomic move-to-position API.
3. **Depth:** add `maxDepth` to the structure snapshot from validated backend `CategoryLimits`. Consume this value rather than hardcoding 8; exclude self/descendants and account for moved subtree height. Backend remains authoritative. No configuration endpoint or DB migration.
4. **Upload-only image UX:** Create offers optional new-image upload. Edit previews the currently referenced image and offers Replace by new upload or Remove. Other metadata edits preserve the image. No UUID input, existing-asset lookup/selection, Media picker/library, asset search or asset list. New image references may use only a `mediaId` confirmed READY by Media completion/status. No multipart fallback. Disabled/unavailable direct upload must leave create without image and Edit KEEP/REMOVE usable. Never delete Media on cancel, replacement/removal, Category deletion or failed save.
5. **BFF minimum scope:** add `BFF_MEDIA_URI` (local port 9001) and request `media.api`; use the existing add-media-scope CLI for the registered client and require re-login. No Identity source/DDL changes. Narrow browser prefix `/api/media/admin/media` maps to `/api/admin/media`. Allow only POST upload-intents, POST upload-intents/complete, POST upload-intents/status and POST {id}/download-link. Preview operates on the current Category image or a newly uploaded READY image; it is not an asset lookup tool. Deny generic Media proxying, GET metadata/list/search, multipart POST /media, DELETE and webhook paths. Preserve session, CSRF, expiry, relay, header sanitization and no-store behavior.
6. **Authorization:** M1 uses authenticated session and authoritative per-operation backend 403, including a read-forbidden state. Preserve unsaved form data on 403 where possible and offer safe read-only continuation. No browser JWT, role-based permission guesses, identity.admin scope or Identity capabilities API. Permission denial is not session expiry.
7. **Audit:** show read-only `createdBy`, `createdAt`, `updatedBy`, `updatedAt`, UUID/unavailable-user fallback and localized timestamps. No new administrator-directory API, privileged Identity call or invented display names.

All seven decisions are approved; no further policy approval is needed to begin scoped implementation. Product-reference delete errors can be rendered generically, but actual Product assignment/FK behavior belongs to P3 and cannot be claimed as tested here.

## Contracts and ownership

- Ecommerce remains sole Category owner. Browser routes `/categories` and `/categories/structure` call `/api/ecommerce/admin/categories...` through BFF. List URL state includes validated query/page/size/status/visibility and one mutually exclusive hierarchy filter: all, roots only, direct parent, or subtree root, plus the approved server sort fields/direction. Changes reset page to zero. Structure always comes from full snapshot, never paginated list.
- Media owns intents/assets. Only intent create/complete/status and download-link calls for upload/current-image preview go through the narrow session-authenticated BFF routes, with CSRF on POSTs. Current preview uses only Category.imageAssetId; new references come only from Media-confirmed READY uploads. No metadata lookup or existing-asset selection. Only image bytes go from browser to the returned, validated Cloudinary image-upload destination.
- Extend browser OpenAPI to describe cookie/CSRF paths and upstream body/response schemas using local schema references, keeping OAuth upstream security declarations out of browser operations. Preserve existing BFF operation IDs/session behavior. Avoid copying divergent Category/Media schema definitions.
- Update Orval local-reference allowlist and deterministic generation for these inputs. Confirm generated URLs include `/api/ecommerce/admin` and `/api/media/admin`, not upstream `/api/admin`. Do not hand-edit generated files or expose backend hosts to browser business API calls.
- No new database model/migration. Preserve existing JPA optimistic locking, structure CAS, Media lifecycle, JWT claims and Identity grants. The approved sorting/depth additions require no change to locking semantics.

## Target frontend organization

```text
src/
  app/router/router.tsx                 # route registration/search adapters
  app/layout/components/PrimaryNavigation.tsx
  features/categories/
    pages/CategoryListPage.tsx
    pages/CategoryStructurePage.tsx
    components/CategoryFormDrawer.tsx
    components/CategoryForm.tsx
    components/CategoryParentPicker.tsx
    components/CategoryTree.tsx
    components/CategoryMoveDialog.tsx
    components/CategoryDeleteDialog.tsx
    api/categories.ts                  # query keys/options and invalidation
    model/{categoryForm,categoryTree,categorySearch}.ts
    locales/{en,vi}.json
  features/media/
    components/CategoryImageUploadField.tsx # upload / current preview / replace / remove
    api/media.ts                        # generated API coordination
    api/providerUpload.ts               # isolated credential-free transport
    hooks/useDirectUpload.ts            # bounded intent/upload/complete/status
    model/directUpload.ts
    locales/{en,vi}.json
  shared/api/{client.ts,generated/...}   # existing transport; generated output
  shared/components/ui/...              # only necessary business-neutral primitives
```

Colocate behavioral tests. Keep feature state outside shared UI; the public Media entry exports only an upload/preview value contract needed by Category. The field receives the current image ID from the loaded Category; it never accepts user-entered asset IDs. New values carry only Media-confirmed READY mediaId; KEEP/REMOVE are explicit draft actions. No backend-style layers in React, giant usePage hook, universal form engine, generic upload framework, duplicate global stores or broad shell refactor. Reuse installed React Hook Form/Zod and existing theme; add only missing accessible primitives needed by these flows.

## Ordered implementation phases for Luna

Scope is approved. Each phase should be independently reviewable; commits require separate Git authorization. Complete phases 1-4 for Category List, Structure, Create/Edit and Move/Reorder/Delete before Media integration in phases 5-6. Core metadata acceptance must run with Media absent/disabled. This revision itself only updates the plan.

### 1. Minimal Category contract support

- Files: Ecommerce OpenAPI; CategoryController, CategoryService query/snapshot models, CategoryPersistence/filter and JpaCategoryPersistence; existing Category IT/contract tests.
- Add approved sorting and `maxDepth` snapshot field; preserve defaults, filters, stable tie-break and transaction/precondition behavior. No positioned move or migrations.
- Verify sorting across page boundaries, rejected unknown sort fields, unchanged default order, snapshot depth matching non-default configured limit; run Ecommerce verify with its packaged Identity prerequisite.

### 2. Category browser contract, API/model foundation and List

- Extend browser OpenAPI for Category paths only with cookie/CSRF security and upstream schema references. Update Orval allowlist/generated client and CI filters for Ecommerce input; generate twice without drift. No Media route/scope is needed in this phase.
- Add feature query keys including all filter/sort/page inputs; reuse shared mutator and session isolation. Register authenticated routes and navigation, bilingual namespaces and URL validation.
- Build responsive server-paginated List with search, compatible hierarchy filters, status/visibility, supported sort and reset pagination; breadcrumb/parent, status/visibility/effective visibility and actions.
- Distinguish initial loading, refetch, empty/no-results, forbidden, error/retry and out-of-range page after deletion. Never label stale data as a complete tree. Cancel obsolete searches; no automatic unsafe replay.
- Tests: URL round-trip/back/forward, real query parameters, page/filter reset, delayed response races, empty/403/network states and session cache clearing. Add only needed shared form/dialog primitives with label/focus behavior.

### 3. Create/edit forms and concurrency recovery

- Shared desktop right drawer/mobile full-screen presentation, compact sections, focus restoration/trapping and unsaved navigation/close confirmation. Initialize form once per chosen entity/version; background refetch must not overwrite dirty input. Browser unload warning is best effort, not the sole guard.
- Create: server slug suggestion with cancellation/debounce; only latest response applies while slug remains automatically managed. Manual editing stops replacement; offer explicit regenerate. Required name, validated limits, optional description, root/parent breadcrumb/preview, INACTIVE/PRIVATE defaults. No order/audit inputs or client create revision.
- Edit: stable saved slug on name change, no parent field mutation; separate Move action. Before phase 6, create omits imageAssetId and edit sends KEEP without imageAssetId, preserving the stored reference. Phase 6 wires KEEP/SET/REMOVE; omit imageAssetId for KEEP/REMOVE and allow SET only from a new Media-confirmed READY upload. Show immutable audit fields with UUID fallback and locale-aware timestamps.
- Map known Problem codes and field pointers to localized errors; unknown errors get safe localized fallback. Duplicate slug can be mapped to slug by machine code even without a field pointer. Do not depend on English detail text.
- Entity conflict preserves draft, fetches latest separately, offers compare/reload and explicit resubmission using the reviewed version. Never silently update expectedVersion and retry. Pending disables duplicate submit; uncertain network mutation outcome requires reconciliation/user review, not automatic POST replay.
- A write 403 preserves the open draft where safe and displays a localized permission error without redirecting to login. Session expiry is a distinct 401/session flow; never resubmit silently after login.
- Tests: root/child defaults, slug-suggestion races/manual edits, stable saved slug, unsaved guards, optimistic versions, 403 draft retention, session expiry, field errors/pending clicks, create without image and metadata edit KEEP with Media absent. Media initially integrates through the narrow value contract, implemented in phase 6.

### 4. Structure, Move, Reorder and Delete

- Derive hierarchy/index/breadcrumbs from full snapshot ordered by displayOrder; preserve private/inactive nodes and explain inherited effective visibility. Expanded state stays local. Prefer nested semantic lists and disclosure buttons; use ARIA tree roles only if implementing their complete keyboard pattern.
- Searchable parent picker excludes self/descendants and enforces server maxDepth using moved subtree height; authoritative errors still handled. Move appends; reorder sends every sibling UUID exactly once using snapshot revision, including hidden/inactive siblings. No filtered subset reorder.
- Accessible up/down buttons with pending/edge disabling and live announcements; no speculative DnD. Snapshot conflict refreshes structure, retains desired operation for review, requires explicit repeat. Never auto-retry stale structural writes.
- Delete confirmation uses reviewed entity version and full snapshot revision; child/resource-in-use denial never cascades or deletes Media. Refetch before proposing a retry; concurrent changes remain visible.
- Invalidate Category list/detail/structure after successful mutations, including ancestor-derived visibility and sibling audit/version changes. Do not synthesize partial optimistic tree mutations. On uncertain outcomes refresh state before new commands.
- Tests: complete tree despite list pagination, visibility, expansion keyboard behavior, cycle/subtree depth, full sibling request, stale revision/entity, changed/deleted target, delete restriction and no image delete call. Product-specific restriction test is an HTTP fixture only until P3 exists.

### 5. BFF Media integration and browser contract

- Files: BFF `config/GatewayConfiguration`, `BffSecurityConfiguration`, `application.yaml`, existing BffFlowIT; browser OpenAPI, Orval configuration/generated output; FE CI filters for the Media contract added in this phase; `.env.example` and service READMEs for the new non-secret URI setting.
- Add the exact Media endpoint/method allowlist from approved decisions and requested scope; deny all other Media paths, including multipart, metadata lookup, list/search, DELETE and webhook. Reuse TokenRelay, expiry, header sanitization and CSRF. Keep unknown routes and callback proxy denied. No refresh or token disclosure.
- Expand existing real OAuth/Redis fixture with JWT-validating Media downstream; verify Media audience/permission relay, missing scope, anonymous/expired session, CSRF/Origin denial, spoofed Authorization/user headers, cookies/Set-Cookie removal and upstream failures. Real Cloudinary is not needed for this fixture.
- Document explicit add-media-scope CLI and re-login; startup config does not automatically change persisted clients. Re-run existing Ecommerce relay/session regressions.
- Generate twice without drift; verify browser paths/security schemas and CI filters for all generator inputs. Run BFF verify after packaged Identity build, frontend checks after generation.

### 6. Upload-only image field/direct-upload workflow

- Create offers optional new-image upload only. Edit previews its current Category image with Replace (new upload) and Remove. No UUID input, existing-asset lookup/selection, Media picker/library or list/search. Resolve the stored image ID only for preview via download-link; missing/unavailable/forbidden preview shows a safe placeholder without clearing the reference. No metadata lookup endpoint is needed.
- Untouched image maps to KEEP, new Media-confirmed READY mediaId to SET, explicit Remove to REMOVE. Failed/cancelled replacement retains the previous image/action; stale completion cannot undo a later selection/removal. Do not delete a READY asset on cancel, failed Category save, replace, remove or Category delete.
- While replacement is not READY, do not submit its unconfirmed ID: allow cancelling that attempt and saving metadata with KEEP or explicit REMOVE. Create can cancel upload and save without an image. Explain this choice; never silently attach unfinished uploads later. Upload failure must not block metadata saves.
- File select validates JPEG/PNG/size as UX only; server/provider remain authoritative. Create one intent through batch API, upload exact returned fields/file, complete then poll status with bounded backoff and explicit stop/expiry rules. Handle PENDING/RETRYABLE and every terminal status. Only READY with mediaId can become selected Category image.
- Keep provider request separate from shared API mutator: HTTPS, expected Cloudinary upload host/path and image resource type, no app cookies, OAuth header, CSRF header or secrets. Validate instructions before sending file; never trust provider response as READY. Do not log signed fields/private URLs.
- Unknown provider-upload outcome proceeds to intent completion/status; do not silently create another intent or fallback to multipart. A new upload is an explicit user action. Known intent recovery can continue while mounted; V1 does not persist signing fields in localStorage or add cross-tab/resumable-upload machinery.
- Cancellation/logout/session change stops local provider work and late UI updates; abort cannot promise remote deletion. Guard results by session/form selection generation so an old upload cannot attach to a new draft/user. Revoke object URLs and timers on disposal.
- Preview uses Media download-link API and transient signed URLs, with expiry/missing/error placeholder; no permanent URL stored in Category or logs. Honor image alt/i18n/referrer policy. Bound in-flight work; no eager link requests for an entire full tree.
- Tests with MSW/fake provider transport: upload-only controls (no UUID/picker/search), CSRF and no provider credentials, exact fields, invalid destination, partial/terminal responses, lost responses, bounded polling, cancellation, session expiry/unmount races, stale selection/removal, KEEP/SET/REMOVE and no cancellation delete. Disabled/unavailable upload must permit create without image and metadata edit KEEP/REMOVE; failed replacement retains the current image. Do not call Cloudinary in ordinary frontend CI.
- Disabled/unavailable issuance disables only new-upload/Replace actions and explains the reason. Create without image and Edit KEEP/Remove remain usable; failed preview must not clear the image. No existing-asset alternative, multipart fallback or Media deletion.
- Direct upload remains production-disabled until existing deployed-account/APNG/privacy/recovery checks pass. These are independent Media enablement gates, not prerequisites to finish Category metadata UI or implement/test gated upload integration. Mock success is not release evidence.

### 7. Integration, accessibility and durable documentation

- Connect Media field to both forms. Test root/child creation, edit without image/slug/parent loss, ancestor visibility change, move/reorder/delete conflicts and repeat entry after session renewal.
- Verify keyboard-only open/edit/close, focus return, unsaved confirmation, error announcements, mobile drawer/dialog/scroll layouts, translated labels/errors/timestamps and long Vietnamese names.
- Update Backoffice/BFF READMEs, Category architecture/API docs and Media browser integration notes; link existing independent-reference/direct-upload security policy rather than redefining lifecycle. Add reusable QA only if approved; local walkthrough goes in ignored `.agent-work/`.
- Frontend commands from `web/backoffice`: `corepack pnpm generate:api` twice, `format:check`, `lint`, `test`, `build`. Confirm no generated drift. Do not modify unrelated dependency versions.
- Run affected backend verify suites with Java 25, Docker and UTC as documented. Ecommerce/BFF need packaged Identity. No full Media verify required absent Media source changes, but run real deployed Media/browser checks separately when authorized/configured.
- Manual integrated checks: real BFF login + renewed scopes, Category CRUD and conflicts, direct upload/preview with deployed Media, 401/403, missing asset placeholder, desktop/mobile. Use isolated approved provider environment; no further configuration experiments or account changes. Report checks not runnable; formal E2E remains separate repository.

## Rollout and risks

1. Deploy backward-compatible Category sorting/maxDepth additions and Category browser contract/client/UI first; verify List, Structure, forms and hierarchy mutations with Media absent. Add the narrow BFF Media route/scope and upload integration afterward. Update registered BFF client with existing secure operator command and reauthenticate. Category-only use must not be disabled by unavailable Media.
2. Keep direct issuance release gate independent: environment/config checks, validated deployed provider evidence, browser CORS, private delivery/expiry, APNG rejection and recovery remain prerequisites. Admins can still create without image, keep/remove the current image and save metadata without issuing upload authorization. No existing-asset selection is offered.
3. No cross-service transaction: uploaded READY image can outlive an abandoned form or failed Category save. Retain it; no frontend cleanup pretending it is unreferenced. Media deletion later produces placeholder, not Category failure/deletion.
4. Five-minute BFF token/session expiry can interrupt forms. Preserve in-memory drafts across recoverable checks where safe; do not persist sensitive drafts across users or promise survival across top-level OAuth navigation. Explain reauthentication/data-loss risk and test session boundaries.
5. Full snapshot is necessary but unpaginated. Single-shop V1 uses normal tree rendering; do not preemptively add virtualization/background workers. Avoid per-node Media calls. If actual dataset evidence requires limits, report separately.
6. UI cannot prevent concurrent edits; backend remains authoritative. Do not combine observations from paged list with unrelated revision to claim a consistent tree, or automatically retry writes after CSRF/session/network conflicts.

## Acceptance and test priorities

- Category-first: server List filters/sorting/pagination, complete Structure/maxDepth, Create/Edit defaults/audit, stable slugs, append Move, separate full-sibling reorder and confirmed leaf delete work without Media.
- Preserve high-risk tests: slug-suggestion race/manual override, entity optimistic conflict, stale structure revision, unsaved changes/focus recovery, 403 draft retention, session expiry, upload cancellation and stale upload/selection results. Never automatically replay unsafe writes.
- Image UX: optional upload on Create; current preview/Replace/Remove on Edit; metadata-only KEEP; SET only after Media-confirmed READY; missing-image placeholder; unavailable-upload independence; no implicit Media deletion. Assert no UUID input, existing asset lookup/picker/list/search or multipart fallback.
- BFF: exact Media endpoint/method allowlist, registered-client scope/re-login, real OAuth/Redis relay and security regressions. Generated client uses correct browser cookie/CSRF URLs and never owns OAuth tokens.
- No Product implementation, Media Library, attachment/reference tracking, schema redesign or unrelated refactor. A Product restriction fixture does not prove future Product persistence.

## Remaining technical risks and implementation checks

- Orval must resolve local cross-file schemas deterministically without upstream OAuth security or incorrect server URLs. Verify generated output and CI path filters in phases 2/5; report any evidenced tooling blocker rather than inventing a divergent contract.
- Gateway matching must cover exactly the approved endpoint/method pairs, including the intent base path, and deny generic proxying, metadata/list/search, multipart, DELETE and callbacks. Prove this with security ITs.
- Deployed Media private delivery/APNG/recovery checks and real browser CORS remain independent release evidence. Record unavailable checks; mocked FE success does not satisfy them. Do not reopen Cloudinary configuration spikes.
- READY uploads can remain unreferenced after cancellation/failed save; this is accepted independent-reference behavior, not justification for cleanup or attachment tracking.
- Top-level OAuth navigation can lose in-memory drafts; preservation must not leak data across users/sessions. Concurrent changes still require review/refetch, never silent overwrite.

## Review handoff / implementation readiness

- Architecture and all seven decisions above are approved: upload-only UX, minimal sort/maxDepth additions, append Move/separate reorder, narrow BFF Media integration, authoritative 403 and UUID audit fallback. No unresolved scope/policy approvals remain.
- Ready for `$cr-implement` on `feat/24-category-management-backoffice-draft`, in the ordered phases above. Follow CR review/verification; request a new decision only if evidence requires a material scope/behavior change, not for approved choices.
- This revision edits only `.temps/24-plan.md`. No application code, contracts, durable docs, other plans, Git refs or index changed; no commit/push. Tests/builds were not run for this plan-only revision. Checks: instructions/source evidence review, HEAD/status/live remote SHA comparison and plan consistency/diff review.
- After actual implementation, create the required ignored `.agent-work/implementations/24.md` walkthrough; do not fabricate it during planning. Later commits, push, branch finalization or PR require separate authorization. Keep temporary plans out of final commits.
