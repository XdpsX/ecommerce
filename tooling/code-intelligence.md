# Code intelligence: Serena

Serena is an **optional local developer tool**, not an application build/runtime dependency. Ecommerce skills remain usable without it. This guide is for Codex on a developer workstation; check upstream documentation for version-specific CLI changes.

## Responsibilities

- **Serena**: language-server-based symbol discovery, references and targeted editing. Language servers may need separate runtimes and initialization time.
- **Development workflow and repository skills**: Superpowers, `architecture-review`, `codebase-exploration` and `code-walkthrough` may use code intelligence when available.

## Prerequisites

Install Git and Codex. For Serena, install `uv`/`uvx` (and a compatible Python runtime). Verify versions against the upstream README rather than relying on an unpinned global installation.

## Serena: connect to Codex

If you already installed the Serena CLI, use its supported setup command:

```powershell
serena setup codex
```

Alternatively, with `uvx` available, register the server without a separately installed `serena` executable:

```powershell
codex mcp add serena -- uvx -p 3.13 --from git+https://github.com/oraios/serena serena start-mcp-server --project-from-cwd --context codex
```

Use one method and confirm the command against the current Serena README. Check `codex mcp list`, restart Codex, then ask it to activate the current project and find a known symbol without editing. Start Codex from the intended repository root so `--project-from-cwd` points to the correct project. Java/TypeScript language-server availability may affect results.

## Suggested smoke test

1. Confirm `codex mcp list` includes Serena and that Codex can actually call its tools.
2. Ask `$codebase-exploration` to trace one existing Java symbol and one TypeScript symbol and cite source files.
3. Ask for a read-only impact assessment of a hypothetical change, **without modifying files**.
4. Compare symbol and reference results to actual source, including remote/API boundaries. Check `git status --short` for unexpected generated files.

## Troubleshooting and collaboration

- Missing MCP tools: restart Codex, check server launch commands and `codex mcp list`; inspect server logs.
- Missing symbols: verify project root and language-server readiness.
- A teammate who clones Ecommerce does **not** automatically receive local MCP installations or caches. They can follow this guide, or work with source-search fallbacks. Do not commit machine-specific paths, secrets, caches or personal Codex configuration.

Official docs: [Serena](https://github.com/oraios/serena) · [Codex MCP](https://developers.openai.com/codex/mcp)

## Ecommerce project configuration

The tracked `.serena/project.yml` enables Java and TypeScript with LSP and the repository root as workspace. Keep local overrides in ignored `.serena/project.local.yml`. Do not commit caches or global settings. Existing local project files may need to be backed up and reconciled before pulling this configuration. A 60-second Codex MCP startup timeout is a suggested local setting, not proof of language-server readiness.

## Memory policy

Git is the durable shared knowledge store: engineering rules, ADRs, contracts and approved specs/plans remain canonical. Serena memories are local by default. Only explicitly reviewed, portable navigation notes under `.serena/memories/shared/` may be committed with approval. Keep notes short, source-linked and free of secrets, machine paths, session transcripts and duplicated business rules. Do not automatically publish onboarding output or session summaries. Verify memory against current source and remove stale notes when relevant. No separate memory service is required initially.

See [Serena project workflow](https://oraios.github.io/serena/02-usage/040_workflow.html) and [memory documentation](https://github.com/oraios/serena/blob/main/docs/02-usage/045_memories.md).
