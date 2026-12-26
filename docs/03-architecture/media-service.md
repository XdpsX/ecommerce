# Media Service

Media is a standalone Spring MVC resource server. It owns image metadata, generated Cloudinary object identities, upload/deletion operation state and cleanup retry records in the `media` database. Identity owns user accounts, permissions and token issuance. Ecommerce consumers may store Media UUIDs as independent image references; neither service reads the other's database.

The `asset` feature groups its domain, application services, ports, models, exceptions and technical adapters. Spring properties and bean/security composition live under root `config`. Service-wide HTTP problem handling lives in `shared/error`. Asset adapters and business exceptions retain their feature owners. Media application services receive immutable image, lifecycle and direct-upload settings snapshots mapped from the bound service properties.

## API and access

The service accepts one JPEG or PNG through `POST /api/admin/media`, returns protected metadata from `GET /api/admin/media/{id}`, and accepts asynchronous deletion at `DELETE /api/admin/media/{id}`. The retired `POST /api/admin/media/{id}/download-link` route is not available. The contract is [`contracts/openapi/media.yaml`](../../contracts/openapi/media.yaml).

Platform routes require a signed RS256 JWT with the configured Identity issuer, `media-api` audience, `media.api` scope and operation permission (`media:upload`, `media:read` or `media:delete`). Shop routes additionally require `ecommerce.api`, `ecommerce-api` audience and operation-specific `shop-media:*` permission, then verify current Shop ownership through Ecommerce. Roles alone do not grant access. `uploadedBy` records the actor; it is not ownership.

New canonical multipart and direct uploads use Cloudinary `image/upload`; eligible READY images expose Media-generated stable HTTPS original and bounded thumbnail/preview URLs. Public bytes are separate from protected Media metadata and management. Existing `authenticated` identities remain recoverable but have no public delivery snapshot until an explicitly authorized transition. Public delivery/cache behavior requires isolated-account verification before rollout. No signed download-link endpoint or application fallback exists.

## Upload validation and lifecycle

Media keeps asset code under `asset/domain`, `asset/application` and `asset/adapter`. The controller lives in `asset/adapter/web`; application services, ports, models and semantic failures live under `asset/application`; provider, JDBC and cleanup integrations live under `asset/adapter`.

The service bounds multipart input to 5 MiB, checks JPEG/PNG signatures, reads image dimensions before pixel decode, limits each side to 10,000 pixels and total area to 20 megapixels, and uses a bounded decoder semaphore. It re-encodes decoded pixels to strip metadata and applies JPEG EXIF orientation before storage. Provider calls use a 30-second default wait bound, four concurrent workers and a bounded queue of sixteen; a timeout bounds Media's wait but cannot establish that Cloudinary cancelled an operation already received. The proposed output limit is configurable at 4 MiB; output size and decoder concurrency need load/resource benchmarking before production enablement.

Before provider I/O, Media commits an `UPLOADING` row with a UUID-generated object identity. Provider I/O runs outside the database transaction. Only a successful upload followed by an identity/type/format inspection can transition the row to `READY`. If the outcome is uncertain, the row remains a cleanup tombstone and is never reported as a successful upload.

Deletion first commits `DELETE_PENDING`; new links are denied immediately. A scheduled worker claims bounded rows with `FOR UPDATE SKIP LOCKED` and a lease, calls Cloudinary outside the database transaction, then conditionally records completion. An expired outstanding lease is eligible for reclaim independently of retry backoff and receives a new lease token; stale workers cannot complete work under the old token. Errors use exponential backoff with jitter capped by configuration. A definite not-found result completes ordinary deletion; for an uncertain upload, not-found is not proof that an in-flight upload cannot appear later, so the tombstone is retained and the exact object identity is reconciled again.

Cleanup attempts and sanitized error categories remain in the database for operator inspection. Investigate persistent pending rows, credential/rate-limit failures and old ambiguous-upload tombstones before considering any manual action. Do not purge tombstones or delete by folder/prefix. READY images have no automatic unused-image TTL. Explicitly authorized deletion remains available regardless of consumer references, as described below.

## Consumer image references

**Approved policy, 2026-11-13 (Issue #23):** Media operates independently of Ecommerce. Ecommerce owns nullable `imageAssetId` references, including Category images. Media may delete an asset without checking Category or other Ecommerce references. A stored reference does not guarantee continued asset availability.

Issue #49 verifies new or changed Category/Brand assignments as PLATFORM + READY outside the local write transaction, then persists the canonical Media UUID and three Media-generated public URL snapshots in the consumer database. Ordinary reads use only this local snapshot and do not need Media permissions or availability. The UUID remains identity; URLs are replaceable delivery data. Assignment proves availability only at that moment; concurrent or later deletion is allowed. A missing or unavailable image is handled by the consumer with a placeholder and does not invalidate the Category/Brand or require clearing its reference. Persist no provider IDs or expiring download URLs.

Replacing/removing an image reference or deleting a Category does not request Media deletion. Attachment reservation, cross-service reference tracking, deletion protection and Media Library UI are outside Issue #23. READY remains an upload state, not an attachment state; unreferenced READY assets remain retained until explicitly deleted. No shared database transaction or reference-based orphan cleanup is introduced. This policy supersedes the earlier requirement to establish deletion protection before storing durable references.

## Local operation and verification

The local Compose initialization creates a separate `media` database on the existing PostgreSQL server. Existing volumes require running `init.sql` manually once. Start the service from the repository root with the `local` profile and provide the root `.env` values; valid Cloudinary credentials are required to start the production adapter. Maven `verify` runs real-PostgreSQL lifecycle ITs with Testcontainers and parses the OpenAPI contract with external common error references.

The Identity-to-Media integration fixture uses a storage fake to exercise the real token journey and Media authorization. A separate adapter test sends actual SDK requests to an isolated local HTTP server and checks provider request/response assumptions. Neither proves that a real Cloudinary account denies unauthenticated originals and derivatives or enforces URL expiry. Those checks require an isolated account and are not claimed as passed by automated CI.

## Direct upload backend

[ADR-0003](adr/0003-media-direct-upload-cloudinary-a1.md) selects Cloudinary A1 and closes feasibility investigation. The backend adds batch intent creation, creator-bound complete/status, independently verified finalization, bounded reconciliation and an optional signed-notification scheduling endpoint. Existing intent `owner_id` means its creator, not Shop ownership. The direct feature is disabled by default and production enablement remains subject to release verification. Existing multipart endpoints, Java canonicalization, persistence and cleanup behavior above remain unchanged.

The durable [direct-upload security and operations specification](media-direct-upload-security-operations.md) records D2/D4 evidence, accepted JPEG COM/PNG text/provenance metadata retention, APNG exclusion, signed eval requirements, replay/raw fanout residual risk and recovery limits. Direct uploads do not claim Java-equivalent canonicalization. READY means the expected provider identity passed source/final evidence checks; it does not mean Product attachment. Unreferenced READY assets are retained.

`MEDIA_DIRECT_UPLOAD_ENABLED=true` enables the direct API and recovery worker only after deployment review. Keep it false until the release checks pass. `MEDIA_DIRECT_UPLOAD_ISSUANCE_ENABLED=false` or the durable `media_upload_controls.issuance_enabled` latch can stop new signatures independently while recovery continues. Restore the database latch only after investigation. The implementation details and operator SQL are in the [service README](../../services/media/README.md#direct-upload-backend-disabled-by-default).

The hourly PostgreSQL provider-call counter applies to direct-upload inspection/discovery/deletion only. Thirty of the default 120 calls are reserved for direct-upload recovery. Existing multipart operations stay outside this counter and retain their current behavior, executor and timeout settings.

## Approved Media ownership direction

**Issue #49 implementation:** Media enforces immutable PLATFORM/SHOP scope in persistence and HTTP authorization. [ADR-0004](adr/0004-multi-vendor-ownership-foundation.md) retains Media as file infrastructure using its own database and Cloudinary. It is not a DAM, reusable asset library, Product content manager or attachment registry. No S3 migration, library/picker, sharing, transfer, deduplication, reference counting, generic attachment service or automatic asset deletion is implied.

Assets and Upload Intents gain immutable **PLATFORM** or **SHOP(shopId)** ownership, with scope constraints and application/database immutability guards. Creator/uploader remains a separate actor. PLATFORM has no Shop ID; SHOP requires one, without cross-database FK. Creator-bound intent complete/status additionally requires the current authorized Shop context. Worker finalization derives scope from the locked persisted intent, never browser/webhook assertions. Preserve provider identities, leases, verification/recovery and cleanup semantics.

Existing `/api/admin/media` operations are PLATFORM-only, even for a principal who can administer both Platform and Shops. Shop operations require their own operation permission, current Ecommerce Shop ownership and a same-Shop row predicate. Neither a broad Platform permission nor ownership of Shop A authorizes a Shop B asset/intent. Direct-intent/complete/status, protected metadata and explicit delete are scoped; Shop multipart and download-link routes are absent.

**Ownership controls management; content visibility controls viewing.** Shop management remains scoped. Category/Brand records contain public image delivery snapshots, so authorized business readers do not need Media management permissions to display them. This is distinct from protected metadata and deletion. Do not grant Owners broad Platform Media permissions. Ecommerce owns business visibility; Media does not store Product publication state or introduce a general ACL framework.

Platform Category/Brand flows verify **new or changed SET** references as PLATFORM + READY outside the Ecommerce transaction, followed by local version validation. KEEP preserves the existing reference/snapshot; REMOVE/unrelated metadata updates remain available during Media outage. Unchanged same-ID SET may normalize to KEEP. Verification is a point-in-time check, not deletion protection. Missing assets render placeholders; never delete files automatically because a form was canceled, replaced, removed or failed.

The Product gallery is upload-only and requires same-Shop SHOP + READY assets. A global `UNIQUE(media_id)` across **current gallery associations** prevents simultaneous cross-Product attachment. It is not a lifetime ban, historical/tombstone association registry or cross-service reference tracker. SKU image references must belong to the same Product gallery. Ecommerce V9 enforces these associations. Independent explicit Media deletion remains allowed regardless of references; READY files have no unused-file TTL.

## Cross-service verification

Approved narrow checks reuse multi-audience **user** access tokens through trusted, server-configured service destinations. Each recipient independently validates issuer/signature/time, its own audience and applicable scope/operation permissions. Scope alone grants no business authority; principal comes from validated `sub`. No actor headers, request-controlled destinations/redirects, bearer/signed URL logging or weakened JWT checks. No new machine authentication, Authorization Service or policy projection framework without a concrete blocker.

For Shop Media, Media enforces its own operation authorization and asks an Ecommerce leaf access operation to verify current ownership. The leaf checks Ecommerce authorization and current Shop ownership without remote calls back to Media/Identity. Fail closed for unavailable/invalid verification. Invalid credentials/delegation, missing operation permission, inaccessible resource and dependency unavailability remain distinct 401/403/scoped 404/503 outcomes under Problem Details. No automatic unsafe-write replay.

Use bounded connect/overall timeouts and finite connection pools, inflight limits, admission queues and acquisition budgets. Perform remote checks outside database transactions and provider lease locks. Business non-recursion alone does not establish resource safety.

CR #49 must test the **actual Media→Ecommerce** path using real-issued tokens and concurrent protected requests: slow/unavailable verification, pool exhaustion/admission overflow, timeout propagation, connection/permit release, isolation of unrelated Platform/recovery work and recovery after availability returns. Reject unverified work before signature/provider/delete side effects. Test the actual **Ecommerce→Media→Ecommerce** gallery assignment separately under concurrency. The earlier one-hop test covers only Media ownership verification.

## Migration and readiness gates

Keep four evidence categories separate:

| Readiness | Required evidence / boundary |
| --- | --- |
| Implementation | Approved scope, available dependencies and explicit execution authorization; development does not require access to an existing deployment DB |
| Migration rehearsal | Disposable real-PostgreSQL upgrade from Media V1/V2, representative legacy data, constraints/immutability and recovery/Platform regression tests; required for #49 and phase acceptance |
| Actual existing-data rollout | Identified authorized target, verified provenance and resolved unknown classifications, sanitized row counts/fingerprints, backup/recovery, controlled cutover and post-migration validation |
| Live provider enablement | Actual Cloudinary original/derivative denial, signed-link expiry and existing direct-upload release gates; mocks/fixtures do not establish provider readiness |

Rehearsal includes PENDING/COMPLETED/REJECTED/EXPIRED intents, READY assets, provider-uncertain/deletion states, cleanup/tombstones/discovered objects and active/expired leases. Preserve UUIDs, provider identities, metadata, audit/version information and pending intent compatibility. Add migrations; do not rewrite V1/V2, reset databases or use repair/file deletion to make upgrades pass.

Before migrating existing data, obtain authorized read-only inventory and classify it from provenance; do not assume all rows are PLATFORM or infer Shop from uploader. Pause new issuance while retaining required recovery, drain old operations and replace **all** unsafe API/worker nodes. Deploy enforcing readers/workers/guards and validate the backfill before Shop operations are enabled. Missing deployment access is an operational preflight limitation, not a development blocker or evidence of empty databases.

Once SHOP records exist, rollback to a pre-isolation Media binary is prohibited. Disable new issuance/Shop operations while retaining enforcement and recovery, then fix forward. The existing independent issuance flag/latch can stop signatures without disabling recovery; switching off the entire direct feature also stops its recovery worker. Do not infer live deployment/provider authorization from phase acceptance: a provider feature may remain disabled until its separate gates pass. Preserve all [ADR-0003 findings](adr/0003-media-direct-upload-cloudinary-a1.md) and [direct-upload security/operations requirements](media-direct-upload-security-operations.md).

## Product gallery consumer

Product gallery assignment uses the existing Shop metadata GET with the same multi-audience user token and bounded transport, including Media's existing Ecommerce ownership leaf. Ecommerce verifies only new/replaced SHOP/READY assets and persists UUID plus verified public delivery snapshots under its own Product version. Ordinary Product/SKU reads, retained-image edits, publication and image removal never resolve or delete Media. Verification is point-in-time: later independent asset deletion is allowed and broken public bytes render placeholders. See [Product integrity and deployment](ecommerce-product.md#gallery-and-publication-integrity); this consumer does not enable live Direct Upload or replace provider release evidence.
