# Event-driven communication between Spring Boot microservices using Kafka

This tutorial follows TransportApp's actual booking and trip-cancellation workflow.
The example uses the service implementations in this repository, not a separate
hello-world producer. Allow approximately three printed pages excluding reference
links. The code has unit coverage; full broker execution is pending the Docker and
network access described in [verification](../verification.md). Run the acceptance
exercise below before presenting it as a demonstrated distributed system.

## 1. The problem: a booking must survive an unavailable notification service

A client reserves seats on a future journey. Operations checks the trip, locks its
row, checks stop order and remaining capacity, and saves a confirmed booking.
The client and assigned driver should receive notifications. Later, if an
administrator cancels that trip, the booking and approved parcel requests must
be cancelled together, and affected people must be informed.

Calling a notification HTTP endpoint inside that business transaction couples
booking availability to notification availability. Sending a Kafka record before
the database commits creates another problem: the record might describe a booking
that rolls back. Sending after commit leaves a crash window where the booking is
saved but its notification is lost. We solve this database/message consistency
problem with a **transactional outbox** and an idempotent inbox consumer.

Operations and Notifications are independent Maven projects and JVMs. Operations
owns transport data and the outbox; Notifications owns a separate inbox database.
Kafka carries committed facts between them. The browser uses the REST gateway
and an authenticated SSE connection; it never talks to Kafka directly.

```mermaid
flowchart LR
  booking[Booking / trip cancellation transaction] --> outbox[(Operations event_outbox)]
  outbox --> publisher[Scheduled publisher]
  publisher --> kafka[Kafka: transport.notifications.v1]
  kafka --> consumer[Notification consumer group]
  consumer --> inbox[(Notification inbox)]
  inbox --> sse[SSE to recipient browser]
```

## 2. Prerequisites and configuration

Use Java 21, Maven 3.9+, Docker Compose v2, PostgreSQL, Kafka and the repository's
Spring Boot version. The Kafka starter version is managed by Boot, which selects
compatible Spring Kafka and client versions. Operations and Notifications each
declare `spring-boot-starter-kafka` in their own POM. They can build and run
independently when their infrastructure and Identity dependency are available.

The root Compose file starts Kafka in KRaft mode and a one-shot `kafka-init`
container. The initializer creates `transport.notifications.v1` and
`transport.notifications.v1.DLT` with three partitions each. For example, its
main-topic command is:

```sh
/opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 \
  --create --if-not-exists --topic transport.notifications.v1 \
  --partitions 3 --replication-factor 1
```

Replication factor one supports a local demonstration, not broker failover. Both
services use String serializers and put JSON inside the value. This keeps the
wire contract independent of Java package names:

```properties
spring.kafka.bootstrap-servers=${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}
spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer
spring.kafka.producer.acks=all
spring.kafka.producer.properties.enable.idempotence=true
spring.kafka.consumer.key-deserializer=org.apache.kafka.common.serialization.StringDeserializer
spring.kafka.consumer.value-deserializer=org.apache.kafka.common.serialization.StringDeserializer
spring.kafka.consumer.enable-auto-commit=false
spring.kafka.consumer.auto-offset-reset=earliest
spring.kafka.listener.ack-mode=record
```

These settings are in each service's `src/main/resources/application.properties`.
Do not hardcode broker credentials, database passwords or JWT secrets into the
example. The local Kafka endpoint is private inside the Compose network.

## 3. Define a stable event contract

Operations `NotificationService.Event` is the producer-side contract:

```java
public record Event(int schemaVersion, UUID eventId, Instant occurredAt,
    Long recipientId, String type, String title, String message,
    String relatedEntityType, String relatedEntityId) {}
```

The consumer defines its own equivalent record; it does not import an Operations
entity or service. `schemaVersion` permits explicit evolution. `eventId` is a
stable UUID used for deduplication and tracing. `occurredAt` records when the fact
was created. The recipient ID is the Kafka key, so one recipient's records stay
ordered in one partition. Payloads carry notification facts, not password hashes
or serialized JPA entity graphs.

For example, an existing `BookingService.create` call is:

```java
notifications.send(client, "BOOKING_CONFIRMED",
    "Your passenger booking is confirmed", trip.getId());
```

This invocation occurs inside the transactional booking service method. It does
not send directly to Kafka. `NotificationService.send` creates the envelope and
executes the actual outbox insert:

```java
jdbc.update("insert into event_outbox(id,partition_key,payload) values (?,?,?)",
    id, recipient.getId().toString(), json.writeValueAsString(event));
```

JPA and JDBC share the service's datasource and transaction manager. A failed
capacity check or later database error rolls back both booking and outbox. The
Flyway migration creates the table and its pending-row index. The opt-in
`OperationsSchemaPostgresTest` applies that migration, validates JPA mappings and
asserts that an outbox insert disappears when its enclosing transaction rolls back.

## 4. Publish committed outbox rows

The real publisher is `Operations/event/OutboxPublisher.java`. A scheduled,
transactional method selects pending rows:

```sql
select id,partition_key,payload from event_outbox
where published_at is null order by created_at
limit 50 for update skip locked
```

Row locks prevent concurrent publishers from claiming the same pending row at the
same time. `SKIP LOCKED` lets another replica process other rows without waiting.
For each selected row the implementation waits for Kafka's acknowledgement before
updating its publication marker:

```java
kafka.send("transport.notifications.v1",
    row.get("partition_key").toString(), row.get("payload").toString())
    .get(10, TimeUnit.SECONDS);
jdbc.update("update event_outbox set published_at=now() where id=?", row.get("id"));
```

If Kafka is unavailable, the row remains pending and a later scheduled pass retries.
A process can crash after Kafka accepts the record but before PostgreSQL commits
the marker. Therefore duplicate delivery is possible even with an idempotent Kafka
producer. The outbox closes the lost-message window; the consumer must separately
handle duplicates. This is at-least-once delivery, not an exactly-once claim.

## 5. Consume safely and deliver to the browser

The consumer is `Notifications/event/NotificationConsumer.java`:

```java
@KafkaListener(topics="transport.notifications.v1",
    groupId="notification-inbox-v1")
@Transactional
public void accept(String payload) {
    Event e=json.readValue(payload,Event.class);
    // Validate the envelope, then insert into the service-owned inbox.
    // The full implementation uses ON CONFLICT(id) DO NOTHING.
}
```

The shown body is abbreviated; follow the linked source for its envelope
validation, commit-order advisory lock and complete SQL. The inbox primary key
is the original event UUID. A repeated record does not create another notification.
The listener returns only after its database transaction commits, and the record
acknowledgement then advances consumption. Consumer-group members divide
partitions among themselves, rather than each processing every record.

The configured `DefaultErrorHandler` retries failures four times with a two-second
backoff, then sends the original record to the `.DLT` topic. Failure to publish
to that topic is also treated as failure; recovery does not silently discard the
original. Investigate invalid payloads and infrastructure errors separately. Replay
a repaired record with the original event ID so inbox deduplication still works.

Notifications' SSE controller polls persisted inbox rows for each connected
recipient and sends event IDs as replay cursors. This decouples connection
placement from which Kafka consumer handled the event. The shell uses fetch-based
SSE with a Bearer header, reconnects using `Last-Event-ID`, displays a toast and
refreshes visible resources. It does not put JWTs in query strings. Inbox reads and
mark-read updates always include the authenticated recipient ID.

## 6. Run and verify the real example

From the repository root, generate ignored local credentials, configure first-admin
bootstrap in `.env`, and start the application:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Initialize-Microservices.ps1
docker compose up --build --wait --wait-timeout 360
```

Open `http://localhost:5173`. As administrator, create a driver and vehicle, create
a future trip with ordered origin/destination stops, and publish it. Register a
client in another browser window and reserve seats. Observe the booking
confirmation inbox/toast. Keep that client window open, then cancel the trip as
administrator. The client's cancellation should appear automatically, and its
booking should now be cancelled. Refresh/reconnect and confirm the stored inbox
remains available without duplicate records.

Inspect publication and consumption without printing credentials:

```powershell
docker compose logs --tail 100 operations-service notification-service
docker compose exec postgres psql -U postgres -d operations -c "select id,published_at from event_outbox order by created_at desc limit 10"
docker compose exec postgres psql -U postgres -d notification -c "select id,type,recipient_id from inbox order by sequence desc limit 10"
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --group notification-inbox-v1
```

The log event IDs should match the outbox/inbox IDs. For automated acceptance,
set `TEST_ADMIN_EMAIL` and `TEST_ADMIN_PASSWORD` for an existing administrator and
run `node scripts/Test-DistributedSystem.mjs`. It creates synthetic business data,
checks cancellation reaches the inbox and an authenticated SSE stream, and tests
that another client cannot mark the notification read. Unit checks are available
through each service's Maven build. Retain local test output as demonstration
evidence; do not claim an unexecuted check passed.

## 7. What this approach provides and what it costs

Operations can commit business work while Notifications is temporarily unavailable.
Persisted events can be retried, inspected and replayed. Independent consumer
groups can later derive other read models without adding calls to booking logic.
Service-owned databases avoid cross-service joins and shared entity lifecycles.

The costs are eventual notification delivery, duplicate-message handling and
additional infrastructure. Polling introduces a short delay, published outbox rows
need a retention policy, and a single local Kafka broker has no failover. These
are explicit limits. Keeping capacity decisions in one Operations transaction
avoids introducing a distributed booking saga merely to increase service count.

Source references: [outbox writer](../../Backend/operations-service/src/main/java/org/transport/service/NotificationService.java),
[publisher](../../Backend/operations-service/src/main/java/org/transport/event/OutboxPublisher.java),
[consumer](../../Backend/notification-service/src/main/java/org/transport/event/NotificationConsumer.java),
[Spring Kafka quick tour](https://docs.spring.io/spring-kafka/reference/4.0/quick-tour.html),
[Spring Kafka error handling](https://docs.spring.io/spring-kafka/reference/4.0/kafka/annotation-error-handling.html).
