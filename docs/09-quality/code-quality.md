# Code quality

SonarQube Community Build is the local static analysis platform for Java and frontend maintainability. Start the optional quality profile as described in [local infrastructure](../../infra/README.md#optional-sonarqube).

Backend scanner configuration is supplied by the local script; frontend configuration is tracked in `web/backoffice/sonar-project.properties`; the first successful analysis is pending. Do not treat server startup as evidence of successful analysis. Java analysis requires compiled classes; verify Java and TypeScript compatibility and generated/test source classification in the first scan. Keep scanner credentials out of Git.

Prioritize duplication, readability, complexity and unused code. Findings are advisory: inspect source and verify actual usage before refactoring. Reuse genuinely shared behavior without coupling independent domains. Do not add abstractions or split code solely to improve metrics.

Existing ESLint, Spotless, Prettier, build and test checks remain unchanged. No additional coverage gate, architecture enforcement or automated E2E suite is introduced. See [testing policy](../06-development/testing.md).

Record the baseline only after a successful scan, including the analyzed commit, analyzer version, scope, duplication and maintainability findings, and any processing errors or exclusions. Community Build branch analysis limitations must be considered when scanning a working branch. No SonarQube CI gate is configured yet.

## Local analysis

Create six local projects on the same SonarQube instance, using main branch refactor/x during reconstruction:

| Application | Project key |
| --- | --- |
| Ecommerce API | ecommerce-api |
| Identity | ecommerce-identity |
| Media | ecommerce-media |
| Notification | ecommerce-notification |
| Backoffice BFF | ecommerce-backoffice-bff |
| Backoffice | ecommerce-backoffice |

Create a Global Analysis Token from an account authorized to analyze all six projects. Store it as SONAR_TOKEN in ignored root .env; SONAR_HOST_URL is optional; the script derives it from the running Compose port and rejects mismatches. Do not use an administrator user token or commit credentials. A single project token is insufficient for all targets. Community Build does not maintain independent branch baselines or cross-project duplication results.

Java 25, Corepack and Docker Desktop are required. No host SonarScanner CLI installation is needed. The backend uses [SonarScanner for Maven](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/scanners/sonarscanner-for-maven) 5.5.0.6356 via each Maven wrapper, using the local JDK. The frontend uses the official CLI Docker image, on demand, on the quality network. The CLI image is pinned to 12.5.0.4351_8.5.0 (published Docker Hub tag; runtime verification pending). The scanner service has its own quality-scan profile so starting the server does not start a scan.

From the repository root:

```powershell
.\tooling\scripts\sonar.ps1
.\tooling\scripts\sonar.ps1 -Target backend
.\tooling\scripts\sonar.ps1 -Target frontend
.\tooling\scripts\sonar.ps1 -Target ecommerce
.\tooling\scripts\sonar.ps1 -Target backoffice
```

Backend compilation skips tests and Spotless; Maven supplies source, test and dependency context. Frontend installs dependencies using the frozen lockfile and scans production source excluding generated code and tests. No coverage is imported. The frontend scanner uses the Compose server directly, not the host URL; use the local Compose instance for all scans. Verify background task completion, scope, Java/TypeScript compatibility and Docker mount permissions. No baseline is accepted until analysis succeeds.

Use default Sonar way profiles initially. Review findings before tuning rules. Quality gates are advisory. MCP setup is optional and read-only.

The script rejects scans from a branch other than refactor/x by default. Use -BaselineBranch to select the intended baseline after reconstruction; -AllowOtherBranch explicitly permits replacing that baseline. This is a local guard, not server-side branch isolation.

## Codex read-only MCP

Use the official [SonarQube MCP server](https://github.com/SonarSource/sonarqube-mcp-server). Create a separate non-admin SonarQube account with Browse permission on the six projects and generate a **User Token** for it. Analysis tokens do not work for MCP. Keep the token outside Git.

On Windows, set SONARQUBE_TOKEN in your user environment (for example through Windows Environment Variables), then restart Codex so it inherits the variable. Add this to your personal Codex config.toml, not the repository:

```toml
[mcp_servers.sonarqube]
command = "docker"
args = ["run", "--init", "-i", "--rm", "--network", "ecommerce_quality", "-e", "SONARQUBE_TOKEN", "-e", "SONARQUBE_URL=http://sonarqube:9000", "-e", "SONARQUBE_READ_ONLY=true", "-e", "SONARQUBE_TOOLSETS=issues,projects,quality-gates,rules", "sonarsource/sonarqube-mcp"]
startup_timeout_sec = 60
```

Start SonarQube before connecting; the Compose quality network must exist. Pull the official MCP image before restarting Codex. Check codex mcp list and ask Codex to list projects and retrieve findings for ecommerce-api. Confirm write tools are absent. No source mount, IDE bridge or automatic full scans are needed. MCP image uses the upstream default tag pending runtime validation. Disable the MCP when not using SonarQube if startup fails while the server is stopped.

Verify the frontend frozen lockfile with corepack pnpm install --frozen-lockfile in web/backoffice; do not regenerate it merely to hide a mismatch.
