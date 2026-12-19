# ADR-0004: Establish Shop ownership before Shop business capabilities

- **Status:** Accepted
- **Date:** 2026-12-04
- **Scope:** P2.5 — Multi-vendor Foundation within M1 — Multi-vendor Backoffice Foundation
- **Implementation:** [#47](https://github.com/XdpsX/ecommerce/issues/47) delivered Shop provisioning/registry and server-side ownership checks. [#49](https://github.com/XdpsX/ecommerce/issues/49) adds immutable scoped Media management. Owner Workspace/Profile [#48](https://github.com/XdpsX/ecommerce/issues/48) remains deferred. This ADR records approved direction, not full P2.5 completion or deployment readiness.
- **Supersession:** only ADR-0002's assumption that ownership/context checks can wait beyond M1 is superseded. Its RBAC/permission foundations remain accepted.

## Context

P1 authentication/BFF/Media and P2 catalog management are valid foundations. Deferring Shop ownership until marketplace expansion would make Product, SKU, Pricing and later operations depend on implicit single-shop access, requiring avoidable authorization and data-model changes later. Initial business operation needs one Shop; the architecture must already enforce isolation between multiple Shops.

The Architecture Realignment Brief and approved T01–T08 refinements establish this direction. They take precedence over temporary pre-review planning snapshots. [Issue #46](https://github.com/XdpsX/ecommerce/issues/46) records the documentation scope; the [M1 phase plan](../../01-product/milestones/m1-phases.md) records delivery boundaries.

## Decision

1. Build **multi-vendor by design, single-shop operation initially, incremental capability delivery**. Require at least two Shops in isolation tests. P2.5 must be accepted before Product implementation.
2. Keep the existing Ecommerce modular monolith, Identity, Media, Notification, BFF and Backoffice boundaries and service-owned databases. Preserve applied migrations, optimistic concurrency, audit, Problem Details and checked-in generated-client workflow. No new Shop service, per-Shop database or generic tenancy framework.
3. Ecommerce owns a Shop aggregate with exactly one immutable `owner_id`, referencing an existing Identity UUID logically. One account can own several Shops. No Membership/Staff, invitations, Shop RBAC, Merchant/Organization, separate seller identity or ownership transfer in this foundation.
4. Retain global role/permission authorization from [ADR-0002](0002-admin-authorization-rbac.md). Shop business access additionally requires current ownership and resource scope. A role, permission, supplied Shop ID or Platform Admin status alone never substitutes for ownership. Centralize this check in a Shop access policy without a generic policy engine or Shop lists in JWTs.
5. Use one Backoffice application with Platform and Shop Workspaces. Capabilities come from validated server authorization; Shop selection and all query/draft/mutation/upload/recovery state must respect subject and Shop context. No default/fallback Shop.
6. Category, Brand and Variant Option/Value remain Platform-owned master data. Separate discovery, new-association eligibility and existing references. Product publication and derived storefront visibility are independent of master-data flags; no cascade into Product/SKU/Pricing/Inventory. Detailed rules belong to the [Shop architecture](../ecommerce-shop.md).
7. Media remains file infrastructure using Cloudinary. Asset and Upload Intent have immutable PLATFORM or SHOP scope, distinct from creator/uploader. Ownership governs management; content visibility governs viewing. Ecommerce owns business visibility. Preserve independent Media lifecycle and [ADR-0003](0003-media-direct-upload-cloudinary-a1.md), including unresolved provider gates.
8. Reuse validated multi-audience user tokens for narrow cross-service verification. Each recipient independently validates its boundary; use trusted destinations, bounded resource use, fail-closed checks and leaf access operations. Actual runtime/concurrency evidence is required, not source feasibility alone. See [Media trust and readiness](../media-service.md#cross-service-verification).

## Alternatives considered

- **Defer ownership until M3:** fewer immediate changes, but Product and downstream operations would start without their required owner boundary. Rejected.
- **Membership/Staff or a generic tenancy/policy platform now:** supports delegated collaboration but introduces business concepts and operational machinery outside the approved need. Rejected for this scope; future delegated access may extend the Shop access policy.
- **Direct Shop owner plus global permissions (chosen):** the smallest model supporting one Owner per Shop, multiple Shops per account and explicit testable authorization, while retaining existing services.

## Consequences and constraints

- Platform provisioning remains a separate controlled administrative capability. It creates PENDING/PRIVATE Shops and explicitly activates them after Owner verification. Both Admin and Owner can edit the profile, including slug, through versioned paths. The [Shop document](../ecommerce-shop.md) owns the field/lifecycle matrix.
- Existing Identity APIs support separate account/role provisioning; no hidden grants, normal SQL provisioning, cross-DB reads or distributed transactions. JWT snapshots and account-disable consistency limitations remain.
- P2.5 has four primary CRs and an Integration & Verification gate, with no parent phase issue. Catalog Lookup/permissions/clients and optional consumed master-image previews wait for #41/#42; gallery schema and actual return-hop assignment verification wait for #44. No Account Management or Media Library UI, public delivery, Product implementation or speculative OpenAPI in this documentation CR.
- Additive Media migration rehearsal, actual existing-data rollout and live-provider enablement require separate evidence. Once SHOP records exist, an old binary lacking isolation is not a safe rollback. See [readiness gates](../media-service.md#migration-and-readiness-gates).
- Acceptance of this decision does not authorize deployment, Git/GitHub mutations, P3 issue amendments or implementation outside its owning approved CR.

## Related documentation

- [Shop ownership, authorization and downstream rules](../ecommerce-shop.md)
- [Media ownership and independent lifecycle](../media-service.md)
- [Product roadmap](../../01-product/roadmap.md)
- [Verification strategy](../../06-development/testing.md#shop-isolation-and-evidence-boundaries)
