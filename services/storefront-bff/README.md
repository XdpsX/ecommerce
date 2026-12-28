# Storefront BFF

This Spring Boot WebFlux service handles discovery, guest quotes and customer sessions for [Next.js](../../web/storefront/README.md). Start Ecommerce for anonymous browsing. Customer flows also need [Identity](../identity/README.md), the registered `storefront-bff` confidential client and Redis. Run from `services/storefront-bff` with JDK 25. Verification uses Docker for the Redis integration test.

```powershell
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

Next.js calls explicit [Storefront routes](../../contracts/openapi/storefront.yaml). The BFF rebuilds downstream requests from typed route parameters. Shop discovery, product listing, scoped detail and guest quotes use `/api/public` without credentials. Account cart reads, updates, imports, COD placement and private Order reads use `/api/customer` with a server-side bearer token. Ecommerce owns carts, price and availability. No browser headers supply identity or select an upstream destination.

The BFF reads STOREFRONT_BFF_PORT (default 8182) and STOREFRONT_ECOMMERCE_URI (default http://127.0.0.1:8080) from the process environment. Set STOREFRONT_BFF_URL in Next.js if the BFF origin changes. For example, if port 8080 is reserved on Windows, start Ecommerce on port 18180 with SERVER_PORT and point STOREFRONT_ECOMMERCE_URI at http://127.0.0.1:18180.

## Customer sessions

- Set `STOREFRONT_PUBLIC_ORIGIN` to the trusted HTTPS Next.js origin without a trailing slash. The exact development default `http://localhost:3100` is the only insecure-cookie exception. Proxy only approved routes and the `STOREFRONT_SESSION` HttpOnly, SameSite=Lax cookie. Keep the BFF private.
- Set `IDENTITY_ISSUER` (default `http://localhost:9000`) and supply `STOREFRONT_CLIENT_SECRET` from the provisioned client. Missing secret disables login. Register the public origin plus `/login/oauth2/code/storefront` and `/bff/storefront/logout/callback`. Use HTTPS in deployment. Login starts at `/oauth2/authorization/storefront` with an allowlisted local VI/EN cart, checkout or Order `returnTo` and uses authorization code with PKCE.
- Configure `STOREFRONT_REDIS_HOST` (localhost), `STOREFRONT_REDIS_PORT` (6379) and `STOREFRONT_REDIS_PASSWORD`. Restrict access to the Redis session and token data. Sessions use `storefront:sessions` and expire after 30 minutes of inactivity. Rotating tokens use `storefront:client:` keys. An uncertain refresh requires a new login. The relay never retries a write.
- Bootstrap with `GET /api/storefront/session`. Send the original matching Origin on unsafe requests. Account mutations require `X-CSRF-TOKEN` and the discovered `X-Storefront-Subject`. An optional subject on reads also detects account changes. Guest quotes require no session.
- Submit a browser form to `POST /api/storefront/logout` with `_csrf` and `lang`. The BFF invalidates its session and begins Identity SSO logout with the latest available ID token hint. A one-time Redis correlation under `storefront:logout:` expires after five minutes. An unconfirmed callback returns to the anonymous Vietnamese cart. Backoffice retains its separate cookie and session, subject to existing Identity revocation behavior.

Ecommerce calls have a four-second deadline and a 4 MiB JSON response limit. Request bodies are limited to 32 KiB. Discovery preserves 400 and 404 without upstream bodies. Cart and Order responses preserve JSON client errors. Order routes require the captured subject, including on reads. The relay never retries placement. Session capabilities are UI hints from the server-held access token. Ecommerce enforces authorization. Upstream redirects and server failures yield 502, and timeouts yield 504.
