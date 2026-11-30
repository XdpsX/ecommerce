param(
    [Parameter(Mandatory = $true)]
    [string]$AdministratorId
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$envFile = Join-Path $root '.env'
$settings = @{}
if (Test-Path -LiteralPath $envFile) {
    foreach ($line in [System.IO.File]::ReadAllLines($envFile)) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)=(.*)$') {
            $settings[$Matches[1]] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
}

function Get-ConfigurationValue([string]$Name, [string]$Default) {
    $processValue = [Environment]::GetEnvironmentVariable($Name, 'Process')
    if (-not [string]::IsNullOrWhiteSpace($processValue)) { return $processValue }
    if ($settings.ContainsKey($Name) -and -not [string]::IsNullOrWhiteSpace($settings[$Name])) {
        return $settings[$Name]
    }
    return $Default
}

$parsedAdminId = [guid]::Empty
if (-not [guid]::TryParse($AdministratorId, [ref]$parsedAdminId)) {
    throw 'AdministratorId must be a UUID.'
}

$databaseUrl = Get-ConfigurationValue 'ECOMMERCE_DB_URL' 'jdbc:postgresql://localhost:5432/ecommerce'
if ($databaseUrl -notmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):(\d+)/ecommerce(?:\?.*)?$') {
    throw 'The seed only permits the local ecommerce database at localhost or 127.0.0.1.'
}
$dbHost = $Matches[1]
$dbPort = $Matches[2]
$dbUser = Get-ConfigurationValue 'ECOMMERCE_DB_USERNAME' 'ecommerce'
$dbPassword = Get-ConfigurationValue 'ECOMMERCE_DB_PASSWORD' ''
if ([string]::IsNullOrWhiteSpace($dbPassword)) {
    throw 'Set ECOMMERCE_DB_PASSWORD in the root .env or process environment.'
}

$confirmation = Read-Host 'This will add synthetic categories only to the local ecommerce database. Type ecommerce to continue'
if ($confirmation -cne 'ecommerce') { throw 'Confirmation did not match. No changes were made.' }

$psql = Get-Command psql -ErrorAction SilentlyContinue
if (-not $psql) { throw 'psql was not found. Install PostgreSQL client tools and retry.' }
$sqlFile = Join-Path $PSScriptRoot 'demo-categories.sql'
if (-not (Test-Path -LiteralPath $sqlFile)) { throw "Seed SQL was not found: $sqlFile" }

$oldPassword = [Environment]::GetEnvironmentVariable('PGPASSWORD', 'Process')
try {
    $env:PGPASSWORD = $dbPassword
    & $psql.Source --no-psqlrc --set=ON_ERROR_STOP=1 --set="admin_id=$($parsedAdminId.ToString())" `
        --host=$dbHost --port=$dbPort --username=$dbUser --dbname=ecommerce --file=$sqlFile
    if ($LASTEXITCODE -ne 0) { throw 'The Category seed was rejected. Review the database message; no partial transaction was committed.' }
} finally {
    if ($null -eq $oldPassword) { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
    else { $env:PGPASSWORD = $oldPassword }
}
