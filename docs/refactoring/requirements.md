# Ecommerce reconstruction — requirements

Temporary initiative document. Transfer durable decisions into canonical documentation before owner-authorized cleanup after final acceptance. Retain docs/refactoring/prototype/ as the approved implementation reference throughout reconstruction; do not delete it automatically. Permanent docs must be self-contained and not depend on this temporary directory.

## Background
The personal Ecommerce project has accumulated AI-generated code, workflow overhead, inconsistent persistence choices and unsatisfactory backoffice UI. The owner wants maintainable code, effective AI assistance and a coherent design before continuing P2.5. Shop work was interrupted after the first issue; do not assume the whole foundation is delivered.

## Requirements
- Preserve useful existing capabilities, API contracts, security, data integrity and shop isolation. Keep multi-vendor by design, single-shop initially, incremental delivery.
- Prefer simple, readable code and demonstrated abstractions; address duplication and accidental complexity, not metrics for their own sake.
- Use Superpowers selectively, Ponytail, Impeccable, Serena, Context-mode and Context7; avoid redundant tooling and excessive context. Keep workstation setup reproducible. Preserve code walkthrough capability.
- Pragmatic happy-path-first testing; TDD optional. Cover critical business invariants, security, money, concurrency and data integrity according to risk. No coverage gate, automated E2E or visual regression suite. Manual browser verification remains.
- Local SonarQube Community Build for advisory maintainability analysis; no requirement to fix every finding or add CI quality gates.
- Establish target architecture and approved UI prototype before application reconstruction. Phase 4 is discussion and documentation only; no application changes or dependency installation. Phase 5 produces a nonfunctional HTML/CSS prototype for owner approval before implementation.
- Keep user approval gates for material decisions; no unauthorized repository operations. Record evidence and unresolved checks honestly.

## Master plan
| Phase | Scope and deliverable |
|---|---|
| 0 | Comprehensive audit and research; inventory, risks and direction |
| 1 | AI workflow reconstruction; simplify skills and conventions |
| 2 | AI tooling and context optimization; setup guides and memory strategy |
| 3 | Code quality foundation; testing policy, local SonarQube and setup |
| 4 | Target architecture assessment; approved target-architecture.md, no application implementation |
| 5 | UI/UX design and prototype; Impeccable initialization, design direction, EN/VI and light/dark states, owner-approved prototype |
| 6 | Codebase reconstruction; implement approved architecture and UI, scoped quality fixes, preserve behavior |
| 7 | Final verification; independent review against requirements, regression checks, durable documentation and cleanup |

## Acceptance
Approved target-architecture.md governs reconstruction scope and execution gates. Before affected implementation, publish canonical conventions and concise AGENTS.md entry points for both implementation and review; distinguish target rules from legacy implementation. Preserve #47 and defer #48/#49 and P3. Phase 4 approval is design approval, not technical readiness or permission to bypass Phase 5 prototype approval.

Phase 5 closeout: the owner-approved prototype at e7ba36d is the visual source of truth. Application-scoped DESIGN.md, Impeccable v2 sidecars and surface briefs record its target rules; PRODUCT.md preserves product boundaries. Explicit Light/Dark replaces the earlier System requirement. This is a design handoff, not application implementation. On 2026-12-07 the owner separately authorized Phase 6.1 baseline, audit and canonical documentation work in the current workspace. It does not authorize application edits, dependency changes, authentication UX changes, or Phase 6.2 implementation; owner review of 6.1 remains pending.

The approved foundation covers shell, Brand List/Editor and Identity credential/error presentation, including representative loading/empty/denied/validation/conflict/uncertain/Media-unavailable states. It does not evidence every previously planned screen or complete business workflow. Before each affected Phase 6 feature slice, review missing compositions and existing workflow/security semantics against the approved foundation. Header function search stays a nonfunctional future preview; no new search feature is authorized.

Before adopting controls/lists/mobile navigation, resolve necessary control-boundary contrast, preserve keyboard focus after data/preference updates, and verify navigation semantics/focus isolation. Confirm real screen-reader, native zoom/text resizing, cross-browser and integrated authentication/session/Media behavior proportionately; prototype approval is not a compliance or security certification. The Phase 6 handoff and coverage table in target-architecture.md distinguish these gates from minor improvements.

Review actual diffs and behavior against these requirements and approved decisions. Record commands/results, failures and unavailable checks; distinguish owner confirmation from independently verified evidence. Validate affected builds/tests, critical security and business flows, and manual UI states. No blanket requirement to fix all Sonar findings. Transfer durable decisions to appropriate architecture ADRs, development conventions, testing, design and tooling docs when applicable. Owner accepts final results before temporary documents are removed. No automatic deletion or merge.

## Non-goals
Tool collection, AI benchmark phase, speculative architecture frameworks, wholesale rewrites without demonstrated value, new business scope unrelated to reconstruction, or claiming production readiness without evidence.
