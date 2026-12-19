# Backend persistence conventions

This guide records the approved backend persistence target. Ecommerce, Media and Identity now use the approved approach for project-owned persistence. BFF and Notification have no project-owned application database persistence to migrate. The decision is recorded in [ADR-0005](../03-architecture/adr/0005-ecommerce-jpa-jooq-persistence.md).

## Choose the persistence mechanism by responsibility

- Use JPA for entity lifecycle, dirty checking, entity-oriented CRUD and optimistic locking.
- Use jOOQ for relational projections, dynamic search/filter/page, aggregation, CTE/window queries and bulk or conditional mutations when the SQL operation owns the needed atomicity.
- Select by data ownership and invariants, not a generic query-complexity threshold. Simple reads may remain JPA; a jOOQ-only feature does not need an artificial entity. Migrate project-owned JDBC persistence incrementally without forcing both mechanisms into every repository or adding persistence to stateless services.
- Keep maintained framework JDBC adapters (such as Spring Authorization Server and Spring Session stores) rather than replacing their implementation solely for stack uniformity. Standalone migration/maintenance tools may retain direct JDBC for schema changes and operator workflows outside application persistence; document these boundaries in each migration design.
- Keep Flyway as the schema source. Keep generated jOOQ types inside persistence code; do not expose generated records as REST or feature API contracts.

## Current service boundaries

- Ecommerce, Media and Identity generate service-local jOOQ types from their own Flyway migrations. Generated source is build output under each service's `target/generated-sources/jooq`; it is ignored by Git, excluded from formatting/scanning, and used only by persistence adapters.
- Media uses JPA for the asset entity lifecycle and scoped ordinary reads; jOOQ owns conditional asset transitions, upload-intent state, quota mutations and recovery/cleanup claims. Open EntityManager in View is disabled so reads after jOOQ mutations cannot return stale request-scoped managed entities. Its provider and offline maintenance workflows remain outside the application repository.
- Identity uses JPA for administrator entity lookup and lifecycle; jOOQ handles relational entitlements, security locks, project-owned authorization state, bootstrap transitions and audit persistence. Spring Authorization Server's registered-client and authorization serialization stores and Spring Session remain framework-managed JDBC integrations.
- BFF uses Redis-backed Spring Session and has no project-owned database persistence. Notification has no application database. Neither service adds a database dependency or generated schema types.
- Operator maintenance tools and test fixtures may use direct JDBC where they are outside application persistence.

## Transactions and managed state

- Use one datasource and connection pool with the Spring-managed transaction for mixed work. Do not start an independent jOOQ transaction inside a service transaction by default.
- Flush JPA before SQL that depends on pending entity writes. After SQL mutation, refresh or selectively clear affected entities when needed; never clear away unrelated pending changes.
- Prefer one mutation mechanism for an aggregate within a use case. Where SQL changes a versioned row, retain its version predicate and increment so stale writes still conflict.
- Define no-op, conflict, rollback and retry behavior explicitly. Do not assume a successful SQL statement proves that JPA's managed view is current.

## Generated source and verification

- Ecommerce codegen uses `tooling/jooq-codegen`, which starts disposable PostgreSQL 18.6 with Testcontainers, applies `services/ecommerce/src/main/resources/db/migration` through Flyway, then runs jOOQ `GenerationTool` while the same container is alive. It has no application database URL or credentials and does not use Docker CLI/service containers.
- Keep generated source under `services/ecommerce/target/generated-sources/jooq` in package `com.ecommerce.api.generated.jooq`; generated files are build output and remain untracked. Flyway's schema-history table is excluded.
- Spring Boot 4.1.2 manages the jOOQ runtime/codegen and Lombok versions; keep versions aligned and do not add overrides by default. The Ecommerce Maven build-helper attaches existing generated output during `generate-sources`; ordinary incremental compile/test reuses that output and does not start Testcontainers.
- For first setup, clean builds, or after a Flyway migration or managed jOOQ version change, run `tooling/scripts/codegen-ecommerce.ps1` from the repository root. It cleans Ecommerce target output, packages Identity for the auth integration tests, runs Testcontainers codegen, then verifies Ecommerce. CI cleans the generated directory on every run, regenerates from the current migrations, checks deterministic output and then runs an ordinary test without codegen.
- Spotless includes only authored `src/main/java` and `src/test/java`; Sonar excludes generated jOOQ output. IDEs should import/refresh the Ecommerce Maven project after generation so Maven's generated source root is recognized.
- `PersistenceFoundationIT` verifies pending JPA state is invisible to jOOQ before explicit flush and visible afterward; mixed JPA/jOOQ commit/rollback and versioned stale-write behavior are tested against PostgreSQL 18.6.

See [testing strategy](testing.md) for the repository's integration-test policy.
