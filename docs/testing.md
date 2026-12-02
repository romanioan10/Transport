# Testing the monolith

This is PRD phase 10. It strengthens the existing Spring Boot/React application without extracting services or enabling migrations.

## Repeatable local checks

With JDK 21, Maven, Node.js 24 and frontend dependencies installed, run from the repository root in PowerShell:

```powershell
./scripts/Verify-Application.ps1
./scripts/Verify-Application.ps1 -WithDatabase
```

The first command runs non-database backend tests, the frontend production build, ESLint and the role-based React render checks. The second also runs the real PostgreSQL and HTTP suites. It reads the database host port/user/password from ignored `Backend/.env` when `TEST_DATABASE_URL` has not been set. It never needs the application's administrator password.

For another test database, set `TEST_DATABASE_URL`, `TEST_DATABASE_USERNAME` and `TEST_DATABASE_PASSWORD` in that terminal. The URL must not include credentials, `currentSchema` or connection `options`. The test account must be able to create/drop schemas. Credentials are restored to their previous process values after the verifier finishes and are not printed.

The verifier uses `.verification/maven-build` for generated output, preserving IntelliJ's default `Backend/target` directory. It rejects junction/symlink output directories before calling Maven clean. `transport.build-directory` is optional; ordinary Maven/Docker builds retain the default `Backend/target` directory.

When an already populated workspace cache is available, `-Offline -MavenRepository .maven-cache` selects it explicitly. This does not fetch dependencies or resolve filesystem permission errors.

The script fails on a failed command, missing reports, or a missing/skipped required PostgreSQL suite. A successful source compilation or a frontend build alone is not reported as full verification.

If local PowerShell policy prevents script-file invocation, the reviewed script can be evaluated in the current terminal from the repository root without changing execution policy:

```powershell
$verification = [scriptblock]::Create((Get-Content ./scripts/Verify-Application.ps1 -Raw))
& $verification -WithDatabase
```

## Test layers

| Suite | Tests | Scope |
|---|---:|---|
| `AdminBootstrapTest` | 4 | Explicit first-admin provisioning and configuration |
| `JwtServiceTest` | 2 | JWT configuration and expiry |
| `RestSecurityIntegrationTest` | 35 | Real MVC, JWT filter, roles, validation and service calls; mocked repositories |
| `BookingServiceTest` | 6 | Capacity, stop order, ownership and lifecycle |
| `PackageServiceTest` | 10 | Decimal quantities, independent volume/weight limits and decisions |
| `TripServiceTest` | 4 | Publication prerequisites, unavailable resources, overlaps and driver permissions |
| `VehicleStatusTest` | 2 | Maintenance/legacy status behavior |
| `PersistenceMappingTest` | 1 | All twelve JPA entities map without connecting to a database |
| `OpenApiConfigTest` | 3 | Bearer security, public overrides, error contracts and compatibility deprecation |
| `PostgresTestDatabaseTest` | 1 | Test URL and schema ownership guards |
| `VehicleDeletionPostgresTest` | 4 | Real history/foreign-key cleanup and rollback |
| `TripsAndBookingsPostgresTest` | 18 | Real seat/cargo races, overlap checks, snapshots, cancellations and transaction rollback |
| `MonolithHttpPostgresTest` | 7 | Random-port HTTP server, security, controllers, services, JPA and PostgreSQL together |

The HTTP suite uses the actual application with a guarded test datasource. It covers registration/login, public privacy, booking ownership/overbooking/payment/cancellation, independent cargo limits, non-approved cargo, inbox ownership, assigned-driver manifests/lifecycle, existing-token account/role changes, generated OpenAPI, routing errors, input errors and CORS. It creates its administrator inside its own temporary schema; no development accounts are reset.

The real HTTP approach complements the mocked MVC tests and follows Spring Boot's documented distinction between a mocked web environment and a server on a [random port](https://docs.spring.io/spring-boot/reference/testing/spring-boot-applications.html). This suite starts the context programmatically so its guarded datasource is installed before Hibernate initializes.

The frontend check `node scripts/Test-FrontendRender.mjs` renders admin, driver, client and empty dashboards with fixtures. It validates metrics and role navigation, not browser layout or interaction.

## Database isolation

Each PostgreSQL suite owns a generated schema: `vehicle_delete_test_*`, `trip_booking_test_*` or `http_test_*`. The existing suites assert their selected schema before ORM initialization. The HTTP datasource checks `current_schema()` on every connection before returning it to Hibernate, explicitly selects that same Hibernate default schema, and disables automatic SQL initialization scripts. Schema identifiers are generated internally, never interpolated from caller input. Cleanup closes application/persistence contexts before dropping only the owned schema.

Concurrency tests race real transactions for the last seat, cargo approval and resource publication. The notification rollback test installs a failure trigger only inside its temporary schema, verifies that approval/capacity/notifications all roll back, and removes the trigger in `finally`. A separate regression verifies that an invalid temporary password also rolls back an availability change.

Do not run schema generation against `public` to test the application. No demo seed or application bootstrap is needed for these suites.

## CI configuration

`.github/workflows/verify-monolith.yml` runs the verifier on a hosted Linux runner using Java 21, Node 24 and a disposable PostgreSQL 16 service. Frontend dependencies install from the existing pnpm lockfile. The workflow has read-only repository permissions and performs no deployment or publication. Its service credentials belong only to the disposable CI database; no application secrets or demo credentials are required.

Action versions follow the official [checkout](https://github.com/actions/checkout), [setup-java](https://github.com/actions/setup-java) and [setup-node](https://github.com/actions/setup-node) usage references. The workflow YAML was parsed locally; a remote Actions run has not been performed or claimed.

## Captured verification and open gates

The final standalone JUnit run on 18 November 2026 executed **97 tests, zero skipped, zero failures** against the original installed dependency JARs, including the three PostgreSQL suites. A database audit found zero remaining test schemas. Snapshots of API-visible users, vehicles, trailers, trips, bookings, packages, notifications, standing assignments and driver profiles matched their pre-test values. Frontend production build, ESLint and all four render scenarios also passed.

The normal Maven gate remains open in the restricted Windows environment: cleaning the live `Backend/target` failed, and isolated in-process/forked javac both hit `AccessDeniedException` in `WindowsPath.toRealPath` while closing dependency archive resources. The indexed temporary compiler produced class files but still reported its final close error. This is supplemental test evidence, **not a successful clean Maven build**. The verifier correctly failed at Maven rather than reporting success.

Docker image builds, remote CI, browser resize/navigation checks and dissertation screenshots remain unverified. Migrations/legacy UUID conversion remain explicitly deferred. These gates must not be marked complete based on the standalone test run.
