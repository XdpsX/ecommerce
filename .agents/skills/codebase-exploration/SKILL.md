---
name: codebase-exploration
description: Investigate an unfamiliar Ecommerce code path, module, symbol or dependency chain for debugging, dependency discovery or impact assessment with source-backed evidence. Read-only; optionally use Serena.
---

# Explore the codebase

Follow `AGENTS.md` and relevant application instructions. Consult `tooling/code-intelligence.md` only when using optional code intelligence. For a teaching-oriented explanation, use `code-walkthrough`.

1. Clarify the entry point and question (request, symbol, feature, dependency or suspected impact); identify which repository/application is actually present.
2. Use Serena symbol navigation/references when available to inspect relevant definitions; otherwise use ordinary file search and reading.
3. Trace only the relevant path and confirm each important relationship in source code. Treat reflection, Spring injection, ORM, events and remote API calls as possible static-analysis blind spots.
4. Report investigation findings, affected symbols, boundaries, uncertainty and suggested next investigation. Distinguish observed facts from inferred relationships.

Never edit files, index repositories, install tools, modify MCP settings, create commits or PRs. The skill works without Serena; state limitations and use source-based fallback.

## Artifacts

Explain source-backed paths inline by default; do not write files unless explicitly requested.
