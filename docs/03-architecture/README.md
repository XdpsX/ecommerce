# Architecture: current scope and direction

## Current repository state

The monorepo implements Identity/OIDC, scoped Media workflows with public catalog image delivery, the [Backoffice BFF](../../services/backoffice-bff/README.md), Category, Brand, Variant Option and #41 Product metadata APIs and Backoffice screens with English/Vietnamese UI, plus Shop registry/ownership and #48 Owner Workspace/Profile. Notification remains a skeleton; [Storefront](../../web/storefront/README.md) renders [anonymous product discovery](../../contracts/openapi/storefront.yaml) with Next.js. It calls the separate [Storefront BFF](../../services/storefront-bff/README.md) for discovery, sign-in and [guest and account carts](ecommerce-cart.md). See [SKU pricing and publication](ecommerce-product.md) and [physical Inventory](ecommerce-inventory.md), plus [COD orders and fulfillment](ecommerce-order.md) and [after-sales](ecommerce-after-sales.md). Issue #49 adds Shop-scoped Media APIs and Category/Brand assignment snapshots; it does not add Shop Media UI.

`infra/compose/compose.yml` provisions PostgreSQL and Redis for IDE-based development. `compose.local.yml` adds optional containerized Identity, BFF and Media dependencies while Ecommerce/Vite run on the host. See [local infrastructure](../../infra/README.md). OpenAPI specifications live in `contracts/openapi/`; events remain reserved for future schemas.

## Target direction and implemented foundations

The direction is **multi-vendor by design, single-shop operation initially, incremental capability delivery**. Retain the Ecommerce modular monolith, separate Identity/Notification/Media capabilities, Backoffice frontend and implemented BFF. Customer sessions remain deferred. [ADR-0004](adr/0004-multi-vendor-ownership-foundation.md) records the ownership extension to existing RBAC. #47 implements Shop provisioning/registry and server-side ownership checks; the full P2.5 foundation is not claimed complete.

[ADR-0001](adr/0001-backoffice-bff-as-api-gateway.md) approves Spring Cloud Gateway (WebFlux) as the Backoffice BFF, with OAuth2/OIDC confidential-client login and Redis-backed sessions. The BFF implements rotating refresh-token support server-side, coordinated across instances in Redis and bounded by its session idle timeout. The current browser logout also ends its Identity SSO session through RP-initiated logout; already issued resource-server JWTs remain valid until expiry. The [browser contract](../../contracts/openapi/backoffice-bff.yaml) defines session, CSRF, logout and callback behavior. Checkout and production deployment readiness remain future work.

## Approved Shop foundation

[Shop architecture](ecommerce-shop.md) is canonical for Shop fields/lifecycle, direct immutable ownership, Platform versus Owner rights, workspace isolation, master-data assignment and independent publication. Identity owns global accounts/entitlements; Ecommerce owns current Shop ownership and business resources; Media owns files with planned immutable PLATFORM/SHOP scope. No Membership/Staff, default Shop or implicit Platform business override.

[P2.5 — Multi-vendor Foundation](../01-product/milestones/m1-phases.md#p25--multi-vendor-foundation) has four primary CRs targeting `phase/2.5-multi-vendor-foundation`, followed by Integration & Verification. M1 is **Multi-vendor Backoffice Foundation**. The phase has no parent GitHub issue. Issue #41 consumes Catalog Lookup; optional Shop-side master-image preview was not added. Current Platform image flows remain. See [Media readiness gates](media-service.md#migration-and-readiness-gates) for distinct development, rehearsal, rollout and provider evidence.

## Backend package organization

Use feature-first, pragmatic layers. Ecommerce's default business flow is concrete `Controller → Service → Repository`; ports, application contracts and richer domain packages are selective boundaries, not mandatory wrappers around every feature. Keep root `config` for Spring composition/properties, actual service-wide technical responsibilities in service-local `shared`, and feature ownership and acyclic dependencies intact. `shared` is not a cross-service library or a home for feature workflows. Ecommerce retains namespace `com.ecommerce.api`; Identity's OAuth2 capability and Media's `asset` capability retain their owners. See [code organization](../06-development/code-organization.md).

Implementation status: service-wide HTTP error handling now lives in each service's `shared/error`; BFF browser filters and the locale-aware authorization-request resolver live in `shared/security`. Feature-owned HTTP adapters remain with their features, and root `config` retains composition. The service READMEs describe the current package boundaries.

## Identity design

[Identity Service — Admin Authentication and Authorization](identity-service.md) documents the Issue #11 implementation, including JWT claims, admin bootstrap and security data ownership. [ADR-0002](adr/0002-admin-authorization-rbac.md) records the RBAC-with-permissions decision and deferred ABAC evaluation.

## Ecommerce Category persistence direction

The cross-feature persistence target and compatibility gates are documented in [Persistence conventions](../06-development/persistence.md) and [ADR 0005](adr/0005-ecommerce-jpa-jooq-persistence.md). They are a target for a separately authorized pilot, not a repository-wide migration decision.

Issue #23 implements Category persistence in Ecommerce with Spring Data JPA + Hibernate and Flyway-owned DDL. Category uses JPA `@Version`; hierarchy and order changes use an optimistic structure revision without an explicit global pessimistic lock. Create does not require a client structure revision; the backend retries bounded revision contention. See the [Category architecture](ecommerce-category.md), [OpenAPI contract](../../contracts/openapi/ecommerce.yaml) and [Ecommerce README](../../services/ecommerce/README.md). Identity V7 provides the required audience-scoped permissions. Identity and Media persistence technology are unchanged.

## Ecommerce Brand master data

Issue #32 adds independent flat Brand management, Unicode case-folded unique names, audience-scoped permissions and versioned mutations. Issue #41 adds Shop-scoped Product metadata, read-only Category/Brand assignment lookup and reference protection. See the [Brand architecture](ecommerce-brand.md), [Product architecture](ecommerce-product.md), [OpenAPI contract](../../contracts/openapi/ecommerce.yaml) and [Ecommerce README](../../services/ecommerce/README.md). Identity V8 provides Brand permissions; V12 provides Product and lookup permissions.

## Ecommerce Variant Option definitions

Issue #36 adds reusable options and ordered values with immutable canonical codes, creation-only bounded code allocation and per-option compare-and-set mutations. See the [Variant Option architecture](ecommerce-variant-options.md), [OpenAPI contract](../../contracts/openapi/ecommerce.yaml) and [Ecommerce README](../../services/ecommerce/README.md). Identity V9 provides read/write permissions. Product-specific variation and selection behavior remains deferred.

## Media design

[Media Service](media-service.md) documents scoped asset management, public catalog delivery snapshots, Identity-issued entitlements, provider recovery and the approved [independent consumer image-reference policy](media-service.md#consumer-image-references). Ecommerce stores `imageAssetId` plus Media-generated URLs; Media may delete assets independently of those references, and consumers display placeholders for unavailable images. Attachment reservation, reference tracking, deletion protection and Media Library UI are outside Issue #23. Asset code remains feature-owned; the backend package convention above defines the placement of service-wide technical components. Isolated provider delivery and authorized data cutover remain release requirements. [ADR-0003](adr/0003-media-direct-upload-cloudinary-a1.md) selects the A1 direct-upload direction; its [security and operations specification](media-direct-upload-security-operations.md) preserves failed/unresolved gates and policy decisions after spike closure.

## Organization

- [ADRs](adr/README.md): Architectural decisions, alternatives and consequences; accepted does not mean implemented.
- [Architecture diagrams](diagrams/README.md): Structural context, service/component relationships and deployment/network topology.
- [Flows](../05-flows/README.md): Temporal sequences, business processes and state transitions; link to ADRs instead of duplicating decisions.
- [Contract conventions](../04-contracts/README.md): Human-readable policies; machine-readable specifications live in root `contracts/`.

Use `$architecture-review` for material trade-offs; add ADRs only when approved. See [documentation conventions](../06-development/conventions.md#documentation).

## References

- [Ecommerce backend](https://github.com/XdpsX/ecommerce-be)
- [Backoffice](https://github.com/XdpsX/ecommerce-backoffice)
- [Identity](https://github.com/XdpsX/practical-identity)
- [Notification](https://github.com/XdpsX/notification-service)
