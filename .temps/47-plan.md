# Issue #47 — Shop provisioning with verified Owners

Status: proposed plan for review; no implementation authorization inferred. Issue: https://github.com/XdpsX/ecommerce/issues/47. ADR-0004 and `docs/03-architecture/ecommerce-shop.md` are accepted constraints, not reopened here.

## Recommendation and baseline

Implement one vertical slice: Identity entitlements and safe delegation → Ecommerce Shop/provisioning/access → checked-in browser contracts/BFF read proxy → Platform Shop Management UI → real integrated verification. Reuse the current services, OAuth/PKCE/Redis sessions, Problem Details, feature organization, DataTable/forms and EN/VI conventions. No generic tenancy framework or additional service.

Inspected 2026-12-04:

- Current branch `feat/47-shop-provisioning-ownership-draft`, clean working tree, HEAD `b94b36968d58bba8a26dfbfbba594f06cea9fa98`.
- Local and remote `phase/2.5-multi-vendor-foundation` have that same HEAD. Remote `develop`: `0d260b43d1f600fe5aaeba7c90ca476b160b7c89`. Read-only `git ls-remote` succeeded; no fetch, branch change or Git mutation performed.
- #46 is closed/completed; its approved architecture docs are present. Target integration/PR base is `phase/2.5-multi-vendor-foundation`, never the P3 branch.
- Next currently free migrations: Ecommerce V5 and Identity V10. Recheck refs, working tree and migration numbers immediately before implementation; do not overwrite newly allocated versions.

## Scope and evidence

| Source | Current behavior and planned consequence |
| --- | --- |
| `services/ecommerce/README.md`, `config/ResourceServerSecurityConfiguration.java` | Category/Brand/Option exist; no Shop table/routes. JWT validates issuer/signature/time/UUID subject/audience; route rules combine `ecommerce.api` and permission, deny unknown routes. Add focused Shop rules, preserve P2. |
| `brand/application/service/BrandService.java`, `brand/adapter/persistence/JpaBrandPersistence.java` | Unicode code-point validation, canonical responses, actor/timestamp audit and JPA optimistic checks are usable precedents. Shop names need not be unique; do not copy Brand name uniqueness. |
| `services/identity/.../AdministratorManagementController.java`, `JdbcAdministratorQueries.java` | Existing paginated account list uses username/id ordering, has no search or eligibility filter, and returns empty `roleCodes` on list rows. Detail loads roles. Picker must verify selected detail and must not infer ineligibility from list roles or perform N+1 detail loads. |
| `services/identity/.../AdministratorService.java` | Account creation and replace-all role assignment are separate privileged writes. Preserve role union in operator workflow; no new Account UI/writes in Shop screens. |
| `services/identity/.../IdentityManagementSecurityConfiguration.java` | Management decoder validates `identity-api`; read controller checks `administrator:read`. No explicit `identity.admin` authority check exists for these reads. Add/test the missing scope gate on the consumed account GET routes, preserving unrelated management/OAuth behavior. |
| `services/identity/.../token/AccessTokenCustomizer.java` | `identity.admin` adds `identity-api` audience; permission emission is filtered by requested audiences. Reuse user-token delegation; do not add token exchange or machine credentials. |
| `services/identity/.../client/ClientRegistrationService.java`, `AddMediaScopeCommand.java` | Registration refuses differing settings. Existing explicit scope-only upgrade is Media-specific. Add analogous audited Identity-admin upgrade; do not rerun register-client to overwrite stored settings. |
| `services/backoffice-bff/.../GatewayConfiguration.java`, `BffSecurityConfiguration.java`, `BrowserBoundaryFilter.java` | Ecommerce relay exists; no Identity API proxy. BFF scopes omit `identity.admin`; browser Authorization/actor/forwarded headers stripped, downstream cookies removed. Preserve these boundaries and Redis refresh/logout behavior. |
| `services/backoffice-bff/.../SessionController.java` | Session exposes subject/profile, no effective permission list. Do not invent client permissions from roles or decode tokens in the browser. #48 owns Workspace/capability navigation; #47 uses authoritative API 403 states. |
| `web/backoffice/orval.config.ts`, `features/brands`, `app/router`, `shared/components` | Checked-in browser contract generates operations/models; external schema allowlist currently omits Identity. Add only consumed read schemas/routes. Reuse editor/conflict/dirty-navigation/session fences; no broad shared refactor. |

Paths abbreviated above are relative to their service `src/main/java/com/ecommerce/<namespace>/` directory. Relevant READMEs, conventions, workflow, testing, code organization and HTTP error policy inspected.

Deliver Shop registry, Owner discovery/detail and a narrow access leaf. Exclude Owner profile writes/Workspace switching (#48), Media ownership/runtime integration (#49), Catalog Lookup, Product/SKU/Pricing/Inventory/Order, hard delete/transfer, Membership/Staff, generic ACL, Account/password UI and new auth infrastructure. No accepted ADR edits. No default account/Shop seed. P3 Admin/Owner cross-path endpoint races belong to #48, not a prerequisite for #47.

## Shop model, persistence and concurrency

- Ecommerce `shops`: UUID PK; immutable non-null `owner_id` with non-unique index, no cross-database FK; `name`, `slug`, nullable `description`, `currency`, `status`, `visibility`, version and existing timestamp/actor UUID audit fields.
- Name trim/NFC, 1–100 Unicode code points. No unique name rule. Description trim/blank-to-null, ≤4000 code points. Slug 1–100 and `^[a-z0-9]+(-[a-z0-9]+)*$`, globally unique named DB constraint. Do not silently lowercase/truncate invalid explicit slugs.
- Proposed minimal creation contract: explicit required slug, no suggestion/generation endpoint in this CR. This is a proposed detail requiring plan approval, not an existing requirement. Rename never changes slug unless submitted explicitly.
- Creation accepts owner/name/slug/description and VND currency (omission defaults VND; other currency rejected). Always PENDING/PRIVATE; status/visibility cannot override creation defaults. Update accepts only name/slug/description/visibility plus expectedVersion. Owner/currency/status/audit/ID/version are server-owned; attempts to mutate protected fields must fail validation, not be silently honored.
- Add check constraints for normalized name/length, slug syntax, description length, VND, allowed lifecycle/visibility and nonnegative version. Index owner and default page order; no speculative name-identity index or database-wide tenant filtering. Application update statements never assign owner/currency/creator.
- Proposed concurrency: JPA `@Version` on the root; changed metadata/activation advances once, created audit remains immutable. Unchanged PUT preserves version/updated audit and performs an optimistic version check at transaction completion, matching Brand semantics. A no-op overlapping a real change must either finish before that change or return `SHOP_VERSION_CONFLICT`, never claim the new version with the old payload. Force flush/version check before returning canonical data. Add focused PostgreSQL races; if this guarantee fails, report before changing to unconditional CAS increments.
- Activation is a separate versioned PENDING→ACTIVE command. Preserve visibility; PENDING/PUBLIC is allowed after explicit metadata edit and remains distinct from ACTIVE/PUBLIC. Proposed repeat activation on ACTIVE returns 409 `SHOP_STATE_CONFLICT`; stale expectedVersion returns version conflict first. No deactivation/suspension workflow.
- Validation and authorization precede remote verification. For activation read a short snapshot and validate expectedVersion/status, then verify Owner outside a transaction, then reread/recheck inside the short local write transaction. Ownership is immutable, but status/version may have changed. Never hold a DB transaction/row lock/connection during the HTTP wait; use separate proxied transactional writer or equivalent explicit transaction boundary, avoiding self-invocation traps.
- Schema upgrade is additive (provisionally V5); rehearsal upgrades V1–V4 with representative catalog rows and compares all prior checksums/data. Leave intentional V1 no-op intact. No baseline/reset/repair. Fresh DB and upgrade both required.

## Permissions and current ownership

Identity V10 proposal seeds exactly:

| Role | New Ecommerce grants |
| --- | --- |
| SUPER_ADMIN | `shop-admin:read`, `shop-admin:write` |
| SHOP_OWNER | `shop:read`, `shop:write` |

Do not assign SHOP_OWNER to anyone automatically; do not grant `shop:*` to SUPER_ADMIN. Existing grants remain intact. No catalog lookup/Product/Inventory/Order permissions. `shop:write` is seeded for #48 but authorizes no speculative Owner write endpoint here.

Every Ecommerce route requires its JWT boundary, `ecommerce.api` and exact permission. ShopAccessPolicy belongs to `shop/application` and derives subject from validated authentication; repository list/count/detail/access always predicate by owner UUID. Policy has no Identity/Media HTTP call, role override or default/fallback Shop. Missing operation permission →403 before existence checks; non-owned/absent Shop →404 `SHOP_NOT_FOUND`. Owner discovery with permission but no Shops →200 empty page. PENDING/PRIVATE owned Shops remain discoverable and accessible. A non-owning Platform admin with only registry grants cannot use Owner routes; even with explicit `shop:read`, ownership still restricts access.

Registry endpoints deliberately query all Shops under registry permissions. This explicit admin capability is not a Shop business override. No caller-provided actor/owner header or JWT Shop list.

## Proposed HTTP contract (freeze before dependent UI)

These additions are proposed until plan/contract review; do not claim them implemented.

| Producer path | Method | Authorization | Result |
| --- | --- | --- | --- |
| `/api/admin/shops` | GET | shop-admin:read | Platform page |
| `/api/admin/shops` | POST | shop-admin:write + Identity delegation | 201 canonical Shop + Location; PENDING/PRIVATE |
| `/api/admin/shops/{shopId}` | GET | shop-admin:read | Canonical Shop |
| `/api/admin/shops/{shopId}` | PUT | shop-admin:write | 200 canonical metadata update, expectedVersion required |
| `/api/admin/shops/{shopId}/activate` | POST | shop-admin:write + Identity delegation | `{expectedVersion}`; 200 canonical ACTIVE Shop |
| `/api/shops` | GET | shop:read + current owner scope | Owned page including PENDING/PRIVATE |
| `/api/shops/{shopId}` | GET | shop:read + ownership | Owned canonical detail |
| `/api/shops/{shopId}/access` | GET | shop:read + ownership | Proposed 204, no metadata/remote call; explicit leaf for #49 |

Registry list: page≥0, size1–100/default20; literal case-insensitive q over name/slug (≤200 code points), optional status/visibility filters; allowlisted name/createdAt/updatedAt sorting, default createdAt DESC, id ASC tie-breaker before pagination. Name sort uses normalized casefold expression like Brand; no locale sorting. Owner discovery uses bounded pagination and deterministic order; no client-supplied owner filter. Reuse Ecommerce page shape and canonical Shop fields/audit; no live Identity profile enrichment per row.

Browser Ecommerce paths add `/api/ecommerce` prefix in place of producer `/api`, using existing relay. Identity browser allowlist is **only GET** `/api/identity/admin/administrators` and `/api/identity/admin/administrators/{id}`, rewritten to current Identity paths. No wildcard management, role catalog/write, password, OAuth or arbitrary URI forwarding. Browser contract includes picker reads and actually consumed Shop registry operations; defer Owner UI client operations to #48 unless a real #47 consumer needs them. Producer spec documents all delivered endpoints including the leaf.

Errors use current Problem Details: 400 validation/bad input; 401 invalid bearer with challenge; 403 missing operation/delegation; scoped404; 409 `SHOP_SLUG_CONFLICT`, `SHOP_VERSION_CONFLICT`, `SHOP_STATE_CONFLICT`, `SHOP_OWNER_NOT_ELIGIBLE`; 503 `SHOP_OWNER_VERIFICATION_UNAVAILABLE`. Missing candidate, disabled candidate and missing SHOP_OWNER all yield the same safe eligibility conflict with no local write. Unknown persistence failure remains generic500; map only known Shop constraints. BFF preserves status/code and applicable headers; 403 must not log out the browser, 503 must not look like an empty result.

## Identity verification and safe scope rollout

1. For create/activate, Ecommerce checks actor `shop-admin:write` and delegated token `identity-api` audience, `identity.admin` scope and `administrator:read` before outbound work. It forwards only the current validated bearer token to a trusted server-configured Identity base URL and selected UUID detail path. Do not trust picker eligibility or accept serialized account detail from the browser.
2. Identity independently validates token/audience/permission; add focused `identity.admin` checks on account list/detail reads. Verify response ID equals requested UUID, enabled is true and detail roleCodes contains SHOP_OWNER. Missing/malformed/oversized success payload is verification failure; redirect to another destination is never followed.
3. Proposed defaults for a dedicated bounded verifier: connect2s, total5s including body, maximum16 inflight, no waiting admission queue, bounded64KiB response, no automatic retries or redirects. Use existing framework/JDK facilities, a dedicated finite executor/admission budget and close/release resources on success/error/timeout/cancellation. Validate timeout/admission behavior with a local controllable HTTP fixture. Keep knobs service-local and documented; no resilience library/platform.
4. Token 401/403 from Identity remains an authentication/delegation failure with safe local error semantics; no write. 404 means ineligible; 429/5xx, timeout/network, bad payload or admission rejection →503. Do not expose remote detail/URLs/tokens. Only successful verified reads proceed to local transaction. Eligibility is point-in-time; role/account changes after verification are not distributed-atomic and existing resource-server JWT snapshots retain expiry/skew limits.
5. Add explicit interactive `add-identity-admin-scope` operator command following existing scope-upgrade pattern: explicit named existing confidential code client, row lock, show/confirm fixed added scope, union only that scope, auditable change, idempotent no-op. Preserve client secret/hash, callbacks/logout URIs, grants/token settings, existing scopes and authorization rows. No bootstrap side effect, silent startup rewrite or unrestricted arbitrary-scope CLI.
6. Stored registration must be inspected through an authorized operator preflight; do not read developer secrets/DB merely to plan. BFF requests existing scopes plus `identity.admin`. Fresh registration defaults already allow that scope; inspect root `.env.example`, service docs and actual stored allowlist rather than assuming environment config updated persistent clients. Renew authorization/session after upgrades and role grants; refresh of an old authorization is not proof of added scope.
7. BFF Identity proxy uses a trusted configured origin, preserving browser-header sanitation, cookie removal, server TokenRelay and no-store. Support host-local and `local-container` network origins explicitly; do not derive proxy targets from requests, trust forwarded headers or change public issuer/callbacks. Update Compose/profile config only as needed for this connection; no infrastructure expansion.

No ordinary Identity HTTP call inside the ShopAccessPolicy or metadata edit; no hidden Identity account/role mutation. Provisioning procedure documents account creation with administrator:write, role update with entitlement:write, role read/detail with administrator:read (entitlement:read only if inspecting catalog), and required identity.admin/ecommerce.api audiences/scopes. Existing privileged-writer/current-account guards remain unchanged.

## Backoffice behavior

- `features/shops`: Platform list and create/edit/activation flows; route `/shops` within current authenticated shell. #48 will add Workspace/capability navigation. For #47 handle API denial explicitly, never infer Platform eligibility from a role label or expose token data. Read and write permissions remain independently authoritative; a failed write leaves a clear permission state.
- List uses shared DataTable, URL filters/order/page, loading/empty/unavailable/403 states and responsive keyboard behavior. Create/edit use shared form primitives and existing side-dialog pattern; no new visual system. Detail inspection can use registry detail/editor; no separate empty screen needed.
- Feature-owned paginated read-only Owner picker shows username/display name/enabled state, loads selected detail and displays eligibility. No global search claim, client-filtered fake eligible directory or detail request per row. Disable submitting while selected detail is loading/invalid; failure has explicit retry. Ecommerce still independently verifies submission and activation.
- Form create has immutable-after-create Owner and VND; edit contains name/slug/description/visibility only. Activation is explicit with a confirmation/action result and fresh backend verification; metadata save never implies activation. No account creation, role grants or password fields in these screens.
- Freeze checked-in producer/browser OpenAPI before generation; add `identity.yaml` only to Orval external-ref allowlist as required. Correct list/detail role documentation (list roles are not eligibility evidence), required selected-detail eligibility fields and safe error responses without changing successful existing payloads. Feature code uses generated operations/models, same-origin mutator/CSRF/cancellation; never hand-edit generated files.
- Preserve subject/session-generation fences for queries, drafts, selected-account detail, mutations and toasts; cancel or detach late results on logout/account change/editor switch. Do not introduce Shop Workspace selection/cache infrastructure ahead of #48.
- Dirty close/navigation/logout prompts follow current guard; cancel preserves draft. Conflict keeps original/latest/draft and requires explicit reviewed resubmission with latest version, never silent merge or auto-retry.
- Uncertain POST/PUT/activation outcome: stop automatic submissions, retain draft, offer read-only reconciliation. For updates/activation reload detail and compare; for create inspect registry by submitted slug and manually review fields/owner rather than assume any matching slug is this request. Uniqueness is not an idempotency key. Never replay merely because a response was lost; no new idempotency platform.
- Feature-owned EN/VI copy and error-code mappings; generic safe fallback for unknown codes. Reuse existing shared accessibility, focus, disabled/pending and discard behavior.

## Ordered implementation and likely files

1. **Preflight/contracts:** recheck branch/ref/dependency/migration freshness; inspect actual deployment client registration only with appropriate access. Freeze proposed contract details below. Update `contracts/openapi/ecommerce.yaml`, `identity.yaml`, `backoffice-bff.yaml` in the owning implementation step before dependent UI generation. No branch switch/commit/push/PR inferred.
2. **Identity producer:** additive V10 role/permissions; account GET scope guard; fixed audited scope-only upgrade in authorization application port/service/CLI. Tests verify migration grants, real issued audiences/permissions, role-preserving provisioning and registration invariants. Preserve current admin account naming/schema.
3. **Ecommerce core:** additive V5 shops; `shop/domain`, `shop/application/{service,model,port,exception}` and `shop/adapter/{web,persistence,http}` as responsibilities warrant. Port for Owner eligibility, HTTP adapter for Identity, feature-owned ShopAccessPolicy and scoped reads. Root config only composes verifier/properties/security rules. Shared/error adds focused Shop mappings, not a broad rewrite. Tests first for important invariants/boundaries.
4. **BFF + generation:** fixed Identity read proxy and scope request, matching security allowlist; config/env/profile/Compose origin updates if needed. Add browser contract references, Orval allowlist, regenerate deterministic output; test real token relay and rejection of unlisted methods/routes/header forgery. Preserve refresh/Redis/logout/Media routes.
5. **Frontend:** `features/shops/{api,model,components,pages,locales}`, small router registration, navigation and i18n composition; use existing query/session/dirty/uncertain-write facilities. No universal form/permission abstractions or unrelated screen refactor.
6. **Docs + verification:** affected service/Backoffice READMEs and `docs/06-development/local-demo-setup.md` operator procedure; root `.env.example` only for actually introduced configuration. Update Shop architecture status precisely to delivered/deferred portions, preserve accepted ADR history. Run matrix and record results/skips and migration/deployment limits.

## Acceptance mapping and verification gates

| Issue acceptance | Mandatory evidence |
| --- | --- |
| Enabled SHOP_OWNER independently verified; failures never provision/activate | Real Identity-issued tokens through Ecommerce→actual Identity detail; missing/disabled/no-role targets, denied scopes/audiences/permissions; controlled timeout/invalid-response fixture; assert zero new rows or unchanged activation version/audit. Assert verifier runs outside local transaction. |
| Separate account/grant/Shop/activation; no role/client clobber | Existing authorized account+replace-role APIs in integration test preserve unrelated roles; documented coordinated role-edit window (no role CAS). Scope upgrade IT compares all other stored registration fields and audit/no-op behavior. No production SQL account provisioning. |
| Multi-Shop Owner and immutable ownership | PostgreSQL constraints and HTTP protected-field tests, owner index non-unique/no cross-DB FK; Owners A/B and C owning two Shops; creator distinct from owner; no default Shop. |
| PENDING/PRIVATE and explicit verified activation | Create rejects protected defaults override, metadata never activates, PENDING Owner access, explicit activation recheck and concurrent edits/state transitions; no Product side effect. |
| Global slug races/version/audit | Real PostgreSQL two-writer create/update slug collisions; Admin/Admin update and activation/update races; no-op versus changed PUT concurrency, rollback and canonical response version/audit; Unicode supplementary and NFC boundaries. #48 adds real Admin/Owner endpoint races. |
| Scoped access/no Platform override | Direct HTTP tests: missing credentials401, bad audience401, missing scope/permission403, foreign/absent404, empty discovery200, owner-scoped page/count, C sees both Shops, Admin without ownership rejected even with operation permission. Leaf204 is local and does not disclose metadata or recurse. |
| Platform UI end-to-end | FE RTL/MSW: paging/selection/detail eligibility, validation, read/write403, unavailable versus empty, dirty/conflict/uncertain outcomes, account-change late results, EN/VI, keyboard/focus/responsive flows. Separately execute actual browser→BFF→Ecommerce→Identity create/edit/activate and direct Owner discovery; mocks alone do not satisfy this gate. |
| Additive upgrades/contracts/P1-P2 regressions | Fresh+upgrade PostgreSQL migration checksums/catalog preservation, permission grant preservation, producer contract tests/generated drift, full applicable service/frontend checks. No Catalog Lookup API/grant/client. |

Fixture setup is disposable Testcontainers/test-only data; no developer account/catalog modifications. Reuse existing `IdentityEcommerceFlowIT` and BFF `BffFlowIT` patterns; avoid a new fixture platform. Actual Media→Ecommerce runtime path and provider checks are #49, not proven by this leaf or a fake production endpoint.

Planned commands (repository root; Java25, Docker; process-local UTC):

```powershell
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC' # restore previous value after verification
& .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress verify
& .\services\ecommerce\mvnw.cmd -f services/ecommerce/pom.xml -B --no-transfer-progress verify
& .\services\backoffice-bff\mvnw.cmd -f services/backoffice-bff/pom.xml -B --no-transfer-progress verify
```

Identity `verify` packages the producer required by downstream IT. Inspect first failures/exit codes; do not continue and report success after failure. Run service formatting checks through the existing Maven lifecycle; no dependency upgrades are planned.

From `web/backoffice`: `corepack pnpm install --frozen-lockfile`, `corepack pnpm generate:api`, `corepack pnpm format:check`, `corepack pnpm lint`, `corepack pnpm test`, `corepack pnpm build`. Generate twice and inspect no second-pass drift. Review final changed-file scope, applicable CI paths, relative docs links and secrets. If scoped Compose config changes, validate resolved config without printing secrets. Browser integration and authorized actual deployment preflight are separate from automated mocks/disposable migration evidence. No tests run during this planning step.

## Decisions for review and residual risks

Plan approval should explicitly accept these proposed contract details: (1) required explicit create slug without suggestions; (2) no-op PUT preserves version/audit with optimistic completion check; (3) repeated activation conflicts; (4) leaf GET204 using shop:read; (5) account picker uses current pagination without adding Identity search. Everything else follows the issue/accepted architecture. If any is rejected, revise contracts before implementation.

No concrete architecture/framework blocker found from source inspection. Runtime interoperability is unverified until tests execute. Stop if delegation would require new machine authentication/token exchange, a distributed transaction, a different ownership model or generalized permissions/capability infrastructure.

Residual risks: point-in-time eligibility and stale JWT permissions; no role-update CAS (operator coordination required); actual registered client scope inventory/renewal not inspected; short transaction/no-op JPA semantics need real race evidence; bounded remote resource release must be tested; Unicode transport validation must count code points rather than Java UTF-16 length; authenticated browser acceptance still required. #48 Workspace isolation and #49 Media migration/provider readiness remain independent later gates. None justifies weakening authorization or marking unexecuted checks passed.

Planning output only: this ignored file. No application changes, branch changes, commits, pushes, issue edits or PR creation.
