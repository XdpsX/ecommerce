# Batch 1 — visual foundation prototype

**Owner-approved visual reference (2026-12-07). Not application implementation.**

This standalone prototype covers the Backoffice shell, Brand List, Brand Editor and Identity Login only. It uses HTML, CSS and vanilla JavaScript, local fonts and fictional sample brands. It does not connect to an API, authentication, a database or Media. No create, update, delete or upload is performed.

## Preview

From the repository root, with Python already installed:

```powershell
python -m http.server 4173 --bind 127.0.0.1 --directory docs/refactoring/prototype
```

Open [Backoffice](http://127.0.0.1:4173/) or [Identity Login](http://127.0.0.1:4173/?screen=login). Stop the server with Ctrl+C. No package installation or build is required. Opening index.html directly also works in browsers that permit local storage on file origins; HTTP is the verified path.

- Switch language in the header. The single sun/moon button switches directly between Light and Dark; System mode was removed at the owner's request. Only these presentation preferences are stored locally. Review-link query parameters override stored preferences; otherwise the initial theme is Light.
- The header's disabled function-search field previews future Backoffice navigation search only; it has no search implementation. The separate Brand list search applies the draft query and status/visibility filters when submitted. Click Name or Updated to sort; use the footer for sample pagination.
- Choose **New brand** or the pencil action to open the right-side editor. The matching trash action opens a delete-confirmation preview. Categories expands to List/Structure; those destinations and other unimplemented screens remain disabled for later batches.
- Account information is in the top-right header on tablet/desktop and in the sidebar on mobile. Breadcrumbs belong to the page content, immediately above its heading at every viewport size; the header separator is above them. The Updated column shows a localized timestamp and fictional updating account, and stays reachable through the table's own horizontal scroll.
- The mobile sidebar covers the full viewport, including the space occupied by the review bar, and scrolls independently when its content exceeds the available height.
- Filters use visible labels and a responsive grid based on the existing Backoffice section. Clear has an outline border. Native select arrows have a consistent inset, and the language control is compact.
- Editor required markers are red; optional fields keep their original semantics without Optional text. Description has a live character counter. Question-mark controls beside Status/Visibility reveal the existing explanation on hover, focus or click/tap; Escape dismisses help first. Clicking the editor backdrop closes a clean draft or asks before discarding changes; a drag starting inside does not dismiss it.
- The bottom **Preview state** selector is a review tool, not a proposed product feature. It exposes loading, empty, error, read-only/read-denied, validation, conflict, uncertain-save and Media-unavailable presentations. Editor scenarios automatically open a sample brand.
- Save shows validation or an explicit “no changes were saved” message. Recovery controls show presentation feedback only. They cannot resolve a conflict or determine a real write outcome.
- File selection checks metadata only; it does not read image bytes, upload, verify or replace the sample logo. Sample monograms are fictional logo placeholders.
- Use sample credentials only. Identity submission stays on the page, clears the sample password and shows the authentication-error presentation. It does not simulate successful authentication.
- On wide screens, Identity login has a decorative Backoffice screenshot panel matching Light/Dark. It reuses local fictional-data captures, is hidden from assistive technology, and disappears at widths of 1000px or less to prioritize the form. No AI image or external image service is used.

Useful review links:

- [Dark Vietnamese list](http://127.0.0.1:4173/?lang=vi&theme=dark)
- [Editor with Media unavailable](http://127.0.0.1:4173/?state=media&lang=en&theme=light)
- [Conflict](http://127.0.0.1:4173/?state=conflict&lang=vi&theme=dark)
- [Uncertain save](http://127.0.0.1:4173/?state=uncertain&lang=en&theme=light)
- [Identity authentication error](http://127.0.0.1:4173/?screen=login&state=error&lang=vi&theme=dark)

## Approved design handoff and implementation gates

Operate register: the working table is the page's center, with a clear create action and no invented KPIs, bulk operations or analytics. Quiet separators, familiar controls and one sans-serif family carry the information. Blue is reserved for primary actions, selection and focus; semantic colors reinforce text rather than replacing it.

The right-side editor preserves the list context while protecting focus and the draft. Its header and save/cancel footer remain visible while the body scrolls. Native modal dialogs supply focus containment; dirty close, backdrop dismissal and Escape share a discard confirmation. Native popovers keep contextual help above the scrolling editor and within viewport edges. Existing security, mutation and recovery logic must still be preserved in the later application implementation.

Existing Backoffice atoms and suitable section layouts are the control reference for this refinement. The standalone prototype reproduces relevant presentation and interaction without importing React/Base UI; Phase 6 should reuse the existing application components. This prototype does not finalize a replacement atom library.

Identity shares the type, form controls, blue action, neutral surfaces and error language, with a focused credential-entry composition. It does not inherit the sidebar. The prototype's same-origin theme/language controls do **not** establish a cross-origin production handoff.

Medusa Admin, Shopify Admin and Linear are the owner-supplied usability/craft references, not copied layouts or claims of researched production adoption. The installed Impeccable direction helper ran (seed `0df7b950`); the explicitly pinned professional, convention-first brief takes precedence over its roll. The development-only direction contract is stored in the Backoffice Impeccable surface context, outside this served prototype directory.

### Proposed tokens

All values are subject to owner review. CSS custom properties in [styles.css](styles.css) are the executable proposal; no DESIGN.md has been finalized.

| Role                  | Light                 | Dark                  |
| --------------------- | --------------------- | --------------------- |
| Canvas                | `#ffffff`             | `#171a20`             |
| Sidebar               | `#f7f8fa`             | `#12151a`             |
| Secondary surface     | `#f4f5f7`             | `#20242c`             |
| Main text             | `#20242d`             | `#edf0f5`             |
| Secondary text        | `#626b79`             | `#a2acbc`             |
| Separator             | `#e3e6eb`             | `#343b47`             |
| Primary               | `#245bdb`             | `#85aaff`             |
| Text on primary       | `#ffffff`             | `#111b30`             |
| Selection             | `#eaf0ff`             | `#233451`             |
| Success text / ground | `#176447` / `#eaf6ef` | `#8bd5ad` / `#1e352b` |
| Warning text / ground | `#865413` / `#fff6e6` | `#eac384` / `#372e21` |
| Error text / ground   | `#b42332` / `#fff0f1` | `#ffabb3` / `#3c232b` |

- Typeface: locally hosted Geist variable, with Vietnamese subset; 14px body, 13px controls/table content, 12px supporting copy, 28px desktop page heading. Fixed UI scale, no display typography.
- Layout: 232px sidebar, minimum 72px desktop header, 40px content inset, page breadcrumb above the heading, 600px editor. Smaller desktop breakpoint at 1100px; collapsed navigation/full-width editor at 760px. Filters use two columns below 1100px and one below 512px. Exact dimensions are provisional.
- Spacing: primarily 4/8/12/16/20/24/32/40px; grouped fields and separated task sections.
- Controls: 6px corners; table/panel 8px, confirmation dialog 12px. Borders define normal controls; a soft shadow is reserved for overlays.
- Table: 72px rows, tabular dates, text status badges and separate visibility. Narrow screens retain an explicitly scrollable table; the page itself must not overflow.
- Forms: labels remain visible; required name, optional create slug, required edit slug, Unicode-aware name validation, inline errors with accessible descriptions, independent status and visibility.
- Focus: 3px blue outline with 3px offset. Narrow primary controls and row actions use 44px targets. Editor entrance is 180ms and disabled under reduced-motion preference; no page-load choreography.

## Functional evidence and boundaries

The existing Brand draft model, list page, editor, locales and backend permission rules were inspected as functional evidence. Name is 1–100 NFC Unicode code points after trimming; slug is at most 100 lowercase ASCII characters using single hyphens; description is at most 4,000 characters. Slug is optional on creation. New records start Inactive/Private. Visibility stays independent of status; storefront eligibility requires Active **and** Public. Logo is optional, private and independent of metadata, JPEG/PNG up to 5 MiB.

Actual server permission boundaries remain `brand:read`, `brand:write` and `brand:delete`; the read-only selector is only a presentation scenario. There are no invented role-management controls. Existing Identity username/password/error functionality is the login inventory. No registration or password-reset feature has been added.

The static sample does not prove server uniqueness, slug availability, concurrent conflict resolution, permission enforcement, Media privacy/expiry, authentication/session behavior or cross-origin preferences. Conflict comparison uses one illustrative name change; it is not a replacement for the existing full application recovery behavior. Sample pagination uses 8/12 rows to show the interaction with twelve fictional records, not to change an API contract. Refresh discards form drafts; there is no application-style navigation or session lifecycle.

## Browser evidence and review

Screenshots are browser captures, not generated comps or visual-regression baselines:

| Surface        | Light / English                                            | Dark / Vietnamese                                                | Narrow / Vietnamese                         |
| -------------- | ---------------------------------------------------------- | ---------------------------------------------------------------- | ------------------------------------------- |
| Brand List     | [Desktop](screenshots/brands-desktop-light.png)            | [Desktop](screenshots/brands-desktop-dark-vi.png)                | [390px](screenshots/brands-narrow.png)      |
| Brand Editor   | [Media unavailable](screenshots/editor-desktop-light.png)  | [Conflict](screenshots/editor-desktop-dark-vi.png)               | [Validation](screenshots/editor-narrow.png) |
| Identity Login | [Credential entry](screenshots/identity-desktop-light.png) | [Authentication error](screenshots/identity-desktop-dark-vi.png) | [390px](screenshots/identity-narrow.png)    |

### Current refinement verification — 2026-12-07

Latest sidebar/search/login follow-up: **64/64 checks passed**, with zero JavaScript exceptions or API/external requests. This includes full-height mobile sidebar geometry, scrolling at 320×360, closing with Escape, header-search layout and disabled state, local screenshot loading/theme selection, and the earlier interaction checks. Nine screenshots were refreshed. The owner selected the screenshot panel; no AI image was generated.

Follow-up: the owner moved breadcrumbs into page content above the heading, replacing the separate mobile header row. Targeted Chromium checks passed 24/24 across 320/390/760/768/1024/1440px in EN/light and VI/dark, including long breadcrumbs and no document overflow, JavaScript exceptions or API/external requests. Six affected Backoffice screenshots were refreshed; Identity was unchanged.

The owner authorized the fourteen feedback items and corrected the theme requirement to Light/Dark only. A temporary local verification script used the already installed Playwright Core in the restored workstation's existing `spec-workspace` and cached Chromium; no dependency, automated E2E suite or visual-regression infrastructure was installed or added. Chromium initially failed to launch inside the sandbox (`spawn EPERM`); the local-only verification then ran with the required execution permission.

The earlier fourteen-item pass had **54 checks passed, zero failures, zero JavaScript exceptions and zero API/external requests**. Twelve configurations covered desktop 1440×1000, narrow 390×844, tablet 768×1024 and 1024×768, and mobile 320×740, including English/Vietnamese and light/dark appearances. Checks covered account placement, audit reachability, icon actions, nested Categories, draft/applied filters and pagination, select inset, direct theme switching/persistence independent of OS preference, description counters, required markers, validation, clean/dirty backdrop closing, drag protection, help hover/focus/pin/Escape, viewport-safe help after scrolling, recovery presentations and sample-only save/login behavior.

The initial pass found clipped help near the editor scrollport edge, fixed with native top-layer popovers and viewport clamping. A CSS-inset assertion initially compared authored syntax with Chromium's normalized computed syntax; the assertion was corrected without changing the working inset. Independent source review found no important remaining defects after the help correction. The final browser pass refreshed the nine linked images; they are now viewport captures from the document top. The three additional responsive captures and verification script/results remain temporary workstation artifacts.

JavaScript syntax, standalone Prettier formatting, relative README links and scoped whitespace checks were verified. The Impeccable engine cache was unavailable on this workstation; its existing context and Operate guidance were read directly, without installation or a new detector run. Application builds/tests, real authentication/API/Media behavior, screen-reader sessions and cross-browser/device coverage were not run. Tokens remain provisional and final design approval is pending.

### Initial build evidence — historical

The initial build used a temporary Node/DevTools driver because its registered Playwright package path pointed to a removed checkout. The following results describe that earlier build; System-mode checks are superseded by the current Light/Dark-only requirement.

Initial browser findings corrected: narrow filter sizing, document overflow caused by absolute screen-reader-only labels, undersized review text and ambiguous delete icon. Nine captured configurations passed document-overflow and JavaScript-exception checks. Thirteen further presentation checks passed: initial/next-page row count, sorting state, search, create defaults, required-name error, dirty close, continue editing, Escape discard protection, system light/dark changes, default login error hiding and local error submission/password clearing.

Impeccable 4.3.1 context successfully resolved `web/backoffice/PRODUCT.md` and `services/identity/PRODUCT.md`, with the Backoffice code-first preference. The initial engine-cache restriction was resolved by running the installed launcher with cache access; no application dependencies changed. One bundled detector pass reported sub-11px review text, subsequently raised to 11px. The detector has not been rerun merely to manufacture a clean report. Independent Impeccable finish review returned **fix** for truncated Vietnamese filter values at 390px. The controls were moved to a dedicated two-column row, the same nine views were recaptured and the reviewer scored the fix **resolved**, with final disposition **ship for owner-review prototype**. This is not owner approval or a production-readiness verdict. The reviewer used screenshots and source; the browser checks were performed by the build agent.

JavaScript syntax, prototype formatting, README relative links and whitespace checks passed. Ten selected light/dark text/background token pairs measured 5.07:1?15.54:1, above 4.5:1; this is a sampled token check, not a full rendered accessibility audit. Formatting used the installed Prettier with --no-config for these standalone files; an initial attempt to format application-scoped tool metadata inherited an unresolved Tailwind plugin from the root, so no application formatter configuration was changed. No application builds/tests, real authentication, API or Media checks, screen-reader session or complete accessibility certification are claimed. The owner approved this visual direction on 2026-12-07. These screens remain a visual reference, not application implementation or a readiness claim. Canonical semantic tokens are recorded in the application-scoped DESIGN.md files; feature compositions and responsive trade-offs still require review with their affected implementation. Storefront design remains independent. Batch 1 stops here; no other screens are included.

## Asset provenance

Geist Latin/Vietnamese fonts and their [license](assets/GEIST-LICENSE.txt) were copied from the existing Identity login assets. Icons are small, authored stroke SVGs; sample logo monograms are text. No external image service or new imagery dependency is used. Screenshots were captured from this prototype. The owner-approved login illustration reuses the light/dark desktop Brand captures as decorative local images, not live account data or navigation.
