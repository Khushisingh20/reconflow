# ReconFlow architecture

[Project overview](../README.md) · [Schema migrations](../src/main/resources/db/migration) · [Compose services](../compose.yaml)

## Request path

NGINX serves the React build and forwards `/api/` to Spring Boot on the web network. Only NGINX publishes a loopback port. PostgreSQL shares a separate internal network with the API. In development, Vite performs the same proxy role. The browser uses one origin for its session cookie and CSRF header.

[Spring Security](../src/main/java/recon/security/SecurityConfig.java) gates HTTP methods by role. The services apply ownership and assignment checks to the database queries. A report lookup requires both its UUID and the authenticated username. A reviewer reads a single assigned case through the exception endpoint, without access to the owner's full report. Unowned, pre-authentication reports stay outside both scopes.

## Import and replay

1. The controller reads bounded UTF-8 uploads. [PaymentParser](../src/main/java/recon/util/PaymentParser.java) validates each line and groups payments by case-sensitive ID. Lists preserve duplicate occurrences in input order within each ID.
2. [ReportService](../src/main/java/recon/service/ReportService.java) hashes the ledger and settlement in that order with SHA-256. It normalizes line endings and separates files with a NUL byte, which valid fields cannot contain. Row order and decimal spelling still matter for retries.
3. A transaction-scoped PostgreSQL advisory lock covers the owner and request key, including the first insert when no row exists to lock. An explicit key replaces the digest as the lookup key. Matching retries return the saved report. A reused key with a different digest returns 409. A unique constraint on `(owner_name, request_key)` backs the lookup.
4. [ReconciliationService](../src/main/java/recon/service/ReconciliationService.java) compares the sorted union of IDs. JPA persists the report, one result per ID and the source occurrences. Database triggers open unmatched cases and append the first audit events. All writes commit or roll back together.

The standalone CLI calls the same comparison code without starting Spring or writing to PostgreSQL.

## Decisions and audit

[ExceptionService](../src/main/java/recon/service/ExceptionService.java) uses parameterized JDBC queries for scoped joins and row locking. Read operations use repeatable-read transactions so related queries, such as the page count and rows, see one snapshot. Evidence is joined by report and transaction ID. An empty list means the side was absent. A null list means source data was unavailable.

Each submission or decision runs in a write transaction. The service locks the visible case with `FOR UPDATE`, checks the actor, transition and submitted version, then updates the case and inserts its event in one SQL statement. The lock serializes simultaneous decisions. The version also catches a stale browser tab after rejection and resubmission return the case to pending review.

Events are ordered by case version. A trigger rejects updates, deletes and truncation of the audit table. This protects application history under normal database operation. A privileged database operator can change the schema. Resolution never edits payments, match statuses or counts.

## Trade-offs

- Reports retain parsed occurrences so reviewers can inspect duplicates. Raw files are discarded. Monetary values use decimal strings at the API boundary and `BigDecimal` for comparison and subtraction.
- History and exception queues paginate in PostgreSQL. The browser loads a whole report for transaction filtering and CSV export, and aggregates date-window summaries across history pages. Larger volumes would benefit from server-side aggregation and streaming.
- Sessions live in the API process. Restarts preserve database state and require a new login. Multiple API replicas would need a session-sharing strategy.
