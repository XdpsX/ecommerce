# SonarQube workstation setup (Windows)

This is the operational guide for a new workstation or fresh local SonarQube database. See [quality policy](../docs/09-quality/code-quality.md) for review priorities. No host scanner installation is required.

## 1. Prerequisites and startup

Install Git, Docker Desktop (Linux containers), Java 25, Node 24 and Corepack according to the repository bootstrap instructions. Open PowerShell in the repository root. During reconstruction use branch refactor/x.

```powershell
git branch --show-current
docker compose version
java -version
node --version
corepack --version
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Edit root .env, preserving existing application credentials. Set SONAR_PORT=9002 and choose SONAR_DB_PASSWORD before initializing the Sonar database. Do not change an existing database password just by editing .env; PostgreSQL initialization does not reset existing credentials. SONAR_HOST_URL can be blank. Leave SONAR_TOKEN blank until step 4.

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality up -d sonarqube
Invoke-RestMethod http://localhost:9002/api/system/status
```

Wait until status is UP. Adjust the port if configured differently. The first image pull and initialization can take several minutes. This starts SonarQube and its dedicated database only.

## 2. First login

Open http://localhost:9002. On a fresh database sign in with admin / admin and change the password when prompted. Store the new password in your password manager. Existing installations retain their password. The dashboard password is not SONAR_DB_PASSWORD.

## 3. Create projects

From Projects, choose Create project / Local project (UI labels may vary by version). Enter each display name and exact project key below. Set the main branch to refactor/x during reconstruction; after reconstruction use the agreed baseline branch. Choose the default/global new-code definition if prompted. Finish creation; the UI may offer an analysis wizard, but use the repository script instead.

| Application | Project key |
| --- | --- |
| Ecommerce API | ecommerce-api |
| Identity | ecommerce-identity |
| Media | ecommerce-media |
| Notification | ecommerce-notification |
| Backoffice BFF | ecommerce-backoffice-bff |
| Backoffice | ecommerce-backoffice |

Repeat for all six projects. Do not create a single shared ecommerce project for all scanners. If a project already exists, reuse it and verify its key and baseline branch.

## 4. Create the scanner token

In the dashboard, open My Account > Security > Generate Tokens. Enter ecommerce-scanner, select Global Analysis Token, choose an expiry (e.g. 90 days), and generate. The issuing account must have global Execute Analysis permission. Copy the token immediately; it is shown only once. This token is for analysis, not MCP. A project analysis token cannot cover all six projects.

Edit root .env:

```dotenv
SONAR_TOKEN=replace-with-your-generated-token
```

Keep the actual token out of Git, screenshots, chat and command-line arguments. If expired or lost, revoke and regenerate it. The script derives the host URL from Compose; remove stale SONAR_HOST_URL or set it to the matching http://localhost:9002.

## 5. First scan

```powershell
.\tooling\scripts\sonar.ps1 -Target ecommerce
.\tooling\scripts\sonar.ps1 -Target backoffice
```

Run one at a time. The first command uses Maven Wrapper and SonarScanner for Maven; the second installs frozen frontend dependencies and runs the CLI Docker scanner. No separate CLI installation is needed. Backend compilation skips tests and Spotless. Frontend excludes generated clients/routes and tests. These scans do not replace normal build/test verification.

After each command, open the matching project dashboard. Check the background task (project administration / Background Tasks or analysis status), ensure it succeeded, and inspect Issues, Measures, duplication and analyzed source files. A submitted report or running server is not proof of a successful analysis. Record the analyzed commit, scanner/analyzer version, scope, findings and errors before accepting the baseline. Then scan the remaining projects:

```powershell
.\tooling\scripts\sonar.ps1
```

Use Sonar way defaults initially; do not change quality gates or fix every issue merely to pass. No coverage gate or CI integration is required.

## 6. Optional Codex MCP (after first scan)


Use the official [SonarQube MCP server](https://github.com/SonarSource/sonarqube-mcp-server). Create a separate non-admin SonarQube account with Browse permission on the six projects and generate a **User Token** for it. Analysis tokens do not work for MCP. Keep the token outside Git.

On Windows, set SONARQUBE_TOKEN in your user environment (for example through Windows Environment Variables), then restart Codex so it inherits the variable. Add this to your personal Codex config.toml, not the repository:

```toml
[mcp_servers.sonarqube]
command = "docker"
args = ["run", "--init", "-i", "--rm", "--network", "ecommerce_quality", "-e", "SONARQUBE_TOKEN", "-e", "SONARQUBE_URL=http://sonarqube:9000", "-e", "SONARQUBE_READ_ONLY=true", "-e", "SONARQUBE_TOOLSETS=issues,projects,quality-gates,rules", "sonarsource/sonarqube-mcp"]
startup_timeout_sec = 60
```

Start SonarQube before connecting; the Compose quality network must exist. Pull the official MCP image before restarting Codex. Check codex mcp list and ask Codex to list projects and retrieve findings for ecommerce-api. Confirm write tools are absent. No source mount, IDE bridge or automatic full scans are needed. MCP image uses the upstream default tag pending runtime validation. Disable the MCP when not using SonarQube if startup fails while the server is stopped.


For the separate account, use Administration > Security > Users to create a local user (e.g. codex). In each project permission settings grant Browse; do not grant administration or Execute Analysis to that user. Sign in as codex, open My Account > Security, generate a User Token and copy it. Public projects may already grant Browse. Keep scanner and MCP tokens separate.

To set the Windows user environment variable without putting the token in command history:

```powershell
$token = Read-Host "SonarQube MCP User Token"
[Environment]::SetEnvironmentVariable("SONARQUBE_TOKEN", $token, "User")
Remove-Variable token
docker pull sonarsource/sonarqube-mcp
notepad "$HOME\.codex\config.toml"
```

Use the TOML block above, preserving other MCP entries. Restart Codex completely. Verify the MCP when usage is available; do not assume registration proves connection. Check upstream MCP documentation for version-specific environment variables and toolsets before troubleshooting.

## 7. Daily use and branch safety

```powershell
.\tooling\scripts\sonar.ps1 -Target backend
.\tooling\scripts\sonar.ps1 -Target frontend
.\tooling\scripts\sonar.ps1 -Target identity
.\tooling\scripts\sonar.ps1 -BaselineBranch develop
```

The last example applies only after intentionally changing the baseline to develop. The script defaults to refactor/x and refuses other branches unless explicitly overridden with -AllowOtherBranch. Community Build cannot keep independent branch baselines or cross-project duplication results. Do not overwrite the baseline accidentally.

Stop only quality services when finished:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality stop sonarqube sonar-db
```

Restart using step 1. Do not run down -v; the Compose project also contains application volumes.

## 8. Moving to another machine

The repository carries Compose, scanner configuration, scripts and this guide, not local SonarQube database contents or tokens. For a fresh setup, clone/pull the repository, recreate local .env securely, follow steps 1–5, and optionally step 6. Recreate projects and tokens; historical findings, custom profiles, permissions and analysis history do not transfer via Git. If history must be preserved, use a supported SonarQube PostgreSQL backup/restore and compatible server version following the official documentation; this guide does not provide a tested migration procedure. Do not copy live database files or commit secrets. Keep the old instance until any required migration is verified.

## 9. Troubleshooting

- Server not UP: inspect `docker compose --env-file .env -f infra/compose/compose.yml --profile quality logs --tail 100 sonarqube sonar-db`. Check Docker resources, port conflicts and database credentials. Do not delete volumes to resolve a startup error.
- Unauthorized: check token type, expiry, project key and Execute Analysis permission. Never print the token.
- Maven failure: check Java 25 and the first actual compiler/scanner error; do not bypass compilation or add guessed plugin versions.
- Frontend failure: check the pinned image pull, mount permissions, TypeScript analyzer support and frozen lockfile (`corepack pnpm install --frozen-lockfile` from web/backoffice). Do not regenerate the lockfile just to hide an error.
- MCP failure: check the quality network, server readiness, User Token, Codex restart and official MCP configuration. Disable MCP temporarily if needed; dashboard and scanner still work.

Runtime verification of the scanner versions, lockfile and MCP remains pending. UI labels and upstream options may differ by version. Report actual errors and do not treat this guide as evidence of successful execution.
