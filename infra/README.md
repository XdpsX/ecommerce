# Local infrastructure

Docker Compose provisions PostgreSQL 18.6 and Redis 8.6.8. Run commands from the repository root. Copy `.env.example` to `.env` and change both passwords. Compose reads `.env` with `--env-file .env`; Spring Boot processes started from an IDE do not automatically read it.

## Dev — infrastructure only

Run the databases in Docker and applications in the IDE:

```bash
docker compose --env-file .env -f infra/compose/compose.yml config
docker compose --env-file .env -f infra/compose/compose.yml up -d
docker compose --env-file .env -f infra/compose/compose.yml ps
```

## Local — containerized dependencies

When editing Ecommerce and Backoffice, keep those two applications on the host and run Identity, Backoffice BFF, PostgreSQL and Redis in Docker. Media is optional under the `media` profile. `compose.local.yml` includes the base infrastructure and explicitly uses the same `ecommerce` project name, network and volumes. Existing users, OAuth clients and application data are reused.

```bash
docker compose --env-file .env -f infra/compose/compose.local.yml config
docker compose --env-file .env -f infra/compose/compose.local.yml up -d --build --wait
```

On Windows, run the short command from the repository root (the script resolves its resources from its own location):

```powershell
.\tooling\scripts\dev-deps.ps1 up
# Include Media when working on category images:
.\tooling\scripts\dev-deps.ps1 up -WithMedia
.\tooling\scripts\dev-deps.ps1 status
.\tooling\scripts\dev-deps.ps1 logs
.\tooling\scripts\dev-deps.ps1 stop
```

The first start builds Java 25 images using each service's Maven wrapper; later builds reuse Docker/Maven caches. The image build does not run tests. Stop any host processes using ports 9000, 8081 or 9001 before switching. This local stack fixes those service ports; the browser continues to use `http://localhost:3000`, and Ecommerce runs on host port 8080. Keep Vite's existing BFF proxy at `http://localhost:8081`. BFF routes Ecommerce requests to `host.docker.internal:8080`; on native Linux, Ecommerce must listen on an interface reachable from the Docker bridge.

Supply the existing Identity signing key at `secrets/identity/signing-keys.jwks`; it is mounted read-only, never copied into the image. On Linux, ensure container user 10001 can read it. The stack does not generate keys, bootstrap administrators or register/update OAuth clients automatically. A fresh environment still follows the [demo setup guide](../docs/06-development/local-demo-setup.md); existing initialized databases need no new registration. Identity's public issuer remains `http://localhost:9000`. The BFF `local-container` profile keeps that issuer, login redirect, PKCE and logout URL, while token/JWKS/userinfo calls use `http://identity:9000` on the private network.

Without Media, category metadata and login remain available; image operations need `up -WithMedia` and valid Cloudinary credentials. The Media container receives the direct-upload and cleanup switches from root `.env`; webhook tests still need the configured public HTTPS receiver. Optional Media tuning not listed in `compose.local.yml` uses the service defaults; add an explicit mapping when testing a nondefault tuning value.

Use `stop` to stop the stack while preserving containers and data. To remove containers, use the `down` command below without `-v`. Health checks establish basic startup readiness, not a full authenticated application flow. To rebuild only one dependency after editing it, use `docker compose --env-file .env -f infra/compose/compose.local.yml up -d --build backoffice-bff` (substitute the service name; include `--profile media` for Media).

Use only **one** `-f` file for either mode. Both use Compose project name `ecommerce`, sharing infrastructure containers and named volumes. The `include` feature requires Docker Compose v2.20.0+.

## Optional SonarQube

The base Compose file includes an opt-in `quality` profile with SonarQube Community Build and a dedicated PostgreSQL 17 database. It does not change application databases or start with ordinary development commands. Set `SONAR_DB_PASSWORD` in root `.env` to a strong local password before first startup. The default is for local development only. The host port defaults to 9002 because Identity uses 9000.

From the repository root:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality up -d sonarqube
Invoke-RestMethod http://localhost:9002/api/system/status
```

Wait for status UP, open http://localhost:9002, sign in with the initial admin/admin credentials and change the password. Adjust the URL if SONAR_PORT differs. Stop only the quality services with:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality stop sonarqube sonar-db
```

The quality network and volumes are separate from application data, but belong to the same Compose project. Do not use down -v to stop them. Scanner configuration and first analysis are separate verification steps. Follow the [complete SonarQube setup guide](../tooling/sonarqube-setup.md) after first login.

## Connections

| Service | Inside Docker network | Developer host | Credentials |
| --- | --- | --- | --- |
| PostgreSQL | `postgres:5432` | `127.0.0.1:${POSTGRES_PORT:-5432}` | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` |
| Redis | `redis:6379` | `127.0.0.1:${REDIS_PORT:-6379}` | `REDIS_PASSWORD` |

Both host ports bind to loopback. Containers on the backend network use service names rather than `localhost`.

## Identity database

Identity, Ecommerce and Media use separate databases on the same local PostgreSQL server, owned by the existing `POSTGRES_USER` role. They do not need separate login roles. On a fresh PostgreSQL volume, Compose runs `init.sql` to create each database if missing. Existing volumes do not rerun initialization scripts, so run the mounted script manually when setting up an existing volume; if a database already exists but is owned by another role, also change its owner:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml up -d postgres
$compose = @('--env-file', '.env', '-f', 'infra/compose/compose.yml')
$postgresUser = (docker compose @compose exec -T postgres printenv POSTGRES_USER).Trim()
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($postgresUser)) { throw 'Could not read POSTGRES_USER from the local PostgreSQL container.' }
docker compose @compose exec -T postgres psql -U $postgresUser -d postgres -f /docker-entrypoint-initdb.d/10-init.sql
if ($LASTEXITCODE -ne 0) { throw 'Could not run the database initialization script.' }
@'
SELECT format('ALTER DATABASE %I OWNER TO %I', name, current_user)
FROM (VALUES ('identity'), ('ecommerce'), ('media')) AS databases(name)
WHERE EXISTS (SELECT 1 FROM pg_database WHERE datname = name)
\gexec
'@ | docker compose @compose exec -T postgres psql -U $postgresUser -d postgres
if ($LASTEXITCODE -ne 0) { throw 'Could not initialize the local service databases.' }
```

Set `IDENTITY_DB_URL=jdbc:postgresql://localhost:5432/identity`, `IDENTITY_DB_USERNAME` to the same value as `POSTGRES_USER`, and `IDENTITY_DB_PASSWORD` to the same value as `POSTGRES_PASSWORD`. The example values are `ecommerce` for both username and password. When running from the repository root, the Identity `local` Spring profile imports root `.env`; Spring Boot otherwise does not load it automatically. Replace the local passwords and supply a valid local signing-key file before starting the authorization server. Never use these local values in a shared environment.

Set `ECOMMERCE_DB_URL=jdbc:postgresql://localhost:5432/ecommerce`, `ECOMMERCE_DB_USERNAME` and `ECOMMERCE_DB_PASSWORD` to the PostgreSQL role credentials. Ecommerce's `local` profile imports root `.env` when launched with `services/ecommerce` as its working directory; set this as the IDE working directory or supply the variables directly. Its Flyway migration creates the initial version history at startup.

Set `MEDIA_DB_URL=jdbc:postgresql://localhost:5432/media`, `MEDIA_DB_USERNAME` and `MEDIA_DB_PASSWORD` to the same PostgreSQL role credentials. Media's `local` profile imports the root `.env`; run its Maven wrapper from the repository root with `-Dspring-boot.run.profiles=local`. Media requires `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` and `CLOUDINARY_API_SECRET`; use an isolated Cloudinary environment and never commit these values. The checked-in defaults do not include usable provider credentials.

## Readiness and operations

Use the base file below for dev; substitute `compose.local.yml` for local mode.

```bash
docker compose --env-file .env -f infra/compose/compose.yml exec postgres sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
docker compose --env-file .env -f infra/compose/compose.yml exec redis sh -c 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping'
docker compose --env-file .env -f infra/compose/compose.yml logs -f
docker compose --env-file .env -f infra/compose/compose.yml down
```

Redis should respond `PONG`. Health checks verify basic readiness, not application integration. Named volumes persist across restarts and `down`; **`down -v` deletes the project-managed volumes and local data**. PostgreSQL 18 mounts `/var/lib/postgresql`; PostgreSQL 17 data requires a supported upgrade, not direct reuse.

## Security

Use strong local passwords. Loopback binding limits exposure but does not replace authentication. Redis password authentication does not encrypt traffic. Do not expose these databases to untrusted networks. Production TLS, secret management and backups are outside this local setup.

## P2.5 readiness boundary

This existing Compose setup is unchanged by architecture realignment. It does not create a default Shop, grant SHOP_OWNER or establish Shop isolation. Future provisioning uses the [controlled Shop workflow](../docs/03-architecture/ecommerce-shop.md#authorization-and-provisioning), with runnable procedures supplied by its implementation CR. Disposable migration tests and actual-data rollout need separate evidence under the [Media readiness gates](../docs/03-architecture/media-service.md#migration-and-readiness-gates); container health or absent local containers does not prove deployment data provenance or provider readiness. Preserve volumes and applied migrations.
