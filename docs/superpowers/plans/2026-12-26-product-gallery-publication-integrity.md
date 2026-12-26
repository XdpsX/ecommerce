# Product Gallery, SKU Image & Publication Integrity — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete issue #44: a current Shop Owner manages an ordered Product gallery, optional SKU images and explicit publication transitions without losing drafts or weakening ownership, independent Media lifecycle or Product integrity.

**Architecture:** Extend the existing Product aggregate and its single optimistic version. Verify new Media assignments outside local transactions, then commit gallery/SKU/publication changes under the existing Product root lock. Persist Media UUIDs and verified public delivery snapshots; ordinary business reads never call Media. Derive effective visibility from Product and Shop state.

**Tech Stack:** Existing Spring Boot/MVC/Security, JPA + jOOQ, PostgreSQL/Flyway, Media Direct Upload, React/TypeScript, TanStack Query/Router, generated Orval client, existing UI atoms and i18next. No new dependencies.

**Spec:** [Issue #44](https://github.com/XdpsX/ecommerce/issues/44), [Shop architecture](../../03-architecture/ecommerce-shop.md), [Media architecture](../../03-architecture/media-service.md), [Product architecture](../../03-architecture/ecommerce-product.md), and the owner decisions below. These decisions supersede the conflicting historical issue wording; the GitHub issue has not been edited.

## Baseline and approved decisions

- Planning baseline: local `phase/3-product-sku-pricing` at `2de556e`, containing #41 and #42. The only pre-existing worktree change is `.serena/project.yml`; preserve it. This plan does not authorize branch synchronization, application implementation, provider changes, push or PR creation.
- Owner confirmed on 2026-12-26: use existing public Media delivery, with canonical UUID plus replaceable stable public URL snapshots, as in #49. No provider identity, signed URL or download-link endpoint. Product image viewing must not require Media management permissions.
- Owner confirmed: `effectivelyVisible = publicationStatus == PUBLISHED && Shop.status == ACTIVE && Shop.visibility == PUBLIC`. Category/ancestor/Brand visibility/status and Inventory are not visibility gates. Existing inactive master assignments remain valid for publish/republish; changed references still follow #41 assignment validation.
- Keep independent Media lifecycle, same-Shop SHOP + READY assignment and global uniqueness across **current gallery associations**. Releasing an association permits later reuse; do not add lifetime attachment history or a Media Library.
- Publication and gallery are one focused full-stack CR on the existing P3 integration base. #43/#45 were consolidated into #42/#44; do not create separate pricing/publication projects.

**Alternatives and rationale:** The owner selected UUID + delivery snapshot over UUID-only read-time resolution: up to ten images remain viewable without protected Media calls, management permissions or Media uptime. Provider migration may require an explicitly authorized snapshot refresh, and cached URLs may outlive deletion; broken bytes use placeholders. No event/cache synchronization is justified. For local gallery edits, use one bounded full-state command rather than an operation log: at most ten entries makes atomic validation, versioning and uncertain-outcome comparison simpler. Retain separate SKU-image/publication commands so unrelated drafts are not overwritten.

## Global constraints

- Follow canonical [conventions](../../06-development/conventions.md), [persistence](../../06-development/persistence.md), [frontend](../../06-development/frontend.md), [testing](../../06-development/testing.md), and [clean-code decisions](../../06-development/clean-code-decisions.md). Structural validation belongs at ingress; services enforce business invariants. No service interface/implementation pair, generic attachment/locking/recovery framework or duplicate Request/Command model.
- Preserve Product/SKU/Shop identities, SKU code/combination history, #42 decimal-string VND amounts, sale semantics, audit and stale/no-op behavior. Do not rewrite V1–V8 migrations.
- No automatic Media DELETE on cancel, replacement, removal, failed save, Product archive or rollback. No distributed transaction, reference reservation, automatic orphan cleanup, byte relay or Shop multipart fallback.
- Direct Upload remains subject to existing issuance/recovery and live-provider release gates. Development and mocked acceptance do not authorize enabling it against a live provider.
- Reuse the approved Backoffice Operate register, atoms and tokens; EN/VI, explicit Light/Dark, desktop-first responsive and keyboard access. Do not redesign #41/#42 or add System theme.
- Exclude Media Library, arbitrary URL/Media-ID input, image editing, SKU gallery, Product deletion, inventory, storefront/customer routes, pricing changes, publication scheduling, moderation, bulk publication and new permission infrastructure.
- Current tests are evidence only for what they exercise. Do not claim P3 complete until its integrated/browser and provider/migration gates are reported separately.

## Contract and business decisions proposed for plan approval

### Gallery and SKU image

- Gallery is optional and contains 0–10 entries. Array order is authoritative; persist contiguous positions 0–9, with the first entry as cover. Do not add a separate cover flag or make an image a new publish prerequisite.
- Entry fields: server-generated UUID `id`, immutable Product ID, Media UUID, position and the three verified public URLs. Keep the entry ID when explicitly replacing its Media UUID; existing SKU references then intentionally display the replacement. Show the affected SKU count before replacement. Existing IDs must belong to the addressed Product; clients cannot move entries between Products.
- Full-state command: `PUT /api/shops/{shopId}/products/{productId}/gallery`, body `ProductGalleryRequest(expectedVersion, entries, clearSkuImageEntryIds)`. Each ordered entry has nullable `id` (null means new) and nonnull `mediaId`. `entries` and `clearSkuImageEntryIds` are required arrays, each max 10; empty gallery is valid. Reject duplicate entry IDs, duplicate Media IDs, unknown/foreign entry IDs and clear IDs not being removed.
- An unchanged retained entry reuses its existing snapshot without Media calls. New entries and retained entries with changed Media UUID require fresh same-Shop SHOP + READY verification. The client never supplies trusted URLs. Reordering, removal, explicit SKU-reference clearing and a canonical no-op remain usable during Media outage.
- Removing a referenced entry returns `PRODUCT_GALLERY_ENTRY_IN_USE` unless its ID is explicitly included in `clearSkuImageEntryIds`; clear **all** same-Product SKU pointers to those entries atomically before deletion. Return `clearedSkuImageCount`, not an unbounded list of SKU IDs. Any invalid item rolls back the complete command.
- Response `ProductGalleryView(productId, version, entries, clearedSkuImageCount)` contains ordered entries `{id, mediaId, position, image, skuReferenceCount}`; `image` is the verified `PublicMediaImage` snapshot. A replacement does not implicitly clear pointers. A conflicting Media association returns a generic `PRODUCT_GALLERY_MEDIA_IN_USE`, without disclosing another Product or Shop.
- SKU command: `PUT .../skus/{skuId}/image`, `SkuImageRequest(expectedVersion, galleryEntryId)`; null explicitly clears. Require an entry from this SKU's Product. This changes the Product version once, never adds a SKU version, and does not change barcode/status/price/code/combination.
- `SkuView.imageGalleryEntryId` is the explicit nullable pointer; `image` is the resolved local snapshot, falling back to Product cover only when the pointer is null. If an explicitly selected asset fails to load, show a placeholder rather than silently substituting a different image. Empty gallery means no image. Media deletion never invalidates Product/SKU or changes publication.

### Publication and projection

Use `PUT .../publication`, body `ProductPublicationRequest(expectedVersion, publicationStatus)`, and `ProductPublicationView(productId, version, publicationStatus, effectivelyVisible, publicationBlockers)`.

| From | Allowed target | Semantics |
| --- | --- | --- |
| DRAFT | PUBLISHED | Check publish prerequisites under Product lock |
| PUBLISHED | DRAFT | Explicit unpublish |
| DRAFT or PUBLISHED | ARCHIVED | Logical archive; preserve all business/image data |
| ARCHIVED | DRAFT | Explicit restore to draft |
| ARCHIVED | PUBLISHED | Reject; restore first |
| Any | Same state | Version-checked no-op, preserve audit/version |

- Publish requires valid stored metadata/references and at least one ACTIVE, compatible SKU with a valid base price (zero is valid). Use #42 configuration/price rules; an inactive dictionary definition does not invalidate an existing active SKU. Existing Category/Brand inactivity/private visibility is not a publish blocker.
- Shop ACTIVE/PUBLIC controls derived visibility, not the stored publication transition. A PENDING/private Shop can prepare a PUBLISHED Product that is not effectively visible. Do not silently add a Shop lifecycle gate to publish.
- Metadata, gallery, SKU image, barcode and valid pricing edits remain available in all states. Existing option-configuration rules stay DRAFT + all SKUs INACTIVE; ARCHIVED must be restored before a configuration change. No automatic unpublish on edits, Shop changes, Media failures or master-data changes.
- While PUBLISHED, reject any SKU status mutation that would leave no ACTIVE compatible priced SKU: `PRODUCT_LAST_ACTIVE_SKU`. Preserve #42 prohibition on removing an ACTIVE SKU's base price. Other price changes and complete sale removal stay allowed.
- Product list/detail expose actual `publicationStatus`, `effectivelyVisible`, nullable `coverImage: PublicMediaImage` and existing price range. Detail additionally exposes stable `publicationBlockers: string[]` codes (initially `NO_ACTIVE_PRICED_SKU` when applicable); gallery uses its dedicated bounded GET. No per-row Media calls or publication/visibility flags stored redundantly.
- Gallery and publication GETs need `product:read`; writes need `product:write`. A write does not imply GET access. No new Product permissions or roles. Preserve enum binding, stale `PRODUCT_VERSION_CONFLICT` (409), validation (400), scoped not-found (404), and existing bounded `WRITE_CONTENTION`/Media dependency errors (503).

### Transactions, ordering and Media boundary

1. Cheap Product-write authorization/current-Shop preflight and a short read of current gallery/version; close that transaction before remote I/O. Verify only prospective new/replacement assets. Maximum 10, deduplicate by UUID, sequential calls under a single 5-second command preflight deadline; each call also retains the transport's existing 3-second bound and finite admission/pool. Do not grant each of ten assets a new unlimited command budget or build a second executor.
2. `READ_COMMITTED` local write transaction: set existing 2s lock/10s statement budgets; verify current ownership again, acquire Product `FOR UPDATE`, check expected version, then re-read associations and re-evaluate the requested changes. If the preflight baseline changed, conflict; never trust the stale diff or redo network work while locked.
3. All #44 commands and affected #41 metadata/#42 SKU/options/price writers use Product-root-before-child ordering and hold locks until commit. Update #41 metadata writes to acquire the same root first, refresh managed state after native/CAS changes, and preserve changed-only Category-structure/Brand assignment locks. Dictionary reactivation continues to lock Option roots in sorted UUID order. No other writer may acquire a Product root after locking its SKU/gallery rows.
4. Same-Product gallery changes, SKU-image changes, publication and SKU deactivation serialize on that root. Cross-Product claims on one Media UUID are decided by the unique constraint, with rollback and generic conflict; no multi-Product lock or attachment reservation. Position uniqueness is deferred within the transaction so swaps/reorders and replace/remove do not fail midway.
5. No Category/Brand/Shop write needs a new Product scan, lock or cascade for effective visibility. Derive from local Shop state in the read snapshot. Retain existing Category/Brand FK/restrict and deletion coordination; test those paths rather than introducing global locks.
6. A changed command advances Product version/audit exactly once; stale no-ops conflict, current no-ops do not advance it. Translate flush **and commit** failures outside `TransactionTemplate.execute`; map unique/FK/contention cases using named constraints and existing error handling. No unsafe automatic retries.
7. Media verification uses the validated multi-audience user token and trusted configured destination: Ecommerce → `GET /api/shops/{shopId}/media/{id}` → existing Ecommerce Shop-access leaf. Media enforces its current scope/permission/ownership checks. Preserve 401/403 versus unavailable; mask absent, non-READY or wrong-scope assets as unassignable without foreign metadata. Availability is point-in-time, not a reservation; later Media deletion is permitted.

### Independent capabilities

| Capability | Product/image read | Local edits / publish | New/replacement gallery image | Upload |
| --- | --- | --- | --- | --- |
| `product:read` only | Yes, using local snapshots | No | No | No |
| `product:write`, no read | No GET/recovery; known-ID/version commands and own mutation results only | Yes | Also needs `shop-media:read` and existing Media scope/audience requirements | Also needs `shop-media:upload` |
| Read + write, no Media permissions | Yes | Yes; reorder/remove/clear retained images work | No | No |
| Read + write + `shop-media:read` | Yes | Yes | Yes for same-Shop READY IDs returned by upload workflow; no Library/pasted-ID UI | No without upload permission |
| Read + write + Shop Media read/upload | Yes | Yes | Yes | Existing scoped Direct Upload |
| `catalog-lookup:read` | Discovery only; grants no Product/Media command | No implied grant | No implied grant | No implied grant |
| Platform admin without Shop ownership | No ownership bypass on any business route | No | No | No Shop bypass |

Do not require Media-read permission just to retain a saved image. UI capability hints may use existing session permission data; server remains authoritative. Do not silently grant missing permissions, add a machine identity, or broaden protected Media endpoints.

## UX brief (Impeccable Shape / Operate)

- Audience/job: Shop Owner completes Product preparation on existing detail page. Add Gallery after metadata and before Variants & pricing; retain existing navigation and layout. Product header shows stored state, separate effective visibility and explicit publish/unpublish/archive/restore actions.
- Gallery: compact ordered thumbnails, first marked Cover, `n/10`, upload action, per-file preparing/uploading/verifying/READY/failure/recovery states, replace/remove and Move earlier/later buttons. Buttons are the keyboard alternative; no drag dependency. New/replacement files do not become saved associations until explicit Save gallery.
- Multi-file selection becomes independent slots in selection order, with at most two active uploads; mount the existing single-file upload hook per slot. Ready successes survive neighboring failure/cancel; retry/resume only that slot. READY attaches nothing automatically. Disable gallery save while an included slot is unresolved; let the user explicitly discard failed/unresolved slots and save the remaining draft.
- SKU editor: picker uses only its Product's saved gallery; thumbnail plus explicit cover fallback/none. Saving image is a separate versioned action, preserving unsaved barcode/status/price fields. Integrate with existing reviewed-operation recovery and canonical snapshots; do not reintroduce stale summaries or version-based React keys.
- Confirmation: removal/replacement reports affected SKU count; clearing referenced images is explicit. Archive warns that stored data/assets remain. Publish feedback distinguishes a missing active priced SKU from Shop visibility and from transport failure.
- Dirty gallery/upload/SKU-image drafts survive locale/theme/refetch, block destructive navigation and retain original expected version. A successful sibling write does not silently rebase another draft. Context keys include generation, subject, Shop, Product and editor entry; late upload/mutation/recovery results cannot alter the next context or its messages/cache.
- For 360/760/1280px and 200% zoom: wrap thumbnail/action groups, retain readable controls and visible keyboard focus; image load errors show placeholders with meaningful localized text. Announce upload/reorder/save outcomes. Use existing dialogs/focus behavior and disabled/busy controls; freeze or explicitly preserve edits made during in-flight saves.

## Review focus

1. One successful upload plus canceled/failed neighbors must preserve ordered READY drafts and must never delete Media or attach incomplete uploads (Tasks 2, 5).
2. Two Products claiming the same Media UUID, or a gallery save racing a SKU-image assignment, must leave a single consistent result with no dangling pointers (Tasks 1, 2).
3. Publish racing last-SKU deactivation/config/metadata/price must preserve a valid PUBLISHED aggregate and a clear conflict, including a stale no-op (Task 3).
4. Same-principal Shop switch, session replacement or permission loss during late upload/save/recovery must not leak results or erase another context's draft (Tasks 5, 6).
5. Media outage/deletion and missing Media permissions must not break ordinary image/Product reads, local reference removal, publication or derived Shop visibility (Tasks 2, 4, 6).

## Task 1: Persist and implement atomic local gallery / SKU-image commands

**Files** (under `services/ecommerce/src/`):
- Create `main/resources/db/migration/V9__product_gallery_publication.sql`.
- Create `main/java/com/ecommerce/api/product/repository/ProductGalleryRepository.java`, `service/ProductGalleryService.java`, `dto/ProductGalleryRequest.java`, `dto/ProductGalleryView.java`, `dto/SkuImageRequest.java`, `exception/ProductGalleryError.java`.
- Modify Product/SKU repositories, entity/projection code only where needed for the shared version and image pointer; retain current package layout.
- Create `test/java/com/ecommerce/api/product/adapter/persistence/ProductGalleryMigrationIT.java`, `test/java/com/ecommerce/api/product/service/ProductGalleryIT.java`.

**Interfaces:** `ProductGalleryService.get(UUID shopId, UUID productId, UUID actor) -> ProductGalleryView`; package-private `replaceVerified(UUID shopId, UUID productId, ProductGalleryRequest request, UUID actor, Map<UUID,PublicMediaImage> verifiedImages) -> ProductGalleryView` owns the local transaction and requires verified images for every actual new/replacement association. `updateSkuImage(UUID shopId, UUID productId, UUID skuId, SkuImageRequest request, UUID actor) -> SkuView`. Public HTTP exposure waits for Task 2 verification; do not add a bypass route for the local core.

- [ ] Add gallery table with Product FK, global `UNIQUE(media_id)`, unique `(product_id,id)` and deferrable `(product_id,position)`, position check 0–9 and nonnull verified URL columns. At most ten distinct positions bounds the gallery. Guard updates to entry ID/Product ID as immutable; Media UUID replacement remains allowed. No cross-database Media FK. Add nullable `skus.image_gallery_entry_id` and composite FK `(product_id,image_gallery_entry_id)` to gallery; use default NO ACTION with explicit clear-before-delete, no cross-Product cascade. Preserve SKU immutable-field triggers and existing data.
- [ ] Expand only the Product publication check to DRAFT/PUBLISHED/ARCHIVED; all existing rows remain DRAFT with empty gallery/null SKU pointer. Rehearse populated V8→V9, preserving Product/SKU IDs, prices, versions and history. No Media migration or backfill is needed for a previously nonexistent gallery.
- [ ] Implement full-state local replacement, stable entry IDs, reference counts, explicit bulk pointer clearing, scoped assignment, no-op detection and one root-version increment. Prefer jOOQ for ordered replacement/CAS and projections; do not manufacture JPA entities for join rows or modify a managed root behind Hibernate without refresh.
- [ ] PostgreSQL tests assert empty/ten/eleven, duplicate ID/Media/position rejection, reorder swaps, stable-ID replacement, foreign entry/SKU reference rejection, explicit clear-all behavior, rollback after an invalid later item, stale/no-op/audit semantics and simultaneous cross-Product Media claims. Assert only one association wins, no foreign identifiers enter errors, and release permits a later same-Shop reassignment (no lifetime ban).
- [ ] Verify affected ITs using the commands below and commit scoped files: `feat(product): add atomic gallery and SKU image persistence`.

## Task 2: Connect scoped Media verification and gallery HTTP contracts

**Files:**
- Create `services/ecommerce/src/main/java/com/ecommerce/api/product/adapter/http/ProductMediaClient.java`, `product/adapter/web/ProductGalleryController.java`, `product/adapter/web/SkuImageController.java`.
- Modify `shared/media/MediaMetadataTransport.java`, `shared/model/PublicMediaImage.java`, Product gallery service, `config/ResourceServerSecurityConfiguration.java`, `shared/error/GlobalExceptionHandler.java`.
- Modify `contracts/openapi/ecommerce.yaml`, `contracts/openapi/backoffice-bff.yaml`; use existing BFF relay. Update existing transport/contract/security tests.
- Create `services/ecommerce/src/test/java/com/ecommerce/api/product/service/ProductMediaAssignmentIT.java` and `product/adapter/web/ProductMediaTokenFlowIT.java`. Reuse real-Identity fixture mechanics from `adapter/web/IdentityEcommerceFlowIT.java` and Media's `IdentityMediaFlowIT.java`; do not duplicate a generic auth harness or replace either return hop with a stub in the real-path test.

**Interfaces:** `ProductMediaClient.requireShopReadyImage(shopId, mediaId, token, remainingDeadline) -> PublicMediaImage`. Extend bounded transport with a Shop-specific request sharing existing pool/admission/cancellation; keep Platform `get` behavior unchanged. Add a Shop-specific parser that checks returned UUID, scope, exact Shop and READY, while reusing URL validation without weakening the Platform parser. `ProductGalleryService.update(shopId, productId, request, actor, token)` owns preflight and local commit.

- [ ] Implement preflight/verification/local recheck exactly as above; no transaction or Product lock during HTTP. Keep URLs server-derived and ordinary read/reorder/remove/unchanged operations remote-free. Enforce a single total deadline, bounded responses, no redirect/token logging and no automatic request replay.
- [ ] Add GET/PUT gallery and PUT SKU-image routes with independent Product read/write checks, validated DTOs and scoped errors. Record request/response examples, clear-all semantics, constraints and changed/no-op version behavior in both OpenAPI contracts. No Media/BFF production route changes are expected beyond transport reuse; any discovered need must stay within these existing boundaries.
- [ ] Integration tests cover wrong Shop/PLATFORM/PENDING/deleted assets, missing/expired credentials and permissions, malformed metadata, timeout/pool exhaustion, point-in-time deletion after successful verification, unchanged retained assets during outage and zero Media-delete calls. Test authentication before any provider side effect and version conflict after preflight.
- [ ] Exercise actual Ecommerce→Media→Ecommerce with real issued tokens, concurrent same-owner/foreign-Shop requests, slow leaf access, released permits/connections, finite admission and recovery after failure. Keep unrelated Platform requests and recovery workers responsive. An HTTP fake proves adapter behavior only, not this gate.
- [ ] Verify contract/security/gallery/transport tests and commit: `feat(product): verify Shop media for gallery assignments`.

## Task 3: Publication transitions and concurrent Product integrity

**Files:**
- Create `product/service/ProductPublicationService.java`, `product/adapter/web/ProductPublicationController.java`, `product/dto/ProductPublicationRequest.java`, `product/dto/ProductPublicationView.java`, `product/dto/ProductPublicationStatus.java` under Ecommerce main Java.
- Modify Product repository/service/entity/error, SKU status service, ProductOptionsService and pricing service only to adopt the root protocol/required guards; extend contracts/security/error mapping.
- Create `services/ecommerce/src/test/java/com/ecommerce/api/product/service/ProductPublicationIT.java`; extend `ProductManagementIT.java` and existing Category/Brand reference-guard tests where needed.

**Interfaces:** `ProductPublicationService.update(shopId, productId, request, actor) -> ProductPublicationView`; `get(shopId, productId, actor)` returns current projection. Product repository owns typed state transition/CAS under `lockScoped`; a bounded Product-owned query answers whether any compatible ACTIVE priced SKU remains. Do not introduce a lifecycle framework.

- [ ] Implement the transition table, prerequisite codes and same-target no-op semantics. Preserve zero price, expired sales, existing inactive definitions/master associations, optional gallery and unchanged audit on no-op. Archive does not delete or mutate SKUs/Media; restore is explicit.
- [ ] Acquire Product root before metadata/child writes and validate last-active-SKU changes under that lock. Inspect every caller of changed repository methods, including metadata no-op/version verification, so no write bypasses the protocol. Retain configuration DRAFT/all-inactive guards and existing FK protections.
- [ ] Test transition matrix, publish without SKU/unpriced/incompatible SKU, valid zero-price publish, last-active protection with one/two SKUs, archive/restore and no automatic state changes on catalog/Shop/Media changes. Missing Category/Brand rows remain prevented by FK; no new master-eligibility gate on publish.
- [ ] Barrier-based PostgreSQL races: publish/deactivate, two last-SKU deactivations, publish/config, publication/metadata, gallery/publication, image/remove and price/status. Pin both lock schedules, stale/no-op conflicts, final counts/state/version, rollback at flush/commit and existing 2s contention behavior. Retain existing Product/Category/Brand race fixtures; no sleeps as proof of reached wait points.
- [ ] Verify affected ITs/contracts and commit: `feat(product): enforce publication transitions and active SKU integrity`.

## Task 4: Local read projections and generated browser contracts

**Files:** Modify ProductQueryRepository, ProductService, ProductSummary/ProductView, SkuQueryRepository/SkuView and contracts; regenerate `web/backoffice/src/shared/api/generated/`. Extend Product/gallery/publication ITs and `EcommerceOpenApiContractTest`.

**Interfaces:** Product list/detail and SKU image fields follow the contracts above. Gallery/publication responses always include authoritative Product version. Business readers consume snapshots through existing Product APIs, never a Media management GET.

- [ ] Derive visibility with a local Shop join and capture a consistent read snapshot. Batch cover/projection work per page; do not loop over Products issuing Media or per-SKU queries. Keep page bounds/sort/price semantics and owner predicates intact.
- [ ] Add optional image/pointer fields additively; clients tolerate absent legacy image data as empty. Preserve all existing `SkuView` construction/mapping sites, mutation results and exact-code recovery. Expose publication enum values consistently rather than hard-coded DRAFT.
- [ ] Tests cover PENDING/private→ACTIVE/public Shop changes and recovery without Product version/state changes, inactive/private Category/ancestor/Brand having no visibility effect, missing image load fallback, same-owner two-Shop isolation and Product readers without Media permissions. No remote requests on any ordinary read.
- [ ] Generate with existing Orval workflow; verify both contracts and generation drift, then TypeScript compilation. Commit: `feat(catalog): expose Product images and publication projections`.

## Task 5: Gallery editing and bounded multi-upload UX

**Files:** Create `web/backoffice/src/features/products/components/ProductGallery.tsx`, `ProductGalleryUploadSlot.tsx`, `ProductGallery.test.tsx`, `model/productGalleryDraft.ts` and its focused test; extend product feature API/locales and `pages/ProductDetailPage.tsx`. Reuse `features/media/index.ts`, `useDirectUpload`, `MediaImageThumbnail`, existing dialogs/buttons and Product dirty/recovery patterns. Change shared Media code only for demonstrated reuse and preserve Platform compatibility mode.

**Interfaces:** `ProductGallery({shopId, productId})` reads gallery; each upload slot uses existing `useDirectUpload({kind:'SHOP',shopId}, onReady)`. Persist entry UUIDs for existing entries and local slot IDs for new uploads; mutation payload contains only entry IDs, Media UUIDs and explicit clear IDs. Up to two slots upload concurrently; no second upload engine or provider SDK.

- [ ] Implement the UX brief: count/cover, ordered slots, two-upload bound, per-file progress/error/resume/cancel, replace/remove, keyboard reorder and explicit Save. Keep READY files across partial failure; require explicit removal of unresolved slots before saving remaining successes. No Media Library, pasted UUID/URL or multipart fallback.
- [ ] Preserve the original gallery/version and draft separately. On conflict/unknown outcome fetch current gallery (only with read permission), compare ordered entry/Media identities and explicit SKU clears, then let the owner use current or retry reviewed data with its version. Match server-generated new IDs by canonical Media UUID/order, not by retrying creation. A 403/offline recovery preserves unknown outcome/draft.
- [ ] Guard navigation while draft/upload/recovery exists, fence late results by full context, and prevent response callbacks from erasing edits typed during an in-flight save. Disable conflicting local actions during submission rather than adding mutation orchestration abstractions.
- [ ] Component tests cover upload order under out-of-order completion, partial failure/cancel, ten-entry bound, replace count warning, referenced removal with explicit clearing, discard cancellation, stale/uncertain recovery, readonly/no-Media capability variants and same-principal Shop/session changes with late callbacks. Assert no delete API is called.
- [ ] Run affected Product/Media tests, lint/typecheck; commit: `feat(backoffice): add ordered Product gallery editing`.

## Task 6: SKU image picker and publication actions

**Files:** Modify `ProductVariants.tsx`, `SkuEditorPanel.tsx`, `ProductDetailPage.tsx`, `ProductListPage.tsx`, Product API/locales and existing tests; create focused `ProductPublicationActions.tsx` and `.test.tsx`. Reuse the existing generated client and feature query keys.

**Interfaces:** SKU image selection consumes saved `ProductGalleryView.entries`, sends `SkuImageRequest` and updates the canonical SKU snapshot from mutation/recovery, including write-only mutation-result rows. Publication actions consume `ProductPublicationView` and send an explicit target with original expected version.

- [ ] Add SKU image/cover-fallback picker with existing gallery previews; retain separate unsaved status/barcode/price drafts. Record which operation failed, compare all fields relevant to that operation, and reconcile dirty sibling sections before adopting a newer Product token. A successful image save cannot silently authorize overwriting stale price/details, or vice versa.
- [ ] Show real stored publication badge, separate effective visibility and publish-blocker feedback; add explicit confirmation for archive/unpublish and clear restore-to-draft action. Do not claim a private/PENDING Shop's Product is storefront-visible. Refresh/invalidate related Product/SKU/gallery queries after accepted writes without discarding drafts or remounting by version.
- [ ] Respect permission matrix: read-only view; write-only known-ID/version operations and mutation results without hidden GET/recovery; no-read cannot browse a gallery picker. Product readers see snapshots without Media permission. Upload capability is separate from reference management.
- [ ] Tests cover image save alongside dirty price/barcode, original-token retention across refetch, correct operation retry, canonical summary updates in read/write-only flows, fallback/placeholder, publication confirmations/blockers, stale/uncertain writes and missing capabilities. Check EN/VI long copy, keyboard/focus and draft preservation on locale/theme change.
- [ ] Run frontend regression suite, generation/drift, lint/format/build; commit: `feat(backoffice): add SKU images and Product publication actions`.

## Task 7: Migration, release handoff and P3 acceptance evidence

**Files:** Update `docs/03-architecture/ecommerce-product.md`, `docs/03-architecture/ecommerce-shop.md`, `docs/03-architecture/media-service.md`, `services/ecommerce/README.md`, `web/backoffice/README.md`, `web/backoffice/PRODUCT.md` and this plan. Update milestone documentation only to correct durable capability boundaries; do not duplicate live issue/Project status or mark open gates passed.

- [ ] Record shipped schema, atomic commands, publication table, snapshot/visibility decisions, bounds and error codes concisely in canonical owners. Keep DESIGN tokens unchanged. Document the superseded #44 wording; updating GitHub itself needs separate authorization.
- [ ] Deployment: rehearse populated V8→V9; deploy schema/backend before generated-client UI. Drain/replace **all** old Ecommerce writers before enabling publication commands: pre-#44 SKU code cannot enforce last-active-PUBLISHED integrity. Do not run old writers after PUBLISHED rows exist. On failure disable new publication writes and fix forward while keeping guards/Media recovery; never drop gallery/history or roll back to an unenforcing writer.
- [ ] With Direct Upload disabled, existing Product/SKU/publication reads and local edits remain usable; new uploads show an unavailable state. Integration tests use storage fixtures/isolated services. Enable live uploads only after separately authorized provider/security gates; do not add fallback or claim end-to-end provider readiness from mocked tests.
- [ ] Run the proportionate checks below; fix material findings. Independently report generated/format drift, API/PostgreSQL/security/real-token evidence, browser evidence and live-provider gaps. Use read-only Sonar MCP findings if configured; no automatic full scan or status changes.
- [ ] Manual browser→BFF acceptance with real Owner session: metadata→sparse SKUs→price/activate→gallery partial upload/reorder→SKU image→publish→last-active rejection→unpublish/archive/restore; gallery is optional for publish. Exercise two same-owner Shops, another Owner and a non-owning Platform admin, session changes, offline/409 recovery, missing Media permissions and deleted-image placeholders. Verify 360/760/1280px, 200% zoom, keyboard, EN/VI, Light/Dark.
- [ ] Commit scoped durable docs: `docs(product): document gallery and publication integrity`. P3 exit is owner acceptance of integrated evidence, not completion of checkboxes or a passing unit suite. No push/PR/merge without authorization.

## Verification commands and expected evidence

Use existing wrappers/toolchain; resolve installed package-manager execution exactly as the repository supports. Do not install dependencies to run this plan.

```powershell
# Root; after V9, regenerate jOOQ using the existing disposable-DB harness.
./tooling/scripts/codegen-ecommerce.ps1

# Root; narrow cycle after codegen. These must execute real PostgreSQL tests.
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC'
./services/ecommerce/mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress '-Dtest=EcommerceOpenApiContractTest,MediaMetadataTransportTest' '-Dit.test=ProductGalleryMigrationIT,ProductGalleryIT,ProductMediaAssignmentIT,ProductMediaTokenFlowIT,ProductPublicationIT,ProductManagementIT,ResourceServerSecurityIT' verify

# Backoffice cwd; inspect the actual packageManager/scripts before execution.
pnpm generate:api
pnpm exec prettier --check src/features/products src/features/media
pnpm lint
pnpm test
pnpm build

# Root; ensure regeneration does not unexpectedly change contracts/generated files.
git diff --check
```

Expected: migration preserves V8 data; targeted ITs pass with actual execution counts and no silently skipped containers; existing Product/SKU/catalog/Platform Media regressions pass; frontend generation is deterministic and lint/tests/build pass. Package Identity/Media prerequisites for real-token tests using their existing documented build commands; report the actual return-hop execution, not merely a fixture class name. Browser/provider checks remain separate and need an authorized running environment.

## Plan approval and execution

The three compatibility decisions at the top are owner-confirmed. The transition table, stable-entry replacement semantics, explicit clear-all command and UX composition are concrete proposals for approval of this plan. No application files, dependencies, provider settings or GitHub metadata have been changed while planning. Implementation starts only after plan approval and the required execution/worktree choice; do not infer authorization to push, merge or start live-provider work.

## Implementation evidence

The working tree contains Tasks 1-6 and the Task 7 documentation changes. The original checklists above include commit and manual acceptance steps. They remain open pending owner review. No GitHub metadata, live storage settings or credentials were changed.

- V9 was exercised on a populated V8 database. Product root serialization tests cover competing publication, gallery, SKU image, price, options and metadata writes. The fixture resets dependent Product tables in the disposable seed database.
- Local builds regenerate Identity, Media and Ecommerce jOOQ types and package both producer JARs before Ecommerce integration tests. The issued-token fixture starts real Identity and Media processes, with Ecommerce serving both gallery and ownership endpoints. Fixtures seed Media rows without contacting a provider.
- The return-hop test covers two Shops with the same owner, a foreign Shop, missing audience and missing permission, retained snapshots after deletion, service outage and restart. A test filter delays the real Shop access leaf for eight concurrent assignments. It checks overflow rejection, bounded failure, local gallery availability and subsequent verification. This does not measure Platform or background recovery throughput under load.
- Browser tests with fixtures and HTTP component tests are separate from acceptance with a real BFF session. Manual acceptance still requires the owner journeys, full keyboard and assistive technology checks, native zoom, live provider authorization and release sequencing above.

### Verification on 2026-12-26

- Clean code generation passed for Identity, Media and Ecommerce. The combined script stopped at Spotless after the return-hop test edit. After formatting, full Ecommerce Maven verify ran separately against those outputs and passed 36 unit and 134 integration tests with zero skipped, including PostgreSQL, security, contract and real-token tests.
- Backoffice passed 272 tests in 52 files with two workers after Maven exited. Earlier runs under load had intermittent route timing failures. No timeout was increased. Lint, Product/Media Prettier and production build passed. Vite warned about bundle size. Regenerating the browser client produced identical file content.
- Headless Chrome loaded Product detail with fixture responses and broken image URLs in EN and VI, Light and Dark, at 360, 760 and 1280 CSS pixels. Document width matched the viewport for all 12 cases. This check covers layout only. The local BFF session endpoint was unreachable.
