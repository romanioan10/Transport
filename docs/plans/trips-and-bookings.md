# Trips and passenger bookings: first backend increment

## Scope and decisions

The user explicitly requested implementation of trips and bookings after deferring Flyway. Follow the existing backend-first PRD and preserve all current user/vehicle/assignment routes. Provide working APIs, PostgreSQL regression coverage, and updated Postman requests. Dashboard screens, trailers, driver operational profiles, packages, notifications, service extraction, and migrations remain separate increments.

- New trips, stops, and bookings use UUIDs and audit timestamps; existing user/vehicle IDs remain numeric.
- Add optional `passengerCapacity` to vehicle create/update requests. Omitted values preserve compatibility; existing vehicle rows receive no guessed seat counts. Their effective passenger capacity is zero until explicitly set.
- A trip is created as DRAFT, may have incomplete schedule/resources/stops, and must pass complete route/schedule/resource checks before becoming PLANNED. Scheduled timestamps require an explicit UTC offset.
- Use structured copy-per-use locations and ordered ORIGIN/INTERMEDIATE/DESTINATION stops. A published route has exactly one origin first and one destination last, with unique nonnegative order values.
- Trips snapshot the assigned vehicle's passenger and existing cargo capacity values. This increment preserves the existing cargo units; package-unit normalization is deferred.
- A published trip reserves one active driver account and one active vehicle. Check overlapping PLANNED/IN_PROGRESS trips using half-open intervals; adjacent trips are permitted. Recheck on publication and start.
- Public trip responses contain route, schedule, capacities, and remaining seats only. Administrative/assigned-driver endpoints carry operational details. Clients see only their bookings and limited driver contact after confirmation.
- Booking requests contain trip/stop IDs, seat count, and optional notes; client identity comes from authentication. Only confirmed bookings consume seats globally across the trip.
- Clients can cancel their own confirmed bookings before departure. Administrators can cancel confirmed bookings on unfinished trips. Cancellation is idempotent for already-cancelled records.
- Admins may enter total price, currency (EUR by default), and PAID/UNPAID status. Booking creation never accepts client-supplied price or status.
- Trip transitions: DRAFT -> PLANNED/CANCELLED; PLANNED -> IN_PROGRESS/CANCELLED; IN_PROGRESS -> COMPLETED/CANCELLED. Assigned drivers may only start/complete their trips. Completed/cancelled trips are terminal.
- Cancelling a trip atomically cancels its confirmed bookings. No hard-delete endpoints for trips/bookings.

## Critique and improvements before implementation

1. Counting remaining seats without locking permits simultaneous overbooking. Lock the trip row before booking, cancellation, resource changes, and trip transitions. Count confirmed seats only after obtaining that lock.
2. A conflict query alone permits simultaneous assignment of the same resources. Lock the driver row then vehicle row consistently before checking overlaps. Drafts do not reserve resources; publishing rechecks availability.
3. Replacing stops that have booking history would break foreign keys or rewrite historical journeys. Once any booking exists, freeze route and schedule edits and preserve stop IDs. Resource/snapshot changes remain blocked while confirmed bookings exist; unchanged resources retain their snapshots.
4. Existing vehicles lack passenger capacity. Add a nullable column and expose null as zero instead of adding a required column that cannot be populated safely for existing data.
5. Existing user/vehicle deletion must preserve new trip history. Trip foreign keys will prevent deletion; the existing HTTP 409 handler provides a safe response and existing delete transactions roll back assignment cleanup.
6. Read-before-lock entity loading can return stale booking state. Resolve its trip ID as a scalar, lock the trip, then load the booking for mutations.
7. The catch-all handler currently converts malformed JSON/UUIDs to HTTP 500. Add narrow HTTP 400 handlers and map lock contention to a retryable HTTP 409 response.

The PRD and existing code resolve the required decisions. The conservative pre-departure client-cancellation policy is explicit above and can be changed separately.

## Work plan

1. Add vehicle passenger capacity compatibility and trip/stop/booking models, DTOs, repositories, services, and controllers.
2. Enforce publication, overlap, ownership, seat accounting, lifecycle, history preservation, and payment rules in transactional services.
3. Add MVC authorization/input tests and PostgreSQL workflow/concurrency/rollback tests using isolated schemas and existing dependencies.
4. Extend the Postman collection/environment and document a complete manual trip/booking walkthrough.
5. Run `mvn clean test` with opt-in PostgreSQL tests enabled, check the diff, and update the handoff/tracker with precise evidence and limitations.

## Completion and evidence

- Implemented the backend increment and documented its endpoints, workflow, compatibility, and limits in `docs/trips-and-bookings.md`.
- Full `mvn clean test` with `TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/logistics` passed on 1 November 2026: **62 tests, zero failures/errors/skips** (32 MVC/security tests, 6 booking unit tests, 14 trip/booking PostgreSQL tests, 4 vehicle-deletion PostgreSQL tests, 2 JWT tests, 4 bootstrap tests).
- Verified two concurrent clients cannot book the last seat, concurrent publication cannot reserve the same vehicle twice, overlapping driver schedules are rejected, and adjacent intervals work.
- Verified cancelled bookings release seats, trip cancellation cascades to confirmed bookings, operational access is scoped to the assigned driver, snapshots stay stable, and booking-history stop references survive resource changes.
- Verified Hibernate `update` against a pre-existing vehicle row and that omitted passenger capacity updates preserve existing values.
- Verified trip foreign keys prevent user/vehicle deletion and roll back earlier legacy assignment cleanup.
- First run found one incomplete unit-test fixture (missing stop location); fixed it before the successful full run.
- Postman validation: **60 requests covering all 41 controller routes**, 22 populated JSON bodies checked, 116 scripts syntax-checked, future schedule generation and UUID capture simulated successfully.
- No new dependencies, Flyway setup, live application-data writes, frontend changes, or full Docker/browser verification in this increment. Test data stayed in temporary schemas removed by teardown.

Locking uses Spring Data JPA's [`@Lock`](https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html) with pessimistic write locks. Timestamp inputs use `OffsetDateTime`; Hibernate's [mapping documentation](https://docs.hibernate.org/orm/7.2/javadocs/org/hibernate/type/StandardBasicTypes.html) describes its timestamp mapping. Database tests verify the behavior used here.

## Completion and evidence

- Implemented the backend increment and documented its endpoints, workflow, compatibility, and limits in `docs/trips-and-bookings.md`.
- Full `mvn clean test` with `TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/logistics` passed on 1 November 2026: **62 tests, zero failures/errors/skips** (32 MVC/security tests, 6 booking unit tests, 14 trip/booking PostgreSQL tests, 4 vehicle-deletion PostgreSQL tests, 2 JWT tests, 4 bootstrap tests).
- Verified two concurrent clients cannot book the last seat, concurrent publication cannot reserve the same vehicle twice, overlapping driver schedules are rejected, and adjacent intervals work.
- Verified cancelled bookings release seats, trip cancellation cascades to confirmed bookings, operational access is scoped to the assigned driver, snapshots stay stable, and booking-history stop references survive resource changes.
- Verified Hibernate `update` against a pre-existing vehicle row and that omitted passenger capacity updates preserve existing values.
- Verified trip foreign keys prevent user/vehicle deletion and roll back earlier legacy assignment cleanup.
- First run found one incomplete unit-test fixture (missing stop location); fixed it before the successful full run.
- Postman validation: **60 requests covering all 41 controller routes**, 22 populated JSON bodies checked, 116 scripts syntax-checked, future schedule generation and UUID capture simulated successfully.
- No new dependencies, Flyway setup, live application-data writes, frontend changes, or full Docker/browser verification in this increment. Test data stayed in temporary schemas removed by teardown.

Locking uses Spring Data JPA's [`@Lock`](https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html) with pessimistic write locks. Timestamp inputs use `OffsetDateTime`; Hibernate's [mapping documentation](https://docs.hibernate.org/orm/7.2/javadocs/org/hibernate/type/StandardBasicTypes.html) describes its timestamp mapping. Database tests verify the behavior used here.
