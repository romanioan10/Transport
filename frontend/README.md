# TransportApp frontend

The frontend has five independently built applications:

| Package | Responsibility |
|---|---|
| shell | Navigation, authentication, dashboard and notification stream |
| journeys | Trips, bookings, packages and manifests |
| management | Fleet, trailers, people, assignments and driver operations |
| account | Profile and notification inbox |
| shared | Shared React, router, authentication and toast runtime |

With Node 24 and pnpm 10.11.0, run from the repository root:

~~~powershell
pnpm --dir frontend install --frozen-lockfile
pnpm --dir frontend dev
~~~

From the repository root, `pnpm dev` also starts the frontend.

Development builds all five packages, then serves them on an available loopback
port starting at 5173. Rebuild and reload after source changes; this server does
not provide hot module replacement. DEV_PORT sets the starting port. The API
proxy discovers the backend launcher automatically; DEV_API_TARGET overrides its
address. These settings are process environment variables.

~~~powershell
pnpm --dir frontend run build
pnpm --dir frontend run lint
pnpm --dir frontend preview
# Build a single package after installing dependencies:
pnpm --dir frontend/journeys run build
~~~

Each package has its own Dockerfile. Root Compose deploys them behind NGINX.
The shell loads remote entrypoints from /mfe/<area>/remote.js; shared runtime
modules are served under /shared/.

See [startup instructions](../README.md), [runtime contracts](../docs/api/contracts.md)
and [local verification](../docs/testing.md).
