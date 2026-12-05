# REST API Contract

The authentication contract is final for the MVP. The remaining endpoint inventory is a draft. Finalize each feature's contract before implementation.

All endpoints use `/api/v1` and return JSON (except any future file uploads).

| Feature | Method and endpoint | User |
|---|---|---|
| Customer sign-up | `POST /auth/register/customer` | Public |
| Worker sign-up | `POST /auth/register/worker` | Public |
| Login | `POST /auth/login` | Public |
| Current account | `GET /users/me` | Logged-in |
| Categories and skills | `GET /skills` | Public |
| Worker search | `GET /workers` | Public |
| Worker detail | `GET /workers/{workerId}` | Public |
| Update own worker profile | `PUT /workers/me` | Worker |
| Create a service request | `POST /service-requests` | Customer |
| View own service requests | `GET /service-requests/mine` | Customer |
| Create booking/invite workers | `POST /bookings` | Customer |
| View my bookings | `GET /bookings/mine` | Logged-in |
| Respond to assignment | `POST /bookings/{id}/assignments/{assignmentId}/respond` | Assigned worker |
| Interpret customer description | `POST /ai/interpret` | Customer |
| Get worker matches | `POST /matching/recommendations` | Customer |
| Verify a worker | `POST /admin/workers/{id}/verification` | Admin |

## Global API standards
- Send only DTOs; do not expose password hashes or internal secrets.
- Authentication required for protected operations. Authorization checks account role **and record ownership**.
- Validate identifiers, dates, price/ratings, worker count and text length server-side.
- Return predictable error codes/messages; don't return stack traces to clients.
- Use ISO-8601 for date/time values and agree on time zones.
- Page or limit worker searches; don't return an unbounded list.
- Backend is the authoritative source for job statuses, ratings, and availability.

## Authentication decisions

These four endpoints use the `/api/v1` base path and camelCase JSON. POST requests require an `application/json` object with exactly the fields shown. Each field is a required, non-null JSON string. Reject malformed JSON, duplicate or unexpected keys, missing fields, and incorrect types with `400 Bad Request`. Registration also returns `400` for invalid field values. Successful token and account responses use `Cache-Control: no-store`.

### Field validation and V1 mapping

Count characters as Unicode code points. Trimming removes leading and trailing whitespace.

| JSON field | V1 column | Validation and normalization |
|---|---|---|
| `fullName` | `users.full_name` | Trim and require 2–120 characters. |
| `email` | `users.email` | Trim, lowercase with locale-independent rules, and require a valid email address of at most 254 characters. Accept an ASCII dot-atom local part of at most 64 characters and a dotted domain with ASCII letter, digit, or hyphen labels of 1–63 characters. Dots separate nonempty atoms and labels. Hyphens cannot start or end a domain label. |
| `phone` | `users.phone_e164` | Normalize an Indian mobile number to `+91XXXXXXXXXX` using the rules below. |
| `password` | `users.password_hash` | Require at least 12 characters and at most 72 UTF-8 bytes. Use the input as supplied, without trimming or truncation. Store only the BCrypt hash and compare login passwords using BCrypt. |
| `city` | `worker_profiles.city` | Trim and require 1–120 characters. |
| `area` | `worker_profiles.area` | Trim and require 1–160 characters. |

Reject U+0000 in fields stored as PostgreSQL text. For phone input, trim surrounding whitespace and accept a 10-digit national number starting with `6`, `7`, `8`, or `9`. Accept it alone, after a single domestic leading `0`, or after `91` or `+91`. A country-code prefix may be followed by one ASCII space or hyphen. For example, `9876543210`, `09876543210`, `919876543210`, and `+91 9876543210` all yield `+919876543210`. Reject other country codes, prefixes, digit counts, non-ASCII digits, and additional separators, punctuation, or extensions. Phone ownership remains unverified in the MVP because there is no OTP check.

### Customer registration

`POST /api/v1/auth/register/customer` is public.

```json
{
  "fullName": "Example Customer",
  "email": "customer@example.test",
  "phone": "9876543210",
  "password": "<password meeting the validation rules>"
}
```

The server creates an `ACTIVE` user with role `CUSTOMER` and returns `201 Created` with the token response below. Farmers use this route.

### Worker registration

`POST /api/v1/auth/register/worker` is public.

```json
{
  "fullName": "Example Worker",
  "email": "worker@example.test",
  "phone": "+91 9876543211",
  "password": "<password meeting the validation rules>",
  "city": "Pune",
  "area": "Kothrud"
}
```

The server creates an `ACTIVE` user with role `WORKER` and a linked `worker_profiles` row with `verification_status = UNVERIFIED` in one transaction. Return `201 Created` with the token response after commit. A failed profile insert rolls back the user insert.

For either registration route, the backend owns `users.role` and `users.account_status`. Public admin registration is unavailable. Admin accounts are provisioned securely outside public signup and must satisfy V1 constraints.

Use `ux_users_email_lower` and `ux_users_phone_e164` as the final duplicate checks. If either index rejects an insert, including during concurrent registration, roll back the transaction and return `409 Conflict` with `ACCOUNT_CONFLICT`. Use the same response for either index.

### Login

`POST /api/v1/auth/login` is public and accepts credentials for existing customer, worker, and admin accounts.

```json
{
  "email": "worker@example.test",
  "password": "<account password>"
}
```

Normalize email and apply the field rules above. For a correctly shaped request, return the same generic `401 INVALID_CREDENTIALS` for invalid credential values, unknown email, or password mismatch. For an unknown email with valid field values, perform a BCrypt comparison against a dummy hash to reduce account enumeration through timing. Check status only after a successful password comparison. Return `403 ACCOUNT_INACTIVE` for `SUSPENDED` or `DEACTIVATED` and `200 OK` with a token for `ACTIVE`. Read the role from the user's database row.

### Token response and authentication

Both registration endpoints and login return this exact response shape:

```json
{
  "accessToken": "<signed JWT>",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

Sign stateless JWTs using HS256. Read a Base64-encoded key from the `JWT_SECRET` environment variable. Require at least 32 cryptographically random bytes (256 bits) after decoding. Fail startup if the key is missing, malformed, or too short. The secret has no hardcoded or default value.

| Claim | Type and value |
|---|---|
| `sub` | Decimal string representation of the immutable `users.id` (for example, `"42"`). |
| `role` | String snapshot of `users.role` at issue time, one of `CUSTOMER`, `WORKER`, or `ADMIN`. |
| `iat` | Integer issuance time in Unix seconds. |
| `exp` | Integer expiry time in Unix seconds, `iat + 3600`. |

Clients send `Authorization: Bearer <token>` on protected requests. Verify the HS256 signature, required claims, and expiry. A missing, invalid, or expired token or an unknown subject returns `401 UNAUTHORIZED` with `WWW-Authenticate: Bearer`. On every authenticated request, load the current account by `sub` and use the database status and role for authorization. Return `403 ACCOUNT_INACTIVE` for a suspended or deactivated account and `403 FORBIDDEN` when the current role or ownership gives insufficient permission.

Tokens expire after 60 minutes. There are no refresh tokens. Logout clears the client token. An issued token can still be used until expiry if the account remains active.

### Current account

`GET /api/v1/users/me` requires a valid bearer token and an active account. Send no request body. Any active role can retrieve its own account. Return `200 OK` with the account identified by the token subject.

```json
{
  "id": "42",
  "fullName": "Example Worker",
  "email": "worker@example.test",
  "phone": "+919876543211",
  "role": "WORKER",
  "accountStatus": "ACTIVE",
  "workerProfile": {
    "city": "Pune",
    "area": "Kothrud",
    "verificationStatus": "UNVERIFIED"
  }
}
```

`id` is the decimal string representation of `users.id`. `accountStatus` and `workerProfile.verificationStatus` come from `users.account_status` and `worker_profiles.verification_status`. A worker response includes the summary from its linked profile. Customer and admin responses omit `workerProfile`.

The account response returns the caller's own phone. Public endpoints omit phone numbers. The booking exception applies only to the customer phone and the authenticated worker on their own confirmed assignment. The assignment must be `CONFIRMED`, `IN_PROGRESS`, `COMPLETION_PENDING`, or `COMPLETED`. Invited, rejected, or cancelled workers cannot see it. Acceptance by another worker on a group booking does not grant access.

### Status codes and errors

| Endpoint | Success | Expected error statuses |
|---|---|---|
| `POST /api/v1/auth/register/customer` | `201` | `400` invalid request, `409` duplicate account |
| `POST /api/v1/auth/register/worker` | `201` | `400` invalid request, `409` duplicate account |
| `POST /api/v1/auth/login` | `200` | `400` malformed request, `401` invalid credentials, `403` inactive account after credential verification |
| `GET /api/v1/users/me` | `200` | `401` missing or invalid authentication, `403` inactive account |

Every error uses this JSON shape. `details` is an array of field issues for `400` and an empty array for all other statuses.

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Invalid request.",
    "details": [
      { "field": "phone", "code": "INVALID_VALUE" }
    ]
  }
}
```

Each issue has `field` set to the contract's camelCase field name or `null` for a body-level error. Issue codes are `INVALID_JSON` (invalid or missing object, or duplicate key), `UNEXPECTED_FIELD`, `REQUIRED` (missing or null field), `INVALID_TYPE`, and `INVALID_VALUE`. Use these error codes and messages:

| HTTP status | Error code | Message |
|---|---|---|
| `400` | `VALIDATION_ERROR` | Invalid request. |
| `401` | `INVALID_CREDENTIALS` | Invalid email or password. |
| `401` | `UNAUTHORIZED` | Authentication required. |
| `403` | `ACCOUNT_INACTIVE` | This account is inactive. |
| `403` | `FORBIDDEN` | Access denied. |
| `409` | `ACCOUNT_CONFLICT` | An account already uses that email or phone number. |

Error bodies omit submitted values, credentials, stack traces, SQL details, and internal exception messages.
