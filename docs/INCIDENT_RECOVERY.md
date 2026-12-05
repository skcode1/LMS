# Incident Recovery Playbooks

All playbooks map to Prometheus alert rules in `observability/prometheus/alert_rules.yml`.

## 1. Backend Outage / CrashLoop (`BackendDown`, `JvmHighHeapUsage`)

**Symptoms**: `up{job="logistics-backend"} == 0` or heap usage > 85%; callers see `502` or connection refused.

**Triage**:
```bash
docker compose ps backend mysql redis
docker logs --tail 200 lms_backend
```
Query Loki for pre-crash errors: `{service="backend"} | json | level="ERROR"`.

**Recovery**:
- Flyway validation error: roll back backend image tag and run `docker compose up -d --no-deps backend`.
- Heap pressure/OOM: set explicit bounds in `JAVA_TOOL_OPTIONS="-Xms512m -Xmx1024m -XX:+HeapDumpOnOutOfMemoryError"` and restart.
- Verify: `docker exec lms_backend wget -qO- http://localhost:9090/actuator/health` reports `UP`.

## 2. High 5xx Rate / Error Budget Burn (`HighHttp5xxErrorRate`, `SloErrorBudgetFastBurn`)

**Symptoms**: 5xx ratio > 1% or fast-burn alert active.

**Triage**: Inspect Grafana `API Request Rate & 5xx Errors`, query Loki `{service="backend"} | json | level=~"ERROR|WARN"`, and follow `TraceID` into Tempo.

**Recovery**:
- Bad deployment: roll back immediately and enforce the deployment freeze in `docs/RUNBOOK.md` if remaining budget < 10%.
- OSRM circuit open: verify `resilience4j_circuitbreaker_state` in Prometheus and ensure `OSRM_FALLBACK_ENABLED=true`.
- DB lock contention: proceed to Playbook 5.

## 3. OSRM Routing Fallback Spike (`OsrmFallbackSpike`)

**Symptoms**: `sli:osrm_fallback:ratio10m > 20%`; UI displays estimated-route warnings.

**Triage**:
- Check `sli:osrm_requests:rate5m` by `outcome` (`osrm`, `fallback`, `error`) and Tempo `osrm.route` spans.
- Test connectivity from `lms_backend` to configured `OSRM_BASE_URL`:
  ```bash
  docker exec lms_backend wget -qO- "${OSRM_BASE_URL}/route/v1/driving/80.27,13.08;77.59,12.97?overview=false"
  ```

**Recovery**: Keep `OSRM_FALLBACK_ENABLED=true` (`1.3x` Haversine fallback) to avoid `503` failures, or adjust `OSRM_READ_TIMEOUT_MS` / `OSRM_RETRY_MAX_ATTEMPTS` and point `OSRM_BASE_URL` at a healthy private OSRM instance.

## 4. Redis Disconnection / STOMP Fan-Out Degradation

**Symptoms**: Logs show `Redis WebSocket Pub/Sub listener startup degraded to local delivery` or Redis telemetry consumer failures.

**Triage**:
```bash
docker exec lms_redis redis-cli -a "${REDIS_PASSWORD}" ping
docker exec lms_redis redis-cli -a "${REDIS_PASSWORD}" info clients memory
docker exec lms_redis redis-cli -a "${REDIS_PASSWORD}" pubsub numsub lms:websocket:broadcast
```

**Recovery**: Restart Redis (`docker compose restart redis`) and restart `backend` so `RedisWebSocketBridge` re-subscribes `RedisMessageListenerContainer`. Confirm `websocket.redis.publish` spans resume in Tempo.

## 5. MySQL Pool Exhaustion / Data Corruption (`MysqlConnectionPoolPending`)

**Symptoms**: `hikaricp_connections_pending > 5` or `SQLTransientConnectionException`.

**Triage**: Inspect HikariCP metrics in Grafana and active queries in MySQL:
```bash
docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
  mysql -u"${DB_USERNAME}" -e "SHOW FULL PROCESSLIST;"
```

**Recovery**:
- Pool exhaustion: kill blocking queries (`KILL <process_id>;`), inspect Tempo SQL spans for slow unindexed queries, and keep backend pool size within `mysql` `max_connections`.
- Data corruption:
  1. `docker compose stop backend`
  2. Locate latest verified archive in `./backups/`
  3. `./scripts/restore.sh --mysql ./backups/<TS>/mysql_logistics_<TS>.sql.gz --redis ./backups/<TS>/redis_dump_<TS>.rdb.gz`
  4. `docker compose start backend` and verify `http://localhost:9090/actuator/health`.

## 6. Post-Incident RCA Template

```markdown
# Incident RCA: [INC-YYYY-MM-DD-XXX]

- **Window**: YYYY-MM-DD HH:MM–HH:MM UTC
- **Severity**: Critical / Warning
- **Alerts**: ...
- **Error Budget Impact**: XX% of 30-day budget
- **Root Cause**: Technical cause with trace/log evidence
- **Timeline**:
  - HH:MM — Detection / alert
  - HH:MM — Mitigation applied
  - HH:MM — Recovered
- **Follow-ups**:
  1. [Action item] — Owner — Due YYYY-MM-DD
```
