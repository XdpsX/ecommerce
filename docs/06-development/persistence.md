# Ecommerce persistence conventions

This guide records the approved target for Ecommerce persistence. It is not evidence that jOOQ is installed or that existing JDBC/JPA features have migrated. The accepted choice is recorded in [ADR-0005](../03-architecture/adr/0005-ecommerce-jpa-jooq-persistence.md).

## Choose the persistence mechanism by responsibility

- Use JPA for entity lifecycle, dirty checking, entity-oriented CRUD and optimistic locking.
- Use jOOQ for relational projections, dynamic search/filter/page, aggregation, CTE/window queries and bulk or conditional mutations when the SQL operation owns the needed atomicity.
- Select by data ownership and invariants, not a generic query-complexity threshold. A jOOQ-only feature does not need an artificial entity. Keep Identity and Media on their existing JDBC approach unless separately approved.
- Keep Flyway as the schema source. Keep generated jOOQ types inside persistence code; do not expose generated records as REST or feature API contracts.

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
