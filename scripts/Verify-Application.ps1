param(
    [switch]$WithDatabase,
    [switch]$Offline,
    [string]$MavenRepository
)
$ErrorActionPreference = 'Stop'
$repositoryRoot = Split-Path $PSScriptRoot -Parent

function Invoke-CheckedCommand {
    param([string]$Executable, [string[]]$CommandArguments)
    $command = (Get-Command $Executable -CommandType Application -ErrorAction Stop).Source
    $previousPreference = $ErrorActionPreference
    try {
        # PowerShell 5 treats native stderr warnings as errors.
        $ErrorActionPreference = 'Continue'
        & $command @CommandArguments
        $commandExit = $LASTEXITCODE
    } finally { $ErrorActionPreference = $previousPreference }
    if ($commandExit -ne 0) { throw "$Executable failed with exit code $commandExit. Verification is incomplete." }
}

$previousDatabaseUrl = $env:TEST_DATABASE_URL
Push-Location $repositoryRoot
try {
    if ($WithDatabase) {
        if ($env:TEST_DATABASE_URL -notmatch '^jdbc:postgresql:' -or
                $env:TEST_DATABASE_URL -match '(?i)[?&](currentSchema|options|user|password)=' -or
                -not $env:TEST_DATABASE_USERNAME -or -not $env:TEST_DATABASE_PASSWORD) {
            throw 'Supply TEST_DATABASE_URL/USERNAME/PASSWORD for a test PostgreSQL database. The test creates and removes its own schema.'
        }
    } else {
        Remove-Item Env:TEST_DATABASE_URL -ErrorAction SilentlyContinue
    }
    $mavenArguments = @('-B', '-f', (Join-Path $repositoryRoot 'pom.xml'))
    if ($Offline) { $mavenArguments += '-o' }
    if ($MavenRepository) { $mavenArguments += ('-Dmaven.repo.local=' + [IO.Path]::GetFullPath($MavenRepository)) }
    $mavenArguments += @('clean', 'verify')
    $mavenExecutable = if (Get-Command 'mvn.cmd' -ErrorAction SilentlyContinue) { 'mvn.cmd' } else { 'mvn' }
    Invoke-CheckedCommand $mavenExecutable $mavenArguments

    foreach ($module in @('identity-service', 'operations-service', 'notification-service', 'api-gateway', 'launcher')) {
        $reports = @(Get-ChildItem -LiteralPath (Join-Path $repositoryRoot "$module/target/surefire-reports") -Filter 'TEST-*.xml' -File)
        if (-not $reports.Count) { throw "No test reports for $module." }
    }
    if ($WithDatabase) {
        $report = Join-Path $repositoryRoot 'operations-service/target/surefire-reports/TEST-org.transport.service.OperationsSchemaPostgresTest.xml'
        $suite = ([xml](Get-Content -LiteralPath $report -Raw)).testsuite
        if ([int]$suite.tests -le 0 -or [int]$suite.skipped -ne 0) {
            throw 'The Operations PostgreSQL suite did not run.'
        }
    }

    $pnpmExecutable = if (Get-Command 'pnpm.cmd' -ErrorAction SilentlyContinue) { 'pnpm.cmd' } else { 'pnpm' }
    Invoke-CheckedCommand $pnpmExecutable @('--dir', 'frontend', 'run', 'build:distributed')
    Invoke-CheckedCommand $pnpmExecutable @('--dir', 'frontend/shell', 'run', 'lint')
    Invoke-CheckedCommand 'node' @('scripts/Test-FrontendRender.mjs')
    Invoke-CheckedCommand 'node' @('--experimental-vm-modules', 'scripts/Test-MicrofrontendModules.mjs')
    Invoke-CheckedCommand 'node' @('--experimental-vm-modules', 'scripts/Test-NotificationSession.mjs')
    Invoke-CheckedCommand 'node' @('scripts/Test-MicrofrontendPreview.mjs')
    Invoke-CheckedCommand 'node' @('scripts/Test-DevelopmentGateway.mjs')
    Invoke-CheckedCommand 'node' @('--test', 'functions/trip-manifest/handler.test.mjs')
    Write-Output 'Maven and frontend checks passed. Docker and end-to-end business acceptance require a running stack.'
} finally {
    $env:TEST_DATABASE_URL = $previousDatabaseUrl
    Pop-Location
}
