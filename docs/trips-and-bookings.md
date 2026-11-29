# Trips and passenger bookings

This increment adds backend/Postman workflows. Existing account, vehicle, and direct driver-assignment workflows remain available. Trips use their own scheduled resource assignments; they do not reuse the legacy `user_vehicle` assignment as their schedule.

The subsequent [frontend increment](../frontend/README.md) now provides trip planning, booking, driver, and administrative screens for these workflows. The Postman walkthrough below remains useful for learning and direct API checks.

## Try the workflow

Restart the backend and reimport the [collection](../postman/TransportApp.postman_collection.json) and [environment](../postman/TransportApp.local.postman_environment.json). Select **TransportApp - Local** and supply your administrator credentials.

1. **Login as admin** and **Create driver** if you need a test driver.
2. **Create vehicle** with `passengerCapacity: 8`. To reuse a vehicle, set its `vehicleId` and `licensePlate` and send **Update vehicle** with the intended capacity.
3. **Trips / Create trip draft with resources - Admin**. It generates future departure/arrival timestamps if blank and saves the trip and pickup/drop-off stop UUIDs.
4. **Publish trip - Admin** changes DRAFT to PLANNED after validating route, schedule, resources, capacity snapshots, and resource availability.
5. **List available trips - Public** works without authentication and shows remaining seats without contact information.
6. **Register client** or **Login as client**.
7. Set `seatCount` and send **Passenger bookings / Book passenger seats - Client**. It saves `bookingId` and returns a CONFIRMED booking if capacity permits.
8. Inspect **My bookings - Client**, **Bookings for trip - Admin**, and **My assigned trips - Driver** using the corresponding role's login.
9. **Cancel my booking - Client** releases seats before departure. Alternatively, **Cancel trip - Admin** cancels every confirmed booking on that trip in one transaction.

Postman keeps separate administrator/client/driver tokens, so changing the latest login does not require replacing headers manually. Send requests individually; starting/completing/cancelling a trip changes which later operations are allowed.

## API reference

All paths below are relative to `http://localhost:8080/api`. New trip, stop, and booking identifiers are UUIDs; existing driver/user/vehicle identifiers remain numeric.

| Method | Path | Access |
|---|---|---|
| GET | `/trips/available` | Public, future PLANNED trips only. |
| GET | `/trips/available/{id}` | Public sanitized trip details. |
| GET | `/trips` | Administrator; all trips including drafts/history. |
| POST | `/trips` | Administrator; creates a DRAFT. |
| GET | `/trips/mine` | Driver; only assigned trips. |
| GET | `/trips/{id}` | Administrator or the assigned driver. |
| PUT | `/trips/{id}` | Administrator; full update of a draft/planned trip. |
| PUT | `/trips/{id}/status` | Administrator or assigned driver, subject to transitions. |
| GET | `/trips/{id}/bookings` | Administrator or the assigned driver. |
| POST | `/bookings` | Active client; identity comes from the authenticated account. |
| GET | `/bookings` | Administrator. |
| GET | `/bookings/mine` | Client; own booking history. |
| GET | `/bookings/{id}` | Administrator, booking owner, or the trip's assigned driver. |
| POST | `/bookings/{id}/cancel` | Administrator or booking owner. |
| PUT | `/bookings/{id}/payment` | Administrator; manual total price/currency/payment status. |

Success responses are HTTP 200. Validation/business-rule errors use HTTP 400, unauthorized ownership access HTTP 403, missing/unavailable records HTTP 404, and capacity/scheduling/data conflicts HTTP 409. Malformed UUIDs, JSON, and timestamps without an offset return HTTP 400.

### Trip request

`POST /trips` and `PUT /trips/{id}` share this structure. Postman generates future dates; replace the example dates below when appropriate.

```json
{
  "departureDateTime": "2030-06-01T08:00:00+03:00",
  "estimatedArrivalDateTime": "2030-06-02T08:00:00+02:00",
  "driverId": 1,
  "vehicleId": 1,
  "stops": [
    {
      "stopOrder": 0,
      "type": "ORIGIN",
      "location": { "country": "Romania", "city": "Cluj-Napoca", "addressLine": "Bus station" }
    },
    {
      "stopOrder": 1,
      "type": "DESTINATION",
      "location": { "country": "Italy", "city": "Bologna", "addressLine": "Bus station" }
    }
  ]
}
```

An empty `{}` creates an incomplete draft. Resource assignment requires both departure and estimated arrival; estimated arrival must follow departure. Published trips require a future departure, active DRIVER account, active vehicle, complete nonnegative capacity snapshots, and a valid route. Stop orders are unique nonnegative integers, with exactly one ORIGIN first and one DESTINATION last; optional middle stops are INTERMEDIATE. Locations may also include `label`, `latitude`, and `longitude` and are copied per stop rather than globally shared.

Administrative/driver trip responses wrap the public projection in `trip`, alongside `driverId`, `vehicleId`, and driver details. Public responses return that sanitized projection directly. Use returned stop UUIDs for booking; order numbers are not stop identifiers.

### Booking request

```json
{
  "tripId": "<trip UUID>",
  "pickupStopId": "<earlier stop UUID on this trip>",
  "dropOffStopId": "<later stop UUID on this trip>",
  "seatCount": 2,
  "notes": "Optional notes"
}
```

Do not supply a client ID, confirmation status, price, or remaining seats. These are controlled by the server. A booking reserves its seats for the entire trip, regardless of the selected route segment. Only CONFIRMED bookings consume seats.

Bookings initially have no price, currency EUR, and payment status UNPAID. Administrators can set a total nonnegative `priceAmount` (at most two decimal places), a three-uppercase-letter `currency`, and `paymentStatus` PAID or UNPAID using the payment endpoint. This records a manual payment; it does not charge anyone.

## Lifecycles, consistency, and history

- DRAFT -> PLANNED or CANCELLED.
- PLANNED -> IN_PROGRESS or CANCELLED.
- IN_PROGRESS -> COMPLETED or CANCELLED.
- COMPLETED and CANCELLED are terminal. Assigned drivers can only start and complete their own trips; administrators control publication and cancellation.
- Clients can cancel their own confirmed bookings before departure. Administrators can cancel on unfinished trips. Repeating cancellation of an already-cancelled booking is harmless.
- Publishing and resource assignment reject overlapping PLANNED/IN_PROGRESS schedules. Adjacent intervals are allowed. Drafts do not reserve resources; publication rechecks them.
- Trip mutations and seat reservations lock the trip row. Resource scheduling consistently locks driver then vehicle rows before checking overlap. PostgreSQL tests cover simultaneous booking and publication requests.
- Passenger and existing cargo capacities are snapshotted on the trip. Editing the vehicle later does not modify those snapshots.
- With confirmed bookings, the assigned vehicle and capacity snapshots are locked. After cancellation of all bookings, resources may change but historical route/stop references remain.
- Once any booking history exists, route and schedule edits are rejected. Unchanged stop IDs remain stable. Trips without booking history may replace their stops transactionally.
- Trips and bookings have cancellation/status operations rather than hard-delete endpoints. Vehicle or user deletion returns HTTP 409 if trip history still references the record; earlier assignment cleanup rolls back with that failure.

## Compatibility and increment boundaries

Vehicle create/update requests now optionally accept `passengerCapacity`. Existing rows are preserved with a nullable new column and expose zero seats until an explicit value is set. Omitting passenger capacity during an update preserves its current value. No Flyway dependency or migration was added; the existing configured Hibernate schema-update behavior remains in use.

This increment uses existing active user/vehicle flags for eligibility. Trailer support, separate driver operational status, package/cargo reservations, notifications, and trip/booking dashboard screens are not implemented here. Cargo snapshot values retain the existing vehicle API's units; package-unit standardization remains future work. Existing React screens continue to use their current API contracts; use Postman for the new workflows.

## Verification

Run the normal tests with `mvn -f Backend/pom.xml clean test`. To include real PostgreSQL workflows and concurrency checks, set `TEST_DATABASE_URL` first; optional credentials are `TEST_DATABASE_USERNAME` and `TEST_DATABASE_PASSWORD`.

The PostgreSQL suites create unique temporary schemas and remove them afterward. The trip/booking suite starts with an existing vehicle row and Hibernate `update` to exercise compatibility with pre-existing data. Full Docker/browser workflows remain separate from these API/service/database checks.
