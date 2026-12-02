# Assignment requirements and evidence

**Status convention:** “implemented” below means source/configuration exists.
Runtime acceptance is pending because Docker access and dependency downloads are
blocked in the current environment. Do not present every criterion as verified.
See [actual results](verification.md) and the executable acceptance script.

| Requirement | Implemented functionality / technology | Responsible component and source | Demonstration / verification |
|---|---|---|---|
| S1 Secured REST API | JWT issuer/introspection, BCrypt, live status/role checks, method authorization, validation, OpenAPI | [Identity security](../Backend/identity-service/src/main/java/org/transport/security), [Gateway filter](../Backend/api-gateway/src/main/java/org/transport/gateway/AuthorizationFilter.java), controllers in each service | Identity unit/MVC checks pass locally; distributed test checks 401/403 and ownership; full gateway runtime pending |
| S2 More than two internal microservices | Three distinct persistent service executables, excluding gateway | [Identity POM](../Backend/identity-service/pom.xml), [Operations POM](../Backend/operations-service/pom.xml), [Notifications POM](../Backend/notification-service/pom.xml) | Run `mvn clean package` and `mvn spring-boot:run` inside each, or inspect separate Compose processes; Maven attempts blocked by unavailable dependencies |
| S3 Scalability | NGINX balances two stateless gateway instances with shared issuer | [NGINX](../infrastructure/nginx/nginx.conf), [Compose](../docker-compose.yml), gateway instance header | Repeated public requests must return both `X-Gateway-Instance` values; automated distributed assertion; pending runtime |
| S4 Message broker | Durable RabbitMQ command queue, confirms, retries, dead letters, idempotent worker | [ManifestJobs](../Backend/operations-service/src/main/java/org/transport/event/ManifestJobs.java) | Generate trip summary; inspect completed `manifest_jobs`, queue acknowledgements and failed jobs; pending runtime |
| S5 Event streaming | JSON notification facts on Kafka, transactional outbox, groups/partitions, dedupe and DLT | [OutboxPublisher](../Backend/operations-service/src/main/java/org/transport/event/OutboxPublisher.java), [NotificationConsumer](../Backend/notification-service/src/main/java/org/transport/event/NotificationConsumer.java) | Cancel a booked trip; verify outbox, Kafka consumption and client inbox. Outbox unit checks pass; broker acceptance pending |
| S6 FaaS | Official OpenFaaS classic watchdog forks stateless manifest handler per request | [Function](../functions/trip-manifest), [stack descriptor](../functions/stack.yml) | UI Generate summary → RabbitMQ worker → watchdog → report; 5 function/handler tests pass; watchdog integration pending |
| S7 Web app + server notifications | Preserved React workflows, JWT fetch SSE, reconnection, per-user replay, toast/inbox refresh | [NotificationBridge](../frontend/shell/src/components/NotificationBridge.tsx), [SSE controller](../Backend/notification-service/src/main/java/org/transport/controller/NotificationController.java) | Two client browser windows receive trip cancellation; unauthorized read returns 404; automated SSE acceptance pending |
| S8 Microfrontends | Independently built/deployed journeys, management and account ESM apps integrated by shell; singleton shared runtime | [Shell](../frontend/shell), [Journeys](../frontend/journeys), [Management](../frontend/management), [Account](../frontend/account), [runtime configuration](../frontend/runtime.config.ts) | All 5 frontend builds and built-module link/evaluation tests pass; inspect browser Network for remote requests; full browser acceptance pending |
| S9 Containers | Each deployable component has Dockerfile, health check, internal networking, persistence and readiness | [Root Compose](../docker-compose.yml), component Dockerfiles, [development override](../infrastructure/development.compose.yml) | `docker compose config --quiet` passes; `docker compose up --build --wait` and runtime pending engine access |
| S10 UML and C4 | C4 context/container/component, UML use case, booking/cancellation/FaaS sequences, class diagram | [Version-controlled diagrams](diagrams/architecture.md) | Render Mermaid/PlantUML and compare names/routes to source and Compose; source authored, render not certified |
| P Tutorial | Approximately three-page Kafka/outbox/inbox tutorial using actual application code | [Tutorial](tutorial/kafka-microservices.md) | Follow its setup and cancellation exercise; source and commands present; full execution pending environment |

## Supporting engineering requirements

| Area | Evidence | Acceptance state |
|---|---|---|
| Existing business workflows | Migrated transport service implementations and 22 existing domain unit checks; original source retained | Domain unit checks pass; historical-data and browser acceptance pending |
| Independent builds | Standalone Boot parents, entrypoints, configs, tests and Dockerfiles; root is packaging `pom` | All four Maven builds attempted; dependency resolution blocked |
| Database isolation/migrations | Separate database roles, Flyway V1 scripts, no cross-service JPA dependency; explicit data cutover | Compose validates; live migration/JPA-schema tests pending PostgreSQL |
| Security boundaries | Identity validates tokens/status; gateway and downstream services introspect; internal directory token; no unnecessary host ports | 13 Identity tests pass using local class cache; end-to-end boundaries pending |
| Reliable publication | Atomic domain/outbox insert, Kafka ack before published marker; job row + Rabbit confirms | Outbox unit tests pass; crash/retry/broker checks pending |
| User-specific multi-client notifications | Recipient-scoped SQL, SSE cursor, shared persisted inbox across replicas, bounded auth lifetime | Source and client builds pass; runtime pending |
| Testing | Unit/MVC/function/artifact tests, opt-in PostgreSQL schema/outbox test, distributed acceptance, CI workflow | [Exact evidence](verification.md); no unexecuted integration test is marked passed |
| Public-repository readiness | Ignored credentials/data exports, blank examples, synthetic test identities; no external publishing | No commit/push/publish performed |

The definition of done remains open until the pending runtime checks pass and
legacy application retirement is safe. This checklist deliberately distinguishes
implementation coverage from demonstrated compliance.
