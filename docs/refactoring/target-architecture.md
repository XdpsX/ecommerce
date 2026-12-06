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

## Pending decisions and evidence
- Verify Java 25, Spring Boot 4.1.2, Hibernate, PostgreSQL 18 and jOOQ edition/version/license compatibility using official sources.
- Define Flyway-based code generation, Maven/CI/local workflow, generated sources policy and reproducibility.
- Define shared datasource/transaction integration, flush ordering, stale entities, version handling and rollback for mixed JPA/jOOQ operations.
- Audit actual Category, Brand, Variant Option and Shop implementation and migration cost; preserve API, Unicode semantics, locking, ownership and data.
- Complete reference research (YAS, hospital-management-system, internal/legacy repositories and credible production experience); distinguish examples from verified production adoption.
- Frontend architecture, domain and multi-vendor assessment, migration sequencing, acceptance tests and final owner approval.
- No dependency changes, code migration or canonical architecture updates in Phase 4. Phase 6 implements approved decisions; durable documentation is updated to reflect actual implementation.

## Phase 4 completion gate
All material decisions and migration constraints documented, unresolved risks explicitly accepted or resolved, owner approves this handoff and progress ledger updated. Implementation belongs to later phases. Transfer durable decisions into canonical docs before temporary directory removal after Phase 7.
