# Local demo data

User-authorized sample-data population, 16 November 2026. No application code or schema changes.

## Reviewed plan

1. Read the running API's existing records and authenticate the current administrator. Preserve all existing accounts, vehicles, trips, bookings, and administrator credentials.
2. Add four fictional drivers, six fictional clients, six vehicles and three trailers. Use clearly marked demo emails/registrations. Include maintenance, inactive-resource and disabled-account examples without assigning them to trips.
3. Create ten Romania–Italy journeys relative to the first seed date: seven scheduled, two editable drafts and one cancelled journey. Avoid overlapping assignments. Keep future journeys ready for the user to start/complete rather than fabricate historical timestamps.
4. Add eighteen passenger reservations and eleven package requests through the normal API. Include paid/unpaid, pending/approved/rejected/cancelled examples and one fully booked departure. Let normal business operations generate stored notifications.
5. Verify capacities, release after cancellation, driver/client views, admin notifications, and preservation of baseline record IDs. Rerun the seeder to confirm it does not duplicate records or reset edits.

## Critique and adjustments

- API creation preserves BCrypt passwords, operational profiles, capacity snapshots, notifications and validation. Direct SQL fixtures could bypass those rules and will not be used.
- Use a local-only seeding script, dedicated demo records and an ignored manifest with created IDs/stage markers. Each API write is a separate transaction; a failed run retains its manifest and can resume. Never wipe the database to recover.
- Store generated demo passwords in ignored `Backend/.env.demo`; never commit passwords or tokens. The existing administrator password is provided through the process environment, not stored in the seeder.
- New cargo capacities use cubic centimetres and kilograms; existing capacity values are not converted.
- Completed/on-road history is intentionally not fabricated by backdating records or forcing premature status transitions. The user can practice those actions on the scheduled demo journeys.
- A completed rerun reads and verifies existing demo records; it must not restore statuses, prices, schedules or passwords the user has edited.

## Verification

Completed through the running local API. Added 10 accounts, 6 vehicles, 3 trailers, 10 trips, 18 bookings and 11 packages. Existing totals afterward: 15 users, 7 vehicles, 3 trailers, 11 trips, 19 bookings and 11 packages. All baseline record IDs and the active administrator were preserved.

Verified seven scheduled / two draft / one cancelled demo trips; sixteen confirmed / two cancelled bookings; ten paid / eight unpaid booking records; four pending / three approved / two rejected / two cancelled packages. Passenger availability reconciles with confirmed booking counts, all cargo capacities are nonnegative, and the cancelled trip has full passenger/cargo capacity restored.

Verified demo driver and client login, three assigned driver trips, four client-owned bookings, administrator-only and other-driver access rejection (403), and a full trip rejecting an extra reservation (409) without creating a record. Normal package workflows generated eleven administrator notifications, two marked read and nine unread.

A completed second seed run preserved SHA-256 snapshots of all API-visible user, vehicle, trailer, trip, booking, package, notification, assignment and driver-profile records. No duplicates or resets occurred. Passwords/tokens were not printed; the ignored credentials file and manifest are excluded from Git. The first script-file invocation was blocked by local PowerShell execution policy; executing the reviewed script content in the current session succeeded without changing that policy. No application/schema changes or new dependencies were needed.
