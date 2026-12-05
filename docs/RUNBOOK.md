# Production Operational Runbook

## 1. Services & Ports

| Service | Container | Port(s) | Notes |
|---|---|---|---|
| Backend API & STOMP WS | `lms_backend` | `8080` (API), `9090` (internal mgmt) | Spring Boot 3.2.5 (`prod`), REST + STOMP (`/ws`, `/telemetry`); Actuator isolated on internal port `9090` |
| Frontend UI | `lms_frontend` | `5173` -> `80` | React + Vite Nginx bundle; proxies `/api/` and `/ws`, denies `/actuator`, `/swagger-ui`, `/v3/api-docs` |
| MySQL 8.0 | `lms_mysql` | `3306` | Primary relational database (`logistics` schema managed by Flyway) |
| Redis 7 | `lms_redis` | `6379` | Telemetry Streams (`logistics:telemetry`), Pub/Sub (`lms:websocket:broadcast`), rate-limit/revocation state |
| Prometheus | `lms_prometheus` | `9090` | Scrapes `backend:9090/actuator/prometheus` every 15s (`observability` profile) |
| Grafana | `lms_grafana` | `3000` | Dashboards provisioned from `observability/grafana/` |
| Loki / Promtail | `lms_loki`, `lms_promtail` | `3100`, `9080` | Centralized JSON log aggregation (`traceId`, `spanId`, `level`) |
| Tempo | `lms_tempo` | `3200`, `4317`, `4318` | OpenTelemetry trace store |

## 2. Lifecycle Commands

```bash
# Core stack
docker compose up -d --build

# Full stack + observability
docker compose --profile observability up -d --build

# Stop containers (retain volumes)
docker compose --profile observability down

# Horizontal backend scale (STOMP broadcasts fan out via Redis Pub/Sub)
docker compose up -d --scale backend=2 --no-recreate
```

### Verification

- Backend health: `docker exec lms_backend wget -qO- http://localhost:9090/actuator/health`
- Prometheus metrics: `docker exec lms_backend wget -qO- http://localhost:9090/actuator/prometheus | head -n 30`
- Prometheus targets & alerts: `http://localhost:9090/targets`, `http://localhost:9090/alerts`
- Grafana dashboard: `http://localhost:3000/d/lms-operations-overview`
- Reload Prometheus config/rules: `curl -X POST http://localhost:9090/-/reload`

## 3. Configuration & Security Baseline

- **Profile & startup checks**: `prod` enables `ProductionConfigurationValidator` (`app.security.strict-validation=true`), rejecting missing/placeholder `JWT_SECRET`, `MFA_ENCRYPTION_KEY`, `DB_PASSWORD`, `REDIS_HOST`/`REDIS_PASSWORD`, insecure CORS/cookie settings, public `router.project-osrm.org`, shared management ports, or public Swagger.
- **Swagger & Actuator**: Swagger/OpenAPI is disabled by default in `prod` (`SPRINGDOC_API_DOCS_ENABLED=false`). Actuator exposes only `health`, `info`, `prometheus` on the separate management port (`MANAGEMENT_PORT`), with `show-details: when-authorized`.
- **IAM & provisioning**: See [Access & Provisioning](ACCESS_AND_PROVISIONING.md).

### Zero-Downtime JWT Key Rotation

1. Add the outgoing key to `JWT_PREVIOUS_KEYS` and set the new signing key:
   ```bash
   JWT_ACTIVE_KEY_ID=v2
   JWT_SECRET="<new-256-bit-secret>"
   JWT_PREVIOUS_KEYS="v1:<previous-secret-v1>"
   ```
2. Rolling restart `backend` (`docker compose up -d --no-deps backend`). Existing `v1` tokens validate against `JWT_PREVIOUS_KEYS` while new tokens sign with `kid=v2`.
3. Wait at least one `JWT_ACCESS_EXPIRATION_MS` window (15m default), then clear `JWT_PREVIOUS_KEYS` and restart.

## 4. Backups & Restore

Schedule `scripts/backup.sh` daily (e.g. `02:00 UTC`):

```cron
0 2 * * * cd /opt/lms && BACKUP_DIR=/var/backups/lms BACKUP_RETENTION_DAYS=7 ./scripts/backup.sh >> /var/log/lms-backup.log 2>&1
```

Restore from verified archives:

```bash
./scripts/restore.sh \
  --mysql ./backups/<TIMESTAMP>/mysql_logistics_<TIMESTAMP>.sql.gz \
  --redis ./backups/<TIMESTAMP>/redis_dump_<TIMESTAMP>.rdb.gz
```

## 5. SLOs & Error-Budget Policy

| SLI | SLO Target | Window | Prometheus Rule |
|---|---|---|---|
| API availability (non-5xx) | 99.9% (`43.2m`/30d budget) | 30d | `slo:availability:ratio_30d` |
| API fast latency (`<= 300ms`) | 95% | 5m / 30d | `slo:api_latency_fast_300ms:ratio5m` |
| API tail latency (`<= 1000ms`) | 99% | 5m / 30d | `slo:api_latency_acceptable_1000ms:ratio5m` |
| OSRM live routing (non-fallback) | `>= 80%` | 10m | `1 - sli:osrm_fallback:ratio10m` |

- **Remaining budget > 25%**: normal deployments.
- **10% – 25%**: elevated review; prioritize reliability fixes.
- **< 10% or `SloErrorBudgetFastBurn` active**: feature freeze until burn stabilizes above 10%.
