# Target architecture — Phase 4 working decision record

Temporary implementation handoff. This is not a description of the implemented architecture. Approved means owner agreed to direction, not that implementation or technical validation is complete. Phase 4 is read-only with respect to application code.

## Approved direction

### System architecture
Retain monorepo, Ecommerce modular monolith, independent Identity and Media, Backoffice BFF and frontend. Notification skeleton and Storefront remain deferred. No new architecture framework or cross-service runtime library by default. Preserve service data ownership, OAuth/OIDC, security boundaries and multi-vendor direction.

### Persistence (F02)
Use JPA + jOOQ in Ecommerce API. JPA for entity/aggregate lifecycle, dirty checking, entity-based CRUD and optimistic locking. jOOQ for relational projections, dynamic search/filtering, read-model pagination, aggregation, CTE/window functions, bulk and atomic conditional mutations. Do not classify by vague query complexity. Flyway owns schema; Spring manages transactions. Keep existing JDBC in Identity and Media unless demonstrated need. No Querydsl, MyBatis or Spring Data JDBC addition by default.
Alternatives considered: JDBC, JPA + Querydsl, Spring Data JDBC + jOOQ, jOOQ-first. Owner chose hybrid JPA + jOOQ; benefit is ORM lifecycle plus type-safe SQL, cost is two persistence models and code generation.

### Backend organization (F03)
Feature-first modular architecture, pragmatic layered default, selective hexagonal boundaries. Keep feature ownership and acyclic dependencies. Default Controller -> Service -> Repository; service owns business orchestration and transaction. Use concrete services and jOOQ query repositories, Spring Data repository interfaces directly. No mandatory wrapper ports, service interfaces/Impl pairs, generic base classes or one class per use case. Keep meaningful external provider abstractions (e.g. MediaStorage). JPA entity may be domain model; separate only when justified. Never serialize entities directly as REST contracts. Request/response DTOs; mapper classes only when useful. Generated jOOQ records are persistence details. No direct cross-module writes or arbitrary repository access; explicit module contracts and designed cross-module read projections. Use feature subpackages such as controller/service/repository/entity/dto/exception only when needed; richer domain/integration/event packages when justified. Technical services need not mimic business layering. No wholesale package rename for uniformity alone.

Illustrative Brand target: BrandController, BrandService, BrandRepository (JPA), BrandQueryRepository (jOOQ), Brand entity, request/response/filter DTOs, feature exception and slug policy. Actual class count and names depend on contracts. Current BrandPersistence/JpaBrandPersistence wrapper is a candidate for simplification, not approved deletion without behavior review.

### Other initial findings
F01 correct documentation drift after checking actual P2.5 scope; Shop first issue implemented before interruption, full foundation not claimed. F04 BFF filter duplication may be simplified in Phase 6 while preserving header stripping, token relay and route allowlists. F05 retain essential token rotation/replay, session expiry, upload recovery, locking and data integrity behavior.

## Approved persistence technical design (P01–P13)
- P01–P02: target jOOQ 3.21.x Open Source Edition (Apache 2.0), prefer Spring Boot BOM; confirm effective POM, exact patch, Java/PostgreSQL support and license before adoption. Keep runtime and generator versions aligned. No unrelated platform upgrade.
- P03–P05: Flyway is schema source of truth. Generate against disposable real PostgreSQL 18 via Testcontainers, never mutable developer or production database. Do not commit generated sources; target/generated-sources/jooq, package com.ecommerce.api.generated.jooq. Exclude generated code from formatting, Sonar analysis and routine agent exploration. Generate on first setup, migration/version change, clean build and CI; ordinary incremental compile/test should reuse current output. Ensure stale output cannot silently pass CI; document exact Maven lifecycle, IDE setup and scanner preparation. Plugin choice and reproducibility require validation.
- P06–P07: one datasource/pool and Spring-managed transaction, normally JpaTransactionManager with transaction-aware jOOQ connection handling. No independent jOOQ transaction inside service transaction by default. Flush JPA before dependent SQL reads/writes; refresh or carefully clear stale managed entities after SQL mutation, never discard pending changes. Prefer one mutation mechanism per aggregate per use case. SQL mutations of versioned rows must preserve version predicates/increments and conflict semantics; verify rollback across both technologies and applicable rollback rules.
- P08–P09: use feature Repository (JPA), QueryRepository (jOOQ read projections), MutationRepository (jOOQ atomic/bulk writes) only where needed. A feature may use jOOQ alone; no artificial entity or wrapper. Entity lookup/existence checks supporting lifecycle may remain JPA.
- P10: map projections directly to suitable DTO/record when semantics match; generated records remain persistence details. No default MapStruct or redundant intermediate models. Preserve API contracts.
- P11: migrate Brand first as reference after foundation, then Category, Variant Option, Shop and shared cleanup, subject to detailed dependency and behavior audit. Preserve Unicode normalization, unique constraints, hierarchy/reorder, CAS, version checks and shop ownership.
- P12: retain Identity and Media JDBC absent demonstrated need.
- P13: real PostgreSQL Testcontainers integration tests; no H2 substitute. Verify mixed rollback, flush visibility, stale entity handling where applicable, versioned SQL conflicts, clean schema generation, Brand regression and shop isolation. Preserve existing critical invariants; risk-based tests, no coverage gate.

## Mandatory agent documentation handoff
Before Phase 6 persistence implementation, publish approved target rules in canonical docs with explicit transitional scope (do not claim legacy code already conforms). Proposed destinations: ADR for persistence decision and trade-offs; docs/06-development/persistence.md for operational conventions; code-organization.md for module/package boundaries; conventions.md for general naming/maintainability; testing.md for risk-based persistence checks; tooling/ for reproducible codegen setup. Confirm actual canonical paths and indexes before editing. AGENTS.md must direct both implementers and reviewers to relevant canonical rules, using concise links and progressive disclosure, not duplicate entire documents. Superpowers remains workflow orchestration; no new CR skills required.
Planning must identify applicable constraints and migration risks. Implementation must follow them. Review must inspect full affected diff for transaction participation, flush/stale state, versioning, rollback, ownership, generated source reproducibility, API compatibility, unnecessary abstraction and evidence of critical tests. Record deviations with justification and owner approval where material. Phase 7 verifies canonical docs and agent entry points are sufficient without this temporary directory; no permanent links to temporary files.

## Pending decisions and evidence
- Verify Java 25, Spring Boot 4.1.2, Hibernate, PostgreSQL 18 and jOOQ edition/version/license compatibility using official sources.
- Validate approved code generation design and exact Maven/CI/local integration during Phase 6.
- Validate approved transaction design with real mixed JPA/jOOQ integration tests during Phase 6.
- Audit actual Category, Brand, Variant Option and Shop implementation and migration cost; preserve API, Unicode semantics, locking, ownership and data.
- Complete reference research (YAS, hospital-management-system, internal/legacy repositories and credible production experience); distinguish examples from verified production adoption.
- Frontend architecture, domain and multi-vendor assessment, migration sequencing, acceptance tests and final owner approval.
- No dependency changes, code migration or canonical architecture updates in Phase 4. Phase 6 implements approved decisions; durable documentation is updated to reflect actual implementation.

## Phase 4 completion gate
All material decisions and migration constraints documented, unresolved risks explicitly accepted or resolved, owner approves this handoff and progress ledger updated. Implementation belongs to later phases. Transfer durable decisions into canonical docs before temporary directory removal after Phase 7.
