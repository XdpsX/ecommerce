# Ecommerce API

Ecommerce is configured as a stateless OAuth 2.0 resource server. It validates JWT signatures with the Identity JWKS, checks the configured issuer and `ecommerce-api` audience, restricts signatures to RS256, and maps the `permissions` and `scope` claims to authorities. Role and scope authorities do not grant application permissions.

Configure `IDENTITY_ISSUER`, `IDENTITY_JWK_SET_URI`, and `IDENTITY_AUDIENCE` for the environment. Defaults target the local Identity service. Shop Owner verification uses `IDENTITY_MANAGEMENT_URI` (default `http://localhost:9000`); set it to the trusted Identity origin reachable by Ecommerce. The production application exposes Category, Brand, Variant Option and Shop APIs; unknown routes are denied. The security probe exists only in test sources.

Ecommerce owns its PostgreSQL database and Flyway history. It uses Spring Data JPA + Hibernate, jOOQ, Bean Validation, Flyway and the PostgreSQL driver. Flyway owns all DDL; Hibernate runs with `ddl-auto=validate` and Open Session in View disabled. Configure `ECOMMERCE_DB_URL` (default `jdbc:postgresql://localhost:5432/ecommerce`), `ECOMMERCE_DB_USERNAME` (default `ecommerce`) and the required `ECOMMERCE_DB_PASSWORD`. The `local` profile imports the repository `.env` when the process working directory is `services/ecommerce`; Maven `spring-boot:run` uses that directory by default. IDEs should use the same working directory, or provide the variables directly. Other profiles do not import `.env`.

Generated jOOQ sources live only under `target/generated-sources/jooq` and are not committed. For first setup, a clean build, or after a Flyway migration or managed jOOQ version changes, run `.\tooling\scripts\codegen-ecommerce.ps1` from the repository root. The script uses the Maven codegen harness, which applies the Ecommerce Flyway migrations to a disposable PostgreSQL 18.6 container managed by Testcontainers. Ordinary incremental `compile` and `test` reuse generated output and do not start a container. CI always cleans that output and regenerates before compiling.

The first migration, `V1__ecommerce_foundation.sql`, intentionally contains only `SELECT 1;` to establish and verify the migration history. V2 adds the Category tables and constraints; V8 adds Product options, immutable SKU history and VND pricing. SKU code is unique per Shop, while option combinations are unique per Product including inactive SKUs. Product metadata and SKU/price mutations share one Product version. Do not edit an applied migration; add later schema changes as new numbered migrations. Do not baseline an unknown database or enable schema generation. Provision an empty Ecommerce database before startup; local Compose creates it on a fresh volume and the [infrastructure guide](../../infra/README.md) covers existing volumes.

## Shop provisioning and ownership

#47 adds the Shop registry, Owner-scoped read APIs and an explicit access leaf. #41 adds Shop-scoped DRAFT Product metadata and read-only Category/Brand assignment lookup. The [Shop architecture](../../docs/03-architecture/ecommerce-shop.md) and [Product architecture](../../docs/03-architecture/ecommerce-product.md) are canonical for ownership, assignment and lifecycle boundaries. Runtime Shop state is PENDING or ACTIVE; new Shops are PENDING/PRIVATE with VND currency. The `shops.owner_id` reference is immutable and logical (no cross-database FK). Platform create and activate require a user token with `ecommerce.api`, `identity.admin`, `shop-admin:write`, `administrator:read`, and both `ecommerce-api` and `identity-api` audiences. Ecommerce checks delegation permissions locally, then independently verifies the selected Identity account is enabled and has `SHOP_OWNER` before writing; failures fail closed. Set `IDENTITY_MANAGEMENT_URI` to a trusted HTTP(S) Identity origin. It is `http://localhost:9000` for host-local development and `http://identity:9000` when Ecommerce runs on the Compose network.

The implemented Shop routes are `GET/POST /api/admin/shops`, `GET/PUT /api/admin/shops/{shopId}`, `POST /api/admin/shops/{shopId}/activate`, `GET /api/shops`, `GET /api/shops/{shopId}`, and `GET /api/shops/{shopId}/access`. Shop metadata updates require `expectedVersion`; activation rechecks eligibility and version. Owner APIs require `shop:read` and current ownership; the access leaf returns 204 without remote calls. Identity authentication rejection during delegated verification remains a safe 401 with a Bearer challenge; delegation authorization rejection remains a safe 403. Neither writes or activates a Shop. Timeout, invalid response and dependency availability failures return `503 SHOP_OWNER_VERIFICATION_UNAVAILABLE`. Owner profile writes and Workspace switching are implemented by #48. Product routes and lookup are described in the [Product architecture](../../docs/03-architecture/ecommerce-product.md). Issue #49 implements scoped Shop Media management APIs; no Shop Media UI is included.

## Category management

Issue #23 implements the administrator Category API at `/api/admin/categories`, protected by Identity-issued `ecommerce.api` scope and `category:read|write|delete` permissions. Entity updates use JPA `@Version`; hierarchy/order changes use a compare-and-set structure revision. Slugs are editable and suggested from names; new categories default to INACTIVE/PRIVATE. `CATEGORY_MAX_DEPTH` defaults to 3 (root, child, grandchild) and is returned as `maxDepth` in the structure snapshot. List sorting supports `createdAt`, `updatedAt` or `name` in either direction, with `createdAt DESC` as the default and `id ASC` as a stable tie-breaker; sorting is applied before pagination. The API contract is in [`contracts/openapi/ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml). Identity migration V7 adds the Category permissions to `SUPER_ADMIN`; existing tokens do not gain them and administrators must obtain a newly issued token.

Issue #24 extends category list/detail responses with ancestor breadcrumbs and adds paginated `/parent-candidates` search for parent selection. `PUT /api/admin/categories/structure` applies a changed-only batch of parent moves and sibling orders against `expectedStructureRevision`, expected entity versions and an `ALL` or `EFFECTIVELY_VISIBLE` projection. The server merges changes into the canonical full hierarchy in one transaction; omitted categories are never deleted. Visible-only reorder preserves hidden sibling slots, and cross-parent moves use optional before/after sibling anchors. A stale revision or invalid final hierarchy rejects the whole batch.

## Brand management

Issue #32 adds the independent flat Brand capability at `/api/admin/brands`. Ecommerce owns Brand records and Identity V8 grants `brand:read`, `brand:write` and `brand:delete` to `SUPER_ADMIN` for the `ecommerce-api` audience. Existing access tokens do not gain the new permissions; sign in or obtain a fresh token after Identity migration V8.

Brand names are trimmed and NFC-normalized, limited to 100 Unicode code points and stored with their case and accents intact. The unique `brands_name_unique` PostgreSQL index uses Unicode case folding, so `ACME`/`acme`, composed/decomposed accents and `Straße`/`STRASSE` conflict; accent differences such as `café`/`cafe` do not. Slugs have a separate Brand-only unique constraint and a 100-character limit. Generated slugs reuse the Category-compatible Vietnamese transliteration with a Brand-specific limit. Availability suggestions examine the base and suffixes `-1` through `-100` in one bounded lookup; suggestions are not reservations. Search matches literal folded-name or case-insensitive slug substrings. Sort fields are `name`, `createdAt` and `updatedAt`, with `id ASC` tie-breaking before pagination.

Brand defaults to `INACTIVE` and `PRIVATE`; only the `ACTIVE`/`PUBLIC` combination is effectively visible. Optional `logoAssetId` is an independent UUID reference. A new or changed logo assignment is verified against protected Platform Media metadata before the local write; the stable Media-generated delivery snapshot is stored with the Brand. Reads use the local snapshot without a Media call. Brand never deletes Media assets. Update and delete require `expectedVersion`; unchanged updates preserve the version and audit fields while checking the optimistic version at transaction completion. Errors use `BRAND_NOT_FOUND`, `BRAND_NAME_CONFLICT`, `BRAND_SLUG_CONFLICT`, `BRAND_VERSION_CONFLICT` and `BRAND_SLUG_SUGGESTION_UNAVAILABLE` as documented in the [Brand architecture](../../docs/03-architecture/ecommerce-brand.md).

Brand migration V3 requires PostgreSQL 18 or newer, UTF8 and the built-in `pg_unicode_fast` collation. It deliberately fails if those prerequisites are unavailable rather than weakening name identity. Product associations, reference protection on delete and assignment-versus-disable coordination are implemented by #41; see the [Product architecture](../../docs/03-architecture/ecommerce-product.md). The Category image and hierarchy behavior above remains separate.

## Variant Option definitions

Issue #36 adds `/api/admin/variant-options` and its nested values operations. Ecommerce owns option/value identity and ordered values. Codes are immutable canonical snake_case identifiers; create may omit a code for bounded, database-arbitrated generation from the name. Explicit null or invalid codes fail. Names use the Brand-compatible PostgreSQL case-fold uniqueness, and the database constraint remains authoritative under concurrent writes. New options and values default to INACTIVE.

Every mutation uses an explicit option-version compare-and-set. Value create/edit and full reorder advance the root version once and commit atomically. Detail is a consistent snapshot containing inactive values. There is no delete operation or Product association. See the [Variant Option architecture](../../docs/03-architecture/ecommerce-variant-options.md). Identity V9 grants `variant-option:read|write`; reissue administrator tokens after that migration.

Category stores `imageAssetId` as an independent UUID reference and a stable public delivery snapshot under the [Media reference policy](../../docs/03-architecture/media-service.md#consumer-image-references): Media may delete the asset, Category never deletes it, and consumers show a placeholder when bytes are unavailable. New or changed assignments verify protected Platform Media metadata before the Category write; ordinary reads and KEEP/REMOVE updates do not require Media availability. This does not create attachment tracking. Product assignment and deletion protection are implemented by #41.

For a fresh local demo, the optional operator-only [Category fixture](../../docs/06-development/local-demo-setup.md#4-optionally-seed-local-category-examples) creates synthetic records after migrations. It is not a Flyway seed and never overwrites a nonempty hierarchy.

With PostgreSQL running and `.env` configured, start the service from its directory so the `local` profile resolves the root `.env` import. If the application JVM timezone is `Asia/Saigon`, PostgreSQL 18 rejects the JDBC connection. Set UTC for the application process:

```powershell
Set-Location services/ecommerce
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC'
& .\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
```

For an IDE, set `JAVA_TOOL_OPTIONS` to `-Duser.timezone=UTC` in the Run/Debug environment, or add `-Duser.timezone=UTC` to the application's VM options.

REST errors follow the shared [HTTP error contract](../../docs/04-contracts/http-errors.md). `shared/error/ApiProblems` writes Problem Details for security-filter failures; `shared/error/GlobalExceptionHandler` handles MVC failures on `/api/**` and preserves non-API handling. Missing/invalid bearer credentials return 401 with a Bearer challenge; insufficient permissions return 403. Error bodies do not expose JWT decoder diagnostics or exception details. The shared schema lives in `contracts/openapi/common/problem.yaml`; there is no shared Java error library.

## Package organization

The root namespace remains `com.ecommerce.api`. Spring composition and resource-server wiring live in `config/ResourceServerSecurityConfiguration`; service-wide HTTP error handling lives in `shared/error`. The application entry point stays at the root. No business feature or empty shared-security packages are created before they are needed.

HTTP integration tests mirror the web adapter package. `ArchitectureBoundaryTest` checks HTTP adapter and shared error placement while allowing composition code in `config` to reference Spring HTTP/security APIs, and keeps persistence dependencies out of the web boundary. Security and validation probes and their route customization remain test-only; the production application continues to deny unknown routes. `PersistenceFoundationIT` uses PostgreSQL 18.6 to verify the migration history and transaction behavior.

## Public catalog image snapshot maintenance

`tooling/scripts/catalog-image-maintenance.ps1` inventories Category/Brand UUID references and imports the reviewed Media delivery export with version/fingerprint checks. `READY` mappings receive URL snapshots; a Media `DELETED` row or separately reviewed `MISSING_VERIFIED` row is retained as a placeholder with all URL fields null. An omitted UUID or any unclassified state still blocks validation/import. To verify a cutover containing known unavailable assets, pass the same reviewed Media export and `-ExpectedMediaTarget`; the receipt reports `verifiedUnavailableRows`. Do not treat this as proof that the public bytes remain available or clear the stored Media UUID.

## Verification

The Ecommerce Failsafe suite validates persistence and the resource-server boundary, then starts a packaged Identity JAR for a real Authorization Code and PKCE flow. Run from the repository root:

If the JVM timezone is `Asia/Saigon`, PostgreSQL 18 rejects it during JDBC connection setup. Set UTC for Maven and its child test processes before verification:

```powershell
$previousJavaToolOptions = $env:JAVA_TOOL_OPTIONS
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC'
try {
  & .\tooling\scripts\codegen-ecommerce.ps1
} finally {
  if ($null -eq $previousJavaToolOptions) {
    Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
  } else {
    $env:JAVA_TOOL_OPTIONS = $previousJavaToolOptions
  }
}
```

The Identity codegen script needs Docker and Java 25; Ecommerce integration tests need Docker. Ecommerce CI generates Identity's jOOQ sources before packaging the producer. See the [code organization convention](../../docs/06-development/code-organization.md) and [HTTP error contract](../../docs/04-contracts/http-errors.md) for package and REST error rules.

## Product gallery and publication (V9)

The [Product architecture](../../docs/03-architecture/ecommerce-product.md#gallery-and-publication-integrity) owns gallery commands, publication transitions, error codes and the root-lock/version protocol. After V9, regenerate jOOQ with `./tooling/scripts/codegen-ecommerce.ps1`. Drain every old Ecommerce writer before enabling publication; schema/backend precede browser UI. Never roll back to a writer lacking last-active-PUBLISHED guards.

`ProductGalleryMigrationIT` rehearses populated V8 to V9. Gallery/publication ITs use real PostgreSQL. `ProductMediaTokenFlowIT` needs current packaged Identity **and Media** JARs and exercises actual Ecommerce?Media?Ecommerce with issued tokens and provider disabled. Use the service codegen scripts before packaging those producers after a clean checkout. These tests do not establish browser session or live Cloudinary readiness.

Identity V13 and Ecommerce V10 precede Backoffice. Regenerate jOOQ after migration. See [Inventory](../../docs/03-architecture/ecommerce-inventory.md) for permissions, replay and opening counts.

[COD order processing](../../docs/03-architecture/ecommerce-order.md) requires Identity V14 and Ecommerce V11–V12. Drain P4 writers and verify opening counts before accepting reservations.

[After-sales](../../docs/03-architecture/ecommerce-after-sales.md) — Drain legacy Order writers before enabling V13 case commands. Renew Identity V15 grants.

## Customer COD rollout

Deploy Identity V17 and renew customer tokens, then migrate Ecommerce through V15 and verify the [customer Order API](../../docs/03-architecture/ecommerce-order.md#customer-checkout) before enabling the Storefront BFF and UI. Verify counted opening stock and reservation-aware writers. After the first customer placement, pause writes and fix forward if necessary. Older writers cannot preserve the new ownership and source contract.
