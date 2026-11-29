# Vehicle deletion fix

## Agreed behavior

- Keep rejecting deletion while a driver is actively assigned, with the existing HTTP 400 message.
- Allow permanent deletion after unassignment, removing the vehicle's historical assignment rows in the same transaction.
- Preserve driver accounts and other vehicles' assignments.
- Return a safe HTTP 409 response for remaining data integrity conflicts.

## Review and improvements

The initial proposal was to remove all assignment rows before deleting a vehicle. Reviewing `VehicleService`, `AssignmentService`, and `UserVehicle` exposed these issues:

1. Unassignment preserves history by marking rows inactive. Only inactive rows should be deleted, so cleanup cannot intentionally remove an active assignment created after the initial guard.
2. JPA queues deletes until flush. Explicitly flush assignment deletions before scheduling the vehicle deletion to satisfy the foreign key.
3. Flushing must remain inside `deleteVehicle`'s transaction. If vehicle deletion still fails, assignment history must roll back as well.
4. Existing MVC tests mock persistence, so add an opt-in PostgreSQL regression suite using a unique temporary schema. This verifies actual foreign keys and rollback without changing application data or adding dependencies.
5. Data integrity violations include foreign keys and unique constraints. Use a general conflict message rather than reporting every violation as a vehicle-reference error, and keep SQL details out of the HTTP response.

These decisions follow the user's approved proposal and existing code; no unresolved product decisions remain.

## Implementation plan

1. Add deletion regression tests and reproduce the current failure against PostgreSQL.
2. Add `UserVehicleRepository.deleteByVehicleAndActiveFalse`, inject the repository into `VehicleService`, delete inactive assignments, and flush before deleting the vehicle.
3. Handle `DataIntegrityViolationException` in `GlobalExceptionHandler` with HTTP 409 and a safe message.
4. Run `mvn clean test`, enabling the isolated PostgreSQL tests with `TEST_DATABASE_URL`, `TEST_DATABASE_USERNAME`, and `TEST_DATABASE_PASSWORD`. Check successful deletion, active-assignment protection, unrelated-record preservation, rollback, authorization, missing vehicles, and conflict responses.

## Completion and validation

- Implemented the repository cleanup, transactional flush, HTTP 409 handler, and regression tests. Documented permanent deletion and the opt-in database test command in `README.md`.
- Before the fix, the new tests reproduced the exact `user_vehicle` foreign-key failure and the incorrect HTTP 500 response.
- After the fix, `mvn clean test` with `TEST_DATABASE_URL=jdbc:postgresql://localhost:5432/logistics` passed all 34 tests, including four tests against PostgreSQL 16 in a temporary schema. The temporary schema was removed by test teardown.
- Verified that a separate foreign key blocking vehicle deletion rolls back the flushed assignment deletions, preserving both the vehicle and its history.
- No new dependencies or application-schema migrations were required.
