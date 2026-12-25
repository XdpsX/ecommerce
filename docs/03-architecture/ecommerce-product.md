# Ecommerce Product metadata

**Status:** Issue #41 implements Shop-scoped Product metadata. Issue #42 adds Shop-owned SKU configuration and VND pricing in Ecommerce and Backoffice. Real browser-to-BFF acceptance remains a separate evidence gate; gallery, publication, inventory and storefront behavior remain outside #42.

## Ownership and lifecycle

Ecommerce owns Product records and enforces current Shop ownership for every read and mutation. A Product has one immutable Shop, a globally unique UUID and a slug unique within that Shop. The initial lifecycle is DRAFT only. Create does not require a SKU; a Product is metadata and is not a sellable unit. Explicitly created SKUs are the sellable units.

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
