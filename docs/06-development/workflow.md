# Delivery workflow

One issue normally represents one change request (CR). Small, low-risk bootstrap setup may proceed directly on the applicable integration branch when explicitly authorized.

1. **Scope:** Define the outcome, acceptance criteria, affected applications, exclusions and integration base.
2. **Branch:** Ordinary CRs use a task branch from the relevant phase integration branch. Follow Superpowers worktree consent and isolation rules; preserve the intended integration base.
3. **Develop:** Select a risk-proportionate workflow, resolve material decisions before coding, implement the approved scope and add relevant tests.
4. **Review and verify:** Inspect the complete diff against its intended base and acceptance criteria; check correctness, security, data integrity, compatibility, tests and documentation. Report actual checks and remaining risks.
5. **PR:** Reference the issue when present, report verification and risks, and merge only after applicable checks and human review. Scoped local commits follow the approved Superpowers workflow; pushes, PRs and merges require explicit authorization.

## Development workflow

Superpowers owns the development process. Follow applicable skills and approval gates, except mandatory TDD as explicitly overridden by the [testing policy](testing.md); scale the detail of design and planning to complexity rather than inventing a bypass. Use systematic debugging for defects. Prefer inline execution when offering execution choices; use subagents when justified and selected. For cross-service work, identify producer, consumer, contract, data owner, migration and rollout/compatibility risks.

Review the full diff against its intended base. Consider concurrency, transaction boundaries, generated artifacts, frontend accessibility and failure paths when relevant. Report findings first, with severity, source evidence, impact and actionable corrections; distinguish defects from questions and optional improvements.

## Working artifacts

Keep Superpowers design specs in `docs/superpowers/specs/` and implementation plans in `docs/superpowers/plans/`, following the installed skills' naming and review requirements. Track these artifacts and allow scoped local commits required by an approved workflow. Other temporary reviews, QA drafts and walkthroughs remain inline. Only approved reusable QA suites belong in `docs/09-quality/manual/`. Specs and plans describe intended work, not proof of implementation.

Use the existing isolated workspace when present; otherwise follow Superpowers consent and native worktree preference. The manual fallback directory `.worktrees/` is ignored. Preserve unrelated work and use application-specific setup and baseline checks.

## Planning and tracking

- **Milestone:** A major product deliverable or outcome (for example, M1 — Multi-vendor Backoffice Foundation). A milestone contains multiple delivery phases. Assign its CR issues to the corresponding GitHub Milestone; documentation wording does not itself update GitHub metadata.
- **Phase:** A coherent delivery stage within a milestone, with a defined scope, dependencies and completion criteria. Each active phase has its own integration branch named `phase/<number_phase>`. Track phase membership and progress in GitHub Projects; do not create a separate GitHub Milestone for each phase by default.
- **Backlog:** GitHub Issues for proposed work. Keep distant work at capability level; refine the next few CRs with scope, acceptance criteria and dependencies.
- **CR/task:** One issue normally maps to one focused implementation PR, targeting its phase integration branch. Implementation subtasks stay in the issue or plan unless independently deliverable.
- **GitHub Projects:** Canonical live status and prioritization (Backlog → Ready → In Progress → In Review → Done). Issues define scope, PRs record implementation and verification, docs preserve durable decisions. Do not duplicate live status in Markdown.
- **Roadmap:** [Product roadmap](../01-product/roadmap.md) describes milestone outcomes and sequence, not live issue progress. Phase plans, such as `../01-product/milestones/m1-phases.md`, document the intended breakdown within a milestone. Link milestone/Project views from the README when available.

## Branches and CI

- **Phase integration branch:** Create `phase/<number_phase>` from `develop` when starting an authorized phase. Use the phase number established by that milestone's phase plan; keep the mapping unambiguous across the repository. Do not introduce a separate milestone integration branch by default.
- **CR branch:** Create a task branch from its phase integration branch and target that phase branch with the CR PR. Keep ordinary CR changes isolated until reviewed and verified.
- **Phase completion:** Once the phase's acceptance criteria are met and its CRs are integrated, open a reviewed PR from `phase/<number_phase>` into `develop`. Promote `develop` to `main` via PR according to release needs.
- **Dependencies and overlapping phases:** Before opening a phase branch or starting a dependent CR, confirm that required changes are available in its base. Coordinate cross-phase dependencies explicitly; do not assume parallel phase branches automatically share changes. Avoid merging unrelated or unfinished phase work merely to resolve a dependency.
- **P2.5 integration:** [P2.5 — Multi-vendor Foundation](../01-product/milestones/m1-phases.md#p25--multi-vendor-foundation) targets `phase/2.5-multi-vendor-foundation` and has no parent GitHub issue. Its four CRs and Integration & Verification gate precede Product implementation. Preserve existing phase branches; synchronize P3 by a separately authorized normal reviewed merge after accepted P2.5 reaches `develop`. No branch recreation, reset, rebase or force-push is implied. Before finalizing a phase diff, identify temporary review artifacts inherited from its base and arrange explicitly authorized cleanup without discarding user work or rewriting history.
- **CI:** Application CI runs on relevant-path PRs (including PRs targeting `phase/**`) and on pushes to `phase/**`, `develop`, and `main`. Workflow dispatch remains available. Path filters may skip checks for unaffected applications. Verify the actual workflow configuration before relying on these triggers.
- Require successful applicable checks and review before merging. Branch protection/rulesets must be configured separately in GitHub settings; workflow triggers alone do not enforce merge restrictions.
- Verify workflow execution and required-check names before enabling branch rules. Avoid requiring path-filtered jobs unconditionally, as skipped workflows can leave required checks pending.
