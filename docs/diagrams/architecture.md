# Architecture diagrams

Diagrams describe the source/configuration shipped in this repository. Runtime
acceptance is still pending; see [verification](../verification.md).

## C4 level 1: system context

```mermaid
C4Context
  Person(admin, "Administrator", "Plans journeys and manages resources")
  Person(driver, "Driver", "Operates assigned trips")
  Person(client, "Client", "Reserves seats and requests parcel transport")
  System(platform, "Transport Management Platform", "Secured web application for passenger and parcel transport")
  Rel(admin, platform, "Manages operations", "HTTPS/browser")
  Rel(driver, platform, "Views and updates assigned trips", "HTTPS/browser")
  Rel(client, platform, "Books and receives notifications", "HTTPS/browser")
```

The function runtime, databases and brokers are internally deployed components,
not external business systems. No mail/payment/cloud provider is claimed.

## C4 level 2: containers

```mermaid
flowchart TB
  user[Administrator / Driver / Client]
  nginx[NGINX public entry point and load balancer]
  shell[React shell]
  journeys[Journeys ESM microfrontend]
  management[Management ESM microfrontend]
  account[Account ESM microfrontend]
  shared[Shared React / Router / Auth runtime]
  ga[Spring Cloud Gateway A]
  gb[Spring Cloud Gateway B]
  identity[Identity service JVM]
  operations[Operations service JVM]
  notification[Notification service JVM]
  idb[(Identity PostgreSQL database)]
  odb[(Operations PostgreSQL database)]
  ndb[(Notification PostgreSQL database)]
  kafka[Kafka event stream]
  rabbit[RabbitMQ work queue]
  fn[OpenFaaS watchdog + per-request Node function]
  user --> nginx
  nginx --> shell & journeys & management & account & shared
  shell -.runtime ESM imports.-> journeys & management & account & shared
  nginx --> ga & gb
  ga & gb --> identity & operations & notification
  operations & notification -->|live identity validation| identity
  identity --> idb
  operations --> odb
  notification --> ndb
  operations -->|outbox facts| kafka
  kafka -->|consumer group| notification
  notification -->|authenticated SSE via gateway / NGINX| user
  operations -->|manifest job ID| rabbit
  rabbit -->|worker command| operations
  operations -->|authorized snapshot invocation| fn
```

Each frontend box is a separate static server container. Three logical databases
share one PostgreSQL server in Compose. Only NGINX publishes a host port.

## C4 level 3: Operations components

```mermaid
flowchart LR
  gateway[API Gateway]
  filter[JWT introspection filter + contact synchronizer]
  identity[Identity REST API]
  controllers[Trip / Booking / Package / Fleet controllers]
  services[Transport domain services + row locks]
  repositories[JPA repositories]
  sender[NotificationService: outbox writer]
  publisher[Scheduled OutboxPublisher]
  manifest[ManifestController]
  dispatcher[ManifestJobs dispatcher / worker]
  db[(Operations database)]
  kafka[Kafka]
  rabbit[RabbitMQ]
  fn[Manifest FaaS runtime]
  gateway --> filter --> controllers --> services --> repositories --> db
  filter --> identity
  filter --> db
  services --> sender --> db
  db --> publisher --> kafka
  gateway --> manifest --> services
  manifest --> db
  db --> dispatcher --> rabbit
  rabbit --> dispatcher --> fn
  dispatcher --> db
```

## UML use cases

```plantuml
@startuml
left to right direction
actor Client
actor Driver
actor Administrator
rectangle "Transport Management Platform" {
  usecase "Register / log in" as Auth
  usecase "Browse available trips" as Browse
  usecase "Reserve / cancel seats" as Booking
  usecase "Submit / cancel parcel request" as Parcel
  usecase "Read own live notifications" as Inbox
  usecase "View assigned journey and contacts" as Assigned
  usecase "Start / complete assigned trip" as Status
  usecase "Generate manifest summary" as Manifest
  usecase "Manage people and fleet" as Resources
  usecase "Schedule / publish / cancel trip" as Schedule
  usecase "Review parcels / record payments" as Review
}
Client --> Auth
Client --> Browse
Client --> Booking
Client --> Parcel
Client --> Inbox
Driver --> Auth
Driver --> Assigned
Driver --> Status
Driver --> Manifest
Driver --> Inbox
Administrator --> Auth
Administrator --> Resources
Administrator --> Schedule
Administrator --> Review
Administrator --> Manifest
Administrator --> Inbox
@enduml
```

## UML sequence: booking and notification

```mermaid
sequenceDiagram
  actor C as Client
  participant G as NGINX / Gateway
  participant I as Identity
  participant O as Operations
  participant D as Operations DB
  participant K as Kafka
  participant N as Notifications
  participant B as Inbox DB
  C->>G: POST /api/bookings + Bearer
  G->>I: Validate current JWT/account
  G->>O: Forward authorized request
  O->>I: Validate JWT + refresh contact projection
  O->>D: Begin; lock trip; check seats and stop order
  O->>D: Insert confirmed booking + recipient event_outbox rows
  O->>D: Commit
  O-->>C: Booking DTO
  loop Outbox publisher
    O->>D: Lock pending events SKIP LOCKED
    O->>K: JSON fact keyed by recipient
    K-->>O: Producer acknowledgement
    O->>D: Mark published; commit
  end
  K->>N: Consumer group delivery
  N->>B: Insert event ID ON CONFLICT DO NOTHING; commit
  N-->>K: Record acknowledgement
  N->>B: Poll persisted rows after each connected user's cursor
  N-->>C: Authenticated SSE through gateway
  C->>G: Refresh visible business resources
```

The notification recipient depends on the business event; booking confirmation
notifies its client/driver, while trip cancellation notifies affected clients.

## UML sequence: cancellation transaction

```mermaid
sequenceDiagram
  actor A as Administrator
  participant O as Operations / TripService
  participant D as Operations database
  participant P as Outbox publisher
  participant N as Kafka / Notifications
  A->>O: PUT trip status CANCELLED
  O->>D: Lock trip and validate transition
  O->>D: Cancel confirmed bookings and pending/approved parcels
  O->>D: Set trip CANCELLED
  O->>D: Add driver/client notification facts to outbox
  O->>D: Commit all changes together
  O-->>A: Cancelled trip DTO
  P->>D: Read committed pending events
  P->>N: Publish recipient facts
```

## UML sequence: RabbitMQ and FaaS

```mermaid
sequenceDiagram
  actor A as Administrator / assigned Driver
  participant O as Operations
  participant D as Operations DB
  participant R as RabbitMQ
  participant W as OpenFaaS watchdog
  participant F as Node handler process
  A->>O: POST /api/trips/{id}/manifest
  O->>D: Store authorized snapshot + pending job
  O-->>A: 202 job ID
  O->>R: Publish job ID with confirm + mandatory routing
  R-->>O: Routed publisher acknowledgement
  O->>D: Mark dispatched
  R->>O: Deliver work command
  O->>D: Lock job; skip if completed
  O->>W: HTTP snapshot + service credential
  W->>F: Fork handler; JSON stdin
  F-->>W: JSON aggregate stdout; exit
  W-->>O: JSON function result
  O->>D: Save COMPLETED result; commit
  O-->>R: Listener success acknowledgement
  A->>O: GET /api/reports/{id}
  O-->>A: Status and result after ownership check
```

## UML class diagram: capacity and outbox boundary

```mermaid
classDiagram
  class Trip {
    UUID id
    TripStatus status
    Integer passengerCapacity
    Double cargoVolumeCapacity
    Double cargoWeightCapacity
  }
  class Booking {
    UUID id
    int seatCount
    BookingStatus status
    PaymentStatus paymentStatus
  }
  class PackageRequest {
    UUID id
    PackageStatus status
    volume() BigDecimal
    weight() BigDecimal
  }
  class PackageItem {
    BigDecimal lengthCm
    BigDecimal widthCm
    BigDecimal heightCm
    BigDecimal weightKg
    int quantity
  }
  class TripService {
    changeStatus(id, target, actor)
    requireOperationalAccess(trip, actor)
  }
  class BookingService {
    create(request, actor)
    cancel(id, actor)
  }
  class NotificationService {
    send(recipient, type, message, tripId)
    admins(type, message, tripId)
  }
  class Event {
    int schemaVersion
    UUID eventId
    Instant occurredAt
    Long recipientId
  }
  class OutboxPublisher {
    publish()
  }
  Trip "1" --> "*" Booking
  Trip "1" --> "*" PackageRequest
  PackageRequest "1" *-- "*" PackageItem
  TripService --> Trip
  BookingService --> Booking
  BookingService --> TripService
  TripService --> NotificationService
  BookingService --> NotificationService
  NotificationService ..> Event : writes JSON to outbox
  OutboxPublisher ..> Event : publishes committed JSON
```
