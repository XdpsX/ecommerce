# Local Backoffice demo

This guide prepares a fresh local Backoffice login and a small synthetic Category tree. The optional seed runs only when invoked explicitly; service startup and Flyway never create demo administrators or business records.

## 1. Prepare local infrastructure

From the repository root, copy `.env.example` to `.env`. Keep the three JDBC URLs on the Compose host port and point them at separate databases: `identity`, `ecommerce` and `media`. The sample Compose initialization SQL creates those databases on a fresh PostgreSQL volume. Existing volumes do not rerun initialization; use the one-time setup in [infrastructure operations](../../infra/README.md#identity-database) when needed.

Compose environment values and Spring application values are separate. Compose reads root `.env` via `--env-file`; each service's `local` profile imports that same file when Maven/IDE uses the service directory as its working directory. No service-local copy is required. Process environment variables take precedence over values imported from `.env`.

```powershell
docker compose --env-file .env -f infra/compose/compose.yml up -d
docker compose --env-file .env -f infra/compose/compose.yml ps
```

Set the local Identity signing key path to the ignored root key file and use its configured local key ID. The key must be a valid private RSA key for local signing. Do not replace this with a generated production key or commit key material. Redis is needed for the BFF. Cloudinary is optional for Category metadata; this guide does not exercise Media upload.

## 2. Migrate Identity and create the named administrator

The selected local demo baseline stores a required administrator display name. The user-approved development exception edits Identity V1, so an existing database that already applied V1 will report a Flyway checksum mismatch. Follow the explicit reset section below before starting Identity against that local database; do not use `flyway repair` to hide the mismatch.

From the repository root, package Identity:

```powershell
& .\tooling\scripts\codegen-identity.ps1
.\services\identity\mvnw.cmd -f services\identity\pom.xml -DskipTests package
```

Run the one-time bootstrap from an interactive PowerShell terminal. It prompts for username, display name, password and confirmation. Use a descriptive display name; username remains the immutable login identifier. The command stores a password hash, assigns `SUPER_ADMIN`, records audit state and exits. It never takes a password on the command line.

```powershell
Set-Location services/identity
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=bootstrap-admin
```

Then register the confidential Backoffice BFF client as a separate operator action. Use the same client secret as `BFF_CLIENT_SECRET` in root `.env`. Its callback is `http://localhost:3000/login/oauth2/code/identity`; its approved post-logout callback is `http://localhost:3000/bff/logout/callback`; enable `openid`, `profile`, `ecommerce.api`, `identity.admin`, and `media.api` scopes. Fresh registration configuration includes these scopes by default. For an already stored client, changing `.env` does not update the allowlist: explicitly add `identity.admin` through the audited command below, then sign out and sign in again so the new authorization has the scope. Server-side refresh is opt-in: set `IDENTITY_REFRESH_GRANT_ENABLED=true` in the Identity environment and rerun the interactive registration command with the same client ID, secret and callbacks to apply the explicit refresh-grant upgrade. Sign in again so the new BFF session receives a refresh token. Do not change the browser authorization-code grant or update the database manually.

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=register-client
```

For an existing registered client whose scopes are otherwise correct, run the narrow audited scope-upgrade command in an interactive terminal. It prompts for the existing client ID and confirmation, adds only `identity.admin`, and preserves other registration settings:

```powershell
java "-Duser.timezone=UTC" -jar target/identity-0.0.1-SNAPSHOT.jar --spring.profiles.active=local --identity.command=add-identity-admin-scope
```

Provision an Owner using the existing authorized Administrator APIs: create or select an account with `administrator:write`, separately add `SHOP_OWNER` with `entitlement:write`, and verify the resulting roles with `administrator:read`. The role update replaces all assigned roles, so read and preserve the account's existing roles when adding `SHOP_OWNER`; do not grant the role through Shop creation or SQL. Reauthorize after role changes so the Platform token has a current Identity snapshot. Ecommerce independently checks enabled state and `SHOP_OWNER` during Shop creation and activation.

If a matching client already exists, registration is an idempotent no-op. Configuration changes in `.env` do not silently modify a stored client. Use the audited Identity operator commands for approved changes. For the optional Category seed, get the actual administrator UUID with a read-only query on the Identity database:

```sql
SELECT id, username, display_name FROM administrators ORDER BY username;
```

The Identity database remains service-owned; Ecommerce seed attribution accepts that UUID as an operator-supplied value and does not connect to Identity.

## 3. Start the applications

In separate terminals from the repository root, start Identity (unless the operator command process is still running), Ecommerce and the Backoffice BFF. Each command uses the local profile and root `.env` import:

```powershell
.\services\identity\mvnw.cmd -f services\identity\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
.\services\ecommerce\mvnw.cmd -f services\ecommerce\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
.\services\backoffice-bff\mvnw.cmd -f services\backoffice-bff\pom.xml "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC" spring-boot:run
```

Start Vite from `web/backoffice` in another terminal:

```powershell
Set-Location web/backoffice
corepack pnpm install --frozen-lockfile
corepack pnpm dev
```

Open `http://localhost:3000` and sign in with the bootstrapped username and password. The account menu displays the authorized Identity profile name and may show the username as secondary information; the UUID subject remains internal. Signing out should return to the local Backoffice sign-in page. `/platform/shops` is the Platform Shop registry. For host-local Ecommerce, `IDENTITY_MANAGEMENT_URI` defaults to `http://localhost:9000`; if Ecommerce runs on the Compose network, set it to `http://identity:9000`. Ecommerce and Identity are needed for Shop verification; Media and Cloudinary are not needed for the Shop registry.

## 4. Optionally seed local Category examples

Run this after Ecommerce migrations have completed and while signed in as a local operator. The fixture creates eight synthetic categories: a few levels, multiple sibling positions and ACTIVE/INACTIVE plus PUBLIC/PRIVATE examples. It creates no image references, Media assets, Products or dashboard metrics. Records use reserved demo IDs/slugs and are attributed to the UUID supplied below. These direct SQL records are local fixtures, not application audit events.

From the repository root, pass the actual administrator UUID and type `ecommerce` at the confirmation prompt:

```powershell
.\tooling\scripts\seed-demo-categories.ps1 -AdministratorId 11111111-1111-4111-8111-111111111111
```

The script reads `ECOMMERCE_DB_URL`, username and password from process environment first, then root `.env`. It accepts only `localhost` or `127.0.0.1` and the database named `ecommerce`. PostgreSQL client tools (`psql`) must be installed. The SQL uses one transaction, requires an empty Category hierarchy at revision 0, and advances the structure revision once. An exact unchanged fixture rerun is a no-op. A collision, nonempty unrelated tree, changed fixture, or unexpected revision stops without overwriting rows. The script does not drop databases, truncate tables, reset revision, or call Cloudinary.

## 5. Reset a disposable local Identity database when V1 changed

This procedure is an explicit destructive action for a confirmed disposable local database. Stop Identity and operator commands first. Verify the Compose project, loopback port and exact database before running any drop command. Reset only Identity for the display-name schema; it deletes local administrator credentials, OAuth client registrations, consents and authorization/session state. Keep the external signing-key file. Ecommerce and Media do not need to be reset for this Identity schema change.

Read-only target check. The commands below avoid nested `sh -c` quoting: SQL is passed to `psql` on standard input, and the configured database role is read directly from the container.

```powershell
$compose = @('--env-file', '.env', '-f', 'infra/compose/compose.yml')
$postgresUser = (docker compose @compose exec -T postgres printenv POSTGRES_USER).Trim()
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($postgresUser)) { throw 'Could not read POSTGRES_USER from the local PostgreSQL container.' }
@'
SELECT datname FROM pg_database
WHERE datname IN ('identity', 'ecommerce', 'media')
ORDER BY datname;
'@ | docker compose @compose exec -T postgres psql -U $postgresUser -d postgres
if ($LASTEXITCODE -ne 0) { throw 'The read-only database check failed.' }
```

Only after confirming the output identifies the disposable local `identity` database and no relevant application is connected, explicitly drop and recreate that database:

```powershell
$confirmation = Read-Host 'This deletes the local Identity database and its administrator/client data. Type identity to continue'
if ($confirmation -cne 'identity') { throw 'Confirmation did not match. No changes were made.' }
@'
DROP DATABASE identity WITH (FORCE);
'@ | docker compose @compose exec -T postgres psql -U $postgresUser -d postgres
if ($LASTEXITCODE -ne 0) { throw 'Could not drop the explicitly selected Identity database.' }
docker compose @compose exec -T postgres psql -U $postgresUser -d postgres -f /docker-entrypoint-initdb.d/10-init.sql
if ($LASTEXITCODE -ne 0) { throw 'Could not recreate the Identity database from the mounted initialization script.' }
```

Then rebuild Identity to remove stale packaged migration resources, start it to apply migrations, bootstrap the named administrator and register the BFF client again. Clear the old browser/BFF login by signing out or removing the local Backoffice session cookie, then start a fresh sign-in. Re-run the Category seed only if Ecommerce was separately reset and its empty-tree precondition holds. Do not use Compose `down -v` as a shortcut: it deletes both PostgreSQL and Redis volumes. If a shared or persistent environment has already applied the old V1, stop and obtain a migration/reset decision before rollout.
