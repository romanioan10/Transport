param(
    [Parameter(Mandatory=$true)][switch]$SourceQuiesced,
    [string]$LegacyService='transport-legacy',
    [string]$IdentityService='transport-identity',
    [string]$OperationsService='transport-operations',
    [string]$NotificationService='transport-notification'
)
$ErrorActionPreference='Stop'
if (-not $SourceQuiesced) { throw 'Stop all legacy writers and take a backup before cutover.' }
foreach($name in @($LegacyService,$IdentityService,$OperationsService,$NotificationService)) {
    if($name -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use simple PostgreSQL service aliases.' }
}
$psql=(Get-Command psql -CommandType Application -ErrorAction Stop).Source
$repository=Split-Path $PSScriptRoot -Parent
$output=Join-Path $repository ('.verification/data-cutover/'+[guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($output) | Out-Null
$utf8=New-Object Text.UTF8Encoding $false
$env:PGCLIENTENCODING='UTF8'
[Console]::OutputEncoding=$utf8
function Invoke-Sql([string]$service,[string]$sql) {
    $result=& $psql -w -X -q -A -t -v ON_ERROR_STOP=1 -d "service=$service" -c $sql
    if($LASTEXITCODE -ne 0) { throw 'PostgreSQL command failed; target cutover is incomplete.' }
    return $result
}
$account='id,email,password,first_name,last_name,phone_number,role,status,created_at,updated_at'
$contact='id,email,first_name,last_name,phone_number,role,status,created_at,updated_at'
$driver='id,user_id,active,created_at,updated_at'
$uuidTimes='created_at,updated_at'
$identity=@(
    @{Table='users';Columns=$account},
    @{Table='driver_profiles';Columns=$driver},
    @{Table='client_profiles';Columns="id,user_id,$uuidTimes"}
)
$operations=@(
    @{Table='users';Columns=$contact},@{Table='driver_profiles';Columns=$driver},
    @{Table='vehicles';Columns='id,license_plate,model,passenger_capacity,capacity_volume,capacity_weight,active,status,created_at,updated_at'},
    @{Table='user_vehicle';Columns='id,user_id,vehicle_id,active,assigned_at,unassigned_at'},
    @{Table='trailers';Columns="id,registration_number,volume_capacity_cm3,weight_capacity_kg,status,$uuidTimes"},
    @{Table='trips';Columns="id,status,departure_date_time,estimated_arrival_date_time,driver_id,vehicle_id,trailer_id,passenger_capacity,cargo_volume_capacity,cargo_weight_capacity,$uuidTimes"},
    @{Table='trip_stops';Columns="id,trip_id,stop_order,type,country,city,address_line,label,latitude,longitude,$uuidTimes"},
    @{Table='bookings';Columns="id,trip_id,client_id,pickup_stop_id,drop_off_stop_id,seat_count,status,notes,price_amount,currency,payment_status,$uuidTimes"},
    @{Table='package_requests';Columns="id,trip_id,client_id,pickup_country,pickup_city,pickup_address,pickup_label,pickup_latitude,pickup_longitude,delivery_country,delivery_city,delivery_address,delivery_label,delivery_latitude,delivery_longitude,status,notes,price_amount,currency,payment_status,$uuidTimes"},
    @{Table='package_items';Columns="id,request_id,length_cm,width_cm,height_cm,weight_kg,quantity,description,$uuidTimes"}
)
$inbox=@(@{Table='inbox';SourceTable='notifications';Columns='id,recipient_id,type,title,message,is_read,created_at,related_entity_type,related_entity_id';Select='id,recipient_id,type,title,message,"read",created_at,related_entity_type,related_entity_id'})
$targets=@(
    @{Service=$IdentityService;Tables=$identity;Sequences=@('users')},
    @{Service=$OperationsService;Tables=$operations;Sequences=@('vehicles','user_vehicle')},
    @{Service=$NotificationService;Tables=$inbox;Sequences=@()}
)
# Guard ALL targets before writing any of them. Flyway must already have run.
foreach($target in $targets) { foreach($table in $target.Tables) {
    if([long](Invoke-Sql $target.Service "select count(*) from $($table.Table)") -ne 0) {
        throw 'Cutover requires empty target tables. No existing target data was changed.'
    }
}}
foreach($target in $targets) {
    $sqlLines=@('BEGIN;')
    foreach($table in $target.Tables) {
        $sourceTable=if($table.SourceTable){$table.SourceTable}else{$table.Table}
        $selection=if($table.Select){$table.Select}else{$table.Columns}
        $csv=Join-Path $output ($target.Service+'-'+$table.Table+'.csv')
        $rows=Invoke-Sql $LegacyService "COPY (SELECT $selection FROM $sourceTable) TO STDOUT WITH (FORMAT csv, HEADER true)"
        [IO.File]::WriteAllLines($csv,[string[]]$rows,$utf8)
        $count=[long](Invoke-Sql $LegacyService "select count(*) from $sourceTable")
        $escaped=$csv.Replace('\','/').Replace("'","''")
        $sqlLines+="\copy $($table.Table)($($table.Columns)) FROM '$escaped' WITH (FORMAT csv, HEADER true)"
        $sqlLines+='DO $check$ BEGIN IF (SELECT count(*) FROM '+$table.Table+") <> $count THEN RAISE EXCEPTION 'Row count mismatch'; END IF; END "+'$check$;'
    }
    foreach($table in $target.Sequences) {
        $sqlLines+="SELECT setval(pg_get_serial_sequence('$table','id'),COALESCE((SELECT max(id) FROM $table),1),EXISTS(SELECT 1 FROM $table));"
    }
    $sqlLines+='COMMIT;'
    $script=Join-Path $output ($target.Service+'.sql')
    [IO.File]::WriteAllLines($script,$sqlLines,$utf8)
    & $psql -X -q -v ON_ERROR_STOP=1 -d "service=$($target.Service)" -f $script
    if($LASTEXITCODE -ne 0) { throw 'A target import failed. Preserve the source; inspect the target transactions before retrying.' }
}
Write-Output 'Imported service data and verified row counts. Keep legacy backup until end-to-end acceptance passes.'
