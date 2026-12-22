# Phase 6.4 — Variant Option/Value and Shop continuation

> **For agentic workers:** Keep the features as separately reviewed units. Repository testing policy applies. Do not commit, push, or rewrite unrelated working-tree changes.

**Goal:** Complete the remaining Phase 6.4 Ecommerce persistence slices after the owner authorized continuation from Category on 2026-12-10.

**References:** [Master sequence](2026-12-07-phase-6-master.md), [Category plan](2026-12-10-phase-6-4-category-backend.md), [persistence conventions](../../06-development/persistence.md), [testing strategy](../../06-development/testing.md), [ADR 0005](../../03-architecture/adr/0005-ecommerce-jpa-jooq-persistence.md).

## Scope and constraints

- Variant Option/Value, then Shop. Keep their SQL-owned data and do not add artificial JPA entities.
- Preserve routes, JSON fields, status/error codes, immutable codes/owner/identity/currency, allocation and order behavior, compare-and-set versions, ownership scope, audit fields, and delegated owner eligibility.
- Keep owner eligibility calls outside a database transaction and recheck version/state inside the later Shop mutation transaction.
- Use jOOQ for relational queries and conditional mutations; do not add dependencies or migrations.
- Update durable progress from actual verification. No commit or push.

## Variant Option/Value

- [x] Replace the JDBC adapter with a concrete jOOQ repository; remove the single-implementation persistence port and call the concrete repository from the feature service.
- [x] Preserve immutable codes, collision-only creation allocation, per-option version CAS, serialized position allocation, exact reorder validation, and deferred unique-position constraint behavior.
- [x] Add PostgreSQL integration coverage for allocation order, reorder, and stale-version rejection.
- [x] Keep the architecture boundary limited to the feature's concrete repository import.
- [x] Review the query/mutation diff against existing behavior; no concrete source finding remains.
- [x] Compile main and test sources; the focused/full unit test phase passed before Failsafe.
- [x] Run `VariantOptionManagementIT` against PostgreSQL Testcontainers; passed in the full verification on 2026-12-11.

## Shop

- [x] Replace the JDBC adapter with a concrete jOOQ repository and remove the single-implementation persistence port.
- [x] Pass application request models directly from the controller to the service; remove duplicate service command records.
- [x] Preserve VND/PENDING/PRIVATE defaults, immutable owner/identity, audit actor fields, no-op/version behavior, owner-scoped lookup, and activation state/version checks.
- [x] Keep delegated eligibility outside DB transactions and retain the post-call transactional version/state recheck.
- [x] Add PostgreSQL integration coverage for defaults, owner scoping, audit/version behavior, and a version change during delegation.
- [x] Review the query/mutation and request-boundary diff; restore Shop's existing name sort collation after detecting a temporary mismatch.
- [x] Compile main and test sources; the focused/full unit test phase passed before Failsafe.
- [x] Run `ShopManagementIT` against PostgreSQL Testcontainers; passed in the full verification on 2026-12-11.

## Status

Implemented and verified, including the subsequent boundary-validation cleanup. Fresh full Ecommerce verification on 2026-12-11 passed Spotless, 27 unit tests and 84 integration tests with zero failures/errors/skips. PostgreSQL Testcontainers executed both feature integration tests; the initial Docker blocker is resolved. Final read-only review found no remaining concrete finding in the reviewed Ecommerce scope. Contracts and migrations are unchanged; no commit or push. See [progress](../../refactoring/progress.md) for the consolidated evidence and separate 6.5 planning status.
