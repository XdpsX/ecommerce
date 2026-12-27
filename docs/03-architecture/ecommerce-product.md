# Ecommerce Product metadata

**Status:** Issue #41 implements Shop-scoped Product metadata. Issue #42 adds Shop-owned SKU configuration and VND pricing in Ecommerce and Backoffice. Real browser-to-BFF acceptance remains a separate evidence gate; gallery and publication are implemented by #44; inventory and storefront remain outside these changes.

## Ownership and lifecycle

Ecommerce owns Product records and enforces current Shop ownership for every read and mutation. A Product has one immutable Shop, a globally unique UUID and a slug unique within that Shop. Products start DRAFT; explicit publication commands support DRAFT, PUBLISHED and ARCHIVED. Create does not require a SKU; a Product is metadata and is not a sellable unit. Explicitly created SKUs are the sellable units.

List/detail projection, field constraints, assignment eligibility, concurrency and downstream boundaries are defined by the canonical [Shop architecture](ecommerce-shop.md#master-data-assignment-and-discovery) and the [P3 milestone](../01-product/milestones/m1-phases.md#p3--product-sku--pricing-management). Product changes must preserve those rules.

## Assignment and master data

Category and Brand remain Platform-owned master data. Product assignment uses the Shop-scoped, read-only lookup APIs; `catalog-lookup:read` does not grant Category/Brand administration. A new or changed Category assignment requires an ACTIVE Category and ACTIVE ancestor chain; PUBLIC visibility is not required. A new or changed Brand assignment requires ACTIVE status; PRIVATE is allowed. Existing assignments may be retained through unrelated Product edits when their master record becomes inactive. Explicitly changing an inactive assignment is rejected.

Lookup eligibility and Product writes coordinate with Category/Brand mutation and deletion. Category and Brand deletion checks indexed Product references and returns the existing in-use conflict (`CATEGORY_IN_USE` / `BRAND_IN_USE`) without disclosing references from other Shops. Foreign-key constraints remain the final race-safe guard. Product writes use optimistic versions; stale updates conflict and do not overwrite a newer draft. See the canonical assignment table and concurrency rules in [ecommerce-shop.md](ecommerce-shop.md#master-data-assignment-and-discovery).

## API and Backoffice entry points

The Ecommerce contract is [`contracts/openapi/ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml); the BFF browser contract is [`contracts/openapi/backoffice-bff.yaml`](../../contracts/openapi/backoffice-bff.yaml). Product operations are rooted at `/api/shops/{shopId}/products`: paginated list, create, detail, versioned update and bounded slug suggestion. Catalog discovery is rooted at `/api/shops/{shopId}/catalog/categories` and `/api/shops/{shopId}/catalog/brands`. All are scoped to the requested Shop and authenticated owner; Platform administrator permissions do not create an ownership bypass.

Workspace capability projection exposes independent Product read/write and catalog lookup flags as navigation hints. The Backoffice routes are `/shops/{shopId}/products`, `/shops/{shopId}/products/new`, `/shops/{shopId}/products/{productId}` and its edit route. The product feature owns its filters, editor, assignment pickers, localized copy and recovery UI. Server authorization is authoritative.

Issue #42 adds Product option configuration and SKU commands under `/api/shops/{shopId}/products/{productId}`, Shop-scoped exact-code recovery under `/api/shops/{shopId}/skus/by-code`, and paginated active Option/Value lookup. SKU codes are unique per Shop; combinations are unique per Product across inactive history. Each changed option, SKU or price command checks and advances the Product version once. Product detail includes a nullable price range calculated from active, priced and currently compatible SKUs at one `asOf`. Existing Products receive no default SKU. Backoffice exposes Variants & pricing inline on Product detail.

## Rollout and compatibility

Deploy and migrate Identity and Ecommerce before deploying the Backoffice that calls these APIs. Identity V12 grants `product:read`, `product:write` and `catalog-lookup:read` to `SHOP_OWNER`; permissions are independent. Existing access tokens are snapshots, so Owners need a fresh authorization/token after the migration. No OAuth client registration or scope change is needed. Existing P2 APIs and data remain in place; Product references use database constraints and existing Category/Brand checks.

Do not roll back by dropping Product data or removing reference guards without an approved, verified recovery procedure. Prefer an application rollback that remains compatible with the migrated schema; otherwise restore a verified backup under the approved database recovery process. Follow [Identity](../../services/identity/README.md), [Ecommerce](../../services/ecommerce/README.md), and the [Shop architecture](ecommerce-shop.md) for operational detail.

## Gallery and publication integrity

V9 adds `product_gallery_entries`: zero to ten contiguous ordered entries, first as cover, stable entry UUIDs, replaceable Media UUIDs and verified public delivery URL snapshots. Media UUID uniqueness applies to current associations globally; releasing one allows later reassignment. A SKU's nullable same-Product gallery pointer falls back to cover only when null. Broken delivery uses a placeholder. Product reads use local snapshots and need no Media permissions or remote calls.

`PUT .../gallery` replaces the bounded full state with the original Product version and explicit `clearSkuImageEntryIds`. Removing a referenced entry fails with `PRODUCT_GALLERY_ENTRY_IN_USE` unless every pointer to it is explicitly cleared atomically. Replacement retains the entry ID and its SKU pointers. Cross-Product Media claims yield generic `PRODUCT_GALLERY_MEDIA_IN_USE`. No command deletes Media. New/replaced images require same-Shop SHOP/READY metadata using the caller's validated token, outside the database transaction, under one five-second preflight budget and the existing finite transport pool. Retain/reorder/remove/no-op operations remain remote-free. The local write rechecks ownership/version under the Product root lock.

All metadata, options, SKU, price, image, gallery and publication writes lock the Product root before children and share its version. Changed commands advance version/audit once; current no-ops preserve both, stale no-ops conflict. SKU-image changes are separate commands and cannot overwrite details or prices.

| Current | Explicit targets |
| --- | --- |
| DRAFT | PUBLISHED, ARCHIVED |
| PUBLISHED | DRAFT, ARCHIVED |
| ARCHIVED | DRAFT (restore before republish) |
| Any | Same target is a version-checked no-op |

Publishing requires an ACTIVE compatible priced SKU; zero base price is valid. Missing prerequisites expose `NO_ACTIVE_PRICED_SKU` and reject with `PRODUCT_PUBLICATION_BLOCKED`; invalid transitions use `PRODUCT_PUBLICATION_TRANSITION_INVALID`. While PUBLISHED, deactivating the last qualifying SKU fails with `PRODUCT_LAST_ACTIVE_SKU`. Archive retains all data and Media. Existing inactive Category/Brand/dictionary references do not invalidate publication, and gallery is optional.

`effectivelyVisible` is derived in a local read snapshot from Product PUBLISHED and Shop ACTIVE/PUBLIC. Shop/master/Media changes never mutate stored Product state or version. These owner-approved rules supersede historical #44 wording about private delivery and Category/Brand visibility gates; GitHub metadata is unchanged.

## V9 release boundary

Rehearse populated V8 to V9, generate jOOQ, and deploy schema/backend before UI. Drain **all** pre-#44 Ecommerce writers before enabling publication: older writers cannot enforce the last-active-PUBLISHED invariant. Never resume them after PUBLISHED rows exist. On failure disable new publication writes and fix forward; do not drop gallery/history or roll back to an unenforcing writer. Direct Upload disabled leaves reads and local edits usable; new uploads remain unavailable. Live provider enablement requires its separate authorized security gates. Automated fixtures, real-token service paths and manual browser/provider acceptance are distinct evidence, as defined in [testing](../06-development/testing.md).

[Inventory](ecommerce-inventory.md) references immutable SKUs and uses its own lock and version. Physical stock does not gate activation or publication.

[Order placement](ecommerce-order.md) checks sale eligibility and freezes labels and prices under Product root locks without changing Product version.

## Public product discovery

The [Storefront read contract](../../contracts/openapi/storefront.yaml) exposes three anonymous GET operations under /api/public. Only ACTIVE PUBLIC Shops and their PUBLISHED Products qualify. Shop mismatch and hidden resources return the same 404. Master-data associations, management identifiers such as owner IDs, stock counts, SKU codes, audit fields and sale schedules stay off the wire. Public display names, descriptions and gallery previews must be suitable for anonymous readers.

A repeatable-read transaction keeps each response consistent. Variant eligibility follows the Order sale catalog. Stock additionally requires an opening balance and positive on-hand less reserved. Listing prices prefer eligible variants in stock and fall back to eligible sold-out variants. Search and pagination use stable name and UUID ordering. Discovery neither locks for placement nor reserves inventory. Recheck all facts before purchase.
