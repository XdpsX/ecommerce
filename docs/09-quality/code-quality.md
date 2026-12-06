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
