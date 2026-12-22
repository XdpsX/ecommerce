# Code quality

SonarQube Community Build is the local static analysis platform for Java and frontend maintainability. Start the optional quality profile as described in [local infrastructure](../../infra/README.md#optional-sonarqube).

Backend scanner configuration is supplied by the local script; frontend configuration is tracked in `web/backoffice/sonar-project.properties`. The Phase 6.1 baseline has completed for the five backend projects on `refactor/x` at `c0e80f9`; the same-day Backoffice analysis was not refreshed because its scanner installs frozen frontend dependencies. Do not treat server startup or an unrefreshed frontend analysis as a complete six-project baseline. Keep scanner credentials out of Git.

The owner authorized fresh analysis of all six applications on 2026-12-14 during Phase 6.8. Those analyses represent the uncommitted reconstruction candidate, not an original six-project baseline or an accepted release. Current outcomes and source-verified finding dispositions are in [progress](../refactoring/progress.md). Default Sonar coverage conditions can fail when coverage reports are not imported; this is distinct from test execution and does not establish an actual 0% tested codebase. The repository's testing policy remains unchanged.

Prioritize duplication, readability, complexity and unused code. Findings are advisory: inspect source and verify actual usage before refactoring. Reuse genuinely shared behavior without coupling independent domains. Do not add abstractions or split code solely to improve metrics.

Existing ESLint, Spotless, Prettier, build and test checks remain unchanged. No additional coverage gate, architecture enforcement or automated E2E suite is introduced. See [testing policy](../06-development/testing.md).

Record the baseline only after a successful scan, including the analyzed commit, analyzer version, scope, duplication and maintainability findings, and any processing errors or exclusions. Community Build branch analysis limitations must be considered when scanning a working branch. Current detailed run evidence and unavailable Backoffice metrics remain in the Phase 6.1 progress record. No SonarQube CI gate is configured.

## Local analysis

Follow the [SonarQube workstation setup guide](../../tooling/sonarqube-setup.md) for startup, project creation, tokens, scans, optional read-only MCP and workstation migration. Use separate Maven projects and the frontend Docker scanner. Start with default Sonar way profiles; tune only based on actual findings. No automated full scan or finding-status changes by AI.
