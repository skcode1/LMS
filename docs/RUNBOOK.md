# Production Operational Runbook

## 1. Network Segmentation, TLS & Internal Ports

Zero database (`mysql:3306`, `redis:6379`) or observability (`prometheus:9090`, `loki:3100`, `tempo:3200/4317/4318`, `grafana:3000`) ports are published on public host interfaces in `docker-compose.yml`.

| Service | Container | Internal Port(s) | Host Exposure | Transport Security |
|---|---|---|---|---|
| Edge Ingress / UI | `lms_frontend` | `80`, `443` | `80` (301 redirect), `443` (HTTPS) | TLS 1.2/1.3, proxies `https://backend:8080` & `WSS` |
| Backend API | `lms_backend` | `8080` (API), `9090` (Mgmt) | None (`ingress_net`, `data_net`, `observability_net`) | HTTPS (`PKCS12`), Actuator isolated on `9090` over HTTPS |
| MySQL 8.0 | `lms_mysql` | `3306` | None (`data_net` internal network) | `--require_secure_transport=ON`, JDBC `sslMode=VERIFY_CA` |
| Redis 7 | `lms_redis` | `6379` (TLS) | None (`data_net` internal network) | Native TLS (`--port 0 --tls-port 6379`), Lettuce `verifyPeer=true` |
| Prometheus | `lms_prometheus` | `9090` | None (`observability_net` internal network) | HTTPS scrape + web UI |
| Loki / Promtail | `lms_loki`, `lms_promtail` | `3100` | None (`observability_net` internal network) | HTTPS push & query |
| Tempo | `lms_tempo` | `3200`, `4317`, `4318` | None (`observability_net` internal network) | OTLP TLS |
| Grafana | `lms_grafana` | `3000` | None (`observability_net` internal network) | HTTPS UI (`GF_SERVER_PROTOCOL=https`) |

## 2. TLS Bootstrap & Lifecycle Commands

```bash
# Generate internal Root CA, signed service certs, PKCS12 keystore & truststore into ./infra/certs
./scripts/generate-tls-certs.sh

# Start hardened production stack (TLS everywhere, internal DB/observability networks)
docker compose up -d --build

# Optional local debugging overlay binding Grafana/Prometheus strictly to 127.0.0.1
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d
```

### Verification

- Backend health (inside container):
  `docker exec lms_backend curl -fsS --cacert /etc/certs/ca.crt https://localhost:9090/actuator/health`
- Frontend production build args (`VITE_API_BASE_URL=""` / `VITE_WS_URL=""`): built into static bundle during `docker compose build` so zero `localhost` URLs exist in `dist/`.
- Trusted Proxy (`TRUSTED_PROXY_IPS`): `backend` resolves `X-Forwarded-For` right-to-left **only** when `remoteAddr` matches exact ingress proxy IP `172.28.0.10`.

## 3. Configuration & Security Baseline

- **Profile & startup checks**: `prod` enables `ProductionConfigurationValidator`, rejecting missing/placeholder secrets, H2, MySQL SSL disabled or `allowPublicKeyRetrieval=true`, Redis plaintext (`REDIS_SSL_ENABLED=false`), fail-open revocation (`app.security.revocation.fail-closed=false`), wildcard `TRUSTED_PROXY_IPS`, or disabled `server.ssl.enabled`.
- **Fail-Closed Revocation**: `TokenRevocationService` fails closed (`503 REVOCATION_STORE_UNAVAILABLE`) when Redis is unreachable; rate limiting, WebSocket fan-out, and telemetry streams degrade explicitly with `redis.degraded.total` counters.
- **Swagger & Actuator**: Swagger/OpenAPI is disabled in `prod` and blocked at nginx (`return 404`).

## 4. Encrypted Backups & Restore Drills

Schedule `scripts/backup.sh` daily (`02:00 UTC`). Only AES-256-CBC (PBKDF2 600k iterations) `.enc` archives, `.sha256` digests, and `manifest.json` are retained or replicated off-site:

```bash
BACKUP_ENCRYPTION_KEY="<strong-passphrase>" \
OFFSITE_BACKUP_TARGET="s3://virex-logi-backups/prod" \
./scripts/backup.sh
```

Run periodic verification drills:

```bash
# Offline cryptographic, tamper-rejection & SQL recovery drill
./scripts/backup-restore-drill.sh --mode local

# Full containerized MySQL + Redis live wipe & restore drill
BACKUP_ENCRYPTION_KEY="<passphrase>" ./scripts/backup-restore-drill.sh --mode docker
```

Restore manually from an off-site encrypted archive:

```bash
BACKUP_ENCRYPTION_KEY="<passphrase>" ./scripts/restore.sh \
  --mysql ./backups/<TS>/mysql_logistics_<TS>.sql.gz.enc \
  --redis ./backups/<TS>/redis_dump_<TS>.rdb.gz.enc
```


## 5. Hardcoded Demo Seed Data (dev Profile Only)

Pre-Release Notice: The records below are hardcoded strictly for local demo and testing purposes inside `logistics_backend/src/main/java/com/example/demo/config/DataSeeder.java.` They are inserted idempotently on dev startup (for example, inventory_items are seeded only when the DEFAULT organization's inventory count is 0) and can be edited, deleted, or removed from code at any time before shipping to a customer.

Source Location

• Class: `logistics_backend/src/main/java/com/example/demo/config/DataSeeder.java`
• Active Profile: dev
• Target Scope: DEFAULT organization

Seeded Demo Records


Catalog Items (inventory_items)


SKU	Item Name	Initial Qty	Warehouse
SKU-IND-101
	Industrial IoT Telemetry Gateway	45	Mumbai Central Hub
SKU-CLD-204
	Cryo-Insulated Pharma Transit Crate	30	Delhi North Hub
SKU-PWR-309
	Modular Lithium Micro-Grid Pack	18	Bangalore Tech Hub

Each item is seeded with static category, unit price, and stock quantity values and remains fully editable or deletable by ADMIN and OPERATOR.

Starter Hubs, Fleet & Delivery Partners

• Starter Hubs: Mumbai, Delhi, Bangalore, Chennai
• Starter Trucks: TRUCK-001, TRUCK-002
• Delivery Partners: PARTNER-BLUE, PARTNER-DELHIVERY

Customer Handoff Removal Checklist

1. Remove or disable the dev demo inventory, hub, truck, and delivery partner seeding blocks in logistics_backend/src/main/java/com/example/demo/config/DataSeeder.java.
2. Delete any leftover demo rows (SKU-IND-101, SKU-CLD-204, SKU-PWR-309, TRUCK-001, TRUCK-002, PARTNER-BLUE, PARTNER-DELHIVERY, and starter hubs) if provisioning from a database snapshot that previously booted under dev.
3. Confirm the deployment runs with the prod profile and import customer-owned master data via /api/admin/master-data/.../import or /master-data.