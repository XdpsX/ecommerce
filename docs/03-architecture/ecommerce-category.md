# Ecommerce Category management

Issue #23 adds administrator-managed categories to the Ecommerce modular monolith. The HTTP contract is [`contracts/openapi/ecommerce.yaml`](../../contracts/openapi/ecommerce.yaml); runtime setup and local database commands are in the [Ecommerce README](../../services/ecommerce/README.md).

## Ownership and persistence

Ecommerce owns category rows and their hierarchy. `imageAssetId` is the canonical UUID reference, accompanied by a nullable Media-generated public delivery snapshot. New or changed assignments verify protected Media metadata before the local write; normal reads do not call Media. There is no Media foreign key or delete call. Media may remove the referenced image at any time, so a consumer must handle unavailable bytes with a placeholder. Product references, attachment protection and storefront behavior are outside this capability.

Category is Platform master data. The approved [assignment/discovery rules](ecommerce-shop.md#master-data-assignment-and-discovery) distinguish ACTIVE ancestor-chain eligibility for new assignments from unchanged ACTIVE/PUBLIC public discovery. PRIVATE permits internal assignment; existing inactive references survive edits and publication. Issue #41 implements Product lookup and reference guards. Issue #49 enforces PLATFORM + READY Media verification for new or changed image assignments; KEEP/REMOVE and ordinary reads remain available during Media outage.

Flyway V2 creates `categories` and the singleton `category_structure_state`. Hibernate is configured to validate the schema, never create or update it. Category metadata uses JPA `@Version`; the structure revision protects sibling ordering and parent relationships. All structural commands read a revision, validate the relevant tree, conditionally advance the revision, then persist within the same database transaction. Create performs at most three fresh transaction attempts and does not ask the client for a revision. Move, reorder and delete require the revision returned by the structure snapshot.

Sibling order is dense and zero-based. The database has a deferred uniqueness constraint for `(parent_id, display_order)`, treating null roots as one sibling group. Parent deletion is restricted; the API rejects categories with children. The generated slug is only a suggestion and is not reserved. Manual slugs are stable across rename and move unless explicitly changed.

## Authorization and API

Every Category route requires the `ecommerce.api` scope and the exact `category:read`, `category:write` or `category:delete` permission. Identity migration V7 seeds these permissions for `ecommerce-api` and assigns them to `SUPER_ADMIN`; permissions in already issued tokens do not change.

The API supports bounded list queries, individual reads, a consistent flat structure snapshot, slug suggestions, create/update, move, full sibling reorder and leaf delete. Administrator responses use `Cache-Control: no-store`. Errors use the shared Problem Details shape. Audit actors come from the validated JWT subject; clients cannot set IDs or audit metadata.

`ACTIVE`/`PUBLIC` visibility is computed through every ancestor for the structure response. Stored descendant flags are not rewritten when a parent changes. New categories start `INACTIVE` and `PRIVATE`; maximum tree depth defaults to three (root, child, grandchild) and can be configured with `CATEGORY_MAX_DEPTH`.

The administrator list accepts only `createdAt`, `updatedAt` or `name` sorting, with `asc`/`desc` direction, a default of `createdAt DESC`, and stable `id ASC` tie-breaking before pagination. The Backoffice exposes header sorting only for the visible supported Name and Updated at columns; when neither is active, its accessible table description reports newest-created-first order. Audit records retain actor UUIDs internally, but the UI resolves a name only when the actor exactly matches the signed-in subject and the current verified display name exists. Other actors appear as localized Unknown; historical names are not stored and no directory endpoint is implied. The structure snapshot exposes configured `maxDepth`; the API remains authoritative. Category image management is upload-only: a new Media reference is submitted only after Media reports READY. Edit KEEP/REMOVE and metadata updates remain available when direct upload is unavailable. No image library, attachment state or automatic Media deletion is part of this flow.
