# AI workflow tooling

Developer workstation setup; not required reading for every task.

## Codex plugins

Install Superpowers, Ponytail and Impeccable through the Codex plugin marketplace using their official publishers. Restart Codex and inspect installed plugins and any requested hook permissions. Trust only reviewed hooks from the intended publisher. Follow upstream installation instructions for the installed Codex version.

- [Superpowers](https://github.com/obra/superpowers): development workflow, planning, debugging, review and verification. Prefer sequential execution unless parallel agents are justified.
- [Ponytail](https://github.com/DietrichGebert/ponytail): simplicity and reuse; do not sacrifice required domain, security, transaction or service boundaries.
- [Impeccable](https://impeccable.style/): UI/UX design and critique. Keep project design context in Git; initialize it when design work begins. Do not duplicate plugin skills or hooks in the repository.

Install on each workstation. Keep repository-specific skills in `.agents/skills/` and project rules in `AGENTS.md` and linked documentation. Do not commit plugin caches, machine-specific settings or temporary artifacts. If a plugin is unavailable, use direct source inspection and the repository's delivery and verification rules; disclose the limitation.

See [delivery workflow](../docs/06-development/workflow.md) for risk-proportionate development and [code intelligence](code-intelligence.md) for optional MCP tooling.
