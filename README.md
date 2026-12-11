# VIREX LOGI — Logistics Management System

Full-stack logistics operations platform for real-time telemetry monitoring, warehouse inventory reservations, order fulfillment, OSRM routing, and Monte Carlo ETA simulation.

## Stack & Repository Layout

- **`logistics_backend/`**: Spring Boot 3.2.5 (Java 21), Spring Security + JWT/`HttpOnly` refresh cookies + TOTP MFA, MySQL 8 (Flyway migrations), Redis 7 (Streams + WebSocket Pub/Sub), Resilience4j, OpenTelemetry/Prometheus.
- **`logistics__frontend/`**: React + Vite, Tailwind CSS, Leaflet / React-Leaflet, STOMP over SockJS, Lucide icons.
- **`observability/`**: Prometheus scrape/SLO/alert rules, Loki, Promtail, Tempo, and Grafana dashboards.
- **`scripts/`**: Encrypted backup, off-site replication, restore, and drill verification scripts (`backup.sh`, `restore.sh`, `backup-restore-drill.sh`, `generate-tls-certs.sh`).
- Legacy standalone microservice prototypes previously under `logistics_backend/logistics_microservices/` have been removed; `logistics_backend/` is the single hardened deployment unit.

## Prerequisites

- JDK 21 and Maven 3.9+ (or `./mvnw`)
- Node.js 20+
- Docker & Docker Compose (for containerized MySQL, Redis, backend, frontend, and observability)

## Local Development

> **Flyway Migration Note:** `V1__initial_schema.sql` contains pure schema DDL only (demo rows live exclusively in `db/dev-seed/` under the `dev` profile when `APP_SEED_LOAD_DEMO_DATA=true`). If upgrading an older local `dev` database whose `V1` checksum included earlier seed inserts, run `./mvnw flyway:clean` (or recreate the local H2/dev schema) once before booting `dev`. Fresh `prod` databases migrate cleanly with zero demo rows.

1. Start Redis:
   ```bash
   docker run -d --name lms_redis -p 6379:6379 redis:7-alpine
   ```
2. Start the backend (`dev` profile with H2):
   ```bash
   cd logistics_backend
   cp .env.example .env
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
   ```
3. Start the frontend:
   ```bash
   cd logistics__frontend
   cp .env.example .env
   npm ci
   npm run dev
   ```

- Frontend dev server: `http://localhost:5173`
- Backend API & STOMP WS: `http://localhost:8080`

## Production Stack (Docker Compose)

Configure all required secrets and service variables in `.env` (see `logistics_backend/.env.example`), then run:

```bash
docker compose up -d --build
```

Include `--profile observability` to start Prometheus, Grafana, Loki, Promtail, and Tempo.

## Authentication & Documentation

- Public `/login` (**Create Account**) and `POST /api/auth/register` create `CUSTOMER` accounts only; `expectedRole` portal matching is enforced on login.
- Privileged `ADMIN` and `OPERATOR` accounts are bootstrapped from `SEED_*` env vars on an empty database or provisioned by an `ADMIN` via `POST /api/admin/users`.
- [Access & Provisioning](docs/ACCESS_AND_PROVISIONING.md) — role matrix, MFA, password policy, and provisioning API
- [Production Runbook](docs/RUNBOOK.md) — ports, lifecycle operations, JWT rotation, backups, and SLOs
- [Incident Recovery](docs/INCIDENT_RECOVERY.md) — alert playbooks and RCA template
