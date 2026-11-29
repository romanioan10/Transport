# Transport Management Platform

The Spring Boot backend and React frontend support account management, fleet assignments, trips, and passenger bookings. PostgreSQL stores the application data.

## Run locally

1. Start PostgreSQL. To use the included database service, run this from the repository root.

   ```powershell
   docker compose -f Backend/docker-compose.yml up -d postgres
   ```

2. Set `JWT_SECRET` in the backend process environment to a persistent random secret of at least 32 UTF-8 bytes. The backend defaults to `jdbc:postgresql://localhost:5432/logistics`. Set `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` if your database settings differ. Spring Boot does not automatically load `Backend/.env`.

3. Start the backend with Java 21 and Maven.

   ```powershell
   cd Backend
   mvn spring-boot:run
   ```

4. In a separate terminal, start the frontend with Node.js 24 and pnpm.

   ```powershell
   cd frontend
   npx --yes pnpm@10.11.0 install --frozen-lockfile
   npm run dev
   ```

Open the Vite URL printed in the terminal, normally `http://127.0.0.1:5173`. Vite forwards `/api` to port 8080. If that port is occupied, Spring tries the next available port. Set `DEV_API_TARGET` in `frontend/.env.local` to the selected address (for example, `http://127.0.0.1:8081`) and restart Vite.

## Accounts

Public registration creates clients. Administrators can create driver accounts. To provision the first administrator, set `BOOTSTRAP_ADMIN_ENABLED=true`, `BOOTSTRAP_ADMIN_EMAIL`, and `BOOTSTRAP_ADMIN_PASSWORD` in the backend environment before startup. Use a password of at least 12 characters and at most 72 UTF-8 bytes. After provisioning, disable bootstrap and remove its password from the environment.

## Verification

Run `mvn clean test` in `Backend` and `npm run build` and `npm run lint` in `frontend`. The API documentation is available at `/api/swagger-ui.html` on the backend.

The 30 November 2026 rollback was verified with 64 passing backend tests, including isolated PostgreSQL and HTTP booking workflows, plus the frontend build and lint. Maven encountered a local dependency JAR access error, so the backend tests ran through the local JUnit launcher against freshly compiled Java 21 classes. Existing database contents were preserved.
