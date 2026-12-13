# Role-Based Access & Account Provisioning

Authentication, portal isolation, MFA, and provisioning model in VIREX LOGI. Supply all credentials and keys via deployment secrets or `.env`; never commit `.env` files.

## 1. Role Model

Roles are defined by `User.Role`: `CUSTOMER`, `OPERATOR`, `ADMIN`.

- Self-registration (`POST /api/auth/register`) accepts only `email` and `password` (`RegisterRequest`) and always assigns `User.Role.CUSTOMER`.
- Login enforces `expectedRole` portal isolation (`LoginRequest`) with uniform error responses to prevent account/role enumeration.
- Privileged accounts (`OPERATOR`, `ADMIN`) are created only by `DataSeeder` on an empty `users` table or by a `ROLE_ADMIN` caller via `POST /api/admin/users`.
- Access tokens are kept in memory on the frontend; session persistence uses `HttpOnly`, `SameSite=Strict` rotating refresh cookies (`/api/auth`).

## 2. Permissions Matrix

| Capability | `CUSTOMER` | `OPERATOR` | `ADMIN` |
|---|---|---|---|
| Public self-registration (`/api/auth/register`) | Yes | No | No |
| Portal login (`/login`) | Customer Portal | Operator Portal | Admin Portal |
| Dashboard KPIs & events | Read | Read | Read |
| Inventory | Read | Read, create, update, atomic reserve/deduct | All + delete |
| Orders | Read | Read, create, update status | All + delete |
| Shipments & routing/ETA | Read | Read, create, update progress/status | All + delete |
| Telemetry REST (`POST /api/telemetry`) | No | Yes | Yes |
| Operational audit (`GET /api/audit/operations`) | No | Read | Read |
| User provisioning & unlock (`/api/admin/users/**`) | No | No | Yes |
| Security audit logs (`GET /api/admin/audit-logs`) | No | No | Yes |
| Swagger / OpenAPI (when enabled) | No | No | Yes |
| STOMP `SUBSCRIBE /topic/telemetry`, `/topic/shipments*`, `/user/queue/**` | Yes | Yes | Yes |
| STOMP `SUBSCRIBE /topic/operations/**` | No | Yes | Yes |
| STOMP `SUBSCRIBE /topic/admin/**` | No | No | Yes |
| STOMP `SEND /app/telemetry.ping`, `/app/heartbeat` | Yes | Yes | Yes |
| STOMP `SEND /app/telemetry.broadcast`, `/app/operations/**` | No | Yes | Yes |
| STOMP `SEND /app/admin/**` | No | No | Yes |

STOMP authorization is enforced on `CONNECT`, `SUBSCRIBE`, and `SEND` by `StompSecurityChannelInterceptor`. Direct client `SEND` outside `/app/**` is rejected.

## 3. Password Policy & MFA

All registration, provisioning, and password changes require:
- 12–128 characters with uppercase, lowercase, digit, and symbol (`!@#$%^&*()_+-=[]{};':"|,.<>/?~`)
- Exclusion of email local-part/domain substrings (`>= 3` chars) and common-password blocklist entries
- Rejection of the last 5 passwords per user on rotation

Users can enroll RFC 6238 TOTP MFA under `/security` (`POST /api/auth/mfa/setup`, `POST /api/auth/mfa/enable`), receiving 8 single-use BCrypt-hashed recovery codes. MFA-enabled logins return an `mfaChallengeToken` resolved through `POST /api/auth/mfa/verify`.

## 4. Bootstrap Seeding (`DataSeeder`)

When `userRepository.count() == 0`, `DataSeeder` creates one `ADMIN` and one `OPERATOR` from:
- `SEED_ADMIN_EMAIL` / `SEED_ADMIN_PASSWORD`
- `SEED_OPERATOR_EMAIL` / `SEED_OPERATOR_PASSWORD`

In `prod`, `ProductionConfigurationValidator` enforces strong policy-compliant passwords and non-empty distinct emails at startup. Rotate bootstrap passwords (`POST /api/auth/change-password` or `/security`) and enroll MFA after initial login.

## 5. Admin Provisioning (`POST /api/admin/users`)

`POST /api/admin/users` (`@PreAuthorize("hasRole('ADMIN')")`) provisions `OPERATOR` or `ADMIN` accounts (`CUSTOMER` is rejected with `400 Bad Request` / `INVALID_PROVISIONING_ROLE`). New accounts start with `mustChangePassword=true` and must rotate their password and enroll MFA on first login.

```bash
curl --fail-with-body -X POST 'http://localhost:8080/api/admin/users' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"email":"operator@example.com","password":"<temporary-policy-compliant-password>","role":"OPERATOR"}'
```

## 6. Security Audit Trail

Authentication, lockouts, rate limits, MFA events, token reuse, and `ADMIN_USER_PROVISIONED` actions are persisted in `security_audit_logs` and queried by `ADMIN`:

```bash
curl --fail-with-body 'http://localhost:8080/api/admin/audit-logs?page=0&size=25&eventType=ADMIN_USER_PROVISIONED' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}"
```

## 7. HTTP Error Reference

| Status | Meaning | Action |
|---|---|---|
| `400` | Policy violation, invalid role (`CUSTOMER` on admin provision), or validation error | Fix payload fields or password complexity |
| `401` | Missing/expired/revoked token, MFA required, or wrong credentials/portal | Re-authenticate or complete `/api/auth/mfa/verify` |
| `403` | Insufficient role, password change required (`PASSWORD_EXPIRED`), or CSRF origin failure | Use authorized account, rotate expired password, or include valid origin/`X-Requested-With` |
| `409` | Duplicate email or stale `@Version` optimistic lock | Use unique email or reload entity version before retry |
| `423` | Account locked after consecutive failed attempts | Wait for `Retry-After` or unlock via `/api/admin/users/{id}/unlock` |
| `429` | Rate limit exceeded | Respect `Retry-After` header |
