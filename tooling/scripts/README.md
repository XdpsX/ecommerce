# Backend Maven runner (Windows PowerShell)

For daily development of Ecommerce and Backoffice, `dev-deps.ps1 up` builds and starts PostgreSQL, Redis, Identity and Backoffice BFF in Docker. Add `-WithMedia` for category image operations. `status`, `logs` and `stop` inspect, follow or stop these dependencies; no command removes volumes. Run Ecommerce and Backoffice locally as usual. Paths resolve from the script location; Docker Desktop, root `.env` and the existing Identity key are required. See [container setup](../../infra/README.md#local--containerized-dependencies).

`seed-demo-categories.ps1` is a separate explicit local operator fixture. It accepts only the local `ecommerce` database, requires an administrator UUID and typed confirmation, and does not reset or truncate data. See the [local demo guide](../../docs/06-development/local-demo-setup.md#4-optionally-seed-local-category-examples).

Ecommerce jOOQ sources are generated from Flyway migrations in a disposable PostgreSQL 18.6 container managed by Testcontainers. For first setup, a clean build, or after a migration or managed jOOQ version changes, run `.\tooling\scripts\codegen-ecommerce.ps1`. It cleans only Ecommerce `target/`, packages Identity for Ecommerce's auth integration tests, runs the codegen harness, then verifies Ecommerce. Ordinary incremental `test` or `compile` reuses `services/ecommerce/target/generated-sources/jooq` and does not start a container. The harness requires Docker Desktop but never uses the local application database or its volumes.

These tools do not provision Shops or assign SHOP_OWNER. P2.5's approved [Shop provisioning workflow](../../docs/03-architecture/ecommerce-shop.md#authorization-and-provisioning) will receive explicit procedures in its owning implementation CR; do not substitute a hardcoded/default Shop, normal SQL account/role provisioning or destructive fixture reset. Two-Shop isolation fixtures belong to capability verification, not automatic startup seeding.

From the repository root:

```powershell
.\tooling\scripts\backend.ps1 apply
.\tooling\scripts\backend.ps1 verify -Parallel 2
.\tooling\scripts\backend.ps1 check -Parallel 4 -LogDir .logs/backend
```

- `apply` runs `spotless:apply`; `check` runs `spotless:check`; `verify` runs `mvn verify` (including Spotless check).
- `-Parallel` defaults to 1; supported values: 1–4. Services have independent Maven wrappers and `target` directories.
- Output is written to a timestamped run folder under `.logs/backend` (or the supplied `-LogDir`), with separate `<service>.stdout.log` and `<service>.stderr.log` files and a `summary.log`. These local logs are Git-ignored.
- Terminal output shows starts, completions, and the summary, not Maven's full output.
- The script attempts all services, even if one fails; its final exit code is nonzero if any service fails.
- `-LogDir` accepts an absolute path or a path relative to the repository root.

For CI, prefer a separate job per service so builds are isolated and can run in parallel.

For local SonarQube analysis, use `.\tooling\scripts\sonar.ps1` or select an application with `-Target`. See the [SonarQube setup guide](../sonarqube-setup.md).
