# ReconFlow · Payment Reconciliation Platform

ReconFlow compares a payment ledger and settlement CSV using exact decimal comparison and deterministic ordering. The React dashboard and standalone Java CLI share the same reconciliation logic. No money moves.

## Docker on Windows 11

The existing non-Docker setup remains available below. For containers, use Docker Desktop with Linux containers and Compose v2 or later. Before installing anything, check [Docker's Windows requirements](https://docs.docker.com/desktop/setup/install/windows-install/), including hardware virtualization, Windows version and WSL support. Run `wsl --version`, `docker version` and `docker compose version` in PowerShell. Start Docker Desktop and wait for the engine. A working `docker version` lists both client and server.

### First start

From the repository root, use the variable names in [the environment template](.env.example). The following PowerShell creates a **new** ignored root `.env` with two independently generated passwords. Keep it private and retain it for the lifetime of the volume. If the file exists, preserve it and add missing settings manually.

    if (Test-Path -LiteralPath .env) { throw 'Existing .env found. Keep the original credentials.' }
    function New-ReconFlowSecret {
        $bytes = New-Object byte[] 32
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        [Convert]::ToBase64String($bytes)
    }
    $settings = @("RECONFLOW_POSTGRES_PASSWORD=$(New-ReconFlowSecret)",
                  "RECONFLOW_APP_PASSWORD=$(New-ReconFlowSecret)",
                  "RECONFLOW_PORT=8180")
    New-Item -Path .env -ItemType File -Value ($settings -join "`n") -ErrorAction Stop | Out-Null
    Remove-Variable settings
    docker compose config --quiet
    docker compose up --build

Open [ReconFlow on Docker](http://127.0.0.1:8180) and register new accounts. Docker starts an independent database, so local users and reports are not copied. For background startup use `docker compose up --build -d --wait --wait-timeout 180`. Shell environment variables take precedence over the root `.env`. Never put passwords in the frontend environment or share rendered Compose configuration.

### Architecture and storage

    Browser on 127.0.0.1:8180
      -> unprivileged NGINX :8080 (React assets and /api/ proxy)
        -> Spring Boot :8080 (Java 21, non-root, Flyway)
          -> PostgreSQL 17 :5432 (private network, reconflow_pgdata)

Only NGINX publishes a loopback port. NGINX and the API share the web network. Only the API and PostgreSQL share the internal data network. PostgreSQL initializes a restricted application login on first startup. The API uses its own password, separate from the database administrator password. Compose waits for database readiness and the API's internal `/healthz` database check before starting NGINX. Sessions use the separate HttpOnly cookie `RECONFLOW_DOCKER_SESSION`. Same-origin API calls retain CSRF and role checks. The named volume is independent of Windows PostgreSQL and survives container replacement. No source trees or local role tools are mounted into the application containers.

### Docker workflow check

Register two accounts you control and sign out. To provision the reviewer, stop the API so existing sessions cannot retain old roles. Use the database operator console from the repository root.

    docker compose stop backend
    docker compose exec postgres psql -U postgres -d reconflow

Inside psql, replace the example username with the verified lowercase account. Confirm exactly one updated row. For an admin test, use ADMIN on a separate verified account.

    UPDATE app_account SET role='REVIEWER' WHERE username='local_reviewer';
    \q

Run `docker compose up -d --wait`, then follow **Exception resolution** below. Record the report ID and original match rate. Run `docker compose stop` followed by `docker compose up -d --wait`. Sign in again and confirm that the same report, audit events and match rate remain. Sessions are intentionally in memory.

### Operations and troubleshooting

- After a Windows restart, open Docker Desktop, wait for `docker info --format '{{.OSType}}'` to return `linux`, then run `docker compose up -d --wait --wait-timeout 180` from this folder. Reuse the existing `.env` and volume.
- If WSL 2 reports virtualization unavailable after enabling Virtual Machine Platform, check Windows Event Viewer → Windows Logs → Setup for successful feature activation. If servicing is still pending, save your work and use **Update and restart** when offered. A WSL 1 warning alone does not prevent this WSL 2 setup.
- Use `docker compose ps` and `docker compose logs --tail=100 postgres backend frontend` to diagnose startup. A 502 can occur while the API restarts. Check its health and retry.
- If 8180 is busy, change only `RECONFLOW_PORT` in the root `.env`, then run `docker compose up -d`. Use plain HTTP on loopback. The existing 4173, 5173, 8081 and 55432 ports are independent.
- Database initialization runs once per empty volume. Changing a password in `.env` alone does not rotate a stored password. Restore the previous value or arrange a coordinated database password change. Keep the Compose project name stable to reuse the same volume.
- Use `docker compose stop` to stop services. `docker compose down` removes the containers and project networks while preserving the named volume. Avoid volume deletion and pruning.

### Continuous integration

[GitHub Actions](.github/workflows/ci.yml) runs on pushes and pull requests with read-only repository contents access. Parallel jobs verify Java 21 against disposable PostgreSQL 17, run npm tests and a production build, and build both images with Compose. Maven and npm cache dependencies by their manifests. The container job uses generated credentials and a separate runner project. Its [smoke test](.github/scripts/compose_smoke.py) checks NGINX, sessions, access boundaries, upload, rejection, resubmission, approval and persistence after a stack restart. It compares the entire saved report with the original. No images are published and no deployment runs.

## Local dashboard (without Docker)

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
| ANALYST | Upload, inspect and export own reports. Investigate and submit own exceptions. |
| REVIEWER | Read and export own reports. Review only assigned exceptions from other users. |
| ADMIN | Upload, inspect and export own reports. See own cases and aggregate account counts. No submission or decision rights. |

Reports, history, exports and financial metrics stay private to their owner. A reviewer can inspect the payments and audit history for an assigned exception without accessing the originating report or its other transactions. Reports that predate authentication stay in PostgreSQL with no owner and are inaccessible through the API.

For local testing, register three distinct accounts you control. Upload the sample pair in each before changing roles so the reviewer has a report. Verify each username, sign out and **stop the API** to discard all active sessions. As the local database operator, use the same database environment variables as the API. Replace the two example usernames below with the exact lowercase names you registered. Never promote an account you have not verified.

    $java = "$HOME\.jdks\payment-recon-21\bin\java.exe"
    $driver = (Get-ChildItem "$HOME\.m2\repository\org\postgresql\postgresql\*\postgresql-*.jar" | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
    & $java -cp $driver tools/SetLocalRole.java local_reviewer REVIEWER
    & $java -cp $driver tools/SetLocalRole.java local_admin ADMIN

Restart the API and use separate browser profiles. The reviewer should have no upload action. The admin should see Accounts. Copy a report URL between accounts and confirm the other account gets a not-found response. Restore both roles to ANALYST using the same stopped-server procedure. The utility uses local PostgreSQL only and requires the Maven JDBC dependency from the build.

Keep the browser and API on one origin through Vite. Session cookies are HttpOnly and SameSite Strict. Use `RECON_SESSION_TIMEOUT` to override the 30-minute inactivity timeout and `RECON_COOKIE_SECURE=true` for HTTPS. Local HTTP uses the default false. Session state is in memory and signing in again is required after API restarts.

## Exception resolution

Flyway V4 opens one case per unmatched transaction ID on owned reports, including existing reports. An initial SYSTEM event marks case creation. Workflow counts cover all dates and reflect owned cases for analysts and admins, or assigned cases for reviewers. Resolving a case leaves the original records, exception CSV, financial counts and match rate unchanged.

1. Set up separate analyst and reviewer accounts as above. As the analyst, upload the two CSVs in `samples`. Open **Exceptions**, search for P4 and inspect both ledger occurrences.
2. Enter the investigation and proposed resolution, select the reviewer and submit. OPEN becomes PENDING_REVIEW.
3. In the reviewer profile, open **Review queue**. Select the case, choose Reject, provide a reason and confirm. The queue defaults to pending cases. Choose all workflow statuses to see previous decisions.
4. As the analyst, open the REJECTED case, correct the proposal and resubmit. Reassigning removes the former reviewer's access. As the assigned reviewer, confirm approval. RESOLVED is final.
5. Verify five chronological events and an unchanged 1/6 match rate for the sample report. To test stale decisions, load the same pending case in two tabs before confirming. Only one decision can commit. Refresh after a conflict.

The [Swagger UI](http://127.0.0.1:8081/swagger-ui.html) documents the endpoints under `/api/v1/exceptions`. GET the collection with optional `q` (transaction ID), `status`, `reason`, `page` and `size`. GET `/stats`, `/reviewers` (analysts only) or `/{id}` for supporting records and events. POST `/{id}/submit` with version, reviewer and comments. POST `/{id}/decision` with version, decision (APPROVE or REJECT) and comments. Use the version from the current case. Rejections require a reason. Comments are limited to 2,000 characters. The API returns 409 on stale decisions and 404 for cases outside the caller's scope.

Run `.\mvnw.cmd test` with the separate test database, then `npm.cmd test` and `npm.cmd run build` in `frontend`. Workflow tests cover isolation, version conflicts, simultaneous decisions, immutable audit events and preservation of the original report.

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
