# M1 — Multi-vendor Backoffice Foundation: Phase Plan

> **Status:** Approved architecture direction and P2.5 boundaries; later capability details remain subject to their CRs.
> **Milestone:** M1 — Multi-vendor Backoffice Foundation
> **Source of truth:** [Product roadmap](../roadmap.md), [Architecture direction](../../03-architecture/README.md), [Development workflow](../../06-development/workflow.md).
>
> This document defines intended phase boundaries, not live execution status. Approved design does not imply implementation or deployment readiness; GitHub tracks delivery.

## 1. Milestone outcome

Deliver Shop-aware backend capabilities and an integrated **Backoffice initially operating one Shop**, with ownership and isolation verified across at least two Shops. Each delivered capability includes business rules, APIs/contracts, authorization, tests and usable UI. M1 is not complete merely because APIs or screens exist independently.

P1 Identity/OIDC/BFF/Media foundations and P2 Category, Brand and Variant Option APIs/screens are implemented. Notification remains a skeleton; Storefront and its BFF remain placeholders. Retain Ecommerce as a **modular monolith**, separate Identity/Media/Notification capabilities and service-owned databases. See the [architecture overview](../../03-architecture/README.md) for current evidence. Shop provisioning, Workspace and Media scope enforcement remain P2.5 implementation work.

### Guiding principles

- **Multi-vendor by design:** single-shop operation initially, with Shop ownership and isolation from each business capability's first implementation. Marketplace expansion remains incremental.
- **Capability-driven, not code-porting:** use legacy code and UI to discover scenarios and rules, then re-evaluate them for the new system.
- **Vertical delivery:** backend, authorization, integration, tests, and Backoffice UI should form a verifiable outcome per phase.
- **No premature architecture commitments:** establish service ownership, authentication flow, contracts, and data boundaries through explicit decisions before cross-service implementation.
- **Incremental planning:** phase descriptions are planning buckets; refine only near-term CRs. One focused issue/CR normally maps to one PR, following the repository workflow.
- **Storefront belongs to M2:** M1 may need backend flows to create/test orders, but does not require customer-facing Storefront screens.

## 2. Phase overview

| Phase | Name | Integration branch convention | Intended outcome | Primary areas |
| --- | --- | --- | --- | --- |
| **P1** | Core Services & Backoffice Foundation | `phase/1-core-services-foundation` | An admin can authenticate and use a connected Backoffice shell; foundational services and local integration are ready | Identity, Media, Ecommerce, Backoffice, infrastructure; Notification boundary |
| **P2** | Catalog Management | `phase/2-catalog-management` | Admin can manage categories, brands, and variant options/values | Ecommerce, Media, Backoffice |
| **P2.5** | Multi-vendor Foundation | `phase/2.5-multi-vendor-foundation` | Verified Shop ownership, isolated Workspace and Media access before Product implementation | Platform docs, Ecommerce, Identity, Media, Backoffice |
| **P3** | Product, SKU & Pricing Management | `phase/3-product-sku-pricing` | An authorized Shop Owner can manage products, SKUs, prices and media within an owned Shop | Ecommerce, Media, Backoffice |
| **P4** | Inventory Management | `phase/4-inventory-management` | An authorized Shop Owner can view and adjust stock within an owned Shop | Ecommerce, Backoffice |
| **P5** | Order & Fulfillment Management | `phase/5-order-fulfillment` | An authorized Shop Owner can inspect and process owned-Shop orders through a defined lifecycle | Ecommerce, Identity, potentially Notification, Backoffice |
| **P6** | Refund & After-Sales Operations | `phase/6-refund-after-sales` | An authorized Shop Owner can process supported owned-Shop cancellation/refund cases | Ecommerce, potentially Notification, Backoffice |
| **P7** | Backoffice Completion & End-to-End Validation | `phase/7-backoffice-completion` | Supported Platform and Shop journeys work together reliably | All affected components |

Branch names identify integration conventions, not live ref status. P2.5 targets `phase/2.5-multi-vendor-foundation`; verify actual refs before authorized Git operations.

The phase sequence is a **dependency order**, not a commitment that all work must happen serially. Cross-cutting testing, accessibility, observability, security, and documentation are required throughout, not deferred to P7.

## 3. Phase details

### P1 — Core Services & Backoffice Foundation

**Goal:** establish the working platform and integrations required to build business capabilities safely.

**Candidate scope**

- **Identity:** retain implemented OIDC, accounts/entitlements, secure bootstrap, token claims and protected APIs. References inform design rather than mandate migration.
- **Media:** retain protected Cloudinary metadata, scoped upload/verification/recovery, public catalog delivery snapshots and independent file lifecycle. Issue #49 implements Shop scope; provider and data-cutover release gates remain applicable.
- **Ecommerce:** set module conventions, persistence/migration approach, error/validation conventions, security integration, and the initial API contract strategy.
- **Backoffice:** build layout/navigation, login/logout, protected routes, API client and error handling, foundational UI components, and a basic admin landing page.
- **Infrastructure/integration:** provide a reproducible local environment and service configuration; decide cross-service communication, contracts, and data ownership for the initial flows.
- **Notification:** clarify intended ownership and triggering mechanism; implement only a justified minimum use case, if one exists. A complete Notification service is **not** an automatic P1 requirement.

**Exit criteria**

- A newly bootstrapped environment can run the relevant applications and reproduce the admin login flow.
- An authenticated admin can reach Backoffice; unauthorized access is rejected by the backend, not only hidden by UI routing.
- The foundational Media API can be exercised with authorization and error handling; resource-specific attachment rules may remain for P2/P3.
- Service ownership and contracts used by P1 are documented; relevant tests and CI checks pass.

**Established foundations:** OIDC/PKCE, BFF Redis sessions/token relay, audience-scoped permissions, service-owned databases and independent Media lifecycle. Notification remains a skeleton until a concrete use case is approved. P2.5 extends cross-service authorization and its verification.

### P2 — Catalog Management

**Goal:** enable admin maintenance of the catalog structure that Product depends on.

**Candidate scope**

- Category hierarchy, parent/child rules, ordering/movement, visibility/status, slug behavior, and safe deletion rules.
- Brand creation/editing, status, and an independent logo reference. P2 does not associate Brands with Categories; P3 associates Products to Brands.
- Variant option/value definitions, uniqueness, ordering, and status rules.
- Admin list/detail/edit flows, validation, empty/loading/error states, and concurrency handling for conflicting edits.
- Integrate Media for Category images as needed. Brand logo UUIDs remain independent references in P2.

**Exit criteria:** an admin can maintain a valid catalog structure from Backoffice; invalid hierarchy/uniqueness operations are rejected consistently; persistence, API, authorization, and UI tests cover critical flows.

**Legacy references:** `ecommerce-be` catalog modules; `ecommerce-backoffice` Categories, Category Structure, Brands, and Variant Options screens. Their existing constraints and contracts are inputs for review, **not approved new-system rules**.

### P2.5 — Multi-vendor Foundation

**Goal:** establish the approved [Shop ownership foundation](../../03-architecture/ecommerce-shop.md) before Product implementation. Target branch: `phase/2.5-multi-vendor-foundation`. P2.5 has no parent GitHub issue.

Four primary CRs form this delivery order:

1. [#46 — Architecture & Roadmap Realignment](https://github.com/XdpsX/ecommerce/issues/46): canonical documentation and scoped ADR supersession, without runtime changes.
2. [#47 — Platform Shop Provisioning & Ownership](https://github.com/XdpsX/ecommerce/issues/47): Shop aggregate, verified Owner, controlled provisioning/activation and read-only Identity picker.
3. [#48 — Owner Workspace & Shop Profile](https://github.com/XdpsX/ecommerce/issues/48): permission-derived capabilities, discovery/selection, profile editing including slug, and context isolation.
4. [#49 — Media Ownership & Access Isolation](https://github.com/XdpsX/ecommerce/issues/49): immutable Asset/Intent scope, scoped access/recovery, Platform image assignment validation and migration compatibility.

**Exit gate — Integration & Verification:** integrate all four CRs; verify real browser→BFF→Ecommerce journeys, two-Shop isolation including one Owner owning two Shops, stale callbacks/session changes and existing P2 regressions. Prove actual Media→Ecommerce ownership verification with real-issued tokens and concurrent failure/resource-bound tests. Rehearse legacy Media V1/V2 upgrades in disposable databases. This gate is not a fifth research issue or a claim that deployment/provider checks passed; the [four readiness categories](../../03-architecture/media-service.md#migration-and-readiness-gates) remain separate.

**P2.5 scope:** it does not itself implement Product/SKU/Pricing, Catalog Lookup, Shop-side catalog previews, standalone Account Management UI or Media Library. Issue #41 separately implements Product metadata and read-only Category/Brand lookup; it does not complete P2.5 or the wider P3 phase. Option/Value lookup remains with #42. Preserve current Platform image flows. See the [Product architecture](../../03-architecture/ecommerce-product.md) and [Shop architecture](../../03-architecture/ecommerce-shop.md). P2.5 integration acceptance remains a separate gate.

### P3 — Product, SKU & Pricing Management

**Goal:** make products and purchasable SKU definitions manageable through Backoffice.

**Candidate scope**

- Product metadata, category/brand assignment, slug and publication rules.
- SKU/variant identity, option combinations, validation, activation/status, and price/sale-price behavior.
- Shop-owned Product gallery/media assignment, ordering and replacement under the independent Media lifecycle; no automatic file deletion.
- Product list/search, detail, creation/editing, publication actions, and SKU/pricing editor UI.

**Exit criteria:** an authorized Shop Owner operating within an owned Shop can create and publish a valid product with SKUs and media, edit it without violating uniqueness/price rules, and inspect it through Backoffice. Critical transitions, Shop/resource authorization and Media integration have automated coverage. Platform Admin status alone grants no Shop business access.

**Approved direction:** immutable Product Shop, Shop-scoped Product slug and SKU code, SKU pricing in Shop currency (initially VND), independent publication and upload-only same-Shop gallery. Issue #41 delivered DRAFT Product metadata and Category/Brand assignment; no SKU is required to create that metadata. SKU, pricing, gallery and publication remain later capabilities. Canonical rules and consuming CRs are in the [Shop architecture](../../03-architecture/ecommerce-shop.md#downstream-business-capabilities) and [Media architecture](../../03-architecture/media-service.md#approved-media-ownership-direction). Final monetary limits and remaining capability details belong to their P3 CRs. Full P2.5 acceptance and the P3 integration exit criteria remain open.

### P4 — Inventory Management

**Goal:** support reliable stock operations at SKU level.

**Candidate scope**

- Stock balance and availability semantics; adjustment operations with reason and audit information.
- Concurrency protection, non-negative/oversell rules, and authorization.
- Backoffice stock view and adjustment UI, connected to Product/SKU detail where appropriate.
- Define the inventory reservation contract required by later checkout/order flows.

**Exit criteria:** an authorized Shop Owner can inspect and adjust stock within an owned Shop; invalid or concurrent operations cannot silently corrupt balances; auditability and automated tests cover critical cases.

**Open decisions:** reservation timing, release semantics, inventory ledger/history exposure, and whether separate inventory pages are necessary.

### P5 — Order & Fulfillment Management

**Goal:** make order operations usable in Backoffice with real, testable backend state transitions.

**Candidate scope**

- Order lifecycle, item/address/price snapshots, owned-Shop list/search/detail, and supported fulfillment actions for an authorized Shop Owner.
- Define the **minimum backend-only order creation path** needed for M1 verification; this may require checkout, payment state, and inventory reservation capabilities without implementing Storefront UI.
- Payment state and verification/idempotency rules where required by the selected M1 order journey.
- Authorization, consistency across inventory/payment/order transitions, and optional Notification triggers when justified.

**Exit criteria:** test or API flows can produce representative orders; an authorized Shop Owner can find, inspect, and advance orders within an owned Shop only through allowed transitions; integration tests cover stock/payment/order consistency and failures.

**Open decisions:** M1 payment method/simulator, checkout depth versus M2, order cancellation boundary, fulfillment model, and event/notification contracts. **Do not assume legacy VNPay integration is mandatory.**

### P6 — Refund & After-Sales Operations

**Goal:** enable agreed after-sales operations within an explicitly authorized Shop.

**Candidate scope**

- Supported cancellation and refund requests, state transitions, idempotency, and manual/automated handling boundaries.
- Refund inbox/detail and actionable Shop Owner workflows within an owned Shop, with audit and authorization.
- Payment/order/inventory reconciliation for supported cases; failure/retry handling.
- Notification integration only for approved use cases.

**Exit criteria:** an authorized Shop Owner can process representative supported cancellation/refund cases within an owned Shop end-to-end, including retry/failure paths, without invalid financial or order state transitions.

**Open decisions:** whether refunds are manual in M1, refund provider integration, restocking rules, and post-shipment return scope.

### P7 — Backoffice Completion & End-to-End Validation

**Goal:** validate coherent Platform and Shop journeys with cross-Shop isolation and initial one-Shop operation.

**Candidate scope**

- Close remaining gaps across navigation, forms, search/filtering, empty/error/loading states, responsive behavior, accessibility, and usability.
- End-to-end journeys across authentication → Workspace/Shop → catalog assignment → product/SKU → inventory → order → refund, including two-Shop authorization and same-principal context switching.
- Standalone Account Management UI may be completed here; P2.5 uses existing Identity APIs/operator procedures and a read-only account picker.
- Review authorization boundaries, API contracts, operational setup, observability, migration/recovery concerns, and documentation.
- A practical admin landing/dashboard; **advanced analytics and KPI APIs are not implied**.

**Exit criteria:** agreed M1 acceptance journeys pass against integrated services with representative data; major security/data-integrity risks are addressed; deployment/developer instructions and known limitations are documented.

**Note:** P7 is a final integration/quality gate, **not** permission to postpone tests or UX quality from P1–P6.

## 4. Dependencies and cross-service boundaries

- **P1 → P2/P3:** Identity and foundational Media integration are prerequisites for protected catalog/product management.
- **P2 → P2.5 → P3:** preserve catalog foundations; complete and accept P2.5 ownership, Workspace and Media isolation before Product implementation.
- **P3 → P4:** inventory is tracked against defined SKUs.
- **P4 → P5:** order creation/reservation must respect stock consistency; some order-domain design can begin earlier.
- **P5 → P6:** refund/cancellation semantics depend on defined order/payment state models.
- **P1–P6 → P7:** the completion gate integrates the outcomes of earlier phases.

For every cross-service CR, identify **producer, consumer, contract, data owner, and compatibility/rollout**. Do not introduce a BFF, shared database, event broker, or synchronous call chain solely because it appears in a reference project.

## 5. Working scope boundaries

**In M1 (subject to phase-level approval):** admin authentication/authorization; catalog, products/SKUs/pricing, inventory, orders/fulfillment, supported cancellation/refunds; Media and other service integrations necessary to operate the Backoffice; tests and developer/operational readiness.

**Out of M1 by default:** customer-facing Storefront/public delivery (M2), expanded marketplace workflows (M3), Membership/Staff/invitations, ownership transfer, multi-warehouse logistics, full promotion engine, advanced BI/analytics and integrations without an approved current use case. Shop ownership/isolation is explicitly in M1. Later capabilities inherit Shop boundaries without expanding their unapproved detailed scope.

## 6. Reference inventory and status caveats

| Source | How to use it |
| --- | --- |
| [Current monorepo](https://github.com/XdpsX/ecommerce) | Architectural direction, conventions, active implementation status, and durable decisions |
| [Legacy Ecommerce BE](https://github.com/XdpsX/ecommerce-be) | Business cases and implementation trade-offs across auth, catalog, product, inventory, order, payment, refund, media |
| [Legacy Backoffice](https://github.com/XdpsX/ecommerce-backoffice) | UX patterns and existing admin screens for login, categories, brands, and variant options |
| [Identity reference](https://github.com/XdpsX/practical-identity) | Optional Identity architecture/implementation ideas |
| [Notification reference](https://github.com/XdpsX/notification-service) | Optional Notification architecture/implementation ideas |

Existing legacy screen inventories and API handoff notes may inform acceptance criteria, but their API paths, constraints, providers, and screen counts are **not** automatically binding on the new monorepo.

## 7. Git branch strategy

Follow the canonical [development workflow](../../06-development/workflow.md): create authorized phase integration branches from `develop`, target CR branches to their phase branch, and merge completed phases back into `develop` through reviewed PRs. Do not add a milestone integration branch by default. Preserve the existing P3 branch; after accepted P2.5 merges into `develop`, synchronize P3 through a separately authorized normal reviewed merge. Do not reset, recreate, rebase or force-push existing branches to align them.

## 8. Planning and tracking

- **Milestone:** M1 tracks the outcome; this file records intended phase boundaries, not live progress.
- **Phase:** use GitHub Project fields/views for delivery stages, per [workflow](../../06-development/workflow.md).
- **CR:** one GitHub issue normally represents one focused change, with acceptance criteria, dependencies, affected applications, and verification. Refine near-term CRs first.
- **Decisions:** settle material architecture/domain choices before implementing dependent CRs; capture durable approved decisions in the appropriate docs/ADRs.
- **Status:** GitHub Issues/Projects/PRs remain the source of truth for execution status; do not maintain duplicate progress checklists here.

## 9. Future capability decisions

Architecture and P2.5 decisions are approved. Later CRs still need to define M1's minimum order-creation/payment scenario, supported fulfillment/cancellation/refund depth and concrete Notification use cases. These future decisions do not reopen P1/P2 or the P2.5 foundation.
