param(
    [Parameter(Position = 0)]
    [ValidateSet('up', 'stop', 'status', 'logs')]
    [string]$Action = 'up',
    [switch]$WithMedia
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
Push-Location -LiteralPath $repositoryRoot
try {
    if (-not (Test-Path -LiteralPath '.env' -PathType Leaf)) {
        throw 'Create the root .env from .env.example and configure local credentials first.'
    }
    $composeArgs = @('compose', '--env-file', '.env', '-f', 'infra/compose/compose.local.yml')
    if ($WithMedia -or $Action -ne 'up') { $composeArgs += @('--profile', 'media') }
    switch ($Action) {
        'up' {
            if (-not (Test-Path -LiteralPath 'secrets/identity/signing-keys.jwks' -PathType Leaf)) {
                throw 'Identity requires the existing signing key at secrets/identity/signing-keys.jwks. See infra/README.md.'
            }
            $composeArgs += @('up', '-d', '--build', '--wait', '--wait-timeout', '180')
        }
        'stop' { $composeArgs += 'stop' }
        'status' { $composeArgs += 'ps' }
        'logs' { $composeArgs += @('logs', '-f', '--tail', '100') }
    }
    $dockerCommand = Get-Command docker -CommandType Application -ErrorAction Stop | Select-Object -First 1
    # Windows PowerShell treats native stderr as an error stream when redirected.
    # Compose writes ordinary build/status progress there; its exit code decides failure.
    $previousErrorPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & $dockerCommand.Source @composeArgs 2>&1 | ForEach-Object { $_.ToString() }
        $composeExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousErrorPreference
    }
    if ($composeExitCode -ne 0) { throw "Docker Compose failed with exit code $composeExitCode." }
} finally {
    Pop-Location
}
