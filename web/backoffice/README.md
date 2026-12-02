# Backoffice

React/TypeScript/Vite admin app with a protected Dashboard and Category management screens, responsive shell, English/Vietnamese JSON namespaces and development-only TanStack tools. Browser authentication uses the [Backoffice BFF](../../services/backoffice-bff/README.md), following ADR-0001. No business metrics are implemented.

## Local development

Use Node 24 and pnpm 12.9.1 (package.json/CI). From `web/backoffice`:

```sh
corepack pnpm install --frozen-lockfile
corepack pnpm dev
```

If the machine's Corepack cache is broken, the equivalent project-scoped fallback is `npm exec --yes --package=pnpm@12.9.1 -- pnpm <command>`, without changing the global toolchain.

Vite serves `http://localhost:3000` and proxies `/bff`, `/oauth2`, `/login/oauth2` and `/api` to BFF `http://localhost:8081` (`BFF_UPSTREAM` may override the dev target). Keep the browser origin/callback on localhost:3000. Start Identity and BFF using the [BFF setup guide](../../services/backoffice-bff/README.md); Identity needs PostgreSQL, signing keys, a provisioned administrator and a registered confidential client; BFF needs Redis and the matching client secret. Do not put secrets in VITE variables. A missing backend shows a retryable session-unavailable page; it does not simulate login.

## Browser behavior and ownership

`app/config` holds configuration, `app/providers/AppProvider` composes Query, feature Session and Router providers, `app/router` registers routes, `app/guards` contains RequireAuth/RequireGuest, and `app/layout/components` owns header/navigation/language controls. QueryClient/router instances are stable for each provider lifetime.

Category screens compose feature components in `features/categories/components`; form drafts and request-body transformations live in `features/categories/model`. `features/categories/api` owns query options, keys and cache invalidation, including parent search coordinated by `hooks/useCategoryParentSearch`. The Category image field belongs to Categories and consumes upload/download capabilities through `features/media/index.ts`. Session recovery UI belongs to Auth and is exposed with `useSession` through `features/auth/index.ts`; the browser navigation confirmation registry lives in `shared/lib/navigationGuard.ts` for use by both Auth and Categories.

Reusable form presentation lives in `shared/components/forms`: `FieldLabel` composes native labels and required markers with localized `FieldHelp`; `SearchInput` forwards ordinary native input props; `SelectField` and `SearchableSelect` wrap Base UI without owning feature filtering or requests. Shared components receive copy and state from their callers and do not import feature APIs, models or locale namespaces. Category filters, Status, Visibility, structure projection and Move destination use `SelectField`, with popups portalled into their dialog when applicable. `CategoryParentPicker` keeps breadcrumb/depth rules and its query hook under Categories while composing `SearchableSelect`; its popup is bounded by 20rem or available viewport height, scrolls options independently and keeps Load more inside the popup. The list search uses `SearchInput`.

Successful category mutations use the app-level Sonner toaster at the top right, with a close button and a five-second duration. Notifications are cleared when the session identity changes.

The Dashboard `/` requires an authenticated BFF session; `/login` is guest-only. `/categories` provides filtered, sorted, paginated Category management, while `/categories/structure` has All and Effectively visible projections and a draft-based View/Edit/Save/Cancel hierarchy workflow. Save sends one changed-only batch; hidden categories remain in the server-owned complete hierarchy. Deletes keep their separate confirmation and concurrency check. Loading and unavailable states hide protected content without prematurely redirecting to login. Sign-in navigates to Identity through the BFF using the selected `ui_locales=en|vi`; Identity uses that hint for its localized login page. The frontend never handles passwords or OAuth tokens. Return paths are validated on both browser/server boundaries, and generated login links omit the default `returnTo=/` while preserving safe non-default paths. Session queries revalidate on focus/entry, and downstream 401 requests session reconciliation; permission 403 does not log the user out. CSRF is fetched before unsafe requests, which are never automatically replayed. Request cancellation and a session generation prevent old responses/errors repopulating a later identity's cache.

The authenticated shell uses a collapsible desktop sidebar and a mobile navigation drawer with one expandable Categories group and nested List/Structure links. The sidebar preference is stored locally and contains no identity data. The account menu prefers the authorized display name, then username, then a translated generic label; it never displays the UUID subject. Logout first honors pending Category edits, fetches CSRF, clears identity-sensitive browser state, then submits a native form through the BFF. The BFF and current browser Identity SSO session are ended before the browser returns to Login. This is not global logout: already-issued service JWTs remain valid until expiry under resource-server policy. The BFF refreshes rotating Identity refresh tokens server-side within a 30-second window before session validation or TokenRelay; refresh credentials never enter browser code. Redis coordinates refresh by session and token generation. The 30-minute idle session limit is not extended by refresh, and no heartbeat runs.

Category create/edit is a viewport-bounded side dialog with an independently scrolling form and persistent actions. Unsaved fields, active image work and recoverable image verification share an accessible discard confirmation for close, SPA/history navigation and logout; canceled exits preserve the draft and its upload intent. The parent picker searches full category breadcrumbs. Category list filters are drafts until Search/Enter applies them; Name and Updated at headers control supported server-side sorting. Category image previews use private, expiring Media URLs with bounded thumbnail/preview profiles; list images load lazily and failures remain isolated to their row. Audit names use the signed-in user current verified display name only when its subject matches the actor; other actors appear as Unknown because historical names are not stored. Direct upload is offered without a frontend feature flag after explicit file selection. Media backend controls remain authoritative, and upload failure does not block Category metadata or trigger multipart fallback/deletion.

Brand `/brands` provides URL-backed search, status/visibility filters, server pagination and name/updated sorting. Status and visibility remain independent; only Active + Public is eligible for storefront display. Create may leave the slug blank for backend generation; edit requires a valid explicit slug. Updates replace all editable metadata and use optimistic versions: a conflict displays original/latest/draft values and requires an explicit latest-version resubmission. Logo KEEP preserves the latest logo, while SET and REMOVE are explicit intents. Uncertain writes are never replayed automatically. Brand and Category use shared Media image presentation components; Brand uses contain rendering for logos and Category keeps cover rendering. Brand copy lives in `features/brands/locales/{en,vi}.json`; Media receives caller-owned copy and does not depend on Brand or Category rules.

Shared translations live in `src/shared/locales/{en,vi}/common.json`; features own namespaces under `features/{feature}/locales/{en,vi}.json`. `app/i18n.ts` composes namespaces, persists `backoffice.language`, falls back to English and updates `html.lang`. Error codes remain machine-readable. Devtools run only in development, excluding test mode.

## UI primitives and visual tokens

Category List and Brand List use `shared/components/tables/DataTable`, backed by TanStack Table v9. Features provide column content, localized labels and URL navigation callbacks. Sorting and pagination are controlled from the URL with manual server processing; the table renders the received page without sorting or slicing it again. The shared renderer owns semantic headers, sort controls, busy state and pagination; loading, error and empty states remain feature-owned. Category Structure retains its hierarchy-specific renderer.

Backoffice uses the checked-in shadcn Base UI primitives in `src/shared/components/ui` for buttons, language selection, alerts and the mobile navigation sheet. `src/index.css` owns the light semantic theme and is the reference for background, text, primary green, borders, focus ring and radius. Identity keeps its independent Thymeleaf/CSS rendering; its small matching token set and self-hosted Geist font assets live under `services/identity/src/main/resources/static/login-assets`. Keep these values aligned when either surface changes; Identity does not depend on the Backoffice build. See the [Identity login asset notes](../../services/identity/README.md#login-presentation).

## Contract and verification

The checked-in [browser OpenAPI](../../contracts/openapi/backoffice-bff.yaml) is the source for Orval; local shared Problem, Ecommerce and Media schemas define the composed browser contract, including Brand list/detail/create/update/delete and slug suggestion operations. The BFF forwards `/api/ecommerce/**` through its existing TokenRelay route. `generate:api` requires no running backend and formats its output deterministically under `src/shared/api/generated`. Do not hand-edit generated files or substitute a live OpenAPI URL. The shared Axios mutator owns same-origin credentials, CSRF, cancellation and REST error normalization; auth owns session transitions/cache isolation. Vite reads the repository root `.env` and exposes only `VITE_` values to browser code. Direct image upload remains upload-only; the user sees a localized recoverable result after selecting a file, while Media backend controls and release gates determine availability. It adds no asset library, multipart fallback or automatic Media deletion.

The browser contract also includes the additive Variant Option/value API, generated from the checked-in BFF and Ecommerce specifications. This issue adds no Variant Option screens.

Run from `web/backoffice`:

| Command                      | Purpose                                                   |
| ---------------------------- | --------------------------------------------------------- |
| `corepack pnpm generate:api` | Generate typed client/hooks; repeat and inspect for drift |
| `corepack pnpm format:check` | Check Prettier formatting                                 |
| `corepack pnpm lint`         | ESLint                                                    |
| `corepack pnpm test`         | Vitest/RTL/MSW session, guards, i18n and API boundaries   |
| `corepack pnpm build`        | TypeScript and Vite production bundle                     |

Ordinary FE integration tests mock HTTP and require no backend. BFF Maven IT verifies actual Identity, Redis persistence/restart, CSRF, JWT relay/security, expiry and the current-browser logout callback separately. Actual browser verification covers native form navigation, callback/proxy/cookies, protected navigation and another-account login; report this separately from mocked tests. Formal E2E suites belong in the separate E2E repository. `test:e2e` is legacy scaffolding, not evidence of an integrated suite; `mock` does not enable mock authentication. CI also regenerates the browser client and checks drift.
