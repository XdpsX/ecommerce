$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$identityMaven = Join-Path $repoRoot 'services/identity/mvnw.cmd'
$identityPom = Join-Path $repoRoot 'services/identity/pom.xml'
$ecommerceMaven = Join-Path $repoRoot 'services/ecommerce/mvnw.cmd'
$mediaMaven = Join-Path $repoRoot 'services/media/mvnw.cmd'
$ecommercePom = Join-Path $repoRoot 'services/ecommerce/pom.xml'
$mediaPom = Join-Path $repoRoot 'services/media/pom.xml'
$codegenPom = Join-Path $repoRoot 'tooling/jooq-codegen/pom.xml'
$identityOutput = Join-Path $repoRoot 'services/identity/target/generated-sources/jooq'
$ecommerceOutput = Join-Path $repoRoot 'services/ecommerce/target/generated-sources/jooq'
$mediaOutput = Join-Path $repoRoot 'services/media/target/generated-sources/jooq'

Push-Location $repoRoot
try {
    & $identityMaven -B -f $identityPom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityMaven -B --no-transfer-progress -f $codegenPom verify "-Dit.test=IdentityJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$identityOutput"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $identityMaven -B --no-transfer-progress -f $identityPom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B -f $mediaPom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B --no-transfer-progress -f $codegenPom verify "-Dit.test=MediaJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$mediaOutput"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B --no-transfer-progress -f $mediaPom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $ecommerceMaven -B -f $ecommercePom clean
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $ecommerceMaven -B --no-transfer-progress -f $codegenPom verify "-Dit.test=EcommerceJooqCodegenIT" "-Djooq.codegen.repoRoot=$repoRoot" "-Djooq.codegen.outputDir=$ecommerceOutput"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $ecommerceMaven -B --no-transfer-progress -f $ecommercePom verify
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $ecommerceMaven -B --no-transfer-progress -f $ecommercePom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    & $mediaMaven -B --no-transfer-progress -f $mediaPom verify
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
