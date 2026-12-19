# Ecommerce Brand management

Issue #32 adds flat administrator-managed Brand master data to Ecommerce. The HTTP contract is [`contracts/openapi/ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml); database and local verification instructions are in the [Ecommerce README](../../services/ecommerce/README.md).

## Ownership and persistence

Ecommerce owns Brand rows. Each row has a UUID, display name, unique slug, optional description and independent nullable `logoAssetId`, status, visibility, optimistic version and actor/timestamp audit fields. Brand has no hierarchy, sibling order or relationship to Category in this scope. Identity owns the `brand:read`, `brand:write` and `brand:delete` entitlements; tokens for the `ecommerce-api` audience must be renewed after Identity V8.

Brand is Platform master data. The approved [assignment/publication boundary](ecommerce-shop.md#master-data-assignment-and-discovery) permits new associations to ACTIVE Brands regardless of PRIVATE visibility and preserves existing inactive references. Brand discovery does not determine Product visibility. These Product rules/lookup belong to #41. Issue #49 verifies new or changed logo assignments through protected Platform Media metadata and persists Media-generated delivery snapshots; reads do not call Media.

Migration V3 creates the `brands` table. Names are trimmed and NFC-normalized for storage, with original case and accents preserved. A PostgreSQL unique expression index applies Unicode Default Caseless Matching: case variants, canonically equivalent Unicode spellings and full-fold pairs such as `Straße`/`STRASSE` conflict, while `café` and `cafe` remain distinct. Name search uses the same folded form and treats query text literally. PostgreSQL 18 or newer with UTF8 and `pg_unicode_fast` is required; startup migration fails instead of silently using weaker matching. Recheck these expressions when upgrading PostgreSQL's major version.

Slugs are unique only among Brands. Suggestions check the normalized base and suffixes `-1` to `-100` in one bounded lookup. They are editable snapshots, not reservations; a later write may receive `BRAND_SLUG_CONFLICT`. Renaming never changes a submitted slug implicitly. Database constraints decide concurrent name and slug conflicts.

## API and behavior

Routes under `/api/admin/brands` provide bounded list/search/filter/sort, detail, slug suggestion, create, full metadata update and hard delete. Every success and Problem Details response is `Cache-Control: no-store`. List ordering supports `name`, `createdAt` or `updatedAt`, and always applies `id ASC` as a stable tie-breaker before pagination.

New rows default to `INACTIVE` and `PRIVATE`; public eligibility is exactly `ACTIVE` plus `PUBLIC`. The four persisted status/visibility combinations are independent. A logo is only a nullable UUID reference: Brand neither looks up nor deletes Media assets, so consumers must tolerate a missing image.

Update and delete require the expected row version. A changed update advances JPA's version and audit metadata; a no-op update preserves both but uses an explicit optimistic version check before success. Delete relies on the version predicate as well. P3 owns future nullable `Product.brandId`, its many-to-one restrictive foreign key, assignment validation and in-use conflict behavior. P2 does not check Product references or simulate that protection; unreferenced rows can be deleted in any status.

Errors include `BRAND_NOT_FOUND` (404), `BRAND_NAME_CONFLICT`, `BRAND_SLUG_CONFLICT` and `BRAND_VERSION_CONFLICT` (409), and `BRAND_SLUG_SUGGESTION_UNAVAILABLE` (409). Unknown database integrity failures remain generic server errors.

## Compatibility and rollout

The API and schemas are additive and do not change Category behavior. Run each service's Flyway migration with that service. After Identity V8, obtain a newly issued `ecommerce.api` token to receive the new Brand permissions; existing JWTs remain snapshots until expiry. The Backoffice Brand list/editor and BFF relay are implemented; see the [Backoffice guide](../../web/backoffice/README.md).

P3 must enforce the Product foreign-key restriction and coordinate association writes against Brand status changes/deletion so an inactive Brand cannot receive a new association. Existing associations must survive status/visibility changes, with no Product, SKU, pricing or inventory cascade. Those guarantees are not implemented or tested in P2.
