# Bootstrap and developer verification

This document describes the **current monorepo skeleton** and repeatable developer commands. Historical CR acceptance results belong in the corresponding issue, PR or CI run, not in this guide.

## Prerequisites

- JDK 25 for the four backend services
- Node.js compatible with `web/backoffice/package.json` and its tooling (CI uses Node 24)
- pnpm 12.9.1 for Backoffice (declared in `package.json`)

## Backend

Each service has its own Maven Wrapper and can be verified independently. From the repository root:

```sh
cd services/ecommerce
./mvnw -B --no-transfer-progress verify
```

Repeat in `services/identity`, `services/notification` and `services/media`. On Windows use `mvnw.cmd` instead of `./mvnw`. Maven `verify` includes the configured Spotless check.

Windows users can also use the [multi-service Maven runner](../../tooling/scripts/README.md).

## Backoffice

```sh
cd web/backoffice
corepack pnpm install --frozen-lockfile
corepack pnpm format:check
corepack pnpm lint
corepack pnpm test
corepack pnpm build
corepack pnpm dev
```

The `dev` command starts Vite on port 3000 and proxies browser API/OAuth paths to BFF port 8081. Configure Identity, Redis and the confidential client using the [BFF guide](../../services/backoffice-bff/README.md). `generate:api` consumes the checked-in browser OpenAPI contract without a running backend; generation drift is checked in CI. See the [Backoffice README](../../web/backoffice/README.md). Enable the Identity refresh grant with `IDENTITY_REFRESH_GRANT_ENABLED=true` and the audited client registration upgrade when long-lived server-side Backoffice sessions are required; sign in again after upgrade.

## CI

Six application-specific workflows live under `.github/workflows/`: `ecommerce-ci.yml`, `identity-ci.yml`, `notification-ci.yml`, `media-ci.yml`, `backoffice-ci.yml` and `backoffice-bff-ci.yml`. They run application-specific verification on configured push/PR path filters and support manual dispatch. BFF CI builds Identity before testing real OAuth and Redis integration. Check the workflow files for exact triggers and commands.

A workflow definition does not prove a successful run. Consult GitHub Actions for actual status. Path-filtered workflows may be skipped on docs-only changes; consider this when configuring required checks.

## Current limitations

- Business modules have not been migrated.
- [Storefront](../../web/storefront/README.md) runs on Next.js at port 3100. Start Ecommerce and the separate [Storefront BFF](../../services/storefront-bff/README.md) on port 8182 for product discovery.
- PostgreSQL and Redis are provisioned with Docker Compose; see [local infrastructure](../../infra/README.md). Application containers have not yet been added.
- OpenAPI contracts are checked in; event contracts remain reserved.

Follow [workflow](workflow.md) and [conventions](conventions.md). Agent instructions are in [AGENTS.md](../../AGENTS.md); optional Serena setup is in [tooling](../../tooling/code-intelligence.md).

## Storefront customer cart

1. Apply Identity migrations through V16. Provision the [Storefront client](../../services/identity/README.md) separately from Backoffice. Restrict registration at the ingress before enabling public traffic.
2. Run Ecommerce through V14 using the same Identity issuer and JWK endpoint. Keep its customer audience separate.
3. Start Redis and [Storefront BFF](../../services/storefront-bff/README.md) with its client secret. Configure the [environment](environment-variables.md) per process.
4. Run [Next.js](../../web/storefront/README.md) at http://localhost:3100. Keep OAuth callbacks on that origin. Use HTTPS, secure cookies, exact redirects and a private BFF in deployment. Exclude callback queries, bodies and credentials from logs and bypass shared caches.
5. Verify guest add, signup, login, scoped cart merge and logout. Review registration rate limits, session operations, signing keys, data retention and password recovery before public release.
