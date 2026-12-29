# ReconFlow · Payment Reconciliation Platform

ReconFlow compares a payment ledger and settlement CSV using exact decimal comparison and deterministic ordering. The React dashboard and standalone Java CLI share the same reconciliation logic. No money moves.

## Local dashboard

Start PostgreSQL as described below. In a new PowerShell window at the project root, run the API on the dashboard's default local target.

    .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8081"

In another terminal, use Node.js 22.12+ and npm.

    cd frontend
    npm.cmd ci
    npm.cmd run dev

Open [ReconFlow](http://127.0.0.1:5173). New reconciliation offers templates and a synthetic demo pair with 1,000 distinct IDs, 950 matches and 10 of each exception type. Dashboard totals count transaction results across reports in the selected local calendar period. History includes all dates.

Select a transaction to inspect every source occurrence. Export all CSV includes the whole report. Export exceptions CSV includes all non-matches across pages. Both preserve the CLI's `id,status` format regardless of active filters.

POST and detail GET results include `ledger` and `settlement` arrays with currency and decimal amount strings. An empty array means the ID was absent. Reports created before Flyway V2 retain their original results without source arrays. The signed `difference` is ledger minus settlement using BigDecimal, returned as a decimal string only for a single record per side in the same currency. Otherwise it is null.

Vite proxies same-origin `/api` requests in development and preview, so Spring needs no cross-origin permissions. To use a different backend, copy `frontend/.env.example` to `frontend/.env.local`, set `API_TARGET` to the backend origin and restart Vite. `VITE_API_BASE_URL` sets the browser API prefix at build time (default `/api/v1`). Never put credentials in frontend variables.

Run `npm.cmd test` and `npm.cmd run build` in `frontend`. Use `npm.cmd run preview` to check the production build on port 4173.

## Accounts and local role testing

Choose **Create account**, enter a unique username and a password of at least 12 characters (maximum 72 UTF-8 bytes), then sign in. The profile menu shows your role and lets you sign out. Registration always creates an ANALYST. Credentials are hashed with BCrypt. There is no browser or HTTP operation for granting roles.

| Role | Allowed actions |
| --- | --- |
| ANALYST | Upload, inspect and export own reports |
| REVIEWER | Inspect and export own reports, read-only |
| ADMIN | Analyst actions plus aggregate account counts by role |

Every role sees only its own dashboard, history, transaction records and exports. Reports that predate authentication stay in PostgreSQL with no owner and are inaccessible through the API. No approval workflow or shared review queue is enabled.

For local testing, register three distinct accounts you control. Upload the sample pair in each before changing roles so the reviewer has a report. Verify each username, sign out and **stop the API** to discard all active sessions. As the local database operator, use the same database environment variables as the API. Replace the two example usernames below with the exact lowercase names you registered. Never promote an account you have not verified.

    $java = "$HOME\.jdks\payment-recon-21\bin\java.exe"
    $driver = (Get-ChildItem "$HOME\.m2\repository\org\postgresql\postgresql\*\postgresql-*.jar" | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
    & $java -cp $driver tools/SetLocalRole.java local_reviewer REVIEWER
    & $java -cp $driver tools/SetLocalRole.java local_admin ADMIN

Restart the API and use separate browser profiles. The reviewer should have no upload action. The admin should see Accounts. Copy a report URL between accounts and confirm the other account gets a not-found response. Restore both roles to ANALYST using the same stopped-server procedure. The utility uses local PostgreSQL only and requires the Maven JDBC dependency from the build.

Keep the browser and API on one origin through Vite. Session cookies are HttpOnly and SameSite Strict. Use `RECON_SESSION_TIMEOUT` to override the 30-minute inactivity timeout and `RECON_COOKIE_SECURE=true` for HTTPS. Local HTTP uses the default false. Session state is in memory and signing in again is required after API restarts.

## Java CLI

The Windows wrapper uses JDK 21 at `%USERPROFILE%\.jdks\payment-recon-21` when present. Elsewhere set JAVA_HOME to JDK 21. In PowerShell, build both JARs and run the tests with the Maven Wrapper. The first build downloads Maven and dependencies.

    .\mvnw.cmd clean package
    $java = "$HOME\.jdks\payment-recon-21\bin\java.exe"
    & $java -jar target/payment-recon-1.0.0.jar samples/ledger.csv samples/settlement.csv

## PostgreSQL setup

The API and integration tests require PostgreSQL. This PC has a user-local PostgreSQL 17 cluster on 127.0.0.1 port 55432. Open a new PowerShell window to load the saved user environment variables. After a reboot, start the cluster before running Maven.

    $root = "$env:LOCALAPPDATA\payment-recon"
    & "$root\pgsql\bin\pg_ctl.exe" -D "$root\data" -l "$root\data\server.log" start

On another machine, create databases `recon` and `recon_test` owned by a non-superuser login. Set `RECON_DB_USER` and `RECON_DB_PASSWORD` in the environment. Override `RECON_DB_URL` and `RECON_TEST_DB_URL` with separate JDBC URLs if needed. Tests write synthetic data to the test database. Flyway applies migrations from `src/main/resources/db/migration` on startup. Hibernate validates the schema. The standalone CLI still works without PostgreSQL.

## Standalone REST API (default port 8080)

    .\mvnw.cmd spring-boot:run

Open [Swagger UI](http://localhost:8080/swagger-ui.html) or [OpenAPI JSON](http://localhost:8080/v3/api-docs). Use the dashboard for authenticated requests. API clients must retain the session cookie. GET `/api/v1/auth/session` returns the current username, role and CSRF token. Send the `csrf` value in `X-CSRF-TOKEN` on every POST. Register using JSON at `/api/v1/auth/register`, then POST form-encoded `username` and `password` to `/api/v1/auth/login`. Fetch the session again after login to refresh the token. POST `/api/v1/auth/logout` to invalidate the session.

POST `/api/v1/reconciliations` accepts multipart fields `ledger` and `settlement`.

Each file may contain up to 1 MiB, with a 3 MiB total request limit. Invalid CSV or missing files return 400, oversized uploads 413, and unsupported request types 415. Counts apply once per ID. The samples produce one match, two mismatches (currency or amount), one duplicate, one missing ledger entry and one missing settlement entry.

POST returns the saved report with a UUID, creation time, status, counts and sorted results. Without a header, identical file pairs reuse the report, ignoring line ending differences. For explicit retries supply `-H "Idempotency-Key: batch-001"` (1–128 visible ASCII characters). Concurrent retries share one report. Reusing a key with changed valid files returns 409. Different explicit keys create separate reports. Keys are scoped to the signed-in user and retained with the report. Keep secrets out of keys.

    GET /api/v1/reconciliations/{id}
    GET /api/v1/reconciliations?status=HAS_EXCEPTIONS&page=0&size=20

Replace `{id}` with the returned UUID. Unknown IDs return 404. History returns summaries in `content` and pagination metadata in `page`, newest first. Page numbers start at 0 and size defaults to 20 (1–100). Omit status for all reports. `MATCHED` means zero exceptions, including header-only inputs. `HAS_EXCEPTIONS` includes any mismatch, duplicate or missing payment.

## CSV format and sample results

For tests alone, run `.\mvnw.cmd test` (replaces `--test`). On Linux or macOS use `sh mvnw test`.

Compare with samples/expected.csv. The sample has one match and five exceptions. P4 is duplicated even though absent from settlement. Fix duplicate references before interpreting a missing payment. Currency differences take precedence over amount differences.

Input is deliberately narrow. UTF-8, exact header, no quotes, no whitespace, positive amounts with up to two decimals, INR/USD/EUR only. A bad row stops processing before output. IDs are case-sensitive. Both files must fit in memory. The sorted union costs O(n log n) time and O(n) memory. The API stores reports, outcomes and parsed payment records. Raw CSV files are discarded. No FX conversion. Use synthetic fixtures only.
