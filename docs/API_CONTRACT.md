# REST API Contract

The authentication and worker profile/discovery contracts are final for the MVP. The other endpoints in the inventory are drafts.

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
| Read own worker profile | `GET /workers/me` | Worker |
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

## Worker profile and discovery

All routes in this section use `/api/v1`. The three public GET routes ignore bearer tokens and always use public DTOs. Both `/workers/me` routes require an active authenticated account with the current database role `WORKER`. Resolve the profile by `worker_profiles.user_id = users.id` using the bearer token subject. Match the literal `/workers/me` route before `/workers/{workerId}`.

Every database ID is a positive base-10 string with no leading zeros, up to PostgreSQL's signed BIGINT maximum (`9223372036854775807`). This applies to JSON fields, path values, and ID filters. `workerId` is `worker_profiles.id`. `userId` is `users.id` and corresponds to `id` from `/users/me`. Use the worker profile ID in public detail links and `worker_skills.worker_id`. Public responses omit `userId`.

GET requests have no body. Query keys are case-sensitive. Reject unknown or repeated query keys and invalid values. Only the two list routes accept query keys.

### Pagination

Both list routes use one-based integer query parameters `page` (default `1`, range `1–2147483647`) and `pageSize` (default `20`, range `1–100`). Accept decimal digits with no leading zeros. Both return `items` and a `pagination` object containing numeric `page`, `pageSize`, `totalItems`, and `totalPages`. Count after filtering and before pagination. `totalPages` is `ceil(totalItems / pageSize)`. A valid page beyond the results returns `200` and an empty `items` array with the actual totals. Read page data and counts from the same database snapshot for a response. Changes between requests can shift page boundaries.

### GET /api/v1/skills

Public catalog of active skills with active parent categories. Accept optional `categoryId` along with the pagination parameters. A well-formed category ID that is unknown or inactive returns an empty result. Order by case-insensitive category name, numeric category ID, case-insensitive skill name, then numeric skill ID, all ascending.

Return `200 OK`:

```json
{
  "items": [
    {
      "skillId": "31",
      "name": "Plumbing",
      "category": {
        "categoryId": "7",
        "name": "Home Services",
        "slug": "home-services"
      }
    }
  ],
  "pagination": { "page": 1, "pageSize": 20, "totalItems": 1, "totalPages": 1 }
}
```

Map `skillId` and the skill's `name` to `skills.id` and `skills.name`. Join `skills.category_id` to `service_categories.id` and map `categoryId`, `name`, and `slug` to the category row. Clients can derive category choices from distinct `categoryId` values across the catalog pages. Categories with no active skills have no items.

### GET /api/v1/workers

Search the public directory. A worker is discoverable only when all of these conditions hold:

- The profile joins to a user with `users.role = WORKER` and `users.account_status = ACTIVE`.
- `worker_profiles.verification_status` is `UNVERIFIED`, `PENDING`, or `VERIFIED`. Show the stored label accurately. A worker does not become verified through discovery or profile edits.
- At least one `worker_skills` row links the profile to an active skill in an active category.

In addition to pagination, accept these optional filters. Combine supplied filters with AND.

| Query key | Accepted value and matching |
|---|---|
| `categoryId` | Match an active assigned skill in this active category. |
| `skillId` | Match this active assigned skill. When combined with `categoryId`, the same skill must satisfy both. |
| `city` | Trimmed 1–120 characters. Case-insensitive exact match against `worker_profiles.city`. |
| `area` | Trimmed 1–160 characters. Case-insensitive exact match against `worker_profiles.area`. |
| `q` | Trimmed 1–120 characters. Case-insensitive literal substring match against `users.full_name` or the name of an active assigned skill or category. For a skill/category name match, use the assignment that satisfies any supplied `categoryId` and `skillId`. Characters such as `%` and `_` are literal. |
| `verifiedOnly` | Accept the literal `true` or `false`. Default `false`. Only `true` narrows results to `VERIFIED`. |

A well-formed unknown or inactive category or skill filter returns an empty result. Treat an incompatible category and skill pair the same way. Sort workers by `lower(users.full_name)` ascending, then by `worker_profiles.id` ascending as a numeric tie-breaker. No ranking score or alternate sort is offered in this milestone.

Filter, count, and page a set containing one row per worker profile. Use an existence check or a distinct worker-ID set for skill/category matches so a worker who matches more than one skill occupies exactly one row and contributes exactly one to `totalItems`. Populate skills after selecting the worker page. Each worker's `skills` array contains all their active assigned skills in active categories, using the catalog item shape and order above.

Return `200 OK`:

```json
{
  "items": [
    {
      "workerId": "58",
      "fullName": "Example Worker",
      "bio": "Household tap and pipe repairs.",
      "experienceYears": 4,
      "rateAmount": 450.00,
      "rateUnit": "JOB",
      "currencyCode": "INR",
      "city": "Pune",
      "area": "Kothrud",
      "verificationStatus": "UNVERIFIED",
      "skills": [
        {
          "skillId": "31",
          "name": "Plumbing",
          "category": { "categoryId": "7", "name": "Home Services", "slug": "home-services" }
        }
      ],
      "rating": null
    }
  ],
  "pagination": { "page": 1, "pageSize": 20, "totalItems": 1, "totalPages": 1 }
}
```

The public response exposes location only as `city` and `area`. Omit contact info, exact coordinates, and service radius. The bio is a public service description and must not contain private contact or location details. `rating: null` means unrated. Omit review counts, distance, completed jobs, reliability, and availability. Experience is self-reported. A missing rate is represented by `rateAmount: null` and `rateUnit: null`, with `currencyCode: "INR"`.

### GET /api/v1/workers/{workerId}

Public detail. Return `200 OK` with exactly one worker object of the same shape as an item from `GET /workers`, without the pagination wrapper. Apply the same baseline discovery conditions. A well-formed ID returns the same `404 WORKER_NOT_FOUND` for an absent or undiscoverable profile, including a non-worker user, an inactive account, a rejected profile, or a profile without an active skill in an active category. Malformed IDs return `400` with field `workerId`.

### GET /api/v1/workers/me

Return `200 OK` with the owner's profile, even if the profile is incomplete or rejected and therefore absent from public discovery. A worker account with no linked profile gets `404 WORKER_NOT_FOUND`. Account contact details remain available separately from `GET /users/me`.

```json
{
  "workerId": "58",
  "userId": "42",
  "fullName": "Example Worker",
  "bio": "Household tap and pipe repairs.",
  "experienceYears": 4,
  "rateAmount": 450.00,
  "rateUnit": "JOB",
  "currencyCode": "INR",
  "city": "Pune",
  "area": "Kothrud",
  "latitude": null,
  "longitude": null,
  "serviceRadiusKm": 10.00,
  "verificationStatus": "UNVERIFIED",
  "skillIds": ["31"],
  "inactiveSkillIds": []
}
```

Both ID arrays sort by numeric skill ID ascending. `skillIds` lists all current links. `inactiveSkillIds` is the subset whose skill or parent category is now inactive, so the editor can tell the worker which choices must be removed or replaced. Empty arrays are returned as `[]`. Both owner routes send `Cache-Control: no-store`.

### PUT /api/v1/workers/me

Accept `application/json` with exactly the fields below. All keys are required for full replacement. Only `bio`, the price pair, and the coordinate pair may be `null`. Reject malformed JSON, duplicate keys, extra fields, missing fields, and incorrect types. `workerId`, `userId`, `fullName`, `verificationStatus`, `currencyCode`, and `inactiveSkillIds` are read-only and rejected if sent.

```json
{
  "bio": "Household tap and pipe repairs.",
  "experienceYears": 4,
  "rateAmount": 450.00,
  "rateUnit": "JOB",
  "city": " Pune ",
  "area": " Kothrud ",
  "latitude": 18.507400,
  "longitude": 73.807700,
  "serviceRadiusKm": 10.00,
  "skillIds": ["31"]
}
```

| JSON field | V1 mapping | Validation and response rules |
|---|---|---|
| `workerId`, `userId`, `fullName` | `worker_profiles.id`, `worker_profiles.user_id`, `users.full_name` | Read-only. Only the owner response contains `userId`. |
| `bio` | `worker_profiles.bio` | String of at most 2000 Unicode code points, or `null`. |
| `experienceYears` | `worker_profiles.experience_years` | JSON integer, 0–80 inclusive. |
| `rateAmount`, `rateUnit` | `worker_profiles.rate_amount`, `worker_profiles.rate_unit` | Both null or both set. Amount is a JSON decimal number greater than 0, up to 9999999999.99, at most 2 decimal places for `numeric(12,2)`. Unit is exactly `HOUR`, `DAY`, or `JOB`. |
| `currencyCode` | `worker_profiles.currency_code` | Read-only string `INR`, including when the rate is null. |
| `city`, `area` | `worker_profiles.city`, `worker_profiles.area` | Trim strings before storing. City requires 1–120 Unicode code points and area 1–160. |
| `latitude`, `longitude` | `worker_profiles.latitude`, `worker_profiles.longitude` | Both null or both set. Decimal numbers, at most 6 decimal places. Latitude −90 to 90 and longitude −180 to 180, inclusive. Owner responses only. |
| `serviceRadiusKm` | `worker_profiles.service_radius_km` | Decimal number greater than 0 and at most 200, with at most 2 decimal places. Owner responses only. |
| `verificationStatus` | `worker_profiles.verification_status` | Read-only `UNVERIFIED`, `PENDING`, `VERIFIED`, or `REJECTED`. |
| `skillIds` | `worker_skills.skill_id` for the current `worker_profiles.id` | Array of ID strings. Dedupe valid IDs and reject the entire request if any ID is unknown or its skill or category is inactive. Empty array is valid and makes the profile undiscoverable. |
| `inactiveSkillIds` | Linked `skills.id` with `skills.is_active = false` or parent `service_categories.is_active = false` | Owner read-only subset of `skillIds`. |

Reject U+0000 in text and query values. Parse decimal fields exactly from JSON before passing them to PostgreSQL. Accept plain decimal notation only, and reject excess fractional digits, including trailing zeros beyond the limit, with `400 INVALID_VALUE` for the field. Never round or truncate to fit the SQL column. For a half-null pair, report `INVALID_VALUE` on the null field. Invalid ID elements use field `skillIds` with `INVALID_TYPE` for a non-string element or `INVALID_VALUE` for a malformed, unknown, or inactive ID.

Run ownership checks, catalog validation, profile update, and full replacement of the worker's skill set in one transaction. Lock and recheck the owning user, then lock the profile to serialize saves. Validate active categories and skills under row locks held through commit so a concurrent deactivation cannot invalidate the check. Acquire category locks before skill locks and order locks within each set by numeric ID. Delete deselected links, add missing links, and preserve unchanged links and their creation timestamps. Maintain `worker_profiles.updated_at` and leave `verification_status` untouched. Roll back profile and skill changes on any failure. Return `200 OK` with the same owner profile shape as `GET /workers/me` after commit.

### Worker API errors

Reuse the [authentication error envelope and field issue codes](#status-codes-and-errors). For validation errors, `field` is the public path, query, or body field name, or `null` for a body-level problem or unknown key. An authenticated non-worker gets `403 FORBIDDEN`. Use the same `401 UNAUTHORIZED` (with `WWW-Authenticate: Bearer`) and `403 ACCOUNT_INACTIVE` rules as the authentication contract. For any `404` listed below, return `{"error":{"code":"WORKER_NOT_FOUND","message":"Worker profile not found.","details":[]}}`. Never include internal errors or an undiscoverable profile's status in that response.

| Endpoint | Success | Expected error statuses |
|---|---|---|
| `GET /api/v1/skills` | `200` | `400` |
| `GET /api/v1/workers` | `200` | `400` |
| `GET /api/v1/workers/{workerId}` | `200` | `400`, `404` |
| `GET /api/v1/workers/me` | `200` | `400`, `401`, `403`, `404` |
| `PUT /api/v1/workers/me` | `200` | `400`, `401`, `403`, `404` |

### Initial catalog and scheduling

Plan a future data-only Flyway V2 to seed these active categories and skills:

| Category | Slug | Initial skills |
|---|---|---|
| Home Services | `home-services` | Plumbing, Electrical, Cleaning, Painting, Repair |
| Agriculture | `agriculture` | Harvesting, Sowing, Weeding |

Let PostgreSQL generate IDs. Resolve the category foreign key by slug and identify a skill by its category and case-insensitive name. Preserve existing records and activity flags. Review conflicting existing category names or slugs before implementing the seed. V2 adds no tables or worker assignments. Availability scheduling is a separate task that requires the approved `worker_schedules` and `worker_time_off` tables. Discovery describes advertised services and does not confirm availability for a job.
