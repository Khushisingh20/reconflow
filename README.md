# ReconFlow

**[Open the live demo](https://reconflow-1t0b.onrender.com/)** · [![ReconFlow CI](https://github.com/Khushisingh20/reconflow/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Khushisingh20/reconflow/actions/workflows/ci.yml)

The public demo is read-only and uses synthetic data. After a period of inactivity, the first visit may take a little longer while the service wakes up.

**Payment reconciliation and exception review** · [Quick start](#docker-quick-start) · [Architecture](docs/ARCHITECTURE.md) · [API](#api-summary) · [Testing](#testing)

A ledger can show two postings for one payment while the settlement file shows only one. Choosing the first matching amount would hide the duplicate. ReconFlow compares both files by transaction ID, retains every occurrence and routes exceptions to an independent reviewer.

The dashboard below uses the included synthetic files. **950 of 1,000 IDs matched.** The other 50 include ten examples of each exception type. Closing a case preserves the original match rate.

![ReconFlow dashboard showing 1,000 transactions, a 95% match rate and 50 exceptions](docs/screenshots/dashboard.png)

## Technology stack

- **Backend** — Java 21, Spring Boot, Spring Security and Maven
- **Frontend** — React, TypeScript, Vite and Tailwind CSS
- **Database** — PostgreSQL 17, Spring Data JPA, JDBC and Flyway
- **Containers** — Docker, Docker Compose and NGINX

## What you can do

- Upload a ledger and settlement CSV. Retry the same upload without creating a second report for the same account.
- Search transactions, filter by outcome and inspect both sides of a discrepancy. Export the full report or all exceptions as `id,status` CSV.
- Investigate an exception, assign a reviewer and follow corrections through a chronological audit trail.
- Browse paginated report history and track workload separately from financial outcomes.

## Docker quick start

For a single-container, read-only recruiter demo, see the [Render and Neon guide](cloud/README.md). The steps below run the full local application.

Use Docker with Linux containers and Compose v2 or later. On Windows 11, start Docker Desktop with WSL 2 and confirm `docker info` reports a running Linux engine. From the repository root, create the ignored `.env` **once** using [the template](.env.example). Skip this step if you already have one.

```powershell
Copy-Item .env.example .env -Confirm
```

Set `RECONFLOW_POSTGRES_PASSWORD` and `RECONFLOW_APP_PASSWORD` to different randomly generated values. Keep them private. The first initializes PostgreSQL and the second authenticates the application role. Change `RECONFLOW_PORT` if 8180 is occupied.

```sh
docker compose config --quiet
docker compose up --build -d --wait --wait-timeout 240
docker compose ps
```

Open `http://127.0.0.1:8180`, create an account and choose **New reconciliation**. Download the [demo ledger](frontend/public/samples/demo-ledger.csv) and [demo settlement](frontend/public/samples/demo-settlement.csv), upload both and run the comparison. The [sign-in screen](docs/screenshots/login.png) and [filtered report](docs/screenshots/report.png) show what to expect.

Only NGINX publishes a loopback port. PostgreSQL uses the separate `reconflow_pgdata` volume. Use `docker compose stop` to pause and `docker compose up -d --wait` to resume. Retain the same project name and credentials. Editing `.env` alone does not rotate passwords in an existing volume.

For startup, port or database issues, see [Troubleshooting](docs/TROUBLESHOOTING.md).

## Reconciliation rules

Both inputs must be UTF-8 files with the exact header below. Each file is limited to 1 MiB and the multipart request to 3 MiB.

```csv
id,currency,amount
RF-0096,USD,7612.24
```

IDs are case-sensitive, 1–64 characters and start with an ASCII letter or digit. Remaining characters may also include `_` and `-`. Currency must be INR, USD or EUR. Amounts must be positive with at most 14 integer digits and two decimal places. Quotes, extra whitespace and malformed rows cause the entire upload to fail. Header-only files are valid.

The [comparison service](src/main/java/recon/service/ReconciliationService.java) groups occurrences by ID and walks the sorted union. The first applicable rule wins.

| Priority | Condition | Result |
| --- | --- | --- |
| 1 | More than one occurrence on either side | `DUPLICATE_ID` |
| 2 | ID appears only in settlement | `MISSING_LEDGER` |
| 3 | ID appears only in the ledger | `MISSING_SETTLEMENT` |
| 4 | Currencies differ | `CURRENCY_MISMATCH` |
| 5 | Amounts differ numerically | `AMOUNT_MISMATCH` |
| 6 | Both currency and amount agree | `MATCH` |

The service checks `a.amount().compareTo(b.amount()) == 0`. This compares numeric values, so `10` and `10.00` match. `BigDecimal.equals()` also checks scale and would return `false` for this pair. The signed difference is ledger minus settlement only for one record per side in the same currency. For example, RF-0096 has USD 7,612.24 against USD 7,614.58, a difference of **−2.34 USD**. Each ID contributes once to the counts.

![Transaction details for RF-0100 showing both ledger occurrences and one settlement](docs/screenshots/transaction-details.png)

## Maker-checker workflow

Each unmatched ID opens one case. The analyst documents the proposed action. The assigned reviewer checks the evidence and can return the case for correction. ReconFlow records the decision but does not post journals or move money.

```mermaid
stateDiagram-v2
    [*] --> OPEN : Unmatched ID
    OPEN --> PENDING_REVIEW : Analyst submits comments and reviewer
    PENDING_REVIEW --> REJECTED : Reviewer gives a reason
    REJECTED --> PENDING_REVIEW : Analyst corrects and resubmits
    PENDING_REVIEW --> RESOLVED : Reviewer approves
    RESOLVED --> [*]
```

In the demo, the [analyst investigates RF-0100](docs/screenshots/investigation.png). The [reviewer requests the journal reference](docs/screenshots/review.png) before approving the corrected proposal. The five events below include the original opening and preserve both submissions.

![Completed audit history for RF-0100 with rejection, correction and approval](docs/screenshots/audit-history.png)

## Authentication and authorization

Spring Security uses BCrypt password hashes, server-side sessions, HttpOnly cookies with SameSite Strict and CSRF protection. Registration creates an ANALYST. The API rejects role fields at registration and has no role-change endpoint. Reports, exports and retry keys are scoped to the owner. Unowned historical reports remain inaccessible.

| Role | Permissions |
| --- | --- |
| ANALYST | Upload, read and export own reports. Submit and correct own exceptions. |
| REVIEWER | Read and export own reports. Inspect only assigned cases from others and approve or reject them. |
| ADMIN | Upload, read and export own reports. View own exceptions and aggregate account counts. No workflow decisions. |

**Try both roles.** Register two synthetic accounts you control. Sign out, stop the API to discard existing sessions and open the database console.

```sh
docker compose stop backend
docker compose exec postgres psql -U postgres -d reconflow
```

Replace the example with the verified lowercase reviewer username. Confirm that exactly one row changed. Use a third verified account for ADMIN testing.

```sql
UPDATE app_account SET role = 'REVIEWER' WHERE username = 'local_reviewer';
```

Exit with `\q` and run `docker compose up -d --wait`. Use separate browser profiles. Submit RF-0100 from **Exceptions**, reject it with a reason in **Review queue**, then correct, resubmit and approve. Verify that the reviewer cannot open the analyst's report URL.

## Architecture

```mermaid
flowchart LR
    B["Browser"] --> N["NGINX"]
    N -->|Static assets| UI["React · TypeScript"]
    N -->|/api/| API["Spring Boot · Java 21"]
    API -->|JPA and JDBC| DB[("PostgreSQL 17")]
    API -->|Flyway migrations| DB
    CLI["Java CLI"] --> R["Reconciliation service"]
    API --> R
```

The frontend uses Vite, Tailwind CSS, Recharts and Lucide. Maven builds the CLI and Spring Boot API. Spring Data JPA and Hibernate persist reports. JDBC handles the scoped workflow queries and locks. See [architecture notes](docs/ARCHITECTURE.md) for transaction boundaries, concurrency and trade-offs.

### Database model

The [Flyway migrations](src/main/resources/db/migration) define these six application tables. The diagram shows selected columns. The result-to-case foreign key pairs the report ID with its transaction ID. Source occurrences link directly to the report so repeated IDs can be retained.

```mermaid
erDiagram
    app_account |o--o{ reconciliation : owns
    reconciliation ||--o{ transaction_result : summarizes
    reconciliation ||--o{ source_payment : retains
    transaction_result ||--o| exception_case : opens
    app_account |o--o{ exception_case : reviews
    exception_case ||--|{ exception_event : records
    app_account {
        varchar username PK
        varchar password_hash
        varchar role
    }
    reconciliation {
        uuid id PK
        varchar owner_name FK
        varchar request_key
        varchar fingerprint
        varchar status
        timestamptz created_at
    }
    transaction_result {
        uuid reconciliation_id PK, FK
        integer position PK
        varchar id
        varchar status
    }
    source_payment {
        uuid reconciliation_id PK, FK
        integer position PK
        varchar transaction_id
        boolean ledger
        varchar currency
        varchar amount
    }
    exception_case {
        uuid id PK
        uuid report_id FK
        varchar transaction_id FK
        varchar reviewer FK
        varchar status
        integer version
    }
    exception_event {
        uuid case_id PK, FK
        integer version PK
        varchar actor
        timestamptz occurred_at
        varchar previous_status
        varchar new_status
        varchar reviewer
        text comments
    }
```

## API summary

Paths below are relative to `/api/v1`. Retain the session cookie and send the session's `csrf` value as `X-CSRF-TOKEN` on each POST. Refresh the token after login. Swagger UI is available directly on the local Spring server at `http://127.0.0.1:8081/swagger-ui.html`.

| Method and path | Purpose |
| --- | --- |
| `GET /auth/session` | Current identity, role and CSRF token |
| `POST /auth/register` · `POST /auth/login` · `POST /auth/logout` | JSON registration, form login and session invalidation |
| `POST /reconciliations` | Compare multipart `ledger` and `settlement` files |
| `GET /reconciliations` · `GET /reconciliations/{id}` | Paged summaries filtered by status, or one complete report |
| `GET /exceptions` · `GET /exceptions/{id}` | Search by `q`, `status` and `reason`, or inspect evidence and events |
| `GET /exceptions/stats` · `GET /exceptions/reviewers` | Scoped counts and eligible reviewers |
| `POST /exceptions/{id}/submit` | Current version, reviewer and required comments |
| `POST /exceptions/{id}/decision` | Current version, APPROVE or REJECT and a required reason for rejection |
| `GET /admin/accounts` | Account counts by role |

Lists use zero-based `page` and `size` from 1 to 100. Uploads default to a fingerprint of both files. Reusing an explicit `Idempotency-Key` with different valid inputs returns 409. A stale case version also returns 409. CSV exports are generated in the browser after a fresh report access check.

## Local development

Install JDK 21, Node.js 22.12+ with npm and PostgreSQL 17. Set `JAVA_HOME` and provision separate `recon` and `recon_test` databases owned by a non-superuser login. Set `RECON_DB_USER` and `RECON_DB_PASSWORD` in your environment. The default database host is `127.0.0.1:55432`. For another port, set `RECON_DB_URL` and `RECON_TEST_DB_URL` to distinct PostgreSQL JDBC URLs.

Run these PowerShell commands in separate terminals. On macOS or Linux use `./mvnw` and `npm`.

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=8081"
```

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Open `http://127.0.0.1:5173`. Vite proxies same-origin requests to the API. See [frontend configuration](frontend/.env.example) for overrides. Keep credentials out of browser variables. For local role changes, stop the API and use the SQL above on the development database or the [local JDBC utility](tools/SetLocalRole.java).

## Testing

Run from the project root. The backend suite applies migrations and writes synthetic rows to the test database. Check the database URL first.

```powershell
.\mvnw.cmd verify
java -jar target/payment-recon-1.0.0.jar samples/ledger.csv samples/settlement.csv
cd frontend
npm.cmd test
npm.cmd run build
```

Compare CLI output with [expected.csv](samples/expected.csv). JUnit 5 and MockMvc cover matching, permissions, retries and concurrent decisions. Vitest and React Testing Library cover filtering, uploads, sessions and workflow forms. The [CI workflow](.github/workflows/ci.yml) defines separate backend, frontend and container jobs. The [Compose smoke test](.github/scripts/compose_smoke.py) checks the report and audit sequence after a restart.

## Limitations and next steps

- Files are processed in memory. Larger imports would need streaming and server-side transaction pagination.
- Matching requires exact IDs and supports three currencies. FX conversion and partial settlements are outside the current rules.
- API restarts invalidate sessions. Shared sessions and managed role provisioning would be needed for a multi-instance deployment.
- Use synthetic data only. The audit trail records decisions within the application and does not verify external accounting entries.
