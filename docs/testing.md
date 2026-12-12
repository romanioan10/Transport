# Local verification

Install JDK 21, Maven 3.9+, Node 24, pnpm 10.11.0 and frontend dependencies.
Run from the repository root:

~~~powershell
pnpm --dir frontend install --frozen-lockfile
./scripts/Verify-Application.ps1
~~~

The verifier runs Maven reactor tests and packaging, all five frontend builds,
shell lint, dashboard render assertions, built-module contracts, notification
session races, preview routing, gateway discovery and manifest function tests.
It stops on failed commands or missing reports. GitHub Actions are not configured.

Individual checks:

~~~powershell
mvn -B clean verify
pnpm --dir frontend run build
pnpm --dir frontend run lint
node scripts/Test-FrontendRender.mjs
node --experimental-vm-modules scripts/Test-MicrofrontendModules.mjs
node --experimental-vm-modules scripts/Test-NotificationSession.mjs
node scripts/Test-MicrofrontendPreview.mjs
node scripts/Test-DevelopmentGateway.mjs
node --test functions/trip-manifest/handler.test.mjs
~~~

The dashboard test renders the active shell with fixtures for admin, driver,
client and empty states. Module tests link the actual distributed build artifacts.
Neither check substitutes for browser interaction or full-stack acceptance.

## PostgreSQL integration

Set TEST_DATABASE_URL (a jdbc:postgresql: URL), TEST_DATABASE_USERNAME and
TEST_DATABASE_PASSWORD for a test database, then run:

~~~powershell
./scripts/Verify-Application.ps1 -WithDatabase
~~~

The account must be able to create and drop schemas. The operations schema test
uses its own uniquely named schema and removes it afterward. The URL must not
include credentials, currentSchema or connection options. Without a database URL,
that suite is skipped; -WithDatabase requires it to run.
Use -Offline -MavenRepository .maven-cache to select an existing Maven cache.

## Running-stack acceptance

Start the application using the [root instructions](../README.md), then supply
an existing administrator's credentials in the process environment:

~~~powershell
$env:TEST_ADMIN_EMAIL='your-admin-email'
$env:TEST_ADMIN_PASSWORD='your-admin-password'
node scripts/Test-DistributedSystem.mjs
~~~

This creates test business records and exercises roles, overbooking rejection,
parcel approval, RabbitMQ/FaaS manifests, Kafka inbox delivery, notification
ownership, authenticated SSE, remote assets and gateway balancing.
Check browser navigation and notification reconnect/disconnect behavior as well.
See [verification status](verification.md) for limits on previously reported checks.
