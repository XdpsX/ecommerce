# Local SonarQube analysis. Requires Java 25, Corepack and Docker Desktop.
[CmdletBinding()]
param(
    [ValidateSet('all','backend','frontend','identity','ecommerce','media','notification','backoffice-bff','backoffice')]
    [string]$Target = 'all',
    [string]$BaselineBranch = 'refactor/x',
    [switch]$AllowOtherBranch
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$oldToken = $env:SONAR_TOKEN
$oldUrl = $env:SONAR_HOST_URL
Push-Location $root
try {
    $branch = git branch --show-current
    if ($LASTEXITCODE -ne 0 -or -not $branch) { throw 'A named Git branch is required.' }
    Write-Host "Current branch: $branch; baseline: $BaselineBranch"
    if ($branch -ne $BaselineBranch -and -not $AllowOtherBranch) {
        throw 'Scan would replace the baseline. Use -AllowOtherBranch only if intentional.'
    }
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
    if (-not $env:SONAR_TOKEN) { throw 'Set SONAR_TOKEN in root .env or the process environment.' }
    $compose = @('--env-file', '.env', '-f', 'infra/compose/compose.yml', '--profile', 'quality')
    $binding = docker compose @compose port sonarqube 9000
    if ($LASTEXITCODE -ne 0 -or $binding -notmatch '^127\.0\.0\.1:(\d+)$') {
        throw 'Start the local Compose SonarQube service first.'
    }
    $expectedUrl = "http://localhost:$($Matches[1])"
    if ($env:SONAR_HOST_URL -and $env:SONAR_HOST_URL.TrimEnd('/') -ne $expectedUrl) {
        throw "SONAR_HOST_URL must match the Compose server: $expectedUrl"
    }
    $env:SONAR_HOST_URL = $expectedUrl
    $status = Invoke-RestMethod ($env:SONAR_HOST_URL.TrimEnd('/') + '/api/system/status')
    if ($status.status -ne 'UP') { throw 'SonarQube is not ready.' }

    $services = @('identity','ecommerce','media','notification','backoffice-bff')
    $selected = if ($Target -in @('all','backend')) { $services } elseif ($Target -in $services) { @($Target) } else { @() }
    foreach ($service in $selected) {
        $key = if ($service -eq 'ecommerce') { 'ecommerce-api' } else { "ecommerce-$service" }
        Push-Location (Join-Path $root "services/$service")
        try {
            Write-Host "Analyzing $service"
            & .\mvnw.cmd -B --no-transfer-progress '-DskipTests' '-Dspotless.skip=true' "-Dsonar.projectKey=$key" '-Dsonar.scanner.skipJreProvisioning=true' '-Dsonar.exclusions=**/generated/**' compile 'org.sonarsource.scanner.maven:sonar-maven-plugin:5.5.0.6356:sonar'
            if ($LASTEXITCODE -ne 0) { throw "Analysis failed: $service" }
        } finally { Pop-Location }
    }

    if ($Target -in @('all','frontend','backoffice')) {
        Push-Location (Join-Path $root 'web/backoffice')
        try {
            & corepack pnpm install --frozen-lockfile
            if ($LASTEXITCODE -ne 0) { throw 'Frontend dependency installation failed.' }
        } finally { Pop-Location }
        & docker compose --env-file .env -f infra/compose/compose.yml --profile quality-scan run --rm --no-deps sonar-scanner
        if ($LASTEXITCODE -ne 0) { throw 'Frontend analysis failed.' }
    }
    Write-Host 'Analysis submitted. Check the SonarQube background task and dashboard for completion.'
} finally {
    $env:SONAR_TOKEN = $oldToken
    $env:SONAR_HOST_URL = $oldUrl
    Pop-Location
}
