# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Platform administrators managing commerce configuration and the Shop registry, plus Shop Owners discovering their assigned Shops and editing permitted profile fields. Owners do not receive Platform administration or Shop lifecycle controls.

## Product Purpose

Help administrators find, inspect and maintain commerce configuration with clear feedback and safe editing. Success means completing existing tasks without losing drafts, confusing permission boundaries or misrepresenting whether a write succeeded.

## Operating Context

- Desktop-first responsive application, supporting English and Vietnamese and explicit Light/Dark themes. The owner removed System mode during prototype approval.
- Current functional inventory: home, Category list and structure, Brand list, Variant Option list/detail, Platform Shop registry, paginated Owner Shop discovery and inline Owner profile, existing editors, Identity account owner picker and existing Media upload flows.
- Lists, search/filtering, sorting, pagination, hierarchy editing and mutation feedback must retain their existing business semantics. Home must not acquire invented KPIs or business features.
- Existing application screens are a functional inventory. The owner-approved Phase 5 prototype supplies visual authority; [DESIGN.md](DESIGN.md) records its application-scoped rules and tokens.

## Capabilities and Constraints

- Retain React/TypeScript/Vite, TanStack Router/Query/Table, Orval/Axios, RHF/Zod, Tailwind/shadcn/Base UI and i18next. This context does not authorize dependency changes or architecture implementation.
- Browser authentication uses the Backoffice BFF; credentials remain on Identity and tokens remain server-owned. Preserve CSRF, authorization, session/cache isolation and safe return paths.
- Normal protected navigation with a confirmed anonymous session starts BFF OIDC authorization automatically, carrying a BFF-revalidated return path, locale and bounded theme hint. A tab-scoped attempt marker prevents loops; confirmed expiry, unavailable session checks, authentication errors and logout outcomes retain explicit recovery. The browser never stores credentials or tokens. Real callback/session and accessibility acceptance remains separate verification.
- Preserve dirty-navigation protection, cancellation and stale-response handling, conflict and uncertain-write recovery, upload recovery and existing accessibility behavior.
- Keep loading, empty, error, validation, conflict and uncertain-result states in the design inventory.
- Preserve Shop provisioning and immutable ownership. Owner metadata editing remains ownership-scoped and versioned; it does not activate a Shop or change its owner/currency. Shop-scoped Product metadata and inline SKU/options/VND pricing are available. SKU code is unique per Shop, combinations are retained as Product-scoped history, and Product/SKU/price edits share the Product version. Product detail also provides ordered gallery upload/reference editing, optional SKU image selection and explicit publication actions. Stored publication and effective Shop-derived visibility remain separate. A general Shop Media library remains outside scope. See the [Product architecture](../../docs/03-architecture/ecommerce-product.md).
- The approved header function-search control is a disabled preview of future work. It does not authorize implementing global search or changing existing feature filters.
- Storefront is a separate future product surface. This record and the future Backoffice visual system do not prescribe its audience, workflows or design direction.

## Brand Commitments

Owner-approved constraints: Modern Minimal combined with Commerce Professional usability; Medusa Admin, Shopify Admin and Linear as references; blue primary accent, balanced information density and a light sidebar in light mode. Backoffice and Identity login must share a consistent visual language without requiring a shared frontend library.

Use the approved prototype's neutral surfaces, Vietnamese-capable Geist, restrained radius/shadow and blue action/focus vocabulary, as recorded in DESIGN.md. Reuse suitable existing application atoms and behavior with those visual rules; do not extract the old application palette as the target system. Accessibility and runtime verification remain implementation requirements.

## Evidence on Hand

- [Application overview](README.md), [route inventory](src/app/router/router.tsx) and [dependencies and scripts](package.json) evidence current functionality and tooling.
- [Identity login context](../../services/identity/PRODUCT.md) defines the related authentication surface and its boundaries.
- The approved standalone prototype is recorded at e7ba36d. Its shell and feature compositions have been adopted incrementally through Phases 6.5 and 6.6; the Identity login is implemented in its owning service. Real cross-service authentication, screen-reader and native-zoom acceptance remain open. No reference-product audit, usability benchmark or production-readiness claim is made.

## Product Principles

- Make existing administrative tasks clear and predictable.
- Make mutation outcomes and recovery actions understandable without weakening safeguards.
- Respect authorization, data ownership and application boundaries.
- Treat English/Vietnamese and theme support as part of each surface, not later additions.
- Introduce no business functionality merely to fill a design.

## Accessibility & Inclusion

Preserve keyboard operation, meaningful labels, focus visibility and accessible feedback. Support Vietnamese diacritics and translated text expansion. Verify contrast, responsive usability and light/dark states during prototype review; no new compliance certification is claimed.

## Open Decisions

The visual foundation is owner-approved; feature-specific compositions outside the prototype still need review against existing workflows. Future Storefront direction remains undecided. Authentication preference transport is implemented, while real BFF session and cross-service runtime acceptance remains open.

Shop owners with Inventory access can review physical SKU counts and history, record explained changes and resolve uncertain submissions. [Inventory rules](../../docs/03-architecture/ecommerce-inventory.md) distinguish unverified opening stock from counted zero.

Shop owners can review [COD orders](../../docs/03-architecture/ecommerce-order.md), confirm them, record shipment and delivery with customer collection, or cancel before shipment. Order creation is API-only.

[After-sales](../../docs/03-architecture/ecommerce-after-sales.md) — Owners inspect whole returned orders and record completed manual COD refunds. The application never sends money.
