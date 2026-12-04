# Ecommerce Shop ownership foundation

**Status:** approved P2.5 design under [ADR-0004](adr/0004-multi-vendor-ownership-foundation.md), not implemented by the documentation change. [#47](https://github.com/XdpsX/ecommerce/issues/47) owns provisioning/ownership, [#48](https://github.com/XdpsX/ecommerce/issues/48) Workspace/Profile, and [#49](https://github.com/XdpsX/ecommerce/issues/49) Media scope. Source and checked-in contracts remain authoritative for available APIs; this document creates no speculative endpoint contract.

## Ownership and aggregate

Ecommerce owns Shop and the current ownership check. Identity owns accounts, credentials, global roles, permissions and token issuance. `shops.owner_id` is exactly one immutable, non-null Identity account UUID, stored directly on Shop with a non-unique owner index. One account may own multiple Shops. The reference is logical, without a cross-database foreign key; creator/audit actors are not ownership.

There is no Membership/Staff, invitation, Shop-specific role assignment, Merchant/Organization, separate seller identity, transfer or hard delete. Future delegated access may extend a Shop access policy without changing ownership of business resources. Existing service topology and service-owned databases remain.

| Field | Approved constraint |
| --- | --- |
| ID | Globally unique UUID |
| Name | Trimmed, NFC-normalized; 1–100 Unicode code points |
| Slug | Globally unique; 1–100 lowercase ASCII URL-safe characters, `^[a-z0-9]+(-[a-z0-9]+)*$` |
| Description | Nullable; maximum 4000 Unicode code points |
| Operational status | PENDING at creation; explicit activation to ACTIVE |
| Visibility | Independent PUBLIC/PRIVATE; PRIVATE at creation |
| Currency | Shop-owned configuration; VND only at creation in this scope |
| Concurrency/audit | Optimistic version, created/updated timestamps and verified actor UUIDs |

No extra business code. Database uniqueness is authoritative for slug races across both administrative and Owner paths, including concurrent writes to different Shops. Both paths share version/audit conventions; a stale update must not overwrite another editor's changes.

## Lifecycle and field permissions

Platform Admin creates PENDING/PRIVATE and explicitly activates PENDING→ACTIVE, re-verifying Owner eligibility. PENDING Shops are accessible to their Owners for preparation. Profile edits never activate a Shop implicitly. Status and visibility remain independent; changes do not cascade stored Product publication state. SUSPENDED/CLOSED are future directions, without transition workflows in P2.5.

| Field or operation | Platform Admin | Shop Owner |
| --- | --- | --- |
| Create, assign initial Owner | Yes | No |
| Activate | Yes, after re-verification | No |
| Edit name, description, slug, visibility | Yes | Yes, for owned Shop |
| Set currency | At creation, VND only | No |
| Transfer, suspend, close, hard delete | Not supported in P2.5 | Not supported in P2.5 |

Owner slug edits are intentional and globally unique. Redirect history, aliases and public URL migration are deferred to M2. Platform profile/provisioning permissions are explicit administration capabilities; they do not confer access to arbitrary Shop business operations.

## Authorization and provisioning

Shop business access requires a valid principal, its API audience/scope, operation permission, **current Shop ownership**, resource scope and applicable business invariants. Global `SHOP_OWNER` grants capability, not ownership. Platform Admin receives no implicit Shop-business override. Do not embed Shop lists in JWTs, infer ownership from `createdBy` or trust Shop IDs/actor assertions from browser state, URLs, bodies or headers.

Centralize ownership enforcement in a Shop access policy. Scope repository detail/list/search/count/aggregate, nested/batch mutations, suggestions and reconciliation paths. Missing operation permission returns 403; inaccessible Shop/resource returns scoped 404 without disclosing existence. Use existing Problem Details. No hardcoded/default Shop or fallback context.

The controlled provisioning sequence is:

1. Create or select an existing Identity account using existing authorized APIs/operator procedures.
2. Explicitly grant SHOP_OWNER separately. The existing role update API replaces all roles: read current roles, preserve their union with SHOP_OWNER, review the delta, perform the explicit update and re-read to verify. Coordinate an exclusive role-edit window because this API has no role compare-and-set; do not blindly replace roles with only SHOP_OWNER.
3. Select the account through a read-only picker/detail. Existing Identity list results do not contain complete role data or provide an eligible-owner filter; verify selected detail, without N+1 role checks on every listed row or claiming a locally filtered page is a complete eligible directory.
4. Ecommerce independently verifies the account is enabled and has SHOP_OWNER using a delegated Platform user token before its local transaction. Fail closed without Shop writes if verification is unavailable. Verification is point-in-time, not a cross-service atomic guarantee.
5. Create PENDING/PRIVATE; explicitly activate later with a fresh eligibility check.

No hidden account creation, automatic role grant within Shop creation, normal manual SQL provisioning, cross-DB access or distributed transaction. Required operator permissions, client scope upgrades and runnable procedures belong to #47; standalone Account Management UI may wait until P7.

Preserve OIDC/PKCE, server-side BFF Redis sessions, JWT validation and effective audience-filtered permissions. The current BFF requests `openid,profile,ecommerce.api,media.api`, not `identity.admin`. #47 must add the required delegation safely and verify the actual stored client scope allowlist; never silently overwrite registrations. Renew tokens after grants/scopes change. Existing access JWTs remain snapshots (five-minute lifetime and Ecommerce's 30-second skew); role removal/account disable does not instantly invalidate all previously issued resource-server tokens.

## Workspace and state isolation

One Backoffice application has Platform and Shop Workspaces. Server-derived capabilities govern navigation; the backend remains authoritative. Zero authorized Shops shows an empty state, one may auto-select after server verification, multiple require explicit selection/switching. P2 Platform screens and shared DataTable/forms/localization remain intact; no empty future business screens.

Queries and editor lifetimes must include subject/session generation and Shop/workspace context. On same-principal Shop switching, isolate caches, drafts, mutations, uploads, callbacks, toasts and reconciliation. Honor dirty-navigation confirmation: cancel preserves work; confirmed exit aborts/detaches old local work without claiming a server rollback. Late results must not populate the newly selected Shop. Preserve explicit reviewed conflict resubmission and read-only uncertain-write reconciliation; never automatically replay unsafe writes.

## Master data assignment and discovery

The following are approved **P3 consumer rules**, not existing Product behavior. Category, Brand and Option/Value are Platform master data and keep global identity/constraints; do not add Shop IDs indiscriminately. Shop Owners receive no Platform dictionary write/delete permissions.

| Concern | Rule |
| --- | --- |
| Public Category discovery | Existing Category plus every ancestor ACTIVE and PUBLIC; preserve stored descendant flags |
| Public Brand discovery | Brand ACTIVE and PUBLIC; Brand discovery does not determine visibility of associated Products |
| New Category association | Category and entire ancestor chain ACTIVE; PUBLIC is not required |
| New Brand association | Brand ACTIVE; optional Product Brand, and PRIVATE permitted for authorized internal assignment |
| Existing Category/Brand association | Remains valid after master-data deactivation/visibility changes, including unrelated updates and publish/republish; publication is not a new association |
| New Option/Value selection, combination or SKU reactivation | Relevant definitions ACTIVE |
| Existing active SKU | Remains valid when its definitions become inactive; no pricing/inventory cascade |
| Master-data delete | Category requires no children and, once Products exist, no Product references; Brand requires no Product references; Options/Values have no hard delete |

Master visibility governs master-data discovery, not Product publication. Current P2 Category/Brand delete has no Product reference guard because Product does not exist; #41 introduces real foreign-key/in-use protection and assignment-versus-disable/delete coordination. Existing inactive references may be retained, but changed/new references must satisfy eligibility.

Read-only Category/Brand Lookup, permissions, contracts, generated clients and actual Product UI integration belong to #41; Option/Value equivalents to #42. Optional Shop-side master-image preview is evaluated only if the consuming #41 UI requires it. No speculative lookup grants or reference-bound catalog preview endpoints in P2.5. Existing Platform image flows remain; [Media](media-service.md#approved-media-ownership-direction) owns file policy.

## Downstream business capabilities

These approved boundaries guide later CRs; this document does not implement them or amend GitHub issue bodies.

- **#41 Product:** one immutable Shop per Product; Product UUID global, slug unique per Shop. All business queries/mutations are Shop-scoped.
- **#42 SKU:** UUID global; code unique per Shop; option combination unique per Product including inactive history. Do not assume globally unique barcode. SKU is the sole sellable unit, with explicit Product option selection and sparse combinations/history constraints.
- **#43 Pricing:** belongs to SKU and uses Shop currency, initially VND. Preserve valid money/sale/time invariants; exact monetary bounds belong to its CR. Inactive dictionary references do not block price updates.
- **#44 Gallery:** upload-only, same-Shop SHOP + READY Media, SKU image within its Product gallery. Current-association uniqueness and independent lifecycle are defined in [Media guidance](media-service.md#approved-media-ownership-direction); no gallery schema in P2.5.
- **#45 Publication:** derived storefront visibility is **Product PUBLISHED AND Shop ACTIVE AND Shop PUBLIC**, with moderation only when introduced. Category/Brand status/visibility and Inventory are not visibility gates. Preserve valid metadata, active valid priced SKU requirements and last-active-SKU guards. Existing inactive master associations do not block publish/republish; no automatic publication cascades. Product visibility is distinct from SKU sellability, which later needs Inventory/checkout rules.
- **P4–P7:** Inventory, Orders and Refunds inherit Shop/resource authorization from their first implementation; no unrelated business expansion is authorized here. Public delivery/customer journeys remain M2; marketplace expansion M3.

After #46 acceptance, #41–#45 may be amended with separate authorization while Product implementation remains blocked by P2.5 acceptance. Preserve the existing P3 branch and synchronize via an authorized normal reviewed merge after P2.5 reaches `develop`. See [phase boundaries](../01-product/milestones/m1-phases.md) and [test evidence requirements](../06-development/testing.md#shop-isolation-and-evidence-boundaries).
