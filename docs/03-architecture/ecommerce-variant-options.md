# Ecommerce Variant Option definitions

Issue #36 adds reusable option definitions to Ecommerce. The option aggregate owns its UUID, immutable canonical code, editable display name, independent status and optimistic version. It owns ordered values with separate immutable codes, names, statuses, positions and audit metadata. There is no Product association in this phase.

## Identity and allocation

Names are trimmed and NFC-normalized, retain display case and accents, and are limited to 100 Unicode code points. Database uniqueness uses the Brand-compatible PostgreSQL full case-fold key. Accents remain significant. Option names and codes are globally unique; value names and codes are unique only inside their owning option. Inactive records keep their names and codes.

Codes are lowercase ASCII snake_case, start with a letter and are at most 64 characters. A caller may provide a valid code exactly, or omit the property to request creation-time generation. Explicit `null`, empty, whitespace, uppercase and malformed codes are rejected. Generated codes map Vietnamese D-with-stroke to D/d, remove combining marks, lowercase with `Locale.ROOT`, collapse separators, prefix digit-leading output with `option_` or `value_`, and use the corresponding type word if no ASCII word remains. The server tries the base then `_1` through `_100`; generated stems are shortened to fit. Allocation uses a code-constraint-targeted `INSERT ... ON CONFLICT DO NOTHING` path, so names or other errors are not swallowed. It is bounded and does not reserve codes. The code returned at creation is authoritative and never changes on rename.

## Aggregate behavior

Options and values default to INACTIVE; their statuses are independent. The effective eligibility rule for future Product selection is option ACTIVE and value ACTIVE, but this issue does not create Product selection behavior. Option lists default to folded name ascending, then UUID; supported sorts are code, name, createdAt and updatedAt, with UUID tie-breaking. List items omit values. Detail returns one repeatable-read snapshot with all values, including inactive values, in position order.

These are Platform master definitions. Approved [selection and existing-reference rules](ecommerce-shop.md#master-data-assignment-and-discovery) require active definitions for new combinations/selections and SKU reactivation, while preserving existing active SKUs and pricing/inventory operations after dictionary deactivation. Lookup/permissions/clients and actual SKU consumption are deferred to #42; no speculative lookup grant is part of P2.5.

Every accepted mutation of an existing option performs one explicit root compare-and-set first, increments the option version exactly once and updates root audit metadata, including unchanged metadata PUTs and identical reorder requests. Child writes occur under that root transaction and lock. A stale version, invalid child ownership or incomplete order rolls back all changes. Value creation appends; reorder contains every current value exactly once and uses the deferred position-unique constraint for atomic swaps. There is no hard delete.

## Contracts, security and rollout

The producer contract is [`contracts/openapi/ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml); the additive browser contract is [`contracts/openapi/backoffice-bff.yaml`](../../contracts/openapi/backoffice-bff.yaml). The BFF relays Ecommerce requests using its server-owned token, and Orval generates the Backoffice client. Backoffice list/detail editors, sequential value creation and accessible explicit-save reordering are implemented under #37; see the [Backoffice guide](../../web/backoffice/README.md).

Identity V9 grants `variant-option:read` and `variant-option:write` to `SUPER_ADMIN` for the `ecommerce-api` audience. Ecommerce requires the matching permission and `ecommerce.api` scope for every route. Existing JWTs are permission snapshots and must be renewed after V9. There is no delete permission or endpoint.

Deploy the Ecommerce V4 and Identity V9 migrations before clients use the new API; renew administrator tokens after V9. The V4 name indexes require the same PostgreSQL 18, UTF8 and `pg_unicode_fast` prerequisite as Brand V3. No applied migration, Category/Brand behavior or accepted ADR changes. Product-specific variations, SKU combinations, pricing, inventory, Product references and disable-versus-assignment coordination remain later-phase responsibilities.
