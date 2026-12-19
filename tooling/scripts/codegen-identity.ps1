$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$identityMaven = Join-Path $repoRoot 'services/identity/mvnw.cmd'
$identityPom = Join-Path $repoRoot 'services/identity/pom.xml'
$codegenPom = Join-Path $repoRoot 'tooling/jooq-codegen/pom.xml'
$generatedSources = Join-Path $repoRoot 'services/identity/target/generated-sources/jooq'

Push-Location $repoRoot
try {
    & $identityMaven -B -f $identityPom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityMaven -B --no-transfer-progress -f $codegenPom verify "-Dit.test=IdentityJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$generatedSources"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityMaven -B --no-transfer-progress -f $identityPom verify
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
