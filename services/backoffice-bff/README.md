# Backoffice BFF

Backoffice browser entry point following [ADR-0001](../../docs/03-architecture/adr/0001-backoffice-bff-as-api-gateway.md): Gateway WebFlux, confidential OIDC code + PKCE S256, Redis Spring Session and server-side TokenRelay. Java 25, Boot 4.1.2 and Cloud 2025.1.4 are pinned; the [Spring compatibility matrix](https://spring.io/projects/spring-cloud/) supports Boot 4.1 on this release line. Do not disable its compatibility verifier.

## Approved P2.5 extension (not implemented)

The [Shop architecture](../../docs/03-architecture/ecommerce-shop.md) defines future Workspace/provisioning isolation; [Media guidance](../../docs/03-architecture/media-service.md#cross-service-verification) defines scoped file access and delegated trust. Current configuration requests `openid,profile,ecommerce.api,media.api`, without `identity.admin`; safe Identity delegation and scoped Media proxy changes belong to #47/#49. Keep tokens server-side, existing session/CSRF/refresh behavior and downstream authorization. No new scopes, routes or runtime configuration are delivered by this documentation change.

## Code organization

Spring composition and route/security wiring live in root `config`. The approved [backend organization](../../docs/06-development/code-organization.md) places service-wide executable security components in `shared/security` and HTTP error handling in `shared/error`, without another domain/application/adapter tree inside `shared`. Session endpoints remain in `session/adapter/web`.

Implemented: `BrowserBoundaryFilter`, `SessionExpiryFilter` and `LocaleAwareAuthorizationRequestResolver` live in `shared/security`; `RestErrorHandler` and `ApiProblems` live in `shared/error`. The browser boundary retains request sanitization, Origin checks, return-path validation and Redis error translation; expiry retains protected session/API checks; locale resolution retains PKCE. Global versus security-chain filter registration is unchanged. `session/adapter/web` remains the owner of session endpoints.

## Browser boundary

The checked-in [OpenAPI contract](../../contracts/openapi/backoffice-bff.yaml) defines session, CSRF and logout. OAuth navigation starts at `/oauth2/authorization/identity` and callbacks use `/login/oauth2/code/identity`. The browser may include `ui_locales=en` or `ui_locales=vi`; the BFF forwards only the first supported locale to Identity while retaining PKCE parameters. `returnTo` is optional and omitted for `/`; non-default local paths are independently validated. The session response contains stable subject plus optional verified profile-scope `displayName` and `username`. Tokens and client secrets stay server-side. The authorized client is stored in Redis under session identity and generation, with a WebSession snapshot for OAuth login compatibility. Session validation and TokenRelay share a coordinator that rotates refresh tokens before expiry. Ownership, generation and logout tombstones fence concurrent BFF instances and block late refresh writes after logout. Sessions created before the refresh grant upgrade require a fresh sign-in.

The BFF refreshes inside a 30-second proactive window. It considers an access token usable only until the earlier of token-response expiry and Identity JWT `exp`; parsing `exp` can shorten validity but never supplies authentication or permissions. Token exchange has an 8-second timeout and cross-instance waiting is bounded to 2 seconds. A clear `invalid_grant` invalidates the BFF session and returns 401. Definite pre-connect failures (DNS resolution, refused/unroutable connections and TLS handshake/peer validation failures) release the refresh lease into a five-second per-generation cooldown; the previous access token is returned only while it remains valid, after which the BFF responds unavailable until retry is allowed. Errors with an uncertain outcome, including token-endpoint timeouts after connection, lost responses and refresh persistence failures, fence and invalidate that generation and require a fresh login. An expired refresh-owner lease with no completed rotation is treated as unresolved and also requires a fresh login; the same refresh token is never replayed. Redis enforces a 30-minute idle bound; refresh does not extend it and there is no heartbeat.

Logout is a top-level, CSRF-protected form POST. With OIDC context, the BFF invalidates its session and redirects to Identity, which ends the current browser SSO session and returns through a short-lived, one-time state correlation at `/bff/logout/callback`. The callback accepts no arbitrary redirect and sends the browser to the public login page with a completion status. If the BFF session has expired or has no OIDC client context, it still invalidates the local session and redirects to the trusted public origin at `/login?logout=unconfirmed`; this does not claim that Identity SSO ended. A missing, expired or replayed callback state is also reported as unconfirmed. This flow does not revoke already-issued downstream JWTs, which remain valid until expiry under resource-server policy. Missing/invalid CSRF is 403 `CSRF_INVALID`; permission denial is 403 `FORBIDDEN`; infrastructure failure is unavailable, not a successful logout. Never automatically replay unsafe requests. Configure and audit the exact Identity post-logout URI as described in the [Identity setup guide](../identity/README.md#signing-key-and-confidential-client).

`/api/ecommerce/**` routes to Ecommerce `/api/**`. The narrowly allowlisted `/api/media/admin/media/**` browser paths expose only POST upload-intents, complete, status and `{id}/download-link`, routed to Media `/api/admin/media/**`; generic Media paths, multipart upload, lookup, delete and webhook routes remain unavailable through the BFF. Client Authorization and identity/forwarded headers are stripped; TokenRelay supplies the server token. Browser cookies/CSRF headers are not forwarded and downstream Set-Cookie is removed. Resource servers still enforce their own authentication/permissions.

## Local setup

For development focused on Ecommerce and Backoffice, the [local dependency stack](../../infra/README.md#local--containerized-dependencies) runs this BFF in Docker. Its opt-in `local-container` profile uses `LocalContainerOAuthConfiguration` to preserve the public Identity issuer and browser redirects while using the Compose network for token, JWKS and userinfo calls. `BFF_IDENTITY_INTERNAL_URI` selects that back-channel origin; Compose sets `http://identity:9000`. The profile keeps issuer validation and the existing PKCE resolver, uses local HTTP cookies and does not import the host `.env` file. Other profiles keep discovery-based registration unchanged.

Start the existing PostgreSQL/Redis Compose services. Build/configure Identity with signing keys and bootstrap an administrator using the interactive operator commands in the [Identity guide](../identity/README.md). Register the confidential `backoffice-bff` client with callback `http://localhost:3000/login/oauth2/code/identity`, post-logout callback `http://localhost:3000/bff/logout/callback`, and scopes `openid,profile,ecommerce.api,media.api`. To enable server-side token refresh, set `IDENTITY_REFRESH_GRANT_ENABLED=true` in Identity environment and rerun the audited interactive registration command with the same client ID, secret and callbacks; then sign in again. Use the same strong secret in registration and BFF environment; never put it in VITE variables or Git. Existing settings are not silently overwritten.

Set `BFF_CLIENT_SECRET`, `BFF_REDIS_PASSWORD` (same local Redis credential), `IDENTITY_ISSUER`, and optionally `BFF_REDIS_HOST`, `BFF_REDIS_PORT`, `BFF_ECOMMERCE_URI`, `BFF_MEDIA_URI` (default `http://localhost:9001`). Local BFF uses port 8081 and public browser origin `http://localhost:3000`. Run from `services/backoffice-bff`:

```powershell
& .\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
```

The local profile imports root `.env` with this working directory. Vite on port 3000 proxies BFF and OAuth callback paths; use `localhost` consistently. The public callback is explicit, so caller Host/Forwarded headers do not determine redirect destinations. `server.forward-headers-strategy=none` ignores proxy headers. Production ingress must preserve the explicit public origin, use HTTPS and strip untrusted forwarded headers; BFF does not infer trust from arbitrary client headers. Production cookies are host-only, HttpOnly, Secure, SameSite=Lax, Path=/ and named `BACKOFFICE_SESSION` to avoid the Identity cookie name. HTTP cookies are allowed only in the explicit local profile; never deploy that profile publicly.

## Verification

From repository root, with Java 25, Docker and process-local UTC for JDBC fixtures:

```powershell
& .\services\identity\mvnw.cmd -f services/identity/pom.xml -B --no-transfer-progress -DskipTests package
& .\services\backoffice-bff\mvnw.cmd -f services/backoffice-bff/pom.xml -B --no-transfer-progress verify
```

The integration fixture runs packaged Identity against disposable PostgreSQL and BFF against disposable Redis, uses a JWT-validating test-only downstream, and checks PKCE, Redis session/client survival across BFF restart, expiry and logout replay. Test credentials/keys are disposable; no developer database is changed. Frontend HTTP mocks are separate confidence from real OAuth integration. Record browser checks and any unexecuted verification explicitly.
