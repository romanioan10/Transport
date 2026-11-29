# Monolith acceptance record — Phase 10

This checklist supersedes the old guided-learning scope. The implemented PRD monolith and professional frontend remain one application, with service extraction and migrations deferred. Phase 10 evidence is summarized below and in the [latest handoff](implementation-progress-2026-11-18.md).

| PRD area | Source status | Verification / remaining work |
|---|---|---|
| Authentication, roles and active-account checks | Existing implementation retained | Prior security coverage extended for fleet/package/inbox boundaries |
| Vehicles | Existing CRUD/capacity retained; history-preserving deletion tightened | Cargo volume input now explicitly labelled cm³; existing stored units need confirmation |
| Trailers | UUID entity, CRUD, statuses, optional trip attachment | Real PostgreSQL overlap, snapshot and history checks pass |
| Driver operational availability | Separate UUID profile, admin availability/password controls | Missing legacy profiles retain active behavior until first update |
| Trip planning and publication | Existing implementation extended for trailers and cargo/history locks | Driver, vehicle and trailer locks follow a consistent order |
| Passenger bookings | Reservation, ownership, cancellation, payment and notifications | Real HTTP workflow and last-seat concurrency regression pass |
| Package requests | Itemized creation, ownership, approval/rejection/cancellation, payment, manifests | Unit, competing-approval and real HTTP volume/weight/privacy checks pass |
| Capacity | Server-computed decimal item volume/weight; only approved requests consume cargo | Combined vehicle/trailer snapshots and remaining operational cargo DTO fields |
| Trip cancellation | Cancels confirmed bookings and pending/approved packages | Notification records stored in the same transaction |
| Notifications | Recipient inbox and idempotent mark-read APIs; React inbox | HTTP ownership/read checks and forced storage-failure rollback regression pass |
| Frontend | Trailer, driver operations, packages and inbox screens; refined light navigation | Production build and ESLint pass; browser/all-role runtime verification pending |
| API documentation | Swagger Bearer authorization, role/group/summary/error contracts; Postman reference | Generated OpenAPI is asserted through the real HTTP server; full Postman collection execution remains pending |
| UML/C4 | Context/container/component/domain diagrams, booking/package sequences and lifecycle diagrams | Reflect source behavior; browser screenshots remain pending |
| Final Flyway schema | Deferred by user on 16 November | No dependencies added; Hibernate update retained |
| Final UUID alignment | Deferred with schema migration | New entities use UUIDs; existing user/vehicle keys remain numeric |
| Client profile model | Separate UUID profile entity | Profiles created for registration/admin creation/role change; legacy accounts backfilled at login |
| Vehicle maintenance status | Implemented additively | Nullable legacy status derives from active flag; explicit maintenance status blocks trip assignment |
| Legacy standing assignments | Deprecated controller; compatibility API/history retained | Removed from primary navigation in favor of trip assignments |
| Docker / PostgreSQL / end-to-end | Three real PostgreSQL suites, including random-port full HTTP tests | All 29 database/HTTP tests pass; Docker image and browser acceptance remain unverified |
| HTTP protocol errors | Missing route, unsupported method and content type retain their meanings | Regression verifies JSON 404/405/415 and preserved Allow header |
| Repeatable verification / CI | Isolated-output verifier and disposable-PostgreSQL Actions workflow added | Script/YAML validated; standard Maven and remote CI are not certified |

The backend workflow gate now has real HTTP/database evidence. Final Flyway/legacy ID migration is explicitly deferred by the user. Do not claim a successful standard Maven build, full Docker/browser acceptance, or distributed milestones. No dependencies, commits, pushes, application-data changes or production schema migrations were made in phase 10.

## Environment observations

The normal `mvn clean test` attempt failed: the default dependency cache is not writable/resolvable under this sandbox, network access is denied, and cleaning the pre-existing target directory also failed. A copy of already installed dependencies under ignored `.maven-cache` allowed Maven to resolve offline, but javac's file manager hit Windows `AccessDeniedException` during classpath discovery/cleanup.

For additional evidence, a temporary compiler file-manager adapter under ignored `.verification` indexed extracted, already installed classes. This produced main/test class files despite the compiler's final resource-close error. The standalone JUnit launcher used the **original dependency JARs**, preserving Spring metadata. All **97 tests pass with zero skipped**: 68 non-database checks and 29 PostgreSQL/HTTP checks, including full application workflows and all 12 entity mappings. Temporary schemas were removed and pre-test application record snapshots remained unchanged. This is supplemental evidence, not a successful clean Maven build.

No automatic schema migration or unit conversion was performed. Existing volume capacities predate explicit units; verify their actual business meaning before approving real packages. Database migration and key conversion need a backed-up database and compatibility tests.
