$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$mavenWrapper = Join-Path $repoRoot 'services/ecommerce/mvnw.cmd'
$ecommercePom = Join-Path $repoRoot 'services/ecommerce/pom.xml'
$codegenPom = Join-Path $repoRoot 'tooling/jooq-codegen/pom.xml'
$generatedSources = Join-Path $repoRoot 'services/ecommerce/target/generated-sources/jooq'

$mediaMaven = Join-Path $repoRoot 'services/media/mvnw.cmd'
$mediaPom = Join-Path $repoRoot 'services/media/pom.xml'
$mediaOutput = Join-Path $repoRoot 'services/media/target/generated-sources/jooq'

Push-Location $repoRoot
try {
    & $mavenWrapper -B -f $ecommercePom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $identityWrapper = Join-Path $repoRoot 'services/identity/mvnw.cmd'
    $identityPom = Join-Path $repoRoot 'services/identity/pom.xml'
    & $identityWrapper -B -f $identityPom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityWrapper -B --no-transfer-progress -f $codegenPom verify "-Dit.test=IdentityJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$(Join-Path $repoRoot 'services/identity/target/generated-sources/jooq')"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityWrapper -B --no-transfer-progress -f $identityPom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B -f $mediaPom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B --no-transfer-progress -f $codegenPom verify "-Dit.test=MediaJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$mediaOutput"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B --no-transfer-progress -f $mediaPom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mavenWrapper -B -f $codegenPom verify "-Dit.test=EcommerceJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$generatedSources"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mavenWrapper -B --no-transfer-progress -f $ecommercePom verify
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
