# Role-Based Access & Account Provisioning

This document describes the implemented role, onboarding, MFA, and account-provisioning architecture in VIREX LOGI.

> Security-sensitive configuration and temporary passwords must be supplied through deployment secrets or `.env`; never commit real passwords or bootstrap credentials.

## 1. Role Model and Security Rationale

VIREX LOGI has three roles, defined by `com.example.demo.entity.User.Role`:

- `CUSTOMER`
- `OPERATOR`
- `ADMIN`

Public self-registration is intentionally restricted to `CUSTOMER` accounts. `RegisterRequest` exposes only `email` and `password`; it does not accept a role field. `AuthController.register()` then explicitly constructs the account with `User.Role.CUSTOMER`, regardless of any caller-supplied JSON fields.

This prevents unauthenticated callers from attempting privilege escalation through fields such as `role: "ADMIN"` or `role: "OPERATOR"`.

Privileged accounts are created only through:

1. The startup `DataSeeder` when the `users` table is empty, or
2. `POST /api/admin/users`, which requires `ROLE_ADMIN`.

## 2. Role Comparison Matrix

| Capability | `CUSTOMER` | `OPERATOR` | `ADMIN` |
|---|---|---|---|
| Account creation | Public `/login` -> Create Account -> `POST /api/auth/register` | Bootstrap seeder or admin provisioning API | Bootstrap seeder or admin provisioning API |
| Dashboard KPIs/events | Read | Read | Read |
| Orders | Read orders | Read, create, update status | Read, create, update status, delete |
| Inventory | Read inventory | Read, create, stock update, atomic deduction | Read, create, stock update, atomic deduction, delete |
| Shipments | Read shipments and shipment ETA | Read, create, update progress/status | Read, create, update progress/status, delete |
| Locations and routing/ETA | Read locations, routes, and ETA where authenticated | Read locations, routes, and ETA | Read locations, routes, and ETA |
| Telemetry ingestion REST | No | Yes via `POST /api/telemetry` | Yes via `POST /api/telemetry` |
| Operational audit history | No | Read `GET /api/audit/operations` | Read `GET /api/audit/operations` |
| Provision users | No | No | `POST /api/admin/users` |
| Security audit logs | No | No | `GET /api/admin/audit-logs` |
| Swagger/OpenAPI | No | No | Yes only under the role-restricted configuration |
| `SUBSCRIBE /topic/telemetry` | Yes | Yes | Yes |
| `SUBSCRIBE /topic/shipments` or `/topic/shipments/*` | Yes | Yes | Yes |
| `SUBSCRIBE /topic/operations/**` | No | Yes | Yes |
| `SUBSCRIBE /topic/admin/**` | No | No | Yes |
| `SUBSCRIBE /user/queue/**` | Yes | Yes | Yes |
| `SEND /app/telemetry.ping`, `/app/heartbeat` | Yes | Yes | Yes |
| `SEND /app/telemetry.broadcast` | No | Yes | Yes |
| `SEND /app/operations/**` | No | Yes | Yes |
| `SEND /app/admin/**` | No | No | Yes |

STOMP authorization is enforced by `StompSecurityChannelInterceptor` for both subscriptions and sends. It requires a valid Bearer JWT on `CONNECT` and rejects direct sends outside `/app/**`.

The frontend has navigation and route guards, but role authorization is ultimately enforced by Spring Security and controller `@PreAuthorize` rules.

## 3. `CUSTOMER` Self-Service Onboarding

### UI flow

1. Open `/login`.
2. Select **Need an Account? Create Account**.
3. The login screen switches to **Create Customer Account**.
4. Enter an email and password.
5. Submit **Create Account**.
6. The frontend sends:

```http
POST /api/auth/register
Content-Type: application/json

{
  "email": "customer@example.com",
  "password": "A-strong-example-password-2026!"
}
```

No role field is sent or accepted by `RegisterRequest`.

The backend:

1. Normalizes the email to lowercase and trimmed form.
2. Applies authentication rate limiting.
3. Rejects a duplicate email with a conflict-style error.
4. Applies the password policy.
5. Creates the user with `User.Role.CUSTOMER`.
6. Hashes the password with BCrypt.
7. Creates an authenticated session and returns the access token plus role in `AuthResponse`.

### Password policy

Public registration, privileged provisioning, and password changes require:

- 12–128 characters.
- Uppercase letters.
- Lowercase letters.
- At least one digit.
- At least one supported special character.
- No email/username substring of at least three characters.
- Not one of the configured common-password blocklist values.

Supported special characters are `!@#$%^&*()_+-=[]{};':"|,.<>/?~`.

Do not use placeholders or real passwords from documentation in production.

### Optional MFA enrollment

After login, a CUSTOMER or other user can open `/security`. The page calls:

- `GET /api/auth/mfa/status`
- `POST /api/auth/mfa/setup`
- `POST /api/auth/mfa/enable` with `{"code":"123456"}`

The MFA setup returns a TOTP secret and `otpauthUri`. After verification, the backend returns eight BCrypt-hashed one-time recovery codes. The plaintext recovery codes are returned once and must be stored securely by the user.

Subsequent logins with MFA enabled require:

```http
POST /api/auth/mfa/verify
Content-Type: application/json

{
  "mfaChallengeToken": "<short-lived-mfa-challenge-token>",
  "code": "123456"
}
```

A valid TOTP or an unused recovery code completes authentication.

## 4. Day-0 Bootstrap Provisioning

On startup, `DataSeeder` runs only if `userRepository.count() == 0`. When the `users` table is empty, it creates:

- One `ADMIN` account.
- One `OPERATOR` account.

The values are mapped by `application.yml` from:

- `SEED_ADMIN_EMAIL` -> `app.seed.admin-email`
- `SEED_ADMIN_PASSWORD` -> `app.seed.admin-password`
- `SEED_OPERATOR_EMAIL` -> `app.seed.operator-email`
- `SEED_OPERATOR_PASSWORD` -> `app.seed.operator-password`

Example configuration uses environment variables before first startup:

```bash
SEED_ADMIN_EMAIL="admin@example.com"
SEED_ADMIN_PASSWORD="<unique-policy-compliant-bootstrap-secret>"
SEED_OPERATOR_EMAIL="operator@example.com"
SEED_OPERATOR_PASSWORD="<unique-policy-compliant-bootstrap-secret>"
```

Angle-bracket placeholders are not literal passwords.

The seeder does **not** call `PasswordPolicyValidator`; it BCrypt-encodes the supplied seed password directly. It therefore cannot serve as a substitute for strong, reviewed environment values. The code also retains development fallback values, including weak example seed passwords, so production environments must always override all four variables.

The seeder runs only on an empty user table. It does not rotate or reset existing bootstrap users on later startups.

## 5. Mandatory Day-0 Production Checklist

Before the first boot:

1. Set strong, unique `SEED_ADMIN_PASSWORD` and `SEED_OPERATOR_PASSWORD` values in your deployment secret store or `.env`.
2. Confirm both passwords meet the 12–128-character policy and do not contain their account email/username or a common-password value.
3. Set secure `SEED_ADMIN_EMAIL` and `SEED_OPERATOR_EMAIL` values.
4. Start the application with an empty database and the `prod` profile.
5. Sign in at `/login` using the bootstrap `ADMIN` account.
6. Open `/security`.
7. Rotate the bootstrap password by calling `POST /api/auth/change-password`:

```http
POST /api/auth/change-password
Authorization: Bearer <bootstrap-admin-access-token>
Content-Type: application/json

{
  "currentPassword": "<bootstrap-password>",
  "newPassword": "<new-policy-compliant-private-password>"
}
```

The password change endpoint validates the current password, applies the password policy, rotates the password, revokes active sessions for the user, and returns `204 No Content`. It currently has no dedicated password-change form in `SecuritySettings.jsx`; the API or a future UI must be used.

8. Enroll TOTP MFA through `/security` or the API:

```http
POST /api/auth/mfa/setup
Authorization: Bearer <bootstrap-admin-access-token>
```

Then submit a code from the authenticator app:

```http
POST /api/auth/mfa/enable
Authorization: Bearer <bootstrap-admin-access-token>
Content-Type: application/json

{
  "code": "123456"
}
```

Store the one-time recovery codes securely and outside source control.

Repeat the bootstrap password and MFA handover with the bootstrap `OPERATOR` account if it is used immediately.

## 6. Day-2 Privileged Provisioning

A bootstrap or existing `ADMIN` can create either an `OPERATOR` or another `ADMIN` through:

```http
POST /api/admin/users
Authorization: Bearer <ROLE_ADMIN-access-token>
Content-Type: application/json

{
  "email": "operator@example.com",
  "password": "<temporary-policy-compliant-password>",
  "role": "OPERATOR"
}
```

Allowed roles in `AdminUserProvisionRequest` are `ADMIN` and `OPERATOR`, but the request field is typed as `User.Role`; sending `CUSTOMER` is accepted by Jackson because the enum includes `CUSTOMER`. The provisioning endpoint is intended for privileged accounts and documentation/operations should treat `CUSTOMER` provisioning through this endpoint as invalid. There is currently no controller-level explicit allow-list preventing `CUSTOMER` on this endpoint.

A successful request returns `201 Created` with:

```json
{
  "id": 42,
  "email": "operator@example.com",
  "role": "OPERATOR",
  "enabled": true,
  "createdAt": "<timestamp>"
}
```

### Admin authentication

Use placeholders and never paste real credentials into shell history or CI logs where avoidable:

```bash
read -rsp 'Admin password: ' ADMIN_PASSWORD; echo
curl --fail-with-body -X POST 'http://localhost:8080/api/auth/login' \
  -H 'Content-Type: application/json' \
  -c /tmp/lms.cookies \
  -d "{\"email\":\"admin@example.com\",\"password\":\"${ADMIN_PASSWORD}\"}"
unset ADMIN_PASSWORD
```

If MFA is enabled, the login response is an MFA challenge, not a final access session:

```bash
curl --fail-with-body -X POST 'http://localhost:8080/api/auth/mfa/verify' \
  -H 'Content-Type: application/json' \
  -c /tmp/lms.cookies \
  -d '{"mfaChallengeToken":"<mfa-challenge-token>","code":"<6-digit-code>"}'
```

Extract the access token from the final login or MFA response:

```bash
export ADMIN_ACCESS_TOKEN='<accessToken-from-json-response>'
```

If the environment enforces refresh-cookie CSRF/origin checks, include `X-Requested-With: XMLHttpRequest` and use the allowed origin. Access-protected provisioning uses the Bearer token.

### Provision an operator

```bash
curl --fail-with-body -X POST 'http://localhost:8080/api/admin/users' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{
    "email": "operator@example.com",
    "password": "<temporary-policy-compliant-password>",
    "role": "OPERATOR"
  }'
```

### Provision an admin

```bash
curl --fail-with-body -X POST 'http://localhost:8080/api/admin/users' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{
    "email": "new-admin@example.com",
    "password": "<temporary-policy-compliant-password>",
    "role": "ADMIN"
  }'
```

Both requests return `201 Created`. The new account is enabled immediately but should not retain the delivered temporary password.

## 7. New Operator or Admin First-Login Handover

1. The Admin delivers the temporary password over a secure, approved channel. Do not send it in email, chat, tickets, source control, or logs when a stronger handover method is available.
2. The user opens `/login`, signs in with the standard account form, and enters the MFA code if MFA was already enabled.
3. The role is not selected in the UI. The role comes from the server-generated JWT and `AuthResponse.role`.
4. The operator/admin navigates to `/security`.
5. Because `/security` does not currently provide a password-change form, call `POST /api/auth/change-password` with the current temporary password and a private replacement password.
6. Enroll TOTP through `POST /api/auth/mfa/setup`, then `POST /api/auth/mfa/enable`.
7. Store recovery codes securely and outside application data exports.
8. The password-change operation revokes all active sessions for that user. The user must sign in again.

## 8. Audit Trail

Every successful privileged provisioning action records:

- Event type: `ADMIN_USER_PROVISIONED`
- Actor: the authenticated admin principal
- Target: the newly provisioned email
- Result: `SUCCESS`
- Actor IP address where available
- User-Agent where available
- Message containing `role=OPERATOR` or `role=ADMIN`

View audit records as an Admin:

```bash
curl --fail-with-body 'http://localhost:8080/api/admin/audit-logs?page=0&size=25' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}"
```

Filter for provisioning events:

```bash
curl --fail-with-body 'http://localhost:8080/api/admin/audit-logs?page=0&size=25&eventType=ADMIN_USER_PROVISIONED' \
  -H "Authorization: Bearer ${ADMIN_ACCESS_TOKEN}"
```

The endpoint is restricted with `@PreAuthorize("hasRole('ADMIN')")`.

Rejected password-policy operations are also audited as `PASSWORD_REJECTED`; authentication failures and lockouts are written to the security audit store by the login protection services.

## 9. Troubleshooting

| Status | Meaning | Fix |
|---|---|---|
| `400 Bad Request` | Password policy failure or invalid role/request data | Use a policy-compliant 12–128-character password; use `OPERATOR` or `ADMIN` for privileged provisioning; verify email format and required JSON fields. |
| `403 Forbidden` | Caller is not a valid `ROLE_ADMIN`, CSRF/origin validation failed, or STOMP destination is unauthorized | Authenticate as an Admin, send the Bearer token, use an allowed origin and required anti-CSRF header for cookie operations, or subscribe/send only to an authorized STOMP destination. |
| `409 Conflict` | Duplicate email or an optimistic/concurrency conflict | Use a unique email or reload the latest entity and retry. Public registration duplicates a normalized email. |
| `423 Locked` | Account lockout after repeated failed login attempts | Wait for `Retry-After`, verify credentials, and review `ACCOUNT_LOCKED` security audit records. Do not bypass lockout through provisioning. |
| `429 Too Many Requests` | Authentication or API rate limit exceeded | Wait for `Retry-After`, reduce request frequency, and investigate automated retries or credential abuse. |
| `401 Unauthorized` | Missing, expired, revoked, or invalid access or MFA token | Sign in again, complete `/api/auth/mfa/verify` if required, or refresh the access token using the HttpOnly refresh cookie. |

Additional access checks:

- A `CUSTOMER` may read general APIs but cannot create/update operational inventory, order, or shipment data unless the controller explicitly allows it.
- An `OPERATOR` cannot provision users or view security audit logs.
- An `ADMIN` has the widest operational and provisioning permissions.
- Public `/api/auth/**` is not itself a privilege grant; protected controller methods still enforce role checks.
