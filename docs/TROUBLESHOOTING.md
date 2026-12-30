# Troubleshooting ReconFlow

## Docker fails to start on Windows 11

Run `docker info` and `wsl --status`. Check that Docker Desktop is running with Linux containers. If virtualization remains unavailable after restarting, check **Event Viewer → Windows Logs → Setup** for Virtual Machine Platform activation. If Windows servicing is pending, save your work and choose **Update and restart** when offered.

## A service fails its health check

From the repository root, inspect the failing service before restarting it.

```sh
docker compose config --quiet
docker compose ps -a
docker compose logs --tail=100 postgres backend frontend
```

- **Port already allocated** — Set `RECONFLOW_PORT` in `.env` to a free port and run `docker compose up -d --wait`. Open the new port on `127.0.0.1`.
- **Database authentication failed** — Check the Compose project name and restore the credentials used to initialize its volume. Editing `.env` does not rotate existing PostgreSQL passwords. Avoid `docker compose down -v` because it removes project volumes.
- **Login required after restart** — Sign in again. The backend keeps sessions in memory.

Return to the [Docker quick start](../README.md#docker-quick-start).
