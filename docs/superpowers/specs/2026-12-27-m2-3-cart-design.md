# M2.3 — Guest and Customer Cart

**Status:** Design recorded from the owner's approved direction; implementation requires review of the accompanying plan. No application changes, Git operations or live enablement are authorized by this document.

**Sources:** [M2 phases](../../01-product/milestones/m2-phases.md), [Storefront product](../../../web/storefront/PRODUCT.md), [Storefront design](../../../web/storefront/DESIGN.md), [Identity architecture](../../03-architecture/identity-service.md), [Order](../../03-architecture/ecommerce-order.md), [persistence](../../06-development/persistence.md), [testing](../../06-development/testing.md).

## Outcome and approved boundaries

Visitors can add products without signing in, return to their browser cart, register/sign in, and combine that intent with their account cart. Signed-in customers can manage the same account cart from different devices. Each cart belongs to one immutable Shop. The shared Storefront can show several Shop carts; checkout never combines them.

The owner approved browser-local guest carts, server-persisted account carts, public customer registration/login, and automatic merging of duplicate SKUs by adding quantities. Overflow requires customer adjustment without silent truncation or dropped lines. A retry after network failure must not add the guest quantities twice. Signing out must not expose the account cart to the next browser user.

Amazon is a reference for this shopping experience, not a source of undocumented implementation rules. Its precise current merge algorithm was not verified. The rules below are explicit project decisions/proposals for plan review. Keep the approved Storefront identity; do not reproduce Amazon branding or broaden into its other capabilities.

No reservation, placement, shipping charges, promotions, payment, wishlist, saved-for-later feature, customer profile portal, email delivery, password recovery or MFA implementation. Authenticated checkout remains M2.4. Registration uses the existing username/password credential model; it does not claim to verify email ownership. Password recovery and registration abuse controls need release review before general public deployment.

## Approaches and ownership

| Approach | Trade-off | Decision |
| --- | --- | --- |
| Browser-only carts | Minimal but cannot provide account/device synchronization | Rejected for the approved scope |
| Browser guest cart + account cart in Ecommerce | No anonymous server identity or guest database lifecycle; requires an explicit recoverable import | Selected by the owner |
| Server guest carts with anonymous cookies | Makes merge transactional across both carts, but adds anonymous identity, expiry and cleanup | Not needed for this slice |

- **Identity:** registration, credentials, stable subject, customer entitlement and OIDC. Reuse the existing account registry (historically named `administrators`) and refresh/revocation machinery. Do not create a second credential store, rename the registry or migrate principal UUIDs. A public registration transaction creates a new account and grants only `CUSTOMER`; an existing username never causes role assignment or account linking. Existing accounts gain this role only through existing authorized provisioning.
- **Storefront BFF:** dedicated confidential OIDC client, Redis-backed browser session, CSRF/origin boundary, authenticated cart relay and logout. It owns no Cart database. Tokens remain server-side. Use existing Backoffice security behavior as a reference, without coupling the applications' runtimes or weakening Backoffice.
- **Ecommerce:** account Cart persistence, ownership, bounded public cart evaluation and atomic guest import. Reuse the same public eligibility/pricing/Inventory observations as `PublicCatalog`; never call Media or management APIs for cart display.
- **Next.js:** guest persistence, current-cart interaction and rendering. A narrow same-origin transport connects browser requests and OAuth callbacks to the BFF. No access/refresh tokens or account-cart snapshots in browser persistence.

## Identity and browser boundary

Create a separate `storefront-bff` confidential client using authorization code + PKCE and the existing refresh rotation. Allowed scopes are `openid profile storefront.api`; the customer access-token audience is `storefront-api`. Seed `CUSTOMER` with `cart:read` and `cart:write` for that audience only. Require both scope and corresponding permission for each cart operation. A Storefront token must contain no management audiences/permissions, including for a principal that also has privileged roles. Keep existing Backoffice token semantics unchanged.

Use a dedicated Ecommerce customer security chain/decoder for `/api/customer/**`; do not broaden the current management decoder to accept Storefront tokens. The JWT subject supplies the customer ID. Neither URL/body customer IDs nor Platform/Owner roles bypass ownership. Public discovery and bounded quote remain anonymous. Token expiry/disablement/revocation follow established Identity policy; document its existing access-token revocation window rather than promise immediate JWT revocation.

Identity serves CSRF-protected customer registration and the existing credential-entry flow. Use a trusted saved OIDC request to identify the Storefront journey; do not trust an arbitrary return URL/client hint. Preserve locale, the allowed local return path and the pending guest import across registration/sign-in. Keep passwords out of logs/DTO stringification; reuse current credential normalization, password encoder and password constraints. Reject unknown fields/privilege input. No password normalization. Duplicate registration has a localized safe outcome and never logs the person into an existing account.

Retain the inspected credential limits: username is trimmed/lowercased with `Locale.ROOT`, nonblank and at most 190 Java UTF-16 units; display name is stripped and 1–100 Unicode code points (reuse existing username-derived fallback if omitted); password is at least 12 Java UTF-16 units and at most 72 UTF-8 bytes, unchanged before hashing. Do not silently switch to email identity or change existing accounts' normalization. Bound registration bodies to 8 KiB and password-hashing registration work to four in-flight requests per Identity instance with immediate 429 when exhausted; deployment ingress rate limits remain a separate release requirement.

Next.js forwards only explicitly supported Storefront API and OAuth entry/callback routes to a configured BFF origin. Preserve necessary session/CSRF cookies and original browser origin information under an explicit trusted-origin policy; reject browser-supplied bearer tokens, spoofed forwarded identity headers and arbitrary upstream paths. Apply bounded bodies/timeouts. Permit redirects only for the configured authorization flow and local return paths. Use distinct Storefront cookie names, Redis namespace and OAuth state from Backoffice; HttpOnly session cookie, Secure in deployment, documented loopback-only development exception, SameSite compatible with the code redirect. Private responses are `no-store`, never statically cached/indexed.

Logout invalidates the Storefront session, hides/clears its in-memory account state and does not copy it into a guest cart. Define Identity SSO logout behavior explicitly using the existing safe logout protocol; never silently reauthenticate the user immediately after explicit logout. Late callbacks from another account/session/Shop cannot repopulate current state.

Use a full browser navigation/form POST for logout, not a fetch that attempts to follow cross-origin Identity redirects. Register and explicitly proxy `/bff/storefront/logout/callback`; use a one-time correlation store as in existing Backoffice logout, retaining the trusted locale. A valid callback goes to `/{locale}/cart?logout=complete`; absent/invalid/expired correlation or an unavailable end-session redirect goes to `/vi/cart?logout=unconfirmed`. These are anonymous destinations and never auto-start login. Initiate Identity RP logout: its shared SSO session may end, so other applications may need authentication on their next authorization attempt. Do not delete Backoffice cookies or claim to revoke its independent BFF session; existing Identity revocation behavior still applies.

All account Cart writes/imports require an `X-Storefront-Subject` precondition containing the subject captured before the request. Both the BFF's selected authenticated principal/token and Ecommerce's verified JWT subject must match it, otherwise return `409 CART_SESSION_CHANGED` before mutation. The header never supplies identity or privileges. This guards the race where another tab changes the shared session cookie from A to B between session discovery and POST/PUT; callback fencing alone cannot guard it. Omit it for anonymous quote; logout uses its own session/CSRF boundary.

## Cart model and updates

- Cart key: `(customerSubject, shopId)`; version is independent of Product, Inventory and Order. At most 50 distinct SKU lines per Shop, each quantity 1–999, matching existing Order input. Empty carts are valid. No cross-Shop total or checkout payload.
- A line carries immutable Shop/Product/SKU references, requested quantity and an optional last-observed public VND unit price for change notices. Prices use digit strings at the API boundary and exact integer arithmetic; zero is valid. Client price/name/image fields never establish eligibility or an authoritative subtotal.
- On successful account additions or quantity changes, capture the current eligible public price for those lines as the server-owned observation; reads do not acknowledge or overwrite it. Guest observations are optional display hints in local storage and are compared locally with fresh quote prices, never accepted as server-authoritative prices. An import uses current server facts for new lines and preserves existing lines' prior observations for change notices.
- Guest lines record the current observed price on add/explicit quantity edit when a fresh quote is available; opening/revalidating a cart does not change that baseline. Account edits advance the baseline only for new or quantity-changed lines, preserving untouched lines' observations. Thus a price-change notice persists across visits until that line is deliberately edited or removed; no separate acknowledgement feature is introduced. Unavailable/unpriced lines retain their prior baseline.
- Server Cart/lines use scoped keys/FKs to prevent a SKU/Product being assigned to another Shop. No cross-service FK to Identity. SKU lifecycle/publication changes never cascade-delete cart intent. Deleting an account is outside this slice.
- `GET` reads never change cart content/version or reserve/initialize Inventory. Return current public facts plus line status, requested-quantity sufficiency and price-change indication. An unavailable line retains its identity/quantity with a generic unavailable presentation; do not disclose newly private catalog metadata. A read failure is not an empty cart.
- Evaluate the supplied lines in one bounded database projection using a consistent pricing instant/read snapshot. Eligibility remains Product PUBLISHED + Shop ACTIVE/PUBLIC + active/compatible/priced SKU. Category/Brand visibility does not become a new condition. Availability excludes unverified version-0 Inventory and uses `onHand - reserved`; expose only sufficiency, not internal stock/audit quantities.
- Preserve unavailable existing lines. New ordinary additions must reference a currently publicly eligible SKU; absence of stock is surfaced and the UI disables buying, without destroying saved intent. Quantity edits do not clamp to current stock. Stock is an observation, never a hold.
- Account edits use an absolute full desired line set with `expectedVersion`. Lock only that customer/Shop Cart root, validate versions and scoped references, then persist atomically. No remote calls or Product/Inventory locks. Check stale versions even for no-op updates; a matching no-op leaves the version unchanged. Simultaneous first creation uses a unique cart key and rereads the winning root.
- Concurrent edits produce `409 CART_VERSION_CONFLICT`; fetch current content and ask the user to reconcile. Do not silently overwrite or rebase. Absolute updates can be retried with the original version/payload; after an uncertain response, read current content before further changes. A mismatch requires review, not an automatic new-version retry.

## Guest storage, import and recovery

Persist a versioned, validated guest document per Shop, with a random stable guest generation UUID and line references/quantities. Store no account-cart data, token, password, recipient or address. Limit each serialized guest document to 64 KiB and the Storefront guest namespace to 256 KiB; reject excessive/corrupt data with an explicit reset choice, not an uncaught error or silent overwrite. Handle disabled/full storage with an in-memory cart and a visible persistence warning. Do not promise cross-device guest recovery or persistence after browser data is cleared.

Use a small Cart-only coordinator. Serialize persistent guest edits and freezing an import across same-origin tabs with the browser Web Locks API; storage events refresh other tabs. If unavailable, use a clearly disclosed tab-local in-memory guest cart rather than unsafe shared persistence. Read installed framework docs/current platform guidance before implementation. This is not a generic state/command framework.

On authenticated session discovery, freeze the selected Shop's guest generation, quantities, target subject and import UUID **before** the first POST. That generation becomes read-only until resolved; new guest work must not mutate its payload. Other Shop carts remain independent and import when opened; do not launch an unbounded login-time fan-out. Account contents are fetched separately.

The backend import receives `importId`, `expectedVersion` and the complete guest lines. In one transaction it locks the customer/Shop Cart, looks up the receipt first, checks any prior payload binding, then checks version and combines quantities by SKU. A successful import stores the bound normalized payload and immutable result version with the cart mutation. Its receipt is scoped to `(customerSubject, shopId, importId)`. The same ID/different payload is `409 CART_IMPORT_REUSED`; exact replay returns the original outcome even if the cart changed later. Another customer cannot query that receipt. Never rely on a frontend flag alone for duplicate protection.

If the combined cart exceeds 50 lines or a quantity exceeds 999, return `409 CART_MERGE_LIMIT`, modifying neither cart. Preserve both inputs and let the customer edit/remove guest lines or reconcile account content. No automatic clipping, eviction or partial import. A definitive conflict permits a new frozen import after review. Guest lines whose products became unavailable are retained as intent, not silently dropped; foreign Shop/Product/SKU associations are rejected without disclosure.

On timeout/connection loss, keep the original frozen import. Query its receipt or retry the exact request; receipt absence may mean it is still running. Clear the guest generation only after confirmed success, under the same tab lock and only if its generation still matches. If the browser fails before clearing, the original ID is replayed. Do not expire successful import bindings in M2.3; define any future retention together with its deduplication/recovery window.

Pending import state is bound to the authenticated subject. Logout/account switching hides it from the new session and must not import it into another account; resume only when the original subject signs in. Do not expose the previous account's content in a merge preview. A failed login leaves the guest intent intact. A post-success response never resurrects an old Shop/account view.

## UX brief (Impeccable: Operate within the existing Storefront world)

Keep warm paper/pine colors, editorial titles, Arial controls, current imagery treatment, single light theme, VI/EN routes and 44px control targets. No visual redesign or new imagery. Use a narrow Cart provider only because the header, product action and cart page share live state.

```text
Header: discovery navigation | Cart | Sign in / account + Sign out
Cart overview: Shop A → View cart; Shop B → View cart (separate purchases)
Shop cart: Shop name → item, variant, quantity, current price, Remove
           Changed price / unavailable / insufficient quantity notices
           Shop merchandise subtotal; excludes unpriced/unavailable lines explicitly
           “Items are not reserved. Sign in is required to place an order.”
```

Product detail adds the selected SKU/quantity with accessible success/error feedback. Cart routes are `/{locale}/cart` and `/{locale}/shops/{shopId}/cart`. Keep language changes on the same Shop and do not confuse server-rendered loading with an empty browser cart. Use stacked lines on phones and a readable summary on larger screens. Announce updates without moving focus; after removal choose the next logical control. A failed write retains the draft. Empty, loading, signed-out, storage-warning, stale-version, merge-review, pending/uncertain import and catalog-outage states are first-class.

Show current observed prices and a clear changed-price notice; no final-payable or shipping/tax claim. All lines must be presently evaluable and sufficient before a future checkout handoff is enabled. In this phase use honest explanatory copy for checkout availability; do not add a dead “Place order” or sign-in loop pretending checkout exists.

## Evidence and rollout

Cover pure cart transformations/storage parsing, real PostgreSQL cart/import races and fresh/upgrade migrations, actual OIDC-issued customer tokens, customer/Shop isolation and explicit browser journeys. Mock/fixture tests do not prove cross-service authentication. No automated E2E/visual suite, new state library, queue, distributed cache, event synchronization or generic recovery framework.

Identity V16 and Ecommerce V14 are the next migration slots at base `5d9915f`; recheck them before execution and never edit applied migrations. Stage the Identity client/role, Ecommerce schema/API, BFF and Next routes in dependency order. Keep public discovery and Backoffice working before customer-cart enablement. Update application PRODUCT/DESIGN and canonical architecture/setup docs only when the corresponding behavior is implemented. M2.3 acceptance does not close M1 P7 or authorize M2.4.

Production release requires explicit registration abuse protection (bounded password input/requests, finite in-flight work and deployment ingress rate limits), TLS/cookie/client/redirect configuration, signing key/session operation review and owner acceptance. No assertion of launch readiness based solely on local tests. The exact registration retention/privacy and password-recovery operating policy remains a launch decision, not permission to build unrelated account features.
