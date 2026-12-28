# Storefront

## Platform

Responsive public web, Vietnamese first with an English equivalent. Customers arrive on a phone or desktop, often through a shared link. They must understand where they are and what they can explore without a management session.

## First visit

Explore a room, follow its related categories or search by a familiar word. Keep language and navigation in shareable URLs. Support keyboard and touch equally. Nếp and home furnishings are illustrative content for M2.1, not a restriction on future sellers or a production brand.

## Boundaries

[Milestone scope](../../docs/01-product/milestones/m2-phases.md) separates discovery from cart, checkout and verified order access. Never present sample prices, stock, ratings, delivery promises or working purchase controls without authoritative data. No management session or customer data is needed here.

## Owner decisions for M2

- One shared Storefront. Visitors discover across Shops. A cart and its resulting Order each belong to one immutable Shop. Selecting another Shop never moves lines into its cart.
- Guests can add to a cart. Checkout requires an authenticated customer account. Preserve guest intent through sign-in, revalidate the selected Shop and current SKU facts, and never silently merge conflicting carts. Cart persistence and conflict handling belong to M2.3. No cart reserves stock.
- Customers track their own Orders and may request cancellation before handoff to the carrier or a return after delivery. The Shop reviews requests. Submission grants no owner command, automatic cancellation, stock effect or refund. Show the verified confirmation and recovery path at placement in M2.4, then the request and tracking journey in M2.5.

## Routing and trust

The current locale is /vi or /en. Global search and categories can lead to /{locale}/shops/{shopId}. Resolve that immutable UUID from the URL on every visit, including Back and language switches. Missing Shops return 404. Carts, checkout and Orders must carry the Shop explicitly. Scope private state by customer session and Shop and discard stale callbacks on switches.

M2.2 uses the [public read contract](../../contracts/openapi/storefront.yaml) to expose only public fields from eligible Shops and visible catalog entries. Never serialize owner DTOs, call management APIs or rely on hiding data in the browser. Customer writes and reads require separate customer authorization and server-side resource ownership checks. An Order ID alone never grants access. Reuse authoritative pricing, availability, placement replay and reservation rules. Next.js reads discovery through the dedicated Storefront BFF. Identity registers customers. The BFF holds the authenticated session. [Cart](../../docs/03-architecture/ecommerce-cart.md) keeps guest intent on the device and account content on the server.

M2.4 places one entire reviewed account cart as a [COD Order](../../docs/03-architecture/ecommerce-order.md#customer-checkout) with no additional charges. My orders recovers private confirmations even after a product is hidden. Customer service requests remain outside this slice.
