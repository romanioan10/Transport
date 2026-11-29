# Packages, trailers and notifications

All routes below are relative to `/api`. Swagger exposes request/response schemas. Administrator and client lists use DTOs; operational access is checked against the assigned driver.

| Operation | Route | Access |
|---|---|---|
| List/create trailers | GET/POST `/trailers` | Admin |
| Update/delete unused trailer | PUT/DELETE `/trailers/{uuid}` | Admin |
| Driver availability | GET `/driver-profiles`, PUT `/driver-profiles/{userId}` | Admin |
| Vehicle operational status | PUT `/vehicles/{id}/operational-status?status=MAINTENANCE` | Admin |
| Create package | POST `/package-requests` | Client |
| List packages | GET `/package-requests` | Admin: all; client: own |
| Trip package manifest | GET `/package-requests/trip/{tripId}` | Admin or assigned driver |
| Review/cancel package | PUT `/package-requests/{id}/status` | Admin; owning client may cancel pending only |
| Set total price/payment | PUT `/package-requests/{id}/payment` | Admin |
| Own inbox | GET `/notifications` | Authenticated recipient |
| Mark own notification read | PUT `/notifications/{id}/read` | Authenticated recipient |

Create a trailer with `registrationNumber`, `volumeCapacityCm3`, `weightCapacityKg`, and `status` (`ACTIVE`, `INACTIVE`, `MAINTENANCE`). The UI accepts m³ and converts to cm³. Vehicle `capacityVolume` and trip `cargoVolumeCapacity` use cm³; existing rows must be checked for unit compatibility before real package approvals. Legacy capacities are not automatically multiplied because their existing meaning has not been verified.

Trip requests now accept optional `trailerId`. Snapshots add the selected trailer's cargo capacities to the vehicle's. The trailer must be active, have a complete schedule, and be free of overlapping planned/in-progress trips. Approved packages lock vehicle/trailer snapshots, as do confirmed passenger bookings. Package or booking history preserves route and schedule.

Package submission example:

```json
{
  "tripId": "<published-trip-uuid>",
  "pickup": {"country":"Romania","city":"Cluj-Napoca","addressLine":"Pickup address"},
  "delivery": {"country":"Italy","city":"Bologna","addressLine":"Delivery address"},
  "items": [{"lengthCm":40,"widthCm":30,"heightCm":25,"weightKg":5,"quantity":2,"description":"Boxes"}],
  "notes": "Call on arrival"
}
```

This request uses 60,000 cm³ and 10 kg. Omitted quantity defaults to one. Pending requests reserve no capacity. Approval checks summed approved volume and weight while holding the trip lock; it reserves the whole request. Rejection and cancellation consume nothing. Client cancellation of an approved request is forbidden. Trip cancellation cancels pending/approved packages and confirmed bookings, and stores notifications for the affected clients and assigned driver.

Payment bodies use `priceAmount`, three-letter uppercase `currency`, and `paymentStatus` (`UNPAID`, `PAID`). Prices are total amounts for the request, entered manually by an administrator.

Driver profile updates accept `active` and optional `temporaryPassword`. The password requires at least 12 characters and at most 72 UTF-8 bytes. Existing drivers without a profile retain active operational availability for compatibility; administrator updates and login persist their profile. Client profiles are created during registration/admin creation and backfilled at login. Account status independently controls login. Vehicles support maintenance status through the operational-status endpoint; maintenance blocks assignment. Administrator editing of client personal fields is rejected; clients update themselves through `/users/me`. Deleting an account disables it, preserving references. Vehicles with assignment history and trailers with trip history cannot be deleted.

Verification: frontend build/lint passed on 16 November 2026. New backend unit/MVC/PostgreSQL regression coverage is present; consult the handoff for execution results and environment blockers. Do not equate source coverage with a verified running workflow.
