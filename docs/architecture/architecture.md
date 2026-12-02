# Implemented architecture and contracts

This describes source and deployment configuration, not a claim that the complete
deployment has passed acceptance. See [verification](../verification.md).

## Responsibilities and ownership

Dependency alignment retains Boot 4.0.1 and uses Cloud 2025.1.1, which explicitly
supports Boot 4.0.1+. Extracted services use Springdoc 3.0.1 for the Boot 4.0
generation, correcting the baseline's 3.1.0 mismatch. These choices follow the
[Cloud release compatibility statement](https://spring.io/blog/2026/01/29/spring-cloud-2025-1-1-aka-oakwood-has-been-released/)
and [Springdoc compatibility matrix](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot).
Dependency resolution/runtime validation is still required in an unrestricted
environment; local fallback tests use the pre-existing dependency cache.

Identity, Operations and Notifications are three separate Spring Boot executables.
The root Maven project aggregates builds only. Every service uses Boot's parent
directly, has its own application configuration, Dockerfile, tests and dependency
list. Gateway has no database. No shared backend library or cross-service Maven
dependency exists.

| Database | Owner | Tables |
|---|---|---|
| `identity` | Identity | `users`, `driver_profiles`, `client_profiles` |
| `operations` | Operations | credential-free `users` contact projection, driver availability projection, `vehicles`, `user_vehicle`, `trailers`, `trips`, `trip_stops`, `bookings`, `package_requests`, `package_items`, `event_outbox`, `manifest_jobs` |
| `notification` | Notifications | `inbox` |

There are no foreign keys or joins between
databases. The initialization script provisions separate login roles and revokes
default cross-database connection privileges. The PostgreSQL server is shared for
local convenience; its databases and credentials are separate.

The class named `User` in Operations is a local contact projection with externally
assigned IDs and **no password property**. It is not imported from Identity and
does not create accounts. Identity's JWT validation reads live role/status on
every introspection; downstream services obtain that validated principal through
`GET /api/users/me`. Contact-directory refresh is bounded to once per ten seconds
for reads; mutations force a fresh snapshot.
The current actor is refreshed even when the bulk directory is cached. This
preserves account revocation and current resource checks without copying secrets.
Directory reads require an independent service credential and are not gateway routes.

## Business invariants and consistency

Operations retains existing trip-row locks for seat/cargo reservations and resource
locks for publication/overlap checks. A confirmed booking reserves whole-trip seat
capacity. An approved package reserves whole-trip volume and weight; pending
packages do not. Capacity snapshots prevent later vehicle edits changing trips.
Trip cancellation atomically cancels active bookings/packages and writes recipient
events. Existing ownership and driver-contact restrictions remain in services.
Legacy vehicle assignment history and payment bookkeeping are retained.

Identity owns profile writes and driver temporary-password changes. Operations
obtains identity data through APIs, then uses its own tables within transport
transactions. A remote account change cannot be part of that database transaction;
an already authorized in-flight request can finish. SSE sessions expire after
55 seconds, forcing token/account revalidation on reconnect. The initial Compose
administrator must be provisioned on one identity instance only.

Flyway V1 migrations create new service schemas; Hibernate validates rather than
updates them. Applying V1 to an old nonempty monolithic database is unsupported.
Use the explicit [cutover](data-cutover.md). No distributed transaction coordinator
is used.

## Kafka: notification facts

| Setting | Value |
|---|---|
| Main topic | `transport.notifications.v1` |
| Failure topic | `transport.notifications.v1.DLT` |
| Partitions | 3 for both topics |
| Local replication factor | 1; this local broker is not a highly available cluster |
| Key | recipient ID as a string; per-recipient ordering |
| Group | `notification-inbox-v1` |
| Encoding | JSON payload, String key/value serializers; no Java type headers |
| Envelope | `schemaVersion`, UUID `eventId`, UTC `occurredAt`, `recipientId`, `type`, `title`, `message`, `relatedEntityType`, `relatedEntityId` |

Facts include `BOOKING_CONFIRMED`, `BOOKING_CANCELLED`, package lifecycle changes,
`TRIP_ASSIGNED`, `TRIP_ASSIGNMENT_CHANGED` and `TRIP_<status>`; the exact producers
are the existing `BookingService`, `PackageService` and `TripService` calls into
the Operations `NotificationService`. New facts require a backward-compatible
schema or a new topic/version.

The service writes `event_outbox` in the same JPA/JDBC transaction as the business
change. A scheduled publisher locks up to 50 pending rows with `SKIP LOCKED`, waits
for Kafka acknowledgement and then marks them published. A crash between broker
acknowledgement and database commit can republish a fact. The inbox uses `eventId`
as its primary key and `ON CONFLICT DO NOTHING`. This is at-least-once delivery
with idempotent persistence, not end-to-end exactly-once delivery.

Publishing failures retain the outbox row for a later scheduled retry. Consumer
failures use four two-second retries before the DLT recoverer. Failed DLT
publication also fails recovery, preserving the original record for retry. Offset
auto-commit is disabled; record acknowledgement occurs after the database method
transaction returns successfully. Inspect and repair poison records before
republishing their original JSON to the main topic with its original key/event ID.
Do not change IDs during replay. Published outbox retention/archival is an explicit
operational task; no automatic destructive cleanup runs.

## RabbitMQ: manifest work queue

| Resource | Name / behavior |
|---|---|
| Durable direct exchange | `transport.jobs` |
| Routing key | `manifest.generate` |
| Durable queue | `transport.manifest` |
| Dead-letter exchange | `transport.jobs.dead` |
| Dead-letter routing key | `manifest.failed` |
| Dead-letter queue | `transport.manifest.dead` |
| Message | UUID manifest job ID, text |

`POST /api/trips/{id}/manifest` verifies administrator/assigned-driver access,
captures a transport snapshot in `manifest_jobs` and returns 202. The database row
is the durable pending job. A dispatcher publishes with correlation data, publisher
confirms and mandatory returns; only a confirmed, routed message sets
`published_at`. Default persistent delivery is used for the durable queue.

The worker locks the job, skips completed duplicates, invokes the OpenFaaS function
with the stored snapshot and saves its JSON result in the same transaction.
Successful listener return acknowledges delivery. Four bounded delivery attempts
use Spring AMQP retry; exhausted messages dead-letter and the failure listener
sets job status to `FAILED`. If the process crashes after function execution but
before commit, retry is safe because the function has no side effects. A completed
job is not executed again. Users can request a new job after a failure.

Kafka conveys durable facts to independently evolving consumers; RabbitMQ assigns
one background command to a worker. Manifest commands are not duplicated onto the
Kafka notification stream.

## FaaS runtime

`functions/trip-manifest/Dockerfile` embeds the real OpenFaaS classic watchdog.
The watchdog handles HTTP and forks `node handler.mjs` for each invocation, passing
JSON through stdin and collecting stdout. The handler is a pure aggregation of
confirmed seats and approved cargo, accepts no database connection and has a 2 MB
input bound. Request service credentials are checked with constant-time comparison.
The watchdog enforces execution/read/write timeouts; nonzero handler exit fails
the invocation and activates the RabbitMQ retry policy.

Compose deploys the function runtime directly, without a paid cloud account or
the complete OpenFaaS management plane. `functions/stack.yml` also describes a
Dockerfile function for deployment with `faas-cli` to an existing OpenFaaS platform.
Compose does not claim scale-to-zero or autoscaling. The useful FaaS demonstration
is per-request function-process execution in the official runtime. [OpenFaaS
runtime contract](https://github.com/openfaas/classic-watchdog)

## Notifications and scaling

Inbox APIs select by the authenticated identity ID, including read-state updates.
The client supplies a sequence cursor via `Last-Event-ID` and its JWT via an
Authorization header. No JWT is placed in a URL. Each connection replays persisted
rows after its own cursor and receives heartbeats. Each tab maintains its own
session cursor and reconnects after failures. Toasts are visible and resource
queries refresh on new events.

Every Notifications instance polls the shared inbox for its own connected clients.
Thus consumer-group load distribution does not strand an SSE subscriber attached
to a different instance. Short inbox insert transactions take a PostgreSQL
advisory lock to preserve commit ordering of sequence cursors across consumers.
This avoids the allocated-before-commit sequence race. The polling interval is
1.5 seconds; this is near-real-time delivery and trades database polling work for
simple durable replay. One Notifications instance is deployed by default.

NGINX round-robins between `gateway-a` and `gateway-b` and disables buffering for
SSE. Both gateways are stateless and introspect the same issuer; any request may
reach either one. `X-Gateway-Instance` makes distribution observable. Services
validate authorization themselves even if reached on the private network. Other
services can be replicated independently, subject to bootstrap restrictions and
the broker partition count; the provided NGINX upstreams explicitly demonstrate
two gateways, not dynamic discovery of arbitrary new gateway replicas.

## Frontend boundaries

Shell owns navigation, authentication, dashboard, shared styling and live SSE.
Journeys owns trip/booking/package workflows. Management owns staff/fleet resource
screens. Account owns profile/inbox. Remotes are real independently built ESM
artifacts, fetched at runtime; the shell has no static imports of remote page
implementations. Shared React/router/auth/toast module URLs avoid duplicate
contexts. API/formatting/UI source is reused at build time within the monorepo.
Remotes do not import another remote's implementation. All APIs are same-origin
gateway routes; shell route guards complement server authorization.

Current limitations are recorded in [verification](../verification.md), including
unexecuted runtime checks and why baseline code remains present.
