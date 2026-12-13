# Reliable event streaming between microservices with Apache Kafka

**A practical tutorial using TransportApp — approximately three pages**

Public example: [romanioan10/Transport](https://github.com/romanioan10/Transport).
The code discussed is available at commit
[`ed0e015`](https://github.com/romanioan10/Transport/tree/ed0e0158a324af1befe241e4862a361f09ced463).
The commands below use PowerShell and Docker Compose.

## 1. Understand the problem and record an event

When an administrator cancels a trip, TransportApp cancels the affected bookings
and parcel requests and notifies their owners. Operations owns the transport
records; Notifications owns each user's inbox. These services run independently
and use separate PostgreSQL databases.

A direct HTTP call from Operations to Notifications creates a failure problem:
the trip cancellation might commit while the notification request fails. Sending
the notification first reverses the risk: a passenger might receive a cancellation
notice for a database transaction that subsequently rolls back.

The implementation solves this with a **transactional outbox**. Operations saves
the business change and an event in its own database transaction. A background
publisher later sends that event to Kafka. Notifications consumes it and creates
a durable inbox entry. Delivery is asynchronous, so the cancellation can succeed
while the inbox catches up.

```text
Administrator cancels a trip
          |
          v
Operations database transaction
  [trip + bookings + parcels + event_outbox]
          |
          v
OutboxPublisher --> Kafka: transport.notifications.v1
                                  |
                                  v
                         NotificationConsumer
                                  |
                                  v
                       Notifications database: inbox
                                  |
                                  v
                       Authenticated REST / SSE --> browser
```

Start with [TripService.java](../../operations-service/src/main/java/org/transport/service/TripService.java).
Its cancellation path calls `NotificationService.send(...)` for affected users.
That method participates in the business transaction and executes:

```java
jdbc.update("insert into event_outbox(id,partition_key,payload) values (?,?,?)",
    id, recipient.getId().toString(), json.writeValueAsString(event));
```

The event contains `schemaVersion`, `eventId`, `occurredAt`, `recipientId`,
`type`, `title`, `message`, and the related entity's type and ID. `eventId` is a
UUID identifying one notification event; it stays unchanged across publication
retries. `schemaVersion` lets the consumer reject unsupported contracts. Events
carry the information needed to construct a notification without including
passwords or access tokens.

The outbox table has a nullable `published_at` column. A committed row with no
publication timestamp is work still awaiting delivery. If the business
transaction rolls back, its outbox inserts roll back too.

## 2. Publish, consume, and handle failures

[OutboxPublisher.java](../../operations-service/src/main/java/org/transport/event/OutboxPublisher.java)
runs with a one-second fixed delay. Inside a transaction, it selects up to 50
pending rows using `FOR UPDATE SKIP LOCKED`, sends them, and marks successful
sends as published:

```java
kafka.send("transport.notifications.v1",
    row.get("partition_key").toString(),
    row.get("payload").toString()).get(10, TimeUnit.SECONDS);
jdbc.update("update event_outbox set published_at=now() where id=?",
    row.get("id"));
```

Waiting for the send result avoids marking a failed send as delivered. A failure
leaves the event pending for a later attempt. However, Kafka can acknowledge a
record just before the process crashes without committing `published_at`. The
publisher will then send the same event again. This design therefore requires
duplicate-tolerant processing.

The producer enables idempotence and `acks=all`. These settings help with Kafka
producer retries; they do not make a PostgreSQL update and a Kafka send one atomic
operation. The application still handles the crash window described above.

[NotificationConsumer.java](../../notification-service/src/main/java/org/transport/event/NotificationConsumer.java)
subscribes with:

```java
@KafkaListener(topics="transport.notifications.v1",
               groupId="notification-inbox-v1")
```

After validating the payload, it inserts the event into `inbox` using
`ON CONFLICT(id) DO NOTHING`. The primary key is the event UUID, so redelivering
the same event does not create another inbox row. Distinct business events can
still produce separate notices for the same trip. Consumer auto-commit is
disabled and record acknowledgement is configured; a crash between the database
commit and offset commit can cause redelivery, which this insert tolerates.

Kafka partitions provide parallelism. This topic has three partitions and uses
the recipient ID as its key. With a fixed partition count, the same recipient's
records go to the same partition. Kafka preserves partition log order, but that
does not establish business ordering across concurrent outbox publishers. A
consumer group distributes partitions among its members; a separate analytics
service could use another group to consume independently. See
[Kafka's consumer documentation](https://kafka.apache.org/44/javadoc/org/apache/kafka/clients/consumer/KafkaConsumer.html).

The configured error handler uses `FixedBackOff(2000, 4)` and
`DeadLetterPublishingRecoverer`: retryable failures receive up to four retries
with two-second delays before recovery to `transport.notifications.v1.DLT`.
Exceptions classified as fatal may skip retries. The DLT must have matching
partitions, as configured in Compose. Failed DLT publication is also treated as
an error. A DLT record requires investigation and deliberate replay after fixing
the cause; the application does not automatically repair it. See
[Spring Kafka error handling](https://docs.spring.io/spring-kafka/reference/4.0/kafka/annotation-error-handling.html).

## 3. Run and observe the example

Use Docker Desktop with Linux containers, Docker Compose v2, Git, PowerShell,
and Node.js 24 for the acceptance script. Docker builds the Java and frontend
applications, so host Maven and pnpm are unnecessary for this Compose workflow.
Registry access is required on the first build.

```powershell
git clone https://github.com/romanioan10/Transport.git
Set-Location Transport
git checkout ed0e0158a324af1befe241e4862a361f09ced463
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Initialize-Microservices.ps1
```

In the generated, ignored `.env`, set `BOOTSTRAP_ADMIN_ENABLED=true`, choose
`BOOTSTRAP_ADMIN_EMAIL` and a strong `BOOTSTRAP_ADMIN_PASSWORD`, and keep the
generated service secrets. Start the stack:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/Start-Platform.ps1
docker compose ps
```

Use the application URL printed by the startup script; its port can change if
5173 is occupied. Inspect the event topic:

```powershell
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic transport.notifications.v1
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic transport.notifications.v1 --from-beginning --property print.key=true
```

Leave the console consumer running in one terminal. In another, execute the
repository's full-stack acceptance scenario against this development database:

```powershell
$env:TEST_BASE_URL='http://localhost:5173' # Replace with the printed URL.
$env:TEST_ADMIN_EMAIL=Read-Host 'Configured administrator email'
$env:TEST_ADMIN_PASSWORD=Read-Host 'Configured administrator password' -MaskInput
node scripts/Test-DistributedSystem.mjs
Remove-Item Env:TEST_ADMIN_PASSWORD
```

`-MaskInput` requires PowerShell 7; on Windows PowerShell 5.1, supply the variable
through your terminal's environment configuration instead. The script creates
test users, a vehicle, a trip, bookings, and a parcel request, then cancels the
trip. It waits for a `TRIP_CANCELLED` inbox item and checks authenticated SSE
delivery. It also checks RabbitMQ/FaaS and other platform features, so failures
before cancellation may concern those dependencies. Records remain for inspection.

Expected evidence is a JSON event in the console, a publisher log entry, and a
consumer entry showing `inserted=1`:

```powershell
docker compose logs --tail 100 operations-service notification-service
```

For a recovery experiment, stop Notifications with
`docker compose stop notification-service`. Cancel another booked trip as an
administrator in the UI, then run `docker compose start notification-service`.
Operations can still publish while the consumer is stopped. On restart, the
consumer should resume from its committed offsets and create the missing inbox
entry, provided Kafka retained the records.

This example demonstrates eventual consistency and duplicate suppression. Its
single Kafka broker and replication factor of one provide no broker redundancy.
Three partitions permit at most three active partition consumers in this group,
but the consumer's database advisory lock serializes inbox writes, limiting
throughput. Production expansion also needs broker security, retention planning,
monitoring, and outbox cleanup. Kafka ordering and delivery boundaries are
explained in the [Kafka design documentation](https://kafka.apache.org/40/design/design/).

**Verification note:** the tutorial was checked against the source and public
repository. The runtime steps and outage experiment describe reproducible checks;
they were not executed as part of writing this tutorial.
