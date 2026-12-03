# LMS Incident Recovery Playbooks

All playbooks correspond directly to Prometheus alerts defined in `observability/prometheus/alert_rules.yml`.

---

## Playbook 1: Backend Outage / CrashLoop (`BackendDown`, `JvmHighHeapUsage`)

### Symptoms
- `BackendDown` alert firing (`up{job="logistics-backend"} == 0` for >= 1m) or `JvmHighHeapUsage` > 85%.
- Frontend API requests fail with connection refused / `502 Bad Gateway`.

### Triage
1. Check container status and recent exit codes:
   ```bash
   docker compose ps backend
   docker logs --tail 200 lms_backend
   ```
2. Inspect Loki logs for `ERROR` or `OutOfMemoryError` prior to crash:
   `{service="backend"} | json | level="ERROR"`
3. Verify MySQL and Redis health dependencies:
   ```bash
   docker compose ps mysql redis
   ```

### Mitigation & Recovery
- If Flyway schema validation failed after a bad deploy, roll back the backend image to the last known good tag and redeploy (`docker compose up -d --no-deps backend`).
- If `JvmHighHeapUsage` or OOM occurred, set explicit heap bounds via `JAVA_TOOL_OPTIONS="-Xms512m -Xmx1024m -XX:+HeapDumpOnOutOfMemoryError"` and restart `backend`.
- Confirm recovery: `docker exec lms_backend curl -sf http://localhost:8081/actuator/health` returns `{"status":"UP"}`.

---

## Playbook 2: High 5xx Error Rate / SLO Error Budget Burn (`HighHttp5xxErrorRate`, `SloErrorBudgetFastBurn`)

### Symptoms
- 5xx error ratio exceeds `1%` (`HighHttp5xxErrorRate`) or 1h/5m multi-window burn rate exceeds `14.4x` (`SloErrorBudgetFastBurn`).

### Triage
1. In Grafana (`LMS Operations & SLO Overview`), inspect the **API Request Rate & 5xx Errors** panel and **Live Application Logs** panel.
2. Query Loki for 5xx logs with trace correlation:
   `{service="backend"} | json | level=~"ERROR|WARN"`
3. Click the `TraceID` link in Grafana Loki to jump directly to the failing span in **Tempo** and identify the failing endpoint, SQL query, or downstream call.

### Mitigation & Recovery
- **Bad release**: Roll back immediately and trigger a deployment freeze per `docs/RUNBOOK.md` if remaining error budget < 10%.
- **Downstream timeout / circuit open**: Check `resilience4j_circuitbreaker_state` in Prometheus; if OSRM is failing, ensure `OSRM_FALLBACK_ENABLED=true`.
- **Database lock / schema issue**: See Playbook 5.

---

## Playbook 3: OSRM Routing Outage / High Fallback Rate (`OsrmFallbackSpike`)

### Symptoms
- `OsrmFallbackSpike` alert firing (`sli:osrm_fallback:ratio10m > 20%`).
- Shipments UI shows the amber *"Estimated route — live road routing unavailable"* banner and `(Est.)` distances/ETAs.

### Triage
1. Check Prometheus `sli:osrm_requests:rate5m` partitioned by `outcome` (`osrm`, `fallback`, `error`).
2. Test connectivity from `lms_backend` to `OSRM_BASE_URL`:
   ```bash
   docker exec lms_backend wget -qO- "https://router.project-osrm.org/route/v1/driving/80.27,13.08;77.59,12.97?overview=false"
   ```
3. Check Tempo traces for `osrm.route` span errors/timeouts.

### Mitigation & Recovery
- Verify `OSRM_FALLBACK_ENABLED=true` so Haversine (`1.3x` detour factor) keeps routing and ETA simulations operational without returning `503`.
- If the public OSRM demo server is rate-limiting, point `OSRM_BASE_URL` to a dedicated self-hosted OSRM instance and restart `backend`.
- If transient timeouts are causing premature fallback, tune `OSRM_READ_TIMEOUT_MS` / `OSRM_RETRY_MAX_ATTEMPTS`.

---

## Playbook 4: Redis Disconnection / WebSocket Fan-Out Degradation

### Symptoms
- Backend logs show `Redis WebSocket Pub/Sub listener startup degraded to local delivery` or `Telemetry poll skipped: Unable to connect to Redis`.
- Live telemetry events appear only on one backend node or stop updating on the Dashboard (`SYNCING` / `OFFLINE` badge).

### Triage
1. Check Redis container health and memory/client usage:
   ```bash
   docker exec lms_redis redis-cli ping
   docker exec lms_redis redis-cli info clients memory
   docker exec lms_redis redis-cli pubsub numsub lms:websocket:broadcast
   ```
2. Inspect `websocket_sessions_active` in Grafana/Prometheus and verify STOMP JWT expirations aren't forcing client disconnect loops.

### Mitigation & Recovery
- Restart Redis if unresponsive (`docker compose restart redis`), then restart `backend` instances so `RedisWebSocketBridge` re-establishes its `RedisMessageListenerContainer` subscription.
- Verify `websocket.redis.publish` spans resume in Tempo and live events propagate across all backend nodes.

---

## Playbook 5: MySQL Connection Pool Exhaustion / Database Corruption (`MysqlConnectionPoolPending`)

### Symptoms
- `MysqlConnectionPoolPending` alert firing (`hikaricp_connections_pending > 5`) or `HighApiP95Latency` firing.
- API calls block or fail with `SQLTransientConnectionException: HikariPool - Connection is not available`.

### Triage
1. Check HikariCP metrics in Grafana (`Active`, `Idle`, `Pending`) and MySQL active queries:
   ```bash
   docker exec -e MYSQL_PWD="${DB_PASSWORD:-logistics}" lms_mysql \
     mysql -u"${DB_USERNAME:-logistics}" -e "SHOW FULL PROCESSLIST;"
   ```
2. Inspect slow/blocked queries in Tempo SQL spans or kill long-running runaway queries (`KILL <process_id>;`).

### Mitigation & Recovery
- **Pool exhaustion**: Identify slow unindexed queries or hung transactions; kill blocking MySQL queries and scale connection pool or backend replicas safely within `mysql` `max_connections`.
- **Data corruption / accidental deletion**:
  1. Stop `backend` to halt writes: `docker compose stop backend`
  2. Identify latest verified backup in `./backups/`
  3. Run `./scripts/restore.sh --mysql ./backups/<TS>/mysql_logistics_<TS>.sql.gz --redis ./backups/<TS>/redis_dump_<TS>.rdb.gz`
  4. Start `backend` (`docker compose start backend`) and confirm internal `/actuator/health` (`localhost:8081`) reports `UP`.

---

## Playbook 6: Post-Incident Root Cause Analysis (RCA) Template

```markdown
# Incident RCA: [INC-YYYY-MM-DD-XXX]

- **Date / Duration**: YYYY-MM-DD HH:MM UTC – HH:MM UTC (Total: XXm)
- **Severity**: Critical / Warning
- **Alerts Triggered**: e.g., `SloErrorBudgetFastBurn`, `OsrmFallbackSpike`
- **Impact & Error Budget Consumed**: XX% of 30-day 99.9% availability budget
- **Root Cause**: Clear technical explanation supported by traceId / metrics / logs
- **Detection & Timeline**:
  - HH:MM — Alert fired / symptom observed
  - HH:MM — Triage started (Tempo traceId: `...`)
  - HH:MM — Mitigation applied
  - HH:MM — Service restored & SLO burn normalized
- **What Went Well / What Could Be Improved**:
- **Action Items** (with owner & due date):
  1. [Preventive fix] — Owner — Due YYYY-MM-DD
```
