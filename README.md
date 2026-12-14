# VIREX LOGI — Logistics Management System

Full-stack logistics operations platform for real-time telemetry monitoring, warehouse inventory reservations, order fulfillment, OSRM-backed routing, and Monte Carlo probabilistic ETA simulation. Built as a hardened, production-ready Java/Spring Boot backend and React/Vite frontend with enterprise security, observability, and containerized deployment.

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────────┐
│                      logistics__frontend (React + Vite)          │
│  Landing Home  →  Portal Dashboard  →  Inventory / Orders       │
│  Shipments     →  Security Settings   →  Telemetry & Routing    │
└─────────────────────────────────────────────────────────────────┘
                              HTTPS/WSS
┌─────────────────────────────────────────────────────────────────┐
│                  logistics_backend (Spring Boot 3.2.5)           │
│  Auth (JWT + Refresh Cookies)  →  Security (RBAC, MFA, TOTP)   │
│  Shipments / Orders / Inventory →  Routing (OSRM + Circuit Brk) │
│  Monte Carlo ETA  →  Telemetry (Redis Streams + WebSocket)     │
│  Actuator / Prometheus  →  Flyway Migrations                    │
└─────────────────────────────────────────────────────────────────┘
                              TLS / JDBC SSL
┌─────────────────────────────────────────────────────────────────┐
│  MySQL 8 (production)  │  Redis 7 (streams + pub/sub)           │
│  H2 (test/local dev)   │  Flyway schema migrations               │
└─────────────────────────────────────────────────────────────────┘
```

---

## Repository Layout

| Directory | Purpose |
|-----------|---------|
| `logistics_backend/` | Java 21 / Spring Boot 3.2.5 backend (Maven) |
| `logistics__frontend/` | React 19 + Vite 7 frontend (npm) |
| `observability/` | Prometheus, Grafana, Loki, Promtail, Tempo configs |
| `scripts/` | Backup, restore, drill, and TLS certificate generation |
| `docs/` | `ACCESS_AND_PROVISIONING.md`, `RUNBOOK.md`, `INCIDENT_RECOVERY.md` |
| `.github/workflows/` | CI pipeline (build, test, container images) |

---

## Tech Stack

### Backend (`logistics_backend`)

| Layer | Technology |
|-------|------------|
| Framework | Spring Boot 3.2.5, Java 21 |
| Security | Spring Security, JWT (HS256), BCrypt, HttpOnly refresh cookies, TOTP MFA |
| Persistence | Spring Data JPA, Hibernate, MySQL 8 (production), H2 (test/dev) |
| Migrations | Flyway (`V1__initial_schema.sql`) |
| Caching / Streaming | Spring Data Redis, Redis Streams (telemetry ingestion) |
| Real-time | Spring WebSocket + STOMP over SockJS |
| Resilience | Resilience4j circuit breaker (OSRM routing client), retry |
| API Docs | SpringDoc OpenAPI 2.5.0 (Swagger UI at `/swagger-ui.html`) |
| Observability | Spring Boot Actuator, Micrometer + Prometheus endpoint, OpenTelemetry tracing |
| Logging | Logback with Logstash JSON encoder, MDC correlation IDs |
| Validation | Spring Boot Validation (Bean Validation 3.0) |

### Frontend (`logistics__frontend`)

| Layer | Technology |
|-------|------------|
| Framework | React 19, Vite 7 |
| Styling | Tailwind CSS 4 |
| Routing | React Router DOM 7 |
| Icons | Lucide React |
| Maps | Leaflet + React-Leaflet |
| Real-time | STOMP over SockJS |
| Testing | Vitest + React Testing Library |
| HTTP client | Native `fetch` with auth token injection |

### Domain Model

| Entity | Description |
|--------|-------------|
| `User` | Accounts with roles (`ADMIN`, `OPERATOR`, `CUSTOMER`), MFA, password policy |
| `Shipment` | Dispatch units with origin/destination, coordinates, progress %, vehicle assignment |
| `Order` | Order ledger with reference, customer, location, dispatch date, status transitions |
| `InventoryItem` | SKU, name, category, stock level, price, warehouse, zone, stock status |
| `Location` | Geocoded city/state coordinates for routing and ETA |
| `Vehicle` | Fleet units with driver, status (available/in-transit/maintenance/offline) |
| `TelemetryEvent` | Typed telemetry stream events ingested via Redis Streams |
| `OperationalAuditHistory` | Append-only immutable audit trail for state transitions |

---

## Features

### Authentication & Security
- **JWT access tokens** (signed HS256, role claims, configurable expiry)
- **HttpOnly refresh tokens** with rotation and revocation families
- **BCrypt password hashing** with configurable password policy (min length, complexity, history)
- **TOTP multi-factor authentication** (enroll, verify, enable, disable, recovery codes)
- **Role-based authorization**: `ADMIN`, `OPERATOR`, `CUSTOMER` enforced at controller and method level
- **Cross-portal login protection**: users can only authenticate into their designated portal
- **Rate limiting** on login, registration, MFA, and refresh endpoints
- **Account lockout** after repeated failed attempts
- **Token revocation** on logout, password change, and MFA disable
- **CSRF protection** (`X-Requested-With` header) and origin validation for cookie-based endpoints
- **Security audit logging** for all auth/security events

### Domain APIs

**Auth** (`/api/auth/*`)
- `POST /login` — password authentication (returns MFA challenge if MFA enabled)
- `POST /login/mfa/verify` — TOTP verification
- `POST /register` — public customer registration
- `POST /refresh` — refresh token rotation
- `POST /logout` / `POST /logout-all` — session revocation
- `GET /me` — current session
- `POST /change-password` — password rotation
- `POST /mfa/setup` / `POST /mfa/enable` / `POST /mfa/disable` / `GET /mfa/status`

**Shipments** (`/api/shipments`) — CRUD, status transitions (PENDING → IN_TRANSIT → DELIVERED/CANCELLED), progress updates, vehicle assignment

**Orders** (`/api/orders`) — CRUD, status transitions, search by keyword

**Inventory** (`/api/inventory`) — CRUD, stock updates, category and stock-status filtering, low-stock detection

**Locations** (`/api/locations`) — geocoded city lookup (latitude/longitude) for routing

**Routing** (`/api/routes`) — OSRM driving route client with timeouts, retries, circuit breaker, straight-line fallback

**ETA** (`/api/eta/simulate`) — Monte Carlo simulation producing p50/p85/p95 transit windows with seeded determinism

**Telemetry** (`/api/telemetry`, STOMP `/topic/telemetry`) — event ingestion into Redis Streams, live WebSocket push to clients

**Dashboard** (`/api/dashboard/kpis`, `/api/dashboard/events`) — live KPI counts and recent event stream

**Admin** (`/api/admin/*`) — master-data import (vehicles, inventory), user management

### Frontend Routes

| Path | Component | Access |
|------|-----------|--------|
| `/` | `LandingHome` | Public |
| `/login` | `Login` | Public (guest only) |
| `/dashboard` | `PortalDashboard` | Authenticated (role-aware) |
| `/customer/dashboard` | `PortalDashboard` | CUSTOMER |
| `/operator/dashboard` | `PortalDashboard` | OPERATOR |
| `/admin/dashboard` | `PortalDashboard` | ADMIN |
| `/inventory` | `Inventory` | Authenticated |
| `/orders` | `Orders` | Authenticated |
| `/shipments` | `Shipments` | Authenticated |
| `/security` | `SecuritySettings` | Authenticated |

---

## Configuration

### Backend (`logistics_backend/.env`)

| Variable | Description | Default |
|----------|-------------|---------|
| `DB_URL` | JDBC URL | `jdbc:mysql://localhost:3306/logistics` |
| `DB_USERNAME` | Database username | required |
| `DB_PASSWORD` | Database password | required |
| `REDIS_HOST` / `REDIS_PORT` | Redis connection | `localhost` / `6379` |
| `REDIS_PASSWORD` | Redis password | — |
| `SERVER_PORT` | Backend port | `8080` |
| `JWT_SECRET` | Signing secret (min 32 chars) | required |
| `JWT_EXPIRATION_MS` | Access token TTL | `86400000` |
| `CORS_ALLOWED_ORIGINS` | Comma-separated CORS origins | `http://localhost:5173` |
| `OSRM_BASE_URL` | OSRM routing provider | `https://router.project-osrm.org` |
| `LOGISTICS_DEFAULT_AVERAGE_SPEED_KMH` | Default routing speed | `60` |

Profiles: `dev` (H2, `ddl-auto=create-drop`, SQL logging), `test` (H2/Testcontainers), `prod` (MySQL, `ddl-auto=validate`).

### Frontend (`logistics__frontend/.env`)

| Variable | Description | Default |
|----------|-------------|---------|
| `VITE_API_BASE_URL` | Backend API base URL | `http://localhost:8080` |

---

## Local Development

### Prerequisites
- JDK 21 and Maven 3.9+ (or `./mvnw`)
- Node.js 20+ and npm
- Docker & Docker Compose (optional, for containerized services)

### Backend (Dev profile — H2 in-memory)

```bash
cd logistics_backend
cp .env.example .env
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Backend API: `http://localhost:8080`  
Swagger UI: `http://localhost:8080/swagger-ui.html`  
Actuator: `http://localhost:8080/actuator/health`, `/actuator/prometheus`

### Frontend (Dev server)

```bash
cd logistics__frontend
cp .env.example .env
npm ci
npm run dev
```

Frontend dev server: `http://localhost:5173`

### Running Tests

**Backend:**
```bash
cd logistics_backend
./mvnw test
```

**Frontend:**
```bash
cd logistics__frontend
npm test        # Vitest (39 tests)
npm run build   # Vite production build
```

---

## Production Stack (Docker Compose)

Configure all required secrets in `.env` (see `logistics_backend/.env.example`), then:

```bash
docker compose up -d --build
```

Services: MySQL 8 (TLS), Redis 7 (TLS), Backend (TLS), Frontend (nginx, TLS), Prometheus, Grafana, Loki, Promtail, Tempo.

Include `--profile observability` for the full observability stack.

### Ports
| Service | Port |
|---------|------|
| Frontend (HTTPS) | 443 |
| Backend API (HTTPS) | 8080 |
| Backend Actuator / Prometheus | 9090 |
| MySQL | 3306 |
| Redis | 6379 |
| Grafana | 3000 |

---

## Key Design Decisions

- **Stateless backend**: JWT access tokens + HttpOnly refresh cookies; no server-side sessions.
- **Tenant-scoped data**: all domain queries are filtered by organization ID (`TenantContext`).
- **Flyway owns schema**: Hibernate uses `ddl-auto=validate` in production; Flyway migrations are the source of truth.
- **Circuit breaker**: OSRM routing calls are wrapped in Resilience4j with a straight-line fallback.
- **Deterministic Monte Carlo**: ETA simulations use a seeded `Random` so results are reproducible for a given seed.
- **Structured logging**: JSON (Logstash) output with correlation IDs (`X-Correlation-ID`) propagated through the request lifecycle.
- **No secrets in source**: all credentials come from environment variables; `.env.example` is checked in, `.env` is not.

---

## Documentation

- [Access & Provisioning](docs/ACCESS_AND_PROVISIONING.md) — role matrix, MFA, password policy, provisioning API
- [Production Runbook](docs/RUNBOOK.md) — ports, lifecycle operations, JWT rotation, backups, SLOs
- [Incident Recovery](docs/INCIDENT_RECOVERY.md) — alert playbooks and RCA template

---

## Security, Auditability & Multi-Portal Engineering Decisions

### Core Security & Operational Integrity Principles
- **MFA Enforcement (TOTP Second Factor):** Protects fleet dispatches and warehouse reservations against compromised passwords by enforcing TOTP enrollment and verification for privileged `ADMIN` and `OPERATOR` accounts prior to accessing mutation workflows.
- **Immutable Operational Logs (`OperationalAuditHistory`):** Records every inventory adjustment, order reservation, shipment dispatch, Proof-of-Delivery (POD) completion, and Return-to-Origin (RTO) reconciliation in an append-only ledger so stock reductions and dispatch edits cannot be silently altered or erased.
- **Tamper-Evident Audit Trails:** Protects operational and security audit entries with HMAC/SHA-256 verification, actor attribution (`actorEmail`, `actorRole`), client IP resolution, and request correlation IDs, supporting handoff accountability across shippers, hubs, and external delivery partners.
- **Role-Scoped & Multi-Tenant Access Control (`RBAC` + `BOLA/IDOR` Isolation):** Enforces organization (`organizationId`) and ownership (`ownerUserId`) boundaries across REST controllers, JPA queries, and STOMP WebSocket subscriptions for `ADMIN`, `OPERATOR`, `CUSTOMER`, and unauthenticated `PUBLIC_RECEIVER` tracking views.
- **Verified Manifest & Dispatch State Machine:** Ties every cargo reservation, vehicle assignment, and partner handoff to an authenticated actor and JPA `@Version` optimistic lock, enforcing controlled transitions (`PENDING` → `IN_TRANSIT` / `OUT_FOR_DELIVERY` → `DELIVERED` via customer receipt confirmation or Operator POD, alongside pre-dispatch cancellation and post-dispatch `RTO_REQUESTED` → `RTO_COMPLETED` stock reconciliation).

### Authentication, OAuth2 & Session Engineering Decisions
- **Hybrid Stateless Access + Rotating Refresh Tokens:** Uses short-lived in-memory `HS256` access JWTs (15-minute TTL, `kid` key rotation, and `jti` + `tokenVersion` revocation) paired with SHA-256 hashed `HttpOnly`, `SameSite=Strict` refresh cookies featuring token-family reuse detection.
- **Hardened Google OAuth2 (`CUSTOMER` Scoped):** Enforces `email_verified == true`, blocks auto-linking of privileged `ADMIN`/`OPERATOR` accounts to prevent MFA/password bypass, eliminates raw JWTs from redirect query strings via `HttpOnly` refresh/exchange flows, and persists OAuth2 authorization requests in Redis using safe JSON serialization.
- **Named Privileged Provisioning:** Eliminates shared static production credentials; `ADMIN` users provision named `OPERATOR` accounts with forced initial password rotation (`mustChangePassword = true`) and mandatory TOTP MFA enrollment.

### Multi-Portal & Receiver Tracking Architecture
- **Admin Portal (`ADMIN`):** Organization-scoped master data onboarding (Hub Locations, Fleet Trucks, and Delivery Partners via form or bulk JSON/CSV import), named operator provisioning, executive telemetry, and immutable security/operational audit logs.
- **Operator Portal (`OPERATOR`):** Organization-scoped SKU inventory ledger management, live order fulfillment, fleet and partner shipment dispatch, POD completion, and RTO warehouse reconciliation.
- **Customer Portal (`CUSTOMER`) & Public Receiver Tracking (`/track/:trackingToken`):** Live STOMP-synchronized catalog ordering, customer-isolated order telemetry and shipment history, structured cancellation/RTO requests, post-dispatch delivery confirmation, and zero-PII public waybill tracking backed by 128-bit UUID tracking tokens.

---

## License

Internal use only.