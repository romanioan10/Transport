# Compound launches can request this prerequisite concurrently.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$mutex = [Threading.Mutex]::new($false, 'Local\TransportPlatformBackendInfrastructure')
Push-Location $root
try {
    try { $null = $mutex.WaitOne() }
    catch [Threading.AbandonedMutexException] { } # Previous launch was cancelled.
    try {
        $compose = @('compose', '--project-directory', $root, '--env-file', '.env',
                     '-f', 'docker-compose.yml', '-f', 'infrastructure/development.compose.yml')
        docker info --format '{{.ServerVersion}}'
        if ($LASTEXITCODE -ne 0) {
            docker desktop start --timeout 180
            if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        }
        docker @compose up -d --wait --wait-timeout 360 postgres kafka rabbitmq manifest-function
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        docker @compose run --rm --no-deps kafka-init
        exit $LASTEXITCODE
    }
    finally { $mutex.ReleaseMutex() }
}
finally {
    Pop-Location
    $mutex.Dispose()
}
