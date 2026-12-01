# Issue #32 — Brand Management Backend

Status: approved with the user's minor revisions incorporated; ready for separately authorized implementation. Application implementation has not started.

## Recommended scope and baseline

Implement a small, independent `brand` feature in Ecommerce and seed its permissions in Identity. Follow Category's HTTP/persistence conventions without copying hierarchy, structure revision, retry loops or Media integration. Backoffice consumes the checked-in contract in a separate CR.

- Request: https://github.com/XdpsX/ecommerce/issues/32 (read issue and comments; no comments at planning time).
- Integration/PR base: `phase/2-catalog-management`.
- Observed task branch: `feat/32-brand-management-backend-draft`.
- Original code baseline: `c5d41bdd21fc714f168dc65e5dc3adcd8a03ede4`. Revision check: task HEAD `7375465aa09dc44c5bf3478a7c7966db9043b5fa` (`docs: add issue 32 plan`) differs from local phase only by this plan; working tree was clean before editing. Local/cached origin phase refs remain c5d41bd; live remote freshness is unverified. Before implementation compare live phase head, task ancestry and working tree, and recheck available migration versions. Do not switch, rebase or merge automatically if the base moved.
- Do not implement Product/SKU, storefront, Brand–Category associations, hierarchy/order, soft deletion, generic reference frameworks, Media lookup/deletion/upload, BFF routes or frontend work. Preserve accepted ADRs and existing Category behavior.

## Current evidence

| Source | Relevant behavior / implication |
| --- | --- |
| `services/ecommerce/src/main/resources/db/migration/V2__categories.sql` | Category has unique slug, no unique name; its singleton hierarchy revision and deferred ordering constraint do not apply to Brand. V1 remains the intentional no-op. Next Ecommerce migration currently V3. |
| `services/ecommerce/src/main/java/com/ecommerce/api/category/domain/service/CategorySlugPolicy.java` | Vietnamese Đ/đ mapping, NFD mark removal, lowercase ASCII hyphenated suggestions, maximum 200; suggestion does not reserve a slug. |
| `.../category/application/service/CategoryService.java` | Trimmed names/descriptions, defaults, bounded page size 1–100, page 0 / size 20, explicit logo-like image actions, actor-owned metadata. Brand should not depend on Category's application service. |
| `.../category/adapter/persistence/JpaCategoryPersistence.java`, `CategoryEntity.java` | JPA optimistic version and database-side filtering/sorting; Brand must check expectedVersion and retain a version predicate at the actual write/delete. |
| `.../config/ResourceServerSecurityConfiguration.java` | Stateless JWT validation, audience/UUID subject validation, permission AND ecommerce.api scope; unknown routes denied. Add only Brand rules. |
| `.../shared/error/GlobalExceptionHandler.java` | Existing persistence-conflict mapping is Category-specific; add narrow Brand constraint/version mapping without relabeling Category or arbitrary integrity failures. |
| `contracts/openapi/ecommerce.yaml` | OpenAPI 3.1, server prefix `/api/admin`, common Problem Details refs and no-store. Extend additively with `/brands` paths. |
| `services/identity/src/main/resources/db/migration/V7__ecommerce_category_permissions.sql` | Explicit UUID permission rows, ecommerce-api audience and SUPER_ADMIN grants. Next Identity migration currently V8. |
| `services/identity/src/test/java/com/ecommerce/identity/IdentityMigrationIT.java` | Asserts permission count 10 and migration/grant catalog; update for the three added permissions and assert their exact grants. |
| `docs/03-architecture/ecommerce-category.md`, ADR-0002 | Ecommerce owns business rows; Identity owns entitlements; Media references are independent. |
| `.github/workflows/ecommerce-ci.yml`, service READMEs | Java 25, Maven verify including Spotless, PostgreSQL Testcontainers; package Identity before Ecommerce's real OAuth flow IT. |

Read root AGENTS, engineering/workflow/code organization/testing/error conventions and Ecommerce/Identity READMEs. No application-specific AGENTS files were found under services/contracts/docs.

## Approved name identity and PostgreSQL strategy

Use a named unique expression index `brands_name_unique` over:

```sql
normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC) COLLATE "C"
```

The user approved these case-insensitive uniqueness semantics:

- Trim and NFC-normalize the stored display name, preserving case and accents; enforce 1–100 Unicode code points after trimming and NFC normalization. Do not collapse internal spaces or transliterate names.
- Unicode Default Caseless Matching for identity: `ACME` / `acme` conflict; Vietnamese upper/lowercase and canonically equivalent composed/decomposed accents conflict; `Straße` / `STRASSE` conflict. `café` / `cafe` remain different names. This is stronger and more portable than relying on database-default `lower()` or Java-only prechecks.
- Use the same DB expression for name-side case-insensitive substring search; normalize/fold the query in SQL, with `%`, `_` and backslash escaped as literals. Slug search remains case-insensitive. No accent-insensitive/fuzzy search implied.
- Keep the unique slug constraint separate (`brands_slug_unique`); same slug may exist in Categories. No citext extension, custom ICU collation, stored shadow-key column, application-only uniqueness check or global database collation change.
- The existing PostgreSQL 18.6 UTF8 server has built-in `pg_unicode_fast`; `casefold` and `normalize` are marked immutable. Read-only probes verified Vietnamese case equality, canonical accent equality, full folding of ß/ss, and accent distinction. No data/schema changes were made. Creating the actual index and rejecting duplicate races still require isolated migration/IT verification.
- DB index is authoritative during concurrent create/update. Map only its known uniqueness violations to 409; do not catch a failed flush and continue using its aborted transaction. Unexpected constraints remain generic 500.
- New table only: no existing Brand rows to backfill. PostgreSQL 18/UTF8 is a prerequisite; fail clearly rather than silently falling back to weaker matching. Re-evaluate normalized index semantics when upgrading PostgreSQL's major version.

Primary references: [PostgreSQL 18 string functions](https://www.postgresql.org/docs/18/functions-string.html), [collation support](https://www.postgresql.org/docs/18/collation.html). `casefold` can change length and normalization, hence the outer NFC step and no 100-character limit on the derived index key.

## Approved API and behavior

| Method/path (full prefix `/api/admin`) | Permission + ecommerce.api | Result |
| --- | --- | --- |
| `GET /brands` | brand:read | 200 page: content, totalElements, totalPages, number, size |
| `GET /brands/slug-suggestion?name=...` | brand:read | 200 `{slug}`; available at lookup time, numeric suffix if needed, editable and non-reserved |
| `GET /brands/{id}` | brand:read | 200 Brand or 404 |
| `POST /brands` | brand:write | 201 Brand + Location |
| `PUT /brands/{id}` | brand:write | 200 Brand; required nonnegative expectedVersion |
| `DELETE /brands/{id}?expectedVersion=...` | brand:delete | 204; required nonnegative expectedVersion |

- Brand: immutable UUID id; name, slug, nullable description/logoAssetId, status, visibility, `effectivelyVisible = ACTIVE && PUBLIC`, version, createdAt/createdBy/updatedAt/updatedBy. No structureRevision, hierarchy or displayOrder. All admin successes/errors carry no-store.
- Create: name required; absent/blank slug derives the unsuffixed normalized base from the name using Category-compatible Vietnamese transliteration with Brand limit 100. Persistence does not run availability suggestions. Validate 1-100 lowercase ASCII characters matching `[a-z0-9]+(-[a-z0-9]+)*`; empty generated result is invalid. Trim manually supplied slugs but never truncate, silently replace or retry them; lengths above 100 reject and conflicting submitted or derived slugs return BRAND_SLUG_CONFLICT. Optional description max 4000 code points, trimmed, blank becomes null. Nullable logoAssetId UUID; omitted status/visibility default INACTIVE/PRIVATE, invalid values reject.
- Update: full metadata replacement with required name/slug/status/visibility/expectedVersion; omitted description clears it. Saved slug never regenerated on rename; blank update slug rejects. `logoAction` defaults KEEP when omitted; KEEP/REMOVE require logoAssetId absent or null, SET requires UUID; unknown action rejects. KEEP preserves current reference, REMOVE clears, SET replaces. Clarify JSON null/omission behavior explicitly in OpenAPI. No Media call or foreign key.
- Limits: name 1-100 Unicode code points after trim/NFC, slug 1-100 ASCII characters, description unchanged at 4000 code points. Keep database column lengths/checks (including stored NFC names), domain, transport, OpenAPI and tests consistent. Generated bases truncate to 100 and strip trailing hyphens; manual slugs never truncate. Category retains its 200-character limits and behavior.
- Slug suggestion is separate from writes: derive a base of at most 100 characters; consider base then suffixes -1 through -100 in order, using one bounded database lookup over at most 101 candidates. Shorten the generated stem to fit each suffix within 100 and strip trailing hyphens. Return the first available candidate. If all candidates are occupied, return 409 BRAND_SLUG_SUGGESTION_UNAVAILABLE; never loop without a bound or scan all Brands. Empty normalized base returns 400. Availability is a snapshot, not a reservation: concurrent suggestions may agree and later writes may return BRAND_SLUG_CONFLICT. Rename preserves the saved slug unless explicitly changed.
- Validate normalized lengths consistently in application/transport: do not allow UTF-16 `@Size` to unintentionally reject valid supplementary Unicode characters accepted by the code-point rule. Structural/enum/UUID/query failures follow existing validation conventions.
- List: page >= 0, size 1–100 (defaults 0/20); trimmed q matches literal name/slug substring; optional exact status/visibility filters combine with AND. Allow only sortBy name/createdAt/updatedAt and asc/desc; default createdAt desc, always id asc tie-breaker in SQL before pagination. Empty page valid; invalid query rejected. Use safe bounded arithmetic through PageRequest and test extreme page values. Name ordering uses the normalized full-casefold name expression from the unique index with C collation, ascending or descending as requested, rather than original display-case bytes. Always retain id ASC, including when primary direction is DESC. No locale-aware Vietnamese sorting, custom ICU collation or extra sorting infrastructure.
- Actor exclusively validated JWT subject. Client cannot set id/version/audit fields; updates preserve created metadata. No additional audit event subsystem: required audit is the four row fields.
- JPA `@Version` plus expectedVersion comparison on update/delete; flush before completion so concurrent version failures surface as 409. Delete must retain the read version predicate (never unchecked deleteById/bulk delete). Existing missing entity returns 404; stale existing entity returns 409. Do not retry stale writes. Unchanged PUT means normalized metadata and resulting logo reference equal stored values; preserve audit fields and version rather than touching them merely because a request arrived. Register an explicit JPA OPTIMISTIC version check on the managed entity, validated at transaction completion; dirty checking/flush alone does not protect a no-op. Return 200 with unchanged snapshot/version only after transaction success. A real update committed before the no-op optimistic validation causes 409 BRAND_VERSION_CONFLICT. If the no-op validates first, it may return 200 at version v and the real update may subsequently commit v+1; success does not reserve a version or promise latest-at-response data. Two no-ops with the same version may both succeed. Do not force increments solely to manufacture an UPDATE. Verify actual Hibernate behavior; report a concrete blocker before altering these semantics.
- Errors: shared BAD_REQUEST / VALIDATION_FAILED (400), UNAUTHENTICATED (401), FORBIDDEN (403); feature codes BRAND_NOT_FOUND (404), BRAND_NAME_CONFLICT / BRAND_SLUG_CONFLICT / BRAND_VERSION_CONFLICT / BRAND_SLUG_SUGGESTION_UNAVAILABLE (409). Unknown integrity errors must not become a fabricated business conflict. Preserve safe Problem Details, headers and existing Category responses.

## Ordered implementation and likely files

1. Freeze approved semantics above in `contracts/openapi/ecommerce.yaml` with uniquely named operation IDs, Brand request/response/page/suggestion schemas, 100-character Brand limits, no-op PUT concurrency, bounded available-slug suggestions and exhaustion behavior, exact permissions, logo actions and error statuses. Extend `.../contract/EcommerceOpenApiContractTest.java` to parse resolved schemas and assert representative paths/methods/required fields. Do not hand-edit frontend generated clients or add browser routes in this CR.
2. Add Ecommerce `V3__brands.sql`: brands table with UUID primary key, name/slug VARCHAR(100), description VARCHAR(4000), stored NFC-name and slug length/format checks, defaults where appropriate, nonnegative version, timestamptz and actor UUIDs; unique slug and normalized-name index; createdAt/id index supporting default list ordering. No cross-service FK, Product table or structure singleton. Add Identity `V8__ecommerce_brand_permissions.sql` with brand:read/write/delete for ecommerce-api and exact SUPER_ADMIN grants. Recheck next free migration versions before implementation; never rewrite applied migrations.
3. Add feature-owned `com.ecommerce.api.brand`: meaningful domain validation/slug policy; immutable application input/output records; small persistence port; transactional BrandService; JPA entity/repository/adapter; BrandController transport DTOs. Use only packages with actual responsibilities. Keep enums/policies feature-owned; no generic catalog framework or dependency on Category services. A small Brand-local slug policy with matching transliteration vectors, its own 100-character limit and bounded suggestion lookup is acceptable to avoid unrelated Category refactoring; do not share Category hierarchy models/enums.
4. Add narrow Brand security rules in root security composition, using existing scope+permission semantics. A minimal helper rename from categoryPermission to ecommercePermission is justified only to serve both actual consumers; preserve JWT validation and deny-all fallback. Extend central advice for Brand domain/version/named constraint errors and slug-suggestion validation. No controller catch-and-map logic, shared runtime library or broad error-handler rewrite.
5. Add tests below as the implementation progresses. Preserve Category regression suites and infrastructure configuration. Check Identity token producer emits newly granted Brand permissions for ecommerce-api without granting access from roles/scope alone.
6. Update `services/ecommerce/README.md`, `services/identity/README.md`, new `docs/03-architecture/ecommerce-brand.md` and the architecture index as appropriate. Document name identity, contract, independent logo references, migration/token renewal and P3 obligations. Reconcile the phase-plan phrase “category association where justified” with this CR's explicit absence of Brand–Category links; no accepted ADR rewrite or roadmap expansion.

## Acceptance and verification matrix

| Issue acceptance | Minimal meaningful verification |
| --- | --- |
| CRUD, suggestion, validation, missing/stale/duplicates | Domain UT for Vietnamese/manual/empty/generated slug, normalized names/descriptions and invalid actions; suggestion tests for occupied base, suffix gaps, fitting suffixes at 99/100 characters, truncation collisions, bounded 101-candidate exhaustion and availability races followed by write conflict; manual slug 101 rejection and Category regression coverage; real HTTP+PostgreSQL IT for 201/200/204, Location/no-store, 400/404/409 and safe machine codes. |
| Concurrent name/slug uniqueness | Real PostgreSQL independent transactions synchronized by latches/barriers (not sleeps), bounded waits; two creates and two different-row updates target one normalized name/slug. Exactly one commits, loser gets known conflict, database contains no duplicate and rolled-back metadata remains unchanged. Exercise actual HTTP translation as well as DB constraint enforcement. Include direct SQL bypass of application prechecks in isolated tests. |
| Unicode/collation | Migration IT on postgres:18.6 with actual unique index; mixed case Vietnamese, NFC/NFD, ß/ss collisions; accent differences allowed; 100/101 name code-point and ASCII-slug boundaries, description 4000/4001, supplementary characters, trim and noncollapsed internal spaces. Ensure query canonicalization agrees with uniqueness. |
| Bounded list | HTTP/DB tests for literal escaped q, name and slug matches, combined filters, every sort allowlist/direction, invalid values and size 0/101, empty/out-of-range page; mixed-case display names prove normalized casefold name ordering (alpha before Beta ascending), both directions use the expression; tied timestamps prove id ASC before pagination without overlaps. Unique folded name keys cannot tie, so do not fabricate equal-name fixtures. |
| Defaults / four combinations / independence | UT or API parameterized coverage for all status/visibility states and effectivelyVisible; creation defaults; rename leaves explicit slug; mutation affects only target Brand and not Categories. |
| Logo actions / no coupling | API tests KEEP/SET/REMOVE, malformed combinations, null/omitted action and missing-asset UUID accepted; verify persisted references. Service constructed without Media collaborator; no live provider required. |
| Audit / concurrency | JWT actor persisted, immutable created fields, body spoofing cannot control fields; stale update/delete; concurrent update/update and update/delete using actual versioned SQL, verify one winner for conflicting real writes, rollback and final row/version. Focused no-op PUT IT: unchanged values preserve audit/version; stale expectedVersion rejects; two concurrent no-ops succeed; real update committed before no-op validation yields 409; no-op validation first allows 200 followed by a successful real update. Control ordering using test-only barriers/hooks, not sleeps; assert actual returned snapshot/version and persisted state. |
| Exact authorization | Brand API 401 and challenge; 403 for missing scope, wrong permission, role-only, category-only and incorrect read/write/delete permission; allow exact combinations including write-only create and delete-only delete. Retain issuer/audience/subject and unknown-route regression tests. |
| Identity permission rollout | IdentityMigrationIT: migration V8, exact three audience-scoped permissions/grants, count 13; token flow verifies new permissions in fresh ecommerce.api token, no inappropriate cross-audience leakage. Existing JWTs remain snapshots. |
| Deletion / future P3 | Actual unreferenced delete for every status/visibility combination; stale delete retained row. Documentation review for P3 assignment/FK requirements; do not label Product in-use protection tested now. |
| OpenAPI/docs/architecture | Existing parser test extended, request/response/security contract checked against API IT, architecture boundary test covers new adapters, changed Markdown links checked. Category suites remain green. |

Use existing static Testcontainers per IT class with migrations and explicit test isolation; no H2, development database test writes, or temporary-table-only transaction claims. Select focused classes first; full affected service verification is the final gate. No frontend/Media/BFF suite required when those sources are unchanged.

Planned final commands from repository root (PowerShell, Java 25 and Docker):

```powershell
$brandPreviousJavaOptions = $env:JAVA_TOOL_OPTIONS
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC'
try {
    & .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress clean verify
    if ($LASTEXITCODE -ne 0) { throw 'Identity verification failed' }
    & .\services\ecommerce\mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress clean verify
    if ($LASTEXITCODE -ne 0) { throw 'Ecommerce verification failed' }
} finally {
    if ($null -eq $brandPreviousJavaOptions) {
        Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
    } else {
        $env:JAVA_TOOL_OPTIONS = $brandPreviousJavaOptions
    }
}
git diff --check
```

Identity verify packages the producer JAR before Ecommerce's real OAuth flow. Verify Surefire/Failsafe reports and actual IT execution; do not infer success from compilation. Spotless check runs via Maven verify. During planning no Maven tests/builds or schema migrations were run; only repository inspection and SELECT-only local PostgreSQL probes were performed.

## Compatibility, rollout and P3 obligations

- Additive API/schema changes; no existing Category contract change. Deploy each service's own migration with its service; obtain newly issued tokens after Identity V8. No new OAuth scope/client registration/environment key needed. Browser access via BFF is outside this backend CR.
- Brands logos may become unavailable independently. Consumers need fallback; changing/deleting Brand never deletes a Media asset or blocks on provider availability. Media thumbnail/folder work from Issue #24 is not part of #32.
- P3 owns nullable Product.brandId, many-to-one FK with ON DELETE RESTRICT and in-use conflict mapping; ACTIVE-only new association assignment regardless of visibility. Existing associations survive Brand status/visibility changes, with no Product/SKU/pricing/inventory cascade. P3 must define transaction/locking coordination so assignment versus disable/delete races cannot violate its rules. No current Product reference checks or simulated protection.
- Rollback favors forward fixes: removing code must not drop persisted Brand data or casually undo permission grants. Apply normal database backup/deployment practices; no reset/baselineOnMigrate/repair needed.
- Residual risks: functional-index compatibility requires real migration tests; different error-wrapping layers must preserve named uniqueness/version mapping; future Product reference races remain P3 work; casefold name sorting is deterministic rather than natural-language sorting; available-slug suggestions can become stale and bounded candidates can be exhausted; explicit no-op optimistic validation needs actual-provider verification.

## Readiness and remaining technical gates

The user approved the architecture and revisions recorded here. No resolved approval questions remain. This plan is ready for `$cr-implement` when implementation is separately authorized; the current instruction authorizes only editing this plan.

Before application edits, recheck live phase freshness, task HEAD/working tree and available migration numbers. Real PostgreSQL index creation, concurrent uniqueness and JPA no-op optimistic validation remain mandatory technical verification gates. Keep full Identity/Ecommerce verification and P3 obligations above. No framework/ownership architecture blocker is currently identified. No application code, commits, pushes or PRs are authorized in this revision step.
