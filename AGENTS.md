# Agent instructions

- Work within approved scope; preserve unrelated changes. Planning, exploration, review and audits are read-only unless edits are authorized.
- Follow Superpowers for approved implementation, including its worktree consent and local commit steps. Approval to implement permits scoped local commits required by that workflow unless the user requests otherwise. Never push, open PRs, merge, create issues or rewrite history without explicit authorization.
- Preserve security, data ownership, compatibility and observable behavior unless an approved change requires otherwise. Do not invent business rules.
- Follow applicable Superpowers process skills; scale detail to task complexity without skipping required gates. Use Superpowers for development, Ponytail for simplicity and Impeccable for UI/UX. Do not modify third-party skills or hooks without approval.
- Use repository-local skills for issue/PR creation, architecture review, codebase exploration, documentation, manual QA and optional code walkthroughs.
- Read relevant context only: [engineering conventions](docs/06-development/conventions.md), [code organization](docs/06-development/code-organization.md), [frontend conventions](docs/06-development/frontend.md), [Ecommerce persistence](docs/06-development/persistence.md), [testing](docs/06-development/testing.md), [delivery workflow](docs/06-development/workflow.md), [quality policy](docs/09-quality/code-quality.md), affected application instructions and relevant contracts/ADRs. For UI work, read the affected application's PRODUCT/DESIGN owners.
- Testing follows the repository's pragmatic [testing policy](docs/06-development/testing.md), which explicitly overrides mandatory test-first/TDD in Superpowers. Prioritize main flows and critical risks; no exhaustive coverage or automated E2E suite.
- For maintainability reviews, use available [SonarQube findings](docs/09-quality/code-quality.md) via read-only MCP when configured; do not change finding status or run full scans automatically; search for existing implementations before adding abstractions and treat findings as advisory.
- Verify changes proportionately; report actual checks, skipped checks, deviations and risks. Keep Superpowers specs and plans in its documented tracked locations; other temporary artifacts stay inline.
- Optional code intelligence: [tooling guide](tooling/code-intelligence.md). Verify tool findings against source; use direct search when unavailable. Do not install or index automatically.
- Use Context-mode for large tool outputs and Context7 for version-sensitive external documentation when available; prefer direct reads for small inputs and verify results against source.

Developer setup: [AI workflow tooling](tooling/ai-workflow.md) (read when configuring tools).
