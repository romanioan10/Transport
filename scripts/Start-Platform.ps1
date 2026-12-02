[CmdletBinding()]
param(
    [ValidateRange(1, 65535)][int]$Port,
    [switch]$NoBuild
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
$originalPort = $env:APP_PORT
function Invoke-Compose {
    param([string[]]$CommandArguments)
    $previousPreference = $ErrorActionPreference
    try {
        # Native stderr warnings must not terminate PowerShell 5 on successful calls.
        $ErrorActionPreference = 'Continue'
        & docker compose @CommandArguments
        $composeExit = $LASTEXITCODE
    }
    finally { $ErrorActionPreference = $previousPreference }
    if ($composeExit -ne 0) { throw 'Docker Compose failed. Check Docker Desktop, root .env, and docker compose logs.' }
}
try {
    & "$PSScriptRoot/Initialize-Microservices.ps1"
    if (-not $Port) {
        $Port = 5173
        $setting = Get-Content -LiteralPath '.env' | Where-Object { $_ -match '^APP_PORT=\d+$' } | Select-Object -Last 1
        if ($setting) { $Port = [int]($setting -replace '^APP_PORT=', '') }
        if ($env:APP_PORT) { $Port = [int]$env:APP_PORT }
    }
    if ($Port -lt 1 -or $Port -gt 65535) { throw 'APP_PORT must be between 1 and 65535.' }
    # Compose cannot retry host-port allocation; choose before creating containers.
    # Reuse the port when this project's web container is already running.
    $runningWeb = Invoke-Compose -CommandArguments @('ps', '--status', 'running', '-q', 'web')
    $publishedPort = if ($runningWeb) { Invoke-Compose -CommandArguments @('port', 'web', '80') } else { '' }
    while ($publishedPort -ne "127.0.0.1:$Port") {
        $probe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $Port)
        try { $probe.Start(); break }
        catch [Net.Sockets.SocketException] {
            if ($_.Exception.SocketErrorCode -notin @([Net.Sockets.SocketError]::AddressAlreadyInUse, [Net.Sockets.SocketError]::AccessDenied) -or $Port -eq 65535) { throw }
            Write-Host "Port $Port is unavailable; trying $($Port + 1)."
            $Port++
        }
        finally { $probe.Stop() }
    }
    $env:APP_PORT = "$Port"
    $composeArguments = @('up', '--detach', '--wait', '--wait-timeout', '360')
    if (-not $NoBuild) { $composeArguments += '--build' }
    Invoke-Compose -CommandArguments $composeArguments
    Write-Host "Transport platform: http://localhost:$Port"
    Write-Host 'Stop with: docker compose stop'
}
finally {
    $env:APP_PORT = $originalPort
    Pop-Location
}
