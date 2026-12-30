# Read-only recruiter demo

This configuration runs one Java 21 container. Spring Boot serves the Vite production assets and the same-origin API. The separate [local Compose stack](../README.md#docker-quick-start) retains registration, sessions, uploads and approvals.

## Render and Neon setup

1. Use an **empty, dedicated** Neon Free database near the Render region. Never point this service at a shared or real payment database. Choose a direct PostgreSQL endpoint (pooling off) for Flyway and the existing transaction locks. Use a role with schema creation and migration rights only in this database.
2. Once these files are on the intended branch, configure a [Render Docker web service](https://render.com/docs/docker) on the **Free** instance type. Keep the repository root as build context, set Dockerfile path to `./cloud/Dockerfile`, leave the Docker command blank and disable automatic deployments for manual control. No separate frontend, disk or Render database is required.
3. Set the four values below in Render's environment settings before the first build. Copy individual fields from Neon, never a connection string. Keep secrets out of Git, build arguments and Vite variables.

| Variable | Value |
| --- | --- |
| `NEON_HOST` | Direct hostname only, without scheme, port or query |
| `NEON_DATABASE` | Dedicated database name |
| `RECON_DB_USER` | Database role name |
| `RECON_DB_PASSWORD` | Raw database password, stored as a secret |

4. Set the [health check path](https://render.com/docs/health-checks) to `/healthz`. It checks PostgreSQL with `SELECT 1`. Render supplies `PORT` (default 10000). Keep the service behind Render's HTTPS proxy. The cloud profile uses native Tomcat forwarded-header handling and Secure, HttpOnly, SameSite Strict cookies.
5. After an authorized deployment, open the HTTPS URL. Check for **Read-only demo**, 1,000 IDs, 950 matches, 50 open exceptions and no sign-up or upload controls. Inspect a report and an exception. Restarting should retain one report.

The image selects the `cloud` profile. [Verified TLS](https://neon.com/docs/connect/connect-securely) uses the [JVM trust store](https://jdbc.postgresql.org/documentation/ssl/) and checks the hostname. Flyway runs before the application seeds the two bundled synthetic CSVs through the existing reconciliation service. The seed uses a fixed idempotency key. Startup refuses extra accounts or reports. Flyway can modify the target schema before this check.

Visitors share a fixed, passwordless demo identity scoped to the synthetic owner. The demo permits only selected GET routes, including report data that visitors can export locally. CSRF stays enabled. Login, registration, uploads, workflow writes, reviewer lookup, Swagger and administration are blocked. The database role needs write access for migrations and startup only. Never add private records or credentials to the demo.

The JVM uses a 224 MiB heap cap, serial GC and one active processor. The connection pool is capped at three. [Render Free](https://render.com/docs/free) can sleep after 15 minutes of inactivity. Allow time for cold starts and monitor free quotas, including database activity from health checks. This configuration is for demonstrations.

## Local verification

From the repository root, set the four environment variables in your shell for a **disposable TLS-enabled** PostgreSQL database. The hostname must match a trusted certificate. No cloud account is required for local testing.

```sh
docker build -f cloud/Dockerfile -t reconflow-cloud:local .
docker run --rm --memory=512m -p 127.0.0.1:10000:10000 -e NEON_HOST -e NEON_DATABASE -e RECON_DB_USER -e RECON_DB_PASSWORD reconflow-cloud:local
```

In another terminal run `python cloud/smoke.py` (optional argument for a different host port). The script uses loopback and explicitly replays the Secure session cookie to test denied writes with a valid CSRF token. Use HTTPS for public access. For TLS errors, check the direct hostname and certificate trust chain. Do not disable verification.
