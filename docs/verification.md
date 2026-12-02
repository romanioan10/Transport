# Verification evidence and remaining acceptance

## 1 December 2026: notification async authentication and login investigation (current)

Reproduced the exact reported `Unable to handle the Spring Security Exception
because the response is already committed` failure for both ADMIN and DRIVER
SSE completion using a real Spring Security/MockMvc filter chain against the old
notification classes. The custom bearer filter set thread-local authentication
but never saved it for servlet async redispatch; completion ran anonymously.

Notifications now uses a shared RequestAttributeSecurityContextRepository in the
security chain and bearer filter. Successful introspection saves a fresh context
on that request, allowing the completion/error dispatch to retain authentication
without an HTTP session, cross-request persistence, or weakening protected-route
authorization. Anonymous and expired-token initial stream requests remain 401.

The frontend notification bridge also ignores and cancels responses from aborted
streams or a previous token. An old pending 401 can no longer clear a newly
signed-in session; a 401 for the current token still expires authentication.

Verification:

- Against old notification classes: 2 SSE completion regressions fail with the
  user's exact committed-response exception; anonymous/invalid-token tests pass.
- Against patched classes: all 4 notification security tests pass, including
  committed SSE response completion and no authentication reuse by a new request.
- All 10 Identity security tests pass, including admin login with a stale browser
  bearer, admin-created driver login with no previous browser session, independent
  admin/driver profiles, and continued rejection of incorrect passwords.
- Three frontend race scenarios pass: changed token, aborted stream, current-token
  expiry. Shell TypeScript check and Vite build pass. The new frontend regression
  command is included in CI and the verification script.
- The targeted Java checks used existing packaged dependency libraries and emitted
  Java 21 classes; javac retains the previously recorded sandbox resource-close
  error. A clean full Maven package/deployment is not certified by these checks.

Live diagnosis was possible through PostgreSQL TCP despite unavailable Docker
Engine access. Read-only queries found one ACTIVE ADMIN and one ACTIVE DRIVER,
canonical email values and BCrypt hashes. The configured bootstrap admin password
matches its stored hash. A login through the selected running gateway returned
200 and the newly issued token loaded /users/me with 200. No credentials/tokens
were printed, passwords reset, accounts altered or live driver records created.
The driver-creation regression uses mocked persistence only.

An actual /api/auth/login 401 is separate from the async notification exception;
incorrect email/password or an inactive account is deliberately rejected. Use the
configured admin credentials, or the temporary password entered when creating a
driver. Existing database accounts are not reset by changing bootstrap settings.
Rebuild/restart the TransportApp backend to replace old service JARs, restart the
separate frontend with `pnpm --dir frontend dev`, and sign in again.

## 1 December 2026: pnpm workflow correction (current)

Frontend uses the existing pinned `pnpm@10.11.0`. Replaced nested npm script
calls with pnpm in frontend/package.json and updated launcher messages, active
README commands, CI and the verification script. The standalone frontend image
uses Corepack, consistent with the microfrontend images. Backend launch remains
backend-only. Start the frontend separately with `pnpm --dir frontend dev`.
Earlier npm commands below describe historical verification runs.
Script consistency, PowerShell parsing and whitespace checks pass. A local
Corepack/pnpm invocation was blocked by registry access, so the revised pnpm
build scripts were not executed here.

## 1 December 2026: backend-only launcher and separate frontend (current)

The launcher now starts only Identity, Operations, Notifications, Gateway and
their Docker infrastructure. Removed npm build, Node server startup and frontend
dependency checks. Help/startup output directs the user to start the frontend
separately with `npm run dev --prefix frontend`. The old `--skip-frontend` flag is
an accepted no-op for existing configurations.

After backend health checks pass, the launcher atomically publishes its PID and
gateway URL in ignored root `.transport-backend.properties`; it cleans up only
its own published contents on shutdown. The standalone frontend discovers that
endpoint per API request, so backend port fallback/restarts still work without
manual environment changes. Explicit DEV_API_TARGET takes precedence; missing,
invalid or stopped-launcher discovery falls back to localhost:8080. Discovery
accepts only local HTTP endpoints and contains no credentials.

Ten targeted Java launcher tests pass, including endpoint publication/ownership
and cleanup, with the same compiler-resource/temporary-cleanup harness limitations
documented below. Node discovery/restart/override/stale-PID tests and real HTTP
preview tests pass on fallback ports, including API traffic through an
automatically discovered non-default gateway. Legacy frontend TypeScript/Vite
build passes. Backend launch no longer requires local frontend tooling. Full
Maven/Docker end-to-end startup remains unverified in this restricted environment.

## 1 December 2026: frontend fallback-port API connection (current)

Reproduced HTTP 403 for a same-origin POST through the frontend proxy before the
fix, using a local upstream that models the services' narrow Spring CORS policy.
The frontend already retried busy ports; the bug was forwarding its browser
Origin while rewriting the internal Host, making a same-origin request appear
cross-origin to the backend. The existing bearer-only GET test missed this case.

The distributed dev/preview proxy now removes Origin only when it matches the
request's own loopback frontend authority. Foreign, opaque and malformed origins
remain unchanged for backend CORS validation. The legacy Vite dev proxy uses the
same rule. The startup output also prints the actual gateway proxy target.

The HTTP regression test now starts at 5173, blocks occupied ports without
disturbing existing applications, and checks successive fallback servers against
a gateway on a separately allocated port. Checks include all frontend artifacts,
authenticated GET/POST/PUT/DELETE, preserved JSON request bodies, localhost and
127.0.0.1 origins, SSE and continued foreign-origin rejection. No backend wildcard
CORS policy or hardcoded list of allowed frontend ports was introduced.

These are real local HTTP proxy tests with a synthetic upstream. Full business
API/browser acceptance still requires the user's running stack; no successful
end-to-end production deployment is claimed.

## 1 December 2026: launcher port conflicts and shared IDE run configuration (current)

Kept the launcher as the coordinated local entry point. Added shared
`.run/TransportApp.run.xml`: one Application configuration for LauncherApplication,
repository-root working directory, Maven `package` before launch, and multiple
instances disabled. Service JAR collection therefore runs before each IDE start.
The live IDE import of this configuration has not been inspected.

Fixed the reported failure on occupied backend port 8080. The launcher reserves
distinct ports, protecting other services' available preferred ports before
assigning fallbacks. Defaults remain gateway 8080 and services 8081–8083; optional
GATEWAY_PORT/IDENTITY_PORT/OPERATIONS_PORT/NOTIFICATION_PORT change preferences.
Reservations are released immediately before each child binds and on all failure
paths. Selected ports drive service PORT, Identity clients, gateway upstreams,
health URLs, frontend DEV_API_TARGET and the printed gateway URL. Existing
processes are never stopped or reused. A small OS socket handoff race remains
between reservation release and the child binding; startup failures still stop
the other child applications.

Verification:

- Eight targeted JUnit tests pass, including occupied-port fallback, unique port
  reservations and release, preserving another service's preferred port, dynamic
  upstream configuration, invalid preferences and real child JVM cleanup.
- As before, this local run uses classes emitted by Java 21 despite its sandbox
  resource-close error and disables JUnit temp cleanup for the local harness only.
  These are targeted results, not a clean Maven test/build certification.
- Normal `mvn -B -o -pl launcher -am test` was attempted and fails on an unavailable
  Boot parent in the accessible default Maven cache. End-to-end startup is still
  unverified here because dependency registry and Docker access are restricted.
- Neither netstat nor the listener query showed a current listener on 8080 when
  diagnosing the user's earlier failure. No process was killed and no port-owner
  assumption was made.

## 1 December 2026: reference POM and IntelliJ Maven tree (current)

Inspected the user-provided reference image and Downloads POM. Matched the
combined parent/aggregator layout: root display name is now **TransportApp Service
Root Aggregator**, modules have clear TransportApp display names, common JUnit
test dependency is inherited from root, and application versions and exec-plugin
version are centrally managed. The reference's unrelated company libraries,
repositories and older Java/Spring settings were not copied.

Found the concrete IDE issue in ignored `.idea/misc.xml`: Maven's linked-project
list still referenced removed `Backend/pom.xml` and five separately linked
modules. It now contains only `$PROJECT_DIR$/pom.xml`. Local IDE metadata remains
ignored. A direct computer-use attempt to inspect/refresh IntelliJ was denied
because IntelliJ access was not approved; its live Maven tree was not verified.
Reopen the project and reload Maven to apply the saved root link.

This changes Maven naming, shared test dependency placement and local IDE import
configuration, not service Java code or runtime behavior. The root build/run
workflow remains `mvn clean install`, then `mvn -N exec:exec`. Full installation
and runtime limitations from earlier entries still apply.

## 1 December 2026: combined root parent and aggregator (current)

Per the latest user direction, the separate build-parent POM is removed. Root
`pom.xml` once again combines the Spring Boot parent, shared compiler/version
settings, service dependency management, module aggregation, default `install`
lifecycle and launcher run command. All five modules inherit `../pom.xml`.
The Dockerfile also uses the root POM again.

Actual service dependencies remain in launcher; root `dependencyManagement`
centrally supplies their versions. Direct service dependencies in this shared
parent would be inherited by the services and introduce self-dependencies and
reactor cycles. The root still builds every module with `mvn clean install`,
then starts the launcher with `mvn -N exec:exec`.

Root, Identity and launcher model validation pass, and the local dependency graph
is acyclic. Compose and whitespace checks pass. No Java source changed in this
follow-up. Full build/runtime verification remains limited by the previously
recorded denied Maven-download and Docker access. Earlier sections are historical.

## 1 December 2026: root service aggregator

The root `pom.xml` is now the primary lifecycle entry point, with explicit runtime
dependencies on Identity, Operations, Notifications, Gateway and Launcher. It
aggregates all modules, defaults to `install`, and exposes the launcher through
`mvn -N exec:exec` after `mvn clean install` from TransportApp. The launcher POM's
packaging/dependency collection was restored after finding a minimal POM in the
workspace at the start of this follow-up.

Shared inheritance moved to `build-parent/pom.xml`. Root and service modules all
inherit that parent, so root dependencies cannot propagate back into services
and create self-dependencies or cycles. The service Dockerfile now copies that
parent. Individual service builds remain independent of root aggregation.

- Root, launcher and Identity offline Maven model validation pass.
- Local parent paths and the seven-project dependency graph were checked; the
  graph is acyclic, with root ordered after its service/launcher dependencies.
- Compose configuration and diff whitespace checks pass.
- Full root `clean install` was attempted and is still blocked before compilation
  by denied access to the uncached Spring Cloud BOM. No full build or running
  deployment is certified. Java launcher source was unchanged in this follow-up;
  its earlier targeted test results and limitations are recorded below.

README contains the current root workflow. Older entries below describe prior
configurations; the `.agents` handoff remains read-only in this session.

## 1 December 2026: dedicated Maven launcher

The user's follow-up selects a dedicated `launcher` module. Root `pom.xml` now
aggregates it after the four services. Its runtime dependencies on their
self-contained JARs establish reactor build order; transitive libraries are
excluded because services execute in their own JVMs. At package time the Maven
dependency plugin collects the JARs into `launcher/target/services`.

The supported root workflow is `mvn clean install`, then
`mvn -pl launcher exec:exec`. The latter runs the packaged launcher with Maven's
JDK. It loads root `.env`, prepares infrastructure and frontend, starts the
service JVMs, waits for health, and supervises their lifetime. Ctrl+C or an
unexpected service exit stops the child applications; infrastructure remains.

Verification:

- Root and launcher standalone offline `validate` both pass.
- Four targeted launcher JUnit tests pass: dotenv/process precedence and quoted
  values, per-service database/port isolation, missing-secret diagnostics, and
  actual child-JVM startup/termination with repeatable cleanup.
- The targeted test run used emitted Java 21 classes and existing cached JUnit
  libraries. `javac` emits classes but exits with an environment-specific resource
  close/access error; JUnit temp-directory cleanup also encounters denied path
  access, so cleanup was disabled for this local run only. The repository tests
  retain ordinary JUnit cleanup. These results do not certify a clean Maven build.
- `mvn clean install` was attempted and fails before compilation on the blocked
  Cloud BOM download. Docker Engine remains unavailable, so artifact collection,
  packaged startup, health sequencing and integrated application workflows have
  not been exercised end to end.

Next verification on an unrestricted machine: install frontend dependencies,
initialize/configure root `.env`, run the two Maven commands above, then exercise
the business API and Ctrl+C shutdown. The `.agents` handoff remains read-only;
this section records the latest authorized scope and stopping point.

## 1 December 2026: module/startup repair

The current user authorized repairing root-level service modules, independent
builds, whole-stack startup and frontend port fallback. The older foundation-only
handoff under `.agents/` is historical; that directory is read-only in this session.

- Root parent/aggregator model validates with Maven 3.9.16 / Java 21.0.12.1.
- Full `mvn -B -Dmaven.repo.local=.maven-cache clean verify` stops before
  compilation: Cloud BOM 2025.1.1 cannot download (`Permission denied: getsockopt`).
- Independent Identity offline verify reads the local parent correctly, then
  stops on uncached Boot Flyway/PostgreSQL Flyway dependencies.
- Docker Compose configuration passes with and without the native-development
  override. Docker Engine access is denied, so images and health/startup ordering
  have not been exercised against running containers.
- All five distributed frontend builds, TypeScript checks and shell ESLint pass.
- Preview HTTP check passes with two consecutive occupied ports, then verifies
  shell/history, shared runtime, remotes and bearer-preserving API proxy.
- Microfrontend module contracts and all five manifest function tests pass.
- Startup/verifier PowerShell and frontend server/test Node syntax checks pass.
- Startup launcher port selection, Compose arguments and preservation of existing
  `.env`/process settings pass with a Docker command stub and an occupied TCP port.
  This verifies the script logic, not Docker startup.

Root `pom.xml` now centralizes versions and builds four independent executable
service JARs. Child POMs resolve their parent via `../pom.xml`; no parent install
or sibling JAR is required to build a single module in the checkout. The root
Dockerfile selects a service with `SERVICE`; redundant child Dockerfiles and
obsolete monolith CI were removed. Compose uses its own project and data volume
to preserve legacy database data. No secrets were printed or data deleted.

Use `scripts/Start-Platform.ps1` for the whole stack, or per-service Maven commands
from README for native development. On a machine with registry and Docker access,
run `mvn clean verify`, start the stack, then run distributed acceptance tests.
Existing staged refactor/deletions were preserved; no commit/push was made.

The earlier evidence below is historical. Service paths are now directly under
the repository root, not under `Backend/`. Full Java and distributed runtime
acceptance remain pending on an unrestricted machine.

## Previous migration evidence

Recorded 30 November 2026. **The migration is not yet accepted as a fully working
distributed application.** Source implementation and runtime proof are separate.
The current user request authorizes the migration and supersedes the historical
foundation-only stopping instructions in `.agents`; those protected handoff files
could not be updated in this session. This document and the root README are the
current implementation record.

## Checks actually executed

| Check | Result |
|---|---|
| `mvn -version` | Maven 3.9.16 uses Amazon Corretto Java 21.0.12.1; PATH Java is separately Java 17 |
| Identity `mvn clean test` | Failed resolving Boot parent: registry network access denied (`Permission denied: getsockopt`) |
| Root and all four services' offline Maven checks with existing workspace cache | Failed resolving missing Flyway/Kafka/AMQP/Gateway dependencies or Cloud BOM; no successful Maven package claim |
| Targeted Identity tests using existing local class cache | 13 passed: JWT (2), bootstrap (4), MVC/security (7) |
| Targeted Operations domain/outbox tests using existing local class cache | 24 passed: TripService, BookingService, PackageService, VehicleStatus, NotificationOutbox |
| Targeted Notifications recipient-ownership tests using existing local class cache | 2 passed: recipient-scoped inbox lookup and foreign notification read rejection |
| `npm.cmd run build:distributed --prefix frontend` | Shared runtime, journeys, management, account and shell builds passed; shell and all remotes typechecked |
| `npm.cmd run lint --prefix frontend/shell` | Passed after resolving shim export lint errors |
| `node --experimental-vm-modules scripts/Test-MicrofrontendModules.mjs` | Three built remotes evaluated and all 12 page exports checked; shell static module contracts linked; shared React/auth singleton checks passed |
| `node scripts/Test-MicrofrontendPreview.mjs` | Passed local HTTP checks for shell/history fallback, shared runtime, three remotes and bearer-preserving API proxy against a synthetic upstream; not a business API test |
| `node --test functions/trip-manifest/handler.test.mjs` | 5 passed: business aggregation, malformed input, numeric validation, authenticated executable stdin/stdout and invalid credential rejection |
| Root environment initializer | Created ignored `.env` with random secrets; existing legacy environments untouched |
| `docker compose config --quiet` | Passed; Docker CLI warns that user Docker config is inaccessible |
| Compose configuration with `infrastructure/development.compose.yml` | Passed |
| `docker compose up --build --wait --wait-timeout 60` | Failed before image build/start because Docker-engine pipe access is denied |
| `docker info` | Engine pipe access denied; Docker runtime unavailable to this session |
| PostgreSQL localhost:5432 probe | No reachable server |
| Cutover/setup script parsing and distributed-test syntax | PowerShell parser and Node syntax checks passed; no data cutover or distributed test run |

The targeted Java runner used the repository's pre-existing exploded dependency
cache and a Java 21 compiler/launcher under ignored `.verification`. Compilation
emitted class files but exited with `Fatal Error: Cannot close compiler resources`
in this filesystem environment. The listed JUnit runs executed those emitted
classes and reported the counts above. **These are limited test results, not a
clean Maven build, packaged-artifact test or complete service compilation.** Kafka,
RabbitMQ and Gateway classes could not be fully compiled against their missing
libraries. Standard Maven builds on an unrestricted machine remain mandatory.

## Implementation state

1. Analysis and plan: complete as source documentation, including boundaries and
   preservation decisions. See [baseline analysis](architecture/baseline-analysis.md)
   and [reviewed plan](architecture/migration-plan.md).
2. Independent projects and extraction: source implemented; standalone Maven
   build/package/run acceptance remains open.
3. Database ownership and Flyway: schema/init/cutover source implemented; migrations
   and Hibernate validation have not run against PostgreSQL.
4. Kafka/RabbitMQ/FaaS/SSE: real producer/consumer/workflow code implemented;
   integrated runtime acceptance remains open.
5. Microfrontends: independent build and artifact-contract checks pass; full
   browser workflows against the new API remain open.
6. Containers and load balancing: Compose configuration validates; images,
   readiness, request distribution and failover remain unverified.
7. Documentation/tutorial/checklist: authored against current source/configuration;
   diagram rendering and tutorial's full exercise remain unverified.

## Reproduce acceptance when access is available

```powershell
mvn -B clean verify
pnpm --dir frontend install --frozen-lockfile
npm.cmd run build:distributed --prefix frontend
npm.cmd run lint --prefix frontend/shell
node --experimental-vm-modules scripts/Test-MicrofrontendModules.mjs
node scripts/Test-MicrofrontendPreview.mjs
node --test functions/trip-manifest/handler.test.mjs
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Initialize-Microservices.ps1
# Configure the initial administrator in ignored .env.
docker compose up --build --wait --wait-timeout 360
$env:TEST_ADMIN_EMAIL='your-admin-email'
$env:TEST_ADMIN_PASSWORD='your-admin-password'
node scripts/Test-DistributedSystem.mjs
```

Run each service's `mvn clean package` independently as well. Configure an
accessible PostgreSQL test database and execute `OperationsSchemaPostgresTest`
with `TEST_DATABASE_URL`, `TEST_DATABASE_USERNAME`, `TEST_DATABASE_PASSWORD`. It
must run rather than skip before the schema/outbox integration gate is accepted.
Then start services individually against that infrastructure and verify health.
The authored GitHub Actions workflow covers the standard builds and ephemeral
Compose acceptance; it has not been pushed or run externally.

Manual acceptance must cover the preserved screens: administrator people/profile
management; fleet/trailer CRUD and history restrictions; standing assignments;
trip creation/edit/publication/resource overlaps; client stop selection,
reservation/cancellation and capacity; parcel validation/approval/rejection/cancel;
payment ledger updates; assigned-driver manifests/status/contact visibility;
self-profile editing; inbox/read state. Use two clients to verify isolation and
two windows of one client for live delivery/reconnection. Stop one gateway and
verify public/authorized requests remain usable through the other after NGINX
marks the failed upstream. Verify a FaaS outage produces retries/FAILED status
and Kafka outage retains unpublished outbox rows for recovery.

## Remaining issues and explicit limits

- No successful full Maven package/build, image build, Compose startup, live
  broker round trip, FaaS watchdog invocation, load-balancing demonstration or
  distributed browser session has been observed here. Do not claim definition
  of done or demonstrated university compliance until those pass.
- Existing data has not been imported; the guarded cutover utility and procedure
  are unexecuted. Source schema variants require explicit inspection before use.
- Original monolithic backend and frontend remain for comparison/rollback because
  the user required verification before removal. They are not used by the root
  aggregator/default Compose stack. Retire them only after acceptance.
- Notification delivery polls durable inbox data every 1.5 seconds. Connections
  reconnect after at most 55 seconds to revalidate authorization. This is bounded
  near-real-time delivery; it is not a sub-millisecond push guarantee.
- Contact projection reads can lag up to ten seconds for other users; current
  actor identity is live, and all mutations force directory refresh.
  The directory snapshot is simple and suitable for this existing small business;
  very large directories would merit paged/versioned projection replication.
- The local Kafka/RabbitMQ/PostgreSQL deployment uses single infrastructure
  instances. Gateway load balancing is implemented; infrastructure HA,
  scale-to-zero and production secret/TLS operations are not claimed.
- Published outbox rows, completed jobs and inbox history need an explicit
  retention/archival policy as the business grows. No destructive cleanup policy
  is assumed.
- Automatic approval review rejected updates to the protected `.agents` files
  because those paths are read-only in this session. Current status is recorded
  here instead. No permission escalation, external publication, commit or push
  was performed.

## Notification stream authorization follow-up (2 December 2026)

Investigated the reported notification-service `AuthorizationDeniedException`
on servlet ASYNC redispatch after signup/login. A regression test reproduces
that exception, wrapped in "response is already committed", when the saved
request authentication is absent as an already-open SSE stream completes.
This reproduces the failure mechanism; the live container logs were unavailable
because this session cannot access the Docker engine.

The notification security chain now permits ASYNC dispatch only for
`/notifications/stream`. The initial REQUEST still requires bearer authentication,
and unrelated async URLs remain protected. Request-attribute context persistence
is retained. No notification controller or frontend behavior was changed.

Verification: 7 NotificationSecurityTest cases passed using Java 21 and the local
dependency cache, including admin/driver/client completion, missing-context
completion, anonymous/invalid-token rejection, and unrelated async rejection.
Before the fix, the missing-context case failed with the reported exception.
Logs are in ignored `.verification/notification-dispatch-baseline.log` and
`.verification/notification-dispatch-tests.log`. The compiler emitted the updated
classes but reported the existing filesystem access error while closing JAR
resources. This is limited targeted evidence, not a clean build. Offline Maven
failed on uncached Flyway/Kafka dependencies (the root reactor also lacks the
Cloud BOM). Rebuild/restart notification-service in the running environment and
verify signup/login and stream timeout/reconnect before claiming runtime closure.

## Notification stream disconnect follow-up (2 December 2026)

The subsequent live trace identifies a separate disconnect bug: `deliver()`
called `emitter.complete()` after a failed socket write, which tried to flush an
unusable response. The generic exception advice then tried to serialize an
ErrorResponse on a `text/event-stream` response, causing a second converter error.

Changed NotificationController to remove emitters on IOException without calling
complete/completeWithError, allowing servlet error callbacks to finish cleanup.
Already-completed emitter races also remove the emitter. Other delivery failures
are logged and completed with their original error. GlobalExceptionHandler now
resolves AsyncRequestNotUsableException without writing any response; unexpected
failures are still logged, with no error body appended to committed streams and
an explicit JSON error response when the response has not yet been committed.
This follows Spring's documented SSE I/O-error lifecycle:
https://docs.spring.io/spring-framework/reference/7.0/web/webmvc/mvc-ann-async.html

Verification: 14 targeted tests passed (7 existing security checks plus 7 new
stream/disconnect/error-advice checks). Coverage includes broken clients being
removed while healthy clients continue, completed-stream races, database errors,
MVC async error redispatch without JSON conversion, and JSON errors before
commit. Evidence is in ignored `.verification/notification-disconnect-tests.log`.
The local Java 21 compiler emitted updated classes but still reported the known
filesystem exception closing dependency JARs; this is not a clean Maven build.
No running service was rebuilt/restarted here. Live disconnect/reconnect
verification remains necessary after rebuilding notification-service.
