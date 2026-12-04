# Product roadmap

This document describes the agreed product direction, not live implementation status. GitHub Milestones and Projects track delivery progress. P1 authentication/Media foundations and P2 catalog capabilities are present; Shop ownership/isolation is approved P2.5 work before Product implementation. See the [phase plan](milestones/m1-phases.md) and [architecture](../03-architecture/README.md) for implemented versus approved design.

| Milestone | Target outcome |
| --- | --- |
| M0 — Platform Foundation & Repository Bootstrap | Establish monorepo, CI, developer workflow, testing and documentation foundations |
| M1 — Multi-vendor Backoffice Foundation | Deliver Shop ownership/isolation and backend + Backoffice capabilities, initially operating one Shop while verifying at least two-Shop isolation |
| M2 — Storefront & Customer Commerce | Deliver customer-facing journeys and public content delivery on the Shop-aware M1 foundation |
| M3 — Marketplace Expansion | Extend marketplace capabilities when required; foundational Shop ownership and isolation already belong to M1 |
| M4+ | Not defined yet; decide after learning from earlier milestones |

## Scope and delivery principles

- **Multi-vendor from each capability's first implementation:** initially operate one Shop, but model ownership and enforce isolation with at least two Shops in tests. P2.5 establishes this before P3. Do not defer authorization/data boundaries to M3 or introduce speculative marketplace abstractions.
- **Capability-driven, not code-porting:** inventory existing modules in reference repositories to identify business capabilities. Reassess requirements and implementation; do not assume old code, APIs, database models or UI are authoritative.
- **Backend + UI as a working outcome:** M1 includes backend business rules, API, authorization, tests and Backoffice screens—not just frontend pages. M2 adds the complete supported customer-facing flows.
- **Design improvements encouraged:** Backoffice and Storefront may use new UX/UI rather than reproducing legacy screens; Impeccable may be used in the design workflow.
- **Incremental planning:** use the [M1 phase plan](milestones/m1-phases.md) and refine near-term CRs against current implementation and approved decisions. Do not commit to detailed distant schedules prematurely.

## Reference repositories

Legacy Ecommerce backend and Backoffice are a starting point for capability discovery, not a mandatory implementation specification. Identity, Notification and external examples provide optional architectural and engineering ideas. Evaluate each pattern for this project's needs rather than copying it by default. See the repository README for the reference links.
