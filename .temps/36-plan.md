# Issue #36 - Variant Option & Value Management Backend

Status: proposed plan, awaiting review; no implementation authorized by this artifact.
Issue: https://github.com/XdpsX/ecommerce/issues/36 (read with comments; no comments).
Planning date: 2026-12-01, Asia/Saigon.

## Recommended scope and baseline

Implement one Ecommerce-owned `variantoption` capability containing reusable options and their values. Identity owns two entitlements; the existing BFF proxies the additive APIs. Preserve Category, Brand, Media, JWT validation, browser authentication and accepted ADRs. No new infrastructure or dependencies are expected.

Current branch is `feature/36-variant-option-management-backend-draft`; working tree was clean at inspection. HEAD, local integration branch and remote `phase/2-catalog-management` all resolve to `abd2fc3a74ba8e0dd4d148e7e60cd961251e149c`. Remote SHA verified with read-only `git ls-remote`; no fetch, checkout or branch mutation. Category and Brand are available via merged PRs #34/#35. Recheck HEAD, working tree, remote base and migration slots before implementation. Target eventual PR at `phase/2-catalog-management`.

Decisions already established by the issue: immutable canonical codes and UUIDs; normalized case-insensitive name uniqueness; independent ACTIVE/INACTIVE statuses; aggregate-level optimistic concurrency; exact full-value reorder; no hard deletion; P3 owns Product/SKU selection/reference lifecycle. Numerical limits, code syntax, defaults, option ordering and unchanged-command behavior below are proposals, not previously approved requirements.

## Evidence and affected boundaries

Paths below are relative to the repository root.

| Evidence | Planning implication |
| --- | --- |
| `services/ecommerce/src/main/resources/db/migration/V3__brands.sql:14,37` | Existing PostgreSQL 18 / UTF8 / `pg_unicode_fast` prerequisite; use the same full casefold identity expression. V4 is currently available. |
| `services/ecommerce/src/main/java/com/ecommerce/api/brand/adapter/persistence/JpaBrandPersistence.java:24,44` | Literal folded-name search, deterministic folded-name sorting and stable UUID tie-breaker already exist. Preserve Brand implementation. |
| `services/ecommerce/src/main/java/com/ecommerce/api/category/adapter/persistence/JpaCategoryPersistence.java:172` | Conditional SQL revision advancement is an established local pattern. Use a feature-owned option version, not Category's singleton revision. |
| `services/ecommerce/src/main/resources/db/migration/V2__categories.sql:25` | Deferrable ordering uniqueness already has a local precedent. |
| `services/ecommerce/src/main/java/com/ecommerce/api/config/ResourceServerSecurityConfiguration.java:174,185` | Resource API requires both exact permission and `ecommerce.api` scope; preserve issuer/audience/RS256 validation and unknown-route denial. |
| `services/ecommerce/src/main/java/com/ecommerce/api/shared/error/GlobalExceptionHandler.java` | Central Problem Details and named-constraint mapping; extend narrowly for this feature. |
| `services/identity/src/main/resources/db/migration/V8__ecommerce_brand_permissions.sql` and `IdentityMigrationIT` | New permissions use a new Identity migration; V9 currently available. Migration tests contain permission-count expectations requiring scoped updates. |
| `services/backoffice-bff/src/main/java/com/ecommerce/backoffice/config/GatewayConfiguration.java:18,25,26` | Existing route relays server-owned tokens and rewrites `/api/ecommerce/**` to `/api/**`; no new route expected. |
| `contracts/openapi/backoffice-bff.yaml:76` and `web/backoffice/orval.config.ts` | Browser operations explicitly reference Ecommerce schemas. Extend checked-in contracts, then generate client artifacts. No new UI screens in this issue. |
| `.github/workflows/{identity,ecommerce,backoffice-bff,backoffice}-ci.yml` | Contract changes trigger consumer verification; Backoffice CI regenerates and checks client drift. |

Read root instructions, conventions, workflow, organization/testing/error contracts and Ecommerce, Identity, BFF and Backoffice READMEs. Legacy and YAS remain optional discovery references, not sources of adopted business rules; this plan does not claim to have audited those implementations.

## Proposed domain and data model

| Record | Minimal fields |
| --- | --- |
| Option | UUID `id`; immutable `code`; editable `name`; `status`; nonnegative BIGINT `version`; UTC timestamp and UUID actor pairs `createdAt/By`, `updatedAt/By`. |
| Value | UUID `id`; immutable owning `optionId`; immutable `code`; editable `name`; independent `status`; nonnegative integer `position`; its own timestamp/actor audit pairs. No separate client-facing child version. |

Proposed limits and normalization, requiring approval:

- Names: 1-100 Unicode code points after `String.trim()` and NFC, preserving display case and accents. Apply the same rule to option/value names. Reject blank, malformed/unpersistable Unicode and over-limit input; never truncate.
- Codes: required, manually supplied canonical lowercase ASCII identifiers, 1-64 characters, starting with a letter, words separated by single underscores: `^[a-z][a-z0-9]*(_[a-z0-9]+)*$`. Reject noncanonical input, including surrounding whitespace or uppercase; no silent rewriting, transliteration, generated code or suggestion endpoint. Examples: `color`, `shoe_size`, `navy_blue`.
- Option codes/names unique globally. Value codes/names unique only inside their option; `red` may exist in different options. Inactive records retain identity and uniqueness. Code uniqueness uses `C` collation, independent of the database default.
- New options/values default to INACTIVE; explicit ACTIVE is permitted. An ACTIVE value under an INACTIVE option keeps its own state but is ineligible for new selections. There is no visibility field. No requirement for an option to have values before activation in P2.
- Option lists default to folded `name ASC, id ASC`; allow `code`, `name`, `createdAt`, `updatedAt` and asc/desc with `id ASC` tie-breaking. No manually maintained global option position or option reorder endpoint is proposed. Values have a per-option display position, append at the end, and sort by `position ASC, id ASC`.
- Keep the model minimal: no description, color swatch, image, locale table, aliases, Product association or generic metadata framework.

Database tables `variant_options` and `variant_option_values` with FK `option_id` (restrict deletion, no cascade), NOT NULL/check constraints, canonical code checks, name normalization/length checks, status checks and named unique constraints/indexes. Value position is unique per option using a `DEFERRABLE INITIALLY IMMEDIATE` unique constraint. Do not rely on Java prechecks for uniqueness.

Use the Brand-compatible name key for both unique expression indexes and name search/sort:

```sql
normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"
```

Value index prepends `option_id`. Do not cap the derived key at 100: folding may expand characters. Accents remain significant; canonical equivalence and full-fold pairs conflict. No ICU/custom collation or Category normalization changes. PostgreSQL documents that casefold can expand text and does not always preserve normalization: [PostgreSQL 18 string functions](https://www.postgresql.org/docs/18/functions-string.html).

## Proposed HTTP and browser contract

Freeze additive checked-in OpenAPI contracts before dependent implementation/client generation. These are proposed paths and schemas until plan approval.

| Method / Ecommerce path | Input and output | Permission |
| --- | --- | --- |
| GET `/api/admin/variant-options` | Paged option summaries; query below; no embedded values per list item. | `variant-option:read` |
| GET `/api/admin/variant-options/{optionId}` | Coherent aggregate snapshot: option metadata/version and all values, including inactive, in display order. | `variant-option:read` |
| POST `/api/admin/variant-options` | Required code/name, optional status; 201 aggregate with version 0 and empty values, plus Location. | `variant-option:write` |
| PUT `/api/admin/variant-options/{optionId}` | Required name/status/expectedVersion; 200 updated aggregate. Values unchanged. | `variant-option:write` |
| POST `/api/admin/variant-options/{optionId}/values` | Required code/name/expectedVersion, optional status; append; 201 updated aggregate containing the created value. No separate value-detail endpoint or Location header is required. | `variant-option:write` |
| PUT `/api/admin/variant-options/{optionId}/values/{valueId}` | Required name/status/expectedVersion; 200 updated aggregate. Position unchanged. | `variant-option:write` |
| PUT `/api/admin/variant-options/{optionId}/values/order` | Required expectedVersion and `orderedIds` array, containing every current value once; 200 updated aggregate. | `variant-option:write` |

All `expectedVersion` values refer to the OPTION. They are required nonnegative integers; no child version. PUT is full replacement of the identified record's editable metadata, not partial PATCH. Missing/null required fields fail. Keep immutable code/owner/id fields out of update requests and reject attempts to submit them instead of silently ignoring changes; use feature-local transport validation, without changing global Jackson behavior. Do not add DELETE, value transfer, bulk create or batch metadata edit endpoints.

List: page >=0 default 0, size 1-100 default 20; optional q <=200 code points after trim/NFC, blank means absent; literal case-insensitive substring match on code OR folded name; optional exact status filter ANDed with q. Sorting is allowlisted and applied before pagination; response follows existing `content/totalElements/totalPages/number/size`. Empty and out-of-range pages return empty content. Detail uses one consistent snapshot for root version and values (single statement or read-only REPEATABLE_READ transaction); do not assemble mismatched READ_COMMITTED snapshots.

Keep detail unfiltered because it is the editor/reorder source of truth. Do not introduce an arbitrary business limit on values per option without approval. Full-detail/reorder size is a known scaling risk; a future large-definition requirement may require a separately approved cap or paginated editing contract. No active-only projection reorder in P2.

Browser equivalents prepend `/api/ecommerce` in place of `/api`; expose them in `contracts/openapi/backoffice-bff.yaml`, referencing Ecommerce models and existing browser security/CSRF definitions. Generate with existing Orval into `web/backoffice/src/shared/api/generated`; do not hand-edit generated code. No UI, navigation, translation namespace or feature query/cache behavior in this CR. No fake/live production OpenAPI source.

401/403 retain shared semantics; every success/error is no-store. Proposed domain error mapping:

| Status | Code / condition |
| --- | --- |
| 400 | Existing BAD_REQUEST / VALIDATION_FAILED for malformed/invalid fields, negative or missing version, code/owner modification, incomplete/duplicate/foreign reorder IDs. |
| 404 | `VARIANT_OPTION_NOT_FOUND`; `VARIANT_VALUE_NOT_FOUND` for a value absent from the path option, including values owned elsewhere (do not disclose foreign ownership). |
| 409 | `VARIANT_OPTION_CODE_CONFLICT`, `VARIANT_OPTION_NAME_CONFLICT`, `VARIANT_VALUE_CODE_CONFLICT`, `VARIANT_VALUE_NAME_CONFLICT`, `VARIANT_OPTION_VERSION_CONFLICT`. |
| 500 | Unknown integrity/infrastructure failures remain generic; never translate every constraint to a business conflict. |

No SQL, constraint details, exception diagnostics or tokens in responses. Extend central advice for exact named constraints; preserve existing Category/Brand behavior and Bearer challenges. Authenticate/authorize before business access. For an existing option, stale version wins over child/set validation; missing option returns 404. Parsing/transport validation may fail earlier.

## Aggregate transaction and concurrency strategy

Propose explicit per-option compare-and-set version advancement, following the existing conditional-revision approach. Do not depend on JPA dirty checking of a child or a deferred forced increment to update the aggregate version.

1. In one application-owned transaction, validate basic input and establish that the option exists. Perform a conditional root update `WHERE id = :id AND version = :expectedVersion`, advancing version exactly once and setting root updated actor/time. Zero affected rows on a known existing option => `VARIANT_OPTION_VERSION_CONFLICT`.
2. This root update is the first write for every mutation and obtains the row write lock. After it succeeds, read/validate current child ownership and membership; append, child update or reorder happens under that same transaction. Always acquire root before children. Different options remain independent.
3. Use native SQL in the feature persistence adapter via the existing EntityManager as needed; keep this root's version advancement owned exclusively by CAS, without a second automatic @Version increment. Read scalar/immutable projections for the root or explicitly refresh any managed state after native mutation. Do not combine stale managed root writes with CAS or refactor Brand/Category repositories.
4. Read back the exact advanced version/aggregate inside the transaction; application proxy commits before HTTP success is emitted. PostgreSQL [UPDATE RETURNING](https://www.postgresql.org/docs/18/sql-update.html) may supply the new root fields directly. Flush pending child work before assembling the response.
5. Uniqueness, invalid membership, failed reorder or any later error rolls back root version, all child writes and all audit fields. No catch-and-continue inside an aborted transaction; no retry of stale/conflicting writes.

Proposed unchanged-command semantics: every accepted mutation command, including an unchanged metadata PUT or identical reorder, advances the option version exactly once and updates option audit. This interprets the issue's every-mutation requirement strictly and intentionally differs from Brand's unchanged-PUT contract. Child audit changes only if that child's metadata/position actually changes; root updates do not rewrite child audit, and create audit remains immutable. Two identical no-op commands with the same expectedVersion cannot both succeed. This decision requires approval before implementation.

Concurrent child edits, add-versus-reorder and root-status-versus-child mutations use the same root predicate. One wins for a given expectedVersion; a losing transaction changes nothing. A client must reload and explicitly resubmit. No locks across HTTP requests and no global mutex or advisory-lock service.

Reorder: after winning CAS, compare supplied IDs with all persisted values, including INACTIVE values. Reject null/duplicates/missing/extra/foreign IDs. Empty is valid only for an option with zero values. Assign contiguous positions 0..n-1. Defer only the named position-unique constraint while swapping, flush, then set it IMMEDIATE to validate before return. Keep nonnegative position checks active. PostgreSQL explains scoped deferred checks and their explicit validation in [SET CONSTRAINTS](https://www.postgresql.org/docs/18/sql-set-constraints.html). Atomicity must be proven with real migrated PostgreSQL, not a mock or temporary-table trick.

## Security, migration and P3 boundary

- Ecommerce V4 (recheck availability) creates only the two owned tables/indexes. Preserve V1 no-op and all existing applied migrations. No baselineOnMigrate or Hibernate DDL creation. Test clean migration and upgrade from V3 with existing Category/Brand data.
- Identity V9 (recheck availability) creates `variant-option:read` and `variant-option:write` for audience `ecommerce-api`, grants SUPER_ADMIN, and does not add delete permission. Update catalog assertions and prove fresh JWT issuance. No credential seed or new OAuth scope/client registration. Existing tokens need renewal; they do not acquire permissions retroactively.
- Resource-server GETs require read; POST/PUT require write, each AND `ecommerce.api`. Write does not implicitly grant read. Preserve issuer/audience/RS256 checks and deny unknown routes/methods. Test that category/brand/role-only authorities cannot grant access.
- Existing BFF session, CSRF, token relay and header sanitization stay unchanged unless focused tests reveal a concrete route gap. Browser client Authorization must not override the server-owned token; downstream remains the authorization authority.
- Inactivity preserves records, codes, names and individual child statuses. P2 documents eligibility as option ACTIVE AND value ACTIVE, but does not claim to enforce nonexistent Product assignment. P3 owns selection/reference FKs, assignment-versus-disable coordination, lifecycle of existing selections, Product-specific definitions, custom values and SKU identities/combinations. No early Product tables, events, cross-service transaction or reusable reference framework.
- Deploy service-local migrations/API producer before consumers use new operations; renew tokens after Identity migration. Additive browser schemas/client do not make new UI available. Application rollback can leave additive schema/permission rows in place; no destructive down migration is proposed.

## Ordered implementation and likely files

1. Recheck base/working tree/migration slots; resolve decisions below. Freeze proposed schemas, errors and version behavior in `contracts/openapi/ecommerce.yaml` and `contracts/openapi/backoffice-bff.yaml`.
2. Add Ecommerce V4 and Identity V9 plus real migration/constraint tests. Preserve existing migration checksums.
3. Implement `services/ecommerce/src/main/java/com/ecommerce/api/variantoption/`: focused domain normalization/input policies, concrete application service/model/exception plus a small persistence port, `adapter/persistence` for tables/CAS/query/order operations, `adapter/web` controller and DTOs. No empty layers or generic CRUD/locking framework. Add invariant UT and real PostgreSQL mutation/race IT alongside behavior.
4. Extend `config/ResourceServerSecurityConfiguration` and `shared/error/GlobalExceptionHandler` narrowly. Extend `ArchitectureBoundaryTest`, `ResourceServerSecurityIT`, `IdentityEcommerceFlowIT`, `EcommerceOpenApiContractTest`, error tests and `IdentityMigrationIT` where they protect the added behavior.
5. Add focused variant-path coverage to `services/backoffice-bff/src/test/java/com/ecommerce/backoffice/BffFlowIT.java`, reusing existing JWT-validating test downstream and real Identity/Redis fixture. Verify browser path/query/body, status/Problem Details/header passthrough, CSRF and relay; do not invent real Ecommerce endpoints or business validation in the fixture. Real Ecommerce authorization/business behavior is proven separately by Ecommerce HTTP IT.
6. Generate only contract-derived Backoffice files; run generation twice and verify deterministic output. Update scoped service READMEs, `docs/03-architecture/ecommerce-variant-options.md` and architecture index for invariants, errors, token renewal and P2/P3 boundary. No accepted ADR changes or unrelated docs cleanup.
7. Run verification matrix, fix introduced failures, inspect full diff and report exact executed/skipped results. No commits, branch mutations, push or PR without separate authorization.

## Acceptance and verification matrix

| Issue acceptance | Required proof |
| --- | --- |
| Create/inspect/search/update options | HTTP success paths, default/explicit statuses, paged/filter/sort/literal-search behavior and consistent aggregate detail; migrated PostgreSQL. |
| Add/edit/activate/deactivate values | Correct owner, immutable identities, append positions, separate statuses; deactivation/reactivation preserves children; root and child audit semantics. |
| Immutable codes; invalid and duplicate input including races | Input policy UT, code-point boundaries including supplementary characters, NFC/full-fold/accent cases, direct SQL constraints and two committed transactions competing on option code/name. Test value uniqueness within same option plus successful reuse across options; value duplicate races may first fail stale root version, then resubmission at fresh version returns the duplicate code. |
| Deterministic atomic ordering; no stale overwrite | Empty/single/multi-value reorder, inactive members, real swap under unique position constraint; invalid-set rollback; root version/audit rollback after child failure. Barrier/latch tests for child-vs-child, root-vs-child, add-vs-reorder, reorder-vs-reorder, unchanged-vs-real update; exactly one winner per expectedVersion. Verify loser leaves no partial writes and responses carry actual committed versions. No timing-only sleeps. |
| Cross-option and unauthorized requests rejected | Value path ownership 404; foreign reorder 400 and rollback; missing/invalid JWT 401, wrong scope/audience/permission 403 or token rejection as appropriate; read/write separation, unsupported DELETE denied. |
| Migrations/OpenAPI/security checks pass | Real V3-to-V4 and Identity V8-to-V9 upgrade plus fresh migrations; parser and HTTP schema boundaries; exact constraint-to-error codes; existing suites; BFF real-auth relay fixture and generated consumer drift. |
| Durable P2/P3 documentation | Source-backed architecture/README updates, relative-link checks, no unsupported Product guarantees or legacy-rule claims. |

Concurrency fixtures use static PostgreSQL 18.6 containers per IT class, actual migrations and isolated data; separate transactions with bounded synchronization. Assert durable state after transactions finish. No H2, mocked locking, disabled DB constraints or globally reusable test containers.

Planned commands from repository root (PowerShell, Java 25 and Docker available; set process-local `JAVA_TOOL_OPTIONS=-Duser.timezone=UTC` and restore its prior value afterward):

```powershell
& .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress verify
& .\services\ecommerce\mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress verify
& .\services\backoffice-bff\mvnw.cmd -f services/backoffice-bff/pom.xml -B --no-transfer-progress verify
```

Identity verify packages the producer JAR needed by Ecommerce/BFF real-auth IT; fail fast if any command fails. Maven verify includes existing Spotless checks. Do not upgrade pinned GA dependency sets for this feature.

From `web/backoffice`, Node 24 / pnpm 12.9.1: `corepack pnpm generate:api` twice, inspect generated diff; run `format:check`, `lint`, `test`, `build`. At final state, regeneration must leave no uncommitted drift relative to the reviewed generated output. Run `git diff --check` and verify changed Markdown links. Browser manual smoke may confirm cookie/CSRF and option API responses after fresh login; there are no new screens to accept. Mocked FE tests and test-only BFF downstream are not evidence of real Ecommerce business integration.

Planning validation performed: source/history/config and live issue/comment inspection, remote base SHA check, migration-slot enumeration and reference documentation research. No Maven, Docker integration tests or generation run during planning; no implementation result is claimed.

## Approval decisions and technical risks

Before `$cr-implement`, approve or amend these concrete proposed behaviors:

1. Names max 100 code points; canonical manual snake_case codes max 64, strict input and no generation; default INACTIVE for both records. No extra description/visibility fields.
2. Options sorted deterministically by name by default with no global manual option order; per-option values alone have append/reorder positions. If manually ordering options is intended, define that contract before implementation.
3. Every accepted mutation, including an identical PUT/reorder, increments option version/audit once; approve explicit root CAS as the single version writer, instead of copying Brand's no-op semantics.
4. Detail returns all values and reorder requires all values including inactive. Approve the proposed HTTP/error/permission/browser contract and generated-client-only frontend scope. No new numeric value-count cap is assumed.

Technical risks to retain after approval: full-fold SQL/collation behavior must pass real migration/race tests; CAS/native SQL must not mix with stale ORM root state or a second version writer; swaps must validate deferred uniqueness before response; complete snapshots grow with value count; P3 still needs its own assignment/lifecycle concurrency design. Any framework limitation or requirement that changes these guarantees must be reported before substituting architecture. There is no confirmed framework blocker at planning time; Docker/test execution remains an implementation prerequisite, not an established passing gate.
