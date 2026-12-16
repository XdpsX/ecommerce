# Issue #49 — Scoped Media Ownership and Public Catalog Delivery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Enforce immutable PLATFORM/SHOP Media management scope while delivering verified catalog images through stable public CDN URLs.

**Architecture:** Extend the existing Media Asset/Upload Intent lifecycle, Cloudinary adapters and PostgreSQL schema. Media verifies current Shop access through the existing Ecommerce leaf using the caller's issued token; Category/Brand verify new assignments and resolve image URLs outside database transactions. Keep direct upload, existing Platform multipart compatibility and independent file deletion.

**Tech Stack:** Existing Java 25/Spring services, PostgreSQL/Flyway/JDBC, Cloudinary SDK, BFF TokenRelay and React/TanStack/Orval. Reuse installed HTTP transport capabilities; a finite pooled HTTP transport is required, not a new auth framework.

**Spec:** [Issue #49](https://github.com/XdpsX/ecommerce/issues/49), including its revised public-delivery requirements (read 2026-12-16), supersedes conflicting private-delivery/M2 deferral language in [Media architecture](../../03-architecture/media-service.md), [ADR-0003](../../03-architecture/adr/0003-media-direct-upload-cloudinary-a1.md) and its security operations document. Other ownership rules in [Shop architecture](../../03-architecture/ecommerce-shop.md) remain applicable.

**Status:** Proposed plan for owner review; no implementation or deployment authorization implied. Source inspected at `1f2735aa3a51dda714bcb5299a597376a9bd5520` on `feat/49-media-ownership-public-delivery-draft`, based on merged #48/#53. Target `phase/2.5-multi-vendor-foundation`. No application checks were run while planning.

## Global Constraints

- Follow `AGENTS.md` and canonical conventions/testing/workflow; structural validation at ingress, business invariants in use cases. TDD is optional. Preserve unrelated local files and the three owner-commented #48 tests; report their exclusion rather than silently restoring or extending it.
- Scope is immutable `PLATFORM` with no Shop ID or `SHOP` with a required Shop UUID. Intent `owner_id` remains creator identity; asset uploader remains an actor, never inferred ownership.
- Direct Upload remains signed intent → browser-to-Cloudinary bytes → complete/status → trusted verification. Do not substitute backend upload; retain Platform multipart canonicalization and add no Shop multipart fallback.
- New catalog objects use Cloudinary delivery type `upload`; legacy `authenticated` identities/signatures remain recoverable. Public URLs are not management credentials and are independent of content visibility/attachment/deletion. Confidential/unknown content is never automatically exposed.
- Keep direct upload disabled by default. Preserve current byte/dimension/pixel limits, APNG exclusion, intent quotas, provider budgets/recovery reserve, leases, tombstones and issuance/recovery separation.
- No Media library/list/search/picker, asset reuse/transfer, reference counting, automatic consumer deletion, Product endpoints/schema/UI, Catalog Lookup, private Shop master preview, machine auth or generic tenancy framework.
- Development and disposable migration tests need no deployment DB. Actual-data classification/provider conversion/cutover and isolated live-provider checks each need separately authorized targets. No reset/repair of deployment databases, old migration edits, `.env` changes, push, PR, merge or issue edits during implementation without applicable authorization.

## Review Focus

- Same owner, Shops A/B: B context cannot complete/read/delete A records, even with broad Platform permissions — Tasks 1/3/6.
- Slow ownership verification, response-body stalls and pool exhaustion must release resources and never issue signatures or queue deletion without verification — Tasks 3/6.
- Legacy pending signatures and mixed provider delivery types must survive upgrade; cursor rollover/stale workers must not delete a READY winner — Tasks 1/2/6.
- A SET verification response arriving after a concurrent local edit must fail expected-version validation; KEEP/REMOVE remain usable offline — Task 4.
- Public bytes can exist before READY or after deletion; retained metadata, replay and cached bytes require honest release evidence, not URL secrecy — Tasks 2/7.

## Decisions carried by this plan

These are implementation proposals for review; issue #49 remains the product authority.

| Boundary | Proposed contract |
| --- | --- |
| Ownership model | Media-local `MediaScope(ScopeType type, UUID shopId)`; two closed values. Never deserialize ownership from a multipart/intent body; controllers derive it from fixed route + validated path UUID. |
| Provider identity | Persist expected resource type/delivery type beside public ID and verified asset ID. New objects are `image/upload`; legacy expectations follow preserved issuance/evidence. Discovered-target uniqueness includes delivery type. |
| Public image value | `PublicMediaImage(UUID id, String url, String thumbnailUrl, String previewUrl)`; HTTPS, Media-owned allowed transformations (existing 96px/480px limits), no TTL. Return null when not READY, not public or unavailable. No provider IDs/signatures in consumer DTOs. |
| Platform routes | Keep multipart `POST /api/admin/media`, protected metadata `GET /api/admin/media/{id}`, durable `DELETE`, and existing intent create/complete/status. All queries require PLATFORM. Add `POST /api/admin/media/resolve` with 1–100 distinct UUIDs and `media:read`; return only requested PLATFORM + READY public-image values. This is bounded resolution, not a library. |
| Shop routes | `/api/shops/{shopId}/media/upload-intents` and `/complete`, `/status` POST; `GET/DELETE /api/shops/{shopId}/media/{id}`. Require `media.api` + matching `shop-media:upload/read/delete`, then current Shop access; no multipart, list or download-link endpoint. |
| Cross-service access | Media relays the validated caller token to `GET /api/shops/{shopId}/access`; Ecommerce independently requires `ecommerce-api`, `ecommerce.api`, `shop:read` and current ownership. Media does not grant these implicitly or accept actor headers. |
| Business responses | Add nullable `image` to Category responses and `logo` to Brand responses using the public-image value, while retaining canonical UUID fields. Persist UUID only. Upload READY outcomes/metadata also include `image`. |
| Consumer behavior | Page/list/detail/edit responses resolve relevant UUIDs in bounded batches after local transactions; no per-row HTTP or Cloudinary inspection. Presentation consumes URLs directly without signed-link queries/refresh. |
| Permissions | New Identity V11 grants `shop-media:read/upload/delete` for `media-api` to existing `SHOP_OWNER`. Platform grants stay unchanged; `SUPER_ADMIN` receives no implicit Shop override. Preserve role sets/client registration and require fresh sign-in after entitlement changes. |

Use one issue/plan because scope, provider identity and consumer delivery must ship together. Implement the dependent slices below; no independently deployed partial Shop capability.

### Task 0: Confirm baseline, contracts and transport limits

**Files to inspect:** `services/{media,ecommerce,identity,backoffice-bff}/{README.md,pom.xml}`, `contracts/openapi/{media,ecommerce,backoffice-bff}.yaml`, `web/backoffice/{PRODUCT.md,DESIGN.md,package.json}`, existing Media security/lifecycle tests and `.github/workflows/media-ci.yml`.

**Interfaces:** consumes the merged #48 baseline; produces the confirmed API/limit inventory used below.

- [ ] Recheck branch/base, working tree and live issue revisions. Preserve untracked #48 plan/spec, Serena and JVM logs. Do not create another branch/worktree without the applicable consent.
- [ ] Check installed HTTP dependencies and Context7 documentation before writing transport/Cloudinary APIs. Prefer a dedicated Apache HttpClient 5 pool (already transitive through Media's `cloudinary-http5`); declare the Boot-managed direct dependency only in services actually using it. Do not copy the existing unpooled Identity verifier as proof of finite connection safety.
- [ ] Pin transport defaults: 8 connections total/per trusted downstream, 8 admitted operations, no admission queue (overflow returns safe 503), connection acquisition ≤100ms, connect ≤1s, whole operation ≤3s including headers/body, metadata body ≤64KiB and batch-resolution body ≤256KiB. Disable redirects and automatic retries. Enforce cancellation/stream closure across the full deadline; do not rely only on a socket/read timeout. Separate these resources from provider/recovery pools.
- [ ] Confirm exact property bindings in `config/MediaProperties.java`, Ecommerce configuration and local-container origins. Proposed trusted origins: `media.ecommerce-uri` / `MEDIA_ECOMMERCE_URI`, `media.base-uri` / `ECOMMERCE_MEDIA_URI`. Reject userinfo/query/fragment/arbitrary paths; production uses trusted HTTPS origins. Record configured budgets in the owning README during Task 7.
- [ ] Run applicable baseline commands from Task 6 when implementation starts; record first failures and existing exclusions. This plan does not supply a passing baseline.

### Task 1: Expand, classify and enforce immutable scope/provider identity

**Create:**
- `services/media/src/main/resources/db/migration/V3__media_scope_and_provider_identity.sql`
- `services/media/src/main/resources/db/migration/V4__enforce_media_scope.sql`
- `services/media/src/main/java/com/ecommerce/media/asset/domain/MediaScope.java`
- `services/media/src/test/java/com/ecommerce/media/asset/adapter/persistence/MediaOwnershipMigrationIT.java`

**Modify:** `asset/domain/{MediaAsset,MediaUploadIntent}.java`, `asset/application/port/{MediaAssetRepository,MediaUploadIntentRepository}.java`, `asset/adapter/persistence/{JdbcMediaAssetRepository,JdbcMediaUploadIntentRepository}.java` under `services/media/src/main/java/com/ecommerce/media/`; existing `MediaUploadIntentPersistenceIT.java`.

**Interfaces:** repository operations receive `MediaScope` explicitly; intent lookup/claim receives creator UUID + scope + intent UUID. Finalization copies scope from the locked persisted intent and checks its lease/version, not a supplied `MediaAsset` scope.

- [ ] V3 adds nullable ownership columns without a PLATFORM default, expected provider resource/delivery identity, and discovery delivery-type progress. Existing IDs, provider IDs, metadata/evidence, audit/version, state, cursor, quota and lease data remain unchanged. Preserve old `owner_id` as creator. V3 installs the one-time classification guard; V4 tightens it after classification.
- [ ] Support a controlled two-stage upgrade: migrate disposable/authorized target to V3, classify legacy rows from reviewed provenance, then run V4. Fresh empty DBs need no classification. V4 fails with sanitized counts if unknown/missing/inconsistent scope/identity remains; do not silently backfill all rows as PLATFORM. Legacy rows lacking stored identity fields use verified old-policy evidence, not the new public default.
- [ ] V4 enforces NOT NULL/scope shape and database immutability of scope/shop UUID on assets and intents; reject intent-to-asset scope mismatch. Ownership guard permits one-time null→classified transition only during V3 preflight. Verify DB principal cannot bypass it through ordinary application updates.
- [ ] Change discovered-object `authenticated`-only constraint/uniqueness to permit the supported exact delivery identities. Retain resource-type/public-ID/asset-ID evidence and include delivery type in identity/progress; do not reset valid legacy cursors or collapse mixed-type targets.
- [ ] Update constructor/fake call sites in `MediaAssetService`, `MediaUploadIntentService` and existing Media tests mechanically to pass explicit PLATFORM/legacy expected identity while preserving baseline behavior. Task 2 changes new-upload delivery to public; Task 3 enables Shop routes. Do not leave this commit uncompilable or use implicit scope defaults.
- [ ] Rehearse V1-only and V2 upgrades with READY, uncertain/deletion/tombstone assets; PENDING/COMPLETED/REJECTED/EXPIRED intents; partial evidence; active/expired leases; discovered raw/image/video objects and quota/control records. Assert counts/content fingerprints for untouched columns, FK relationships and cleanup due state before/after. Missing classifications fail safely; classified fixtures enforce immutable PLATFORM/SHOP shapes and creator separation.
- [ ] Run `./mvnw.cmd -B --no-transfer-progress '-Dit.test=MediaOwnershipMigrationIT,MediaUploadIntentPersistenceIT' verify` in `services/media`. If intermediate source compatibility prevents an independent full build, complete the mechanical mapping changes here rather than disabling unrelated tests.
- [ ] Local commit after verification: `feat(media): persist immutable scope and provider delivery identity` (`Refs: #49`).

### Task 2: Public delivery through the entire existing provider lifecycle

**Create:** `services/media/src/main/java/com/ecommerce/media/asset/application/model/PublicMediaImage.java`.

**Modify:** Media `asset/application/port/{MediaStorage,DirectUploadStorage}.java`, `asset/adapter/storage/{CloudinaryStorage,CloudinaryDirectUploadStorage}.java`, `asset/application/service/{MediaAssetService,MediaUploadIntentService,MediaUploadRecoveryService}.java`, `asset/application/model/{DirectUploadPolicy,MediaAssetView,UploadIntentOutcome}.java`, repository finalization/cleanup mappings and existing storage/recovery/lifecycle tests.

**Interfaces:** storage inspect/delete accepts persisted expected identity, sign accepts an intent's persisted policy/type, discovery accepts resource type + delivery type + cursor. `PublicMediaImage` is generated only by Media for a verified READY `image/upload` record.

- [ ] Issue new multipart/direct uploads as public `image/upload`; keep `authenticated` handling for legacy intents/assets. Do not replace every authenticated literal. Preserve signed eval, trusted source/final evidence, limits and Platform Java decode/re-encode behavior; direct upload is not equivalent canonicalization.
- [ ] Replace signed download URL generation with Media-owned stable HTTPS original/thumbnail/preview construction. Public URLs need no expiry/token; allowed transforms preserve `c_limit,h_96,w_96` and `c_limit,h_480,w_480`. No SDK/provider inspection per image read. Legacy authenticated assets return no public URL until an explicitly authorized provider transition is reconciled; no silent signed-link fallback.
- [ ] Make finalization lock/reload the intent and derive immutable scope and expected identity there. Complete/status remain idempotent; stale lease holders cannot finalize, change ownership or overwrite verified winners.
- [ ] Update upload, inspect, webhook correlation, discovery, exact deletion and cleanup together. Iterate finite resource/delivery combinations with separate persisted progress; preserve old signature type. Compare the full persisted identity and canonical READY asset before deleting a discovered target, including when a completed legacy intent and an explicitly converted asset have different identities. Never delete by prefix alone.
- [ ] Extend existing adapter/lifecycle/recovery tests with mixed authenticated/public records, legacy pending completion, source-evidence mismatch, lease reclaim, late replay, alternate resource types, cursor continuation and READY winner protection. Public response URLs must have the allowed HTTPS host/transforms and no authorization/expiry values. Failed conversion is not modeled as a successful public record.
- [ ] Run focused `CloudinaryStorageTest`, `CloudinaryDirectUploadStorageTest`, `MediaUploadRecoveryServiceTest`, then `MediaAssetLifecycleIT` and intent persistence/API IT once Tasks 1–3 compose. No live provider claims from these fakes/local HTTP tests.
- [ ] Local commit: `feat(media): support public catalog delivery with mixed-identity recovery` (`Refs: #49`).

### Task 3: Scoped APIs, current ownership verification and Identity grants

**Create:**
- `services/identity/src/main/resources/db/migration/V11__shop_media_permissions.sql`
- Media `asset/adapter/http/EcommerceShopAccessVerifier.java`, `asset/adapter/web/ShopMediaController.java`, `asset/application/model/MediaResolveRequest.java` and `asset/adapter/web/ShopMediaApiIT.java` under the matching main/test roots.

**Modify:** existing Media controllers, application services/repositories, `config/{MediaConfiguration,MediaProperties,MediaSecurityConfiguration}.java`, `shared/error/{ApiProblems,GlobalExceptionHandler}.java`, `application.yaml`; Identity entitlement tests and `contracts/openapi/media.yaml`.

**Interfaces:** `EcommerceShopAccessVerifier.verify(UUID shopId, String delegatedToken): void`; scoped service methods take route-derived `MediaScope` and validated actor; creator-bound intent methods also take creator UUID. Platform resolution returns `Map<UUID, PublicMediaImage>` for at most 100 requested IDs.

- [ ] Add V11 permissions exactly as specified above without assigning roles to accounts or rewriting stored OAuth clients. Preserve audience filtering: Shop Media token recipients need `media-api` + `ecommerce-api`, `media.api` + `ecommerce.api`, relevant shop-media permission and `shop:read` for the leaf.
- [ ] Implement the trusted bounded verifier from Task 0, forwarding only validated user bearer credentials. Require leaf 204; map upstream 401→safe 401/challenge, 403→403, scoped 404→404 and timeout/redirect/malformed/unexpected response/pool rejection→503. No actor headers, response-body/credential logging or automatic replay.
- [ ] For each Shop request, check local operation permission and current Shop access before issuance, inspection/recovery triggered by the request, or deletion state changes. Verify once per requested Shop/batch, not once per intent. Remote checks occur outside local DB transactions/provider locks. Then query/claim/delete with scope + shop UUID (+ creator for intents) in SQL; no unscoped mutation after a precheck. The remote authorization is point-in-time, not a cross-service atomic guarantee. Background workers inherit persisted scope and use leases; they do not impersonate creators or depend on an expired caller token.
- [ ] Enforce PLATFORM predicates on every legacy path, including multipart metadata/delete/intent complete/status and new resolve. A dual-role/SUPER_ADMIN cannot address SHOP records through Platform routes. Mixed-ID batches return safe per-item NOT_FOUND without foreign provider/creator details; permission/dependency rejection remains a request-level failure.
- [ ] Add the scoped route table and exact safe DTOs to producer OpenAPI. Authorized metadata includes the asset's `scope`, nullable `shopId`, lifecycle status and nullable `image`, enabling consumers to verify PLATFORM + READY without provider identities. Keep metadata/deletion protected even though bytes are public. Remove the download-link route/model/TTL only after Tasks 4–5 eliminate all catalog consumers; do not remove `media:read`.
- [ ] Extend `MediaUploadIntentApiIT`, `IdentityMediaFlowIT` and new `ShopMediaApiIT`: Creator C owns A/B, another creator in A, foreign Owner D, non-owning Admin, dual-role and Owner with no Shop; cover valid operations, missing scope/audience/permission, creator mismatch, A-ID via B, legacy bypass and loss of ownership. Assert no signature/provider/delete side effects on rejection. Real-issued-token dependency proof is Task 6, not replaced by mocked JWT tests here.
- [ ] Local commit: `feat(media): authorize platform and shop management by immutable scope` (`Refs: #49`).

### Task 4: Category/Brand assignment checks and bounded response enrichment

**Create:** Ecommerce `category/adapter/http/CategoryMediaClient.java`, `brand/adapter/http/BrandMediaClient.java`, `shared/model/PublicMediaImage.java`, `config/MediaClientConfiguration.java` under `services/ecommerce/src/main/java/com/ecommerce/api/`.

**Modify:** feature controllers/services, `category/application/model/CategoryView.java`, `brand/application/model/BrandView.java`, feature errors, `application.yaml`, producer OpenAPI; existing `CategoryManagementIT.java`, `BrandManagementIT.java` and contract tests. Add focused consumer adapter tests beside their actual adapters only for HTTP failure/budget behavior.

**Interfaces:** each feature-owned client exposes `verifyPlatformReady(UUID assetId, String token): void` and `resolve(List<UUID> ids, String token): Map<UUID, PublicMediaImage>`. Share only the genuinely technical configured bounded transport/DTO, not a generic assignment framework. Controllers obtain the token from validated authentication; do not add token fields to requests or log them.

- [ ] On create with an image and changed SET, verify protected Media metadata is PLATFORM + READY before starting a write transaction. Treat inaccessible/non-READY/SHOP assets as safe assignment rejection; dependency failure is 503. A public URL alone never authorizes assignment. Same-ID SET normalizes to KEEP after reading current state.
- [ ] Remove Brand's class-level transaction wrapping external I/O; keep explicit transaction boundaries for local commands/read methods. Use a focused `TransactionTemplate` for affected create/update commands (Category already has one for create), avoiding self-invoked transactional methods. Read current state/version, verify remotely, then reload/recheck expected version inside the write transaction. Category create's structure retry reuses the verified asset decision; no remote call per retry. No extra service interface/impl pair.
- [ ] KEEP, REMOVE, no-image creation, unrelated metadata, delete, hierarchy operations and local Shop Profile never require successful Media calls to write. No consumer mutation deletes files. Preserve existing version/no-op/audit/conflict semantics.
- [ ] Enrich returned Category `image` / Brand `logo` after local transactions, deduplicating UUIDs per response. One Media resolve call per ≤100 IDs; larger hierarchy snapshots use sequential chunks under a single 3s enrichment deadline, stop on failure/deadline and leave unresolved images null. Never fan out per row, hold DB transactions during resolution, or persist URLs. Skip resolution entirely when the caller lacks `media.api`/`media:read`; keep local business results available. No permanent negative cache.
- [ ] Verify a Media outage still permits KEEP/REMOVE and returns canonical saved metadata with nullable image presentation; missing/deleted/nonpublic assets render placeholders. Resolve errors must not turn a committed update into an apparent failed write. Verify new SET failure causes no local write and concurrent local edits during verification cause the established version conflict.
- [ ] Add focused tests for PLATFORM READY success, SHOP/non-READY rejection, no-call KEEP/REMOVE, race/version recheck, deletion after verification, one batch per page, repeated IDs, hierarchy deadline and caller without Media permission. Preserve Category hierarchy semantics and Brand contain presentation.
- [ ] Local commit: `feat(ecommerce): verify platform media assignments and resolve public images` (`Refs: #49`).

### Task 5: Narrow BFF routes, scoped upload hook and direct image presentation

**Modify:** `services/backoffice-bff/src/main/java/com/ecommerce/backoffice/config/{GatewayConfiguration,BffSecurityConfiguration}.java`, existing boundary filter only where required; `contracts/openapi/backoffice-bff.yaml`; `web/backoffice/src/features/media/{api/media.ts,hooks/useDirectUpload.ts,components/MediaImageField.tsx,components/MediaImageThumbnail.tsx,index.ts}`; Category image field/thumbnail/list/form compositions and Brand form/list; Media/provider and consumer tests. Regenerate `web/backoffice/src/shared/api/generated/` with Orval.

**Interfaces:** frontend Media scope is `{ kind: 'PLATFORM' } | { kind: 'SHOP'; shopId: string }`. `useDirectUpload(scope, onReady)` reports verified `{ mediaId, image }`; its operation snapshot captures scope, subject/session and entry lifetime before intent issuance. Image components receive public-image values rather than fetching a link from an asset ID.

- [ ] Allow only exact required Shop Media paths/methods under `/api/media/shops/{shopId}/media/...`, plus Platform protected metadata needed for recovery. Use fixed trusted upstream/rewrite, CSRF for unsafe requests and server TokenRelay. Strip incoming Authorization, cookies, actor/forwarded identity and CSRF headers; remove downstream Set-Cookie. Explicitly deny generic Media proxying, Shop multipart and obsolete download-link paths. Expose no library/delete UI; required DELETE API remains narrowly routed/protected.
- [ ] Update browser contract first, generate clients, then route Media API calls by the frozen scope value. Pending-intent recovery stores its original scope and creator context; status/complete must never resolve against a mutable active Shop. Confirmed switch/logout fences all upload/status/preview/toast callbacks; canceled dirty navigation preserves workflow. No session-generation bump for ordinary Shop switches.
- [ ] Use public original/thumbnail/preview URLs from business responses and verified READY results. Preserve lazy image loading, `object-contain` for Brand and cover for Category, accessible alt/placeholder/error states. An image load failure stays a placeholder; no signed-link refresh, OAuth credentials or image-byte proxy. Do not accept arbitrary URL form fields or build Cloudinary URLs client-side.
- [ ] Remove `createMediaDownloadLink`, query keys/hooks/expiry checks, obsolete mocks/models and `MEDIA_DOWNLOAD_LINK_TTL` bindings across Media/BFF/frontend/contracts once references are gone. Keep signed upload parameters and their expiry handling. Scan source/config/docs for surviving legitimate uses before deleting; document any retained legacy management-only behavior.
- [ ] Extend `useDirectUpload.test.tsx`, `providerUpload.test.ts`, `MediaImagePresentation.test.tsx`, Category image tests and `BffFlowIT`: browser bytes go to provider only; stable URLs cause zero download-link requests; old A completion/error/recovery cannot touch B or reentered A; cancel preserves scope, explicit resume uses original endpoint; session/CSRF errors remain safe. No new Shop Media screen or automated E2E suite.
- [ ] Local commit: `feat(backoffice): use scoped uploads and public catalog image URLs` (`Refs: #49`).

### Task 6: Real-token isolation, bounded concurrency and complete verification

**Create:** `services/media/src/test/java/com/ecommerce/media/adapter/web/ShopMediaCrossServiceIT.java`.

**Modify:** `IdentityMediaFlowIT.java`, `BffFlowIT.java`, `.github/workflows/media-ci.yml`, affected backend contract tests; Media POM only if needed to pass packaged fixture paths. Extend the existing packaged Identity/Testcontainers lifecycle rather than adding a general test framework.

**Interfaces:** fixture starts actual Identity, Ecommerce and Media resource servers with separate disposable DBs and a provider fake; actual multi-audience tokens traverse HTTP Media→Ecommerce. No fake ownership server is accepted for the real-token proof.

- [ ] Build packaged Identity/Ecommerce prerequisites explicitly. Update Media CI path filters to include Ecommerce source/contracts required by the new fixture, build/codegen Ecommerce with the existing Maven/Testcontainers script and locate jars deterministically. CI must not depend on stale developer jars/generated sources.
- [ ] Test authorized Owner C with A/B, foreign D, another creator, Admin nonowner and dual-role with actual issued tokens. Assert audience-filtered grants, leaf authorization, local scope/creator constraints, trusted scope inheritance and disabled-direct behavior. Prove old Platform routes cannot address SHOP UUIDs and spoofed actor headers do not change the principal.
- [ ] Against the real Ecommerce listener, use bounded fixture-only blocking at the ownership repository/leaf to hold responses and exhaust Media's dedicated verifier pool/admission. Also exercise connection refusal, stalled headers/body and malformed/redirected responses in focused transport tests. Record admitted/inflight/queued/socket counts; reject overflow within the acquisition budget, finish within overall deadlines, release permits/connections, and recover after unblocking. Platform local reads, provider recovery and unrelated traffic remain available. Assert zero signature/delete side effects for all unverified calls.
- [ ] Run migration fixtures and mixed-type recovery from Tasks 1–2 alongside the scoped API and consumer tests. Test that no remote call starts with a local write transaction/provider lease lock held; keep assertions on observable writes/resource release, not arbitrary class structure.
- [ ] From repo root with Java 25/Docker and process-local UTC, run and record exit codes:

```powershell
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC' # restore the previous value afterwards
& .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress verify
& .\tooling\scripts\codegen-ecommerce.ps1 # builds Identity, codegens disposable DB, verifies Ecommerce
& .\services\ecommerce\mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress -DskipTests package
& .\services\media\mvnw.cmd -f services/media/pom.xml -B --no-transfer-progress verify
& .\services\backoffice-bff\mvnw.cmd -f services/backoffice-bff/pom.xml -B --no-transfer-progress verify
```

- [ ] In `web/backoffice`, run `corepack pnpm run generate:api`, `format:check`, `lint`, `test`, `build`; repeat generation and check generated diff is empty. Compare OpenAPI/BFF method allowlists with every new/removed route. Never disable additional failing tests to complete a checklist.
- [ ] Manually exercise the integrated browser/BFF/Ecommerce/Media Platform Category/Brand edit/upload/public preview workflow and #48 switching/session regressions; verify EN/VI, Light/Dark, mobile/keyboard. Shop API/BFF tests exercise scoped upload without inventing a Product page. Browser-to-real-Cloudinary checks need Task 7's isolated authorization; local provider stubs are not live evidence.
- [ ] Local commit: `test(media): verify real-token shop isolation and bounded dependencies` (`Refs: #49`).

### Task 7: Durable docs, rollout rehearsal and explicit release gates

**Modify:** `docs/03-architecture/{media-service.md,media-direct-upload-security-operations.md,ecommerce-shop.md}`, `docs/03-architecture/adr/0003-media-direct-upload-cloudinary-a1.md`, `docs/01-product/{roadmap.md,milestones/m1-phases.md}`, affected service/Backoffice READMEs, `.env.example`, `infra/compose/compose.yml` for approved trusted origins only, and `web/backoffice/PRODUCT.md` only for changed image behavior. Keep DESIGN tokens/layout unchanged.

**Interfaces:** implementation handoff reports the following four categories separately; no checkbox in one implies another passed.

| Gate | Required evidence and stopping condition |
| --- | --- |
| Development/integration | Scoped code, real-token HTTP tests, bounded-resource failures, contracts and browser checks. Can proceed without deployment DB credentials. |
| Disposable upgrade rehearsal | V1/V2→V3→classified→V4 on representative fixtures; fingerprints, enforced scope, lease/recovery progress and pending signature compatibility. Rehearse missing/unknown classification failure and forward recovery. |
| Authorized existing-data rollout | Identified target/account, provenance inventory, counts/fingerprints/backup; explicit classifications and exact old/new provider mapping; issuance paused while required recovery stays available, operations drained and all old API/worker nodes replaced. Unknown/private objects stop public conversion. Resume only after scope and pending-intent reconciliation; no live DB/provider writes are implied by this plan. |
| Isolated provider enablement | Anonymous public original/allowed variants, signed direct-byte transfer and trusted READY, invalid input/output, metadata retention, pre-READY/rejected/expired exposure, late replay and alternate types, cleanup/budget behavior, cache/invalidation limitations. Direct upload remains false until evidence and explicit residual-risk review permit enablement. |

- [ ] Update ADR-0003 with a dated #49 supersession note for catalog viewing/private-delivery gates, preserving A1 choice, historical negative findings and unchanged upload controls. Update canonical docs by implemented behavior; reconcile #44 private-link and #41 optional-preview guidance in repo docs only. Do not edit those GitHub issues without separate permission.
- [ ] Document V3 classification/V4 enforcement order, restoring unknown classifications from evidence, full node drain/cutover and pending legacy signatures. Describe an authorized provider conversion/replacement rehearsal preserving Media UUIDs while recording exact identity mappings and retaining old cleanup/replay targets. Do not assume Cloudinary conversion preserves public ID or asset ID; do not automatically implement conversion against a real account.
- [ ] State that legacy authenticated records have no public URL until transitioned; plan controlled cutover to avoid silently losing existing catalog previews. DB migration alone cannot make their bytes public. No fallback signed-delivery client should be reintroduced to hide an incomplete provider transition.
- [ ] Document that new direct uploads can expose bytes before READY and old accepted metadata/replay risk is not automatically acceptable publicly. If evidence is unavailable/unsafe, keep public direct issuance disabled and list the concrete blocker; do not replace A1 with private staging, backend proxy or Product publication machinery without a new decision. Existing Platform multipart remains independently supported.
- [ ] Rehearse rollback refusal once SHOP records or new provider identities exist. Safe response is stop new issuance/Shop traffic while preserving enforcing binaries and recovery, then fix forward; never roll back to a nonisolating or identity-incompatible Media binary. Deletion invalidation is best effort and cannot promise immediate removal of cached public bytes.
- [ ] Review final diff for unnecessary wrappers, duplicate validation, remote calls in transactions, secrets, stale private-link contracts and misleading readiness claims. Use Sonar read-only advisory results if branch analysis exists; no unsolicited scan. Check changed relative links and exact config/script names. Report unresolved failures and skipped gates, not fabricated completion.
- [ ] Local commit: `docs(media): document scoped ownership and public delivery rollout gates` (`Refs: #49`). No commit/push is authorized by this planning-only request.

## Acceptance traceability and handoff

| Issue #49 acceptance group | Tasks |
| --- | --- |
| Platform/Shop direct byte upload + existing multipart | 2, 3, 5, 6, provider gate in 7 |
| Scope/creator isolation and persisted finalization | 1, 3, 6 |
| Real-issued tokens and actual Media→Ecommerce leaf | 3, 6 |
| Concurrent finite pools/queues/deadlines/failure recovery | 0, 3, 4, 6 |
| Platform assignment checks + KEEP/REMOVE/outage/no-delete | 4, 5, 6 |
| V1/V2 preservation, mixed provider identity and rollout | 1, 2, 6, 7 |
| BFF/frontend late-work isolation and contract drift | 3, 5, 6 |
| Public original/variants; no signed-download/N+1 | 2, 4, 5, 6, 7 |
| Separate development/rehearsal/deployment/provider evidence | 6, 7 |
| No Lookup/preview/Product/library expansion | Global Constraints; final review in 7 |

Before execution, review the proposed API/DTO names, two-stage legacy classification and bounded transport defaults. Resolve material objections in this plan; routine implementation choices stay with the owning task. No production credentials or actual-data access are needed to approve development. Live rollout and provider enablement remain separate approval gates. P3 is not started by this plan, and #49 is not complete until its required evidence is reported.
