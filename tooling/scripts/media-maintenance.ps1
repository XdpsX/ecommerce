param(
    [Parameter(Mandatory = $true)][ValidateSet('inventory', 'migrate', 'export-classification', 'validate-classification', 'classify', 'export-public-delivery', 'plan-public-transition', 'prepare-public-transition', 'verify-public-transition', 'apply-public-transition', 'status-public-transition', 'validate')]
    [string]$Operation,
    [int]$Target,
    [string]$ExpectedTarget,
    [string]$PlanHash,
    [string]$Manifest,
    [string]$Journal,
    [string]$Actor,
    [string]$Output,
    [switch]$Apply
)

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$wrapper = Join-Path $repoRoot 'services/media/mvnw.cmd'
$pom = Join-Path $repoRoot 'services/media/pom.xml'
$classes = Join-Path $repoRoot 'services/media/target/classes'
$classpathFile = Join-Path $repoRoot 'services/media/target/media-maintenance-classpath.txt'

if (-not $env:MEDIA_DB_URL -or (-not $env:MEDIA_DB_USER -and -not $env:MEDIA_DB_USERNAME) -or -not $env:MEDIA_DB_PASSWORD) {
    throw 'Set MEDIA_DB_URL, MEDIA_DB_USER (or MEDIA_DB_USERNAME) and MEDIA_DB_PASSWORD in the process environment.'
}

Push-Location $repoRoot
try {
    & $wrapper -B --no-transfer-progress -f $pom -DskipTests package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & $wrapper -B --no-transfer-progress -f $pom "-Dmdep.outputFile=$classpathFile" -DincludeScope=runtime dependency:build-classpath
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $arguments = @('-Operation', $Operation)
    if ($Target) { $arguments += @('-Target', "$Target") }
    if ($ExpectedTarget) { $arguments += @('-ExpectedTarget', $ExpectedTarget) }
    if ($PlanHash) { $arguments += @('-PlanHash', $PlanHash) }
    if ($Manifest) { $arguments += @('-Manifest', (Resolve-Path -LiteralPath $Manifest).Path) }
    if ($Journal) { $arguments += @('-Journal', [System.IO.Path]::GetFullPath($Journal)) }
    if ($Actor) { $arguments += @('-Actor', $Actor) }
    if ($Output) { $arguments += @('-Output', [System.IO.Path]::GetFullPath($Output)) }
    if ($Apply) { $arguments += '-Apply' }
    $runtimeClasspath = "$classes;$(Get-Content -LiteralPath $classpathFile -Raw)"
    & java -cp $runtimeClasspath com.ecommerce.media.asset.adapter.maintenance.MediaMaintenance @arguments
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
