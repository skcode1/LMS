# Migration Guide

This document describes all hardcoded/static values removed, required environment variables, and how to run the stack locally.

## Removed Hardcoded / Static Values

### Backend (`logistics_backend`)
| Location | Before | After |
|---|---|---|
| `application.properties` (test) | `spring.datasource.password=2004` (hardcoded secret) | Removed; `DB_PASSWORD` from env, never committed |
| `application.properties` | `spring.h2.console.enabled=true`, `web-allow-others=true` | Disabled outside dev profile |
| `application.properties` | `spring.jpa.hibernate.ddl-auto=create-drop` (wipes data) | `validate` in prod; `create-drop` only in dev |
| `application.properties` | `spring.jpa.show-sql=true` | `false` in prod; `true` only in dev |
| All `@Entity`/`@Repository` classes | Empty stubs (`public class X { }`) | Fully mapped JPA entities + Spring Data repositories |
| `WebSocketConfig`, `RedisConfig`, `DatabaseConfig` | Empty classes | STOMP WebSocket config, Redis Streams telemetry, Flyway |
| Controllers | Returned hardcoded strings ("service is up") | Real REST APIs backed by DB |
| `TrackingService`, `OrderService` | Empty stubs | Real services with validation & pagination |
| `server.port=8080` | Hardcoded | `SERVER_PORT` env var |
| `spring.datasource.url` | Hardcoded H2 URL | `DB_URL` env var (MySQL prod / H2 test) |

### Frontend (`logistics__frontend`)
| Location | Before | After |
|---|---|---|
| `login.jsx` | `validEmail="ad@sk"`, `validPassword="1234"` | Real `POST /api/auth/login` with JWT |
| `App.jsx` | `localStorage.getItem('virex_auth') === 'true'` | JWT token in `localStorage` with expiry + `AuthContext` |
| `inventory.jsx` | `professionalInventory` static 18-item array (commented "STATIC DATA") | `GET /api/inventory` backed by DB |
| `orders.jsx` | `localStorage` + 2 hardcoded seed orders | `GET/POST/PATCH/DELETE /api/orders` backed by DB |
| `shipment.jsx` | Hardcoded `cityDatabase` coordinate table | `GET /api/locations/all` from DB |
| `shipment.jsx` | Fallback coords `[13.08, 80.27]`, `[19.07, 72.87]` | Backend-resolved location coordinates |
| `shipment.jsx` | `averageSpeedKmh = 60` hardcoded | Configurable via `LOGISTICS_DEFAULT_AVERAGE_SPEED_KMH` |
| `shipment.jsx` | 4x `fetch('http://localhost:8080/api/shipments...')` | Single API client with `VITE_API_BASE_URL` |
| `dashboard.jsx` | Hardcoded KPIs ("1,284", "85.2k", "12ms", "3") | `GET /api/dashboard/kpis` computed from DB |
| `dashboard.jsx` | Static event feed | `GET /api/dashboard/events` from telemetry table |
| `dashboard.jsx` | Hardcoded Monte Carlo bar chart | `POST /api/eta/simulate` Monte Carlo engine |
| `routingengine.jsx` | Direct call to public OSRM demo server | Backend `/api/routes` with circuit breaker |

## Required Environment Variables

### Backend (`logistics_backend/.env`)
Copy `.env.example` to `.env` and fill in real values. Never commit `.env`.

| Variable | Default | Description |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/logistics` | MySQL JDBC URL |
| `DB_USERNAME` | (required) | MySQL username |
| `DB_PASSWORD` | (required) | MySQL password |
| `REDIS_HOST` | `redis` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `SERVER_PORT` | `8080` | Backend port |
| `JWT_SECRET` | (required, min 32 chars) | JWT signing secret |
| `JWT_EXPIRATION_MS` | `86400000` | Token expiry (ms) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated allowed CORS origins |
| `OSRM_BASE_URL` | `https://router.project-osrm.org` | OSRM routing base URL |
| `LOGISTICS_DEFAULT_AVERAGE_SPEED_KMH` | `60` | Default heavy-vehicle speed |

### Frontend (`logistics__frontend/.env`)
Copy `.env.example` to `.env`.

| Variable | Default | Description |
|---|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8080` | Backend API base URL |

## Profiles

- `dev` (default): H2 in-memory, `ddl-auto=create-drop`, `show-sql=true`, H2 console enabled.
- `test`: Testcontainers MySQL (via JDBC `tc:` URL) + Redis; Flyway enabled; `ddl-auto=none`.
- `prod`: MySQL, `ddl-auto=validate`, `show-sql=false`, H2 console disabled, health details hidden.

Run with a profile: `java -jar -Dspring.profiles.active=prod app.jar` or set `SPRING_PROFILES_ACTIVE`.

## Commands

### Backend
```bash
cd logistics_backend
# Local dev (H2)
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
# Or package and run
./mvnw -B package -DskipTests
java -jar target/*.jar
# Tests (Testcontainers MySQL + Redis must be running or use tc: JDBC shim)
./mvnw -B verify -Dspring.profiles.active=test
# Tests with coverage (JaCoCo threshold 60%)
./mvnw -B verify
```

### Frontend
```bash
cd logistics__frontend
cp .env.example .env   # edit VITE_API_BASE_URL if needed
npm ci
npm run dev            # Vite dev server on :5173
npm run build          # Production build
npm test               # Vitest (headless jsdom)
```

### Full Stack (Docker Compose)
```bash
cp logistics_backend/.env.example logistics_backend/.env   # fill secrets
cp logistics__frontend/.env.example logistics__frontend/.env
docker compose up --build
# Backend: http://localhost:8080
# Frontend: http://localhost:5173 (via nginx on :80 when using compose)
# API docs: http://localhost:8080/v3/api-docs / swagger-ui
```

### CI
GitHub Actions (`.github/workflows/ci.yml`) runs on push/PR to `main`:
1. Starts MySQL 8 + Redis 7 service containers
2. Runs backend `mvn verify` with JaCoCo coverage gate (60%)
3. Runs frontend `npm test` (Vitest)
4. Builds backend and frontend Docker images

## API Contract (OpenAPI)

- Docs: `GET /v3/api-docs`, Swagger UI at `/swagger-ui.html`
- Auth: `POST /api/auth/login`, `POST /api/auth/register` (JWT Bearer)
- Shipments: `GET/POST /api/shipments`, `GET/PATCH/DELETE /api/shipments/{id}`
- Orders: `GET/POST /api/orders`, `GET/PATCH/DELETE /api/orders/{id}`
- Inventory: `GET/POST /api/inventory`, `GET/PATCH/DELETE /api/inventory/{id}`
- Locations: `GET /api/locations?city=X`, `GET /api/locations/all`
- Routes: `GET /api/routes?sourceLng&sourceLat&destLng&destLat`
- ETA: `POST /api/eta/simulate` (Monte Carlo)
- Telemetry: `POST /api/telemetry`, WebSocket STOMP `/telemetry` -> `/topic/telemetry`
- Dashboard: `GET /api/dashboard/kpis`, `GET /api/dashboard/events`
- Actuator: `/actuator/health`, `/actuator/prometheus`

## Design Tradeoffs

1. **Flyway + Hibernate `validate`**: Flyway owns schema migrations; Hibernate only validates (`ddl-auto=validate` in prod). Prevents accidental schema drift in production.
2. **BCrypt + JWT (stateless)**: Passwords hashed with BCrypt; JWTs signed with HS256. Stateless auth scales horizontally; tokens carry role claims for RBAC.
3. **Resilience4j circuit breaker on OSRM**: Calls to the routing provider are bounded by timeouts/retries and open a circuit on repeated failure, falling back to a straight-line route.
4. **Redis Streams + STOMP WebSocket**: Telemetry is ingested into a Redis stream (`logistics:telemetry`), consumed by an async listener, and fanned out to browser clients over WebSocket for live updates.
5. **Monte Carlo with seeded RNG**: ETA simulation uses `java.util.Random` seeded per request for deterministic, repeatable results in tests.
6. **No axios**: Frontend uses a lightweight `fetch`-based client to avoid an extra dependency; auth tokens are injected automatically and 401s clear the token and redirect to login.
