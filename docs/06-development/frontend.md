# Backoffice frontend conventions

These conventions describe approved implementation targets, not claims that every existing screen follows them. Use the application-scoped [Backoffice PRODUCT](../../web/backoffice/PRODUCT.md) and [DESIGN](../../web/backoffice/DESIGN.md) for product boundaries and visual decisions; the approved prototype remains the visual reference. Identity remains a separate Thymeleaf application with service-owned assets and its own PRODUCT/DESIGN records.

## State ownership

| State                                             | Default owner                                                              |
| ------------------------------------------------- | -------------------------------------------------------------------------- |
| Server records, request state and mutations       | TanStack Query through the owning feature API                              |
| Bookmarkable filters, sort and pagination         | Validated TanStack Router URL state                                        |
| Business form values, validation and submit state | React Hook Form with Zod where useful                                      |
| Draft versus applied search/filter values         | Feature interaction state, with applied values in the URL when appropriate |
| Dialogs, expanded rows and temporary interaction  | Local component state or a focused feature hook                            |
| Truly application-wide client state               | A narrow provider/store only when actual consumers need it                 |

Do not mirror query results into global or effect-managed state. Make draft initialization, reset and stale-version behavior explicit. Query keys include every input that changes results. Clear or partition identity-sensitive data on session changes; include Shop/workspace context where relevant and fence drafts, mutations, uploads, callbacks, notifications and recovery from late work after a Shop switch.

## Features, API and shared UI

- Keep screens and business behavior under the owning feature. `app` composes providers, router and shell. Feature pages compose UI and data; extract hooks for coherent workflows or real reuse, not to rename a library call.
- Route state validates incoming URL values. Keep search, sort and pagination behavior consistent with draft/applied distinctions, browser navigation and cancellation semantics.
- Use the generated Orval client and shared API transport for network calls, CSRF and common error handling. Never hand-edit generated files or wrap every generated method without a feature need.
- Reuse existing shared atoms for business-independent behavior. Keep category, Brand, Shop, permission and other feature policy in the owning feature. Add a focused wrapper only when it contributes meaningful composition or behavior; do not create a generic CRUD/editor framework.
- Keep imports acyclic. One feature's private query keys, mutation rules and components are not another feature's shared API.

## Forms, sessions and access

- Keep client validation useful for the user while the server remains authoritative for validation, authorization and ownership. A permission to access a feature does not authorize an arbitrary Shop/resource ID.
- Preserve dirty drafts, dirty-navigation cancellation, conflict comparison, uncertain-write recovery and real upload/recovery states. Do not interpret client cancellation as server rollback.
- Browser code must not own OAuth access/refresh tokens. Follow the existing BFF session and CSRF boundary; coordinate any authentication or login-flow changes as one separately reviewed cross-service slice.

## Visual and accessibility handoff

- Use the approved application tokens and existing accessible control behavior. The approved theme choices are explicit Light and Dark; System mode is not part of the target. Identity keeps its own presentation and assets. Global function search remains a disabled future preview.
- Prototype coverage is limited to the shell, Brand list/editor and Identity login/error. Review missing feature compositions before their implementation; do not infer workflows or UI from the prototype.
- Preserve keyboard focus and announce result changes where needed. Review field/control boundaries, contrast, mobile sheet semantics, native zoom/text resize and assistive-technology behavior in the owning feature slice. Prototype approval is not an accessibility or security certification.

See [code organization](code-organization.md) for package boundaries, [testing strategy](testing.md) for FE test placement and [engineering conventions](conventions.md) for reuse review.
