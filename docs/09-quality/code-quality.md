# Code quality

SonarQube Community Build is the local static analysis platform for Java and frontend maintainability. Start the optional quality profile as described in [local infrastructure](../../infra/README.md#optional-sonarqube).

Backend scanner configuration is supplied by the local script; frontend configuration is tracked in `web/backoffice/sonar-project.properties`; the first successful analysis is pending. Do not treat server startup as evidence of successful analysis. Java analysis requires compiled classes; verify Java and TypeScript compatibility and generated/test source classification in the first scan. Keep scanner credentials out of Git.

Prioritize duplication, readability, complexity and unused code. Findings are advisory: inspect source and verify actual usage before refactoring. Reuse genuinely shared behavior without coupling independent domains. Do not add abstractions or split code solely to improve metrics.

Existing ESLint, Spotless, Prettier, build and test checks remain unchanged. No additional coverage gate, architecture enforcement or automated E2E suite is introduced. See [testing policy](../06-development/testing.md).

Record the baseline only after a successful scan, including the analyzed commit, analyzer version, scope, duplication and maintainability findings, and any processing errors or exclusions. Community Build branch analysis limitations must be considered when scanning a working branch. No SonarQube CI gate is configured yet.

## Local analysis

Follow the [SonarQube workstation setup guide](../../tooling/sonarqube-setup.md) for startup, project creation, tokens, scans, optional read-only MCP and workstation migration. Use separate Maven projects and the frontend Docker scanner. Start with default Sonar way profiles; tune only based on actual findings. No automated full scan or finding-status changes by AI.
