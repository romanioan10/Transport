param(
    [switch]$WithDatabase,
    [switch]$Offline,
    [string]$MavenRepository
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = if ($PSScriptRoot) { Split-Path $PSScriptRoot -Parent } else { (Get-Location).Path }
$repositoryRoot = [IO.Path]::GetFullPath($repositoryRoot)
$buildDirectory = [IO.Path]::GetFullPath((Join-Path $repositoryRoot '.verification/maven-build'))
if (-not $buildDirectory.StartsWith($repositoryRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Verification build output must remain inside this workspace.'
}
$verificationRoot = Join-Path $repositoryRoot '.verification'
if ((Test-Path -LiteralPath $verificationRoot) -and
        ((Get-Item -LiteralPath $verificationRoot).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'Verification output must not be a symbolic link or junction.'
}
if ((Test-Path -LiteralPath $buildDirectory) -and
        ((Get-Item -LiteralPath $buildDirectory).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
    throw 'Verification output must not be a symbolic link or junction.'
}

function Invoke-CheckedCommand {
    param([string]$Executable, [string[]]$CommandArguments)
    $command = (Get-Command $Executable -CommandType Application -ErrorAction Stop).Source
    $previousPreference = $ErrorActionPreference
    try {
        # PowerShell 5 treats native stderr warnings as errors even when the command succeeds.
        $ErrorActionPreference = 'Continue'
        & $command @CommandArguments
        $commandExit = $LASTEXITCODE
    } finally { $ErrorActionPreference = $previousPreference }
    if ($commandExit -ne 0) { throw "$Executable failed with exit code $commandExit. Verification is incomplete." }
}

$environmentNames = @('TEST_DATABASE_URL', 'TEST_DATABASE_USERNAME', 'TEST_DATABASE_PASSWORD')
$previousEnvironment = @{}
foreach ($name in $environmentNames) { $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }

Push-Location $repositoryRoot
try {
    if ($WithDatabase) {
        if ([string]::IsNullOrWhiteSpace($env:TEST_DATABASE_URL)) {
            $settings = @{}
            $localEnvironment = Join-Path $repositoryRoot 'Backend/.env'
            if (-not (Test-Path -LiteralPath $localEnvironment)) { throw 'Set TEST_DATABASE_URL/USERNAME/PASSWORD, or initialize Backend/.env for the local PostgreSQL instance.' }
            foreach ($line in Get-Content -LiteralPath $localEnvironment) {
                if ($line -match '^([A-Z_]+)=(.*)$') { $settings[$matches[1]] = $matches[2] }
            }
            $port = if ($settings.POSTGRES_PORT) { $settings.POSTGRES_PORT } else { '5432' }
            $databaseName = if ($settings.POSTGRES_DB) { $settings.POSTGRES_DB } else { 'logistics' }
            $env:TEST_DATABASE_URL = "jdbc:postgresql://127.0.0.1:$port/$databaseName"
            $env:TEST_DATABASE_USERNAME = if ($settings.POSTGRES_USER) { $settings.POSTGRES_USER } else { 'myuser' }
            $env:TEST_DATABASE_PASSWORD = if ($settings.POSTGRES_PASSWORD) { $settings.POSTGRES_PASSWORD } else { 'secret' }
        }
        if ($env:TEST_DATABASE_URL -notmatch '^jdbc:postgresql:' -or
                $env:TEST_DATABASE_URL -match '(?i)[?&](currentSchema|options|user|password)=') {
            throw 'Use a PostgreSQL test URL without schema/options/credentials in the URL; supply credentials through TEST_DATABASE_USERNAME/PASSWORD.'
        }
        Write-Output 'PostgreSQL checks enabled; suites create and remove uniquely named test schemas. Credentials are not printed.'
    } else {
        Remove-Item Env:TEST_DATABASE_URL -ErrorAction SilentlyContinue
        Write-Output 'Running non-database checks. Add -WithDatabase to include real PostgreSQL and HTTP workflows.'
    }

    $mavenArguments = @('-B', '-f', (Join-Path $repositoryRoot 'Backend/pom.xml'), "-Dtransport.build-directory=$buildDirectory")
    if ($Offline) { $mavenArguments += '-o' }
    if ($MavenRepository) { $mavenArguments += ('-Dmaven.repo.local=' + [IO.Path]::GetFullPath($MavenRepository)) }
    $mavenArguments += @('clean', 'test')
    $mavenExecutable = if (Get-Command 'mvn.cmd' -ErrorAction SilentlyContinue) { 'mvn.cmd' } else { 'mvn' }
    Invoke-CheckedCommand $mavenExecutable $mavenArguments

    $reports = @(Get-ChildItem -LiteralPath (Join-Path $buildDirectory 'surefire-reports') -Filter 'TEST-*.xml' -File)
    if (-not $reports.Count) { throw 'Maven produced no test reports.' }
    $suites = @($reports | ForEach-Object { ([xml](Get-Content -LiteralPath $_.FullName -Raw)).testsuite })
    if ($WithDatabase) {
        foreach ($className in @('org.transport.service.VehicleDeletionPostgresTest',
                'org.transport.service.TripsAndBookingsPostgresTest', 'org.transport.integration.MonolithHttpPostgresTest')) {
            $suite = @($suites | Where-Object { $_.name -eq $className })
            if ($suite.Count -ne 1 -or [int]$suite[0].tests -le 0 -or [int]$suite[0].skipped -ne 0) {
                throw "Required PostgreSQL suite $className is missing or skipped. Verification is incomplete."
            }
        }
    }

    Push-Location (Join-Path $repositoryRoot 'frontend')
    try {
        $npmExecutable = if (Get-Command 'npm.cmd' -ErrorAction SilentlyContinue) { 'npm.cmd' } else { 'npm' }
        Invoke-CheckedCommand $npmExecutable @('run', 'build')
        Invoke-CheckedCommand $npmExecutable @('run', 'lint')
    } finally { Pop-Location }
    Invoke-CheckedCommand 'node' @((Join-Path $repositoryRoot 'scripts/Test-FrontendRender.mjs'))
    Write-Output 'Requested Maven and frontend checks passed. This command does not certify Docker images or browser interaction.'
} finally {
    foreach ($name in $environmentNames) { [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process') }
    Pop-Location
}
