# Code quality

## Duplication detection

Run from the repository root with Node and Corepack available:

```powershell
corepack pnpm dlx jscpd@5.4.0 --config .jscpd.json services web
```

The pinned CLI is fetched on demand; no global install or root Node project is required. See [jscpd configuration](https://jscpd.dev/reference/config-file).

The initial report-only configuration uses 70 tokens and 8 lines, ignores comments and whitespace, and excludes generated code, test sources and build outputs. It scans Java and frontend source formats across applications; it does not establish semantic equivalence between different languages. Reports are local under `.quality/duplication/` (JSON and HTML plus console output). Do not commit generated reports.

Review clone pairs in context before refactoring. Reuse existing behavior when it represents the same responsibility; keep independent domain behavior separate where sharing would increase coupling. Do not add abstractions solely to lower duplication metrics. No percentage threshold or CI gate is enabled yet.

Before accepting the baseline, run the pinned CLI with `--list` and `--debug` to verify formats and configuration, then run the scan. Inspect representative Java and TSX findings and confirm generated and test sources are excluded. Record the commit, tool version, scanned files, clone count and duplication percentage; tune thresholds only after reviewing actual findings. A tool failure or empty scan is not a clean result.

## Java maintainability (PMD)

Use the standalone [PMD 7.16.0 distribution](https://github.com/pmd/pmd/releases/tag/pmd_releases%2F7.16.0), extracted locally, with Java 25. No Maven lifecycle changes or extra application dependencies. From the root in PowerShell (adjust the executable path):

```powershell
$pmd = "$HOME/tools/pmd-bin-7.16.0/bin/pmd.bat"
New-Item -ItemType Directory -Force .quality/pmd | Out-Null
Get-ChildItem services -Directory | ForEach-Object {
    $source = Join-Path $_.FullName 'src/main/java'
    if (Test-Path $source) {
        & $pmd check -d $source -R tooling/quality/pmd.xml -f xml -r ".quality/pmd/$($_.Name).xml" --use-version java-25 --no-fail-on-violation
        if ($LASTEXITCODE -ne 0) { throw "PMD failed for $($_.Name)" }
    }
}
```

The shared ruleset targets cognitive/cyclomatic/NPath complexity, parameter lists, unused private methods/local variables and simple boolean returns. Source-only analysis lacks a complete dependency classpath; inspect false positives and processing errors. No automatic fixes.

## Frontend maintainability

From `web/backoffice`:

```powershell
corepack pnpm install --frozen-lockfile
New-Item -ItemType Directory -Force ../../.quality/frontend | Out-Null
corepack pnpm exec eslint src --format json --output-file ../../.quality/frontend/eslint.json
corepack pnpm dlx knip@6.52.0 --reporter json --no-exit-code | Set-Content -Encoding utf8 ../../.quality/frontend/knip.json
```

ESLint adds warning-only complexity (15), nesting depth (4), parameters (5) and nested callbacks (4) for production TypeScript. Existing lint errors remain errors. Knip uses route/test entry points and ignores generated API and route tree files as findings; verify framework discovery and dynamic references before removing code. Do not use automatic fixes. The pinned Knip CLI runs on demand without changing application dependencies.

## CI and baseline

The separate Code quality reports workflow runs on relevant PRs, integration branch pushes, refactor/x and manual dispatch. Download its three artifacts. New findings are advisory; analyzer execution failures remain visible. Existing build, formatting, lint and test workflows are unchanged. Do not require this new workflow as a merge gate until its first successful run is reviewed.

Record baseline against the exact commit: jscpd files/clones/percentage; PMD findings by service and rule plus processing errors; ESLint warnings by rule; Knip findings by category. Review representative findings for relevance, generated code exclusions and false positives. Keep raw reports ignored; record only reviewed summaries when useful. No numerical baseline exists until the tools actually run. No coverage, architecture enforcement or E2E suite is introduced.
