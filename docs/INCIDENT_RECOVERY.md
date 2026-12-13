# Incident Recovery Playbooks

All playbooks map to Prometheus alert rules in `observability/prometheus/alert_rules.yml`.

## 1. Backend Outage / CrashLoop (`BackendDown`, `JvmHighHeapUsage`)

**Triage**:
```bash
docker compose ps backend mysql redis
docker logs --tail 200 lms_backend
```
Query Loki over internal TLS network: `{service="backend"} | json | level="ERROR"`.

**Recovery**:
- Verify HTTPS management health: `docker exec lms_backend curl -fsS --cacert /etc/certs/ca.crt https://localhost:9090/actuator/health` reports `UP`.

## 2. Authentication Revocation Outage (`REVOCATION_STORE_UNAVAILABLE` / Redis Offline)

**Symptoms**: Protected API requests return `503 REVOCATION_STORE_UNAVAILABLE` because Redis is unreachable and `app.security.revocation.fail-closed=true` is enforced.

**Triage**:
```bash
docker exec lms_redis redis-cli --tls --cacert /etc/redis/certs/ca.crt -a "${REDIS_PASSWORD}" ping
docker exec lms_redis redis-cli --tls --cacert /etc/redis/certs/ca.crt -a "${REDIS_PASSWORD}" info clients memory
```

**Recovery**:
- Restore TLS connectivity or restart Redis (`docker compose restart redis`). Never disable `APP_SECURITY_REVOCATION_FAIL_CLOSED` in production to bypass an outage.

## 3. OSRM Routing Fallback Spike (`OsrmFallbackSpike`)

**Triage & Recovery**: Keep `OSRM_FALLBACK_ENABLED=true` (`1.3x` Haversine fallback) while restoring connectivity to the private `OSRM_BASE_URL` endpoint.

## 4. MySQL TLS / Data Corruption Recovery (`MysqlConnectionPoolPending`)

**Triage**:
```bash
docker exec -e MYSQL_PWD="${DB_PASSWORD}" lms_mysql \
  mysql --ssl-mode=VERIFY_CA --ssl-ca=/etc/mysql/certs/ca.crt -u"${DB_USERNAME}" -e "SHOW STATUS LIKE 'Ssl_cipher';"
```

**Recovery from Encrypted Off-Site Backups**:
1. `docker compose stop backend`
2. Pull the latest verified `.enc`, `.enc.sha256`, and `manifest.json` artifacts from `OFFSITE_BACKUP_TARGET`.
3. Run encrypted restore with TLS verification:
   ```bash
   BACKUP_ENCRYPTION_KEY="${BACKUP_ENCRYPTION_KEY}" ./scripts/restore.sh \
     --mysql ./restore/<TS>/mysql_logistics_<TS>.sql.gz.enc \
     --redis ./restore/<TS>/redis_dump_<TS>.rdb.gz.enc
   ```
4. `docker compose start backend` and confirm `https://localhost:9090/actuator/health` returns `{"status":"UP"}`.

## 5. Verification After Incident

Re-run `./scripts/backup-restore-drill.sh --mode local` or `--mode docker` during post-incident remediation to validate archive integrity and encryption key custody.
