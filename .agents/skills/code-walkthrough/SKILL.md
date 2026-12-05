---
name: code-walkthrough
description: Explain existing or recently changed Ecommerce code for learning when explicitly requested. Read-only; not an automatic implementation deliverable.
---

# Code walkthrough

Follow `AGENTS.md`. For impact assessment or dependency discovery rather than learning, use `codebase-exploration`. Identify the question and relevant source; inspect actual definitions and callers.

1. Explain the purpose and identify the starting file and symbol.
2. Trace the relevant execution flow in reading order, citing real paths and symbols across application boundaries.
3. Explain responsibilities, design patterns and trade-offs in plain language; distinguish actual behavior from inference.
4. Give one realistic example and point to relevant tests and commands. State uncertainties and verification limits.

Keep the explanation concise; do not dump source or invent behavior. Answer inline by default; write an ignored `.agent-work/implementations/<topic>.md` only when requested. Do not edit application code or perform Git mutations.
