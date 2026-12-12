# Using the Transport API

Use `/api` on the frontend URL printed by the startup script. Through the gateway, Swagger UI is available at `/api/docs/<service>/swagger-ui/index.html` and OpenAPI JSON at `/api/docs/<service>/v3/api-docs`, where `<service>` is `identity`, `operations` or `notifications`.

## Authentication in Swagger

1. Use **Authentication → Sign in** with an existing account.
2. Copy the returned `token` value.
3. Select **Authorize**, paste the token without adding another `Bearer` prefix, and authorize requests.
4. Use the matching role's endpoints. Signing in does not grant administrator access to client/driver accounts.

The [Bearer configuration](https://springdoc.org/) describes the contract; Spring Security and service ownership checks enforce it. Public login, client registration and future trip availability have explicit public overrides in the OpenAPI document. Other business endpoints require authentication. Existing JWTs are checked against current account status and role on every request.

## Access map

| Area | Access |
|---|---|
| `/auth/register`, `/auth/login` | Public; registration creates clients only |
| `/trips/available`, `/trips/available/{id}` | Public; future scheduled trips, no account/vehicle identifiers or manifests |
| `/users/me`, `/notifications` | Signed-in account's own profile/inbox |
| `/users`, `/vehicles`, `/trailers`, `/driver-profiles` | Administrator management |
| `/drivers/me`, `/trips/mine` | Signed-in driver |
| Trip details and passenger/cargo manifests | Administrator or assigned driver |
| Create passenger booking / package request | Active client, on an available trip |
| Booking lookup | Administrator, owning client or assigned driver |
| Package listing | Administrator sees all; client sees own requests |
| Package approval/rejection | Administrator |
| Package cancellation | Owner can cancel pending requests; approved requests require administrator |
| Payment records | Administrator; manual records only |
| `/assignments` | Deprecated administrator compatibility/history endpoints; prefer per-trip assignments |

User and vehicle IDs are legacy numeric keys. Trips, stops, trailers, bookings, packages, profiles and notifications use UUIDs. Query/path/body enums use their uppercase names. Do not substitute a numeric user/vehicle ID for a trip UUID.

## Workflow and units

Create active resources, create a draft trip with ordered stops and a departure/estimated arrival, then publish it. Publication checks resource availability and overlapping schedules. Assigning an inactive driver profile, maintenance vehicle or unavailable trailer is rejected.

Passenger pickup must precede drop-off on the same trip. Confirmed bookings reserve seats across the whole trip; segment reuse is deferred. Package dimensions are centimetres, volume is cm³, and weight is kilograms per item. The backend multiplies by quantity. Only approved packages reserve volume and weight, and both limits must fit. Capacity uses trip snapshots rather than current fleet values.

Booking/package history preserves route and schedule. Confirmed bookings or approved packages lock resource/capacity changes. Trip cancellation cancels active passenger bookings and pending/approved cargo in the same transaction as stored notifications. Repeated booking cancellation and notification mark-read do not create duplicate effects.

Prices are one total amount per booking/request, with an explicit three-letter currency. Payment status is `UNPAID` or `PAID`; it does not reserve/release capacity or process online payments. Cancellation has its own booking/package status.

See [passenger workflows](trips-and-bookings.md), [cargo workflows](packages-trailers-notifications.md), and [local demo personas](demo-data.md).

## Error contract

Errors contain `timestamp`, `status`, `error`, `message` and `path`. Validation errors can also contain `fieldErrors`, mapping field paths to messages. SQL details and stack traces are not returned to clients.

| HTTP status | Meaning |
|---|---|
| 400 | Invalid input, malformed JSON/UUID/enum, or prohibited lifecycle action |
| 401 | Missing/invalid token, inactive account or failed login; includes `WWW-Authenticate: Bearer` |
| 403 | Authenticated account lacks role or ownership |
| 404 | Resource/route missing; another recipient's notification is also hidden behind 404 |
| 405 | Unsupported HTTP method; `Allow` identifies supported methods |
| 409 | Capacity, overlap, duplicate data, retained history or concurrent-update conflict |
| 415 | Unsupported request content type |
| 500 | Unexpected server error with a generic response |

Use `Content-Type: application/json` for JSON bodies. A valid token does not override ownership or capacity rules. A CORS rejection is distinct from login failure: `CORS_ALLOWED_ORIGINS` must contain the browser's exact origin, including its port. The development server proxies same-origin `/api` requests to the gateway and supports frontend port fallback automatically. Direct cross-origin API clients must use an allowed origin.
