# Brand simplification implementation plan

> **For agentic workers:** Use superpowers:executing-plans for scoped inline execution; repository testing policy and the owner's no-commit instruction take precedence.

**Goal:** Remove Brand ceremony that adds no material protection, following the owner's [clean-code decisions](../../06-development/clean-code-decisions.md).

**Architecture:** Keep concrete service, JPA writes, jOOQ reads and existing transaction/concurrency behavior. Use one immutable application input per mutation directly at the HTTP boundary; return Spring Data pages directly from the query repository. No new dependency or feature.

**Scope:** Owner requested implementation in the ongoing dirty workspace on `refactor/x`. Preserve unrelated changes; no commit/push or Phase 6.4 work.

## Decisions

- Reuse `BrandCreateCommand`/`BrandUpdateCommand` as the single input records, named `BrandCreateRequest`/`BrandUpdateRequest` to describe their HTTP use without adding HTTP dependencies. Delete web-layer duplicates; normalization/defaults/constraints live once. Owner follow-up: validate once at ingress (HTTP controller here); remove service method validation. Future consumer/CLI/job boundaries own their validation.
- Remove custom enum editors. Use default binding for status/visibility (blank becomes absent and surrounding spaces may be accepted). This deliberately adopts the framework behavior discussed with the owner. Keep unknown enum rejection and required update fields.
- Replace the two sort-only enums/parsers with validated wire strings on `BrandListQuery`; preserve `name|createdAt|updatedAt`, `asc|desc` and defaults. Keep SQL ordering explicitly allowlisted.
- Pass `BrandListQuery` directly to `BrandQueryRepository`, remove `BrandFilter`, return `Page<BrandData>` and remove `BrandPageData`. Preserve Unicode matching, stable ID tie-breaker and overflow-safe pagination.
- Keep BrandData/BrandView: persistence result and API projection differ (including derived visibility). Keep logo rules, slug policy, business codes, cache policy, actor extraction, audit and optimistic locking.
- Prior art: YAS BrandPostVm/BrandService and Spring Petclinic microservices PetResource/PetRequest demonstrate direct validated input and straightforward mapping. Do not copy their business behavior or entity exposure.

## Task 1 — Single input and direct query flow

- [x] Record current full Ecommerce verification baseline.
- [x] Update mutation record declarations, controller and all callers/tests; preserve missing/negative expectedVersion validation and logo defaults.
- [x] Delete binder and redundant filter/page/sort types; adapt query repository and service using existing Spring Data page APIs.
- [x] Adapt existing HTTP regression to default enum binding, preserving invalid input/no-write and API response assertions. Cover existing sort wire values and bad sort input.
- [x] Run Spotless and focused Brand/contract/architecture tests, then full Ecommerce verification.
- [x] Review final affected flow for unnecessary code, update canonical docs and clean-code decision statuses. Report actual checks and limitations; no commit.

## Review focus

Missing/null/negative expectedVersion; unknown/numeric JSON enums; blank/padded query enum behavior; Unicode search and sort tie-breaking; no-op/concurrent mutations and unchanged audit fields. Preserve boundary input validation and no-store HTTP responses; direct service calls receive already-validated input. Do not loosen unrelated modules or rewrite shared exception architecture in this slice.

## Execution evidence

Baseline: full Ecommerce verify passed 17 UT + 80 IT. Focused post-refactor verification passed 5 UT (architecture and API contract) + 18 Brand IT. Final full verify passed 17 UT + 80 IT, no failures/errors/skips; Spotless passed. Used the same temporary low-memory JVM options recorded in the prior cleanup plan, with -Dspring.test.context.cache.maxSize=1; no permanent build settings changed.

Ruling: query status/visibility use default Spring binding; blank/padded values are accepted as discussed with the owner. Sort stays a constrained wire string with an explicit SQL field allowlist. Missing/null/negative mutation versions remain invalid. Standard optimistic-lock exceptions now pass through JPA repository and are translated by existing central HTTP handling; locks, flushes and race tests remain intact.

Ruling: execute in the existing workspace with no commits, per ongoing owner instructions. Repository testing policy overrides mandatory test-first; extend existing behavioral regressions rather than adding a test class for each deleted helper.

Final independent read-only review: no substantiated blocker or minor. Reviewed input/default validation, sort/search/page behavior, JPA concurrency and error handling. Unrelated dirty changes and broader exception-framework redesign were excluded from this slice; they remain unchanged. The reviewer did not rerun tests; execution evidence above is from the implementer. No fresh Sonar scan or MCP-container restart. No UI/app-wide test run, migration, dependency change, commit or push.

## Owner follow-up: boundary-only structural validation

- [x] Remove BrandService @Validated and parameter @NotNull/@Valid; retain business/version/slug/logo rules and transactions.
- [x] Move overlong slug/description and invalid page-size checks into the existing HTTP regression; retain valid direct-service flows. Verify suggestion input validation through HTTP too.
- [x] Run full Ecommerce verification and update evidence. No new consumer or service-side replacement validator.

Boundary-only follow-up verification: full Ecommerce verify passed 17 UT + 80 IT, zero failures/errors/skips; Spotless passed. Invalid input coverage now exercises HTTP, including long name/slug/description, query size and suggestion name. Business/concurrency regressions remain green. No Sonar scan, commit or push.

## Owner follow-up: shared values, errors and error-boundary review

- [x] For Brand create, check generated slug emptiness only; explicit input constraints belong to ingress. Delete the now-unused BrandSlugPolicy.valid wrapper; manual slug bounds remain covered at HTTP.
- [x] Flush managed JPA updates directly; preserve insert saveAndFlush and no-op/version semantics.
- [x] Share Status (ACTIVE/INACTIVE) and Visibility (PUBLIC/PRIVATE) in service-local shared/model; remove unused Category enum duplicates. Brand uses typed inputs; existing Category/Option/Shop string contracts stay unchanged and refer to common values for their allowed sets. Shop PENDING/ACTIVE remains a separate lifecycle.
- [x] Put BAD_REQUEST and VALIDATION_FAILED in CommonError; preserve feature-owned business codes and Category retry behavior.
- [x] Use SLF4J in Ecommerce advice. Expected business 4xx use DEBUG, unavailable operations WARN; unexpected failures log ERROR with types/cause frames, excluding raw messages/SQL/input/query strings. Extend existing regression to prove diagnostics without message leakage.
- [x] Let Jackson serialize security ProblemDetail instead of duplicating its fields in Map. Preserve top-level code, protocol headers and no-store with existing real security tests.
- [x] Complete final verification/review and update durable docs.

Review ruling: retain current cross-module persistence constraint/path and legacy field-validation mapping in advice; a wholesale ResponseEntityExceptionHandler migration could change existing codes and OAuth/non-API behavior. No new error framework or handler class per feature. ApiProblems still owns generic Problem Details and pre-MVC security output. Brand list/detail intentionally share BrandView; response DTO splitting needs an actual projection difference, not naming alone.
Shared-value/error follow-up evidence: compilation passed; full Ecommerce verify passed 17 UT + 80 IT before and after removal of the dead slug helper, no failures/errors/skips. Spotless and diff whitespace checks passed. Real security tests preserve top-level code, challenge and no-store with direct ProblemDetail serialization. Existing error tests verify common bad-request mapping and diagnostic logs without exception/cause messages. Independent read-only review found no blockers or remaining minors. Existing path/constraint and legacy field-error compatibility mappings remain deferred intentionally; no new error framework. No new scan, dependency, migration, commit or push.
