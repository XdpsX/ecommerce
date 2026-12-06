# Code quality

SonarQube Community Build is the local static analysis platform for Java and frontend maintainability. Start the optional quality profile as described in [local infrastructure](../../infra/README.md#optional-sonarqube).

Scanner configuration is tracked in root `sonar-project.properties`; the first successful analysis is pending. Do not treat server startup as evidence of successful analysis. Java analysis requires compiled classes; verify Java and TypeScript compatibility and generated/test source classification in the first scan. Keep scanner credentials out of Git.

Prioritize duplication, readability, complexity and unused code. Findings are advisory: inspect source and verify actual usage before refactoring. Reuse genuinely shared behavior without coupling independent domains. Do not add abstractions or split code solely to improve metrics.

Existing ESLint, Spotless, Prettier, build and test checks remain unchanged. No additional coverage gate, architecture enforcement or automated E2E suite is introduced. See [testing policy](../06-development/testing.md).

Record the baseline only after a successful scan, including the analyzed commit, analyzer version, scope, duplication and maintainability findings, and any processing errors or exclusions. Community Build branch analysis limitations must be considered when scanning a working branch. No SonarQube CI gate is configured yet.

## Local analysis

Create a local project with key `ecommerce` and main branch `refactor/x` for the current reconstruction. Community Build does not provide independent branch analysis; avoid overwriting a different branch baseline unintentionally.

Install the official [SonarScanner CLI](https://docs.sonarsource.com/sonarqube-community-build/analyzing-source-code/scanners/sonarscanner/) for Windows and add its bin directory to PATH. Java 25 and Corepack must also be available. Create a project analysis token and set SONAR_TOKEN in the ignored root .env; SONAR_HOST_URL defaults to http://localhost:9002. Do not pass the token on the command line.

From the root:

```powershell
.\tooling\scripts\sonar.ps1
```

The script checks server readiness, clean-compiles all five Java services without tests or formatting checks, copies compile dependencies into ignored target directories, installs frontend dependencies with the frozen lockfile and submits one analysis. This is not a replacement for normal verification. Clean removes previous Maven target outputs. Production Java resources and Backoffice source are included; tests and generated clients/routes are excluded from this initial maintainability-only scan. No test coverage is imported. Verify scope, dependency resolution, analyzer compatibility and background task success before accepting the baseline.

Use default Sonar way profiles initially. Review actual findings before customizing rules. Quality gate results are advisory for this local workflow. SonarQube MCP setup is deferred until the first successful scan; no additional plugin is required to run analysis.
