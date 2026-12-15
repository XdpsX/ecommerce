# Brand boundary cleanup after Phase 6.3 review

Owner authorized direct implementation on 2026-12-09. Continue in the existing workspace; preserve unrelated staged changes. No commit/push or Phase 6.4 migration.

## Second owner review — approved follow-up

- [x] Replace Brand's manual validation wrapper with Spring method validation. Normalize immutable inputs before validation; retain standard validation exceptions rather than turning them into business errors.
- [x] Use typed enum input for status, visibility, logo action and sorting; centralize Brand limits and the shared slug pattern. Preserve JSON values, exact accepted query values and nonnumeric enums.
- [x] Consolidate Ecommerce business exceptions and HTTP mapping; feature-owned typed error codes retain existing categories/details and Category retry discrimination. Keep protocol/security exceptions separate.
- [x] Put view/entity mapping on the owning types and remove the intermediate BrandDataValues record. Preserve JPA flush/no-op/version behavior.
- [x] Share text/slug mechanics while retaining Brand/Category length and collision policies. Verify affected API, Unicode, query, error and concurrency regressions, update canonical guidance, and stop for owner review.

## Scope

- [x] Normalize Brand input explicitly and use existing Jakarta/Hibernate Validator constraints for required values, code-point lengths, enum strings and pagination. Validate application commands too; preserve defaults, Unicode/trim semantics, version/no-op behavior and existing error codes.
- [x] Reuse service-local page/slug response DTOs and JWT actor extraction across the existing Ecommerce controllers. Preserve JSON fields and status codes; leave feature policies and service implementations independent.
- [x] Apply API no-store policy through Spring MVC's existing cache interceptor instead of per-controller helpers. Retain security/error response protection and verify actual API responses, including 201/204.
- [x] Verify affected behavior and the full Ecommerce suite; update progress and stop for owner review.

Keep concrete services and the existing JPA/jOOQ responsibilities. Do not add generic base controllers/services, custom validation annotations where existing constraints suffice, migrations, dependencies or API/client changes. Multicolumn sorting requires a separate API/frontend change and remains deferred. Category/Option/Shop input validation is surveyed for later slices; only equivalent HTTP mechanics are shared now.

Verification: after rebuilding the Identity fixture JAR, Ecommerce `mvnw.cmd -o -B --no-transfer-progress verify` passed 17 UT and 80 IT with no failures/errors/skips; Spotless passed. See the cleanup record in [progress](../../refactoring/progress.md). Owner review remains pending.

Follow-up verification: strict enum query binding and JSON ordinal rejection passed the existing HTTP regression. Initial runs encountered workstation native-memory failures; after cleaning only this run's orphaned fixture and using temporary low-memory JVM flags, full Ecommerce verify passed 17 UT + 80 IT (no failures/errors/skips), including concurrency and mixed persistence checks. Command: `mvnw.cmd -o -B --no-transfer-progress -Dspring.test.context.cache.maxSize=1 verify` with temporary `JAVA_TOOL_OPTIONS=-Xms32m -Xmx256m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=64m -XX:ActiveProcessorCount=2`. Spotless and diff whitespace checks passed. No persistent JVM/config changes, new dependencies, Sonar scan, commit or push. Owner review remains pending.
