# Transport monolith

The application has one Spring Boot backend and one React frontend. Service extraction, brokers, server push and micro frontends remain deferred. Phase 10 verified backend HTTP workflows against a random-port application and isolated PostgreSQL schemas; the container topology below still describes configuration rather than a certified Docker deployment. See the [verification handoff](implementation-progress-2026-11-18.md).

## C4 system context

```mermaid
flowchart LR
  Manager[Administrator] --> Platform[Transport Management Platform]
  Driver[Driver] --> Platform
  Client[Client] --> Platform
  Visitor[Public visitor] -->|Sanitized trip availability| Platform
```

## C4 containers

```mermaid
flowchart LR
  Browser[React application in browser] -->|REST /api + Bearer JWT| Proxy[Nginx frontend container]
  Proxy --> Backend[Spring Boot monolith]
  Backend --> Database[(PostgreSQL)]
```

## UML domain model

```mermaid
classDiagram
  User "1" -- "0..1" DriverProfile
  User "1" -- "0..1" ClientProfile
  User "1" <-- "0..*" Trip : assigned driver
  Vehicle "1" <-- "0..*" Trip
  Trailer "0..1" <-- "0..*" Trip
  Trip "1" *-- "0..*" TripStop
  TripStop *-- Location
  Trip "1" <-- "0..*" Booking
  User "1" <-- "0..*" Booking : client
  TripStop "1" <-- "0..*" Booking : pickup and dropoff
  Trip "1" <-- "0..*" PackageRequest
  User "1" <-- "0..*" PackageRequest : client
  PackageRequest "1" *-- "1..*" PackageItem
  PackageRequest *-- Location : pickup and delivery copies
  User "1" <-- "0..*" Notification : recipient
  class Trip {
    UUID id
    TripStatus status
    OffsetDateTime departureDateTime
    OffsetDateTime estimatedArrivalDateTime
    Integer passengerCapacity
    Double cargoVolumeCapacity
    Double cargoWeightCapacity
  }
  class PackageRequest {
    UUID id
    PackageStatus status
    BigDecimal priceAmount
    String currency
    PaymentStatus paymentStatus
  }
  class PackageItem {
    BigDecimal lengthCm
    BigDecimal widthCm
    BigDecimal heightCm
    BigDecimal weightKg
    int quantity
    volume() BigDecimal
    weight() BigDecimal
  }
```

`Location` is embedded and copied per use. New domain records inherit UUID identifiers and timestamps from `UuidEntity`. User and vehicle identifiers remain legacy numeric keys; migrating them is an outstanding PRD alignment item. `UserVehicle` remains a compatibility/history model, with trip assignments as the primary navigation workflow.

## UML package approval sequence

```mermaid
sequenceDiagram
  actor Admin
  participant API as PackageController
  participant Service as PackageService
  participant DB as PostgreSQL
  Admin->>API: PUT /package-requests/{id}/status APPROVED
  API->>API: JWT and ADMIN authorization
  API->>Service: status(id, APPROVED, actor)
  Service->>DB: Begin transaction and lock trip FOR UPDATE
  Service->>DB: Refresh request; read APPROVED cargo usage
  Service->>Service: Check lifecycle, future departure, volume and weight
  alt Both capacity limits satisfied
    Service->>DB: Update request to APPROVED
    Service->>DB: Store client and driver notifications
    Service->>DB: Commit
    Service-->>Admin: Approved DTO with limited driver contact
  else Insufficient capacity
    Service->>DB: Roll back
    Service-->>Admin: HTTP 409
  end
```

Seat booking, cargo approval and trip changes acquire the same trip lock. Resource assignment locks driver, then vehicle, then optional trailer before checking schedule overlaps. Existing snapshots remain authoritative when fleet capacities change. Notifications participate in the business transaction; no asynchronous infrastructure is introduced.

## C4 backend components

```mermaid
flowchart LR
  Client[React / Swagger / API client] --> Security[JWT filter and security chain]
  Security -->|Current account status and role| Identity[User repository]
  Security --> Controllers[REST controllers and DTO validation]
  Controllers --> Services[Transactional application services]
  Controllers --> Errors[JSON exception handler]
  Services --> Rules[Ownership, schedules and capacity rules]
  Services --> Repositories[JPA repositories and row locks]
  Services --> Inbox[Transactional notification service]
  Inbox --> Repositories
  Identity --> Database[(PostgreSQL)]
  Repositories --> Database
```

These components run in the same backend process and transaction manager. The React shell groups existing destinations in a desktop sidebar; a native modal navigation drawer handles smaller viewports. UI role navigation improves usability; backend authorization remains authoritative.

## UML passenger reservation sequence

```mermaid
sequenceDiagram
  actor Passenger
  participant API as BookingController
  participant Service as BookingService
  participant DB as PostgreSQL
  Passenger->>API: POST /bookings with Bearer token
  API->>API: CLIENT role and input validation
  API->>Service: create(request, authenticated client)
  Service->>DB: Begin transaction; lock trip FOR UPDATE
  Service->>Service: Check future PLANNED trip and ordered stops
  Service->>DB: Sum confirmed seats against snapshot
  alt Seats fit
    Service->>DB: Store confirmed booking
    Service->>DB: Store client and driver notifications
    Service->>DB: Commit
    Service-->>Passenger: Booking DTO
  else Insufficient seats
    Service->>DB: Roll back
    Service-->>Passenger: HTTP 409
  end
```

## Trip lifecycle

```mermaid
stateDiagram-v2
  [*] --> DRAFT: Administrator creates trip
  DRAFT --> PLANNED: Administrator publishes complete valid trip
  DRAFT --> CANCELLED: Administrator cancels
  PLANNED --> IN_PROGRESS: Administrator or assigned driver starts
  PLANNED --> CANCELLED: Administrator cancels
  IN_PROGRESS --> COMPLETED: Administrator or assigned driver completes
  IN_PROGRESS --> CANCELLED: Administrator cancels
  COMPLETED --> [*]
  CANCELLED --> [*]
```

Publication and start recheck active resources and overlaps. Cancellation propagates to confirmed passenger bookings and pending/approved packages in the same transaction. Final states do not return to scheduled status.

## Package decision lifecycle

```mermaid
stateDiagram-v2
  [*] --> PENDING: Client submits itemized request
  PENDING --> APPROVED: Administrator checks volume and weight
  PENDING --> REJECTED: Administrator rejects
  PENDING --> CANCELLED: Owner or administrator cancels
  APPROVED --> CANCELLED: Administrator or trip cancellation
  REJECTED --> [*]
  CANCELLED --> [*]
```

Only `APPROVED` requests consume cargo. Pending requests can exceed capacity because submission is a request for review, not a reservation. Approval is all-or-nothing; cancellation releases approved capacity. A completed trip's package history cannot be changed. Actual capacity, concurrency and notification rollback behavior is covered by the [test matrix](testing.md).
