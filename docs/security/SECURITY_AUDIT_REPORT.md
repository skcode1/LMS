# VIREX LOGI — Full-Stack Enterprise Security Audit Report

**Audit Date:** 2026-12-13  
**Scope:** `logistics_backend` (Spring Boot 3.2.5, Spring Security 6.1.6, MySQL 8.0 / H2, Redis 7, STOMP/WebSocket) and `logistics__frontend` (React 19, Vite, Nginx)  
**Assessment Mode:** Read-Only Static & Architectural Security Audit (OWASP Top 10:2021, OWASP API Security Top 10:2023, OWASP ASVS v4.0.3)

---

## 1. Executive Summary & Risk Scorecard

The `VIREX LOGI` platform implements strong baseline cryptographic and transport controls—including short-lived `HS256` access JWTs with `kid` key rotation, SHA-256 hashed `HttpOnly` refresh cookies with family reuse detection, `tokenVersion` + `jti` revocation (fail-closed in production), AES-256-GCM TOTP MFA encryption, strict `ClientIpResolver` proxy validation, fail-fast `ProductionConfigurationValidator` startup checks, parameterized JPQL queries, optimistic `@Version` locking, and in-memory frontend token storage with `purgeLegacyStorage()`.

However, the audit identified **three critical architectural vulnerabilities** and multiple high/medium-severity gaps across secret hygiene, cross-customer/cross-agency access control (BOLA/IDOR), OAuth2 account linking and token delivery, WebSocket tenant isolation, and privileged account governance that **block enterprise multi-tenant production readiness** until remediated.

> [!NOTE]
> **Database & Dependency Clarification:** While PostgreSQL (`org.postgresql:postgresql`) is listed as a runtime dependency in `logistics_backend/pom.xml`, the active relational persistence stack is **MySQL 8.0** in production/CI (`application-prod.yml`, `docker-compose.yml`, `.github/workflows/ci.yml`) and **H2** in `dev`/`test`. Similarly, `bucket4j-core` and `bucket4j-redis` are declared in `pom.xml` (`8.3.0`), but rate limiting is implemented via custom Redis + in-memory sliding windows (`ApiRateLimitService`, `LoginProtectionService`). `SessionConfig` (`VIREX_SID`) is gated by `spring.session.store-type=redis` and is inactive under the default `STATELESS` JWT architecture.

### Risk Scorecard

| Severity | Count | Finding IDs |
| :--- | :---: | :--- |
| **CRITICAL** | 3 | `AUD-01`, `AUD-02`, `AUD-03` |
| **HIGH** | 7 | `AUD-04`, `AUD-05`, `AUD-06`, `AUD-07`, `AUD-08`, `AUD-09`, `AUD-10` |
| **MEDIUM** | 8 | `AUD-11`, `AUD-12`, `AUD-13`, `AUD-14`, `AUD-15`, `AUD-16`, `AUD-17`, `AUD-18` |
| **LOW** | 2 | `AUD-19`, `AUD-20` |
| **INFORMATIONAL** | 2 | `AUD-21`, `AUD-22` |
| **Total** | **22** | — |

---

## 2. Detailed Findings Summary Table

| ID | Severity | OWASP / ASVS Category | Affected Component(s) | Summary |
| :--- | :--- | :--- | :--- | :--- |
| `AUD-01` | CRITICAL | A02 / A05 · ASVS V14.3 | `logistics_backend/.env`, `application.yml` | `.env` with default credentials/OAuth client ID is tracked in Git and auto-imported |
| `AUD-02` | CRITICAL | API1:2023 (BOLA) · ASVS V4.1 | `OrderController`, `ShipmentController`, `VehicleController`, `InventoryController` | Any `CUSTOMER` can read all orders, shipments, stock, locations, KPIs, and driver PII in `DEFAULT` org |
| `AUD-03` | CRITICAL | A07 · ASVS V2.1 / V2.8 | `CustomOidcUserService`, `OAuth2SuccessHandler` | Google OAuth2 silently auto-links `ADMIN`/`OPERATOR` accounts and bypasses MFA, lockout, and password expiry |
| `AUD-04` | HIGH | A07 · RFC 9700 · ASVS V3.5 | `OAuth2SuccessHandler`, `OAuthCallback.jsx` | Raw access JWT delivered in URL query parameter (`?token=...`); fallback role read from URL |
| `AUD-05` | HIGH | API1:2023 · ASVS V4.1 / V13.1 | `TelemetryPublisher`, `TelemetryConsumer`, `StompSecurityChannelInterceptor`, `RedisWebSocketBridge` | Global Redis stream & STOMP topics leak real-time telemetry and shipments across tenants and to `CUSTOMER` |
| `AUD-06` | HIGH | A07 · ASVS V2.1 / V2.8 | `DataSeeder`, `AuthController`, `SecurityConfig` | Seeded `ADMIN`/`OPERATOR` accounts skip `mustChangePassword` and have no mandatory MFA enforcement |
| `AUD-07` | HIGH | A01 / A04 · ASVS V4.1 | `V1`, `V7`, `V8` SQL migrations, `AdminUserController` | Global `UNIQUE` constraints collide across agencies; `DEFAULT` admin can provision users in other orgs |
| `AUD-08` | HIGH | A01 / A05 · ASVS V4.1 / V14.4 | `App.jsx`, `navbar.jsx`, `orders.jsx`, `inventory.jsx`, `shipment.jsx`, `nginx.conf` | Un-gated shared React routes/UI buttons for `CUSTOMER`; Nginx lacks `/oauth2/` and `/login/oauth2/` proxy |
| `AUD-09` | HIGH | A08 (CWE-502) / API4:2023 | `RedisOAuth2AuthorizationRequestRepository`, `ApiRateLimitFilter` | Java native `SerializationUtils` deserializes Redis state; `/oauth2/**` routes are unthrottled |
| `AUD-10` | HIGH | A05 · ASVS V14.2 / V14.4 | `docker-compose.yml`, `nginx.conf`, `index.html`, `shipment.jsx` | Compose omits OAuth env vars required by `prod` validator; Nginx CSP blocks Google Fonts & OSM tiles |
| `AUD-11` | MEDIUM | A07 · ASVS V2.1 | `AuthController`, `GlobalExceptionHandler`, `LoginProtectionService` | User enumeration via `"Email already registered"` (`400`) and pre-auth `423 Locked` |
| `AUD-12` | MEDIUM | A04 / A07 · ASVS V3.3 | `RefreshTokenService` | Non-locked `loadToken` lookup allows concurrent refresh race before reuse detection triggers |
| `AUD-13` | MEDIUM | A07 · ASVS V3.5 | `JwtUtil`, `JwtAuthenticationFilter` | JWTs omit `iss`/`aud` claims; `jti` revocation check is skipped if `jti` is null |
| `AUD-14` | MEDIUM | A05 / API4:2023 · ASVS V14.2 | `ApiRateLimitService`, `LoginProtectionService`, `docker-compose.yml`, `ProductionConfigurationValidator` | Unbounded in-memory rate-limit fallbacks; `0.0.0.0:9090` exposes Prometheus; WS origins unchecked |
| `AUD-15` | MEDIUM | API1 / API3 · ASVS V4.2 | `TrackingController`, `LandingHome.jsx`, `V1`–`V8` schemas, DTOs | No public receiver tracking workflow; sequential `BIGINT` IDs; driver PII bundled in operational DTOs |
| `AUD-16` | MEDIUM | A09 / A03 · ASVS V7.2 | `OperationalAuditHistory`, `CorrelationIdFilter`, `AdminAuditController`, `User` | No audit hash-chain or IP capture; untrusted `X-Correlation-ID`; entities returned directly without `@JsonIgnore` on `User` |
| `AUD-17` | MEDIUM | A01 / A07 · ASVS V4.2 | `AuthController` | `passesCsrfAndOriginCheck` allows absent `Origin`/`Referer`; OAuth-only users (`password == null`) locked out of `changePassword`/`disableMfa` |
| `AUD-18` | MEDIUM | A05 / A03 · ASVS V5.1 / V14.3 | `MfaService`, `AdminMasterDataController`, repositories | Legacy `"default-mfa-encryption-key-material"` fallback; missing `@Valid` on list imports; unescaped `LIKE` wildcards |
| `AUD-19` | LOW | A02 / A07 · ASVS V2.4 | `SecurityConfig`, `OAuth2SuccessHandler` | BCrypt cost factor 10 (default); defensive fallback in `OAuth2SuccessHandler` omits `emailVerified`/`enabled` checks |
| `AUD-20` | LOW | A05 / A07 | `ErrorBoundary.jsx`, `stompClient.js`, `login.jsx` | Unused `ErrorBoundary`; STOMP auth errors skip `notifyAuthExpired()`; login UI exposes `"admin@virex.com"` hint & pre-auth badge |
| `AUD-21` | INFO | A05 / A06 | `pom.xml`, `SessionConfig`, `V3` migration | Unused `bucket4j` & `postgresql` dependencies; dormant `VIREX_SID` `SessionConfig`; superseded `idempotency_keys` table |
| `AUD-22` | INFO | A05 · ASVS V14.4 | `SecurityConfig`, `nginx.conf` | CSP permits `style-src 'unsafe-inline'` and `ws:`; HSTS relies on Nginx proxy in container deployments |

---

## 3. Detailed Technical Findings

### Critical Findings

#### AUD-01: Committed `.env` File Tracked in Git with Default Credentials
- **Severity:** CRITICAL  
- **OWASP / ASVS:** OWASP A02:2021 (Cryptographic Failures), A05:2021 (Security Misconfiguration) · ASVS V14.3.3  
- **Affected Files & Lines:**
  - `logistics_backend/.env` (lines 1–82, confirmed tracked via `git ls-files`)
  - `logistics_backend/src/main/resources/application.yml` (line 3)
  - `logistics_backend/.gitignore` (lines 3–5) & root `.gitignore` (lines 15–20)
- **Technical Root Cause:** Although `.env` is listed in both `.gitignore` files, `logistics_backend/.env` was already committed into the Git index (verified in commits `c982a53`, `cccd88f`, `0527a39`) and remains tracked. It contains `DB_PASSWORD=changeme`, `JWT_SECRET=replace-with-a-strong-secret-at-least-32-chars`, `SEED_ADMIN_PASSWORD=admin123`, `SEED_OPERATOR_PASSWORD=operator123`, `JWT_COOKIE_SECURE=false`, `JWT_COOKIE_SAME_SITE=Lax`, and `GOOGLE_CLIENT_ID`. `application.yml` line 3 imports `.env` automatically on startup (`spring.config.import: optional:file:.env[.properties],optional:file:logistics_backend/.env[.properties]`).
- **Exploit Scenario:** Any developer or build artifact cloned from the repository gains the seed credentials and default signing string; any local/staging run starting without environment overrides inherits weak passwords and `JWT_COOKIE_SECURE=false`. If a developer pastes their real `GOOGLE_CLIENT_SECRET` into `logistics_backend/.env` and runs `git commit -a`, the live secret is committed immediately because the path is tracked.
- **Recommended Remediation:**
  1. Remove `logistics_backend/.env` from Git tracking (`git rm --cached logistics_backend/.env`) and purge sensitive commits from Git history if pushed to a shared remote.
  2. Rotate all credentials previously stored in `.env`.
  3. Restrict `spring.config.import` of `.env` to `application-dev.yml` (or keep `.env` purely external to the repo).

#### AUD-02: Broken Object-Level Authorization (BOLA/IDOR) Across Customer-Accessible Operational Endpoints
- **Severity:** CRITICAL  
- **OWASP / ASVS:** OWASP API1:2023 (Broken Object Level Authorization) · A01:2021 (Broken Access Control) · ASVS V4.1.3 / V4.2.1  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/controller/OrderController.java` (lines 37–75)
  - `logistics_backend/src/main/java/com/example/demo/service/OrderService.java` (lines 80–118, 129–132)
  - `logistics_backend/src/main/java/com/example/demo/controller/ShipmentController.java` (lines 42–89)
  - `logistics_backend/src/main/java/com/example/demo/service/ShipmentService.java` (lines 86–124)
  - `logistics_backend/src/main/java/com/example/demo/controller/VehicleController.java` (lines 27–51)
  - `logistics_backend/src/main/java/com/example/demo/controller/InventoryController.java` (lines 36–79)
  - `logistics_backend/src/main/java/com/example/demo/controller/LocationController.java` (lines 30–49)
  - `logistics_backend/src/main/java/com/example/demo/controller/DashboardController.java` (lines 59–71, 106–123)
  - `logistics_backend/src/main/java/com/example/demo/controller/EtaController.java` (lines 27–32)
- **Technical Root Cause:** Although `Order` defines `ownerUserId` (`Order.java` lines 36–37, populated at `OrderService.java` lines 129–132), `OrderRepository` has zero queries filtering by `ownerUserId`, and `OrderService.findAll`, `search`, `findById`, and `findByStatus` filter solely by `organizationId`. `Shipment` lacks an `owner_user_id` column altogether. All read endpoints above are guarded with `@PreAuthorize("isAuthenticated()")`. Because public signup (`AuthController.register` lines 284–286) and Google OAuth2 signup (`CustomOidcUserService` lines 114–115) create `Role.CUSTOMER` accounts in `organizationId = "DEFAULT"`, every self-registered user shares `DEFAULT` org access.
- **Exploit Scenario:** Any external attacker can register a `CUSTOMER` account via `POST /api/auth/register` or Sign in with Google, obtain a valid JWT, and call `GET /api/orders`, `GET /api/orders/{id}`, `GET /api/shipments`, `GET /api/shipments/{id}`, `GET /api/vehicles`, `GET /api/inventory`, and `GET /api/dashboard/events` to harvest all customer names, delivery addresses, warehouse inventory quantities/pricing, and driver names/phone numbers (`VehicleDto.phone`) across the `DEFAULT` organization.
- **Recommended Remediation:**
  1. Restrict `InventoryController`, `VehicleController`, `LocationController`, `DashboardController`, and `EtaController` reads strictly to `hasAnyRole('ADMIN', 'OPERATOR')`.
  2. Add `owner_user_id` (and/or `customer_email`) to `orders` and `shipments` and enforce ownership filtering in `OrderService` and `ShipmentService` whenever the caller has `Role.CUSTOMER` (`findByOrganizationIdAndOwnerUserId`, `findByIdAndOrganizationIdAndOwnerUserId`).
  3. Separate customer-facing DTOs (`CustomerOrderSummaryDto`, `CustomerShipmentStatusDto`) that omit driver phone numbers, vehicle internal codes, and operator telemetry.

#### AUD-03: Silent Google OAuth2 Account Auto-Linking Bypasses Local MFA, Lockout, and Password Governance on Privileged Accounts
- **Severity:** CRITICAL  
- **OWASP / ASVS:** OWASP A07:2021 (Identification and Authentication Failures) · ASVS V2.1 / V2.8  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/security/CustomOidcUserService.java` (lines 67–135)
  - `logistics_backend/src/main/java/com/example/demo/security/OAuth2SuccessHandler.java` (lines 65–142)
- **Technical Root Cause:** When a Google login presents a verified email matching an existing local account, `CustomOidcUserService.createOrLinkOAuthAccount` (lines 95–109) unconditionally sets `googleId` and persists the link regardless of `user.getRole()` (`ADMIN`, `OPERATOR`, or `CUSTOMER`) and without requiring local password verification or MFA proof. Furthermore, `assertAccountActive` (lines 128–135) checks `user.isEnabled()` only (ignoring `user.getLockedUntil()`), and `OAuth2SuccessHandler.onAuthenticationSuccess` (lines 97–114) issues a full access JWT and refresh cookie without enforcing `user.isMfaEnabled()` or 90-day `isPasswordExpired(user)` (unlike `AuthController.login` lines 183–193).
- **Exploit Scenario:** An attacker who compromises a corporate Gmail/Google Workspace account matching an `ADMIN` or `OPERATOR` email—or exploits a disabled lockout state—signs in via `/oauth2/authorization/google` and gains immediate full `ADMIN`/`OPERATOR` access while bypassing local password checks, TOTP MFA, account lockout, and forced password rotation.
- **Recommended Remediation:**
  1. Restrict automatic Google OAuth2 login/registration strictly to `Role.CUSTOMER` (reject `ADMIN` and `OPERATOR` accounts in `CustomOidcUserService` and `OAuth2SuccessHandler` unless explicitly enrolled in a corporate SSO policy with verified domain + MFA step-up).
  2. Enforce `user.getLockedUntil()` in `CustomOidcUserService.assertAccountActive`.
  3. Require MFA challenge issuance (`mfa_challenge`) in `OAuth2SuccessHandler` whenever `user.isMfaEnabled()` is true, instead of issuing an immediate session token.

---

### High Findings

#### AUD-04: Raw Access JWT Passed in OAuth2 Redirect Query String
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A07:2021 · OAuth 2.0 Security Best Current Practice (RFC 9700) · ASVS V3.5.3  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/security/OAuth2SuccessHandler.java` (lines 131–141)
  - `logistics__frontend/src/components/OAuthCallback.jsx` (lines 27–32, 50–78)
- **Technical Root Cause:** `OAuth2SuccessHandler` redirects the browser to `${app.frontend.url}/oauth/callback?token=<JWT>&email=...&role=...&provider=google`. Although `OAuthCallback.jsx` clears `window.location.search` via `history.replaceState` on mount (line 32), the raw bearer token and user PII are recorded in browser navigation history, CDN/reverse-proxy access logs, and potential `Referer` leaks before JavaScript executes. Additionally, if `/api/auth/me` throws an error (`OAuthCallback.jsx` lines 73–78), navigation falls back to `params.get('role')`.
- **Exploit Scenario:** Any third-party script, shared workstation browser history entry, or reverse-proxy log captures a valid 15-minute access JWT.
- **Recommended Remediation:** Stop placing `token` in the redirect URL. Deliver only the `HttpOnly` refresh cookie (or an opaque short-lived single-use exchange code) on redirect to `/oauth/callback`, and have `OAuthCallback.jsx` immediately hydrate the in-memory access token via `POST /api/auth/refresh` (with `X-Requested-With: XMLHttpRequest` + `credentials: 'include'`) and `/api/auth/me`.

#### AUD-05: Unscoped Global WebSocket Topics & Redis Telemetry Streams Leak Multi-Agency & Operational Data
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP API1:2023 · A01:2021 · ASVS V4.1 / V13.1  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/telemetry/TelemetryPublisher.java` (lines 17, 27–35)
  - `logistics_backend/src/main/java/com/example/demo/telemetry/TelemetryConsumer.java` (lines 73–78)
  - `logistics_backend/src/main/java/com/example/demo/controller/WebSocketStompController.java` (lines 36–51)
  - `logistics_backend/src/main/java/com/example/demo/websocket/RedisWebSocketBridge.java` (lines 126–135, 173–183)
  - `logistics_backend/src/main/java/com/example/demo/security/StompSecurityChannelInterceptor.java` (lines 130–157)
- **Technical Root Cause:** Telemetry events publish into a single global Redis stream (`"logistics:telemetry"`) and broadcast to global STOMP topics (`/topic/telemetry`, `/topic/shipments`, `/topic/shipments/*`) without `organizationId` scoping. `StompSecurityChannelInterceptor.authorizeSubscribe` (lines 150–154) allows **any authenticated user** (including `CUSTOMER` and users from Agency B) to subscribe to those topics. Furthermore, `authorizeSubscribe` checks only `SESSION_JWT_EXP_ATTR` and does not re-verify `TokenRevocationService` or `tokenVersion` on active WebSocket sessions.
- **Exploit Scenario:** A `CUSTOMER` or competing tenant (`Agency B`) connects to `/ws` with a valid JWT and subscribes to `/topic/telemetry` or `/topic/shipments`, receiving real-time operational events and shipment broadcasts from all organizations.
- **Recommended Remediation:**
  1. Partition Redis stream keys and STOMP topics by tenant (`/topic/org/{orgId}/telemetry`, `/topic/org/{orgId}/shipments`) and require matching `organizationId` + `ADMIN`/`OPERATOR` roles in `StompSecurityChannelInterceptor.authorizeSubscribe`.
  2. Restrict `CUSTOMER` subscriptions exclusively to `/user/queue/**` (or ownership-verified `/topic/org/{orgId}/shipments/{shipmentId}` validated via `ShipmentService`).
  3. Periodically or on `SUBSCRIBE`/`SEND` re-validate `TokenRevocationService.isRevoked(jti)` and `tokenVersion`.

#### AUD-06: Privileged Bootstrap Credential Engineering Gaps (No Forced Password Rotation or Mandatory MFA)
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A07:2021 · ASVS V2.1 / V2.8 / V7.1  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/config/DataSeeder.java` (lines 91–110)
  - `logistics_backend/src/main/java/com/example/demo/controller/AuthController.java` (lines 183–197)
  - `logistics_backend/src/main/java/com/example/demo/controller/AdminUserController.java` (lines 124, 149)
- **Technical Root Cause:** Unlike `AdminUserController.provisionUser` (which enforces `PasswordPolicyValidator` and sets `mustChangePassword = true` at line 124), `DataSeeder.seedUserIfConfigured` (lines 97–108) only logs a warning on non-compliant seed passwords and leaves `mustChangePassword = false`. Additionally, no backend rule requires `mfaEnabled == true` for `ADMIN` or `OPERATOR` access (`AuthController.login` issues full tokens when `user.isMfaEnabled()` is false).
- **Exploit Scenario:** Seeded `ADMIN`/`OPERATOR` accounts initialized from shared deployment variables remain usable indefinitely without personal rotation or TOTP second factor, and if shared across personnel, `OperationalAuditHistory.actorEmail` cannot attribute actions to an individual operator.
- **Recommended Remediation:**
  1. Set `mustChangePassword = true` on seeded `ADMIN`/`OPERATOR` accounts on initial creation, and fail fast if a `prod` seed password fails `PasswordPolicyValidator`.
  2. Enforce mandatory TOTP MFA enrollment for `ADMIN` and `OPERATOR` roles (`mfa_required` step-up gate restricting non-MFA sessions to `/api/auth/mfa/*`, `/api/auth/me`, `/api/auth/logout*`).
  3. Use bootstrap `ADMIN` solely to provision named individual `ADMIN`/`OPERATOR` accounts (`POST /api/admin/users`) and disable or lock the bootstrap account afterward.

#### AUD-07: Global Database Uniqueness Constraints Conflict with Multi-Tenancy & `DEFAULT` Admin Cross-Org Provisioning
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A01:2021 / A04:2021 · ASVS V4.1  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/resources/db/migration/V1__initial_schema.sql` (lines 14, 26, 39, 58, 70)
  - `logistics_backend/src/main/resources/db/migration/V7__master_data_onboarding_schema.sql` (lines 9, 14, 20)
  - `logistics_backend/src/main/resources/db/migration/V8__enterprise_security_tenants_and_invariants.sql` (lines 14–44)
  - `logistics_backend/src/main/java/com/example/demo/controller/AdminUserController.java` (lines 95–101)
- **Technical Root Cause:** Migration `V8` added `organization_id` to domain tables, but left global `UNIQUE` constraints from `V1` and `V7` on `locations.city` / `locations.code`, `vehicles.vehicle_code` / `registration_number`, `shipments.shipment_code`, `orders.order_reference`, and `inventory_items.sku` / `(sku, warehouse)`. Separately, `AdminUserController.provisionUser` line 99 allows an `ADMIN` in `DEFAULT` to provision `ADMIN` or `OPERATOR` accounts inside *any* other `organizationId` (`!TenantContext.DEFAULT_ORGANIZATION_ID.equals(callerOrg)`).
- **Exploit Scenario:** An operator in Agency B attempting to create a hub (`NYC-DC-01`) or SKU (`SKU-100`) already used by Agency A triggers a database constraint failure (`409 Conflict`), leaking existence of identifiers across tenant boundaries and causing cross-tenant denial of service. Meanwhile, a compromised `DEFAULT` admin can create privileged backdoor admins inside other agencies.
- **Recommended Remediation:**
  1. Replace single-column global `UNIQUE` constraints with composite `(organization_id, ...)` unique indexes in a Flyway migration.
  2. Require strict `callerOrg.equals(targetOrg)` in `AdminUserController.provisionUser` unless an explicit super-admin role/permission is intentionally modeled.

#### AUD-08: Un-Gated Frontend Shared Routes/Controls for `CUSTOMER` & Missing Nginx OAuth2 Proxy Rules
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A01:2021 / A05:2021 · ASVS V4.1 / V14.4  
- **Affected Files & Lines:**
  - `logistics__frontend/src/App.jsx` (lines 80–86)
  - `logistics__frontend/src/components/navbar.jsx` (lines 17–27)
  - `logistics__frontend/src/components/orders.jsx` (lines 241–248, 331–364)
  - `logistics__frontend/src/components/inventory.jsx` (lines 49, 224–232, 466–467)
  - `logistics__frontend/src/components/shipment.jsx` (lines 182, 535–542, 884–917)
  - `logistics__frontend/nginx.conf` (lines 42–87)
- **Technical Root Cause:** `/dashboard`, `/inventory`, `/shipments`, and `/orders` in `App.jsx` use `<ProtectedRoute />` without `allowedRoles`, and `navbar.jsx` renders those navigation tabs to `CUSTOMER` users. `orders.jsx` lacks any role check, and `inventory.jsx`/`shipment.jsx` expose create/edit/delete UI controls to `CUSTOMER`. Separately, `nginx.conf` proxies `/api/`, `/ws`, and `/telemetry`, but omits `location /oauth2/` and `location /login/oauth2/` (present in `vite.config.js` lines 12–19), causing Docker-compose Nginx to fall through to `/index.html` (`try_files` line 43) on Google OAuth2 sign-in when `VITE_API_BASE_URL` is empty.
- **Recommended Remediation:**
  1. Gate `/inventory`, `/shipments`, `/orders`, and mutation controls cleanly by `user.role`, and hide non-customer tabs in `navbar.jsx`.
  2. Add `location /oauth2/` and `location /login/oauth2/` upstream proxy blocks to `logistics__frontend/nginx.conf` (matching `/api/` TLS verification and `X-Forwarded-*` headers).

#### AUD-09: Java Native Deserialization in `RedisOAuth2AuthorizationRequestRepository` & Unthrottled OAuth2 Endpoints
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A08:2021 (CWE-502) · API4:2023 (Unrestricted Resource Consumption)  
- **Affected Files & Lines:**
  - `logistics_backend/src/main/java/com/example/demo/security/RedisOAuth2AuthorizationRequestRepository.java` (lines 28–32, 118–150)
  - `logistics_backend/src/main/java/com/example/demo/security/ApiRateLimitFilter.java` (lines 38–51)
- **Technical Root Cause:** `RedisOAuth2AuthorizationRequestRepository` serializes and deserializes `OAuth2AuthorizationRequest` via Spring's `SerializationUtils` (`ObjectInputStream`), and `ApiRateLimitFilter.shouldNotFilter` skips any non-`/api/` path (including `/oauth2/**` and `/login/oauth2/**`). `LoginProtectionService` does not throttle `/oauth2/**` either.
- **Exploit Scenario:** An attacker flooding `GET /oauth2/authorization/google` generates unlimited state records in Redis (`rl:oauth:authreq:*`) or triggers unbounded fallback map growth during Redis degradation. Additionally, any Redis write access compromises the JVM via Java deserialization gadgets.
- **Recommended Remediation:**
  1. Replace `SerializationUtils` with explicit JSON DTO serialization via Jackson `ObjectMapper` (with no polymorphic default typing).
  2. Apply IP-based sliding-window rate limiting to `/oauth2/**` and `/login/oauth2/**` and bound `fallbackStore` size with LRU/Caffeine eviction.

#### AUD-10: Production `docker-compose.yml` Missing OAuth2 Env Injection & CSP Production Mismatches
- **Severity:** HIGH  
- **OWASP / ASVS:** OWASP A05:2021 · ASVS V14.2 / V14.4  
- **Affected Files & Lines:**
  - `docker-compose.yml` (lines 65–144)
  - `logistics__frontend/nginx.conf` (line 24)
  - `logistics__frontend/index.html` (lines 8–13)
  - `logistics__frontend/src/components/shipment.jsx` (line 670)
- **Technical Root Cause:** `docker-compose.yml` omits `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, and `FRONTEND_URL` in the `backend` environment block, which triggers `ProductionConfigurationValidator.validateGoogleOAuthConfig` startup failure in `prod`. In `nginx.conf`, the strict CSP (`style-src 'self' 'unsafe-inline'`, `img-src 'self' data: blob:`, no `font-src`) blocks Google Fonts (`fonts.googleapis.com` / `fonts.gstatic.com`) in `index.html` and OpenStreetMap map tiles (`https://{s}.tile.openstreetmap.org`) in `shipment.jsx`.
- **Recommended Remediation:**
  1. Wire `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, and `FRONTEND_URL` into `docker-compose.yml` (or make OAuth2 conditionally enabled via an explicit feature flag when intentionally unused in headless/air-gapped `prod` deployments).
  2. Self-host `Inter` / `JetBrains Mono` fonts locally and explicitly allow `https://*.tile.openstreetmap.org` in `img-src` (or proxy map tiles) in `nginx.conf` and `SecurityConfig` CSP.

---

### Medium Findings

#### AUD-11: User Enumeration on Registration (`400`) & Account Lockout (`423`)
- **Affected Files & Lines:** `AuthController.java` (lines 152, 275–277), `GlobalExceptionHandler.java` (lines 61–72, 183–196)
- **Details:** `POST /api/auth/register` checks `userRepository.existsByEmail(normalizedEmail)` (not case-insensitive at the repo level, relying on prior `.toLowerCase()`) and throws `IllegalArgumentException("Email already registered")` (`400 Bad Request`). Similarly, `POST /api/auth/login` checks `loginProtectionService.checkAccountNotLocked` before `authenticationManager.authenticate()`, returning `423 Locked` for locked accounts vs `401` for non-existent emails.
- **Remediation:** Return generic registration failure or email-verification flow; check lockout status only after password verification (or return uniform `401` / generic throttle responses after IP-level rate limiting).

#### AUD-12: Concurrent Refresh Token Rotation Race Condition
- **Affected Files & Lines:** `RefreshTokenService.java` (lines 80–125, 224)
- **Details:** `loadToken(tokenHash)` queries `findByTokenHash` without `@Lock(LockModeType.PESSIMISTIC_WRITE)` or atomic Redis `GETDEL`/Lua script. Concurrent requests with the same refresh token can both pass `existing.isRevoked() == false` before commit.
- **Remediation:** Acquire an atomic Redis lock / `GETDEL` consume check or pessimistic DB lock on the refresh token row during rotation.

#### AUD-13: JWT Missing `iss` / `aud` Claims & Optional `jti` Revocation Check
- **Affected Files & Lines:** `JwtUtil.java` (lines 128–160, 239–249), `JwtAuthenticationFilter.java` (lines 71–75)
- **Details:** Tokens do not include `iss` (issuer) or `aud` (audience) claims, and `JwtAuthenticationFilter` skips `tokenRevocationService.isRevoked(jti)` when `jti == null`.
- **Remediation:** Embed and strictly validate `iss` (`"virex-logi"`), `aud`, and reject any token missing a non-blank `jti`.

#### AUD-14: Unbounded Rate-Limit Fallbacks, Management Port Access on Docker Network & Unvalidated `WS_ALLOWED_ORIGINS`
- **Affected Files & Lines:** `ApiRateLimitService.java` (lines 29, 62–92), `LoginProtectionService.java` (lines 36, 223–251), `docker-compose.yml` (line 87), `SecurityConfig.java` (line 480), `ProductionConfigurationValidator.java` (lines 391–422)
- **Details:** In-memory `ConcurrentHashMap` fallback windows in `ApiRateLimitService` and `LoginProtectionService` have no size bound/eviction on idle keys; `docker-compose.yml` sets `MANAGEMENT_ADDRESS: 0.0.0.0` without `app.security.prometheus-scrape-token`, allowing unauthenticated scrape from any RFC1918 container (`isSiteLocalAddress()`); `ProductionConfigurationValidator` does not validate `app.websocket.allowed-origins` if `WS_ALLOWED_ORIGINS` is set separately from `CORS_ALLOWED_ORIGINS`.
- **Remediation:** Bind fallback maps with bounded Caffeine caches, configure `app.security.prometheus-scrape-token` in production, and apply `validateCorsOrigins` rules to `app.websocket.allowed-origins`.

#### AUD-15: Missing Public Receiver-End Tracking Flow & Predictable Sequential Identifiers
- **Affected Files & Lines:** `TrackingController.java` (lines 16–21), `SecurityConfig.java` (line 312), `V1__initial_schema.sql` (lines 1–85), `ShipmentDto.java`, `OrderDto.java`, `VehicleDto.java`, `LandingHome.jsx` (lines 304–331), `orders.jsx` (lines 477–478)
- **Details:** `GET /api/tracking/status` returns a static string and is blocked to unauthenticated callers by `.requestMatchers("/api/**").authenticated()`. All entity IDs are sequential `BIGINT AUTO_INCREMENT` (`1, 2, 3...`), and existing DTOs bundle driver PII (`driverName`, `phone`) and internal references alongside transit status.
- **Remediation:** Implement a dedicated `GET /api/public/tracking/{trackingToken}` endpoint backed by a cryptographically random `UUID` / 128-bit `public_tracking_token` on `shipments` (separate from sequential `id` and `shipmentCode`), explicitly permitted in `SecurityConfig`, returning a scrubbed `PublicTrackingDto` (city-level origin/destination, status, progress, sanitized ETA only—zero PII).

#### AUD-16: Audit Tamper-Evidence Gaps, Untrusted `X-Correlation-ID`, & Direct Entity Serialization
- **Affected Files & Lines:** `OperationalAuditHistory.java` (lines 14, 50), `CorrelationIdFilter.java` (lines 21–25), `AdminAuditController.java` (line 88), `OperationalAuditController.java` (line 65), `User.java` (lines 31, 38, 74, 77)
- **Details:** `OperationalAuditHistory` enforces immutability only via Hibernate `@Immutable` (no cryptographic hash chain or DB `REVOKE UPDATE, DELETE` privilege separation) and omits `ipAddress`/`userAgent`. `CorrelationIdFilter` accepts arbitrary unvalidated `X-Correlation-ID` header values. Audit controllers return raw JPA entities, and `User` lacks `@JsonIgnore` on `password`, `googleId`, `mfaSecret`, and `mfaRecoveryCodes`.
- **Remediation:** Add `@JsonIgnore` to sensitive fields in `User`, return audit DTOs instead of entities, validate/truncate `X-Correlation-ID` (`^[A-Za-z0-9_-]{1,64}$`), and add HMAC/SHA-256 hash chaining + DB permission separation on audit tables.

#### AUD-17: Auth Refresh CSRF Origin Fallback & OAuth-Only Self-Service Lockout
- **Affected Files & Lines:** `AuthController.java` (lines 464, 495, 671)
- **Details:** `passesCsrfAndOriginCheck` returns `true` when both `Origin` and `Referer` are absent (relying on `X-Requested-With: XMLHttpRequest` + `SameSite=Strict`). Separately, `changePassword` (line 495) and `disableMfa` (line 464) require matching `user.getPassword()`, preventing OAuth-only users (`password == null`) from setting an initial password or disabling MFA.
- **Remediation:** Require strict `Origin` validation for browser user agents on `/api/auth/refresh` and `/api/auth/logout`, and add a password-bootstrap / re-auth flow for OAuth-only accounts (`password == null`).

#### AUD-18: Legacy Key Fallback, Unvalidated JSON List DTOs, & Unescaped `LIKE` Wildcards
- **Affected Files & Lines:** `MfaService.java` (line 74), `AdminMasterDataController.java` (lines 38–99), `OrderRepository.java` (lines 57–64), `ShipmentRepository.java` (lines 61–68), `InventoryItemRepository.java` (lines 84–91)
- **Details:** `MfaService` keeps `"default-mfa-encryption-key-material"` fallback (blocked in `prod`); `AdminMasterDataController` lacks `@Valid` on JSON list inputs (relying on manual service validation); `searchByKeywordAndOrganizationId` JPQL queries concatenate `%` around `:keyword` without escaping `%`/`_` wildcards.
- **Remediation:** Remove the default MFA key literal outside `dev`/`test`, annotate JSON list elements with `@Valid`, and escape `%`/`_` in keyword searches.

---

### Low & Informational Findings

- **AUD-19 (LOW):** `SecurityConfig.passwordEncoder()` (`L507-510`) uses BCrypt cost factor 10 (recommend increasing to 12 for privileged accounts). `OAuth2SuccessHandler` (`L82-95`) contains a defensive fallback `orElseGet` user creation path that lacks `emailVerified`/`enabled` checks if `CustomOidcUserService` were bypassed.
- **AUD-20 (LOW):** `ErrorBoundary.jsx` is implemented (`src/components/ErrorBoundary.jsx`) but not mounted in `App.jsx` or `main.jsx`; `getSharedStompService()` (`stompClient.js` L225-230) passes no `onAuthFailure` handler; `login.jsx` displays `"e.g. admin@virex.com"` (L235) and a static `"JWT Session Active"` badge prior to authentication (L339-344).
- **AUD-21 (INFO):** `pom.xml` (L135-148) contains unused `bucket4j-core`, `bucket4j-redis`, and `postgresql` dependencies; `SessionConfig` (`VIREX_SID`) is dormant; `V3`'s `idempotency_keys` table is superseded by `V5`'s `idempotency_records`.
- **AUD-22 (INFO):** CSP in `SecurityConfig` (L205) and `nginx.conf` (L24) permits `style-src 'unsafe-inline'` and `connect-src ws:`. `managementPortSecurityFilterChain` (`SecurityConfig` L165-190) does not attach explicit HTTP security headers.

---

## 4. Answers to Architectural Questions (Points A–D)

### Point A: Google OAuth2 & Gmail Sign-Up Exposure
1. **Token Delivery & Storage:** Frontend API clients store access JWTs exclusively in JavaScript module memory (`src/api/tokenStore.js`), scrub legacy `localStorage`/`sessionStorage` keys (`purgeLegacyStorage`), and use `HttpOnly` refresh cookies (`lms_refresh_token`, `Path=/api/auth`) with `X-Requested-With: XMLHttpRequest`. No DOM XSS sinks (`dangerouslySetInnerHTML`, `eval`, unescaped HTML) exist in `logistics__frontend`. **However**, `OAuth2SuccessHandler` (`L131-141`) delivers the raw access JWT in the redirect URL query string (`?token=...`), exposing it briefly in browser history and server logs prior to `OAuthCallback.jsx` (`L32`) clearing it with `history.replaceState`.
2. **Email Verification & Account Takeover:** `CustomOidcUserService.loadUser` (`L46-62`) strictly enforces `email_verified == true` and normalizes email (`trim().toLowerCase(Locale.ROOT)`). **Critical Gap (`AUD-03`):** `createOrLinkOAuthAccount` (`L95-109`) auto-links any matching email across **all roles (`ADMIN`, `OPERATOR`, `CUSTOMER`)**, and `OAuth2SuccessHandler` skips `mfaEnabled`, `lockedUntil`, and `passwordExpired` checks—creating an MFA and lockout bypass for privileged accounts.
3. **API Entity Serialization:** `User` lacks `@JsonIgnore` on `password`, `mfaSecret`, and `googleId`, though `AuthController` and `AdminUserController` safely project via `UserSessionDto` and `AdminUserResponse`. `AdminAuditController` and `OperationalAuditController` serialize raw audit entities directly.

### Point B: Admin & Operator Credential Engineering
1. **Committed / Static Secrets (`AUD-01`):** `logistics_backend/.env` is currently tracked in Git (`git ls-files`) with placeholder/dev credentials (`DB_PASSWORD=changeme`, `SEED_ADMIN_PASSWORD=admin123`, `SEED_OPERATOR_PASSWORD=operator123`, `JWT_SECRET=replace-with-a-strong-secret-at-least-32-chars`). In `prod`, `ProductionConfigurationValidator` enforces fail-fast rejection of placeholders, weak seeds, insecure DB/Redis TLS, and weak secrets.
2. **Shared/Static Privilege Risks (`AUD-06`):** `DataSeeder` seeds bootstrap `ADMIN` and `OPERATOR` accounts with `mustChangePassword = false` and only warns on weak passwords. TOTP MFA is optional across all roles—never enforced for `ADMIN` or `OPERATOR`. Using shared bootstrap accounts compromises non-repudiation in `OperationalAuditHistory` (`actorEmail`); bootstrap `ADMIN` should only seed named individual operator/admin accounts via `POST /api/admin/users` (which enforces `mustChangePassword = true`) and require mandatory MFA.
3. **Role Escalation Controls:** Public registration (`RegisterRequest` + `AuthController.register` L284) hardcodes `User.Role.CUSTOMER` and rejects duplicate emails; `AdminUserController.provisionUser` requires `ADMIN` (`@PreAuthorize("hasRole('ADMIN')")` + `/api/admin/**` matcher). However, `CustomOidcUserService` auto-linking and `DEFAULT`-org cross-tenant provisioning (`AUD-07`) undermine role/tenant boundaries.

### Point C: Cross-Portal Access Control & Multi-Agency Isolation
1. **Controller vs. Frontend Isolation:** Mutations (`POST`, `PUT`, `PATCH`, `DELETE`) across Orders, Shipments, Inventory, Telemetry, Master Data, and Admin Users are rigorously enforced on the backend (`ADMIN`/`OPERATOR` via `@PreAuthorize` and `SecurityConfig`), whereas frontend `App.jsx`/`navbar.jsx`/`orders.jsx`/`inventory.jsx`/`shipment.jsx` still expose shared routes and action buttons to `CUSTOMER` (`AUD-08`).
2. **Cross-Customer BOLA/IDOR (`AUD-02`):** **Critical vulnerability.** `Order.ownerUserId` is saved on creation (`OrderService.java` L129-132) but never checked in `OrderService` queries; `Shipment` has no owner column; and `OrderController`, `ShipmentController`, `VehicleController`, `InventoryController`, `LocationController`, `DashboardController`, and `EtaController` allow any `CUSTOMER` (`@PreAuthorize("isAuthenticated()")`) to read all records in the `DEFAULT` organization—including other customers' orders, shipments, and drivers' phone numbers (`VehicleDto.phone`).
3. **Multi-Agency Isolation (`AUD-05`, `AUD-07`):** Core REST services enforce `organizationId` via `TenantContext.resolveCurrentOrganizationId()` validated against the JWT `org` claim. However, **three multi-agency gaps remain**: (a) global WebSocket topics (`/topic/telemetry`, `/topic/shipments`) and Redis Stream (`logistics:telemetry`) are not tenant-scoped; (b) `V1`/`V7` global `UNIQUE` database constraints cause cross-tenant collisions and existence oracles; and (c) `DEFAULT`-org admins can provision users into any organization in `AdminUserController.provisionUser` (L99).
4. **Mass Assignment:** No controller accepts `@Entity` objects in `@RequestBody`; all mutations bind strict request DTOs.

### Point D: Customer Portal & Receiver-End Tracking Readiness
- **Customer Portal Readiness:** `User.Role.CUSTOMER` exists, and `App.jsx` has a `/customer/dashboard` route (`PortalDashboard`), but there is no customer-owned order creation endpoint (`POST /api/orders` requires `ADMIN`/`OPERATOR`), no ownership-scoped customer order/shipment history query, and the `orders.jsx` ledger models `customer` as a free-text string.
- **Unauthenticated Receiver Tracking Readiness (`AUD-15`):** **Not implemented.** `TrackingController.status()` (`GET /api/tracking/status`) only returns `"tracking service is up"` and is blocked for unauthenticated users by `.requestMatchers("/api/**").authenticated()` (`SecurityConfig` L312). The `LandingHome.jsx` lookup form (`L304-331`) and `orders.jsx` `"Track Live"`/`"Print Slip"` buttons (`L477-478`) are non-functional UI stubs.
- **Enumeration & PII Risks:** All primary keys are predictable sequential `BIGINT AUTO_INCREMENT` IDs, and `ShipmentDto` / `OrderDto` / `VehicleDto` expose `driverName`, `phone`, `vehicleCode`, `customer`, and full route coordinates. Exposing existing `/api/shipments/{id}` publicly would leak PII and permit trivial `1..N` scraping; public tracking requires an unguessable 128-bit `public_tracking_token` (`UUID`) and a dedicated minimized `PublicTrackingDto`.
