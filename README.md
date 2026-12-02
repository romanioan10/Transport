# Transport Management Platform

TransportApp manages passenger and parcel journeys: administrators plan trips and
allocate fleet resources, clients reserve seats and request parcel transport, and
drivers manage their assigned journeys. The distributed implementation preserves
the existing React screens and transport business rules.

**Migration status:** the service implementations, frontend builds, deployment
configuration and documentation are present. The root/service Maven builds and
Compose wiring were repaired on 1 December 2026 after the services moved to the
repository root. Full-stack acceptance is pending. This workspace denies
Docker-engine access and Maven dependency downloads; a
complete Docker deployment and broker/FaaS integration have **not** been certified.
See [verification evidence and remaining work](docs/verification.md).

## Repository

```text
pom.xml                         Shared Maven parent, service aggregator and run command
identity-service/               Accounts, credentials, roles, driver profiles
operations-service/             Fleet, assignments, trips, bookings, parcels, reports
notification-service/           Durable inbox, read state, authenticated SSE
api-gateway/                    Secured routing; two instances in Compose
launcher/                       Depends on service JARs; supervises independent local JVMs
Dockerfile                      Shared service image recipe, selected with SERVICE build argument
docker-compose.yml              Whole distributed stack, independent processes
frontend/
  shell/                        Navigation, authentication, dashboard, live notification bridge
  journeys/                     Trips, bookings, packages, manifest summaries
  management/                   Fleet, trailers, people, driver operations, assignments
  account/                      Profile and notification inbox
  shared/                       Single React/router/auth/toast runtime
  src/                          Original frontend retained for comparison
functions/trip-manifest/         OpenFaaS watchdog function and pure-function tests
infrastructure/                 NGINX, database initialization, native-development override
scripts/                        Setup, cutover, artifact and distributed acceptance checks
docs/                           Architecture, diagrams, API contracts, tutorial, evidence
```

Each backend module produces its own executable JAR and owns its dependencies.
The root combines shared versions, dependency management, compiler settings and
aggregation of every module's Maven lifecycle. Each module inherits directly
from this POM. The launcher declares the service artifact dependencies and starts
their separate processes. Frontend packages remain Node projects outside Maven.

## Architecture and choices

| Component | Responsibility and data ownership |
|---|---|
| Identity | PostgreSQL `identity`; account/password/profile authority, BCrypt, JWT issuer, live token validation |
| Operations | PostgreSQL `operations`; transport aggregates, credential-free contact projection, event outbox and manifest jobs |
| Notifications | PostgreSQL `notification`; inbox deduplication and user-scoped read/SSE delivery |
| Gateway | Stateless Spring Cloud Gateway; issuer validation, explicit route allowlist, instance response header |
| NGINX | Only public entry point; balances two gateways and serves independently deployed frontend applications |
| Manifest function | Stateless OpenFaaS classic-watchdog runtime, starts the Node handler for each invocation |

Trips, bookings, parcels and resource allocation remain together because seat and
cargo capacity, schedule overlaps and trip cancellation require atomic decisions.
Identity and notifications have separate persistence and executables. No service
imports another service's Maven artifact, entities or repositories.

Java 21, Spring Boot 4.0.1, Spring Cloud 2025.1.1, Spring Security/Data JPA,
Flyway, PostgreSQL 17, Kafka 4, RabbitMQ 4.1, React 19, TypeScript, Vite 8,
NGINX and Docker Compose form the stack. Versions are managed by Boot/Cloud and
the frontend lockfile. [Architecture and tradeoffs](docs/architecture/architecture.md)

Kafka carries durable trip/booking/package notification facts from the operations
outbox to the inbox consumer. RabbitMQ carries a separate manifest-generation
command; its worker invokes the FaaS runtime and stores the result. SSE delivers
inbox updates to authenticated browser connections, with cursor replay.

The microfrontends use **native browser ES-module composition**: the shell loads
three remote entrypoints at runtime through `/mfe/<area>/remote.js`. Each has its
own package/build configuration, artifact, Dockerfile and deployment. Shared
React/router/context modules resolve to singleton `/shared/` URLs. No extra
federation framework is required for these React-only route boundaries.

## Start with Docker Compose

Prerequisites: Docker Engine/Desktop with Linux containers and Compose v2,
network access to image/package registries, PowerShell for the setup script.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Initialize-Microservices.ps1
# Edit ignored root .env: enable bootstrap and supply your own admin email/password.
docker compose config --quiet
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Start-Platform.ps1
```

Alternatively copy `.env.example` to `.env` and fill every required secret with
unique random values. `JWT_SECRET` and `SERVICE_TOKEN` need at least 32 bytes;
the initializer generates 48 random bytes per secret. No default admin account
exists. Set `BOOTSTRAP_ADMIN_ENABLED=true`, a valid email and a password of at
least 12 characters (at most 72 UTF-8 bytes) for first provisioning. Bootstrap
refuses to promote existing accounts or replace an existing administrator.

The startup script builds and starts the entire stack and prints its URL. It
starts at `APP_PORT` (5173 by default) and tries the next port when occupied.
Use `-Port 5200` to choose another starting port, or `-NoBuild` to reuse images.
For direct Compose use, run `docker compose up --build --wait --wait-timeout 360`;
Compose itself requires a free `APP_PORT` and cannot automatically retry it.

Open the printed URL. Log in, then disable bootstrap,
remove its password from `.env` and recreate identity:

```powershell
docker compose up -d --force-recreate identity-service
docker compose ps
docker compose logs --tail 100 operations-service notification-service
```

Only NGINX has a host port in the default deployment. Database, services and
brokers communicate through the private Compose network. Persistent volumes
retain service data and broker state. `docker compose stop` stops the stack;
`docker compose down` removes containers while preserving volumes. Changing an
environment password does not rotate credentials in an initialized database.

The stack uses Compose project `transport-platform` and a dedicated
`platform_postgres_data` volume, separate from the original monolith's
`transportapp_postgres_data` volume. **Do not point new services at the original
database or remove its volume.** For existing data,
follow the [guarded cutover procedure](docs/architecture/data-cutover.md).

## Native development and independent builds

In IntelliJ, import the root `pom.xml` as the Maven project. The Maven tool window
should show **TransportApp Service Root Aggregator**, its Lifecycle, Plugins,
Dependencies and Repositories, and the five named service/launcher modules below
it. The root follows the reference's combined parent/aggregator layout, with
shared test dependencies, managed application versions and build plugins.
If an existing IDE session still shows separate service roots or the deleted
`Backend/pom.xml`, reopen TransportApp and use **Reload All Maven Projects**.
The local IntelliJ Maven link has been changed to the root POM only; `.idea`
remains ignored. For a fresh checkout, open the root POM as a Maven project.

For the local Maven workflow, run these two commands from **TransportApp/**:

```powershell
mvn clean install
mvn -N exec:exec
```

The root is both the shared parent and main service aggregator. Service artifact
versions are declared centrally in its `dependencyManagement`; the launcher's
direct dependencies determine service build order. `clean install` runs the full reactor lifecycle,
including tests, executable service JARs and launcher artifact collection into
`launcher/target/services`. Running
`mvn` without goals also defaults to `install`.

The second command invokes the root's run configuration using Maven's own JDK.
`-N` runs the entry point once at the root rather than executing the run goal in
every module. The dedicated launcher remains available with
`mvn -pl launcher exec:exec`. The launcher loads root `.env`
(process environment takes precedence), starts the Docker
infrastructure, and runs Identity, Operations, Notifications and Gateway as
separate JVM processes. It waits for health checks and prints the gateway URL.
The launcher starts only backend services and infrastructure. Start the frontend
in a separate terminal:

```powershell
pnpm --dir frontend dev
```

The frontend builds and starts itself, trying 5173, 5174, 5175 and onward.
It automatically discovers the launcher's healthy gateway from ignored root
`.transport-backend.properties`, including backend port fallback or a restart.
`DEV_API_TARGET` overrides discovery when targeting another backend. The launcher
does not require Node, pnpm or frontend dependencies. Ctrl+C stops backend processes;
infrastructure/data remain available until `docker compose stop`.

In IntelliJ, select the shared **TransportApp** run configuration. It runs root
Maven `package` before starting `LauncherApplication`, so the executable service
JARs are rebuilt rather than reusing stale copies. Its working directory is the
repository root. This is the recommended single-click entry point; the launcher
coordinates infrastructure, readiness checks, addresses and shutdown. Individual
service configurations remain useful when debugging one service.

Backend setup requires JDK 21, Maven, Docker Desktop, and root `.env`
created by `scripts/Initialize-Microservices.ps1`. Configure admin bootstrap in
`.env` as described above. Backend ports 8080â€“8083 are preferred defaults. If one
is occupied or reserved by Windows, the launcher selects an available port and
prints it. It reserves distinct ports while preparing the service processes and
passes the selected addresses to Identity clients, gateway routes, health checks
and the frontend proxy. Existing processes are left running. Optional root `.env`
settings `GATEWAY_PORT`, `IDENTITY_PORT`, `OPERATIONS_PORT`, and `NOTIFICATION_PORT`
change the preferred ports. Read the printed gateway URL instead of
assuming a fixed port. Choose one full-stack startup at a time to avoid running
duplicate application stacks against the same databases.
Frontend setup separately requires Node 24 and dependencies installed with
`pnpm --dir frontend install --frozen-lockfile`. `DEV_PORT` changes its starting
port (5173 by default). The `.env` loader accepts plain or quoted `NAME=value` entries and
full-line comments; it does not expand shell expressions.

With Java 21 on PATH, the packaged launcher can also be started directly:

```powershell
java -jar launcher/target/launcher-1.0-SNAPSHOT.jar
# Reuse infrastructure you already started:
java -jar launcher/target/launcher-1.0-SNAPSHOT.jar --skip-infrastructure
```

The launcher is development orchestration; service application code remains
independent. Its runtime dependencies establish Maven's build order without
putting one service's application classes into another service.

Install JDK 21, Maven 3.9+, Node 24 and pnpm 10.11.0. Check `mvn -version` to
confirm Maven's JDK. Build all backend modules from the repository root:

```powershell
mvn clean verify
# Build and run just one service; no sibling build or parent installation needed.
mvn -f operations-service/pom.xml clean package
mvn -f operations-service/pom.xml spring-boot:run
# Or use the executable artifact:
java -jar operations-service/target/operations-service-1.0-SNAPSHOT.jar
# Build a single service container from the root context:
docker build --build-arg SERVICE=operations-service -t transport/operations-service .
```

Data-owning services have no password fallbacks. Configure `PORT`, `DB_URL`,
`DB_USERNAME`, `DB_PASSWORD`, `SERVICE_TOKEN` and `IDENTITY_URL`. Identity also
requires `JWT_SECRET`. Operations additionally requires `KAFKA_BOOTSTRAP_SERVERS`,
`RABBITMQ_HOST`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `FUNCTION_URL`. Notifications
requires Kafka. See each `application.properties` for defaults of non-secret URLs.
Native defaults are 8081/8082/8083 for identity/operations/notifications and
8080 for gateway, so launching modules concurrently does not cause port conflicts.
Each accepts `PORT` to override its default; containers explicitly use 8080.
Do not append `/api` to gateway upstream settings; do append it to the internal
services' `IDENTITY_URL`.

Start infrastructure with optional loopback-only ports for native applications:

```powershell
docker compose -f docker-compose.yml -f infrastructure/development.compose.yml up -d postgres kafka-init rabbitmq manifest-function
# PostgreSQL localhost:5434, Kafka localhost:9094, RabbitMQ localhost:5672, FaaS localhost:8090
```

PostgreSQL databases/users are `identity`, `operations`, `notification`, with the
corresponding `.env` password. Maven does not automatically load `.env`; set the
variables in the process environment. Native gateway URLs are supplied separately
through `IDENTITY_URL`, `OPERATIONS_URL` and `NOTIFICATION_URL`.

For example, after starting infrastructure, configure an Operations terminal:

```powershell
$env:DB_URL='jdbc:postgresql://localhost:5434/operations'
$env:DB_USERNAME='operations'
$env:DB_PASSWORD='<OPERATIONS_DB_PASSWORD from your .env>'
$env:SERVICE_TOKEN='<SERVICE_TOKEN from your .env>'
$env:RABBITMQ_USER='transport'
$env:RABBITMQ_PASSWORD='<RABBITMQ_PASSWORD from your .env>'
$env:KAFKA_BOOTSTRAP_SERVERS='localhost:9094'
mvn -f operations-service/pom.xml spring-boot:run
```

Use the launcher above, or separate terminals/IDE run configurations for each native service. A
service is independently executable, but database, messaging and upstream
dependencies still need to be reachable. For a single-command start of every
component, use `scripts/Start-Platform.ps1` above. To rebuild/restart just one
container with its dependencies already running:

```powershell
docker compose up -d --build --no-deps operations-service
```

```powershell
pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend run build:distributed
# Independent build, after shared dependency installation:
pnpm --dir frontend/journeys run build
```

Serve the built applications through NGINX/Compose, or run `pnpm --dir frontend dev`
for the loopback-only development server. It serves the distributed build and
proxies API/SSE to `DEV_API_TARGET`, the discovered launcher gateway, or
localhost:8080 as a fallback; rebuild a changed
microfrontend and reload the browser. This static-build development mode has no
hot module reload. It tries 5173, 5174, and onward until it binds a free port and
prints the actual URL. `DEV_PORT` changes the starting port; `pnpm run preview`
uses the same server and fallback. When the API is in Compose, set
`DEV_API_TARGET` to the URL printed by `Start-Platform.ps1`; otherwise its native
gateway default is appropriate. `dev:legacy` and `build:legacy` retain the original frontend
for acceptance comparison. The shared runtime is a versioned deployment contract: deploy compatible
shared exports with remotes and shell. [Frontend contracts](docs/api/contracts.md)

Browser API requests use relative `/api` URLs, so changing the frontend port
does not change the browser-to-API origin. The development proxy removes the
Origin header only when it matches its own loopback frontend; this prevents
Spring from treating a proxied same-origin mutation as a disallowed cross-origin
request from port 5174, 5175, or later. Foreign origins are forwarded unchanged
and remain subject to backend CORS. The server prints the API proxy target
alongside the selected frontend URL. Restart the frontend process after changing
its proxy code or `DEV_API_TARGET`. The backend launcher publishes its selected
gateway address for discovery, including when the backend port also changes.

## Tests and demonstrations

```powershell
mvn -B clean verify
pnpm --dir frontend run build:distributed
pnpm --dir frontend/shell run lint
node --experimental-vm-modules scripts/Test-MicrofrontendModules.mjs
node scripts/Test-MicrofrontendPreview.mjs
node --test functions/trip-manifest/handler.test.mjs
# Requires a running stack and an existing administrator; creates test business records.
$env:TEST_ADMIN_EMAIL='your-admin-email'
$env:TEST_ADMIN_PASSWORD='your-admin-password'
node scripts/Test-DistributedSystem.mjs
```

For the operations PostgreSQL/Flyway integration test, set `TEST_DATABASE_URL`,
`TEST_DATABASE_USERNAME`, `TEST_DATABASE_PASSWORD` to an accessible test database
and run that service's tests. It creates and removes its own uniquely named
schema. With no database URL that test is explicitly skipped.

The distributed test exercises role restrictions, overbooking rejection, parcel
approval, RabbitMQ/FaaS report generation, Kafka inbox delivery, notification
ownership, bearer-authenticated SSE, remote assets and both gateway instances.
The [CI workflow](.github/workflows/verify.yml) runs these checks in an ephemeral
Compose deployment; it has been authored but has not run from this workspace.

To demonstrate load balancing directly:

```powershell
1..10 | ForEach-Object { (Invoke-WebRequest -UseBasicParsing http://localhost:5173/api/trips/available).Headers['X-Gateway-Instance'] }
```

Both `gateway-a` and `gateway-b` should appear. Sign in from two browser windows
as the same client, create a booking, then cancel its trip as an administrator:
both clients should receive the cancellation notification automatically. Generate
a manifest from an admin/driver trip detail screen to demonstrate the work queue
and function. Source tests do not substitute for these runtime checks.

## API documentation and learning material

Through the running gateway, open these paths on `http://localhost:5173`:

- `/api/docs/identity/swagger-ui/index.html`
- `/api/docs/operations/swagger-ui/index.html`
- `/api/docs/notifications/swagger-ui/index.html`

OpenAPI JSON is at the matching `/api/docs/<service>/v3/api-docs`. Use the Authorize
button with a login token for protected operations. The internal directory is
never routed publicly.

- [Baseline source inventory](docs/architecture/baseline-analysis.md)
- [Analysis and reviewed implementation plan](docs/architecture/migration-plan.md)
- [C4 and UML diagrams](docs/diagrams/architecture.md)
- [Ownership, events, queues and consistency](docs/architecture/architecture.md)
- [API and frontend contracts](docs/api/contracts.md)
- [Assignment evidence checklist](docs/assignment-requirements.md)
- [Three-page Kafka tutorial](docs/tutorial/kafka-microservices.md)
- [Verification results and outstanding acceptance](docs/verification.md)
- [Original application instructions](docs/legacy-running.md)

## Troubleshooting

An unhealthy service usually reports a missing secret, incorrect database
credentials, migration validation error or unavailable dependency in its logs.
Wait for `kafka-init` to complete; Kafka auto-topic creation is disabled. Inspect
`event_outbox` for unpublished events and `transport.notifications.v1.DLT` for
exhausted Kafka failures. Failed manifest jobs have `FAILED` status after bounded
RabbitMQ retries. Correct the underlying problem and request a new manifest.

If the browser cannot load a remote, check its `/mfe/.../remote.js` URL and shared
module URLs, then rebuild compatible artifacts. Browser refresh/reconnection
revalidates expired/disabled accounts. An identity outage returns 503 rather than
accepting an unverified token. Docker pipe access errors require an available,
authorized Docker Engine; package-download errors require registry access. Do not
work around either by embedding credentials in source or disabling security.
