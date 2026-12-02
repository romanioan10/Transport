# Baseline application analysis

Source baseline: `Backend/src`, `frontend/src`, the original Maven/Vite manifests,
Compose file, tests, PRD, handoff and coursework gap analysis. Generated output is
not treated as authoritative. There were no tracked source changes at the start
of this migration. Existing ignored local settings, caches, environments and
database volumes were preserved.

## Backend inventory and destination

| Baseline area | Controllers | Services / persistence | Migration destination |
|---|---|---|---|
| Authentication | AuthController | AuthService, JwtService, CustomUserDetailsService, UserRepository | Identity |
| Accounts and self-service | UserController | UserService, AccountProfileService; User, ClientProfile | Identity |
| Driver operational profile | DriverProfileController | DriverProfileService; DriverProfile | Identity; credential-free operational projection in Operations |
| Fleet | VehicleController, TrailerController | VehicleService, TrailerService; Vehicle, Trailer | Operations |
| Standing driver/vehicle allocation | AssignmentController, DriverController | AssignmentService, DriverService; UserVehicle with history | Operations; retained legacy API |
| Trips and stops | TripController | TripService; Trip, TripStop, embedded Location | Operations |
| Passenger reservations/payment ledger | BookingController | BookingService; Booking, BookingStatus, PaymentStatus | Operations |
| Parcel requests/payment ledger | PackageController | PackageService; PackageRequest, PackageItem, PackageStatus | Operations |
| Stored notifications | NotificationController | NotificationService; Notification recipient relationship | Notifications; scalar recipient ID and Kafka inbox replace JPA user relationship |

Baseline DTOs expose separate public `TripDto`, operational `TripDetailsDto`,
`BookingDto`, `PackageDto`, `UserDto`, fleet/driver/assignment DTOs and validated
request records. DTO conversion already limits contacts according to booking or
parcel state; service ownership checks precede protected projections. These
contracts and existing frontend API paths were retained.

Repositories provide role/status searches, active-assignment/history queries,
pessimistic trip/resource locking, overlap queries, and capacity sums. Those
repositories remain local to Operations except account/profile repositories
owned by Identity. No repository or JPA artifact is exported between projects.

## Model relationships and transactional dependencies

Numeric identities are used for User, Vehicle and UserVehicle. UUID base entities
provide created/updated timestamps for other aggregates. A trip references one
driver, one vehicle and an optional trailer and owns ordered trip stops. Bookings
reference a client, a trip and pickup/drop-off stops. Packages reference a client
and trip and own item rows. Locations are embedded, copied per use. UserVehicle
stores assignment timestamps/history. Notifications originally reference User.

Trip publication checks future schedule, origin/destination ordering, active
resources, complete capacity snapshots and resource overlap. Confirmed bookings
reserve whole-trip seats; approved parcels reserve whole-trip volume/weight.
The services serialize decisions through the trip row. Driver/vehicle/trailer
changes are restricted when capacity is in use. Cancelling a trip updates its
active bookings/parcels and notification records in one transaction.

Splitting these transport entities across independently writable databases would
break the current atomic rules and require a reservation protocol/saga. Retaining
them in one bounded transport context is the smallest appropriate architecture.
Identity/password administration and notification delivery do not require that
same transaction boundary and are the selected extractions.

## Security and dependencies

The baseline is Java 21 / Spring Boot 4.0.1 with MVC, JPA, PostgreSQL, validation,
Security, Actuator, Lombok, JJWT 0.11.5, Springdoc 3.1.0, JUnit and Mockito.
It has no functioning external API integration, message broker, stream, FaaS,
microfrontend runtime or server-push channel. Manual price/payment status is a
ledger, not external payment processing. Do not describe optional GPS, Maps,
mail delivery, native mobile or automatic pricing from the PRD as implemented.

Registration always creates CLIENT accounts. Login compares BCrypt hashes and
rejects disabled users. JWTs contain an email subject; the filter validates the
signature/expiry and reloads current role/status. Security is stateless with
ADMIN/DRIVER/CLIENT method restrictions. Public trip DTOs omit private manifests.
Protected lookups enforce client ownership or assigned-driver access. Configured
CORS supports bearer headers; CSRF cookies/sessions are not used.

The migration preserves issuer behavior and routes but moves credential storage
to Identity. Gateway and downstream services validate through that issuer instead
of sharing its password database or signing secret. An internal API supplies
contact data; a separate service token controls that interface.

## Frontend inventory

React 19 / React Router 7 / TypeScript / Vite 8 uses AuthProvider, ToastProvider,
AppLayout and ProtectedRoute. Central fetch helpers attach Bearer headers and
normalize JSON errors. `useResource` performs query loading/refresh and formatting
helpers provide consistent units, dates, routes and display names.

Screens: AuthPage, OverviewPage, TripsPage, TripFormPage, TripDetailsPage,
BookingsPage, PackagesPage, FleetPage, TrailersPage, PeoplePage, AssignmentsPage,
DriverOperationsPage, ProfilePage and NotificationsPage. Journeys receives trip,
booking and parcel screens; Management receives staff/resource screens; Account
receives profile/inbox; Shell retains auth, dashboard, layout and providers.
Shared hooks/API/UI/formatting source is reused across builds. Remote pages import
singleton runtime React/router/auth/toast contracts. There is no static shell
dependency on remote page implementations.

## Reuse, changes and retirement gates

Reused: transport rules, DTOs/paths, views/forms, styling, role guards, account
bootstrap, BCrypt/JWT logic and domain tests. Removed from extracted projects:
cross-domain account writes in Operations, credential fields in contact models,
local notification entity/repository and port-fallback behavior. Services now
fail on a port collision instead of silently selecting another port.

Changed deliberately: stored notification creation becomes asynchronous inbox
delivery; Flyway replaces schema update for new service databases; account
authorization uses live issuer API checks; inbox references scalar user IDs;
frontend route modules load remotely. Transport transactions retain their behavior.
The useful manifest function is a derived view of existing trip data, not a new
unrelated business domain. UI account-removal wording is aligned with retained
soft-disable behavior and history preservation.

The original applications remain solely for acceptance comparison and rollback.
They are outside the root aggregator/default Compose deployment. Removing them,
and migrating any live data, are gated on successful full-stack and data-cutover
verification. The [plan](migration-plan.md) records the review before extraction.
