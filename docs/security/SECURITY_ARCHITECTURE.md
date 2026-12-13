# VIREX LOGI — Enterprise Security Architecture Specification

**Version:** 1.0 (Security Audit Baseline & Target Hardening Spec)  
**Scope:** `logistics_backend` (Spring Boot 3.2.5, Spring Security 6, MySQL 8.0, Redis 7, STOMP) & `logistics__frontend` (React 19, Vite, Nginx)  
**Companion Document:** [SECURITY_AUDIT_REPORT.md](./SECURITY_AUDIT_REPORT.md)

---

## 1. Authentication & Token Lifecycle Specification

VIREX LOGI operates a stateless API authentication model (`SessionCreationPolicy.STATELESS` in `SecurityConfig.java`) pairing **short-lived in-memory access JWTs** (`15 min` default, `HS256` with `kid` key rotation) with **long-lived SHA-256 hashed refresh tokens** (`7 days` default) stored in `HttpOnly`, `SameSite=Strict` cookies (`lms_refresh_token`, `Path=/api/auth`).

> [!NOTE]
> `SessionConfig.java` (`VIREX_SID`) is conditionally compiled only when `spring.session.store-type=redis` is explicitly set and is inactive under the default JWT architecture.

### 1.1 Normal Authentication, Portal Isolation & MFA Challenge

`POST /api/auth/login` enforces strict portal separation via `LoginRequest.expectedRole` (`CUSTOMER`, `OPERATOR`, `ADMIN`), pre-auth IP/email sliding-window throttling, account lockout (`5` failures -> `15 min` lock), and constant-response `401 Invalid credentials or selected portal` on password or portal mismatch (`PORTAL_ROLE_MISMATCH`).

```mermaid
sequenceDiagram
    autonumber
    participant UI as React Login UI
    participant API as AuthController
    participant LP as LoginProtectionService
    participant AM as AuthenticationManager
    participant MFA as MfaService
    participant RT as RefreshTokenService
    participant DB as MySQL / Redis

    UI->>API: POST /api/auth/login {email, password, expectedRole}
    API->>LP: checkRateLimit("login", ip, normalizedEmail)
    API->>LP: checkAccountNotLocked(user)
    API->>AM: authenticate(normalizedEmail, password)
    alt Bad password or portal role mismatch
        API->>LP: recordFailedLogin(...) + audit PORTAL_ROLE_MISMATCH / LOGIN_FAILED
        API-->>UI: 401 "Invalid credentials or selected portal"
    else Credentials and portal valid
        alt user.mfaEnabled == true (Target: mandatory for ADMIN/OPERATOR)
            API-->>UI: 200 AuthResponse(mfaRequired=true, mfaChallengeToken [5m TTL])
            UI->>API: POST /api/auth/mfa/verify {mfaChallengeToken, code}
            API->>MFA: verifyTotpOrConsumeRecoveryCode(user, code)
            API->>DB: revokeJti(challengeJti) (single-use consumption)
        end
        alt passwordExpired (90 days) or mustChangePassword == true
            API-->>UI: 200 JWT(token_use=password_change_only) + Clear Refresh Cookie
            UI->>API: POST /api/auth/change-password + Bearer
        else Active session issued
            API->>RT: issueNewSession() -> SHA-256(token), familyId UUID
            API-->>UI: 200 AuthResponse(accessToken, user) + Set-Cookie: lms_refresh_token (HttpOnly, Secure, SameSite=Strict, Path=/api/auth)
        end
    end
```

### 1.2 Google OAuth2 Authorization & Target One-Time Code Exchange

**Current Baseline vs. Target Spec:** Currently (`OAuth2SuccessHandler.java`), the backend appends `?token=<JWT>&email=...&role=...` directly to the frontend redirect (`AUD-04`) and silently links existing `ADMIN`/`OPERATOR` accounts without MFA (`AUD-03`). Under the **Target Hardened Flow** below, Google OAuth2 is restricted to `CUSTOMER` accounts (or MFA-verified SSO), and `/oauth/callback` exchanges an `HttpOnly` refresh cookie / single-use opaque code instead of exposing JWTs in URL query strings.

```mermaid
sequenceDiagram
    autonumber
    participant Browser as Browser / React
    participant Guard as GoogleOAuthClientGuardFilter
    participant Spring as OAuth2AuthorizationRequestRedirectFilter
    participant Repo as RedisOAuth2AuthorizationRequestRepository
    participant Google as Google OAuth2 / OIDC
    participant OIDC as CustomOidcUserService
    participant Success as OAuth2SuccessHandler
    participant API as AuthController (/refresh & /me)

    Browser->>Guard: GET /oauth2/authorization/google
    Guard->>Guard: Reject with 503 if GOOGLE_CLIENT_ID is blank/placeholder
    Guard->>Spring: Delegate valid client registration
    Spring->>Repo: Save state + nonce (JSON serialized, TTL 10m, key rl:oauth:authreq:<state>)
    Spring-->>Browser: 302 https://accounts.google.com/o/oauth2/v2/auth?client_id=...&redirect_uri={baseUrl}/login/oauth2/code/google
    Browser->>Google: Authenticate & consent (openid, profile, email)
    Google-->>Browser: 302 /login/oauth2/code/google?code=...&state=...
    Browser->>Spring: Exchange authorization code + verify state & nonce
    Spring->>OIDC: loadUser(OidcUserRequest)
    OIDC->>OIDC: Require email_verified == true, normalize LOWER(TRIM(email)), assert enabled & not locked
    OIDC->>OIDC: Reject privileged auto-link (ADMIN/OPERATOR) unless MFA step-up enforced
    OIDC->>Success: Return authenticated OidcUser
    Success->>Success: Issue HttpOnly refresh cookie (lms_refresh_token) [Target: NO raw JWT in URL]
    Success-->>Browser: 302 ${FRONTEND_URL}/oauth/callback?provider=google (or ?code=<one-time-opaque>)
    Browser->>API: POST /api/auth/refresh (credentials: include, X-Requested-With: XMLHttpRequest)
    API-->>Browser: 200 Access JWT (stored only in tokenStore.js memory)
    Browser->>API: GET /api/auth/me + Authorization: Bearer <JWT>
    API-->>Browser: 200 Server-verified UserSessionDto {id, email, role, organizationId, mfaEnabled}
```

### 1.3 Refresh Token Rotation & Reuse Detection

On page reload or within `60s` of access token expiry (`tokenStore.isTokenExpiringSoon(60000)`), `src/api/client.js` executes a single-flight `refreshAccessToken()` request (`POST /api/auth/refresh`) guarded by `X-Requested-With: XMLHttpRequest`, `Sec-Fetch-Site != cross-site`, `Origin`/`Referer` validation, and `SameSite=Strict`.

```mermaid
sequenceDiagram
    autonumber
    participant Client as React client.js (In-Memory Token)
    participant API as POST /api/auth/refresh
    participant RT as RefreshTokenService
    participant Store as MySQL refresh_tokens + Redis
    participant Audit as SecurityAuditService

    Client->>API: POST /api/auth/refresh + Cookie: lms_refresh_token + X-Requested-With: XMLHttpRequest
    API->>API: Validate Origin/Referer, X-Requested-With, rate limit
    API->>RT: rotate(rawRefreshToken, ip, userAgent)
    RT->>Store: Lock & lookup tokenHash = SHA-256(rawRefreshToken)
    alt Token already revoked (REPLAY / THEFT DETECTED)
        RT->>Store: Revoke entire familyId + all user refresh tokens
        RT->>Store: user.incrementTokenVersion() (invalidates all active access JWTs)
        RT->>Audit: Record REFRESH_TOKEN_REUSE_DETECTED
        API-->>Client: 401 Unauthorized + Clear Cookie (Max-Age=0)
    else Token valid & unexpired
        RT->>Store: Mark old token revoked=true, link replacedByTokenHash
        RT->>Store: Persist rotated refresh token (same familyId, 7d TTL)
        API-->>Client: 200 New Access JWT + Set-Cookie: rotated lms_refresh_token
    end
```

### 1.4 `tokenVersion` & `jti` Revocation Lifecycle

Every access JWT carries `jti` (UUID), `tv` (`User.tokenVersion`), `org` (`organizationId`), `role`, and `exp` (`15m`), signed with `HS256` and active key ID header `kid`.

```mermaid
flowchart LR
    Req["Incoming Request / STOMP CONNECT<br/>Authorization: Bearer JWT"] --> Sig["JwtUtil.validateToken<br/>Verify HS256 via kid Locator, exp, org"]
    Sig --> Jti["TokenRevocationService.isRevoked(jti)<br/>Redis lms:auth:revoked:jti:* (Fail-Closed in prod -> 503)"]
    Jti --> Ver["Compare token tv == DB User.tokenVersion<br/>and user.enabled && user.accountNonLocked"]
    Ver --> Scope{"token_use == password_change_only?"}
    Scope -- Yes --> Limited["Allow only /api/auth/change-password, /me, /logout*"]
    Scope -- No --> RBAC["SecurityConfig + @PreAuthorize + TenantContext"]

    Trigger["Revocation Triggers:<br/>1. POST /api/auth/logout (JTI + Refresh Family)<br/>2. POST /api/auth/logout-all (tokenVersion++)<br/>3. POST /api/auth/change-password (tokenVersion++)<br/>4. POST /api/admin/users/{id}/revoke-sessions<br/>5. Refresh Reuse Detection / MFA Disable"] -.-> Jti
    Trigger -.-> Ver
```

---

## 2. RBAC & Multi-Agency Authorization Matrix

Every tenant-scoped entity (`users`, `locations`, `vehicles`, `inventory_items`, `orders`, `shipments`, `telemetry_events`, `operational_audit_history`, `idempotency_records`, `security_audit_logs`) carries `organization_id`. `TenantContext` derives the caller's organization strictly from the database-backed `CustomUserDetails` and cross-checks it against the JWT `org` claim.

> [!IMPORTANT]
> The matrix below records both the **Target Enterprise Policy** (required to close `AUD-02`, `AUD-05`, `AUD-07`, `AUD-08`, `AUD-15`) and the **Current Audit Status** observed in code.

### 2.1 Backend API Route Group Matrix

| API Route Group | `ADMIN` | `OPERATOR` | `CUSTOMER` (Current -> Target) | `PUBLIC_RECEIVER` (Unauthenticated) |
| :--- | :--- | :--- | :--- | :--- |
| `POST /api/auth/login`, `/mfa/verify`, `/refresh`, `/logout` | Allowed (portal-checked) | Allowed (portal-checked) | Allowed (portal-checked) | Login / MFA verify / Refresh (cookie) |
| `POST /api/auth/register` | **Forbidden** | **Forbidden** | **Allowed** (creates `CUSTOMER` in `DEFAULT` only) | Allowed (creates `CUSTOMER` only) |
| `GET /oauth2/authorization/google`, `/login/oauth2/code/google` | **Target: Deny / MFA-gated** *(Currently auto-links)* | **Target: Deny / MFA-gated** *(Currently auto-links)* | Allowed (`CUSTOMER` + `email_verified=true`) | Allowed (initiates OAuth2 flow) |
| `GET /api/auth/me`, `POST /logout-all`, `/change-password`, `/mfa/*` | Allowed (self) | Allowed (self) | Allowed (self) | **401 / 403** |
| `POST /api/admin/users`, `/{id}/unlock`, `/{id}/revoke-sessions` | **Allowed** (`ADMIN` + same `org`) | **403 Forbidden** | **403 Forbidden** | **403 Forbidden** |
| `GET /api/admin/audit-logs` | **Allowed** (`ADMIN` + same `org`) | **403 Forbidden** | **403 Forbidden** | **403 Forbidden** |
| `POST /api/admin/master-data/locations/import` | **Allowed** (`ADMIN` + same `org`) | **403 Forbidden** | **403 Forbidden** | **403 Forbidden** |
| `POST /api/admin/master-data/vehicles/import`, `.../inventory/import` | **Allowed** (same `org`) | **Allowed** (same `org`) | **403 Forbidden** | **403 Forbidden** |
| `GET /api/audit/operations` | **Allowed** (same `org`) | **Allowed** (same `org`) | **403 Forbidden** | **403 Forbidden** |
| `GET /api/orders`, `GET /api/orders/{id}` | Allowed (same `org`) | Allowed (same `org`) | **Current:** All `DEFAULT` org orders (`AUD-02`)<br/>**Target:** `ownerUserId == self` only | **403 Forbidden** |
| `POST /api/orders`, `PATCH /api/orders/{id}/status` | Allowed (same `org`) | Allowed (same `org`) | **403 Forbidden** *(Target: separate customer order endpoint)* | **403 Forbidden** |
| `DELETE /api/orders/{id}`, `/shipments/{id}`, `/inventory/{id}` | **Allowed** (same `org`) | **403 Forbidden** | **403 Forbidden** | **403 Forbidden** |
| `GET /api/shipments`, `GET /api/shipments/{id}`, `GET /{id}/eta` | Allowed (same `org`) | Allowed (same `org`) | **Current:** All `DEFAULT` org shipments (`AUD-02`)<br/>**Target:** `ownerUserId == self` & scrubbed DTO | **403 Forbidden** |
| `POST/PUT/PATCH /api/shipments/**` | Allowed (same `org`) | Allowed (same `org`) | **403 Forbidden** | **403 Forbidden** |
| `GET /api/inventory/**`, `GET /api/vehicles`, `GET /api/locations/**` | Allowed (same `org`) | Allowed (same `org`) | **Current:** Allowed in org (`AUD-02`, leaks driver PII)<br/>**Target:** **403 Forbidden** | **403 Forbidden** |
| `POST/PATCH /api/inventory/**`, `POST /api/telemetry` | Allowed (same `org`) | Allowed (same `org`) | **403 Forbidden** | **403 Forbidden** |
| `GET /api/dashboard/**`, `POST /api/eta/simulate`, `GET /api/routes` | Allowed (same `org`) | Allowed (same `org`) | **Current:** Allowed in org (`AUD-02`)<br/>**Target:** **403 Forbidden** (or customer-scoped summary) | **403 Forbidden** |
| `GET /api/tracking/status` | Allowed | Allowed | Allowed | **Current:** 403 (`SecurityConfig` `/api/**` blocks `@PreAuthorize("permitAll()")`) |
| `GET /api/public/tracking/{trackingToken}` *(Target Spec)* | Allowed | Allowed | Allowed | **Allowed** (rate-limited, UUID token, zero PII) |
| `/ws` & `/telemetry` STOMP `SUBSCRIBE` | Org-scoped `/topic/org/{orgId}/**` *(Currently global)* | Org-scoped `/topic/org/{orgId}/operations/**` *(Currently global)* | **Target:** `/user/queue/**` only *(Currently global `/topic/telemetry` & `/topic/shipments`)* | **Rejected at STOMP `CONNECT`** |
| `/actuator/**` (Mgmt Port `9090`), `/swagger-ui/**`, `/v3/api-docs/**` | Mgmt Port / Internal IP (`health`: `ADMIN` details; Swagger disabled in `prod`) | Blocked on public port `8080` | **403 / 404** | **403 / 404** (`health` liveness summary only on internal mgmt port) |

### 2.2 Frontend Portal Route Matrix (`logistics__frontend/src/App.jsx`)

| Frontend Route | `ADMIN` | `OPERATOR` | `CUSTOMER` (Current -> Target) | `PUBLIC_RECEIVER` |
| :--- | :--- | :--- | :--- | :--- |
| `/` (`LandingHome`), `/login`, `/oauth/callback` | Allowed (redirects `/login` if signed in) | Allowed (redirects `/login` if signed in) | Allowed | Allowed |
| `/admin/dashboard` | Allowed | Redirect / Forbidden | Redirect / Forbidden | Redirect `/login` |
| `/operator/dashboard` | Redirect / Forbidden | Allowed | Redirect / Forbidden | Redirect `/login` |
| `/customer/dashboard` | Redirect / Forbidden | Redirect / Forbidden | Allowed | Redirect `/login` |
| `/security` (`SecuritySettings`) | Allowed (mandatory if `passwordExpired`) | Allowed (mandatory if `passwordExpired`) | Allowed | Redirect `/login` |
| `/dashboard`, `/inventory`, `/shipments`, `/orders` | Allowed | Allowed | **Current:** Accessible in UI (`App.jsx:80-86`)<br/>**Target:** Restrict `/inventory` & fleet views to `ADMIN`/`OPERATOR`; scope `/orders` & `/shipments` to customer-owned portal views | Redirect `/login` |
| `/track/:trackingToken` *(Target Spec)* | Allowed | Allowed | Allowed | **Allowed** (sanitized public parcel status) |

---

## 3. Audit Logging & Incident Response Controls

### 3.1 Append-Only `OperationalAuditHistory` Specification

Business mutations on `InventoryItem`, `Order`, and `Shipment` record atomic state transitions inside `OperationalAuditService.recordOperation` (`Propagation.REQUIRED` — rolls back if the business transaction rolls back).

| Field | Column / Type | Source & Security Requirement |
| :--- | :--- | :--- |
| `entityType` / `entityId` | `VARCHAR(40)` / `BIGINT` | `INVENTORY`, `ORDER`, `SHIPMENT` + database row ID |
| `action` | `VARCHAR(50)` | `CREATED`, `STOCK_ADJUSTED`, `STOCK_DEDUCTED`, `STOCK_RESERVED`, `STATUS_CHANGED`, `PROGRESS_UPDATED`, `DELETED`, etc. |
| `organizationId` | `VARCHAR(64)` | Derived exclusively from `TenantContext.resolveCurrentOrganizationId()` |
| `actorEmail` / `actorRole` | `VARCHAR(255)` / `VARCHAR(30)` | Derived from `SecurityContextHolder` (`CustomUserDetails`), never from request parameters |
| `previousVersion` / `newVersion` | `BIGINT` | JPA `@Version` before and after optimistic lock commit |
| `deltaSummary` | `VARCHAR(500)` | Structured human-readable diff of changed values |
| `previousState` / `newState` | `TEXT` (JSON) | Serialized snapshot excluding secrets/credentials |
| `correlationId` / `idempotencyKey` | `VARCHAR(64)` / `VARCHAR(128)` | Request trace identifier (sanitize `X-Correlation-ID` to `^[A-Za-z0-9_-]{1,64}$`) + `Idempotency-Key` |
| `createdAt` | `TIMESTAMP (updatable=false)` | Server-generated UTC timestamp |
| *Target Hardening Fields* | `ip_address`, `user_agent`, `entry_hmac` | Add client IP (`ClientIpResolver`), User-Agent, and SHA-256/HMAC chain linking `prev_hash` + row payload; revoke DB `UPDATE`/`DELETE` grants for the application DB user on `operational_audit_history` and `security_audit_logs` |

**Security Event Audit (`SecurityAuditLog`):** Records `LOGIN_SUCCESS`, `LOGIN_FAILED`, `PORTAL_ROLE_MISMATCH`, `CUSTOMER_REGISTERED`, `ADMIN_USER_PROVISIONED`, `MFA_VERIFY_SUCCESS`, `MFA_VERIFY_FAILED`, `MFA_ENABLED`, `MFA_DISABLED`, `PASSWORD_CHANGED`, `REFRESH_TOKEN_REUSE_DETECTED`, `ACCOUNT_LOCKED`, `ACCOUNT_UNLOCKED`, and `SESSIONS_REVOKED`.

### 3.2 Mandatory MFA & Password Governance Policy

1. **Privileged Roles (`ADMIN`, `OPERATOR`):**
   - **Provisioning:** Must be provisioned individually via `POST /api/admin/users` (sets `mustChangePassword = true`) rather than shared bootstrap accounts. Bootstrap `DataSeeder` accounts must force password change on first login and be disabled once named admin accounts are active.
   - **Mandatory MFA Enrollment:** TOTP (`MfaService`, AES-256-GCM encrypted secret, 10 single-use SHA-256 recovery codes) must be enforced as a login gate for `ADMIN` and `OPERATOR` before granting access outside `/api/auth/mfa/*`, `/api/auth/me`, and `/api/auth/logout*`.
   - **OAuth2 Restrictions:** Privileged roles must not silently auto-link or bypass TOTP MFA via Google OAuth2.
2. **Password Complexity & Lifecycle (`PasswordPolicyValidator`):**
   - `12–128` characters; requires upper, lower, digit, and symbol; rejects common blocklisted passwords (`password-blocklist.txt`) and email substrings (`>= 3` chars).
   - Enforces `5`-password hash history (`password_history`) and `90`-day rotation (`password_changed_at` expiry).
   - BCrypt hashing (recommend increasing `BCryptPasswordEncoder` cost factor from `10` to `12`).

### 3.3 Secret Rotation & Incident Response Checklist

| Secret / Control | Storage Location | Rotation Trigger & Procedure |
| :--- | :--- | :--- |
| **`JWT_SECRET` (`HS256`)** | External secret manager / runtime env (never Git) | Zero-downtime dual-key rotation via `jwt.active-key-id` (`v2`) + `jwt.previous-keys` (`v1:<old>`), wait >= access TTL (`15m`), then remove `v1`. For compromise: rotate active secret immediately without `previous-keys` and flush Redis `jti`/refresh caches. |
| **`MFA_ENCRYPTION_KEY`** | External secret manager / runtime env (`32`-byte Base64/hex) | Re-encrypt `users.mfa_secret` using new key version inside maintenance transaction, then purge old key. |
| **`GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`** | External secret manager / local untracked `.env` | Rotate Client Secret in Google Cloud Console (`Authorized redirect URIs` strictly exact match), update runtime secret, restart backend. |
| **`DB_PASSWORD` / `REDIS_PASSWORD` / TLS Keystores** | Docker/K8s secrets & `./infra/certs` | Rotate DB/Redis credentials, regenerate `mysql.crt`/`redis.crt`/`backend-keystore.p12`/`truststore.p12` via `scripts/generate-tls-certs.sh`, rolling-restart pods. |
| **Compromised User / Session Incident** | `AdminUserController` & `AuthController` | 1. Call `POST /api/admin/users/{id}/revoke-sessions` (`tokenVersion++` + revokes all refresh tokens).<br/>2. Disable account (`enabled=false`) if takeover confirmed.<br/>3. Query `GET /api/admin/audit-logs` and `GET /api/audit/operations` by `actorEmail` & `correlationId`.<br/>4. Inspect `REFRESH_TOKEN_REUSE_DETECTED` and `PORTAL_ROLE_MISMATCH` alerts in Prometheus/Loki. |
