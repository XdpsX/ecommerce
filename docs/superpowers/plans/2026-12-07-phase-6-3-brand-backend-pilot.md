# Phase 6.3 Brand Backend Pilot Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Start only after the owner has reviewed and explicitly accepted Phase 6.2. Stop for pilot review and explicit owner approval before Phase 6.4.

**Goal:** Apply the approved Ecommerce layered persistence direction to Brand, using the Phase 6.2 JPA+jOOQ foundation while preserving the current API, data, concurrency and business behavior.

**Architecture:** Keep the feature-first package structure. The web adapter owns REST request DTOs; the application service owns use-case commands and orchestration; JPA owns Brand writes, entity lifecycle and versioning; jOOQ query code owns suitable read projections. Prefer concrete service-to-repository calls. Keep a port only if a demonstrated production boundary needs it, not merely to preserve an existing test fixture or architecture assertion. Keep existing application result/filter types where they already express the boundary; do not add parallel mapping layers or generic abstractions.

**Tech Stack:** Existing Java 25, Spring Boot 4.1.2, JPA, the approved Phase 6.2 jOOQ generated sources, PostgreSQL 18 and current Ecommerce tests. Use inherited dependency/plugin versions.

**Spec:** `docs/refactoring/requirements.md`; `docs/03-architecture/adr/0005-ecommerce-jpa-jooq-persistence.md`; `docs/06-development/persistence.md`, `code-organization.md`, `conventions.md`, `testing.md`; `docs/superpowers/plans/2026-12-07-phase-6-master.md`.

## Gates and constraints

- Prerequisite: Phase 6.2 foundation has passed independent review and received explicit owner approval. If that approval is absent, do not begin this plan.
- No schema/migration, OpenAPI, generated client, auth UX, unrelated feature, or broad persistence rewrite.
- Preserve Brand uniqueness, Unicode/case-fold search, slug generation/length, defaults, active/visibility behavior, audit values, version conflicts, no-op updates, deletion semantics, ordering/pagination, validation and API error mapping.
- jOOQ generated types remain inside persistence adapters. Do not serialize entities or generated records from REST endpoints.
- Compare existing Category, Variant and Shop implementations before consolidating a mechanism. Reuse only behavior that is technically equivalent; Brand policy stays Brand-owned.
- Lombok has been enabled incrementally in the five service builds by 6.2. Apply it to a Brand class only when it removes boilerplate without obscuring invariants or changing behavior; do not annotate JPA entities by default.
- No commit, push, PR, merge or start of Phase 6.4 in this plan.

## Review focus

- Layering: controller handles HTTP concerns; service handles use cases and transaction boundary; JPA repository handles writes/aggregate persistence; jOOQ query repository handles read projections.
- DTO organization: REST request DTOs and application command/query types are top-level when they form an independently useful boundary; existing `BrandData`, `BrandFilter`, `BrandPageData` and `BrandView` are reused where suitable.
- Reuse: explain decisions against Category JPA/version behavior, Variant JDBC compare-and-set, and Shop transaction/verification behavior; no shared abstraction without proven identical semantics.
- Concurrency fixture continues proving the slug collision/race outcome after removal or retention of the production persistence port is evaluated.
- Generated code is excluded from formatter/scanner and is never exposed beyond persistence.

---

### Task 1: Map current behavior and peer-feature mechanisms

**Files:**

- Read: `services/ecommerce/src/main/java/com/ecommerce/api/brand/`
- Read: `services/ecommerce/src/test/java/com/ecommerce/api/brand/application/BrandManagementIT.java`
- Read: `services/ecommerce/src/test/java/com/ecommerce/api/brand/domain/service/BrandSlugPolicyTest.java`
- Read: `services/ecommerce/src/test/java/com/ecommerce/api/contract/EcommerceOpenApiContractTest.java`
- Read: `services/ecommerce/src/test/java/com/ecommerce/api/ArchitectureBoundaryTest.java`
- Read: relevant Category, Variant and Shop services/repositories/tests

- [x] Inventory every Brand endpoint, request/response field, filter/sort rule, persistence operation, transaction, exception mapping and existing test assertion. Treat migrations and tests as behavior evidence.
- [x] Compare Category JPA optimistic locking, Variant SQL compare-and-set, and Shop transaction/verification only for the specific mechanics Brand needs. Record which behavior is shared and which is feature-specific in the implementation notes/progress.
- [x] Decide whether `BrandPersistence` is still needed. Prefer a concrete `BrandRepository` used by `BrandService`; keep a port only if a demonstrated production boundary needs it. In either case preserve a test-only way to coordinate the existing concurrency race test.

**Implementation notes:** Brand exposes list, slug suggestion, get, create, update and delete. Preserve the existing request/response fields and OpenAPI contract; list retains page defaults 0/20, q/status/visibility filters, `name|createdAt|updatedAt` sorts, asc/desc directions, `id ASC` tie-break, literal substring search and total count. Preserve NFC/trim/code-point limits, PostgreSQL Unicode casefold name uniqueness/search, exact slug uniqueness and bounded `base` plus `-1..-100` suggestion, INACTIVE/PRIVATE defaults, logo KEEP/SET/REMOVE, audit timestamps/actors, JPA `@Version`, stale-write conflicts, no-op version/audit stability, unreferenced deletion and mapped HTTP errors. These are exercised by `BrandManagementIT`, `BrandSlugPolicyTest` and `EcommerceOpenApiContractTest`, with V3 as schema authority.

Category also uses JPA optimistic locking, so Brand retains JPA entity writes, flush and no-op optimistic validation. Variant's JDBC compare-and-set is a distinct write model and Shop's SQL transaction plus remote owner verification has no Brand equivalent; neither is consolidated. Brand's single `BrandPersistence` implementation only wraps Spring Data/entity mapping and has no production substitution boundary. Remove that application port, keep a concrete `BrandJpaRepository` for JPA writes and add a focused `BrandQueryRepository` for jOOQ read projections. Replace the IT-only barrier decorator with a Mockito spy on the concrete repository so all concurrent mutation/pause assertions remain intact.

**Acceptance:** The scoped refactor has a behavior checklist and an explicit, evidence-backed layering/reuse decision before source edits.

### Task 2: Organize the web and application boundaries

**Files:**

- Modify: `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/web/BrandController.java`
- Create or move: `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/web/CreateRequest.java`
- Create or move: `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/web/UpdateRequest.java`
- Modify: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/service/BrandService.java`
- Create or move: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/model/BrandCreateCommand.java`
- Create or move: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/model/BrandUpdateCommand.java`
- Create or move: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/model/BrandListQuery.java`
- Update direct callers and test fixtures in the Brand/OpenAPI test files listed in Task 1.

- [x] Move HTTP request types out of nested controller scope into top-level `adapter.web` DTOs; keep bean validation and JSON/OpenAPI-visible shape unchanged.
- [x] Move use-case command/query records out of nested service scope into top-level application model types. Keep mapping at the web boundary direct and explicit; do not add a generic mapper or duplicate response models.
- [x] Reuse existing top-level application types (`BrandData`, `BrandFilter`, `BrandPageData`, `BrandView`) where their current meaning fits. Add a type only when it represents a real boundary or projection not already modeled.
- [x] Keep the JPA entity as persistence-owned data with its existing validation, defaults, audit and version semantics. Do not add a parallel domain entity without a behavior need.

**Acceptance:** Package ownership is clear from imports and types; generated/JPA persistence types do not cross into web; serialized API schema and validation behavior remain unchanged.

### Task 3: Keep JPA writes and isolate jOOQ read projections

**Files:**

- Modify or replace: `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/persistence/JpaBrandPersistence.java`
- Modify or replace: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/port/BrandPersistence.java` (remove only if Task 1 justifies it)
- Create: `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/persistence/BrandQueryRepository.java`
- Modify: `services/ecommerce/src/main/java/com/ecommerce/api/brand/application/service/BrandService.java`
- Reuse: generated Brand table types under `services/ecommerce/target/generated-sources/jooq/`

- [x] Keep create/update/delete and JPA optimistic version handling on the existing Spring Data/JPA path. Preserve transaction boundaries and flush/refresh/version behavior required by mixed JPA+jOOQ transactions.
- [x] Move list/search/filter/count/page projection SQL to a focused jOOQ query repository only where it matches current behavior. Use explicit selected fields and map to existing application result types; generated records stay in the adapter.
- [x] Preserve Unicode and case-fold semantics, deterministic tie-break ordering, count/page consistency, allowed sort fields, slug lookup/allocation and overflow/error behavior. Verify all SQL semantics against current migrations and tests before replacing a query.
- [x] Prefer concrete `BrandService -> repository` dependencies. If keeping `BrandPersistence`, document the specific boundary it protects and why a concrete repository/test fixture cannot meet that need.
- [x] Keep JPA entity mapping where appropriate for writes; avoid duplicate conversion layers. Any jOOQ read projection maps once to the application type at the adapter boundary.

**Acceptance:** Writes retain JPA lifecycle and optimistic locking; jOOQ is limited to justified read projections; all results and errors match the existing Brand contract.

### Task 4: Preserve regression and concurrency evidence

**Files:**

- Modify: `services/ecommerce/src/test/java/com/ecommerce/api/brand/application/BrandManagementIT.java`
- Modify: `services/ecommerce/src/test/java/com/ecommerce/api/brand/domain/service/BrandSlugPolicyTest.java` only if the policy seam changes
- Modify: `services/ecommerce/src/test/java/com/ecommerce/api/contract/EcommerceOpenApiContractTest.java`
- Modify: `services/ecommerce/src/test/java/com/ecommerce/api/ArchitectureBoundaryTest.java`
- Add focused query repository tests only for uncovered SQL behavior.

- [x] Retain integration assertions for defaults, Unicode/case-fold uniqueness and search, slug allocation, status/visibility, audit, updates, no-op version stability, stale-version conflicts, delete behavior, pagination/filtering/sort and API error mapping.
- [x] Preserve the concurrent slug allocation/race assertion. If production `BrandPersistence` is removed, use a test-only repository spy/decorator or equivalent fixture; do not weaken the barrier or replace the race assertion with sequential calls.
- [x] Keep OpenAPI contract expectations unchanged; update only Java references affected by DTO relocation.
- [x] Align only the Brand assertions in `ArchitectureBoundaryTest` with the approved layered dependency direction: allow Brand application services to call their own concrete repositories instead of banning every `.adapter.` import. Keep HTTP concerns out of application/domain code, keep JPA entities and generated jOOQ types inside persistence, and preserve cross-feature dependency restrictions. Do not weaken Category or Variant rules, delete the whole test, or retain a production port solely to satisfy the old assertion.
- [x] Add focused tests for any query behavior not already exercised through `BrandManagementIT`, including empty results, tie ordering and rejected sort keys if not covered.

**Acceptance:** Existing behavioral coverage remains at least as strong; concurrent writers still prove one valid outcome with no duplicate slug/data loss; no contract snapshot or API behavior changes.

### Task 5: Verify, review and stop at the pilot gate

**Files:**

- Update only if evidence requires: `docs/06-development/persistence.md`, `docs/06-development/code-organization.md`, `docs/refactoring/progress.md`

- [x] Run focused Brand tests using the repository's configured Surefire/Failsafe selectors: `./mvnw -B -Dtest=BrandSlugPolicyTest test` and `./mvnw -B -Dit.test=BrandManagementIT verify` from `services/ecommerce` with Phase 6.2-generated output available. The second command also runs the unit suite, including `ArchitectureBoundaryTest`; no unit-test skip configuration is needed.
- [x] Run `./mvnw -B --no-transfer-progress verify` with the Phase 6.2 codegen runbook/CI path as appropriate; verify the OpenAPI contract test and existing Ecommerce suite.
- [x] Inspect the final diff and `git diff --check`. Confirm migrations, generated output, API schema, auth UX and unrelated features are unchanged. Confirm Spotless/Sonar exclude generated code and report actual scanner evidence or unavailable checks; Sonar was not rerun for this pilot.
- [x] Record actual test results, deviations, remaining risks, the peer-feature reuse decisions, and whether the production persistence port was retained or removed in `docs/refactoring/progress.md`.
- [x] Complete independent pilot review and resolve its P3 finding: the boundary test now validates each imported Brand adapter dependency against the allowed repository set without requiring both imports.
- [x] Owner accepted the pilot on 2026-12-10 and authorized Phase 6.4. Category is the next independently reviewed migration unit; no commit/push authorized.

**Acceptance:** Brand pilot review is independently actionable, behavior and contracts are preserved, checks are recorded, and Phase 6.4 remains gated on owner approval.

Owner review requested an additional [Brand boundary cleanup](2026-12-09-brand-boundary-cleanup.md). That follow-up records the validation and shared HTTP changes, their verification and remaining owner gate; the initial pilot verification above remains historical evidence.
