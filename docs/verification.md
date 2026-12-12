# Verification status

## Cleanup checks, 2 December 2026

- All five frontend Vite builds passed; journeys, management, account and shell
  TypeScript checks and shell ESLint passed using installed local tools.
- Dashboard render assertions, built-module contracts, notification session races,
  gateway discovery and all five manifest function tests passed.
- Preview routing/proxy checks passed on ports 5174 and 5175. Test teardown now
  closes temporary blocker connections so the test exits reliably.
- Maintained documentation links, PowerShell verifier syntax and Git whitespace
  checks passed.
- Offline Maven verification could not resolve dependencies: the default cache
  lacks the Spring Boot parent; the workspace cache lacks the Spring Cloud BOM.
  Backend application code was unchanged by this cleanup.

## Deployment acceptance

The repository includes executable checks for backend services, microfrontend
artifacts, notification session handling and the manifest function. See the
[testing guide](testing.md) for commands and required environment variables.

Earlier targeted checks exercised identity authentication, notification stream
authorization and disconnect handling, frontend module contracts and notification
session races. These do not certify a clean Maven build or deployed stack.

Full-stack acceptance remains pending. Earlier sessions could not access the
Docker engine or download all Maven dependencies. Verify the following in a
working development environment before claiming deployment acceptance:

- Clean Maven reactor build and all tests, including the opt-in PostgreSQL suite.
- Docker image builds, service health checks and Flyway schema initialization.
- Kafka outbox-to-inbox delivery and RabbitMQ-to-FaaS manifest processing.
- Gateway load balancing, role and ownership enforcement, and browser workflows.
- Notification stream timeout, reconnect and broken-client cleanup after login.
- Historical data cutover, if existing application data must be migrated.

The [distributed acceptance script](../scripts/Test-DistributedSystem.mjs) covers
many of these workflows against a running stack. Follow the [data cutover
procedure](architecture/data-cutover.md) for existing data. Do not infer runtime
success from source inspection, Compose configuration validation or isolated tests.

GitHub Actions have been removed; verification is run locally.
