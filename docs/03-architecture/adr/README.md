# Architecture Decision Records (ADRs)

ADRs capture approved architectural choices, their context, alternatives and consequences. They document decisions, not implementation status.

| ID | Decision | Status |
| --- | --- | --- |
| [0001](0001-backoffice-bff-as-api-gateway.md) | Adopt Spring Cloud Gateway as Backoffice BFF | Accepted |
| [0002](0002-admin-authorization-rbac.md) | Use RBAC with fine-grained permissions for admin APIs | Accepted |
| [0003](0003-media-direct-upload-cloudinary-a1.md) | Select Cloudinary A1 for direct Media upload | Accepted; backend implementation approved |
| [0004](0004-multi-vendor-ownership-foundation.md) | Establish Shop ownership before Shop business capabilities | Accepted; #47 foundation and #49 scoped Media implemented; #48 Owner Workspace/Profile remains deferred |
| [0005](0005-ecommerce-jpa-jooq-persistence.md) | Use JPA and jOOQ together in Ecommerce | Accepted; implementation and compatibility verification pending |

## Conventions

- Use sequential four-digit IDs and descriptive kebab-case filenames.
- Statuses: **Proposed**, **Accepted**, **Superseded**, **Deprecated**.
- Prefer a new ADR that explicitly supersedes an accepted decision over silently rewriting its substance.
- Record implementation issues separately; an accepted ADR does not mean the feature exists.
