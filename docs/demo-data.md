# Working with the local demo dataset

The local transport database now contains a fictional Romania–Italy practice dataset. Existing records and the administrator account were preserved. The data was created through the running API using `scripts/Seed-DemoData.ps1`.

## What's included

| Added records | Count | Examples |
|---|---:|---|
| Drivers | 4 | Andrei, Elena, Mihai and Radu; Radu is operationally inactive |
| Clients | 6 | Five active clients and one disabled account |
| Vehicles | 6 | Four active, one in maintenance, one inactive; registrations `DEMO-101`–`DEMO-106` |
| Trailers | 3 | Two active and one in maintenance; registrations `DEMO-T01`–`DEMO-T03` |
| Trips | 10 | Seven scheduled, two editable drafts and one cancelled |
| Bookings | 18 | Sixteen confirmed, two cancelled; ten paid and eight unpaid records |
| Package requests | 11 | Four pending, three approved, two rejected and two cancelled |
| Admin inbox updates | 11 | Nine unread and two read |

The three main drivers also have standing vehicle assignments. Cargo volumes use cubic centimetres in storage/API and kilograms for weight; existing capacities were not converted. Addresses marked “Demo pickup point” are fictional.

## Demo logins

Open the ignored local file `Backend/.env.demo` for the shared generated demo password. It also contains representative driver and client email addresses. All demo accounts use the `demo.<name>@transport.test` format; no password is committed to documentation or scripts.

| Role | Account | Notes |
|---|---|---|
| Driver | `demo.andrei@transport.test` | Three assigned trips: outbound/return Cluj–Milano and Sibiu–Verona |
| Driver | `demo.elena@transport.test` | Bucuresti–Roma and return, plus cancelled-trip history |
| Driver | `demo.mihai@transport.test` | Timisoara–Bologna and Brasov–Torino |
| Driver | `demo.radu@transport.test` | Active login, operational profile inactive, no trips |
| Client | `demo.ana@transport.test` | Four confirmed reservations and three package requests |
| Client | `demo.bogdan@transport.test` | Reservations and varied package decisions |
| Client | `demo.ioana@transport.test` | Active reservations plus cancelled-trip history |
| Client | `demo.vlad@transport.test` | Paid/unpaid and cancelled-booking examples |
| Client | `demo.maria@transport.test` | Group reservations and package requests |
| Client | `demo.sorin@transport.test` | Disabled account; login is intentionally blocked |

The existing administrator credentials are unchanged.

## Suggested practice

1. Refresh the admin dashboard. Review the pending package queue, unpaid bookings and two draft routes.
2. Open the next Cluj-Napoca–Milano departure: four of eight seats remain, with passenger bookings and cargo requests to inspect.
3. Try the Bucuresti–Roma route: all eight seats are reserved. In the client trip browser, set “Seats needed” to zero to include full passenger trips when browsing for package transport.
4. Approve or reject a pending package and check cargo availability and the client's inbox afterward.
5. Open an unpaid booking and update its manual payment record. These are local records; no online payment is processed.
6. Finish the Iasi–Bologna or Constanta–Milano draft by assigning available resources, then publish it. Avoid overlapping schedules.
7. Sign in as Andrei to inspect his trip manifests and practice the start/complete workflow; sign in as Ana to manage her own reservations/packages.

Departures are relative to the first seed date (16 November 2026): the first is 17 November at 08:00 Europe/Bucharest, with scheduled routes spread across the next eight days. Times display in the browser's local time zone. Completed/on-road history was not fabricated, so those states are available for you to practice.

## Rerunning

`scripts/Seed-DemoData.ps1` accepts the current administrator password through `TRANSPORT_ADMIN_PASSWORD` or its `AdminPassword` parameter. It is restricted to a loopback API. Local credentials live in ignored `Backend/.env.demo`; created IDs and stage markers live in ignored `.verification/demo-seed-state.json`.

The completed dataset was rerun and verified to make no changes. Rerunning does not reset edited statuses, schedules, payments, passwords or read flags. If a tracked demo record has been deleted, verification reports it rather than recreating data automatically. Preserve the manifest and credentials file when resuming a partial run. There is no automatic database wipe or demo cleanup.

See the [reviewed plan and API verification results](plans/demo-data.md).
