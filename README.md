# Ecommerce Platform

Ecommerce monorepo with Identity/BFF authentication, Media workflows, Platform Category/Brand/Variant Option management, Shop ownership and workspace foundations, and Shop-scoped Product metadata in Ecommerce and Backoffice. The approved direction is **multi-vendor by design, single-shop operation initially, incremental capability delivery**. Product metadata is implemented by #41; SKU and later commerce capabilities remain separate work. See the [architecture](docs/03-architecture/README.md), [Product boundary](docs/03-architecture/ecommerce-product.md) and [M1 phases](docs/01-product/milestones/m1-phases.md).

## Repository layout

| Path | Purpose | Current state |
| --- | --- | --- |
| `services/ecommerce/` | Ecommerce backend | Protected Category, Brand, Variant Option, Shop and Product metadata APIs |
| `services/identity/` | Identity service | OAuth2/OIDC, accounts, entitlements and operator bootstrap |
| `services/notification/` | Notification service | Spring Boot skeleton |
| `services/media/` | Media service | Private image upload, metadata, signed download links and durable deletion |
| `services/backoffice-bff/` | Backoffice browser gateway | OIDC/PKCE, Redis sessions, CSRF and server-side token relay |
| `services/storefront-bff/` | [Storefront BFF](services/storefront-bff/README.md) | Discovery and customer sessions on port 8182 |
| `web/backoffice/` | React admin application | Shop, Product metadata, Category, Brand and Variant Option screens; English/Vietnamese UI |
| `web/storefront/` | [Storefront](web/storefront/README.md) | Next.js discovery and Shop carts |
| `contracts/` | API and event contracts | Checked-in OpenAPI contracts; event schemas remain reserved |
| `infra/compose/` | Local infrastructure configuration | PostgreSQL, Redis and optional containerized development dependencies |
| `.agents/skills/` | Repository-specific agent skills | Skills and references |
| `docs/` | Durable project documentation | Development and architecture guides |

Backend baseline: Java 25 and Spring Boot 4.1.x (see service POMs for exact versions). Backoffice baseline: React, TypeScript, Vite and pnpm; consult each application's configuration for exact versions.

## Getting started

See [local Backoffice demo setup](docs/06-development/local-demo-setup.md) for a fresh named-admin login and optional Category fixtures. [Bootstrap and verification](docs/06-development/bootstrap.md) covers application-specific commands. For the Windows multi-service Maven runner, see [tooling/scripts](tooling/scripts/README.md).

## Local infrastructure

From the repository root, copy `.env.example` to `.env` and replace the example passwords before starting:

```bash
cp .env.example .env
docker compose --env-file .env -f infra/compose/compose.yml up -d
docker compose --env-file .env -f infra/compose/compose.yml ps
```

The stack provisions PostgreSQL 18.6 and password-protected Redis 8.6.8. Both ports bind to loopback. When editing Ecommerce and Backoffice, start their dependencies with `.\tooling\scripts\dev-deps.ps1 up`: PostgreSQL, Redis, Identity and Backoffice BFF run in Docker, while Ecommerce and Vite stay in your IDE/terminal. Add `-WithMedia` for image operations. The equivalent Compose command is `docker compose --env-file .env -f infra/compose/compose.local.yml up -d --build --wait`. See [infrastructure operations](infra/README.md#local--containerized-dependencies) for setup, ports, existing data and cleanup.

## Run Identity from the repository root

The Identity `local` Spring profile imports the root `.env` as a properties file. Maven runs the app with `services/identity` as its default working directory, so the profile loads `../../.env`. From the repository root, run:

```powershell
.\services\identity\mvnw.cmd -f services\identity\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
```

On Bash, use `./services/identity/mvnw -f services/identity/pom.xml -Dspring-boot.run.profiles=local -Dspring-boot.run.jvmArguments=-Duser.timezone=UTC spring-boot:run`. This does not require copying `.env` into `services/identity/`. Docker Compose still reads `.env` separately through `--env-file`.


Start PostgreSQL first. A fresh Compose volume creates the Identity database owned by `POSTGRES_USER`; for an existing volume, run the bootstrap described in [Identity database setup](infra/README.md#identity-database). Set `IDENTITY_DB_USERNAME` and `IDENTITY_DB_PASSWORD` to the same values as `POSTGRES_USER` and `POSTGRES_PASSWORD` in `.env`. The example `IDENTITY_JWK_SET_PATH=../../secrets/identity/signing-keys.jwks` is relative to the Identity module working directory and resolves to the root `secrets/` directory; use a valid private RSA RS256 JWK set with key ID `identity-local-dev`. Keep the key local; the `secrets/` directory is ignored by Git. Change the callback URI variables only when configuring the actual BFF client. Stop the service with Ctrl+C.

### Bootstrap the initial administrator

Flyway seeds the role/permission catalog, not administrator credentials. With PostgreSQL running, check that `IDENTITY_DB_URL` points to the separate `identity` database. Build Identity from the repository root:

```powershell
& .\tooling\scripts\codegen-identity.ps1
.\services\identity\mvnw.cmd -f services\identity\pom.xml -DskipTests package
```

Then run the bootstrap command in an interactive terminal from the Identity module directory, so the `local` profile loads the root `.env`:

```powershell
Set-Location services/identity
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=bootstrap-admin
```

Enter the initial username, display name, password and password confirmation when prompted. The password must contain at least 12 characters and at most 72 UTF-8 bytes. Do not pass it as a command-line argument. The command creates a `SUPER_ADMIN`, stores a password hash and exits without starting HTTP services. Running it again after successful bootstrap makes no changes; it is not a password-reset command. Use a real terminal rather than an IDE output console or redirected input.

### Register the Backoffice OAuth client

This is required before signing in through Backoffice. Administrator bootstrap creates the user account; client registration separately allows the BFF to start and complete OAuth login. Setting `IDENTITY_CLIENT_*` in `.env` does not register the client automatically.

While still in `services/identity`, run in the same interactive terminal:

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=register-client
```

Enter and confirm the same secret configured as `BFF_CLIENT_SECRET` in the root `.env`. Before running, check `IDENTITY_CLIENT_ID=backoffice-bff`, `IDENTITY_CLIENT_REDIRECT_URIS=http://localhost:3000/login/oauth2/code/identity` and `IDENTITY_CLIENT_POST_LOGOUT_REDIRECT_URIS=http://localhost:3000/bff/logout/callback`. Successful first-time registration prints `Confidential client registered.` and exits without starting HTTP services. See the [Identity client registration guide](services/identity/README.md#signing-key-and-confidential-client) for existing-client updates and refresh-grant configuration.

After resetting the local Identity database, repeat both administrator bootstrap and client registration; the reset removes both records. Return to the repository root with `Set-Location ../..` before running the root-level commands below, then start the applications and sign in from `http://localhost:3000`.

## Run Ecommerce from the repository root

Start PostgreSQL and configure `ECOMMERCE_DB_URL`, `ECOMMERCE_DB_USERNAME` and `ECOMMERCE_DB_PASSWORD` in the root `.env`. A fresh Compose volume creates the `ecommerce` database; see [infrastructure operations](infra/README.md) for existing volumes. From the repository root, run in a separate terminal:

```powershell
.\services\ecommerce\mvnw.cmd -f services\ecommerce\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
```

The `local` profile imports the root `.env` using the module working directory, matching the Identity setup above. Ecommerce runs on port 8080 by default; Flyway applies database migrations at startup. UTC avoids the PostgreSQL connection issue with the JVM timezone `Asia/Saigon`.

Start Identity to obtain tokens for protected Category APIs. Backoffice accesses Ecommerce through `BFF_ECOMMERCE_URI=http://localhost:8080`; tokens require `ecommerce.api` scope and the relevant Category permissions. Media is optional for Category metadata operations. See the [Ecommerce guide](services/ecommerce/README.md) for API permissions and verification, and the [environment variable guide](docs/06-development/environment-variables.md) for local configuration.

## Run Backoffice BFF and frontend

For local login, start PostgreSQL and Redis, then Identity, then the BFF and frontend in separate terminals. First provision an administrator and register the `backoffice-bff` confidential client using the [Identity setup guide](services/identity/README.md). Set its login callback to `http://localhost:3000/login/oauth2/code/identity`, its post-logout callback to `http://localhost:3000/bff/logout/callback`, and use the same secret as `BFF_CLIENT_SECRET` in `.env`. Existing clients need the audited `add-bff-post-logout-uri` operator command; editing `.env` alone does not mutate a stored client.

From the repository root, start the BFF on port 8081:

```powershell
.\services\backoffice-bff\mvnw.cmd -f services\backoffice-bff\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
```

In another terminal, start the frontend on port 3000:

```powershell
Set-Location web/backoffice
corepack pnpm install --frozen-lockfile
corepack pnpm dev
```

Open `http://localhost:3000` and sign in. Vite proxies the session and OAuth requests to the BFF; Identity owns the login form. Ecommerce and Media are not required for login or the temporary Dashboard. See the [BFF guide](services/backoffice-bff/README.md) and [Backoffice guide](web/backoffice/README.md) for configuration and the pinned pnpm fallback.

## Run Media from the repository root

Media's `local` profile also imports the root `.env`; it does not need a copied env file. Start PostgreSQL and supply real credentials for an isolated Cloudinary environment before running:

```powershell
.\services\media\mvnw.cmd -f services\media\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
```

Set `MEDIA_DB_USERNAME` and `MEDIA_DB_PASSWORD` to the local PostgreSQL role credentials. A fresh Compose volume creates a separate `media` database; existing volumes need the one-time setup described in [infrastructure operations](infra/README.md#identity-database). Media runs on port 9001 by default and needs `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` and `CLOUDINARY_API_SECRET`. The `.env.example` leaves these provider credentials blank; do not commit real credentials. See the [Media Service guide](services/media/README.md) for API, access and cleanup behavior.

## Documentation and workflow

- [Documentation index](docs/README.md)
- [Product roadmap (planned, not implementation status)](docs/01-product/roadmap.md)
- [Change request workflow](docs/06-development/workflow.md)
- [Agent instructions and skills](AGENTS.md)
- [AI workflow tooling](tooling/ai-workflow.md)
- [Documentation conventions](docs/06-development/conventions.md#documentation)
- [Architecture scope](docs/03-architecture/README.md)

## Reference repositories

These repositories are **references only**, not migration targets or required implementations. We may redesign business rules, architecture, APIs, persistence and UI/UX rather than copying existing code or screens. The [product roadmap](docs/01-product/roadmap.md) defines the multi-vendor foundation and initial single-shop operating scope.

- **Legacy Ecommerce:** [Ecommerce backend](https://github.com/XdpsX/ecommerce-be), [Backoffice](https://github.com/XdpsX/ecommerce-backoffice) — discover existing modules and business capabilities.
- **Service references:** [Identity](https://github.com/XdpsX/practical-identity), [Notification](https://github.com/XdpsX/notification-service) — compare service designs and practices.
- **External references:** [YAS](https://github.com/nashtech-garage/yas), [Hospital Management System](https://github.com/qwan30/hospital-management-system) — selectively study architecture, organization and engineering practices, even across domains.

Reference repositories are not evidence that their features exist in this monorepo.
