param(
    [Parameter(Mandatory = $true)][ValidateSet('inventory', 'validate-import', 'import', 'verify')]
    [string]$Operation,
    [string]$ExpectedTarget,
    [string]$ExpectedMediaTarget,
    [string]$ExpectedInventory,
    [string]$PlanHash,
    [string]$Manifest,
    [string]$InventoryManifest,
    [string]$Output,
    [string]$Actor,
    [switch]$Apply
)

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$wrapper = Join-Path $repoRoot 'services/ecommerce/mvnw.cmd'
$pom = Join-Path $repoRoot 'services/ecommerce/pom.xml'
$classes = Join-Path $repoRoot 'services/ecommerce/target/classes'
$classpathFile = Join-Path $repoRoot 'services/ecommerce/target/catalog-maintenance-classpath.txt'

if (-not $env:ECOMMERCE_DB_URL -or -not $env:ECOMMERCE_DB_USERNAME -or -not $env:ECOMMERCE_DB_PASSWORD) {
    throw 'Set ECOMMERCE_DB_URL, ECOMMERCE_DB_USERNAME and ECOMMERCE_DB_PASSWORD in the process environment.'
}

Push-Location $repoRoot
try {
    & $wrapper -B --no-transfer-progress -f $pom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & $wrapper -B --no-transfer-progress -f $pom "-Dmdep.outputFile=$classpathFile" -DincludeScope=runtime dependency:build-classpath
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $arguments = @('-Operation', $Operation)
    if ($ExpectedTarget) { $arguments += @('-ExpectedTarget', $ExpectedTarget) }
    if ($ExpectedMediaTarget) { $arguments += @('-ExpectedMediaTarget', $ExpectedMediaTarget) }
    if ($ExpectedInventory) { $arguments += @('-ExpectedInventory', $ExpectedInventory) }
    if ($PlanHash) { $arguments += @('-PlanHash', $PlanHash) }
    if ($Manifest) { $arguments += @('-Manifest', (Resolve-Path -LiteralPath $Manifest).Path) }
    if ($InventoryManifest) { $arguments += @('-InventoryManifest', (Resolve-Path -LiteralPath $InventoryManifest).Path) }
    if ($Output) { $arguments += @('-Output', [System.IO.Path]::GetFullPath($Output)) }
    if ($Actor) { $arguments += @('-Actor', $Actor) }
    if ($Apply) { $arguments += '-Apply' }
    $runtimeClasspath = "$classes;$(Get-Content -LiteralPath $classpathFile -Raw)"
    & java -cp $runtimeClasspath com.ecommerce.api.maintenance.CatalogImageMaintenance @arguments
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
