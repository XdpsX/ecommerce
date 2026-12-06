# Local SonarQube analysis. Requires Java 25, Corepack and SonarScanner CLI on PATH.
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$oldToken = $env:SONAR_TOKEN
$oldUrl = $env:SONAR_HOST_URL
Push-Location $root
try {
    if (Test-Path '.env') {
        foreach ($line in Get-Content '.env') {
            if ($line -match '^\s*(SONAR_TOKEN|SONAR_HOST_URL)\s*=\s*(.*?)\s*$') {
                $name = $Matches[1]
                $value = $Matches[2].Trim().Trim('"').Trim("'")
                if (-not [Environment]::GetEnvironmentVariable($name, 'Process')) {
                    [Environment]::SetEnvironmentVariable($name, $value, 'Process')
                }
            }
        }
    }
    if (-not $env:SONAR_HOST_URL) { $env:SONAR_HOST_URL = 'http://localhost:9002' }
    if (-not $env:SONAR_TOKEN) { throw 'Set SONAR_TOKEN in root .env or the process environment.' }
    $uri = [Uri]$env:SONAR_HOST_URL
    if (-not $uri.IsLoopback -or $uri.Scheme -notin @('http','https')) {
        throw 'This local scanner requires a loopback SonarQube URL.'
    }
    $scanner = Get-Command sonar-scanner -ErrorAction Stop
    $status = Invoke-RestMethod ($env:SONAR_HOST_URL.TrimEnd('/') + '/api/system/status')
    if ($status.status -ne 'UP') { throw 'SonarQube is not ready.' }

    foreach ($service in @('identity','ecommerce','media','notification','backoffice-bff')) {
        Push-Location (Join-Path $root "services/$service")
        try {
            Write-Host "Compiling $service"
            & .\mvnw.cmd -B --no-transfer-progress '-DskipTests' '-Dspotless.skip=true' clean compile dependency:copy-dependencies '-DincludeScope=compile' '-DoutputDirectory=target/sonar-libs'
            if ($LASTEXITCODE -ne 0) { throw "Compilation failed: $service" }
        } finally { Pop-Location }
    }

    Push-Location (Join-Path $root 'web/backoffice')
    try {
        & corepack pnpm install --frozen-lockfile
        if ($LASTEXITCODE -ne 0) { throw 'Frontend dependency installation failed.' }
    } finally { Pop-Location }

    & $scanner.Source
    if ($LASTEXITCODE -ne 0) { throw 'SonarScanner failed.' }
    Write-Host 'Analysis submitted. Check the SonarQube background task and dashboard for completion.'
} finally {
    $env:SONAR_TOKEN = $oldToken
    $env:SONAR_HOST_URL = $oldUrl
    Pop-Location
}
