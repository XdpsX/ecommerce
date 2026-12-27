# M2 — Storefront & Customer Commerce: Phase Plan

> **Status:** Owner-approved six-phase direction. The owner confirmed the three M2.1 decisions in section 4. This is not implementation authorization or a live progress checklist.
>
> **Sources:** [Roadmap](../roadmap.md), [M1 phases](m1-phases.md), [architecture](../../03-architecture/README.md), [delivery workflow](../../06-development/workflow.md).

## 1. Milestone outcome

Deliver customer-facing discovery, SKU selection, cart, COD checkout and safe Order access using the Shop-aware M1 foundation. Include the required backend/public contracts, authorization, usable Storefront screens and integrated verification in each capability; M2 is not a frontend-only port of Backoffice.

The owner has deferred discussion of M1 P7 while planning M2. This does not mark P7, M1 acceptance or deployment gates complete. Identify relevant unresolved M1 risks when approving each dependent M2 slice; do not silently declare them passed or turn this phase plan into an implementation blocker unrelated to that slice.

## 2. Approved initial boundaries

- One cart and Order belong to one immutable Shop; no checkout combining multiple Shops. Customers discover Shops on one shared Storefront.
- Start with COD and the existing full-order fulfillment/after-sales foundation. Online payment, carrier integration, cross-Shop checkout and expanded marketplace settlement are not part of the initial M2 scope.
- Reuse the existing [Product](../../03-architecture/ecommerce-product.md), [Inventory](../../03-architecture/ecommerce-inventory.md), [Order](../../03-architecture/ecommerce-order.md) and [After-Sales](../../03-architecture/ecommerce-after-sales.md) business rules. Do not change stock, collection or refund semantics merely to support a new screen.
- Public/customer access needs its own reviewed API boundary. Never expose Shop Owner management APIs or grant management permissions to customers. Preserve Shop isolation and protect recipient/contact and financial data.
- Use Impeccable to establish Storefront-specific PRODUCT/DESIGN context and approve its experience. Backoffice tokens/compositions do not automatically define Storefront. Retain existing foundations where suitable; phase planning alone authorizes no framework, dependency, authentication infrastructure or service change.
- Preserve backend authority for price, eligibility and stock, exact money arithmetic, atomic placement/reservation and replay. Cart alone does not reserve stock.

## 3. Six phases

| Phase | Scope | Verifiable outcome |
| --- | --- | --- |
| **M2.1 — Storefront Foundation & UX** | Resolve the three decisions below; inspect current Storefront foundations; define Shop routing/context, public/customer API boundaries, SEO strategy, accessibility/localization requirements and Impeccable-approved journeys/design | Reviewed scope and design plus a runnable foundation for the first customer journey; no invented commerce workflow |
| **M2.2 — Product Discovery** | Shop presentation, product listing/search/filter, detail, public gallery, SKU selection, current price and availability presentation; public delivery contracts and visibility enforcement | Customers can find and select a currently eligible SKU without receiving management data or permissions |
| **M2.3 — Cart** | Add/remove SKU, change quantity, persist the cart under the selected identity model, and explain changed prices/unavailable items | A usable single-Shop cart that revalidates current facts and never claims to hold stock |
| **M2.4 — Checkout & COD Order Placement** | Recipient input, authoritative final price/stock checks, authenticated customer placement boundary as selected in M2.1, atomic reservation, duplicate prevention and uncertain-response recovery | Customer places a COD Order that Backoffice can process using M1; confirmation and a safe minimum way to access that Order ship in this phase |
| **M2.5 — Customer Order Experience** | Complete the selected customer Order access/history/status/detail experience; implement customer cancellation/return requests only if their specific scope is approved | Customers can inspect their own Orders safely, with clear fulfillment/collection/after-sales facts and no access to another customer's data |
| **M2.6 — Integration & Launch Readiness** | Customer-to-Backoffice journeys through supported shipment/cancellation/after-sales; mobile, accessibility, SEO, performance, security, deployment and operational checks | Agreed M2 acceptance journeys pass with representative data, documented limits and owner release approval |

M2.1 → M2.2 → M2.3 → M2.4 is the first complete purchase slice. It is not release-ready until its own acceptance and relevant launch checks pass. M2.5 extends that slice; safe confirmation/access cannot be postponed to leave M2.4 customers unable to recover or inspect a placed Order.

Detailed CRs, contracts and implementation tasks are refined near execution, not prescribed for all six phases now. Each slice includes necessary tests and UX verification; M2.6 is not permission to postpone security, accessibility or correctness.

## 4. Owner decisions for M2.1

See [Storefront product boundaries](../../../web/storefront/PRODUCT.md) and [design](../../../web/storefront/DESIGN.md).

| Decision | Approved outcome |
| --- | --- |
| Cart and checkout | Guests may add to a browser-local cart. M2.3 uses Identity registration and the dedicated Storefront BFF for authenticated account carts and recoverable guest imports. Placing an Order requires a customer account. Customers must authenticate to access their own Orders. |
| Storefront topology | Shared discovery across Shops with separate carts and Orders per Shop. |
| Customer self-service | Customers track Orders and can request cancellation before carrier handoff or a return after delivery. The Shop reviews requests. |

Other material money, delivery-cost or customer-policy questions discovered during checkout design likewise need explicit decisions rather than silent defaults.

## 5. Acceptance and tracking

- Prove supported visibility and price behavior, changed-cart handling, safe placement/replay and correct stock/Order outcomes across Storefront and Backoffice.
- Verify customer/resource/Shop isolation under the chosen identity model; include same-browser context changes and uncertain requests where relevant. Backend authorization remains authoritative.
- Verify responsive/keyboard/assistive-technology behavior, supported languages/themes, metadata/indexing rules and representative query/performance requirements in the owning phase. Customer-facing design choices need their own approval.
- Keep automated tests pragmatic under the [testing policy](../../06-development/testing.md); distinguish mocked frontend tests, service integration, real-issued-token evidence when applicable, actual browser checks and provider/deployment verification.
- Follow existing delivery rules for authorized branches/commits/PRs. This document creates no branches, issues or delivery dates and does not authorize Git operations. GitHub remains the source of execution status; approved designs/plans describe intent rather than proof of readiness.
