# Public API and browser integration contracts

All public REST routes use `/api` through NGINX and the gateway. JSON errors carry
HTTP status and a `message`; MVC errors additionally carry timestamp, error name,
path and optional validation field errors. Gateway/identity-unavailable responses
use the same status/message core. A Bearer JWT is required except registration,
login, public available-trip reads, health and API documentation.

| Routes | Owner | Access |
|---|---|---|
| `POST /auth/register`, `POST /auth/login` | Identity | Public; registration always CLIENT |
| `/users/me` GET/PUT | Identity | Current authenticated account |
| `/users`, `/users/{id}`, role/status/profile operations | Identity | ADMIN |
| `/driver-profiles` | Identity | ADMIN |
| `/drivers/me` | Operations | DRIVER; legacy vehicle summary |
| `/vehicles`, `/trailers`, `/assignments` | Operations | ADMIN |
| `/trips/available`, `/trips/available/{id}` GET | Operations | Public, limited DTO |
| `/trips` and trip modification | Operations | ADMIN |
| `/trips/mine`, trip operational details/status | Operations | Assigned DRIVER or ADMIN as appropriate |
| `/bookings`, `/bookings/mine`, cancellation | Operations | CLIENT ownership / ADMIN management |
| `/package-requests` and status/payment | Operations | CLIENT ownership / ADMIN review |
| `POST /trips/{id}/manifest` | Operations | ADMIN or assigned DRIVER; returns 202 `{id,status}` |
| `GET /reports/{id}` | Operations | ADMIN or driver currently assigned to report's trip |
| `/notifications` GET | Notifications | Recipient inbox only |
| `/notifications/{id}/read` PUT | Notifications | Recipient only; foreign IDs return 404 |
| `/notifications/stream` GET | Notifications | Authenticated SSE, `Last-Event-ID` cursor |

Full request DTOs and method restrictions are defined by controllers and each
service's OpenAPI JSON. Existing ID types remain numeric for users/vehicles and
UUID for trips/stops/bookings/packages/trailers/notifications/reports. Locations
remain structured values; volume is cm³ and weight is kg. Payments are manual
bookkeeping, not a payment-provider integration.

Internal `GET /api/internal/directory` is Identity-only. It requires the
`X-Service-Token` header, returns credential-free contact/driver availability
records and has no public gateway route. Never expose it as a browser endpoint.

SSE messages have event name `notification`, numeric `id`, and a JSON notification
DTO matching the inbox REST API. The client reconnects with its own cursor. The
connection lasts at most 55 seconds so every new connection revalidates token and
account. UI resources subscribe to `transport:notification` browser events.

Frontend entrypoints are `/mfe/journeys/remote.js`,
`/mfe/management/remote.js`, `/mfe/account/remote.js`. Named page exports are loaded
by `shell/src/App.tsx`; missing exports fail the artifact-link test. Runtime
imports resolve to `/shared/react.js`, `jsx.js`, `dom.js`, `router.js`, `auth.js`,
`toast.js` and their relative chunks. These URLs are deployment contracts. Shared
auth exports `AuthContext` and `useAuth`, toast exports its matching context/hook.
Only the shell provides those contexts. CSS comes from the shell, preserving one
visual design. Keep shared exports compatible when deploying a remote separately.
