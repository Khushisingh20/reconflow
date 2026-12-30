-- Executed by the official PostgreSQL entrypoint only on first initialization.
\getenv app_password RECONFLOW_APP_PASSWORD
CREATE ROLE reconflow_app LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE reconflow TO reconflow_app;
GRANT USAGE, CREATE ON SCHEMA public TO reconflow_app;
