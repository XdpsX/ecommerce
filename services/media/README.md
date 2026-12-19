# Media Service

Media owns JPEG and PNG lifecycle metadata, immutable PLATFORM/SHOP scope and Cloudinary object identities. Verified `image/upload` assets expose stable public delivery URLs; protected metadata and deletion still require Media permissions. This does not add Product attachments, reference tracking or unused-image expiry.

## Ownership and delivery

Media V3 introduces nullable scope and exact provider identity, classification is an explicit offline operation, V4 enforces immutable ownership, and V5 permits reviewed provider identity replacement only through its maintenance CAS function with a durable audit row. Scope and Shop ownership remain immutable. Existing intent `owner_id` remains the creator; it is not a Shop owner field. Platform writes use `PLATFORM`; Shop writes use the route Shop ID after a current Ecommerce ownership check. See [canonical Media ownership, trust and readiness guidance](../../docs/03-architecture/media-service.md#approved-media-ownership-direction). Migration rehearsal does not prove actual-data rollout or live Cloudinary readiness.

For an already populated database, use the standalone maintenance entry point, not normal service startup, to inventory and classify between V3 and V4. Commands default to read-only; migration/classification/transition writes require `-Apply`, the expected target fingerprint, and the hash of the reviewed manifest. `MEDIA_DB_URL`, `MEDIA_DB_PASSWORD`, and `MEDIA_DB_USER` (or `MEDIA_DB_USERNAME`) are read from the process environment; never pass credentials as command arguments. Provider stages additionally read `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, and `CLOUDINARY_API_SECRET` from the process environment. The utility is built and launched from local compiled classes without starting Spring, schedulers or HTTP endpoints. Fresh empty databases apply V1–V5 through normal Flyway startup.

```powershell
$inventory = Join-Path $env:TEMP 'media-inventory.json'
& .\tooling\scripts\media-maintenance.ps1 -Operation inventory -Output $inventory
& .\tooling\scripts\media-maintenance.ps1 -Operation migrate -Target 3 -ExpectedTarget '<fingerprint>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation export-classification -Output '.\media-classification.json'
& .\tooling\scripts\media-maintenance.ps1 -Operation validate-classification -Manifest '.\media-classification-reviewed.json'
& .\tooling\scripts\media-maintenance.ps1 -Operation classify -Manifest '.\media-classification-reviewed.json' -PlanHash '<sha256-of-reviewed-file>' -ExpectedTarget '<fingerprint>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation migrate -Target 4 -ExpectedTarget '<fingerprint>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation migrate -Target 5 -ExpectedTarget '<fingerprint>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation validate
& .\tooling\scripts\media-maintenance.ps1 -Operation export-public-delivery -Output '.\media-public-delivery.json'
```

The exported classification is a complete row manifest, not a suggested classification. An operator must supply provenance evidence and select `PLATFORM` or `SHOP` plus the exact expected and discovery provider types for every asset and intent. Never infer Shop ownership from uploader identity. Stop if any row is ambiguous or if inventory, fingerprint or row fingerprints changed. V4 deliberately fails closed on unknown rows, invalid scope shape and mismatched intent/asset scope. Actual deployment use requires a backup, exclusive maintenance window, authorization and a reviewed recovery procedure; no deployment database is changed by this implementation.

`export-public-delivery` requires the fully migrated V5 schema. It emits PLATFORM + READY + `image/upload` Media UUIDs with the original/96px/480px URL triplets, plus PLATFORM assets whose lifecycle status is `DELETED` as explicit URL-less classifications. It does not emit non-public provider identity or credentials. A catalog UUID absent from Media requires an operator-reviewed `MISSING_VERIFIED` row in the transfer manifest; do not infer that status from an omitted export row. For an unavailable row, use null URL fields and `mappingFingerprint = SHA-256(<media UUID>|PLATFORM|<DELETED or MISSING_VERIFIED>)`. Recompute `mappingHash = SHA-256` of each `<media UUID>:<mappingFingerprint>` followed by a newline, concatenated in UUID order; then review and hash the complete JSON before import. Store it in an access-controlled operator workspace and review its target/account fingerprint before transfer to Ecommerce.

### Legacy authenticated catalog image transition

The tool only plans READY PLATFORM image rows that still use `authenticated`. Review each image for non-confidential catalog use and set `approvedNonConfidential` to `true` only for approved rows; keep the manifest in a restricted operator workspace because it contains source provider identities. Preparing a replacement mutates the provider and therefore requires a separately authorized Cloudinary target. Do not run the write stages against a real account as part of build or CI.

```powershell
$plan = Join-Path $env:TEMP 'media-public-transition.json'
$journal = Join-Path $env:TEMP 'media-public-transition-journal.json'
& .\tooling\scripts\media-maintenance.ps1 -Operation plan-public-transition -Output $plan
# Review the rows, explicitly approve only non-confidential catalog images, then hash the final manifest.
$planHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $plan).Hash.ToLowerInvariant()
& .\tooling\scripts\media-maintenance.ps1 -Operation prepare-public-transition -Manifest $plan -Journal $journal -PlanHash $planHash -ExpectedTarget '<fingerprint>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation verify-public-transition -Manifest $plan -Journal $journal -PlanHash $planHash -ExpectedTarget '<fingerprint>'
& .\tooling\scripts\media-maintenance.ps1 -Operation status-public-transition -Manifest $plan -Journal $journal -PlanHash $planHash -ExpectedTarget '<fingerprint>' -Output '.\media-transition-status.json'
# Only during the approved drained cutover window:
& .\tooling\scripts\media-maintenance.ps1 -Operation apply-public-transition -Manifest $plan -Journal $journal -PlanHash $planHash -ExpectedTarget '<fingerprint>' -Actor '<operator-uuid>' -Apply
& .\tooling\scripts\media-maintenance.ps1 -Operation export-public-delivery -Output '.\media-public-delivery.json'
```

`prepare-public-transition` durably records the deterministic `migration/catalog/<Media UUID>` destination and canonical byte SHA-256 before provider I/O. It reads private source bytes through a signed URL held only in memory, canonicalizes them with the existing image policy, uploads with overwrite disabled, and records `UNCERTAIN` if the provider outcome is lost. Resume accepts an existing destination only when the durable in-flight checkpoint matches and the anonymously fetched original has the same content digest; a pre-existing collision or unresolved uncertain outcome stops for operator review. `verify-public-transition` checks provider identity and anonymously fetches/decode-checks the original, 96px thumbnail and 480px preview. `apply-public-transition` rechecks source version/identity and destination identity, then calls the V5 CAS function in one transaction per image; V5 records the operator, manifest/target fingerprints, old metadata and resulting version. It preserves Media UUID, scope, uploader, and consumer references. Old provider assets are never deleted. The operator must still coordinate Ecommerce snapshot import and the exclusive cutover window.

## Code organization

The asset capability owns `asset/domain`, `asset/application` and `asset/adapter`. Application services, ports, models and exceptions are grouped by responsibility; JDBC, Cloudinary, scheduling and asset HTTP adapters stay under `asset/adapter`. Spring properties and bean/security composition live in root `config`. Service-wide Problem Details handling lives in `shared/error`; business exceptions remain in `asset/application/exception`. Tests mirror their implementation packages; `MediaJwtValidationTest` remains beside the configuration whose package-private bean it checks. No Cloudinary, persistence or feature HTTP component moves into `shared`.

## Local setup

From the repository root, copy `.env.example` to `.env`, set local PostgreSQL values, and provide credentials for an isolated Cloudinary environment. Media refuses to start its Cloudinary adapter without `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` and `CLOUDINARY_API_SECRET`.

```powershell
docker compose --env-file .env -f infra/compose/compose.yml up -d postgres
.\services\media\mvnw.cmd -f services\media\pom.xml "-Dspring-boot.run.profiles=local" spring-boot:run
```

The `local` profile imports the root `.env`; do not copy it into this service. Compose creates the `media` database only for a fresh PostgreSQL volume. For an existing volume, follow the [infrastructure database setup](../../infra/README.md#identity-database) and run the mounted `init.sql` as the PostgreSQL owner. Never remove volumes to apply this migration.

Configure `MEDIA_DB_URL`, `MEDIA_DB_USERNAME`, `MEDIA_DB_PASSWORD` and `MEDIA_PORT` independently from Identity. The local database may use the existing PostgreSQL role; production credentials should be scoped to Media's database. Media uses `IDENTITY_ISSUER` and `IDENTITY_JWK_SET_URI` to validate RS256 access tokens. The configured issuer must match the token issuer exactly.

## API and security

See [`contracts/openapi/media.yaml`](../../contracts/openapi/media.yaml). Platform upload requires `media.api`, `media-api` audience and `media:upload`; metadata requires `media:read`; deletion requires `media:delete`. Shop upload requires `media.api` + `ecommerce.api`, `ecommerce-api` audience and `shop-media:upload`; scoped metadata and deletion use `shop-media:read` / `shop-media:delete`. Every Shop operation checks current ownership through Ecommerce. Roles alone do not grant access. Identity V11 grants Shop Media permissions only to `SHOP_OWNER`.

Identity's existing client registration mismatch protection remains enabled. For an existing confidential authorization-code client, explicitly add Media scope from an interactive terminal after applying Identity migrations:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.server-enabled=false --identity.command=add-media-scope --client-id=backoffice-bff
```

The command only adds `media.api`; it preserves client credentials, redirect URIs, grants and other scopes. Existing token grants do not acquire the scope or permissions; authorize again for a fresh token. The operator command writes an audit record.

## Upload and deletion behavior

Media accepts one JPEG/PNG at a time, up to 5 MiB, 20 megapixels and 10,000 pixels per side. It checks the byte signature and decoded image, applies JPEG EXIF orientation, strips metadata by re-encoding and limits canonical output bytes. Input bytes, output bytes, pixel limits and decode concurrency are configurable. The default output cap and single decode permit are proposed operational settings; benchmark them for the deployment budget before enabling production uploads.

Provider upload/inspection/delete calls have a configurable 30-second timeout by default. At most four provider calls execute concurrently, with a bounded queue of sixteen waiting calls; saturated or timed-out calls fail with a sanitized storage category. The timeout bounds the adapter's wait and does not prove a timed-out provider operation was cancelled; uncertain uploads therefore remain tombstones for reconciliation. The cleanup lease and abandoned-upload threshold must both exceed this timeout.

New canonical multipart and direct uploads use Cloudinary `image/upload`. READY Platform assets return Media-generated HTTPS original, 96px-bounded thumbnail and 480px-bounded preview URLs in protected metadata. Only READY `image/upload` assets receive this triplet. Legacy `authenticated` assets remain private and return no public URL until an explicitly authorized provider transition is verified and applied. The retired download-link endpoint is not available; there is no signed-link fallback. Public bytes can remain cached beyond deletion; invalidation is best effort.

An `UPLOADING` row is committed before provider I/O. Only a verified provider response and read-after-write inspection may move it to `READY`. A timeout or uncertain provider result leaves a durable tombstone for cleanup. Deletion commits `DELETE_PENDING` first and returns 202; cleanup claims rows under a lease and retries exact generated object identities. Persistent credential, quota, rate-limit or ambiguous-upload failures remain visible through the asset row's attempt count, next-attempt time and sanitized error category. Investigate these rows and preserve tombstones; never mass-delete by provider folder or purge ambiguous rows.

`READY` assets do not expire automatically. Ecommerce stores Category/Brand UUID references and public URL snapshots independently; assignment verifies protected Media metadata but does not reserve an asset. Business reads need no Media permission or runtime Media call. Missing/deleted/unavailable bytes render as placeholders without clearing UUIDs or retrying metadata. Replacing/removing a reference or deleting a Category does not delete Media bytes. Attachment reservation, reference tracking, deletion protection and Media Library UI remain out of scope.

## Verification

```powershell
& .\tooling\scripts\codegen-identity.ps1
& .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress -DskipTests package
& .\tooling\scripts\codegen-ecommerce.ps1
& .\services\ecommerce\mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress -DskipTests package
cd services/media
.\mvnw.cmd -B --no-transfer-progress verify
```

The packaged Identity and Ecommerce applications are launched with separate disposable databases for the real Identity-token-to-Ecommerce Shop-access-to-Media path. The suite also covers image validation, JWT, OpenAPI, PostgreSQL lifecycle/migration and bounded ownership-client saturation/failure. Provider calls use fixtures, not a live Cloudinary account. These tests do not prove anonymous delivery, CDN transformation, cache behavior or cleanup invalidation in an isolated provider account.

## Direct upload backend (disabled by default)

Cloudinary A1 is selected and feasibility investigation is closed under [ADR-0003](../../docs/03-architecture/adr/0003-media-direct-upload-cloudinary-a1.md). The backend contract, additive `V2__media_upload_intents.sql` persistence, signed instructions, independent provider verification, reconciliation and optional callback are implemented. Production enablement still awaits release verification. Current multipart endpoints, Java canonicalization and cleanup behavior remain unchanged.

The administrator API adds batch create, complete and status at `/api/admin/media/upload-intents`. They require `media.api` and `media:upload`; complete/status also require creator ownership. READY is based on independently inspected provider evidence. `POST /api/media/cloudinary/notifications` is a scheduling hint and never marks an asset READY. Direct upload is disabled unless `MEDIA_DIRECT_UPLOAD_ENABLED=true`; leave it false until the [release checks and operational limits](../../docs/03-architecture/media-direct-upload-security-operations.md) pass. Enabling it also requires Cloudinary credentials. Webhooks additionally require `MEDIA_DIRECT_UPLOAD_WEBHOOK_ENABLED=true`, a server-owned HTTPS `CLOUDINARY_NOTIFICATION_URL` and a separate `CLOUDINARY_NOTIFICATION_KEY`; otherwise recovery uses polling. Backoffice reaches only allowlisted upload-intent, metadata, compatibility multipart, Shop-scoped management and deletion routes. The browser offers upload after explicit file selection; Media server controls and release checks remain authoritative.

`MEDIA_DIRECT_UPLOAD_ISSUANCE_ENABLED=false` stops new signatures while the recovery worker remains active. The database has a second issuance latch. Inspect it and the sanitized recovery log counters before restoring issuance:

```sql
SELECT control_value, updated_at
FROM media_upload_controls
WHERE control_key = 'issuance_enabled';

SELECT hour_start, call_count, recovery_call_count
FROM media_upload_provider_hourly_budget
ORDER BY hour_start DESC
LIMIT 24;

-- Restore only after investigating the backlog and provider errors.
UPDATE media_upload_controls
SET control_value = 'true', updated_at = CURRENT_TIMESTAMP
WHERE control_key = 'issuance_enabled';
```

The recovery worker logs claimed/failed work, due backlog, issuance state and oldest due age without logging intent IDs, credentials, signed fields or callback bodies. No intent/tombstone purge is scheduled. READY without a Product reference remains retained; Product attachments remain outside scope. Automated tests use fixtures and PostgreSQL; they do not verify deployed Cloudinary upload policy, public original/variant delivery, cache behavior or live webhook retries.

The hourly PostgreSQL provider-call counter applies only to direct-upload inspection/discovery/deletion. Thirty of the default 120 calls are reserved for direct-upload recovery. Existing multipart upload, inspection and deletion remain outside this counter and retain their current behavior, executor and timeout settings.

## Catalog delivery snapshot maintenance

Ecommerce owns its independent snapshot import. Run the tool from the repository workspace using the Ecommerce database environment, after its V6 migration. It never connects to Media. Export an inventory first and keep it as the reviewed baseline. The Media delivery export must cover every referenced UUID and must be reviewed for the expected Media target. The importer only accepts complete HTTPS Cloudinary mappings with the exact thumbnail/preview transforms, requires the SHA-256 of the reviewed Media export, and checks the Ecommerce target plus inventory hash. Provide an explicitly approved operator actor UUID for audit fields.

```powershell
& .\tooling\scripts\catalog-image-maintenance.ps1 -Operation inventory -Output '.\ecommerce-image-inventory.json'
& .\tooling\scripts\catalog-image-maintenance.ps1 -Operation validate-import -InventoryManifest '.\ecommerce-image-inventory.json' -ExpectedInventory '<inventoryHash>' -ExpectedTarget '<ecommerceFingerprint>' -ExpectedMediaTarget '<mediaFingerprint>' -Manifest '.\media-public-delivery.json'
& .\tooling\scripts\catalog-image-maintenance.ps1 -Operation import -InventoryManifest '.\ecommerce-image-inventory.json' -ExpectedInventory '<inventoryHash>' -ExpectedTarget '<ecommerceFingerprint>' -ExpectedMediaTarget '<mediaFingerprint>' -Manifest '.\media-public-delivery.json' -PlanHash '<sha256-of-reviewed-media-export>' -Actor '<approved-operator-uuid>' -Apply
& .\tooling\scripts\catalog-image-maintenance.ps1 -Operation verify -Output '.\ecommerce-delivery-receipt.json'
```

Imports use batches of 25 and compare each reference UUID, optimistic version, previous snapshot fingerprint and asset UUID before updating only delivery URLs plus version/audit fields. Completed rows are idempotent on resume when their version and operator actor prove the prior import; changed references stop the current batch. Re-inventory/review remaining rows after partial progress. Keep inventory, manifests, hashes, command output and receipt together in the cutover journal. Do not run these commands against a deployment database or provider account without separately authorized target, backup, reviewed manifest and cutover window. This implementation provides offline tooling; it does not claim a real-data rehearsal or conversion.
