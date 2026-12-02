# Migration analysis and implementation plan

## Baseline analysis

The Java 21 / Spring Boot 4.0.1 Maven application under `Backend` has eleven
controllers, JPA repositories, DTOs, method authorization, BCrypt passwords and
email-subject HMAC JWTs. React 19 / TypeScript / Vite provides public trip browsing,
registration/login, dashboards, fleet, trailers, people, driver profiles, legacy
vehicle assignments, trips/stops, bookings/payments, package approval/payments,
profile editing and stored notifications. PostgreSQL is the only integration.
There is no broker, streaming, FaaS or live notification implementation initially.

`TripService`, `BookingService` and `PackageService` lock trip/resource rows and
enforce capacity, schedule overlap and cancellation in a single transaction.
`User` is referenced by assignments, trips, bookings, packages and notifications.
Locations are embedded copy-per-use values. Trip capacity is snapshotted.
Bookings and approved cargo consume whole-trip capacity. Driver contact visibility
and client ownership are already enforced in service methods. Preserve these rules.
Existing tests include service unit tests, MVC security tests and opt-in PostgreSQL
tests. Existing deployment uses Hibernate update and a single backend JVM.

## Critique and decisions (grill-me review)

* Splitting trips, bookings and packages would turn atomic capacity checks into a
  distributed reservation protocol. Keep this coherent aggregate in operations.
* Identity owns accounts, passwords and driver operational profiles. Operations
  stores a private contact/role projection, never credential hashes. Live identity
  validation is required so disabling an account takes effect immediately.
* Notifications owns inbox records and read state; Kafka transports meaningful
  trip/booking/package notification facts from the operations transaction outbox.
* RabbitMQ has a separate job: generate a trip manifest summary through a real
  function runtime. Do not send notification events through both brokers.
* Gateway is routing infrastructure, not a fourth business service. Use two
  stateless gateway containers behind NGINX for visible load distribution.
* Keep one notification instance initially. Multiple browser clients are supported;
  scaling this service requires shared fan-out before replicas are enabled.
* Retain the original application until migration verification; never delete or
  rewrite the existing persistent volume. A cutover must copy IDs and data into
  service-owned databases and verify counts before retiring the source.
* Independent frontend deployments must actually load remotely at runtime. Use
  federated React modules and share React/router/auth/UI contracts, rather than
  merely moving components into folders.

## Execution sequence

1. Add root aggregator and independent identity, operations, notifications and
   gateway Maven applications; preserve external `/api` contracts.
2. Extract identity and refresh operations contact projections through secured
   service APIs; retain transport transactions and regression tests.
3. Add Flyway schemas, transactional Kafka outbox, durable notification consumer,
   authenticated SSE and a RabbitMQ manifest-generation work queue invoking FaaS.
4. Extract React functional areas into runtime-integrated independent builds.
5. Add private Compose networking, health checks, durable volumes and NGINX routing
   through two gateway instances.
6. Build/test each component, then verify security, brokers, FaaS, notifications,
   federation and load balancing using the complete deployment when available.
7. Document actual architecture, requirements evidence, tutorial, data cutover and
   exact verification limitations. No publishing, pushing or production cutover.

## Environment observations

Initial Docker access is denied at the engine pipe and local Docker config.
Runtime certification requires a usable Docker engine. Maven's JDK must be checked
separately from PATH Java (which is Java 17). Never mark unavailable checks passed.

## Implementation checkpoint ? 30 November 2026

The extraction, infrastructure, remote frontend builds and documentation are now
implemented. Frontend/artifact/function checks and targeted Java tests have run;
full Maven builds and Docker runtime acceptance are blocked by this session's
permissions. See `../verification.md` for exact evidence. The definition of done
remains open, and original sources/data are retained until acceptance.
