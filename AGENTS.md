# Agent instructions

- Work within approved scope; preserve unrelated changes. Planning, exploration, review and audits are read-only unless edits are authorized.
- Never create or switch branches, create worktrees, commit, push, create issues or open PRs without explicit authorization. Skills do not grant permission.
- Preserve security, data ownership, compatibility and observable behavior unless an approved change requires otherwise. Do not invent business rules.
- Use the smallest applicable workflow; follow applicable plugin instructions without expanding scope. Use Superpowers for development, Ponytail for simplicity and Impeccable for UI/UX. Do not modify third-party skills or hooks without approval.
- Use repository-local skills for issue/PR creation, architecture review, codebase exploration, documentation, manual QA and optional code walkthroughs.
- Read relevant context only: [engineering conventions](docs/06-development/conventions.md), [code organization](docs/06-development/code-organization.md), [testing](docs/06-development/testing.md), [delivery workflow](docs/06-development/workflow.md), affected application instructions and relevant contracts/ADRs.
- Verify changes proportionately; report actual checks, skipped checks, deviations and risks. Keep temporary artifacts in ignored `.agent-work/` or inline; do not commit them.
- Optional code intelligence: [tooling guide](tooling/code-intelligence.md). Verify tool findings against source; use direct search when unavailable. Do not install or index automatically.

Developer setup: [AI workflow tooling](tooling/ai-workflow.md) (read when configuring tools).
