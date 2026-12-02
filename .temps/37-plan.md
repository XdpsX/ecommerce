# CR #37 — Variant Option & Value Management UI

Status: proposed, ready for plan review; application implementation is not authorized by this plan.
Issue: https://github.com/XdpsX/ecommerce/issues/37
Milestone: M1, phase P2 Catalog Management.
Integration branch: `phase/2-catalog-management`.

## Recommendation and scope

Add a feature-owned `features/variant-options` experience using the existing authenticated browser client, TanStack Query, shared TanStack Table, form controls, dialogs, navigation guards and Sonner feedback. Use an option list plus a directly addressable option detail page with metadata and an inline value workspace. Keep option metadata editing, individual value editing and full-order editing as separate commands; do not suggest that a combined option/value save is atomic.

Reuse the established Backoffice visual system (Geist, semantic green/neutral tokens, sidebar, compact tables and existing controls). This is an extension of the current catalog administration experience; no visual redesign, PRODUCT.md/DESIGN.md initiative, generic CRUD framework or additional UI library is needed. UX guidance: Operate mode, clear distinction between option and value, predictable focus and restrained state feedback.

Deliver: protected navigation; server search/status filter/sort/page; detail including inactive values; option create/edit; value create/edit/status; keyboard-accessible atomic reorder; immutable existing codes; EN/VI; validation, permissions, conflict and uncertain-outcome recovery; focused tests and actual integrated verification.

Exclude: hard deletion, product usage/actions/counts/assignments, Product/SKU definitions, bulk pricing, inventory, images/Media, Category restrictions, storefront functionality, custom product values, code-suggestion endpoints, bulk-create API, backend/Identity/BFF changes and idempotency API changes. No existing code is ported from legacy apps.

## Baseline and evidence

Inspected 2026-12-02 (Asia/Bangkok). Current branch `feat/37-variant-option-management-backoffice-draft` is clean at `a9823589acfc1e816e7f5f18ebea1f65da59830b`. Local tracking phase and live `git ls-remote origin refs/heads/phase/2-catalog-management` match that SHA. No branch was created or switched. Recheck remote freshness before implementation; do not silently integrate new phase work.

#36 is closed as completed. Its producer implementation was merged through PR #38, which is in this baseline; Brand #33 and shared Table are also present. Historical PR verification is evidence of prior runs, not verification of #37.

| Source | Observed behavior / planning consequence |
| --- | --- |
| `services/ecommerce/src/main/java/com/ecommerce/api/variantoption/adapter/web/VariantOptionController.java` | Seven operations; strict request bodies reject unknown fields. Updates do not accept code. Mutations return the complete aggregate. |
| `services/ecommerce/src/main/java/com/ecommerce/api/variantoption/application/service/VariantOptionService.java` | Names trim/NFC, 1–100 Unicode code points; query max 200; page >=0, size 1–100; create defaults INACTIVE; root version required including valid version 0. |
| `services/ecommerce/src/main/java/com/ecommerce/api/variantoption/adapter/persistence/JdbcVariantOptionPersistence.java` | Literal folded-name/code search, deterministic sorting; value creation appends; all accepted existing-option mutations advance root CAS version once, even no-op metadata/reorder. Child/order changes roll back with the root. |
| `contracts/openapi/ecommerce.yaml:122`, `:499` | Producer operations, canonical code constraints, payloads and complete detail schema. Summary has no values or value count. |
| `contracts/openapi/backoffice-bff.yaml:190` | Existing seven browser operations, CSRF/error responses, generic Ecommerce relay. |
| `web/backoffice/src/shared/api/generated/backoffice.ts:1345` and `generated/model/` | List/create/get/update option, create/update value and reorder client/types already generated; consume rather than hand-edit. |
| `docs/03-architecture/ecommerce-variant-options.md` | Full case-fold uniqueness; immutable codes; independent status; complete ordered inactive-inclusive detail; P3 ownership boundary. |
| `services/identity/src/main/resources/db/migration/V9__ecommerce_variant_option_permissions.sql` | `variant-option:read` and `variant-option:write`, audience ecommerce-api; existing tokens must renew. |
| `web/backoffice/src/features/brands/{api,model,components,pages}/` | Query/draft ownership, request snapshots, drawer patterns and explicit base/latest/draft recovery are references. Reuse foundations, not Brand business fields or its whole dialog implementation. |
| `web/backoffice/src/shared/components/tables/DataTable.tsx` | Existing TanStack Table v9 renderer owns semantic columns and controlled server sorting/pagination. Keep hierarchy/order-specific presentation feature-owned. |
| `web/backoffice/src/features/auth/session.ts`, `shared/api/client.ts` | Browser session does not expose permission claims. Shared client owns CSRF, same-origin requests, cancellation and session generation; 401 reconciles session, 403 does not log out. |
| `web/backoffice/src/shared/lib/navigationGuard.ts`, `app/providers/AppToaster.tsx` | Existing navigation/logout protection and identity-cleared success toasts. |
| `services/backoffice-bff/src/test/java/com/ecommerce/backoffice/BffFlowIT.java` | Existing variant relay/auth/CSRF coverage uses a test-only downstream; it is not real Ecommerce browser workflow evidence. |

Read root AGENTS, conventions/workflow, organization/testing guidance and Backoffice/Ecommerce/BFF READMEs. No source-mutating generation, tests, build or live login was run during planning.

## Contract to consume unchanged

Browser base `/api/ecommerce/admin/variant-options`; BFF relays to Ecommerce `/api/admin/variant-options`. Ecommerce owns records, uniqueness, audit and aggregate transaction rules; Identity owns permissions; BFF owns OAuth/session/token relay; frontend owns drafts and presentation. No events or cross-service database writes.

| Method / suffix | Payload / result |
| --- | --- |
| GET collection | q/status/page/size/sortBy/sortDirection -> paged summaries |
| POST collection | name, optional code/status -> full created option |
| GET `/{optionId}` | full consistent option + all values in position order |
| PUT `/{optionId}` | name, status, expectedVersion -> full updated option |
| POST `/{optionId}/values` | name, optional code/status, expectedVersion -> full updated option |
| PUT `/{optionId}/values/{valueId}` | name, status, expectedVersion -> full updated option |
| PUT `/{optionId}/values/order` | orderedIds, expectedVersion -> full updated option |

- Name 1–100 normalized Unicode code points; preserve display case/accents. Uniqueness is globally scoped for option name/code, per owning option for value name/code, including inactive records. Do not emulate Unicode database case folding with JS lowercase as an authoritative availability check.
- Code regex `^[a-z][a-z0-9]*(_[a-z0-9]+)*$`, maximum 64 ASCII characters. Creation can omit code; explicit null/empty/whitespace/malformed codes fail. In the UI, an exactly empty optional field maps to omission; whitespace-only explicit input is invalid. Nonempty codes must already be canonical, never silently rewritten.
- Backend generation uses Vietnamese transliteration and base plus bounded `_1`–`_100` allocation. Returned code is authoritative. No suggestion or reservation API exists. Show localized help that empty means generated on creation; never display an unreserved local guess as final code.
- Status ACTIVE/INACTIVE defaults INACTIVE independently at both levels. Future new-selection eligibility requires option ACTIVE and value ACTIVE. Deactivating an option retains value statuses; do not disable value editing/status because the parent is inactive. Explain this boundary without claiming current Product enforcement or adding Visibility.
- List default name ascending, stable server id tie-break; supported sort code/name/createdAt/updatedAt. No client resort/slice of server pages. q is literal substring search on name/code.
- Version is on the option, not on values. Every existing-option command consumes one root version, including unchanged commands. Send no redundant save when there are no edits; do not assume backend no-op behavior matches Brand.
- Error codes: `BAD_REQUEST`, `VALIDATION_FAILED`, `VARIANT_OPTION_NOT_FOUND`, `VARIANT_VALUE_NOT_FOUND`, `VARIANT_OPTION_CODE_CONFLICT`, `VARIANT_OPTION_NAME_CONFLICT`, `VARIANT_VALUE_CODE_CONFLICT`, `VARIANT_VALUE_NAME_CONFLICT`, `VARIANT_OPTION_VERSION_CONFLICT`. Conflict can mean generated-code exhaustion; when code was omitted, explain the need to enter an explicit code rather than claiming the blank code is duplicate.
- Full order includes every current value exactly once, inactive included; there is no partial reorder or value pagination endpoint.

## Proposed interaction

1. `/variant-options`: sidebar link and lazy protected route. Search and status filter apply via Search/Enter, reset page; URL validates page/size/q/status/sort. Default page 0, size 20, name asc. Shared DataTable columns: Name (detail link), immutable Code, Status, Updated, action to inspect/edit. Expose supported sorting through headers or an explicit control, including createdAt. No unsupported count or delete column.
2. Create option in the existing bounded side-dialog style: name, optional code, Status. On confirmed success, toast and navigate to the returned option detail, ready to add values. Creation and subsequent value additions are distinct saved operations; canceling value work does not undo the saved option.
3. `/variant-options/$optionId`: direct-linkable protected detail, back link preserving validated list context, loading/retry/403/404 states. Show option name/code/status and audit information; metadata Edit uses a small feature-owned editor. Code is readable/copyable static content in edit, never submitted. Dates localize; verified current actor name only when subject matches, otherwise Unknown, consistent with existing catalog policy.
4. Values remain on this page, ordered by canonical position with inactive values visible. Inline add/edit workspace supports one value at a time with Save, Save and add another, Cancel. Each successful addition adopts the returned aggregate/version before the next add; never auto-submit multiple writes or drop a partially completed sequence. On failure preserve the active draft. Value code appears editable only on creation. Status changes use the same explicit save.
5. Reorder mode is separate, with draft order, Move up/Move down buttons and Save order/Cancel. Buttons have value-specific accessible labels; boundary buttons disabled, focus follows the moved value and an aria-live announcement reports its position. No pointer-only drag requirement or new DnD dependency. Keep all inactive values visible and include them in order; do not filter/sort/paginate this workspace while reordering. An explicit move-to-position control can remain a follow-up unless real dataset size makes buttons insufficient.
6. Single local mutation/editor owner per option detail. Dirty metadata, value editor or reorder must be saved/discarded before switching command. Disable competing actions during writes/recovery; no parallel option/value writes against one baseline. No nested modal stack for value editing.
7. Reuse FieldLabel/FieldHelp, SearchInput, SelectField, Button and success toasts. Dialog select portals must target the active dialog, with bounded scrolling. Inline localized errors remain visible and focusable; no raw server detail as user copy. Disable controls visibly, not only via blocked clicks.
8. Desktop and 320px/mobile: shared horizontally scrollable option table, wrapping long names/codes in detail, stacked metadata/value editor, reachable persistent actions without trapping the value list. Keyboard focus restoration on cancel/save, labeled controls, error summary/field associations, clear text status alongside color.

## Draft, version and recovery model

Use feature-specific models for metadata, a value draft and order. Keep the loaded immutable base, submitted command snapshot and freshly fetched latest snapshot separate from editable draft. A background query refetch never overwrites dirty inputs or silently updates their expectedVersion. A successful response is the canonical whole aggregate; update detail and invalidate all option lists, then reset only the completed draft. If a subsequent list refresh fails, report a refresh problem without calling a confirmed mutation failed.

Capture optionId/valueId, command kind, payload, base version, draft and editor generation before each write. Guard double submission and fence callbacks by editor/route/session generation. Retry is disabled for mutations. Canceling a request does not prove the server rolled back. Unmount/account change must not show stale toasts, navigate, overwrite a newer editor or restore protected data.

### Confirmed rejection and conflicts

- Validation/duplicate errors preserve the draft, map known fields/codes to localized copy, retain manual code entry. Do not preflight-reserve uniqueness.
- 409 version conflict preserves base/draft and separately fetches latest detail. Failed latest GET leaves recovery available with a read-only Retry load action. Never silently change expectedVersion or automatically repeat a write.
- Metadata and value edit: show actual base/latest/draft name/status values plus code/identity context. Highlight server changes and every differing latest field that the full name/status PUT would overwrite, including a status changed by another administrator when the local edit changed only name. Option updates do not overwrite value metadata; value updates do not overwrite sibling metadata, but any such change still invalidates the aggregate version. Explain relevant aggregate changes separately from payload overwrite risk.
- Continue editing retains comparison/recovery state. An explicit reviewed Save names the latest version and constructs the current reviewed payload only after validation; ordinary Save stays blocked while recovery is active. Another 409 repeats the process. Loading latest/discarding draft requires explicit action.
- Value creation conflict uses latest aggregate to show newly added values and possible duplicate names/codes, preserving the create draft. Explicit reviewed Add uses the reviewed root version; no implicit append retry.
- Reorder conflict compares base order, draft order and latest order using actual value names/codes/IDs. New/missing membership invalidates the old full-order payload: require explicit rebuild from latest and a freshly reviewed complete order containing new values. Never silently append missing IDs or drop IDs to make the request pass. Even when membership matches, latest order must be reviewed before explicit resubmission.
- Option/value 404 moves the editor into a missing-resource state; preserve the draft for inspection/copy, block writes to missing IDs. Do not pretend a missing child can be updated or recreated automatically.

### Uncertain outcomes

Transport timeout/lost response/ambiguous server failure after write dispatch means outcome unknown, not definite failure or success. Preserve submitted snapshot and draft; block automatic replay and success feedback. Offer explicit read-only reconciliation.

- Existing-option metadata, value add/edit and order: GET the complete aggregate; compare submitted intent with current values/order and show actual state/version. Equality or a version advance does not prove which request performed it, especially because no-op commands advance versions. User can explicitly accept current server state or prepare a reviewed new command after reconciliation and uncertainty acknowledgment; never turn reconciliation GET into a write.
- Uncertain option create: search using submitted name and optional explicit code, with server pagination and inspectable candidates while preserving draft. No auto-navigation to a supposed created record. A match does not prove this request created it; no match on one page does not prove failure. A fresh create requires explicit acknowledgment of possible prior completion. No idempotency backend expansion.
- Uncertain value create: inspect latest full values in the same parent by submitted name/explicit code; returned/generated code may be unknown after a lost response. Do not automatically add again or infer success from a match.
- Distinguish permission 403, CSRF_INVALID, 401 reconciliation and ambiguous downstream outcomes; use shared transport/session behavior. A definitive rejection is not an uncertain success. Never offer unsafe-request auto replay.

### Authorization and navigation

RequireAuth protects both routes. Shared session has no permission list: do not decode OAuth tokens, infer access from a role, or expand session APIs just for hidden buttons. Backend permissions are authoritative. Read 403 shows a forbidden page without logout; write 403 keeps readable detail and draft with clear denial, and suppresses repeated write actions for that editor until an explicit new attempt/session reload. CSRF errors get their own feedback; reauthentication can be needed after Identity V9.

Register existing navigation guard and beforeunload for dirty metadata/value/order, pending or uncertain work. Include close, switching option/workspace, list/filter navigation where relevant, history/back and logout. Expired-session handling must still reach Login/shared recovery rather than a blank page or endless dirty-form redirect loop. Drafts are memory-only and are cleared at identity changes; do not persist protected drafts to localStorage as a recovery shortcut.

## Implementation order and likely files

1. Recheck clean state, phase SHA and dependency availability. Confirm approved UX/contract against this plan; preserve unrelated work. No branch/commit/push/PR without separate authorization.
2. Add `features/variant-options/model/{variantOptionDraft,variantOptionSearch,variantValueOrder}.ts` and focused tests: code omission/immutability, Unicode validation, supported URL state, root version and complete-order membership. Keep payload builders feature-owned.
3. Add `features/variant-options/api/variantOptions.ts`: query keys/options with AbortSignals, canonical-detail cache update and list invalidation through existing generated functions. Do not duplicate every generated method with pointless wrappers or alter shared transport policy.
4. Add `pages/VariantOptionListPage.tsx`, `app/router/VariantOptionRoutes.tsx`, protected list/detail registration in `app/router/router.tsx`, sidebar link/mobile tracking in `app/layout/components/PrimaryNavigation.tsx`. Integrate URL-driven shared DataTable.
5. Add `pages/VariantOptionDetailPage.tsx` and focused components such as `VariantOptionFormDialog`, `VariantValueEditor`, `VariantValueList`, `VariantValueOrderEditor`, `VariantMutationRecovery`. Split command coordination from rendering; avoid a single oversized dialog/hook and avoid a generic merge engine. Build metadata and sequential value workflows with actual aggregate responses.
6. Add feature-specific reviewed-conflict and uncertain reconciliation states, request snapshots/fences, guards and toasts. Cover interleavings before UI polish.
7. Add `features/variant-options/locales/{en,vi}.json`, register in `app/i18n.ts`, add common navigation label and appropriate shared wording only where truly shared. Update `web/backoffice/README.md` to replace the current “no Variant Option screens” statement with implemented routes/ownership/recovery behavior; leave backend architecture/migrations unchanged.
8. Run proportional tests and standard frontend checks, inspect generated drift and complete diff, then real integrated/manual keyboard/mobile verification. Record actual results and unavailable checks in `.agent-work/implementations/37.md`. Formal E2E belongs in the separate E2E repo.

## Minimal meaningful verification

| Area | Required scenarios |
| --- | --- |
| Pure models | Unicode NFC/code-point limits incl non-BMP; q 200; code regex/64 limit; blank omission vs invalid whitespace/null; no code on PUT; expectedVersion 0; complete unique order incl inactive IDs; URL defaults/bounds/sorts. |
| List/detail integration (RTL/MSW + real app providers) | Applied search/filter/sort/page URL and outgoing requests; no client page processing; direct detail/loading/empty/retry/403/404; all inactive values displayed; no delete/usage actions; EN/VI. |
| Create/edit | Generated/manual code, immutable code after create, rename preserves it, duplicate/code exhaustion, defaults and independent status, confirmed success feedback; repeated add uses returned next version and preserves input on failure; no duplicate submit. |
| Conflict | Two-admin scenario: other changes status while current changes name; actual full-PUT overwrite warning. Sibling/new-value change invalidates value/metadata draft; no implicit version adoption. Continue editing, failed latest read, explicit reviewed retry, repeated conflict, 404. Reorder conflict with new inactive value cannot send incomplete order. |
| Reorder | Keyboard move/focus/announcement and boundaries; Cancel makes no request; Save exactly one complete-order request; unchanged draft no unnecessary write; 409 keeps draft and shows latest; no metadata edit/reorder parallel writes. |
| Uncertainty | Lost create/value-add/update/order response; no toast claiming success/failure or automatic replay; GET/search only reconciliation; candidates not proof, paged create lookup; explicit accept/review/new-attempt paths. |
| Session/lifecycle | 401 during save reaches shared auth recovery/Login; read/write 403 keeps session; CSRF failure; stale route/editor and account-change responses cannot modify a later draft/cache/toast; navigation/back/logout/unload guards. |
| Regression/accessibility | Category/Brand table/form tests remain green; existing shared controls and dialog portal behavior; labels/errors/focus, long translated text/codes, 320px and desktop. |

Run from `web/backoffice`: `corepack pnpm generate:api` and repeat, inspect generated content/path drift against baseline; `corepack pnpm format:check`, `corepack pnpm lint`, `corepack pnpm test`, `corepack pnpm build`. Review line-ending-only warnings separately without an unrelated bulk rewrite. Do not mask flaky failures by only reporting focused retries: record initial failures, retries and residual uncertainty. `git diff --check` and local README link validation complete the scoped checks.

Manual real integration requires running current Identity/BFF/Ecommerce with V9/V4 applied and a freshly issued authorized session. Verify actual browser -> cookie/CSRF BFF -> Ecommerce create/list/detail/rename, two sequential value additions, status and atomic reorder; use two tabs for stale-write recovery and keyboard/mobile controls. Use a suitable read-only/unauthorized fixture for permissions without modifying real admin roles. Record real service checks separately from HTTP-mocked tests and BFF's test-only downstream. No Media provider verification is applicable.

## Risks, decisions and readiness

- Main risk: one aggregate version across multiple editors plus full metadata/order replacement. Single active command, frozen submitted snapshots and explicit recovery are required, not optional polish.
- Uncertain creates have no idempotency proof; read-only candidate reconciliation cannot guarantee attribution. Communicate this limitation and keep replay explicit.
- Detail returns an unbounded value array. Preserve complete membership and accessible scrolling; do not invent paginated reorder or backend value limits. Measure responsiveness on realistic fixtures. Large-scale virtualization/bulk editing remains a follow-up if demonstrated necessary.
- Permissions may look denied on old tokens after V9; renew session before diagnosing contract errors. Browser client does not know fine-grained permissions in advance.
- Prior producer PR reported frontend verification instability and line-ending warnings; not reproduced or resolved by this planning task. Establish actual implementation-run results and report failures honestly.
- No schema/config/deployment changes planned. Deploy UI after existing #36 service/permission migrations and renew tokens; rollback UI does not remove definitions. Recheck base freshness before starting.
- Proposed UX decisions for plan approval: dedicated detail URL; inline single-value workspace with sequential Add another; button-based reorder with explicit Save/Cancel. They fit the issue without requiring new business rules. Drag-and-drop and bulk atomic create are not prerequisites.

No unresolved backend contract blocker found. Ready for review/approval before `$cr-implement`; this artifact is not an instruction to start implementation. Only this ignored plan is written; no application code, branch, commit, push, issue or PR mutation is included.
