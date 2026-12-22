# Testing strategy

## Mixed persistence verification

For an approved JPA + jOOQ feature slice, verify both access paths against the same PostgreSQL test instance and Spring transaction. Cover commit and rollback, flushed JPA writes visible to jOOQ, managed-entity refresh after jOOQ mutation, optimistic version checks, no-op writes, uniqueness and concurrent conflict behavior. Keep Flyway migrations as schema authority; test generated jOOQ sources from migrations and confirm generation does not alter tracked files. The Phase 6.2 foundation establishes codegen and mixed transaction behavior; feature-specific invariants remain covered in their owning slices. See [persistence conventions](persistence.md) and [ADR 0005](../03-architecture/adr/0005-ecommerce-jpa-jooq-persistence.md).

This document is the single source of truth for test selection, conventions, TDD and snapshot policy across the Ecommerce monorepo. Prioritize main business flows and critical risks. Automated end-to-end and visual regression suites are out of scope; manual browser verification remains available.

## Test boundaries

| Area | Test type | Purpose | Default tooling |
| --- | --- | --- | --- |
| Backend | Unit (UT) | Isolated domain rules and meaningful application logic | JUnit, Mockito where needed |
| Backend | Integration (IT) | HTTP/API, persistence, security, transactions and important infrastructure boundaries | Spring Boot Test, Testcontainers for database IT |
| Frontend | Unit (UT) | Pure functions, transformations, validation helpers and nontrivial hooks | Vitest |
| Frontend | Component | Rendered behavior, accessibility and user interaction (forms, tables, actions) | Vitest, React Testing Library, user-event |
| Frontend | Integration (IT) | Feature/page behavior across components, router, state and HTTP boundary | Vitest, React Testing Library, MSW |

Frontend component and integration tests may use the same runner and `.test.ts(x)` suffix; they differ by scope, not tooling. MSW mocks HTTP boundaries for FE IT: do not require a live backend for ordinary frontend CI. Backend IT should use real infrastructure where the boundary under test matters; avoid mocking the very boundary being verified.

## Backend database integration tests

- Use Testcontainers with the application's real database engine (e.g. PostgreSQL); run actual schema migrations.
- Default to a static `@Container` per IT class (`@Testcontainers`), shared by its test methods and stopped after the class. Do not start a container per test method.
- Isolate test data: use transactional rollback where valid; otherwise clean/reset data explicitly. Tests must not depend on execution order or another test's data.
- Do not enable reusable containers across test runs by default. Revisit suite-wide sharing only if startup cost warrants it, with explicit lifecycle and isolation safeguards.

## Selection and coverage

- Start from the CR acceptance criteria and risk. Cover representative successful behavior first; add failure and boundary cases for material risks, not exhaustive input combinations.
- Prefer testing observable behavior over implementation details. Do not test private methods, React internal state or styling-only markup merely for coverage.
- Prioritize business invariants, permissions, data integrity, validation, error handling, API contracts and user interactions.
- Avoid redundant assertions across UT and IT: each layer should establish distinct confidence.
- No coverage percentage target or gate; do not add tests merely to increase coverage.
- Test new/changed important behavior; do not require exhaustive retroactive coverage of untouched bootstrap code.

## Shop isolation and evidence boundaries

For the approved [Shop ownership foundation](../03-architecture/ecommerce-shop.md), implement capability tests alongside each owning CR. Use at least two Shops, including two owned by the same principal, another Owner and a non-owning Platform Admin. Exercise permitted operations and rejected foreign IDs across detail/list/search/count/aggregate, nested resources, mutations, suggestions and reconciliation as applicable. A valid permission alone must not bypass current ownership or selected-Shop resource scope.

Cover Admin/Owner concurrent profile edits and global slug collisions, PENDING preparation/explicit activation, separate provisioning and preserved roles. Frontend tests must include session changes, same-principal Shop switching, dirty-navigation cancellation and late query/mutation/upload/recovery callbacks, preserving existing Category/Brand/Option regressions and keyboard/responsive behavior.

Keep evidence distinct:

- Mocked frontend tests establish UI/context handling, not real browser→BFF→Ecommerce authorization. Verify the actual integrated journey manually or through targeted service integration tests, and distinguish the evidence.
- Real-issued-token/resource-server tests must prove the actual Media→Ecommerce ownership path in #49 under concurrent requests, slow/unavailable verification, finite pools/queues/inflight budgets, exhaustion, timeout propagation, released resources, failure isolation and recovery. #44 separately verifies the full Ecommerce→Media→Ecommerce assignment path when its real consumer exists; do not add fake Product endpoints now.
- Disposable Media V1/V2 migration rehearsals must exercise representative intents/assets, uncertain provider states, active/expired leases and cleanup/recovery, preserving identities and scope constraints. They do not establish actual deployment provenance or safe cutover.
- Live provider checks establish Cloudinary behavior. Mocks, local HTTP adapter tests and token fixtures do not prove original/derivative denial, expiry or direct-upload release readiness.

The [four Media readiness categories](../03-architecture/media-service.md#migration-and-readiness-gates) separate approved implementation, rehearsal, authorized existing-data rollout and live-provider enablement. Report first failures, corrections/retries, unavailable checks and residual risks; never turn unexecuted evidence into a passing gate. No app tests are required solely for documentation changes.

## Naming and placement

- **Backend:** mirror production packages under each service's `src/test/java`. Use `*Test.java` for UT (Surefire) and `*IT.java` for IT (Failsafe); verify Maven/CI discovery. Do not create a test class for every production class—test meaningful behavior.
- **Frontend:** colocate UT, component and feature IT with their source files; use `*.test.ts` for tests without JSX and `*.test.tsx` when JSX is used. Do not split tests into `unit/`, `component/` or `integration/` folders, or require type-specific filename suffixes.
- **Frontend shared fixtures:** reserve `src/test/` for setup, MSW handlers, factories and shared render helpers, not feature test suites. Prefer role-based queries and user-event.

Example:

```text
services/ecommerce/src/test/java/.../catalog/category/
  application/CategoryServiceImplTest.java
  api/CategoryControllerIT.java
web/backoffice/src/features/categories/
  components/CategoryForm.tsx
  components/CategoryForm.test.tsx
  utils/categoryTree.ts
  utils/categoryTree.test.ts
  pages/CategoryListPage.tsx
  pages/CategoryListPage.test.tsx
web/backoffice/src/test/
  setup.ts
  mocks/
```

## Snapshot policy

- DOM snapshots are **not** required by default. Use only for a small, stable, reviewable render contract where a snapshot adds value beyond behavioral assertions.
- Automated visual regression suites are out of scope.
- Never auto-update snapshot baselines just to pass CI. Review and approve intentional baseline changes.

## TDD policy

TDD is optional. This is an explicit repository-specific exception to mandatory test-first steps in Superpowers; retain its other applicable workflow and verification gates.

Write tests before, alongside or after implementation as appropriate. Prefer a focused regression test for significant bugs when practical. Test agreed observable behavior, not implementation details. Preserve explicit security, data integrity and readiness requirements above.

## Verification and CI

- Backend PRs: run affected UT and relevant IT; provide database/container prerequisites when required. Do not claim IT ran unless its execution is confirmed.
- Frontend PRs: run relevant Vitest unit/component/integration tests plus applicable lint, format and build checks. FE IT must be deterministic with mocked network boundaries.
- Manual browser checks may verify critical integrated UI behavior when relevant; report them separately from automated tests.
- Report exact commands and outcomes, skipped checks and residual risks in the PR. Never mark unexecuted checks as passed.
