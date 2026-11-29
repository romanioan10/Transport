param(
    [string]$BaseUrl = 'http://localhost:8080/api',
    [string]$AdminEmail = 'admin@admin.com',
    [string]$AdminPassword = $env:TRANSPORT_ADMIN_PASSWORD,
    [string]$DemoPassword = $env:TRANSPORT_DEMO_PASSWORD
)

$ErrorActionPreference = 'Stop'
$BaseUrl = $BaseUrl.TrimEnd('/')
$apiUri = [Uri]$BaseUrl
if (-not $apiUri.IsLoopback -or $apiUri.Scheme -notin @('http', 'https')) {
    throw 'Demo seeding is limited to the local development API.'
}
if ([string]::IsNullOrWhiteSpace($AdminPassword)) {
    throw 'Supply the current administrator password through TRANSPORT_ADMIN_PASSWORD.'
}
$repositoryRoot = if ($PSScriptRoot) { Split-Path $PSScriptRoot -Parent } else { (Get-Location).Path }
$statePath = Join-Path $repositoryRoot '.verification/demo-seed-state.json'
$credentialsPath = Join-Path $repositoryRoot 'Backend/.env.demo'
$groups = @('users', 'vehicles', 'trailers', 'trips', 'bookings', 'packages', 'steps')
$state = @{ version = 1; baseUrl = $BaseUrl; complete = $false }
foreach ($group in $groups) { $state[$group] = @{} }
try { $zone = [TimeZoneInfo]::FindSystemTimeZoneById('GTB Standard Time') }
catch { $zone = [TimeZoneInfo]::FindSystemTimeZoneById('Europe/Bucharest') }
if (Test-Path -LiteralPath $statePath) {
    $saved = Get-Content -LiteralPath $statePath -Raw | ConvertFrom-Json
    if ($saved.version -ne 1 -or $saved.baseUrl -ne $BaseUrl) { throw 'The demo manifest belongs to a different seed version or API.' }
    $state.baseDate = $saved.baseDate
    $state.complete = [bool]$saved.complete
    foreach ($group in $groups) {
        foreach ($property in $saved.$group.PSObject.Properties) { $state[$group][$property.Name] = $property.Value }
    }
} else {
    $state.baseDate = [TimeZoneInfo]::ConvertTime([DateTimeOffset]::Now, $zone).ToString('yyyy-MM-dd')
}

function Save-State {
    $null = [IO.Directory]::CreateDirectory((Split-Path $statePath -Parent))
    $state | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $statePath -Encoding UTF8
}
function Api {
    param([string]$Method, [string]$Path, [hashtable]$Headers = @{}, [object]$Body = $null)
    $arguments = @{ Method = $Method; Uri = "$BaseUrl$Path"; Headers = $Headers; TimeoutSec = 30 }
    if ($null -ne $Body) {
        $arguments.ContentType = 'application/json; charset=utf-8'
        $arguments.Body = [Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 20 -Compress))
    }
    $response = Invoke-RestMethod @arguments
    if ($null -ne $response) { $response }
}
function Login {
    param([string]$Email, [string]$Password)
    $result = Api POST '/auth/login' @{} @{ email = $Email; password = $Password }
    if ([string]::IsNullOrWhiteSpace($result.token)) { throw 'Login returned no token.' }
    return @{ Authorization = "Bearer $($result.token)" }
}
function Once {
    param([string]$StepName, [scriptblock]$Action)
    if (-not $state.steps.ContainsKey($StepName)) {
        & $Action | Out-Null
        $state.steps[$StepName] = $true
        Save-State
    }
}

$null = Api GET '/actuator/health'
$adminHeaders = Login $AdminEmail $AdminPassword
$admin = Api GET '/users/me' $adminHeaders
if ($admin.role -ne 'ADMIN' -or $admin.status -ne 'ACTIVE') { throw 'An active administrator is required.' }
$collections = @{ users = '/users'; vehicles = '/vehicles'; trailers = '/trailers'; trips = '/trips'; bookings = '/bookings'; packages = '/package-requests' }
$baseline = @{}
foreach ($name in $collections.Keys) { $baseline[$name] = @(Api GET $collections[$name] $adminHeaders) }

function Verify-Records {
    $current = @{}
    foreach ($name in $collections.Keys) {
        $current[$name] = @(Api GET $collections[$name] $adminHeaders)
        $currentIds = @($current[$name] | ForEach-Object { if ($name -eq 'trips') { [string]$_.trip.id } else { [string]$_.id } })
        foreach ($id in $state[$name].Values) {
            if ([string]$id -notin $currentIds) { throw "A seeded $name record is missing; the seeder will not recreate edited/deleted data automatically." }
        }
        foreach ($record in $baseline[$name]) {
            $id = if ($name -eq 'trips') { [string]$record.trip.id } else { [string]$record.id }
            if ($id -notin $currentIds) { throw "A baseline $name record is missing." }
        }
    }
    foreach ($details in $current.trips) {
        if ([string]$details.trip.id -notin @($state.trips.Values | ForEach-Object { [string]$_ })) { continue }
        if ($details.trip.remainingSeats -lt 0 -or $details.remainingCargoVolumeCm3 -lt 0 -or $details.remainingCargoWeightKg -lt 0) {
            throw 'A demo trip has negative remaining capacity.'
        }
    }
    $currentAdmin = Api GET '/users/me' $adminHeaders
    if ($currentAdmin.id -ne $admin.id -or $currentAdmin.role -ne 'ADMIN' -or $currentAdmin.status -ne 'ACTIVE') { throw 'The administrator account changed unexpectedly.' }
    foreach ($name in @('users', 'vehicles', 'trailers', 'trips', 'bookings', 'packages')) {
        Write-Output ("{0}: {1} demo records; {2} total records" -f $name, $state[$name].Count, $current[$name].Count)
    }
}

if ($state.complete) {
    Verify-Records
    Write-Output 'Existing demo dataset verified. No data, statuses, schedules or passwords were reset.'
    return
}

if (Test-Path -LiteralPath $credentialsPath) {
    $setting = Get-Content -LiteralPath $credentialsPath | Where-Object { $_ -match '^DEMO_PASSWORD=' } | Select-Object -First 1
    if (-not $setting) { throw 'The local demo credentials file has no DEMO_PASSWORD.' }
    $savedPassword = $setting.Substring('DEMO_PASSWORD='.Length)
    if ($DemoPassword -and $DemoPassword -cne $savedPassword) { throw 'The supplied demo password differs from the saved password. Existing demo passwords will not be reset.' }
    $DemoPassword = $savedPassword
} else {
    if ($state.users.Count -gt 0) { throw 'The demo credential file is missing. Restore it before resuming; passwords will not be overwritten.' }
    if ([string]::IsNullOrWhiteSpace($DemoPassword)) {
        $bytes = New-Object byte[] 18
        $random = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $random.GetBytes($bytes) } finally { $random.Dispose() }
        $DemoPassword = [Convert]::ToBase64String($bytes) + 'aA1!'
    }
    @('# Local demo accounts only. This file is ignored by Git.', "DEMO_PASSWORD=$DemoPassword",
        'DEMO_DRIVER_EMAIL=demo.andrei@transport.test', 'DEMO_CLIENT_EMAIL=demo.ana@transport.test') |
        Set-Content -LiteralPath $credentialsPath -Encoding UTF8
}
Save-State

$userDefinitions = @(
    @{ key = 'andrei'; firstName = 'Andrei'; lastName = 'Popescu'; role = 'DRIVER'; status = 'ACTIVE' },
    @{ key = 'elena'; firstName = 'Elena'; lastName = 'Ionescu'; role = 'DRIVER'; status = 'ACTIVE' },
    @{ key = 'mihai'; firstName = 'Mihai'; lastName = 'Dumitru'; role = 'DRIVER'; status = 'ACTIVE' },
    @{ key = 'radu'; firstName = 'Radu'; lastName = 'Stan'; role = 'DRIVER'; status = 'ACTIVE' },
    @{ key = 'ana'; firstName = 'Ana'; lastName = 'Marin'; role = 'CLIENT'; status = 'ACTIVE' },
    @{ key = 'bogdan'; firstName = 'Bogdan'; lastName = 'Dobre'; role = 'CLIENT'; status = 'ACTIVE' },
    @{ key = 'ioana'; firstName = 'Ioana'; lastName = 'Rusu'; role = 'CLIENT'; status = 'ACTIVE' },
    @{ key = 'vlad'; firstName = 'Vlad'; lastName = 'Georgescu'; role = 'CLIENT'; status = 'ACTIVE' },
    @{ key = 'maria'; firstName = 'Maria'; lastName = 'Petrescu'; role = 'CLIENT'; status = 'ACTIVE' },
    @{ key = 'sorin'; firstName = 'Sorin'; lastName = 'Munteanu'; role = 'CLIENT'; status = 'DISABLED' }
)
$users = @{}
foreach ($definition in $userDefinitions) {
    $key = $definition.key
    $email = "demo.$key@transport.test"
    if ($state.users.ContainsKey($key)) {
        $users[$key] = Api GET "/users/$($state.users[$key])" $adminHeaders
    } else {
        if ($baseline.users | Where-Object { $_.email -eq $email }) { throw "Demo email $email already exists outside this seed manifest; no account will be overwritten." }
        $users[$key] = Api POST '/users' $adminHeaders @{
            email = $email; password = $DemoPassword; firstName = $definition.firstName; lastName = $definition.lastName
            phoneNumber = $null; role = $definition.role; status = $definition.status
        }
        $state.users[$key] = $users[$key].id
        Save-State
    }
}
Once 'radu-inactive-profile' { Api PUT "/driver-profiles/$($users.radu.id)" $adminHeaders @{ active = $false } }

$vehicleDefinitions = @(
    @{ key = 'sprinter'; plate = 'DEMO-101'; model = 'Mercedes-Benz Sprinter (Demo)'; seats = 8; volume = 6000000; weight = 900; status = 'ACTIVE' },
    @{ key = 'transit'; plate = 'DEMO-102'; model = 'Ford Transit (Demo)'; seats = 8; volume = 5000000; weight = 800; status = 'ACTIVE' },
    @{ key = 'crafter'; plate = 'DEMO-103'; model = 'Volkswagen Crafter (Demo)'; seats = 16; volume = 4000000; weight = 750; status = 'ACTIVE' },
    @{ key = 'master'; plate = 'DEMO-104'; model = 'Renault Master (Demo)'; seats = 8; volume = 7000000; weight = 1100; status = 'ACTIVE' },
    @{ key = 'daily'; plate = 'DEMO-105'; model = 'Iveco Daily (Demo)'; seats = 8; volume = 8000000; weight = 1200; status = 'MAINTENANCE' },
    @{ key = 'trafic'; plate = 'DEMO-106'; model = 'Renault Trafic (Demo)'; seats = 8; volume = 3000000; weight = 650; status = 'INACTIVE' }
)
$vehicles = @{}
foreach ($definition in $vehicleDefinitions) {
    $key = $definition.key
    if ($state.vehicles.ContainsKey($key)) { $vehicles[$key] = Api GET "/vehicles/$($state.vehicles[$key])" $adminHeaders }
    else {
        if ($baseline.vehicles | Where-Object { $_.licensePlate -eq $definition.plate }) { throw 'A demo plate exists outside this manifest; no vehicle will be overwritten.' }
        $vehicles[$key] = Api POST '/vehicles' $adminHeaders @{
            licensePlate = $definition.plate; model = $definition.model; passengerCapacity = $definition.seats
            capacityVolume = $definition.volume; capacityWeight = $definition.weight
        }
        $state.vehicles[$key] = $vehicles[$key].id
        Save-State
    }
    if ($definition.status -ne 'ACTIVE') {
        Once "vehicle-status-$key" { Api PUT "/vehicles/$($vehicles[$key].id)/operational-status?status=$($definition.status)" $adminHeaders }
    }
}
foreach ($pair in @(@('andrei', 'sprinter'), @('elena', 'transit'), @('mihai', 'crafter'))) {
    $driverKey = $pair[0]; $vehicleKey = $pair[1]
    Once "assignment-$driverKey" { Api POST '/assignments' $adminHeaders @{ driverId = $users[$driverKey].id; vehicleId = $vehicles[$vehicleKey].id } }
}

$trailers = @{}
foreach ($definition in @(
    @{ key = 'large'; plate = 'DEMO-T01'; volume = 9000000; weight = 1200; status = 'ACTIVE' },
    @{ key = 'compact'; plate = 'DEMO-T02'; volume = 6000000; weight = 900; status = 'ACTIVE' },
    @{ key = 'service'; plate = 'DEMO-T03'; volume = 5000000; weight = 700; status = 'MAINTENANCE' }
)) {
    $key = $definition.key
    if ($state.trailers.ContainsKey($key)) {
        $trailers[$key] = Api GET '/trailers' $adminHeaders | Where-Object { [string]$_.id -eq [string]$state.trailers[$key] }
        if (-not $trailers[$key]) { throw 'A seeded trailer is missing.' }
    } else {
        if ($baseline.trailers | Where-Object { $_.registrationNumber -eq $definition.plate }) { throw 'A demo trailer exists outside this manifest.' }
        $trailers[$key] = Api POST '/trailers' $adminHeaders @{
            registrationNumber = $definition.plate; volumeCapacityCm3 = $definition.volume
            weightCapacityKg = $definition.weight; status = $definition.status
        }
        $state.trailers[$key] = $trailers[$key].id
        Save-State
    }
}

$tripDefinitions = @(
    @{ key = 'cluj-milano'; day = 1; hour = 8; duration = 22; driver = 'andrei'; vehicle = 'sprinter'; trailer = 'large'; cities = @('Cluj-Napoca', 'Oradea', 'Verona', 'Milano'); reverse = $false },
    @{ key = 'bucuresti-roma'; day = 2; hour = 6; duration = 30; driver = 'elena'; vehicle = 'transit'; cities = @('Bucuresti', 'Pitesti', 'Bologna', 'Roma'); reverse = $false },
    @{ key = 'timisoara-bologna'; day = 2; hour = 18; duration = 18; driver = 'mihai'; vehicle = 'crafter'; trailer = 'compact'; cities = @('Timisoara', 'Arad', 'Padova', 'Bologna'); reverse = $false },
    @{ key = 'milano-cluj'; day = 4; hour = 7; duration = 22; driver = 'andrei'; vehicle = 'sprinter'; trailer = 'large'; cities = @('Milano', 'Verona', 'Oradea', 'Cluj-Napoca'); reverse = $true },
    @{ key = 'roma-bucuresti'; day = 5; hour = 6; duration = 30; driver = 'elena'; vehicle = 'transit'; cities = @('Roma', 'Bologna', 'Pitesti', 'Bucuresti'); reverse = $true },
    @{ key = 'brasov-torino'; day = 5; hour = 9; duration = 26; driver = 'mihai'; vehicle = 'crafter'; trailer = 'compact'; cities = @('Brasov', 'Sibiu', 'Milano', 'Torino'); reverse = $false },
    @{ key = 'sibiu-verona'; day = 8; hour = 8; duration = 22; driver = 'andrei'; vehicle = 'sprinter'; trailer = 'large'; cities = @('Sibiu', 'Arad', 'Padova', 'Verona'); reverse = $false },
    @{ key = 'iasi-bologna-draft'; day = 10; hour = 5; duration = 30; cities = @('Iasi', 'Bacau', 'Verona', 'Bologna'); reverse = $false; draft = $true },
    @{ key = 'constanta-milano-draft'; day = 12; hour = 7; duration = 32; cities = @('Constanta', 'Bucuresti', 'Verona', 'Milano'); reverse = $false; draft = $true },
    @{ key = 'pitesti-padova-cancelled'; day = 3; hour = 18; duration = 24; driver = 'elena'; vehicle = 'master'; cities = @('Pitesti', 'Sibiu', 'Verona', 'Padova'); reverse = $false; cancel = $true }
)
$trips = @{}
foreach ($definition in $tripDefinitions) {
    $key = $definition.key
    if ($state.trips.ContainsKey($key)) { $trips[$key] = Api GET "/trips/$($state.trips[$key])" $adminHeaders }
    else {
        $localDate = [DateTime]::SpecifyKind([DateTime]::ParseExact($state.baseDate, 'yyyy-MM-dd', [Globalization.CultureInfo]::InvariantCulture), [DateTimeKind]::Unspecified).AddDays($definition.day).AddHours($definition.hour)
        $departure = [DateTimeOffset]::new($localDate, $zone.GetUtcOffset($localDate))
        $arrival = [TimeZoneInfo]::ConvertTime($departure.AddHours($definition.duration), $zone)
        $stops = @()
        for ($index = 0; $index -lt $definition.cities.Count; $index++) {
            $country = if (($index -lt 2) -xor [bool]$definition.reverse) { 'Romania' } else { 'Italy' }
            $type = if ($index -eq 0) { 'ORIGIN' } elseif ($index -eq $definition.cities.Count - 1) { 'DESTINATION' } else { 'INTERMEDIATE' }
            $stops += @{ stopOrder = $index; type = $type; location = @{
                country = $country; city = $definition.cities[$index]; addressLine = "Demo pickup point $($index + 1)"
                label = "DEMO $key"; latitude = $null; longitude = $null
            } }
        }
        $body = @{ departureDateTime = $departure.ToString('o'); estimatedArrivalDateTime = $arrival.ToString('o'); stops = $stops
            driverId = $null; vehicleId = $null; trailerId = $null }
        if ($definition.driver) { $body.driverId = $users[$definition.driver].id; $body.vehicleId = $vehicles[$definition.vehicle].id }
        if ($definition.trailer) { $body.trailerId = $trailers[$definition.trailer].id }
        $trips[$key] = Api POST '/trips' $adminHeaders $body
        $state.trips[$key] = $trips[$key].trip.id
        Save-State
    }
    if (-not $definition.draft) {
        Once "publish-$key" { Api PUT "/trips/$($state.trips[$key])/status" $adminHeaders @{ status = 'PLANNED' } }
        $trips[$key] = Api GET "/trips/$($state.trips[$key])" $adminHeaders
    }
}

$sessions = @{}
foreach ($key in @('ana', 'bogdan', 'ioana', 'vlad', 'maria', 'andrei', 'elena', 'mihai')) {
    $sessions[$key] = Login "demo.$key@transport.test" $DemoPassword
}
$bookingDefinitions = @(
    @('cluj-milano', 'ana', 2, 160, 'PAID'), @('cluj-milano', 'bogdan', 1, 80, 'UNPAID'), @('cluj-milano', 'ioana', 1, 80, 'PAID'),
    @('bucuresti-roma', 'ana', 3, 300, 'PAID'), @('bucuresti-roma', 'vlad', 2, 200, 'UNPAID'), @('bucuresti-roma', 'maria', 3, 300, 'PAID'),
    @('timisoara-bologna', 'bogdan', 4, 280, 'PAID'), @('timisoara-bologna', 'ioana', 3, 210, 'UNPAID'),
    @('milano-cluj', 'ana', 1, 85, 'UNPAID'), @('milano-cluj', 'maria', 2, 170, 'PAID'),
    @('roma-bucuresti', 'vlad', 2, 200, 'PAID'), @('roma-bucuresti', 'ioana', 1, 100, 'UNPAID'),
    @('brasov-torino', 'bogdan', 2, 180, 'PAID'), @('brasov-torino', 'maria', 1, 90, 'UNPAID'),
    @('sibiu-verona', 'ana', 2, 150, 'UNPAID'), @('sibiu-verona', 'maria', 1, 75, 'PAID'),
    @('cluj-milano', 'vlad', 1, 80, 'UNPAID', 'cancel'), @('pitesti-padova-cancelled', 'ioana', 2, 180, 'PAID')
)
foreach ($definition in $bookingDefinitions) {
    $tripKey = $definition[0]; $clientKey = $definition[1]; $key = "$tripKey-$clientKey"
    if (-not $state.bookings.ContainsKey($key)) {
        $stops = @($trips[$tripKey].trip.stops | Sort-Object stopOrder)
        $booking = Api POST '/bookings' $sessions[$clientKey] @{
            tripId = $state.trips[$tripKey]; pickupStopId = $stops[0].id; dropOffStopId = $stops[-1].id
            seatCount = $definition[2]; notes = "[DEMO $key] Sample passenger reservation."
        }
        $state.bookings[$key] = $booking.id
        Save-State
    }
    Once "booking-payment-$key" { Api PUT "/bookings/$($state.bookings[$key])/payment" $adminHeaders @{
        priceAmount = $definition[3]; currency = 'EUR'; paymentStatus = $definition[4]
    } }
    if ($definition.Count -gt 5 -and $definition[5] -eq 'cancel') {
        Once "booking-cancel-$key" { Api POST "/bookings/$($state.bookings[$key])/cancel" $sessions[$clientKey] }
    }
}

$packageDefinitions = @(
    @('cluj-milano', 'ana', 'PENDING', 60, 40, 40, 12, 2, 'Suitcases', 45, 'UNPAID'),
    @('cluj-milano', 'bogdan', 'APPROVED', 80, 60, 50, 35, 1, 'Boxed tools', 65, 'PAID'),
    @('bucuresti-roma', 'maria', 'APPROVED', 50, 40, 40, 8, 3, 'Household boxes', 55, 'PAID'),
    @('timisoara-bologna', 'ioana', 'PENDING', 120, 80, 25, 15, 1, 'Boxed bicycle', 70, 'UNPAID'),
    @('milano-cluj', 'vlad', 'PENDING', 70, 50, 30, 18, 1, 'Suitcase', 40, 'UNPAID'),
    @('roma-bucuresti', 'ana', 'APPROVED', 40, 30, 30, 10, 4, 'Books and stationery', 60, 'UNPAID'),
    @('brasov-torino', 'bogdan', 'REJECTED', 200, 160, 40, 22, 1, 'Mattress', 90, 'UNPAID'),
    @('sibiu-verona', 'maria', 'PENDING', 35, 35, 35, 5, 2, 'Gift boxes', 30, 'UNPAID'),
    @('timisoara-bologna', 'ana', 'CANCELLED', 50, 40, 35, 6, 1, 'Fragile kitchenware', 35, 'UNPAID'),
    @('brasov-torino', 'ioana', 'REJECTED', 90, 70, 60, 45, 1, 'Motor parts', 80, 'UNPAID'),
    @('pitesti-padova-cancelled', 'vlad', 'APPROVED', 60, 50, 40, 20, 1, 'Personal belongings', 50, 'UNPAID')
)
foreach ($definition in $packageDefinitions) {
    $tripKey = $definition[0]; $clientKey = $definition[1]; $key = "$tripKey-$clientKey"
    if (-not $state.packages.ContainsKey($key)) {
        $stops = @($trips[$tripKey].trip.stops | Sort-Object stopOrder)
        $package = Api POST '/package-requests' $sessions[$clientKey] @{
            tripId = $state.trips[$tripKey]; pickup = $stops[0].location; delivery = $stops[-1].location
            notes = "[DEMO $key] Fictional cargo request for local practice."
            items = @(@{ lengthCm = $definition[3]; widthCm = $definition[4]; heightCm = $definition[5]
                weightKg = $definition[6]; quantity = $definition[7]; description = $definition[8] })
        }
        $state.packages[$key] = $package.id
        Save-State
    }
    Once "package-payment-$key" { Api PUT "/package-requests/$($state.packages[$key])/payment" $adminHeaders @{
        priceAmount = $definition[9]; currency = 'EUR'; paymentStatus = $definition[10]
    } }
    if ($definition[2] -ne 'PENDING') {
        $actorHeaders = if ($definition[2] -eq 'CANCELLED') { $sessions[$clientKey] } else { $adminHeaders }
        Once "package-status-$key" { Api PUT "/package-requests/$($state.packages[$key])/status" $actorHeaders @{ status = $definition[2] } }
    }
}
Once 'cancel-demo-trip' { Api PUT "/trips/$($state.trips['pitesti-padova-cancelled'])/status" $adminHeaders @{ status = 'CANCELLED' } }
Once 'admin-read-examples' {
    $tripIds = @($state.trips.Values | ForEach-Object { [string]$_ })
    $notices = @(Api GET '/notifications' $adminHeaders | Where-Object { [string]$_.relatedEntityId -in $tripIds } | Sort-Object createdAt | Select-Object -First 2)
    foreach ($notice in $notices) { Api PUT "/notifications/$($notice.id)/read" $adminHeaders }
}
Once 'client-read-example' {
    $notice = Api GET '/notifications' $sessions.ana | Sort-Object createdAt | Select-Object -First 1
    if ($notice) { Api PUT "/notifications/$($notice.id)/read" $sessions.ana }
}

Verify-Records
$state.complete = $true
Save-State
Write-Output 'Demo dataset created through the API. Existing records and administrator credentials were preserved.'
Write-Output 'Demo login details are in ignored Backend/.env.demo; no passwords or tokens were printed.'
