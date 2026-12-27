# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Backoffice administrators and Storefront customers authenticating through Identity. Customers can create an account during a pending Storefront authorization.

## Product Purpose

Provide a clear, trustworthy credential-entry step in the existing OIDC authentication journey and return the user through the established authorization flow.

## Operating Context

- Identity is an independent service. Its login page is server-rendered with Thymeleaf, localized message bundles and service-owned static assets.
- Backoffice initiates authentication through its BFF; Identity owns credential entry. Visual continuity across the redirect must not blur that security boundary.
- English and Vietnamese, desktop-first responsive behavior and alignment with Backoffice's explicit Light/Dark themes are approved design requirements. The owner removed System mode during prototype approval. Identity's theme is a one-way, allowlisted login hint from the BFF; Identity's local preference remains on Identity.

## Capabilities and Constraints

- Preserve the existing login form, validation/error feedback, CSRF protection, OAuth/OIDC behavior and approved navigation back to Backoffice.
- Preserve safe return paths and locale through authentication. The BFF revalidates the return path; Identity retains the saved authorization request when changing login language. Do not assume cross-domain storage is shared.
- Normal unauthenticated Backoffice entry is intended to initiate BFF authorization automatically. Explicit logout/retry/error states must not cause unintended re-login or redirect loops. This does not change Identity's authentication protocol.
- No credentials or OAuth tokens move into Backoffice frontend state. Consistent styling does not require React, a shared frontend runtime or a cross-service component library.
- No registration, password-reset, account-management or other business functionality is added by this design scope.
- Customer registration preserves the pending authorization and returns to credential entry. Only the Storefront journey offers the [registration form](src/main/resources/templates/register.html).

## Brand Commitments

Use a visual language consistent with the approved Backoffice direction: Modern Minimal with Commerce Professional usability, blue primary accent, neutral surfaces, readable Vietnamese-capable sans serif, restrained radius/shadow and accessible focus/contrast. Medusa Admin, Shopify Admin and Linear are supplied references, not verified implementation requirements or a source of new functionality.

Preserve product truth and approved assets while treating the existing login as functional evidence. The owner-approved prototype establishes composition and theme treatment; [DESIGN.md](DESIGN.md) records the visual rules and tokens. Do not apply a Backoffice sidebar requirement to this credential-entry surface or couple the service to Backoffice's frontend runtime.

## Evidence on Hand

- [Service overview](README.md).
- [Login template](src/main/resources/templates/login.html), [English messages](src/main/resources/messages.properties), [Vietnamese messages](src/main/resources/messages_vi.properties) and [existing login assets](src/main/resources/static/login-assets/identity.css).
- [Backoffice product context](../../web/backoffice/PRODUCT.md) records the related administrative product direction. Future visual authority belongs in application-scoped DESIGN.md files, not in a repository-wide Storefront default.
- The approved standalone login prototype is recorded at e7ba36d and is adopted in the current Thymeleaf login template, with service-owned decorative captures. It establishes visual presentation, not authentication, logout, expiry or accessibility certification; those runtime and accessibility checks remain open.

## Product Principles

- Keep credential entry understandable and the authentication boundary intact.
- Preserve security and observable authentication outcomes during visual changes.
- Provide clear localized errors and keyboard-accessible form behavior.
- Share visual language with Backoffice without coupling application runtimes.

## Accessibility & Inclusion

Preserve explicit input labels, appropriate autocomplete, visible keyboard focus and accessible error announcements. Support Vietnamese text and translated copy expansion. Validate responsive behavior and both theme appearances at prototype review.

## Open Decisions

Login composition and tokens are owner-approved and implemented in the Thymeleaf surface. Real browser authentication/session outcomes, screen-reader and native zoom verification remain open. Storefront-specific styling and user journeys remain undecided and out of scope.
