# Phase 6.4 — Category backend plan

> **For agentic workers:** Use superpowers:executing-plans after this detailed scope is reviewed. Repository pragmatic testing policy and the owner's no-commit/no-push instruction take precedence.

**Goal:** Apply the accepted Brand pilot's simpler structure to Category without changing its tree-editing behavior.

**Prerequisite:** Owner accepted Phase 6.3 and authorized progression to 6.4 on 2026-12-10. This document prepares the Category unit; it does not record its implementation or approve unrelated migrations.

**Architecture:** Concrete service and repositories, JPA entity writes/versioning, suitable jOOQ read projections. Keep tree operations and revision rules with Category. Reuse existing shared values/errors/text/HTTP mechanics; no new generic base classes, frameworks or dependencies.

**References:** [Master sequence](2026-12-07-phase-6-master.md), [persistence](../../06-development/persistence.md), [clean-code decisions](../../06-development/clean-code-decisions.md), [Category contract](../../../contracts/openapi/ecommerce.yaml).

## Scope and constraints

- Category only; Variant Option/Value and Shop follow as independently reviewed units. Frontend reconstruction starts in later slices.
- Preserve routes, JSON fields, status/error codes, permissions, global resource scope, defaults, slug limit 200, existing search/ordering and audit behavior. Do not copy Brand's case-fold/slug-allocation rules where Category differs.
- Preserve parent existence, cycle prevention, configured depth, subtree moves, contiguous sibling orders, hidden sibling positions, breadcrumbs and inherited effective visibility.
- Preserve entity versions and structure revision CAS; create retries remain bounded to three fresh transactions for structure conflict only. Preserve no-op semantics and batch all-or-nothing behavior.
- No migration/schema, API/client, authentication UX or business feature changes. Do not commit/push or rewrite unrelated working-tree changes.

## Current source evidence

- `CategoryController` maps web DTOs to nested `CategoryService` records; the service still performs structural input validation manually.
- `CategoryPersistence` has one production implementation, `JpaCategoryPersistence`, combining JPA CRUD/specifications and native recursive SQL. `CategoryManagementIT` wraps it to coordinate races.
- `CategoryService` owns tree moves/reorder/batches and transaction/revision behavior. Those private methods express real business work; file length alone does not justify a new service/interface per operation.
- Existing Category regression coverage includes 23 management IT and 3 demo-seed IT, plus security/API checks in the full Ecommerce suite.

## Task 1 — Inputs and direct service flow

**Files:** Category controller, service, application models, CategoryView and existing Category/security/contract tests.

- [x] Inventory actual consumers and normalization/error differences for every input, including nested structure-batch fields. Record any material ambiguity before changing behavior.
- [x] Use top-level immutable inputs for equivalent web/application operations. Retain service normalization for trimmed Category names/descriptions, slug fallback, enum defaults and cross-field/tree rules because changing their validation order would change existing responses.
- [x] Use shared Status/Visibility/CommonError and existing text helpers where semantics match; keep Category-specific depth/configuration and error codes.
- [x] Keep distinct list/tree/parent-candidate projections; place Category JPA-to-data mapping on the entity and remove redundant filter/page and operation records.
- [x] Exercise invalid sort input through HTTP and run focused contract/Category checks. No per-record or per-annotation tests were added.

## Task 2 — Persistence and read projections

**Files:** CategoryPersistence, JpaCategoryPersistence, SpringDataCategoryRepository, CategoryEntity, CategoryStructureStateEntity, CategoryService; introduce CategoryJpaRepository/CategoryQueryRepository only for these two real responsibilities.

- [x] Replace the one-implementation port with direct repository calls. Reworked race barriers around `CategoryJpaRepository` and `CategoryQueryRepository` spies without weakening assertions.
- [x] Preserve JPA entity versions, flush order, revision CAS, repeatable-read snapshots and fresh-transaction create retries.
- [x] Move list/count/subtree/effective-visibility/depth reads to jOOQ with generated tables, bound inputs, allowlisted ordering, ID tie-breaks and overflow-safe pagination.
- [x] Keep structural operation snapshots on JPA; no dependent jOOQ read was moved into a write unit of work.
- [x] Return Spring Data `Page<CategoryData>` from list queries and remove the pass-through filter/page wrappers.
- [x] Allow CategoryService to import only its own concrete JPA/query repositories; preserve other architectural boundaries.

## Task 3 — Verification and Category review gate

- [x] Run Category management, Demo seed, HTTP/security, contract and architecture checks through the full Ecommerce suite.
- [x] Re-prove opposite concurrent moves, create retry, stale-version conflicts, delete/reorder and parent/create races, and batch rollback through retained integration coverage.
- [x] Run Ecommerce `mvnw.cmd -o -B --no-transfer-progress verify` with existing generated output; no codegen, migration or build-tool changes were needed.
- [x] Check Spotless, `git diff --check`, unchanged contracts/migrations and source boundaries. No scan was started; the connected Sonar analysis still shows older CategorySlugPolicy findings from before this change.
- [x] Update durable progress from actual implementation, complete independent review, then stop for owner review before Variant Option/Value.

## Review focus

Optional/null image and parent semantics; Unicode/whitespace and Category slug behavior; tree depth after moving an entire subtree; visible-only structure edits and hidden slots; intermediate sibling-order uniqueness during multi-step batches; lost updates under concurrent revision CAS; SQL reads versus unflushed managed state. Preserve meaningful guards rather than deleting them as cosmetic complexity.

## Status

Implemented and verified on 2026-12-10. Independent read-only review found no concrete findings. The owner authorized continuation to Variant Option/Value and Shop on 2026-12-10; their work and verification are tracked in [the continuation plan](2026-12-10-phase-6-4-variant-shop.md).
