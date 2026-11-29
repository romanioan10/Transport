# Phase 10: monolith testing and documentation

17 November 2026. The user requests the next application phase while excluding microservice extraction. PRD phases 1–9 have source implementations and a local demo dataset; phase 10 (testing/documentation) is the next unfinished phase. Preserve the explicit deferral of migrations and legacy ID conversion.

## Reviewed plan

1. Make the Maven build output directory configurable while preserving its default. Run checks in a dedicated workspace directory so verification does not clean IntelliJ's live `Backend/target` output.
2. Extend service and PostgreSQL regression coverage for independent cargo limits, ignored non-approved requests, notification ownership/rollback, snapshot/history restrictions and resource availability. Add full HTTP authentication/booking/package workflows against a random-port application and an isolated PostgreSQL schema.
3. Complete useful OpenAPI documentation with Bearer authentication, endpoint groups, public/private operation declarations and consistent error contracts using the already-installed springdoc dependencies. Add assertions against the generated schema.
4. Provide a repeatable local verification command and a read-only GitHub Actions verification workflow; update the architecture, acceptance matrix and runbook with actual evidence. Preserve the demo database and secrets; all database tests must use unique temporary schemas and remove only those schemas. Adding the workflow file does not publish or execute it remotely.

## Critique incorporated

- Prior mocked MVC tests prove filter behavior but do not prove actual HTTP/JPA transactions. Add a real random-port workflow instead of relabeling mocked tests as end-to-end.
- The baseline Maven clean currently fails because the existing `Backend/target` directory cannot be removed. Isolate generated test/build output; do not change permissions or repeatedly clean the live output.
- PostgreSQL tests must explicitly assert `current_schema()` matches their generated name before schema generation. Reject connection options that could override the intended test schema. Never run `ddl-auto=create` against the default application schema.
- Authentication tests must use disposable users in the test schema. No resets or writes to existing administrator/demo accounts are required.
- The wrapper should fail if requested PostgreSQL tests are skipped or a required stage fails. Do not report a supplemental compiler run as a successful Maven build.
- No new dependencies, external services, migrations, microservices, broker integrations or fake runtime screenshots. Browser/container evidence remains a separate gate if tool access is still unavailable.

## Evidence

Baseline: Java 21 / Maven 3.9.16 detected. Offline Maven resolves the project but `clean` fails on the existing `Backend/target`. With a dedicated output directory, both in-process and forked javac still hit Windows `AccessDeniedException` while closing dependency archive resources. The verifier correctly stops at that failed stage. Normal Maven/remote CI remain open gates.

Implemented the planned tests, OpenAPI contracts, configurable build output, portable verifier, CI workflow and documentation. The expanded suite found unknown routes returning 500; the error handler now preserves JSON 404/405/415 and `Allow`. Test-only configurations were separated from application component scanning. The HTTP suite uses a guarded datasource and real random-port server.

The final standalone JUnit run passed **97 tests, zero skipped, zero failures**, including 29 real PostgreSQL/HTTP checks. All temporary schemas were removed and application record snapshots matched their pre-test values. Frontend build/lint and four render scenarios passed. Script syntax and CI YAML parsing passed. No remote workflow, Docker image or browser/screenshot verification is claimed. No dependencies, migrations, source permissions or application data were changed.

See the [testing runbook](../testing.md), [API guide](../api-guide.md) and [handoff](../implementation-progress-2026-11-18.md).
