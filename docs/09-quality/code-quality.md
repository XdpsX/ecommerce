# Code quality

SonarQube Community Build is the local static analysis platform for Java and frontend maintainability. Start the optional quality profile as described in [local infrastructure](../../infra/README.md#optional-sonarqube).

Scanner configuration and the first successful analysis are pending. Do not treat server startup as evidence of successful analysis. Java analysis requires compiled classes; verify Java and TypeScript compatibility and generated/test source classification in the first scan. Keep scanner credentials out of Git.

Prioritize duplication, readability, complexity and unused code. Findings are advisory: inspect source and verify actual usage before refactoring. Reuse genuinely shared behavior without coupling independent domains. Do not add abstractions or split code solely to improve metrics.

Existing ESLint, Spotless, Prettier, build and test checks remain unchanged. No additional coverage gate, architecture enforcement or automated E2E suite is introduced. See [testing policy](../06-development/testing.md).

Record the baseline only after a successful scan, including the analyzed commit, analyzer version, scope, duplication and maintainability findings, and any processing errors or exclusions. Community Build branch analysis limitations must be considered when scanning a working branch. No SonarQube CI gate is configured yet.
