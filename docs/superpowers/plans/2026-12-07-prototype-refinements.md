# Prototype refinements implementation plan

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task. No commits or pushes; the owner's instruction overrides workflow commit steps.

**Goal:** Apply the fourteen owner review points to the existing Batch 1 prototype.
**Architecture:** Keep standalone HTML/CSS/JavaScript. Reproduce relevant existing Backoffice atoms and sections without importing application code or adding dependencies.
**Tech Stack:** Existing prototype and existing Chromium browser; no installation.
**Spec:** `docs/superpowers/specs/2026-12-07-prototype-refinements-design.md`.

## Global constraints

- Preserve the existing Operate design, business rules, recovery presentations and nonfunctional boundaries.
- Light/Dark only; no final DESIGN.md, application/dependency/contract/schema changes or AI images.
- Continue scoped prototype edits on the requested refactor/x branch; preserve `.serena/project.yml`.
- Owner explicitly authorized implementation; execute inline without further design approval.

## Review focus

- Theme toggling must preserve drafts, filters and selected preview state.
- Pointer gestures starting inside the editor must not trigger backdrop dismissal.
- Help Escape must dismiss help without closing the editor; focus and touch remain usable.
- Long Vietnamese labels, breadcrumbs and audit information must remain reachable at narrow widths.
- Save, delete, upload and login remain presentation-only and send no requests.

## Tasks

### Task 1: Shell, controls and list

Files: prototype `prototype.js`, `styles.css`.

- [x] Move account information, add direct theme toggle, compact language/select styling, labeled responsive filters, nested Categories, separate mobile breadcrumb row, bordered Clear, matching action icons and actor/date audit display.
- [x] Check JavaScript syntax and browser presentation at desktop/tablet/mobile widths.

### Task 2: Editor refinements

Files: prototype `prototype.js`, `styles.css`.

- [x] Add red required markers, contextual help, live description counter, remove Optional labels, and route safe backdrop dismissal through existing dirty-close protection.
- [x] Exercise clean/dirty backdrop, drag, Escape/help, validation, counter, conflict/uncertain states and presentation-only save/login in the browser.

### Task 3: Review evidence and handoff

Files: prototype README, affected screenshots, refactoring progress ledger.

- [x] Run a bounded desktop/tablet/mobile and EN/VI/light/dark inspection; correct observed defects in one batch and confirm.
- [x] Refresh affected browser screenshots, review the scoped diff, and record actual checks/limitations. No application tests, automated E2E infrastructure, commits or pushes.

## Verification record

Sidebar/search/login follow-up completed: full-height scrolling mobile sidebar, disabled function-search field, and owner-selected local screenshot login panel. Chromium: 64/64 checks passed, zero JavaScript exceptions/API/external requests, nine screenshots refreshed. No application edits, AI imagery, dependencies, commits or pushes.

Owner follow-up: moved breadcrumbs into main page content above the heading at every viewport size. Targeted Chromium checks: 24/24 passed across six widths in EN/light and VI/dark, including long breadcrumb wrapping; zero JavaScript exceptions or API/external requests. Six Backoffice screenshots refreshed. Identity unchanged; no application edits, commits or pushes.

Completed 2026-12-07. Final temporary browser check: 54 passed, 0 failed, 0 JavaScript exceptions, 0 API/external requests; 12 configurations and 9 refreshed repository screenshots. Help clipping reproduced and fixed; CSS assertion normalized to browser serialization. Independent source review found no important remaining issues. Syntax, standalone formatting, scoped whitespace and README links checked. Impeccable engine cache unavailable; direct-read fallback. No application builds/tests, cross-browser certification or real authentication/Media verification. No commits or pushes; final prototype acceptance remains pending.
