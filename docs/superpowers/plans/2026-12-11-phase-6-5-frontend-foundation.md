# Phase 6.5 — Backoffice frontend foundation

**Goal:** Apply the approved visual language to the existing Backoffice foundations, preserving working controls and session safety before feature adoption in 6.6.

**Status:** On 2026-12-11 the owner accepted the implemented shared UI foundation and approved control boundaries of Light `#858B96` and Dark `#777F8B`. The Light value supersedes `#8E95A1` to meet the plan's 3:1 requirement against the adjacent muted surface. Final review found no remaining concrete code finding; 190 tests, lint and build passed. A targeted EN/VI x Light/Dark browser matrix, long account names, typography, primary hover and mobile focus restoration were checked. Screen-reader, native zoom/text-resize and real BFF session verification remain open; format check still reports the existing DESIGN.md formatting issue. Owner acceptance does not certify these unexecuted checks. Phase 6.6 implementation has not started. Do not commit or push.

**Workflow:** Follow applicable Superpowers and Impeccable workflows when available, Ponytail for simplicity, and the repository's pragmatic testing policy. Superpowers and Impeccable are absent from the current workstation's available skill catalog/cache; this plan uses the repository-documented direct-inspection fallback. Before execution, recheck availability and disclose any remaining workflow limitation. No plugin installation is authorized by this plan. Settle workspace/worktree consent before implementation; preserve the existing dirty tree.

**Authority:** [Master sequence](2026-12-07-phase-6-master.md), [frontend conventions](../../06-development/frontend.md), [clean-code decisions](../../06-development/clean-code-decisions.md), [Backoffice PRODUCT](../../../web/backoffice/PRODUCT.md), [DESIGN](../../../web/backoffice/DESIGN.md), its [sidecar](../../../web/backoffice/.impeccable/design.json) and [surface context](../../../web/backoffice/.impeccable/surfaces/), plus the retained [prototype](../../refactoring/prototype/index.html). Prototype visuals and canonical product/security rules have different responsibilities; demo behavior is not an implementation contract.

## Scope and exclusions

- Backoffice only: tokens, existing shared controls, theme/language preferences, shell/navigation and the existing routing/form/API foundations. Preserve application routes, permissions and observable business behavior.
- EN/VI and explicit Light/Dark only. Function search is a localized disabled preview, not a feature or API.
- Reuse installed React/Tailwind/Base UI, TanStack, Orval/Axios, i18next and next-themes as appropriate. No dependency changes, generic CRUD system, new state framework or cross-service frontend runtime.
- Feature lists, filters, audit cells, editor forms, conflict/uncertain-write workflows and uploads migrate in 6.6. Shared token changes will affect them now; verify usability without redesigning those compositions.
- No Identity template, BFF, automatic OIDC entry, logout flow, cross-origin theme handoff or login redesign. Investigate any dependency before changing it; coordinate necessary auth work through the 6.7 gate. No Owner workspace, Shop switching, new navigation destinations, KPIs, multi-column sort or backend work.
- Keep the prototype and approved DESIGN/PRODUCT records unchanged. Any necessary visible accessibility correction needs owner review, not silent palette replacement.

## Source findings

| Existing source | Consequence |
| --- | --- |
| `web/backoffice/src/index.css` imports Geist but defines the old green Light palette; no Dark palette/provider is wired | Map approved semantic roles into existing CSS variables; verify Latin/Vietnamese font coverage and all portaled surfaces |
| `app/layout/AppShell.tsx` already persists sidebar collapse; Header/Sidebar/PrimaryNavigation and Categories List/Structure exist | Refine these components; retain working routes, active states and navigation cancellation rather than rebuilding navigation |
| Header contains a page-title heuristic and account at every size; language control has a wide minimum width | Replace header title space with the disabled search preview, put breadcrumbs in page content and account at the mobile sidebar foot |
| `shared/components/ui`, `forms` and `tables` already provide Button, Sheet, Select, FieldLabel/FieldHelp, SearchInput, SearchableSelect and DataTable | Style existing components and preserve keyboard/portal behavior; do not create a competing atom library |
| Router validates feature search; Brand list also observes `popstate`; Query/Session providers and shared transport already exist | Keep ownership clear, but defer feature-specific URL cleanup to 6.6; do not build generic list/form/API wrappers |
| `SessionProvider` cancels/removes sensitive queries; API transport fences late responses by generation; `AppToaster` clears on subject changes | Keep provider lifetimes, cancellation, notifications and session boundaries intact while adding presentation preferences |
| Business editors already own draft/recovery/upload behavior; RHF/Zod are installed | Adopt useful form conventions in each 6.6 feature, not a foundation-wide form rewrite or synthetic demo form |

## Task 1 — Establish the implementation baseline

- [ ] Read affected application context and applicable installed workflow/design skills. Confirm branch, dirty changes and workspace choice; no reset, staging or unrelated cleanup.
- [ ] Run existing frontend format/lint/test/build checks before edits. Record failures separately from introduced regressions; do not install dependencies automatically if local tooling is unavailable.
- [ ] Compare prototype shell/Brand controls in both themes/languages with current shared consumers. Identify literal colors, portal layers, responsive overrides and duplicated page headings/breadcrumbs before changing shared styles.
- [ ] Resolve two bounded presentation decisions before dependent implementation: a necessary control boundary reaching 3:1 against adjacent surfaces, and any ambiguous breadcrumb integration. Show the owner the smallest concrete treatment; keep the approved visual direction.

## Task 2 — Tokens and explicit presentation preferences

**Primary files:** `src/index.css`, `src/app/providers/AppProvider.tsx`, `src/app/providers/AppToaster.tsx`, existing `src/app/i18n.ts`; add a narrowly scoped theme control/provider file only as needed.

- [ ] Map approved Light/Dark colors, type, spacing, radii, focus, overlay and motion roles to existing semantic CSS variables. Keep separators distinct from the reviewed necessary control boundary; do not copy the old palette or use filters to synthesize Dark.
- [ ] Use the installed theme mechanism with only Light/Dark, default Light, persisted user choice and a localized sun/moon icon button. Account for legacy/invalid stored values and blocked storage without introducing a preferences framework. No System choice or preference derived from OS appearance.
- [ ] Apply the theme consistently to native controls, body, Sheet/Select/Menu/help portals, toasts and error surfaces. Verify the initial paint and reduced-motion behavior.
- [ ] Preserve existing EN/VI persistence and document language. Keep preference changes presentation-only: no provider remount that discards drafts or recreates session/router/query state, and no cross-origin Identity handoff.

## Task 3 — Refine existing shared controls

**Primary files:** `src/shared/components/ui/{button,select,sheet,alert}.tsx`, `src/shared/components/forms/*`, `src/shared/components/tables/DataTable.tsx`, and only their affected consumers.

- [ ] Apply approved control typography, spacing, borders and states. Preserve Select chevron clearance, compact language control, red required markers, contextual help, visible errors and bordered secondary/Clear actions.
- [ ] Keep labels, accessible names, keyboard interaction, focus restoration, disabled/read-only behavior and portal containers. Preserve help dismissal ordering inside editors and avoid feature-specific validation in shared atoms.
- [ ] Preserve Sheet/Dialog semantics from Base UI: focus containment/restoration, background isolation, Escape and backdrop behavior. Existing feature code still decides whether closing a dirty draft requires confirmation; no new generic editor manager.
- [ ] Keep sorting/pagination events and result announcements intact. Change DataTable only where shared presentation requires it; feature columns, actor/date cells and row actions belong to 6.6.
- [ ] Audit affected consumers for hard-coded Light colors and assumptions invalidated by the shared change. Make only necessary compatibility fixes; record deferred feature work explicitly.

## Task 4 — Adopt the approved shell

**Primary files:** `src/app/layout/AppShell.tsx`, `src/app/layout/components/*`, `src/features/auth/components/AccountMenu.tsx`, `src/shared/locales/{en,vi}/common.json` and minimal page/router integration where required.

- [ ] Use approved sidebar/header/content dimensions and breakpoints: 232px desktop sidebar, 212px at <=1100px; mobile navigation at <=760px. Preserve existing collapse behavior where compatible and validate the collapsed state.
- [ ] Keep real navigation destinations and expandable Categories List/Structure. Never copy disabled prototype destinations over working feature links. Keep dirty-navigation cancellation and close the mobile menu only after navigation succeeds.
- [ ] Place breadcrumbs inside page content above the heading at every width. Integrate with existing page titles once, without duplicating headings or inventing a route-metadata framework; defer detailed feature compositions to 6.6.
- [ ] Put the disabled function-search preview in the header, on its own full-width row on mobile. Keep it distinct from feature search and label its unavailable status in EN/VI.
- [ ] Keep account information at the header's right on tablet/desktop and at the sidebar foot on mobile. Preserve real account/logout behavior and avoid duplicate interactive copies in the accessibility tree.
- [ ] Make the mobile Sheet fill viewport height, scroll internally, keep account/actions reachable, and restore focus to its trigger. Preserve skip-to-content, session-unavailable and logout-failed feedback; do not copy the prototype review bar or fictional data.

## Task 5 — Review the foundations before feature migration

- [ ] Confirm stable Query/Session/Router lifetimes and existing API cancellation, CSRF, safe return paths, dirty-navigation guards and Media callbacks remain intact. Do not rewrite working machinery for visual adoption.
- [ ] Record any concrete state/form/API issue with its owning 6.6 feature; do not create a shared hook solely to wrap a library call. Router owns applied URL state, Query owns server state, forms/local state own drafts.
- [ ] Review shared visuals and shell with the owner before adopting feature screens. Unprototyped Category Structure, Variant Detail and Shop compositions require their own review in 6.6.

## Verification and acceptance

From `web/backoffice`, use the existing package manager/tooling, matching CI:

```powershell
corepack pnpm format:check
corepack pnpm lint
corepack pnpm test
corepack pnpm build
corepack pnpm generate:api
git diff --exit-code -- src/shared/api/generated
```

Run generation as the existing reproducibility check, never hand-edit generated output or accept unexpected changes. Check scoped whitespace and the final diff. No dependency/lockfile, API contract or migration changes are expected.

- Add focused behavioral coverage for Light/Dark persistence/fallback and navigation/account accessibility where new behavior warrants it. Extend existing tests rather than testing CSS classes or the underlying library. Preserve existing SessionProvider/RequireAuthRecovery, API cancellation, navigation guards, DataTable and feature draft/recovery/upload regressions.
- Manual browser matrix: EN/VI x Light/Dark at representative 360px, 760px, 1024px and 1440px widths, plus breakpoint edges and long labels/account names. Review collapsed/expanded navigation, mobile full-height scrolling, page breadcrumbs, disabled search, overlays and table-region scrolling; no document-wide horizontal overflow.
- Verify keyboard-only operation, visible focus and restoration after language/navigation/overlay changes, result announcements, measured necessary control-boundary contrast, native browser zoom/text resize and relevant screen-reader behavior. DOM tests are not proof of real focus/AT/visual behavior; report unavailable checks as pending. No automated E2E or screenshot suite is introduced.
- Distinguish mocked UI verification from a real BFF session journey. Manually verify affected signed-in, signed-out and unavailable/retry surfaces where local services are available; otherwise leave integrated verification open. Do not alter authentication UX to make it pass.
- Completion requires passing applicable checks, reviewed visual/accessibility corrections and owner acceptance of the shared foundation before 6.6. No implementation or completion is implied by this checklist.
