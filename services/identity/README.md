# Identity Service

Identity owns administrator credentials, role and permission assignments, OAuth/OIDC authorizations, refresh-token lineage, and security audit records. It serves Authorization Code with PKCE and signs RS256 JWTs. Ecommerce validates those JWTs independently as a resource server. The Backoffice BFF owns the browser session and coordinates refresh-token rotation server-side; OAuth credentials never enter browser code.

## Code organization

Packages follow the [backend code organization convention](../../docs/06-development/code-organization.md): root `config` for composition, service-local `shared/error` for HTTP error handling, and feature-owned implementations below. `GlobalExceptionHandler` and `ApiProblems` live in `shared/error`; administrator business exceptions remain with the admin application and OAuth2 protocol implementations remain with authorization.

Current capability organization:

- `admin/domain` contains account and entitlement models. `admin/application/service` owns management/bootstrap use cases and the `AdministratorDirectory` collaboration facade; `admin/application/port` contains repository, query and revocation abstractions. Related administrator exceptions stay in `admin/application/exception`.
- Administrator HTTP/CLI adapters live in `admin/adapter/web` and `admin/adapter/cli`; JDBC implementations live in `admin/adapter/persistence`. `shared/error/GlobalExceptionHandler` and `ApiProblems` map API and security failures to the shared [HTTP error contract](../../docs/04-contracts/http-errors.md). Advice handles only `/api/**`; OAuth2 errors and browser login redirects retain their protocol behavior.
- `AdministratorDirectory` is the admin-owned collaboration API for authorization: account lookup, credentials, entitlements, audit and account row locks. Lock/audit methods require an existing transaction so authorization operations retain their account-before-family-before-authorization lock order.
- `AccountGrantRevocation` is an application-owned port. Authorization implements it synchronously within the administrator-disable transaction, including rollback if the last-admin invariant rejects the change.
- `authorization/adapter/oauth2` groups framework-specific OAuth2 providers/filters, login, client registration, token claims, grant lifecycle and persistence. These technical adapters use Spring Authorization Server models directly rather than inventing a separate domain layer. `config` owns properties, bean composition, signing keys, authorization-server setup and the separately composed management API decoder/security chain. CLI adapters call the `authorization/application/port/ClientRegistration` contract.
- Package-private OAuth2 providers/filters remain beside their implementation; the narrow `OAuth2Components` factory exposes only framework interfaces needed by root composition. `RegisteredClientConfiguration` remains available when the authorization server is disabled so operator commands can use the JDBC client repository. Tests mirror source packages; `ArchitectureBoundaryTest` checks dependency and table-ownership boundaries without extra architecture tooling.

Package moves do not change endpoint paths, JWT claims, configuration keys, SQL migrations or CLI arguments. REST errors now have a defined Problem Details body; update operations return 404 when the target administrator does not exist. Browser authentication is implemented through the separate [BFF](../backoffice-bff/README.md).

## Shop Owner provisioning and delegation

Identity V10 adds the global `SHOP_OWNER` role and Shop permissions. `SUPER_ADMIN` receives `shop-admin:read` and `shop-admin:write`; `SHOP_OWNER` receives `shop:read` and `shop:write`. Identity never assigns the Owner role automatically. `shop:write` intentionally has no write route in this scope.

Use the existing authorized Administrator APIs to create/select an account and grant `SHOP_OWNER` separately. Role update replaces the full role set: read current roles, preserve them when adding `SHOP_OWNER`, then re-read to verify. Account list/detail reads require both `SCOPE_identity.admin` and `PERM_administrator:read`; provisioning requires the corresponding account and entitlement write permissions. See the [local demo procedure](../../docs/06-development/local-demo-setup.md#2-migrate-identity-and-create-the-named-administrator) and [Shop safeguards](../../docs/03-architecture/ecommerce-shop.md#authorization-and-provisioning).

## Database and migrations

Provision a PostgreSQL database named `identity`; local Compose creates it owned by `POSTGRES_USER`. Set `IDENTITY_DB_URL` (default `jdbc:postgresql://localhost:5432/identity`), `IDENTITY_DB_USERNAME` to `POSTGRES_USER`, and `IDENTITY_DB_PASSWORD` to `POSTGRES_PASSWORD` in the process environment. Flyway uses that account to apply the versioned schema and role/permission catalog; it never seeds administrator credentials. V10 adds `SHOP_OWNER`, its `shop:read|write` permissions, and `shop-admin:read|write` for `SUPER_ADMIN`, preserving existing role/permission grants.

Identity V1 includes the required administrator `display_name` for the resettable local demo baseline. This is an explicitly approved development exception to the immutable-applied-migration convention; existing databases with the previous V1 checksum must be reset using the opt-in procedure in the [local demo guide](../../docs/06-development/local-demo-setup.md#5-reset-a-disposable-local-identity-database-when-v1-changed). Do not use `flyway repair` or roll this V1 rewrite into a shared/persistent deployment.

From the repository root, run `tooling/scripts/codegen-identity.ps1` on Windows (or the equivalent clean plus `IdentityJooqCodegenIT` commands in CI) before building from a clean checkout. This generates service-local jOOQ types from Identity Flyway migrations; then use `./services/identity/mvnw -f services/identity/pom.xml verify` (or `services\identity\mvnw.cmd` on Windows). The integration suite uses Testcontainers and needs Docker. The service CI workflow runs clean codegen before Maven verification and uploads Surefire and Failsafe reports.

The `identity_security_state` singleton serializes bootstrap and privileged administrator mutations. Mutations recheck the actor's enabled state, `SUPER_ADMIN` role and current permission in the database, and roll back if they would remove the last enabled administrator with the required management permissions. Ecommerce independently checks the selected account detail for enabled state and `SHOP_OWNER` before Shop creation and activation.

## Storefront customer registration

Apply V16 and complete administrator bootstrap before opening registration. Bootstrap requires an empty account registry on first use. Run the existing interactive client command once per environment. Use a separate process with these overrides, leaving the Backoffice configuration intact. Replace both example origins with the public Storefront HTTPS origin.

```text
IDENTITY_CLIENT_ID=storefront-bff
IDENTITY_CLIENT_NAME=Storefront
IDENTITY_CLIENT_SCOPES=openid,profile,storefront.api
IDENTITY_CLIENT_REDIRECT_URIS=https://shop.example.com/login/oauth2/code/storefront
IDENTITY_CLIENT_POST_LOGOUT_REDIRECT_URIS=https://shop.example.com/bff/storefront/logout/callback
IDENTITY_REFRESH_GRANT_ENABLED=true
```

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.server-enabled=false --identity.command=register-client
```

Enter the same separate 32–72 UTF-8 byte secret as `STOREFRONT_CLIENT_SECRET` at the prompt. The client uses client secret basic, authorization code with S256 PKCE and rotating refresh tokens. Its access tokens target `storefront-api` with `storefront.api`. Only the `CUSTOMER` role applies. New accounts receive just that role. Existing accounts require authorized provisioning. Disabling an account invalidates refresh grants, while issued access tokens can remain valid for their five-minute lifetime plus resource-server clock skew.

Apply V17 before enabling checkout. It adds `customer-order:create` and `customer-order:read` to the existing `cart:read` and `cart:write` grants for `CUSTOMER`. Existing sessions receive the new permissions on token refresh or sign-in.

From the pending Storefront authorization, `GET /login` offers `GET /register`. The localized form posts `application/x-www-form-urlencoded` to `POST /register` with only `_csrf`, `username`, optional `displayName` and `password`. Username is trimmed and lowercased with Locale.ROOT, nonblank and at most 190 UTF-16 units. Display name is stripped to 1–100 Unicode code points, defaulting to the first 100 username code points when omitted. Passwords are unchanged, at least 12 UTF-16 units and at most 72 UTF-8 bytes. Success returns to normal sign-in with the pending authorization intact. Invalid details or duplicate names return a generic localized error without signing in.

Send a known Content-Length up to 8192 bytes. Unknown or oversized bodies receive 413. Each instance allows four simultaneous registration password hashes and returns 429 immediately when full. Before public deployment enforce ingress rate limits and TLS, review session cookies, signing keys, callback allowlists, privacy and account recovery, and keep request bodies and registration outcomes out of logs.

## Signing key and confidential client

The authorization server is enabled by default. Set `IDENTITY_ISSUER`, `IDENTITY_JWK_SET_PATH` and `IDENTITY_ACTIVE_KEY_ID`; mount the JWK set from a secret store as a read-only file. The active key must be a private RSA signing key of at least 2048 bits using RS256 and the configured `kid`. Startup fails when the key configuration is missing or invalid. The service does not generate or replace signing keys at startup. `IDENTITY_SERVER_ENABLED=false` is intended only for non-web commands and isolated tests.

Configure exact callback allowlists with `IDENTITY_CLIENT_REDIRECT_URIS` and `IDENTITY_CLIENT_POST_LOGOUT_REDIRECT_URIS`, plus `IDENTITY_CLIENT_ID` and `IDENTITY_CLIENT_NAME`. Register the confidential client from an interactive terminal after migrations:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.command=register-client
```

The command prompts for the secret and stores only its password hash. Fresh client registrations request `identity.admin` along with the existing scopes. Existing stored clients require a separate explicit upgrade; the registration command does not silently rewrite scope allowlists. In an interactive terminal, add only this scope with:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.command=add-identity-admin-scope
```

The command prompts for an existing client ID and confirmation. It unions only `identity.admin`, preserves the rest of the registration, records an audit entry and is idempotent. Sign out and sign in again after the scope or role change to obtain a new authorization/token snapshot. Authorization Code with PKCE S256 remains the browser grant. Set `IDENTITY_REFRESH_GRANT_ENABLED=true` before running the interactive registration command to enable server-side refresh. Existing BFF sessions do not gain refresh tokens retroactively; sign in again after the client upgrade. Identity refresh tokens rotate on use, have an eight-hour sliding lifetime, and replay revokes the family.

For local `.env` settings, run from `services/identity` after packaging:

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=register-client
```

Enter the same secret configured as `BFF_CLIENT_SECRET`. Setting `IDENTITY_CLIENT_*` in `.env` does not register the client automatically. Confirm the callback matches the BFF browser callback before starting sign-in.

For current-browser logout, set `IDENTITY_CLIENT_POST_LOGOUT_REDIRECT_URIS=http://localhost:3000/bff/logout/callback` before registering the client. Existing registrations keep their stored allowlists when `.env` changes. Add only the approved Backoffice callback with the interactive, audited and idempotent command:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.server-enabled=false --identity.command=add-bff-post-logout-uri --client-id=backoffice-bff
```

When using the local profile, run from `services/identity` after packaging:

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.server-enabled=false --identity.command=add-bff-post-logout-uri --client-id=backoffice-bff
```

Review the exact callback shown by the command before confirming. It changes only `post_logout_redirect_uris` and writes an audit event; it does not replace credentials, grants, scopes or login callbacks.

Migration V6 adds the `media:read`, `media:upload` and `media:delete` permissions for audience `media-api`, initially assigned to `SUPER_ADMIN`. Migration V7 adds `category:read`, `category:write` and `category:delete` for `ecommerce-api` to `SUPER_ADMIN`. Migration V8 adds `brand:read`, `brand:write` and `brand:delete` to the same audience and role. Migration V9 adds `variant-option:read` and `variant-option:write` to that audience and role. Migration V12 adds `product:read`, `product:write` and `catalog-lookup:read` to `ecommerce-api` for `SHOP_OWNER` only; these are independent permissions. Product metadata is Shop-scoped and still requires current ownership; lookup permission does not grant Platform Category/Brand management. Existing access-token permission claims are snapshots: after deploying V12, Shop Owners must obtain a new authorization/token before using Product or lookup APIs. No OAuth client registration or scope changes are required for these permissions. Product deployment and rollback order is documented in the [Product architecture](../../docs/03-architecture/ecommerce-product.md#rollout-and-compatibility). New registrations may request the `media.api` scope. To add that scope to one existing client without replacing its secret, callback URIs, grants or other scopes, run the explicit interactive operator command after migration:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.server-enabled=false --identity.command=add-media-scope --client-id=backoffice-bff
```

The command adds only the scope and writes an audit row with the target client ID. It is idempotent. Existing authorizations and tokens do not gain Media access automatically; the user must authorize the scope again.

Keep old public keys available long enough for all tokens signed with them to expire, including cache and clock-skew margins. Back up private keys and database independently. Do not regenerate a key automatically after loss.

## Initial administrator

After migrations have run, invoke the one-time command from an interactive terminal:

```sh
java -jar services/identity/target/identity-0.0.1-SNAPSHOT.jar --identity.command=bootstrap-admin
```

The command prompts for a username, display name, password and confirmation, stores a password hash, assigns `SUPER_ADMIN`, and writes the bootstrap marker and audit record in one transaction. Display name is trimmed Unicode text of 1 to 100 characters; username remains the immutable login name. Repeating it after successful bootstrap makes no changes. If administrator rows exist without a matching marker, it fails safely. Passwords are never accepted as command-line arguments; the command requires a real console and exits without starting HTTP services.

For administrator API clients, `displayName` may be omitted for compatibility. Identity then uses the normalized username, truncating that fallback to 100 Unicode code points when the username is longer. The username itself retains its existing 190-character limit. An explicitly supplied blank or overlong `displayName` is rejected.

For local root `.env` settings, package the application first, then run from `services/identity` in a real terminal:

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=bootstrap-admin
```

Ensure `IDENTITY_DB_URL` points to the `identity` database. The password must contain at least 12 characters and at most 72 UTF-8 bytes. This command does not reset an existing administrator's password or register the BFF OAuth client.

## HTTP and token behavior

The OAuth/OIDC server publishes discovery metadata, authorization, token, revocation, JWKS, UserInfo and logout endpoints. `/login` is a server-rendered, CSRF-protected English/Vietnamese form; a supported OIDC `ui_locales` hint takes precedence for that login, followed by the Identity session preference, a supported `Accept-Language`, then English. The locale survives failed credential attempts and session fixation. Login HTML is not cached, and its stylesheet is served from `/login-assets/**`. The request cache preserves only original GET authorization requests, so browser favicon or error requests cannot replace the pending OAuth callback flow. The administrator API is bearer-only under `/api/admin/**`; it requires an access token with `identity-api` audience and the matching permission claim. Browser session cookies do not authenticate these API routes. Backoffice uses the separate [BFF](../backoffice-bff/README.md) for its browser session. RP-initiated logout ends the current Identity browser session and BFF session; already issued access JWTs remain valid until expiry under the resource-server policy.

## Login presentation

The login logo links back to the configured `IDENTITY_BACKOFFICE_URL`, independent of OAuth callback/return parameters. The local profile defaults to `http://localhost:3000`; set the trusted public Backoffice URL for deployment. Clicking it leaves the credential form without completing login or ending an existing Identity SSO session.

The standalone Thymeleaf login page uses the restrained green/light Backoffice palette and Geist Variable font. Its matching tokens are kept in `src/main/resources/static/login-assets/identity.css`; self-hosted Latin, extended Latin and Vietnamese font subsets plus their license are beside that stylesheet. This page does not load Backoffice JavaScript or build output. The [Backoffice README](../../web/backoffice/README.md#ui-primitives-and-visual-tokens) documents the corresponding semantic theme source.

Access tokens live for five minutes and carry the administrator UUID as `sub`, audience-scoped effective permissions, roles, scopes, issuer and expiry. The OIDC `profile` scope exposes display name as standard `name` and immutable login as `preferred_username` in the ID token and UserInfo; neither profile claim is added to access tokens. Permissions are a token snapshot; Ecommerce accepts an already-issued JWT until expiry plus its configured clock skew. Account disable blocks old browser sessions and new token/refresh use, revokes active refresh families, and invalidates outstanding authorization codes and refresh tokens. Re-enabling an account does not revive old grants. Refresh tokens rotate on use with an eight-hour sliding lifetime; replay revokes the token family. This is not an absolute session lifetime limit. The Backoffice BFF uses server-side rotation; its separate 30-minute Redis idle session bound is not extended by refresh.

Management endpoints are described in [`contracts/openapi/identity.yaml`](../../contracts/openapi/identity.yaml). Identity owns permission definitions and grants. Migrations V7 and V8 seed Category and Brand permissions for the `ecommerce-api` audience; Ecommerce owns those business endpoints and checks the exact permission together with the `ecommerce.api` scope.
