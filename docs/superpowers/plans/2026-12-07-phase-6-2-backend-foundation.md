# Phase 6.2 Backend Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Stop at the owner gate; do not start Phase 6.3 from this plan.

**Goal:** Establish a reproducible Ecommerce JPA+jOOQ build/test foundation and enable managed Lombok annotation processing across the five backend services without changing feature behavior.

**Architecture:** Keep Flyway migrations as schema authority. Use a small Maven codegen harness with Testcontainers to start disposable PostgreSQL 18, apply Flyway and run jOOQ code generation in one JVM/container lifecycle, writing only to ignored Ecommerce `target/` output. Use the same Spring-managed transaction for runtime JPA and jOOQ, and keep source adoption of Lombok incremental. This foundation ends with independent review and explicit owner approval before the separate Brand pilot.

**Tech Stack:** Java 25, Spring Boot 4.1.2 parent/BOM, Maven Wrapper 3.10.0, Lombok annotation processor, jOOQ Open Source Edition, Flyway, PostgreSQL 18, Testcontainers, GitHub Actions.

**Spec:** `docs/refactoring/requirements.md` (Backend organization, persistence/codegen, Lombok and behavior requirements); `docs/superpowers/plans/2026-12-07-phase-6-master.md`; canonical targets `docs/06-development/persistence.md`, `conventions.md` and `testing.md`.

## Global Constraints

- Phase 6.1 owner review and separate implementation authorization are prerequisites.
- Use the inherited Spring Boot parent/BOM versions; omit versions for managed dependency and plugin coordinates. Verify effective POM values; do not add version overrides by default.
- Configure Lombok processing for JDK 25 in all five service POMs, use `provided` scope, and do not perform a bulk source migration in this foundation.
- Immediate source adoption is limited to a small, reviewable change in each service only where an approved annotation removes boilerplate without changing behavior. If a service has no suitable candidate in this foundation, record it for that service's next approved slice; Lombok adoption remains an incremental five-service decision, never a reason to add annotations mechanically.
- Add jOOQ only to Ecommerce. Keep Flyway as schema authority and Identity/Media persistence unchanged.
- Generate only from Flyway migrations applied to disposable PostgreSQL 18 started and owned by Testcontainers. Do not use Docker CLI scripts or a GitHub Actions PostgreSQL service for codegen. Never connect codegen to developer, shared, staging or production data.
- Generated sources belong under `services/ecommerce/target/generated-sources/jooq`, package `com.ecommerce.api.generated.jooq`; do not commit them.
- Ordinary incremental `compile`/`test` reuses existing generated output. A clean build, migration change, jOOQ version change, first setup and CI run generation from a fresh migrated database.
- Preserve all API, data ownership, transaction, authorization and observable behavior. No auth UX, OpenAPI or schema change, broad refactor, commit, push, PR or merge.
- Complete Phase 6.2, review its diff and stop for explicit owner approval. Phase 6.3 is a separate plan and gate.

## Review Focus

- Changed Flyway migrations or inherited jOOQ version with stale local output: the documented generation command rebuilds from a fresh schema; CI cannot pass using a cached `target/` directory.
- Ordinary incremental test after generation: Maven reuses output without starting PostgreSQL or running codegen.
- Lombok processor unavailable under JDK 25: compilation of production constructor usages fails; no Lombok library appears in packaged runtime.
- JPA writes followed by jOOQ reads/mutations in one transaction: flush visibility, commit/rollback and managed state remain correct.
- Generated Java accidentally formatted, indexed as authored source or reported by Sonar: source include/exclusion rules keep it out of those tools.

---

### Task 1: Enable Lombok's managed processor foundation

**Files:**

- Modify: `services/identity/pom.xml`
- Modify: `services/ecommerce/pom.xml`
- Modify: `services/media/pom.xml`
- Modify: `services/backoffice-bff/pom.xml`
- Modify: `services/notification/pom.xml`

**Interfaces:**

- Consumes: Lombok version and Maven compiler plugin version from inherited Spring Boot 4.1.2 parent/BOM.
- Produces: all five modules resolve the same compile-time Lombok processor, verified through production compilation. Safe constructor-only uses are adopted in Identity (`AdministratorDirectory`), Ecommerce shared errors (`ApiProblems`) and Backoffice BFF (`LogoutCorrelationStore`); Media's named clock mapping and Notification's application skeleton have no worthwhile candidate in this foundation and remain for their owning slices.

- [x] **Step 1: Configure Lombok in each service POM**

Add `org.projectlombok:lombok` with `provided` scope and no `<version>`. Configure it as an explicit compiler annotation processor in each service's existing `maven-compiler-plugin` setup, also without a version. Preserve any other existing processors. Do not alter Java/source level or add Lombok to runtime packaging.

- [x] **Step 2: Verify the processor through production compilation**

Verify annotation processing by compiling the approved production constructor usages. Do not add a test-local getter fixture solely to prove Lombok works.

- [x] **Step 3: Verify the managed versions and runtime scope**

Run from each of the five service directories: `./mvnw -B help:effective-pom` and inspect the Lombok and compiler-processor entries. Expected: Lombok resolves to the parent-managed `1.18.48`, compiler plugin resolves to `3.15.0`, and no child version override exists. Run each service's `./mvnw -B --no-transfer-progress -DskipTests package`; expected: all five compile, production constructor usages compile, and Lombok is absent from packaged runtime dependencies.

**Acceptance:** The five POMs consistently use parent-managed Lombok and explicit JDK 25 annotation processing; package/build succeeds; any production annotation use is small, justified and behavior-preserving; no runtime Lombok dependency is present.

**Source adoption decision:** The processor foundation is required now in all five services. Where inspection finds an obvious safe candidate, apply the smallest annotation use in that service during its approved slice; otherwise defer only that service's source annotation to its next feature/supporting-service slice and record the reason. Do not interpret “incremental” as permission to omit Lombok from the approved five-service rollout or to defer all source use indefinitely. Avoid `@Data`, unrestricted setters, `@SneakyThrows`, and unreviewed entity equality/string generation.

### Task 2: Add the Ecommerce jOOQ runtime and a Testcontainers codegen harness

**Files:**

- Modify: `services/ecommerce/pom.xml`
- Create: `tooling/jooq-codegen/pom.xml`
- Create: `tooling/jooq-codegen/src/test/java/com/ecommerce/tooling/codegen/EcommerceJooqCodegenIT.java`
- Keep generated output only under: `services/ecommerce/target/generated-sources/jooq`

**Interfaces:**

- Consumes: Flyway migration files in `services/ecommerce/src/main/resources/db/migration/`; Testcontainers owns the ephemeral PostgreSQL 18 lifecycle.
- Produces: Spring Boot-managed `DSLContext` and generated persistence types in `com.ecommerce.api.generated.jooq`; no generated type crosses the persistence boundary.

- [x] **Step 1: Add the Spring Boot jOOQ starter**

Add `org.springframework.boot:spring-boot-starter-jooq` to Ecommerce with no version. Do not add another datasource, pool or standalone `org.jooq:jooq` version.

- [x] **Step 2: Configure the Testcontainers codegen harness**

Create a small standalone Maven harness under `tooling/jooq-codegen` using parent-managed jOOQ codegen, Flyway, PostgreSQL JDBC and Testcontainers dependencies. Its integration test starts a fresh `PostgreSQLContainer` for 18.6, applies Flyway from `services/ecommerce/src/main/resources/db/migration/`, and invokes jOOQ's `GenerationTool` programmatically in the same test/JVM while the container is alive. Configure PostgreSQL `public` schema and output/package as `services/ecommerce/target/generated-sources/jooq` / `com.ecommerce.api.generated.jooq`. Fail on migration or generation errors and ensure the container is stopped by Testcontainers. No host URL, credentials, Docker CLI, persistent volume or externally managed database is accepted by the harness.

Bind the parent-managed Maven Failsafe Plugin to `integration-test` and `verify` in the harness so `EcommerceJooqCodegenIT` actually runs with `./mvnw -f tooling/jooq-codegen/pom.xml verify`. Pass the generated output path as a required Maven property; fail rather than silently writing to a different directory. Configure `GenerationTool` directly in the IT and keep its dependencies (jOOQ codegen, Flyway, PostgreSQL JDBC, Testcontainers JUnit/PostgreSQL modules and JUnit) parent-managed with no explicit versions.

- [x] **Step 3: Keep ordinary builds incremental**

Add the parent-managed `org.codehaus.mojo:build-helper-maven-plugin` to the normal Ecommerce build and bind `add-source` at `generate-sources` for `${project.build.directory}/generated-sources/jooq`. A normal incremental `./mvnw test` after a prior generation compiles from existing output and neither starts Testcontainers nor runs codegen. A `clean` removes generated output; the clean-build command first cleans Ecommerce, then runs the standalone Testcontainers harness, then builds Ecommerce without cleaning again.

- [x] **Step 4: Exclude generated source from authored-code tools**

In the existing Spotless Java configuration in `services/ecommerce/pom.xml`, explicitly include `src/main/java/**/*.java` and `src/test/java/**/*.java`; do not include `target/generated-sources`. Set Ecommerce's Maven Sonar property to exclude `target/generated-sources/jooq/**/*.java`. Confirm existing repository ignore rules continue to ignore `target/`.

**Acceptance:** Effective POMs show inherited versions for the jOOQ runtime and harness dependencies without overrides. One harness invocation starts a disposable PostgreSQL 18.6 container, applies the current Flyway history, generates compilable sources under only the stated Ecommerce target directory, and stops its container even on failure.

### Task 3: Provide a safe local generation command and runbook

**Files:**

- Create: `tooling/scripts/codegen-ecommerce.ps1`
- Modify: `tooling/scripts/README.md`
- Modify: `services/ecommerce/README.md`
- Modify: `docs/06-development/persistence.md`

**Interfaces:**

- Consumes: Maven Wrapper and the Testcontainers harness from Task 2; Testcontainers checks and uses the Docker daemon.
- Produces: generated sources for first setup, clean builds, migration changes or managed jOOQ version changes; normal incremental compile/test remains database-free.

- [x] **Step 1: Implement a disposable-database wrapper**

The PowerShell script invokes the Ecommerce Maven Wrapper to clean Ecommerce generated output, packages Identity for Ecommerce's real auth integration test, runs `./mvnw -B -f tooling/jooq-codegen/pom.xml verify` with both repository-root and output-directory properties set, then runs Ecommerce `verify` without cleaning again. Testcontainers creates and removes the disposable database; the script does not call Docker CLI or manage containers itself. Stop on the first failure and return the failing exit code.

- [x] **Step 2: Document exactly when generation runs**

Document the script command as the required first-setup/clean-build/migration-or-jOOQ-version-change path. Document `./mvnw -B test` as the normal incremental path that reuses current output. State that CI always starts with a clean target and regenerates through the same Testcontainers harness. Record the required Docker daemon and JDK 25 prerequisites only after exercising them.

- [x] **Step 3: Verify codegen failure cleanup**

Run the harness once successfully, then induce failure using an output path outside the only allowed generated directory. Expected: non-zero Maven result; Testcontainers still owns and reaps the started disposable container; the tracked tree and persistent volumes are untouched.

**Acceptance:** A Windows developer has one documented, Testcontainers-backed regeneration command; ordinary incremental compile/test does not start a container. No app database or existing compose volume is touched.

### Task 4: Make Ecommerce CI prove fresh and repeatable Testcontainers generation

**Files:**

- Modify: `.github/workflows/ecommerce-ci.yml`
- Reuse: `tooling/jooq-codegen` Testcontainers harness from Task 2

**Interfaces:**

- Consumes: GitHub Actions runner's Docker daemon and the same Testcontainers codegen harness used locally.
- Produces: a clean CI compile from the current migrations and a check that subsequent incremental Maven test reuses generated output.

- [x] **Step 1: Require runner Docker availability for the Testcontainers harness**

Do not configure a PostgreSQL service container or codegen credentials. Do not cache `services/ecommerce/target`; keep the existing Maven dependency cache. The Testcontainers harness starts PostgreSQL 18.6 on the runner's Docker daemon.

- [x] **Step 2: Replace the build command with a clean codegen verification**

Clean Ecommerce and assert `services/ecommerce/target/generated-sources/jooq` does not exist. Run the Testcontainers harness, then Ecommerce `verify` without cleaning; assert at least one generated `.java` source exists. Run Ecommerce `test` again without invoking the harness; expected: it reuses output and does not start another container.

- [x] **Step 3: Verify deterministic regeneration**

Hash the relative path and SHA-256 content of every generated `.java` file, run the Testcontainers harness again (which starts a fresh migrated container), and compare manifests. Expected: identical paths and hashes. No generated files are uploaded as source artifacts or committed.

**Acceptance:** CI rebuilds from current migrations in a fresh Testcontainers database on every run, regeneration after migration/POM changes is exercised by existing path filters, repeated generation is deterministic, and ordinary test reuses generated output without another container. A stale local/cache-generated directory cannot make CI pass.

### Task 5: Prove JPA+jOOQ transaction behavior without changing feature code

**Files:**

- Modify: `services/ecommerce/src/test/java/com/ecommerce/api/PersistenceFoundationIT.java`
- Reuse: existing PostgreSQL 18 Testcontainers and Flyway setup in that test

**Interfaces:**

- Consumes: generated jOOQ table types from Task 2, `EntityManager`, `DSLContext` and Spring `PlatformTransactionManager`. The mixed commit/rollback cases persist `CategoryEntity` directly because `CategoryService.create` uses `REQUIRES_NEW` and suspends the caller's transaction.
- Produces: integration evidence for flush ordering, mixed commit/rollback and stale managed state; no production Category implementation change.

- [x] **Step 1: Add flush-visibility integration coverage**

Add `jpaFlushMakesPendingCategoryVisibleToJooq`: within one `TransactionTemplate`, construct a valid `CategoryEntity` fixture and call `EntityManager.persist` directly, without using `CategoryService` or repository methods that call `saveAndFlush`. Assert `EntityManager.contains(entity)` and that a jOOQ query by its ID returns no row before flush. Call `EntityManager.flush()` explicitly, then query the generated jOOQ table by the same ID and assert the name and version match. Keep both reads and the flush in the same transaction so the test demonstrates pending JPA state becoming visible to SQL after flush.

- [x] **Step 2: Add shared rollback and commit coverage**

Add `jooqMutationRollsBackWithJpaTransaction` and `jooqMutationCommitsWithJpaTransaction`. Persist a valid Category entity directly through `EntityManager` and perform a jOOQ update in the same `TransactionTemplate`; flush the JPA insert before the jOOQ update. Do not use `CategoryService.create` here because its `REQUIRES_NEW` transaction intentionally suspends the caller. Assert a deliberate runtime failure rolls back both changes; assert the successful case commits both.

- [x] **Step 3: Add managed-version refresh coverage**

Add `refreshAfterJooqVersionedMutationPreventsStaleJpaWrite`: load the managed versioned Category entity, update its row through jOOQ with a version predicate and increment, refresh the managed entity, and assert the refreshed version/value. Separately detach an older entity snapshot, commit a jOOQ versioned update in its own transaction, then merge/flush the stale JPA snapshot in a new transaction and assert the existing optimistic conflict. The jOOQ update must remain committed when the separate stale JPA transaction fails.

- [x] **Step 4: Run focused and module verification**

Run `./mvnw -B -Dit.test=PersistenceFoundationIT verify` with generated output available, then `./mvnw -B --no-transfer-progress verify` from Ecommerce. Expected: the focused IT and existing module checks pass; generated sources remain ignored.

**Acceptance:** Tests demonstrate same-datasource/same-transaction behavior, required JPA flush, rollback/commit atomicity, managed-state refresh and stale-version conflict without modifying production feature code.

### Task 6: Review and stop at the foundation owner gate

**Files:**

- Modify: `docs/06-development/persistence.md`
- Modify: `docs/06-development/testing.md`
- Modify: `docs/refactoring/progress.md`

- [x] **Step 1: Record exercised setup and results**

Update persistence/testing guidance with the exact Testcontainers harness command, local script invocation, incremental-build rule, CI behavior and test commands actually proven. Record resolved effective POM versions, package-scope check, five-service Lombok build results, regeneration hashes and transaction-test output in progress.

- [x] **Step 2: Review the scoped diff and exclusions**

Run `git diff --check`; inspect effective POM/dependency trees, package contents, generated file manifest, Spotless file list and Sonar component measures. Confirm no migrations, OpenAPI contracts, application Brand/other feature source, generated source or unrelated workspace changes are included in Phase 6.2.

- [ ] **Step 3: Stop for independent review and owner decision**

Request review of BOM alignment, Lombok processor behavior, generated source lifecycle, codegen database isolation, CI stale-output protection and mixed transactions. Record any concern and wait for the owner's explicit acceptance of the foundation before starting [Phase 6.3 Brand pilot](2026-12-07-phase-6-3-brand-backend-pilot.md). Do not merge this gate with Brand implementation.

**Acceptance:** Foundation is independently reviewable and owner-approved as a separate gate; no Brand pilot step has begun.
