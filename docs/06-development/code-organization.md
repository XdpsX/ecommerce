# Code organization

This is the default organization for new backend and frontend code and scoped refactors. It defines responsibility and dependency boundaries while allowing each feature to choose an appropriate internal structure. Existing packages may not yet follow it; adoption does not authorize a bulk refactor.

## Approach and scope

Use feature-first organization with pragmatic layers. The default for Ecommerce business features is `Controller → concrete Service → Repository`; use Spring Data repositories directly and add jOOQ query or mutation repositories where the use case needs them. Choose packages and classes for distinct responsibilities, not uniformity. Existing code may not yet follow the target; this convention does not authorize bulk migration.

Use selective hexagonal boundaries for integrations and collaborations that need an explicit contract, such as remote providers, cross-feature operations or replaceable infrastructure. Do not add a port, service interface/implementation pair, domain layer or adapter wrapper for every feature. A JPA entity may model the domain where that is suitable. Keep service ownership, approved architecture decisions and acyclic feature dependencies.

Organize the frontend by feature with a small application composition layer and shared foundations. Follow the [testing strategy](testing.md) for test placement and naming.

## Backend feature structure

```text
com.ecommerce.<service>/
├── <Service>Application.java
├── config/                     # Spring composition and service properties
├── shared/                     # Service-wide technical responsibilities, when needed
└── <feature>/
    ├── controller/             # HTTP boundary
    ├── service/                # Use-case orchestration and transactions
    ├── repository/             # JPA/JDBC/jOOQ persistence as needed
    ├── entity/                 # Persistence/domain entities as appropriate
    ├── dto/                    # External request/response and feature contracts
    └── exception/              # Feature-owned errors, when needed
```

The tree is illustrative. A small capability may use fewer packages; an integration-heavy or technically specialized capability may use different names. Create a package or class only for a distinct responsibility. Keep REST request/response DTOs separate from persistence entities and do not serialize entities as API contracts.

| Responsibility | Default owner |
| --- | --- |
| HTTP input/output and validation | Feature controller and transport DTOs |
| Business orchestration and transaction boundary | Concrete feature service |
| Persistence and queries | Feature repository; select JPA, JDBC or jOOQ per the approved persistence rules |
| Cross-feature or remote collaboration | Explicit application contract/port only when the boundary needs one |
| Spring configuration and wiring | Service-root `config` |
| Service-wide technical behavior | Service-local `shared`, grouped by responsibility |

Brand uses one immutable application input per mutation (`BrandCreateRequest`/`BrandUpdateRequest`) directly at the HTTP boundary, with normalization and constraints declared once. Separate HTTP and application input types only when their responsibilities differ; never expose persistence entities as transport contracts. Its jOOQ query repository consumes `BrandListQuery` and returns Spring Data `Page<BrandData>`; no extra filter/page records are needed.

## Backend dependency rules

- Keep capability-owned code within its service feature. Features may depend on their own repositories through the service layer.
- Keep feature dependencies acyclic. Cross-feature consumers use an intentional application contract/facade or use case; do not write another feature's tables through arbitrary repositories. Coordinate required same-service transactions explicitly. Across services, use approved HTTP/event contracts, never shared-table access.
- Keep interfaces with the responsibility that needs an explicit boundary. Use ports for meaningful integrations or collaboration; do not create matching interfaces for every use case, helper or DTO.
- Keep persistence details behind repositories. A simple read may use a direct query repository without inventing an aggregate; a transport controller still calls its service rather than a concrete persistence adapter.
- JPA entities may also express domain behavior when that remains clear. Split domain and persistence models only when their responsibilities or lifecycle differ enough to justify the mapping.
- Keep `shared` internal to one deployed service. It may contain actual service-wide technical responsibilities, but not a generic `common`/ `utils` dumping ground, feature workflows or cross-service runtime library.
- Treat `config` as the composition boundary: it may wire concrete services, repositories and integrations, but should not own business decisions or executable request behavior.
## Backend subpackages and flexibility

Split a package when it contains distinct responsibilities or navigation and ownership become unclear, rather than at an arbitrary file count. Choose names that explain those responsibilities.

Group related exceptions under the owning layer's `exception` package, such as `admin/application/exception`, rather than mixing a family of error classes with use cases. Domain errors stay with their domain owner. Service-wide HTTP error advice and serialization belong in `shared/error`; feature-specific transport handling stays with its adapter. Global advice may import the application/domain exception types it maps, but must not execute business use cases or persistence writes. Keep feature-owned error codes and policies with their feature. A service-local shared exception may carry a typed error contract and category when mechanics are identical; preserve typed recovery/retry decisions. Keep distinct exception types when callers need their semantics; an exception carrying only a free-form message is not a reliable error contract.

For example, a feature may need `adapter/persistence` and `adapter/oauth2`, or `adapter/web` and `adapter/cli`. Another feature may have only a use case and one adapter. They need not have identical trees. Avoid generic packages such as `common`, `utils` or `server` becoming a default destination for unrelated code.

Technical capabilities such as an OAuth2 server need not invent a business domain layer. Framework-specific filters, providers and persistence integrations can be grouped by protocol responsibility under `adapter/oauth2`. Keep their technical dependencies explicit and expose only the collaboration needed by business use cases. Keep package-private collaborators together where that preserves encapsulation.

Simple persistence-backed reads may use a JDBC query adapter without introducing a domain aggregate or a command-style service. Keep SQL in `adapter/persistence`; when a read crosses the application boundary, expose an application-owned query contract and result model. A transport controller should not depend on a concrete JDBC implementation.

Reuse code within its owning feature first. Use service-local `shared` for actual service-wide technical responsibilities; it need not have multiple feature callers when it protects the entire HTTP boundary. Do not create empty `shared/security` or `shared/error` packages, a generic `shared/utils` bucket, or a shared library merely because multiple services use the same technology. A CLI, scheduler or message consumer does not reuse HTTP filters/error writers; extract a transport-neutral policy only when actual consumers need it.

This target replaces the earlier root `adapter/web` placement for service-wide components. Ecommerce uses `shared/model` for shared ACTIVE/INACTIVE Status and PUBLIC/PRIVATE Visibility (Shop retains its distinct PENDING/ACTIVE lifecycle), `shared/error` for API problems, common BAD_REQUEST/VALIDATION_FAILED codes and its typed business-exception contract, `shared/text` for text/slug mechanics (feature policies retain limits and collision rules), `shared/web` for the page and slug response DTOs, and `shared/security` for JWT actor extraction; these technical types do not own feature policy or persistence. Its `/api/**` no-store response policy is configured once with Spring MVC's cache interceptor in `config/ApiWebConfiguration`. Security failures retain their existing error-writer protection. Feature-owned HTTP adapters remain under their feature; backend subpackages remain adaptive.

## Frontend organization

Organize React applications by feature, with a small application composition layer and explicitly shared foundations. This is a pragmatic feature-based structure, not a requirement to adopt a full Feature-Sliced Design framework or backend-style domain/application layers.

The current [Backoffice](../../web/backoffice/README.md) is a React/TypeScript/Vite application with an authenticated shell, session flows, registered routes and Category management screens. Its Orval-generated client follows the checked-in BFF OpenAPI contract, while the shared API transport handles same-origin requests, CSRF and common error normalization. The following tree describes the current organization and a convention for extending it; it does not authorize unrelated dependency additions.

```text
src/
├── main.tsx
├── app/                       # Providers, router setup, application shell
│   └── router/                # Route registration and route-level adapters
├── features/
│   └── categories/
│       ├── pages/             # Screen composition
│       ├── components/        # Feature UI and feature-specific wrappers
│       ├── api/               # Requests, query keys/options and mutations
│       ├── hooks/             # React workflows with a coherent responsibility
│       └── model/             # Feature types, schemas, pure transformations
├── shared/
│   ├── components/
│   │   ├── ui/                # shadcn/Base UI primitives
│   │   └── forms/             # Reusable labels, help and search/select UI
│   ├── api/                   # HTTP transport, common errors, generated client
│   └── lib/                   # Small, genuinely shared technical helpers
└── test/                      # Shared test setup, fixtures and MSW support
```

Create only the folders needed. A small feature may begin with a page and an API file; it need not have every subfolder. A complex screen may colocate its private components, hooks and schemas under `pages/<screen>/`. Move them to feature-level folders only when other screens need them. Feature utilities can live in `model` or a purposefully named subfolder; do not create competing `model`, `types`, `schemas` and `utils` folders without a useful distinction.

### Responsibilities and imports

- `app` owns provider composition, application layout, router initialization and application-wide workflows. `app/router` owns route registration, search/parameter validation, loaders and navigation/access adapters. Keep route files small by delegating screen behavior to features. Router-required filenames and generated route trees follow the selected router's conventions.
- Feature pages compose data, interactions and UI. Components may use feature hooks when they own that interaction; a universal split into container and presentational components is not required. Keep transport details and unrelated workflows out of rendering code.
- `api` owns the feature's server-data access, query keys and cache update/invalidation policy. `hooks` owns React-dependent interaction or workflow logic. `model` owns types, validation and transformations that can run without React or browser APIs. A simple page can call a query directly; extract a hook when it provides meaningful reuse or a coherent workflow, not merely to rename a library call.
- Shared components under `shared/components/ui` and `shared/components/forms` own business-independent presentation and interaction only. They must not import features, application composition, route definitions, generated feature types or feature-specific locale keys. A component containing category, order or permission-specific business decisions belongs to the owning feature, even if several of its screens use it.
- Features may use `shared` and their own files. Composition code may combine features. When one feature needs another, expose a small intentional entry point, such as exported query options, a lookup component or a model type; avoid deep imports into its private implementation and keep dependencies acyclic. Public entry files are useful at these boundaries, not mandatory barrel files in every folder.
- Keep router coupling at the page/route boundary. Prefer passing validated search values and navigation callbacks into reusable components. Framework-required typed route references may remain in route adapters; they must not spread into shared UI or pure models.
- Put cross-feature cache coordination in a composition workflow or use the owning feature's exported query keys/invalidation function. Do not reproduce another feature's private query-key arrays or mutation rules.

### State and API boundaries

| State or concern | Default owner |
| --- | --- |
| Remote records and request status | TanStack Query cache, through the owning feature's API functions/options |
| Bookmarkable filters, sort, pagination and selection | Validated URL search/path state when appropriate |
| Form values, draft validation and submission feedback | Local form state; use React Hook Form/Zod where useful |
| Dialog visibility, hover/expanded state and temporary interaction | Local component state or a focused hook |
| Truly application-wide client state | A narrowly scoped provider/store when actual consumers justify it |

Do not copy query results into a global store or effect-managed state merely to render them. An editable draft is a legitimate separate state: define when it initializes, resets and handles stale server versions. Derive values when practical rather than synchronizing duplicate state through effects.

Use the shared HTTP transport for base URLs, credentials/CSRF integration and common error normalization. Feature code owns endpoint semantics and maps API data to UI models when needed. Keep generated clients/types in a clearly marked generated directory; do not hand-edit them or introduce wrappers that only duplicate every generated method. Query options, result mapping and stable feature contracts are valid reasons for an adapter. Generated code must not import feature or UI code.

Query keys must include the inputs that distinguish results. Clear or partition identity-sensitive caches when the session changes, and prevent late responses from restoring data from a previous session. For approved Shop-scoped capabilities, also include Shop/workspace context and fence drafts, pending mutations, uploads, callbacks, toasts and recovery on same-principal Shop switching. A canceled dirty-navigation exit preserves the current draft; a confirmed exit detaches old work without implying a server rollback. See [Workspace isolation](../03-architecture/ecommerce-shop.md#workspace-and-state-isolation); this requirement is implemented with its owning capability, not a generic tenancy framework.

Loading, empty, error, forbidden and mutation-pending behavior belongs with the feature interaction that owns it. Client-side access checks support navigation and presentation; backend authorization remains authoritative. Follow [ADR-0001](../03-architecture/adr/0001-backoffice-bff-as-api-gateway.md): browser code must not own OAuth access/refresh-token storage or rotation. The implemented BFF and shared HTTP transport own session/CSRF integration; folder organization itself does not implement those behaviors.

### Growth, tests and supporting files

Split a large page or hook along independently understandable responsibilities, such as query orchestration, an editor form, upload lifecycle or tree interaction. Moving every state variable and handler into one `usePage` hook does not itself improve the separation. File length is a signal to inspect responsibility, not a fixed limit. Avoid both monolithic workflow hooks and one-line wrappers around every library operation.

Keep styles, feature assets and translation namespaces near their owner where tooling permits. Central i18n registration and design tokens can remain application/shared foundations. Do not duplicate primitives or create a cross-application UI package until real consumers and stable semantics justify sharing.

Colocate `*.test.ts(x)` with the page, component, hook or model being tested. Reserve `src/test` for shared setup, factories, render helpers and MSW support, as specified by the [testing strategy](testing.md). Feature-local mock fixtures can stay near their tests; production feature code must not import test support. An explicit development mock bootstrap may compose those fixtures without coupling production behavior to them.

### Reference lessons

The following existing implementations were inspected as examples, not adopted as templates. Links pin the inspected revisions; these observations are limited to the cited code and do not constitute a full repository review.

| Reference | Lesson for this convention |
| --- | --- |
| [Ecommerce Backoffice brand page](https://github.com/XdpsX/ecommerce-backoffice/blob/454110beb0c1ae7d1d2a2847bc7c672ff9424e04/src/features/brands/pages/brands-page.tsx) and [API adapter](https://github.com/XdpsX/ecommerce-backoffice/blob/454110beb0c1ae7d1d2a2847bc7c672ff9424e04/src/features/brands/api/brands.api.ts) | Feature ownership and API/query keys are useful starting points. Keep route coupling at the page boundary and make cache ownership explicit. |
| [Ecommerce Backoffice category structure page](https://github.com/XdpsX/ecommerce-backoffice/blob/454110beb0c1ae7d1d2a2847bc7c672ff9424e04/src/features/categories/pages/category-structure-page.tsx) | A feature folder alone does not separate URL synchronization, tree interaction, edit state and rendering. Review those responsibilities as the screen grows. |
| [Procureflow detail hook](https://github.com/XdpsX/legacy-procureflow/blob/5ad86549768ea4a872b82c48bc6f936f1f7bd503/apps/web/src/features/procurement/pages/hooks/useProcurementDetailPage.ts) | Screen-local organization is useful, but placing quotation editing, vendor selection and operation/session guards into one hook still needs responsibility review. |
| [Procureflow query hooks](https://github.com/XdpsX/legacy-procureflow/blob/5ad86549768ea4a872b82c48bc6f936f1f7bd503/apps/web/src/features/procurement/hooks/useProcurementQueries.ts) | Session-aware cache handling is relevant; direct imports of auth internals and hardcoded receiving query keys demonstrate why cross-feature contracts should be explicit. |

## Adoption and exceptions

Use the relevant backend or frontend structure by default for new features. For existing code, agree on the affected scope and migrate incrementally. Backend package moves must preserve observable contracts, component scanning, bean conditions, transaction proxies and any reflection or serialization references to class names. Frontend moves must preserve route discovery/code generation, aliases, lazy-loading boundaries, public exports and test/mock discovery. Review imports and visibility, and keep tests aligned with the resulting structure.

An alternative structure is acceptable when it fits the capability better. Explain the affected boundary, reason, dependency direction and trade-off in the CR plan or PR. Routine choices inside a package do not require an ADR or separate approval. Changes to service ownership, architectural dependencies or transaction/consistency guarantees need architecture review and the normal scope approval; a folder reorganization does not authorize those changes.

Reviewers should verify responsibility placement and dependency direction, not just directory names. Use targeted dependency tests when they protect an important boundary; no additional architecture tooling is required by this guide.

Record reusable exceptions in the relevant application documentation. Keep temporary migration plans in the locations defined by the [CR workflow](workflow.md).
