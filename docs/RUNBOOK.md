# LMS Production Operational Runbook

## 1. Architecture & Service Ports

| Service | Container | Port(s) | Purpose |
|---|---|---|---|
| **Backend API & STOMP WS** | `lms_backend` | `8080` (public), `8081` (internal mgmt) | Spring Boot 3.2.5 (`prod` profile), REST API (`/api/**`), STOMP/SockJS (`/ws`, `/telemetry`); Actuator isolated on internal port `8081` |
| **Frontend UI** | `lms_frontend` | `5173` (host) -> `80` (container) | React + Vite bundle served by Nginx + `/api/` and `/ws` reverse proxy (explicitly denies `/actuator`, `/swagger-ui`, `/v3/api-docs`) |
| **MySQL 8.0** | `lms_mysql` | `3306` | Primary transactional store (`logistics` schema managed by Flyway) |
| **Redis 7** | `lms_redis` | `6379` | Telemetry Streams (`logistics:telemetry`) + Cross-node WebSocket Pub/Sub (`lms:websocket:broadcast`) |
| **Prometheus** | `lms_prometheus` | `9090` | Scrapes `backend:8081/actuator/prometheus` every 15s; evaluates SLO & alert rules |
| **Grafana** | `lms_grafana` | `3000` | Pre-provisioned `LMS Operations & SLO Overview` dashboard (`admin`/`admin` by default) |
| **Loki** | `lms_loki` | `3100` | Centralized log storage (7-day / `168h` retention) |
| **Promtail** | `lms_promtail` | `9080` | Scrapes Docker JSON logs and extracts `traceId`, `spanId`, `correlationId`, `level` |
| **Tempo** | `lms_tempo` | `3200`, `4317`, `4318` | OpenTelemetry trace store (OTLP gRPC `4317`, OTLP HTTP `4318`) |

---

## 2. Lifecycle Operations

### Start Core Application Only
```bash
docker compose up -d --build
```

### Start Full Stack with Observability
```bash
docker compose --profile observability up -d --build
```

### Stop Services
```bash
# Stop containers while retaining data volumes
docker compose --profile observability down
```

### Scale Backend Horizontally
When scaling `backend` behind a load balancer (removing fixed host port `8080:8080` or binding dynamic ports), Redis Pub/Sub (`WS_REDIS_CHANNEL=lms:websocket:broadcast`) automatically fans out STOMP events across all instances:
```bash
docker compose up -d --scale backend=2 --no-recreate
```

### Verification Commands
- **Backend Health (internal management port)**: `docker exec lms_backend curl -sf http://localhost:8081/actuator/health`
- **Prometheus Metrics (internal management port)**: `docker exec lms_backend curl -sf http://localhost:8081/actuator/prometheus | head -n 30`
- **Prometheus Targets & Alerts**: `http://localhost:9090/targets` and `http://localhost:9090/alerts`
- **Grafana Dashboard**: `http://localhost:3000/d/lms-operations-overview`
- **Reload Prometheus Config/Rules Zero-Downtime**: `curl -X POST http://localhost:9090/-/reload`

---

## 3. Configuration & Secrets Management

1. **Production Profile**: `SPRING_PROFILES_ACTIVE=prod` is required in Docker/production so Hibernate uses MySQL (`validate` mode) and Flyway owns schema migrations.
2. **Secrets & IAM Safeguards**: Never commit `.env` files. Override defaults in production:
   - `JWT_SECRET` (minimum 32 random characters; rotate via Zero-Downtime procedure below)
   - `JWT_ACTIVE_KEY_ID` (key identifier included in JWT `kid` header, e.g., `v1`, `v2`)
   - `JWT_PREVIOUS_KEYS` (comma-separated `kid:secret` pairs verified during key rotation windows)
   - `JWT_ACCESS_EXPIRATION_MS` (default `900000` = 15m), `JWT_REFRESH_EXPIRATION_MS` (default `604800000` = 7d)
   - `JWT_COOKIE_SECURE` (`true` in HTTPS production, `false` only for local HTTP dev)
   - `AUTH_RATE_LIMIT_MAX_ATTEMPTS_PER_IP` (`15`), `AUTH_LOCKOUT_MAX_FAILED_ATTEMPTS` (`5`), `AUTH_LOCKOUT_DURATION_MINUTES` (`15`)
   - `DB_PASSWORD`, `DB_ROOT_PASSWORD`
   - `SEED_ADMIN_PASSWORD`, `SEED_OPERATOR_PASSWORD` (used only when `users` table is empty)
   - `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD`

### Zero-Downtime JWT Secret Rotation Procedure
1. **Stage Previous Signing Key**: Move the current production `JWT_SECRET` (and its `JWT_ACTIVE_KEY_ID`, e.g., `v1`) into `JWT_PREVIOUS_KEYS`:
   ```bash
   JWT_ACTIVE_KEY_ID=v2
   JWT_SECRET="<newly-generated-256-bit-secret-v2>"
   JWT_PREVIOUS_KEYS="v1:<previous-secret-v1>"
   ```
2. **Rolling Deploy Backend**: Deploy/restart backend instances (`docker compose up -d --no-deps backend`). New access tokens are signed with `v2` (`kid=v2`), while in-flight `v1` tokens (`kid=v1`) continue validating seamlessly against `JWT_PREVIOUS_KEYS`.
3. **Wait One Access-Token TTL Window**: Wait at least `JWT_ACCESS_EXPIRATION_MS` (`15 minutes` by default) so all `v1` access JWTs expire naturally or are refreshed onto `v2`.
4. **Retire Old Key**: Remove `v1:...` from `JWT_PREVIOUS_KEYS` and perform a rolling restart to complete key retirement without dropping active user sessions.

### IAM Security Audit & MFA Operations
- **Password Policy**: Public registration, admin provisioning, and password changes enforce `12–128` characters, mixed case + digit + special character, email substring exclusion, and common-password blocklist checks.
- **TOTP MFA & Recovery Codes**: Users enroll via `POST /api/auth/mfa/setup` and `POST /api/auth/mfa/enable` (8 BCrypt-hashed one-time recovery codes). Logins with MFA enabled require `POST /api/auth/mfa/verify` before issuing an access JWT or `HttpOnly` refresh cookie.
- **Audit Log Inspection**: `GET /api/admin/audit-logs` (requires `ROLE_ADMIN`) returns persisted `security_audit_logs` events (`LOGIN_SUCCESS`, `LOGIN_FAILURE`, `ACCOUNT_LOCKED`, `RATE_LIMITED`, `MFA_ENROLLED`, `TOKEN_REFRESHED`, `TOKEN_REUSE_DETECTED`, `LOGOUT`, `ADMIN_USER_PROVISIONED`).
3. **CORS & WebSocket Origins**: Set `CORS_ALLOWED_ORIGINS` and `WS_ALLOWED_ORIGINS` to explicit production HTTPS origins (comma-separated). Never use `*` in production.
4. **Actuator & Swagger Security**: Swagger/OpenAPI (`springdoc.api-docs.enabled`, `springdoc.swagger-ui.enabled`) is disabled by default in `prod` (`false`) and restricted to `ROLE_ADMIN`. Actuator is isolated on internal management port `8081` (`MANAGEMENT_SERVER_PORT=8081`, unpublished in Docker Compose) with `show-details: never`, `show-components: never`, and sensitive endpoints (`env`, `configprops`, `beans`, `heapdump`, `threaddump`, `mappings`) disabled. Only `/actuator/health`, `/actuator/health/liveness`, and `/actuator/health/readiness` accept unauthenticated container probes on port `8081`; `/actuator/prometheus` and `/actuator/info` allow internal/loopback scrapes or `ROLE_ADMIN` on port `8081`.
5. **OSRM & Simulation Tuning**:
   - `OSRM_FALLBACK_ENABLED=true` keeps routing operational using `1.3x Haversine` when OSRM is degraded; set `false` only if strict `503` fail-fast is required.
   - `TRACING_SAMPLING_PROBABILITY` defaults to `1.0` in dev and `0.2` in `prod` (`application-prod.yml`).

---

## 4. Backup & Restore Schedule

- **Automated Schedule**: Run `scripts/backup.sh` daily via cron or systemd timer at `02:00 UTC`:
  ```cron
  0 2 * * * cd /opt/lms && BACKUP_DIR=/var/backups/lms BACKUP_RETENTION_DAYS=7 ./scripts/backup.sh >> /var/log/lms-backup.log 2>&1
  ```
- **Manual Backup**:
  ```bash
  ./scripts/backup.sh
  ```
- **Restore & Integrity Verification** (test monthly in staging):
  ```bash
  ./scripts/restore.sh \
    --mysql ./backups/<TIMESTAMP>/mysql_logistics_<TIMESTAMP>.sql.gz \
    --redis ./backups/<TIMESTAMP>/redis_dump_<TIMESTAMP>.rdb.gz
  ```

---

## 5. SLO & Error-Budget Policy

| SLI | Target SLO | Window | Prometheus Rule |
|---|---|---|---|
| **API Availability** (non-5xx ratio) | **99.9%** (`0.1%` error budget = `43.2m`/30d) | 30d rolling | `slo:availability:ratio_30d` |
| **API Fast Latency** (`<= 300ms`) | **95%** of `/api/**` requests | 5m / 30d | `slo:api_latency_fast_300ms:ratio5m` |
| **API Tail Latency** (`<= 1000ms`) | **99%** of `/api/**` requests | 5m / 30d | `slo:api_latency_acceptable_1000ms:ratio5m` |
| **OSRM Live Routing** | **>= 80%** non-fallback (`< 20%` fallback) | 10m | `1 - sli:osrm_fallback:ratio10m` |

### Error-Budget Freeze Policy
- **Remaining Budget > 25%**: Normal feature releases and deployments proceed.
- **Remaining Budget 10% – 25%**: Elevated review required; prioritize reliability fixes and canary verification.
- **Remaining Budget < 10% (or `SloErrorBudgetFastBurn` firing)**: **Deployment freeze** on non-critical feature changes. Engineering shifts exclusively to reliability remediation until burn stabilizes and budget recovers above 10%.

---

## 6. Authentication & Role Provisioning

- Public self-registration through `/login` and `POST /api/auth/register` creates `CUSTOMER` only. Callers cannot select `ADMIN` or `OPERATOR` through the public registration payload.
- If `users` is empty, `DataSeeder` bootstraps one `ADMIN` and one `OPERATOR` from `SEED_ADMIN_EMAIL`, `SEED_ADMIN_PASSWORD`, `SEED_OPERATOR_EMAIL`, and `SEED_OPERATOR_PASSWORD`. Set strong unique values before the first boot.
- Rotate bootstrap passwords immediately through `POST /api/auth/change-password` and enroll TOTP MFA through `/security` or `POST /api/auth/mfa/setup` plus `POST /api/auth/mfa/enable`.
- Ongoing privileged accounts require `POST /api/admin/users` with a valid `ROLE_ADMIN` Bearer token. Provisioned accounts must complete password rotation and MFA handover at first login.
- Privileged provisioning is audited as `ADMIN_USER_PROVISIONED` and is inspectable through `GET /api/admin/audit-logs`.

See [Role-Based Access & Account Provisioning](ACCESS_AND_PROVISIONING.md) for the exact role matrix, REST/STOMP permissions, copy-paste API examples, and troubleshooting.
