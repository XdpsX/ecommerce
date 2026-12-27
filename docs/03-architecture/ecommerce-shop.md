# Ecommerce Shop ownership foundation

**Status:** ADR-0004 remains the accepted P2.5 architecture. Issue #47 implements Identity Shop entitlements, safe delegated Owner verification, the Ecommerce Shop registry/Owner reads and the Platform Backoffice registry. Issue #48 adds permission-projected workspace routing, paginated Owner discovery, scoped versioned profile updates and same-principal workspace isolation. Its real browser→BFF→Ecommerce acceptance remains a separate verification gate. Media integration remains #49. Runtime lifecycle is PENDING/ACTIVE only; SUSPENDED/CLOSED remain future directions.

### Implemented Issue #47 boundary

Identity V10 grants `shop-admin:read|write` to `SUPER_ADMIN` and `shop:read|write` to `SHOP_OWNER`; migrations do not assign `SHOP_OWNER` to accounts. The `shop:write` permission intentionally has no write route in #47. Existing role updates replace all roles, so operators preserve the current role set when separately granting the Owner role. Fresh BFF client registrations request `identity.admin`; existing stored registrations require the explicit audited scope-only upgrade and a new authorization.

Ecommerce currently exposes eight Shop operations: `GET/POST /api/admin/shops`, `GET/PUT /api/admin/shops/{shopId}`, `POST /api/admin/shops/{shopId}/activate`, `GET /api/shops`, `GET /api/shops/{shopId}`, and `GET /api/shops/{shopId}/access`. Platform create/activate require `ecommerce.api`, `identity.admin`, `shop-admin:write`, `administrator:read`, and both `ecommerce-api` and `identity-api` audiences. Ecommerce checks these claims locally and verifies the selected account is enabled and has `SHOP_OWNER` using the delegated token before create/activation; failure does not write or activate. Identity authentication and delegation authorization rejection preserve safe 401/403 semantics and applicable Bearer challenges; dependency/protocol failures return `503 SHOP_OWNER_VERIFICATION_UNAVAILABLE`. The HTTP verifier has bounded admission and timeout. `IDENTITY_MANAGEMENT_URI` must be a trusted HTTP(S) origin reachable by Ecommerce. Owner reads are scoped to current immutable ownership; `/api/shops/{shopId}/access` is a no-body 204 leaf with no remote call.

New Shops are PENDING/PRIVATE with VND currency. Admin metadata updates allow name, slug, description and visibility with `expectedVersion`; no-op updates preserve version/audit. Activation is explicit, rechecks eligibility and expected version, and preserves visibility. There is no Owner write API, workspace selector/profile, hard delete, transfer, suspend or close operation in #47.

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
| Edit name, description, slug, visibility | Yes | Yes, with `shop:write`, current ownership and expected-version check |
| Set currency | At creation, VND only | No |
| Transfer, suspend, close, hard delete | Not supported in P2.5 | Not supported in P2.5 |

Owner slug edits are intentional and globally unique. Redirect history, aliases and public URL migration are deferred to M2. Platform profile/provisioning permissions are explicit administration capabilities; they do not confer access to arbitrary Shop business operations.

## Authorization and provisioning

Shop business access requires a valid principal, its API audience/scope, operation permission, **current Shop ownership**, resource scope and applicable business invariants. Global `SHOP_OWNER` grants capability, not ownership. Platform Admin receives no implicit Shop-business override. Do not embed Shop lists in JWTs, infer ownership from `createdBy` or trust Shop IDs/actor assertions from browser state, URLs, bodies or headers.

`ShopService` delegates Owner reads and updates to ownership-scoped `ShopRepository` operations. Owner list/detail/access routes require `shop:read` and current ownership; `PUT /api/shops/{shopId}` also requires `shop:write`, current ownership, a locked scoped read and expected-version write. Inaccessible Shop/resource returns scoped 404 without disclosing existence. Platform registry routes require `shop-admin:read`; metadata updates require `shop-admin:write`; create/activation additionally require the Identity delegation scope/audience and independent account verification. Use existing Problem Details. No hardcoded/default Shop or fallback context.

The controlled provisioning sequence is:

1. Create or select an existing Identity account using existing authorized APIs/operator procedures.
2. Explicitly grant SHOP_OWNER separately. The existing role update API replaces all roles: read current roles, preserve their union with SHOP_OWNER, review the delta, perform the explicit update and re-read to verify. Coordinate an exclusive role-edit window because this API has no role compare-and-set; do not blindly replace roles with only SHOP_OWNER.
3. Select the account through a read-only picker/detail. Existing Identity list results do not contain complete role data or provide an eligible-owner filter; verify selected detail, without N+1 role checks on every listed row or claiming a locally filtered page is a complete eligible directory.
4. Ecommerce independently verifies the account is enabled and has SHOP_OWNER using a delegated Platform user token before its local transaction. Identity 401/403 remains a safe authentication/delegation rejection; timeout, malformed response and dependency availability failure returns `503 SHOP_OWNER_VERIFICATION_UNAVAILABLE`. All rejection paths fail closed without Shop writes. Verification is point-in-time, not a cross-service atomic guarantee.
5. Create PENDING/PRIVATE; explicitly activate later with a fresh eligibility check.

No hidden account creation, automatic role grant within Shop creation, normal manual SQL provisioning, cross-DB access or distributed transaction. The local operator sequence and scope-upgrade procedure are in the [Identity service guide](../../services/identity/README.md#shop-owner-provisioning-and-delegation); standalone Account Management UI may wait until P7.

Preserve OIDC/PKCE, server-side BFF Redis sessions, JWT validation and effective audience-filtered permissions. Fresh BFF client registrations request `openid,profile,ecommerce.api,media.api,identity.admin`; existing stored registrations require the explicit audited scope-only upgrade and a new authorization. Never silently overwrite registrations. Renew tokens after grants/scopes change. Existing access JWTs remain snapshots (five-minute lifetime and Ecommerce's 30-second skew); role removal/account disable does not instantly invalidate all previously issued resource-server tokens.

## Workspace and state isolation

The Backoffice exposes the Platform registry at `/platform/shops` and the permission-gated Owner discovery at `/shops` with inline profile routes at `/shops/{shopId}/profile`. Capabilities come from the authenticated Ecommerce token projection; discovery remains a separate owner-scoped paginated request. A single result is detail-verified before replace navigation; multiple results require explicit selection; zero and request failure remain distinct. Platform/Shop switching does not create a mutable global Shop authority. Profile reads revalidate on entry; drafts, mutations and query keys are scoped to subject, Shop and editor entry. Dirty navigation is confirmable; conflicts compare original/latest/draft and require explicit retry; uncertain writes reconcile through a scoped read and are never automatically replayed. Server authorization remains authoritative.

Queries and editor lifetimes must include subject/session generation and Shop/workspace context. On same-principal Shop switching, isolate caches, drafts, mutations, uploads, callbacks, toasts and reconciliation. Honor dirty-navigation confirmation: cancel preserves work; confirmed exit aborts/detaches old local work without claiming a server rollback. Late results must not populate the newly selected Shop. Preserve explicit reviewed conflict resubmission and read-only uncertain-write reconciliation; never automatically replay unsafe writes.

## Master data assignment and discovery

The following are the approved **P3 consumer rules**. Product and Category/Brand behavior is implemented by #41; Product option/SKU/pricing behavior is implemented by #42. Category, Brand and Option/Value remain Platform master data with global identity/constraints; do not add Shop IDs indiscriminately. Shop Owners receive no Platform dictionary write/delete permissions.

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

Master visibility governs master-data discovery, not Product publication. #41 adds Category/Brand Product-reference guards and assignment-versus-disable/delete coordination. Existing inactive references may be retained on unrelated edits, but changed/new references must satisfy eligibility.

Issue #41 implements read-only Category/Brand Lookup and Product metadata. Issue #42 adds active-only Option/Value lookup and inline SKU/pricing workflows; its per-Shop SKU code rule follows the approved ownership boundary. No Shop-side master-image preview was added; existing Platform image flows remain, and [Media](media-service.md#approved-media-ownership-direction) owns file policy.

## Downstream business capabilities

These approved boundaries guide later CRs; this document does not implement them or amend GitHub issue bodies.

- **#41 Product (implemented):** one immutable Shop per Product; Product UUID global, slug unique per Shop. All business queries/mutations are Shop-scoped. DRAFT metadata does not require a SKU. See [Product architecture](ecommerce-product.md).
- **#42 SKU and pricing:** UUID global; code unique per Shop; option combination unique per Product including inactive history. Barcode is not unique. SKU is the sole sellable unit, with explicit Product option selection and sparse combinations/history constraints. VND amounts are integer decimal strings from 0 through 999999999999; active SKUs require a base price. Inactive dictionary references do not block price updates.
- **#43 Pricing:** consolidated into #42; no separate pricing capability is planned.
- **#44 Gallery:** upload-only, same-Shop SHOP + READY Media, SKU image within its Product gallery. Current-association uniqueness and independent lifecycle are defined in [Media guidance](media-service.md#approved-media-ownership-direction); no gallery schema in P2.5.
- **#45 Publication:** derived storefront visibility is **Product PUBLISHED AND Shop ACTIVE AND Shop PUBLIC**, with moderation only when introduced. Category/Brand status/visibility and Inventory are not visibility gates. Preserve valid metadata, active valid priced SKU requirements and last-active-SKU guards. Existing inactive master associations do not block publish/republish; no automatic publication cascades. Product visibility is distinct from SKU sellability, which later needs Inventory/checkout rules.
- **P4–P7:** Inventory, Orders and Refunds inherit Shop/resource authorization from their first implementation; no unrelated business expansion is authorized here. Public delivery/customer journeys remain M2; marketplace expansion M3.

Issue #42 implementation adds no publication or gallery behavior. #44 adds gallery, SKU images and publication under the [Product aggregate](ecommerce-product.md#gallery-and-publication-integrity); publication and other P3 scope must follow the current milestone plan rather than relying on this SKU handoff. Keep overall P2.5 acceptance and manual browser evidence separate. See [phase boundaries](../01-product/milestones/m1-phases.md) and [test evidence requirements](../06-development/testing.md#shop-isolation-and-evidence-boundaries).

[Inventory](ecommerce-inventory.md) requires current Shop ownership and independent Inventory permissions even for command replay. Owners can manage stock in pending and private Shops.

[Order placement](ecommerce-order.md) requires an active, public Shop. Current ownership still governs processing after privacy changes.
