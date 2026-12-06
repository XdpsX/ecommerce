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

MCP can be installed before the first scan as soon as SonarQube is UP. Findings require completed analysis. The heading retains the recommended setup order, not a prerequisite.

### 6.1 Choose one installation route

Use the standalone official [SonarQube MCP server](https://github.com/SonarSource/sonarqube-mcp-server) over Docker stdio for this repository. The [configuration generator](https://mcp.sonarqube.com/) provides client-specific alternatives. VS Code Marketplace MCP registration is for that client and does not automatically register Codex Desktop. SonarQube for IDE is editor diagnostics, not a replacement for MCP. The broader [SonarSource agent plugin](https://github.com/SonarSource/sonarqube-agent-plugins) is not required; avoid adding overlapping skills/hooks or duplicate MCP registrations.

### 6.2 Create a dedicated account and token

As admin, open Administration > Security > Users and create a local user named codex. Grant Browse on each of the six projects via project permissions (public projects may already allow it). Check inherited group permissions too; do not grant administration, issue administration or Execute Analysis. Sign in as codex, open My Account > Security, generate a User Token named codex-mcp with an appropriate expiry (e.g. 90 days). Copy it once. Project/global analysis tokens are not supported for MCP.

### 6.3 Store the token on Windows

```powershell
$token = Read-Host "SonarQube MCP User Token"
[Environment]::SetEnvironmentVariable("SONARQUBE_TOKEN", $token, "User")
$env:SONARQUBE_TOKEN = $token
Remove-Variable token
```

The prompt is visible while typing; do not share the screen. The user environment is not a secret vault; other processes under your account may access it. Never commit the token. Restart Codex completely to inherit it; if necessary sign out and back into Windows.

### 6.4 Pull image and check network

```powershell
docker pull sonarsource/sonarqube-mcp
docker network inspect ecommerce_quality
Invoke-RestMethod http://localhost:9002/api/system/status
```

Use the configured host port if different. The network is created by the Compose quality profile. The MCP image uses the upstream default tag pending runtime validation; record and pin a tested version later.

### 6.5 Configure Codex

Open `notepad "$HOME\.codex\config.toml"` and add or replace the sonarqube entry, preserving other MCP entries.

```toml
[mcp_servers.sonarqube]
command = "docker"
args = [
    "run", "--init", "-i", "--rm",
    "--network", "ecommerce_quality",
    "-e", "SONARQUBE_TOKEN",
    "-e", "SONARQUBE_URL=http://sonarqube:9000",
    "-e", "SONARQUBE_READ_ONLY=true",
    "-e", "SONARQUBE_TOOLSETS=issues,projects,quality-gates,rules",
    "sonarsource/sonarqube-mcp"
]
env_vars = ["SONARQUBE_TOKEN"]
startup_timeout_sec = 60
```

The internal Docker URL is intentional; localhost inside the MCP container is not the SonarQube server. Read-only and toolset filters are documented upstream, as is env_vars in the [Codex MCP reference](https://developers.openai.com/codex/mcp). No source mount, additional hooks, exposed MCP port or automatic scan is required.

### 6.6 Verify

Restart Codex completely. In a new PowerShell session check registration and authentication without printing the token:

```powershell
codex mcp list
# Refresh the current shell from the persisted Windows user environment.
$env:SONARQUBE_TOKEN = [Environment]::GetEnvironmentVariable("SONARQUBE_TOKEN", "User")
if (-not $env:SONARQUBE_TOKEN) { throw 'MCP token is missing from this session.' }
$headers = @{ Authorization = "Bearer $env:SONARQUBE_TOKEN" }
Invoke-RestMethod -Uri http://localhost:9002/api/authentication/validate -Headers $headers
Remove-Variable headers
```

Expect valid=true; adjust the port if needed. This checks host API authentication, not the MCP handshake. When Codex usage is available, inspect MCP tools and use project listing and issue search for ecommerce-api. Confirm write tools are absent without attempting a write. An empty findings list before analysis is expected. If the server is stopped, disable this optional MCP with enabled = false in its TOML table until needed. Registration alone does not prove runtime success.

## 7. Daily use and branch safety

This section is a reference, not another installation step. Run commands from the repository root after starting SonarQube and waiting for UP.

### 7.1 Select the analysis scope

Use the smallest relevant target after a change; scan all applications for a full baseline.

| Command | Scope |
| --- | --- |
| ` .\tooling\scripts\sonar.ps1 ` | All six projects |
| ` .\tooling\scripts\sonar.ps1 -Target all ` | All six projects |
| ` .\tooling\scripts\sonar.ps1 -Target backend ` | Five backend services |
| ` .\tooling\scripts\sonar.ps1 -Target frontend ` | Backoffice frontend |
| ` .\tooling\scripts\sonar.ps1 -Target ecommerce ` | Ecommerce API |
| ` .\tooling\scripts\sonar.ps1 -Target identity ` | Identity |
| ` .\tooling\scripts\sonar.ps1 -Target media ` | Media |
| ` .\tooling\scripts\sonar.ps1 -Target notification ` | Notification |
| ` .\tooling\scripts\sonar.ps1 -Target backoffice-bff ` | Backoffice BFF |
| ` .\tooling\scripts\sonar.ps1 -Target backoffice ` | Backoffice frontend |

Check the background task and dashboard after each scan. Compare findings against the intended baseline and prioritize maintainability, duplication and critical risks; do not fix every finding indiscriminately.

### 7.2 Protect the baseline

Community Build does not provide independent analysis of multiple branches in one project. For example, scanning ecommerce-api on refactor/x and then scanning feature/product with the same key replaces the current analysis with the feature branch's results; it does not create a separate branch dashboard. Historical analyses may remain, but the current findings no longer represent refactor/x.

The script defaults to refactor/x and rejects other branches (including detached HEAD). No special flag is needed during reconstruction. After intentionally switching the baseline to develop and aligning the SonarQube project main branch labels, use:

```powershell
.\tooling\scripts\sonar.ps1 -BaselineBranch develop
```

This parameter changes the script guard for that invocation only; it does not switch Git branches, rename the SonarQube main branch or persist a new default. Update the script default through a reviewed change when the permanent baseline changes. For an intentional one-off scan on another named branch:

```powershell
.\tooling\scripts\sonar.ps1 -Target ecommerce -AllowOtherBranch
```

This bypasses the guard and can replace the current analysis. Rescan the intended baseline afterward. Duplication results are scoped to each SonarQube project, not all six combined.

### 7.3 Stop and restart

Stop only quality services when finished to release resources:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality stop sonarqube sonar-db
```

Restart when needed:

```powershell
docker compose --env-file .env -f infra/compose/compose.yml --profile quality up -d sonarqube
Invoke-RestMethod http://localhost:9002/api/system/status
```

Wait for UP. Adjust the host port if configured differently. Stopping containers preserves named volumes, including the database, accounts, tokens and analysis history. Do not run down -v; the Compose project also contains application volumes. MCP requires a running server.

### 7.4 Keep scanner artifacts local

Do not commit generated .sonar/ or .scannerwork/ directories, Maven target/ output or tokens. The root .gitignore covers these directories at any depth. Commit intentional scanner configuration (such as web/backoffice/sonar-project.properties), scripts and documentation instead. Verify local ignore rules with:

```powershell
git check-ignore -v services/ecommerce/.sonar/
git status --short
git ls-files -- services/ecommerce/.sonar/
```

If generated files are already tracked, inspect the last command's output and remove only those generated paths from the index with git rm -r --cached -- services/ecommerce/.sonar/; this preserves local files. Review the staged changes before committing. Do not remove unrelated configuration.

## 8. Moving to another machine

The repository carries Compose, scanner configuration, scripts and this guide, not local SonarQube database contents or tokens. For a fresh setup, clone/pull the repository, recreate local .env securely, follow steps 1–5, and optionally step 6. Recreate projects and tokens; historical findings, custom profiles, permissions and analysis history do not transfer via Git. If history must be preserved, use a supported SonarQube PostgreSQL backup/restore and compatible server version following the official documentation; this guide does not provide a tested migration procedure. Do not copy live database files or commit secrets. Keep the old instance until any required migration is verified.

## 9. Troubleshooting

- Server not UP: inspect `docker compose --env-file .env -f infra/compose/compose.yml --profile quality logs --tail 100 sonarqube sonar-db`. Check Docker resources, port conflicts and database credentials. Do not delete volumes to resolve a startup error.
- Unauthorized: check token type, expiry, project key and Execute Analysis permission. Never print the token.
- Maven failure: check Java 25 and the first actual compiler/scanner error; do not bypass compilation or add guessed plugin versions.
- Frontend failure: check the pinned image pull, mount permissions, TypeScript analyzer support and frozen lockfile (`corepack pnpm install --frozen-lockfile` from web/backoffice). Do not regenerate the lockfile just to hide an error.
- Corepack MODULE_NOT_FOUND for pnpm.cjs: run `corepack cache clean` and `corepack install --global pnpm@12.9.1`, then from web/backoffice run `corepack pnpm --version` (expect 12.9.1) and `corepack pnpm install --frozen-lockfile`. Retry the Backoffice scan only after installation succeeds. Cache cleaning affects other cached package-manager versions; they can be downloaded again. Do not change package.json or the lockfile to repair a missing cache file.
- MCP failure: check the quality network, server readiness, User Token, Codex restart and official MCP configuration. Disable MCP temporarily if needed; dashboard and scanner still work.

Runtime verification of the scanner versions, lockfile and MCP remains pending. UI labels and upstream options may differ by version. Report actual errors and do not treat this guide as evidence of successful execution.
