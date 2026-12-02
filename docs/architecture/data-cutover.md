# Existing-data cutover

The original volume and application have not been changed. V1 service migrations
create clean schemas and must not be applied over the monolithic schema. This
procedure and importer are provided but have not run in the restricted workspace.

1. Back up the original PostgreSQL database with `pg_dump` and verify the backup
   can be restored into a separate temporary database. Inventory actual legacy
   columns against the importer's explicit column lists. It targets the current
   repository's Spring Boot snake_case schema; older variants require an explicit
   transformation, never a silent `baseline-on-migrate`.
2. Stop frontend/API writers and all legacy background writers. Keep the source
   database available read-only for the export. Do not delete source volumes.
3. Initialize the new Compose stack with administrator bootstrap **disabled**.
   Let Flyway initialize all three empty databases. Stop new application writers
   and gateway access before importing; keep PostgreSQL running. Do not browse
   Operations before cutover, because contact refresh can populate target tables.
4. Install PostgreSQL CLI tools and configure local `pg_service.conf` / password
   file entries named `transport-legacy`, `transport-identity`,
   `transport-operations`, `transport-notification`. These contain the correct
   database/role/password/host settings and must remain outside source control.
   The optional development Compose override exposes new PostgreSQL on loopback
   port 5434. Use each target's own database owner for its service entry.
5. Run `./scripts/Migrate-LegacyData.ps1 -SourceQuiesced`. The explicit flag asserts
   that step 2 is complete. The script checks all target tables are empty before
   writing, exports explicit columns as CSV into ignored `.verification/data-cutover`,
   imports each database transactionally, compares counts and resets identity
   sequences. It never truncates targets, deletes source data or prints credentials.
6. Start the new applications. Verify login with existing hashes, numeric/UUID
   identifiers, trip stops, historical assignments, payment state, booking and
   parcel capacity, cancellation and inbox read state. Compare row counts plus
   representative relationships and domain totals. Run distributed acceptance.
7. Keep the backup and old volume until acceptance and manual browser workflows
   pass. Only then remove the old application sources/configuration in a reviewed
   follow-up change. They remain here because that gate has not passed.

Credential hashes import only into Identity. Operations imports contact columns
without a password field. Notifications imports the old notification UUID and
recipient ID, renaming the legacy `read` column to `is_read`; sequence numbers are
assigned locally. No historical events are republished. Both driver availability
and account status are preserved.

There is no cross-database atomic import: each target is a separate transaction.
If a later import fails, preserve the quiescent source and inspect which target
committed; restore clean target databases from the pre-cutover state before
retrying. The emptiness guard intentionally prevents blindly rerunning over a
partial import. Export files contain personal data and Identity password hashes;
keep them local and remove them according to the backup-retention decision after
acceptance. No export or actual cutover has been performed by this migration task.
