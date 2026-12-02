$ErrorActionPreference = 'Stop'
$destination = Join-Path (Split-Path $PSScriptRoot -Parent) '.env'
if (Test-Path -LiteralPath $destination) { Write-Output 'Existing root .env preserved.'; exit 0 }
function New-Secret {
    $bytes = New-Object byte[] 48
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes); return [Convert]::ToBase64String($bytes) } finally { $random.Dispose() }
}
$lines = @('APP_PORT=5173', 'RABBITMQ_USER=transport', 'BOOTSTRAP_ADMIN_ENABLED=false',
    'BOOTSTRAP_ADMIN_EMAIL=', 'BOOTSTRAP_ADMIN_PASSWORD=')
foreach ($name in @('POSTGRES_PASSWORD','IDENTITY_DB_PASSWORD','OPERATIONS_DB_PASSWORD',
    'NOTIFICATION_DB_PASSWORD','JWT_SECRET','SERVICE_TOKEN','RABBITMQ_PASSWORD')) {
    $lines += "$name=$(New-Secret)"
}
[IO.File]::WriteAllLines($destination, $lines, (New-Object Text.UTF8Encoding $false))
Write-Output 'Created ignored root .env with random credentials. Configure initial administrator before starting.'
