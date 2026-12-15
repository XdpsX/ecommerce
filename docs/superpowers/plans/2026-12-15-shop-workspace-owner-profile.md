# Issue #48 — Shop Workspace and Owner Profile implementation plan

**For coding agents:** use Superpowers executing-plans or subagent-driven-development per AGENTS.md. Read [approved design](../specs/2026-12-15-shop-workspace-owner-profile-design.md) and [UI reference](../../08-design/shop-workspace/workspace-owner-profile.png) first. Execute on feat/48-shop-workspace-owner-profile-draft, target phase/2.5-multi-vendor-foundation. User approval of design is not permission to push, merge, deploy or close issues. Follow repository worktree consent and local commit rules. TDD optional per testing.md. Check boxes only with evidence.

## Task 0 — Baseline and exact inventory
- [ ] Read AGENTS.md, applicable nested instructions, conventions, code-organization, frontend, persistence, testing, workflow, code-quality, ADR-0004/0005, ecommerce-shop.md, PRODUCT.md and DESIGN.md; read #48 and dependency #47. Confirm clean working tree, branch and current commits; do not discard user work.
- [ ] Inspect root Maven wrapper/pom, web/backoffice/package.json, lockfile, Orval config, contracts scripts and CI workflows. Record exact commands and prerequisites in execution notes. Run relevant baseline checks if environment permits; distinguish pre-existing failures. Inspect #47 ShopManagementIT and BffFlowIT and actual security rules, error mappings, ShopUpdateRequest, repository and current frontend query/guard/recovery tests.
- [ ] Locate exact file paths before editing. Names below are implementation targets, not permission to create duplicate abstractions. Confirm existing Shop access policy (if any), actual permission strings and scope/audience rules. Stop for material design conflicts rather than silently expanding scope.

## Task 1 — Owner authorization and persistence
Targets: services/ecommerce/src/main/java/com/ecommerce/api/shop/{adapter/web/ShopController.java,adapter/persistence/ShopRepository.java,application/service/ShopService.java,application/model/ShopUpdateRequest.java}; existing shared resource-server security config and Shop error handling; small ShopAccessPolicy in appropriate existing package.
- [ ] Add PUT /api/shops/{id}, validated existing request, canonical ShopView. Actor from CurrentActor; exact shop:write + ecommerce.api security matcher; existing read/access permissions preserved.
- [ ] Centralize ownership policy using existing scoped reads; transactional owner update must lock by id+owner, verify expectedVersion, preserve no-op behavior, update with id+owner+version and return scoped canonical read. Share field mutation logic with Admin only where straightforward; no generic tenancy abstraction, no migration.
- [ ] Verify immutable fields cannot be changed, validation/normalization and existing slug uniqueness/error mapping; no remote verifier on metadata update. Preserve Admin activation and provisioning.
- [ ] Extend ShopManagementIT or focused real PostgreSQL/resource-server IT: Owner C owns A/B, another Owner owns D, Admin owns none, dual-role. Assert scoped list/count/detail/access/update, 403 vs scoped 404, no foreign data, immutable fields, audit/no-op, stale version, global slug validation and collisions. Concurrent same-Shop Admin/Owner and different-Shop same-slug writes use independent transactions and synchronization; assert exactly one successful conflicting write and canonical final state. Test metadata independence from Identity/Media.
- [ ] Run affected backend tests and format checks; record evidence. Local commit suggestion: feat(ecommerce): add owner-scoped shop profile updates.

## Task 2 — Workspace projection and contracts
Targets: Ecommerce web/application security and workspace projection in existing module organization; contracts/openapi/ecommerce.yaml, contracts/openapi/backoffice-bff.yaml; web/backoffice/src/shared/api/generated; BFF GatewayConfiguration/BffSecurityConfiguration and BffFlowIT.
- [ ] Implement GET /api/workspaces using validated authorities and scope/audience requirements. Map supported operations only, including delegated provisioning/activation conditions. No role-name checks, remote calls, ownership list or default Shop. Distinguish eligible Shop workspace from actual discovery. Keep no-capability response valid for authenticated scoped principal.
- [ ] Add tests for Admin-only, Owner-only, dual-role, partial permissions, missing delegated conditions, no supported capabilities and unauthorized access. Cross-check projection against actual endpoint security; do not introduce new grants.
- [ ] Update producer and browser OpenAPI for projection, owned discovery/detail and update, existing canonical errors and pagination. Regenerate Orval client with repo command; no hand edits. Run contract/drift checks.
- [ ] Verify BFF route rewrite, session, token relay, CSRF, downstream 401/403/404 and successful update using existing integration harness. Do not add proxy controller if gateway suffices. Inspect inbound Authorization handling; if an existing boundary defect affects this slice, report and fix only within approved scope or request approval.
- [ ] Run affected tests; local commit suggestion: feat(ecommerce): expose workspace capabilities and owner contracts.

## Task 3 — Frontend workspace lifecycle
Targets: web/backoffice/src/app/router/router.tsx, app/layout/AppShell.tsx, app/layout/components/PrimaryNavigation.tsx, features/auth/SessionProvider.tsx, features/auth/session.ts, shared/api/client.ts, shared/lib/navigationGuard.ts, features/shops/api/shops.ts; narrow new workspace feature/provider only as needed.
- [ ] Load capabilities after authenticated session; preserve login/return-path behavior. Explicit loading, unavailable/retry, no-capability states. No fallback permissions. Refresh on session changes and relevant authorization failures.
- [ ] Add /shops and /shops/$shopId/profile; keep existing Platform routes. Resolve deep links only after authorization; default landing per spec. Guard direct access as well as menu visibility.
- [ ] Implement context lifetime keyed by subject/session, workspace kind, shop ID and unique entry instance. Do not advance session generation on Shop switch. Ensure confirmed navigation fences old context before new editor mount; cancelled navigation preserves old state. Integrate history/logout/unload with existing guards.
- [ ] Scope query keys and mutation snapshots; cancel/detach obsolete requests, prevent old results from populating active cache/editor. Revalidate on reentry. Guard success/error/settled, invalidation, toast and recovery callbacks, including Platform media work; no new Shop uploads. No mutable global active-Shop authority.
- [ ] Router/MSW tests for A→B→A, delayed queries and mutation success/error, stale callbacks, explicit destination, session changes, dirty cancel/confirm, history/refresh/logout. Preserve existing session and Platform regressions. Test actual observable behavior, not internal state.
- [ ] Local commit suggestion: feat(backoffice): isolate workspace routing and lifecycle.

## Task 4 — Workspace UI
Targets: existing app shell/navigation, features/shops pages/components, existing localization resources and shared controls.
- [ ] Implement sidebar switcher with Platform and authorized Shop choices, paginated discovery access, current verified context label. Keep collapsed/mobile and keyboard support. Render only permitted navigation; no future menu items.
- [ ] Discovery page: zero/one/many based on authoritative total; verify single Shop detail before replace-navigation; explicit selection for many; loading/error/retry separate. Handle stale or foreign IDs safely.
- [ ] Implement EN/VI, light/dark and responsive states using DESIGN.md and approved frame; do not invent metrics or change existing Platform layout unnecessarily.
- [ ] Tests: Admin-only, Owner-only, dual-role default, deep link, partial permissions, no capability, zero/one/many across pages, discovery failure/retry, keyboard selection and route guards.
- [ ] Local commit suggestion: feat(backoffice): add workspace selector and owned shop discovery.

## Task 5 — Owner Profile and recovery
Targets: features/shops/components/ShopEditorDialog.tsx, features/shops/api/shops.ts, new profile page and feature-local shared form/recovery code where justified.
- [ ] Inline profile form, read-only status/currency, four editable fields, read-only mode when write absent. Reuse existing RHF/Zod validation, canonical normalization and shared controls; no Identity owner picker or Media requests.
- [ ] Capture immutable submit snapshot and version. Disable duplicate submit, reset baseline only from canonical current-context response. Preserve draft on validation/slug errors.
- [ ] Version conflict: scoped latest read, original/latest/draft comparison, explicit discard or reviewed retry; no automatic rebase. Uncertain write: scoped read-only reconciliation, retain unresolved draft, retry read, explicit retry approval; never automatically replay. Denial blocks editing and hides foreign data.
- [ ] Fence all asynchronous recovery and toast paths; confirmed switch discards old local state without claiming rollback. Reentry reads canonical server data. Cancel keeps draft.
- [ ] Extend existing recovery tests and router/MSW tests for canonical response, conflict, uncertain success/unresolved/read failure, permission loss, A→B→A and logout while pending. Verify no calls to Identity/Media for profile.
- [ ] Local commit suggestion: feat(backoffice): add owner profile editing and recovery.

## Task 6 — Integration, docs and review
- [ ] Update affected ecommerce-shop.md, contract/flow and operating documentation to describe actual implemented behavior, not speculative future features. Keep ADR decisions unchanged; update implementation status only when evidence supports it.
- [ ] Run affected Maven verify using wrapper/module options confirmed in Task 0 (including Failsafe IT with Docker/PostgreSQL); run actual frontend package scripts for format, lint, Vitest and production build; run actual OpenAPI/generated drift checks. Record exact commands, exit codes, first failures, fixes and reruns. No invented command names or passing claims.
- [ ] Real integrated browser→BFF→Ecommerce manual journeys: Owner C with A/B, another Owner D, Admin without ownership and dual-role. Check login/landing, discovery, foreign deep link, save, Admin/Owner stale version, dirty cancel/confirm, history/refresh/logout, return to A, failure/retry; verify actual persisted state. EN/VI, light/dark, keyboard and mobile/collapsed sidebar; P1/P2 regressions. Distinguish real integration evidence from MSW and backend IT. No automated E2E suite or visual regression suite.
- [ ] Review diff against every #48 acceptance criterion and approved design; inspect security, concurrency, stale callbacks, error leakage, contract drift and unnecessary abstractions. Use repo review skills and Impeccable as applicable; Sonar read-only if configured, no unsolicited scans. Fix material findings and rerun affected checks.
- [ ] Report remaining blockers and skipped checks; do not mark #48 complete if required evidence absent. Local commit suggestion: docs(shop): document workspace behavior and verification.

## Acceptance traceability
| Issue criterion | Tasks |
| --- | --- |
| Authorized discovery, one/many/zero | 1, 2, 4, 6 |
| Scoped editable fields, immutable fields | 1, 5, 6 |
| Shared version and slug races | 1, 6 |
| Canonical conflict/uncertain recovery | 3, 5, 6 |
| Permission-driven navigation and no Admin bypass | 1, 2, 3, 4, 6 |
| Same-principal isolation, history/logout, cancellation | 3, 4, 5, 6 |
| Real integrated journeys and regressions | 6 |
| No future features; contract consistency | 2, 4, 6 |

## Handoff constraints
Execute in order; do not begin #49 or P3. Exact test commands and any additional source paths must be resolved in Task 0 because this planning session has not run the repository locally. No push/PR/merge/issue closure without explicit authorization. Return implementation summary, changed files, local commits, verification evidence and residual risks for independent review.
