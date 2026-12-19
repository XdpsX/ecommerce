# ADR-0005: Hybrid JPA and jOOQ persistence

- **Status:** Accepted; implementation and PostgreSQL compatibility verification completed for Ecommerce, Media and Identity on 2026-12-19
- **Date:** 2026-12-07
- **Scope extended:** 2026-12-19; owner approved the same responsibility-based direction for project-owned backend persistence, including Media and Identity. Both services now have local codegen and persistence adapters; framework-managed JDBC integrations remain.

## Context

Ecommerce has entity-backed capabilities and relational operations that benefit from explicit SQL. A single persistence approach would either weaken entity lifecycle handling or make relational projections and conditional writes less direct.

## Decision

Use JPA and jOOQ together in the Ecommerce service, with Flyway as the schema authority. Retain JPA for entity lifecycle, dirty checking, entity-oriented CRUD and optimistic locking. Use jOOQ for relational projections, search/filter/page queries, aggregation and SQL operations whose atomic or bulk behavior belongs in the database. Choose per operation and invariant, not by vague query-complexity thresholds.

Prefer the Spring Boot dependency-management version of the jOOQ 3.21.x Open Source Edition (Apache-2.0). Verify the exact effective version and Java/PostgreSQL behavior before adoption. The initial Identity/Media JDBC exemption is superseded by the owner's 2026-12-19 scope extension: migrate their project-owned persistence incrementally using the same responsibility-based selection. Keep framework-maintained JDBC stores and standalone schema/maintenance tooling where replacing them would require custom infrastructure unrelated to this goal. No service must introduce an entity or both mechanisms solely for uniformity.

## Consequences

- One datasource and Spring-managed transaction coordinate both approaches. JPA must be flushed before dependent SQL; after SQL mutations, refresh or carefully clear affected managed state without discarding pending changes.
- Versioned SQL mutations preserve version predicates, increments and conflict semantics. Use one mutation mechanism per aggregate per use case unless a deliberate transaction design proves otherwise.
- jOOQ generated source is a persistence detail, regenerated from Flyway schema in a disposable PostgreSQL 18 database, and stays under the ignored build output. Code-generation commands and generated-source lifecycle remain pending implementation verification.
- Real PostgreSQL integration tests must cover mixed rollback, visibility/flush behavior, stale managed state, version conflicts and deterministic regeneration before the Brand pilot expands.

## Alternatives considered

- JDBC only: straightforward SQL, but less support for entity lifecycle and dirty checking.
- JPA only: consistent entity lifecycle, but relational reads and conditional/bulk SQL are less direct.
- JPA with Querydsl or Spring Data JDBC: not selected; these do not match the approved combination of existing JPA and type-safe SQL capabilities.
- jOOQ first: explicit SQL throughout, but discards useful entity lifecycle behavior already used by Ecommerce.

See [persistence conventions](../../06-development/persistence.md) for implementation boundaries and verification requirements.
