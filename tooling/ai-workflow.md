# AI workflow tooling

Developer workstation setup; not required reading for every task.

## Codex plugins

Install Superpowers, Ponytail and Impeccable through the Codex plugin marketplace using their official publishers. Restart Codex and inspect installed plugins and any requested hook permissions. Trust only reviewed hooks from the intended publisher. Follow upstream installation instructions for the installed Codex version.

- [Superpowers](https://github.com/obra/superpowers): development workflow, planning, debugging, review and verification. Follow the installed skills' gates, tracked specs/plans and worktree consent. Prefer inline execution when offered.
- [Ponytail](https://github.com/DietrichGebert/ponytail): simplicity and reuse; prefer maintainability over minimizing lines of code. Do not sacrifice required domain, security, transaction or service boundaries. Use the normal mode unless the user requests a more aggressive mode; check the installed plugin for supported modes.
- [Impeccable](https://impeccable.style/): UI/UX design and critique. Keep project design context in Git; initialize it when design work begins. Do not duplicate plugin skills or hooks in the repository.

Install on each workstation. Keep repository-specific skills in `.agents/skills/` and project rules in `AGENTS.md` and linked documentation. Do not commit plugin caches, machine-specific settings or temporary artifacts other than tracked Superpowers specs and plans. If a plugin is unavailable, use direct source inspection and the repository's delivery and verification rules; disclose the limitation.

See [delivery workflow](../docs/06-development/workflow.md) for risk-proportionate development and [code intelligence](code-intelligence.md) for optional MCP tooling.

## Optional context tooling

### Context-mode

Use the local plugin to reduce large tool outputs (build logs, test reports and broad searches). Keep ordinary small source reads and Serena symbol navigation when sufficient. Preserve actual errors and verification evidence; do not treat compressed output as proof of success. Local session databases are not shared project memory.

Install using the [official Codex guide](https://github.com/mksglu/context-mode/blob/main/docs/install/codex.md). Current v2 guidance requires Node 24.15+ and Git for Windows:

```powershell
codex plugin marketplace add mksglu/context-mode
codex plugin add context-mode@context-mode
npm i -g context-mode
context-mode setup --agents codex
context-mode doctor --agents codex
```

Review hook permissions and setup changes before approval. Use one installation route; do not add a duplicate MCP or copy hooks into the repository. Restart Codex. Verify hook behavior alongside existing plugins and retain a direct-tool fallback. Windows shell tools use Git Bash; check command semantics before execution.

### Context7

Use for version-sensitive external library APIs and configuration, not internal business rules. Prefer official documentation and verify the requested library version against project dependencies. Do not send secrets or private source to the hosted documentation service.

```powershell
codex plugin marketplace add upstash/context7
codex plugin add context7@context7-marketplace
```

Complete OAuth login and start a new Codex thread. Do not register a second MCP server for the same plugin. See the [official Codex guide](https://github.com/upstash/context7/blob/master/docs/clients/codex.mdx).

### Verification

Check local installation and permissions, then verify a Java and TypeScript symbol lookup, a large-output command through Context-mode and a version-specific documentation lookup through Context7. Report actual outcomes and skipped checks. No token-saving target or runtime success is assumed. No additional hosted memory service is required; see [memory policy](code-intelligence.md#memory-policy).

## Optional SonarQube MCP

Follow the [SonarQube workstation setup guide](sonarqube-setup.md#6-optional-codex-mcp-after-first-scan) for read-only findings access. Do not run full scans automatically or modify finding status.
