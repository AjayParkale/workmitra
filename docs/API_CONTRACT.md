# REST API Contract

The authentication, worker profile/discovery, and worker availability contracts are final for the MVP. The individual booking, quotation and job completion contract is also final for the MVP. Other endpoints in the inventory are drafts.

All endpoints use `/api/v1` and return JSON except for empty `204 No Content` responses and any future file uploads.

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
| Read weekly schedule | `GET /workers/me/schedules` | Worker |
| Replace weekly schedule | `PUT /workers/me/schedules` | Worker |
| List current and upcoming time off | `GET /workers/me/time-off` | Worker |
| Create time off | `POST /workers/me/time-off` | Worker |
| Delete time off | `DELETE /workers/me/time-off/{timeOffId}` | Worker |
| Create a service request | `POST /service-requests` | Customer |
| View own service requests | `GET /service-requests/mine` | Customer |
| Create an individual booking | `POST /bookings` | Customer |
| View my bookings | `GET /bookings/mine` | Customer or worker |
| Read booking detail | `GET /bookings/{bookingId}` | Customer or assigned worker |
| Respond to assignment | `POST /bookings/{bookingId}/assignments/{assignmentId}/respond` | Assigned worker |
| Propose quotation | `POST /bookings/{bookingId}/assignments/{assignmentId}/quotations` | Assigned worker |
| Respond to quotation | `POST /quotations/{quotationId}/respond` | Customer |
| Start work | `POST /bookings/{bookingId}/assignments/{assignmentId}/start` | Assigned worker |
| Report completion | `POST /bookings/{bookingId}/assignments/{assignmentId}/complete` | Assigned worker |
| Respond to completion | `POST /bookings/{bookingId}/assignments/{assignmentId}/completion/respond` | Customer |
| Cancel booking | `POST /bookings/{bookingId}/cancel` | Customer or assigned worker, subject to state |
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

## Worker availability

All five owner routes require `Authorization: Bearer <token>` with a valid JWT. Load the current database account by the authenticated subject and require `ACTIVE` and `WORKER`. Resolve `worker_profiles.user_id = users.id` and scope every operation to that profile's ID. Profile completeness and verification status do not affect owner access. Send `Cache-Control: no-store` on every response, including errors and DELETE. Task 04B must apply the owner role and cache rules to these nested paths and add DELETE to the CORS allowed methods.

Use the [worker ID rules](#worker-profile-and-discovery) for every database ID, including `scheduleId` and `timeOffId`. Only GET time-off accepts query parameters. Reject unexpected or repeated query keys, including repeated identical values. GET and DELETE require an empty body. PUT and POST require an `application/json` object. Reject unknown fields at every level, duplicate JSON keys, missing required values, invalid types and U+0000 in text. These violations return `400 VALIDATION_ERROR`.

### GET /api/v1/workers/me/schedules

Request without query parameters or body.

```http
GET /api/v1/workers/me/schedules HTTP/1.1
Authorization: Bearer <token>
```

Return `200 OK` with the full active week sorted by `dayOfWeek ASC, startTime ASC`, then numeric `scheduleId ASC`. Each ID is `worker_schedules.id`. An empty week returns `{"slots":[]}`.

```json
{
  "slots": [
    {"scheduleId":"9","dayOfWeek":1,"startTime":"08:00","endTime":"12:00"},
    {"scheduleId":"10","dayOfWeek":1,"startTime":"12:00","endTime":"16:00"},
    {"scheduleId":"11","dayOfWeek":7,"startTime":"20:00","endTime":"24:00"}
  ]
}
```

### PUT /api/v1/workers/me/schedules

Replace the entire week. The required `slots` array may be empty to clear all shifts. Each object requires exactly the three fields shown. The backend sets `is_active = true` for every saved slot. Reject client-supplied IDs, activity flags and timestamps. Example request body with the shared bearer and JSON headers.

```json
{
  "slots": [
    {"dayOfWeek":7,"startTime":"20:00","endTime":"24:00"},
    {"dayOfWeek":1,"startTime":"08:00","endTime":"12:00"},
    {"dayOfWeek":1,"startTime":"12:00","endTime":"16:00"}
  ]
}
```

Return `200 OK` after commit with the same sorted body as the GET example above for these saved IDs. An empty schedule prevents booking. Existing discovery rules still apply. Public discovery and worker profiles omit availability, and time-off reasons always remain private.

- Use Asia/Kolkata local time. `dayOfWeek` is an integer from 1 (Monday) through 7 (Sunday). Multiple shifts per day are valid. Split overnight shifts at midnight.
- Require exact `HH:mm` strings. Accept `startTime` from `00:00` through `23:59` and `endTime` from `00:01` through `24:00`, inclusive. Validate as minutes since midnight (0–1440), with start strictly before end. Preserve 1440 through database reads and writes. Java `LocalTime` cannot represent `24:00`.
- Use half-open intervals `[start, end)`. Allow adjacency. Reject any same-day overlap, including duplicate slots, with `400` on `slots`.
- Under the write locks below, diff the submitted and stored sets by weekday, start and end. Preserve unchanged rows, IDs, `created_at` and `updated_at`. Delete removed slots before inserting new ones. Roll back the entire replacement on failure.

### GET /api/v1/workers/me/time-off

Example request without body. Only the case-sensitive [pagination](#pagination) parameters are accepted.

```http
GET /api/v1/workers/me/time-off?page=1&pageSize=20 HTTP/1.1
Authorization: Bearer <token>
```

Return `200 OK` with the owner's periods where `end_at > now()`, including ongoing periods (`start_at <= now() < end_at`). Use the same snapshot and reference time for the count and page. Sort by `startAt ASC` then numeric `timeOffId ASC` before paging. Default to page 1 and 20 items per page, maximum 100. Apply the existing integer formats, page bounds, totals and empty-page behavior.

```json
{
  "items": [
    {"timeOffId":"27","startAt":"2030-06-03T09:00:00+05:30","endAt":"2030-06-03T12:00:00+05:30","reason":"Appointment"},
    {"timeOffId":"28","startAt":"2030-06-03T12:00:00+05:30","endAt":"2030-06-03T14:00:00+05:30","reason":null}
  ],
  "pagination":{"page":1,"pageSize":20,"totalItems":2,"totalPages":1}
}
```

### POST /api/v1/workers/me/time-off

Create one period. Example request and `201 Created` response after commit.

```json
{"startAt":"2030-06-03T03:30:00Z","endAt":"2030-06-03T12:00:00+05:30","reason":"  Appointment  "}
```

```json
{"timeOffId":"27","startAt":"2030-06-03T09:00:00+05:30","endAt":"2030-06-03T12:00:00+05:30","reason":"Appointment"}
```

- Require `startAt` and `endAt` as ISO-8601 timestamp strings with explicit offsets (`+05:30`, `Z` or another valid offset). Reject offset-free timestamps. Compare instants and store finite `timestamptz` values. GET and POST always return ISO-8601 timestamps in Asia/Kolkata with offset `+05:30`, regardless of input offset. `timeOffId` is `worker_time_off.id`.
- Require `startAt < endAt` and `endAt > now()`. A period may already have started. Return `400` on `endAt` for either failed comparison.
- Optional `reason` accepts a string or null. Trim surrounding whitespace, normalize missing, empty or whitespace-only values to null and enforce at most 500 Unicode code points after trimming. Always include `reason` in owner responses.
- Time off overrides regular shifts. Allow adjacent periods. Under the write locks, check all existing periods for this worker using `existing.start_at < new.end_at AND existing.end_at > new.start_at`. Return `409 Conflict` for any overlap, including exact duplicates.

### DELETE /api/v1/workers/me/time-off/{timeOffId}

```http
DELETE /api/v1/workers/me/time-off/27 HTTP/1.1
Authorization: Bearer <token>
```

Delete by both ID and owner profile ID. Return `204 No Content` with no response body after commit. A malformed ID returns `400` on `timeOffId`. An absent or foreign record returns the same `404 TIME_OFF_NOT_FOUND`. Editing uses DELETE followed by POST as separate transactions.

### Availability errors

All routes use the [existing error envelope and issue codes](#status-codes-and-errors). Return `401` with `WWW-Authenticate: Bearer` for missing, invalid or expired credentials or an unknown subject. Check account status before role. A missing linked profile returns `404 WORKER_NOT_FOUND`.

| Route | Success | Expected errors |
|---|---|---|
| GET schedules | 200 | 400, 401, 403, 404 |
| PUT schedules | 200 | 400, 401, 403, 404 |
| GET time-off | 200 | 400, 401, 403, 404 |
| POST time-off | 201 | 400, 401, 403, 404, 409 |
| DELETE time-off/{timeOffId} | 204 | 400, 401, 403, 404 |

Use the public field name for known fields, including slot fields. Use null for unknown keys and body-level issues. Report malformed JSON or duplicate keys as `INVALID_JSON`, unexpected keys or forbidden bodies as `UNEXPECTED_FIELD` and repeated pagination keys as `INVALID_VALUE`. Examples below are individual response bodies.

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":null,"code":"INVALID_JSON"}]}}
```

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":"slots","code":"INVALID_VALUE"}]}}
```

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":"pageSize","code":"INVALID_VALUE"}]}}
```

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":"startAt","code":"INVALID_VALUE"}]}}
```

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":"timeOffId","code":"INVALID_VALUE"}]}}
```

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":null,"code":"UNEXPECTED_FIELD"}]}}
```

```json
{"error":{"code":"UNAUTHORIZED","message":"Authentication required.","details":[]}}
```

```json
{"error":{"code":"ACCOUNT_INACTIVE","message":"This account is inactive.","details":[]}}
```

```json
{"error":{"code":"FORBIDDEN","message":"Access denied.","details":[]}}
```

```json
{"error":{"code":"WORKER_NOT_FOUND","message":"Worker profile not found.","details":[]}}
```

```json
{"error":{"code":"TIME_OFF_NOT_FOUND","message":"Time off not found.","details":[]}}
```

```json
{"error":{"code":"TIME_OFF_CONFLICT","message":"Time off overlaps an existing period.","details":[]}}
```

### Task 04B persistence plan

Use the approved [weekly schedule](DATABASE_SCHEMA.md#6-worker_schedules) and [time-off](DATABASE_SCHEMA.md#7-worker_time_off) definitions for Flyway V3. Enable PostgreSQL `btree_gist` before creating the active schedule exclusion constraint. Keep the minute precision checks, half-open integer ranges, finite timestamp checks, foreign keys, indexes and audit timestamps. Map camelCase fields to their snake_case columns and use `worker_profiles.id` for both `worker_id` foreign keys.

For PUT schedules, POST time-off and DELETE time-off, use one READ COMMITTED transaction per request. Lock the authenticated `users` row with `FOR UPDATE`, recheck status and role, then lock its `worker_profiles` row with `FOR UPDATE`. Read the current availability and perform validation and writes under those locks through commit. The time-off unique key covers identical periods only. The locked overlap check serializes competing writes and handles partial overlaps. Map an exact-period uniqueness violation to the same `409 TIME_OFF_CONFLICT`. Map a schedule exclusion violation to the same `400` on `slots`.

## Individual bookings, quotations and completion

Task 05A covers one customer, one service request and one assignment per booking attempt. The [approved schema](DATABASE_SCHEMA.md#8-service_requests) governs persistence. The [booking rules](BUSINESS_RULES.md#booking-workflow) govern the workflow. All paths below are relative to `/api/v1`.

### Common protocol

Require a bearer token, a current ACTIVE account and the role in the inventory. Check authentication and account status before role, then validate input, establish ownership, and check state and business guards. Use the [authentication errors](#status-codes-and-errors), including `WWW-Authenticate: Bearer` on 401. For these routes return 404 for inaccessible resource IDs even where the general ownership rule would return 403. Apply `Cache-Control: no-store` to success and error responses, including security filter responses. Match the literal `/bookings/mine` before `/bookings/{bookingId}` in routing and authorization.

Use the [worker ID rules](#worker-profile-and-discovery) for every ID, including path variables. IDs are strings. All POST bodies are a single `application/json` object, including actions with body `{}`. GET has an empty body. Only history accepts query parameters. Reject unknown keys, duplicate JSON keys at any depth, trailing JSON, unexpected bodies, repeated parameters and type coercion. Reject invalid Unicode and U+0000. Use the [field issues](#status-codes-and-errors) and [availability error conventions](#availability-errors). Required fields are non-null. Optional fields may be omitted or null unless specified. Trim free text using the worker profile rules and count Unicode code points. Enums and IDs are exact. Responses include every shown key, including nulls and empty arrays.

Use plain JSON decimal numbers, no exponent or rounding. Money is INR `numeric(12,2)`, 0 through 9999999999.99 inclusive, at most two fractional digits even for trailing zeros. Serialize with two places. Coordinates use the [profile precision and ranges](#put-apiv1workersme), with both present or both absent. Reject a half pair on the missing or null field. Timestamps use ISO 8601 with explicit offset. Return all instants in `+05:30` with seconds and up to six fractional digits when needed. Use database time captured after locking for action timestamps and the associated events. Never take actor, status, audit timestamps or payment state from clients.

### POST /service-requests

Customer confirms the requirements by submitting the form. Example request and 201 response.

```json
{
  "description":"Repair the kitchen pipe",
  "skillId":"31",
  "workType":"HOME_SERVICE",
  "workersRequired":1,
  "startAt":"2030-06-03T08:00:00+05:30",
  "endAt":"2030-06-04T17:00:00+05:30",
  "dailyStartTime":"08:00",
  "dailyEndTime":"17:00",
  "budgetAmount":900.00,
  "address":"12 River Road, Pune",
  "latitude":null,
  "longitude":null
}
```

```json
{
  "serviceRequestId":"41",
  "status":"OPEN",
  "requirementsConfirmedAt":"2030-05-30T10:00:00+05:30",
  "description":"Repair the kitchen pipe",
  "skillId":"31",
  "workType":"HOME_SERVICE",
  "workersRequired":1,
  "startAt":"2030-06-03T08:00:00+05:30",
  "endAt":"2030-06-04T17:00:00+05:30",
  "dailyStartTime":"08:00",
  "dailyEndTime":"17:00",
  "budgetAmount":900.00,
  "currencyCode":"INR",
  "address":"12 River Road, Pune",
  "latitude":null,
  "longitude":null
}
```

| Input | `service_requests` column | Validation |
|---|---|---|
| description, address | description, address | Required strings, respectively 10–4000 and 5–500 characters after trimming. Keep contact and location details out of the description. |
| skillId | skill_id | Required active skill in an active category. Unknown or inactive is 400 on skillId. |
| workType | work_type | Required `HOME_SERVICE` for `home-services` or `AGRICULTURAL` for `agriculture` in V2. Reject a mismatch or unsupported category on workType. |
| workersRequired | workers_required | Required JSON integer exactly 1 for either work type. |
| startAt, endAt | start_at, end_at | Required finite timestamps, strict calendar dates, `YYYY-MM-DDTHH:mm:00Z` or the same with `±HH:mm` instead of Z. Require minute precision, start strictly in the future and end strictly later. Report order errors on endAt. |
| dailyStartTime, dailyEndTime | daily_start_time, daily_end_time | Required local `HH:mm`, start 00:00–23:59, end 00:01–24:00, start strictly earlier. Report ordering errors on dailyEndTime. |
| budgetAmount | budget_amount | Optional indicative total. Does not cap a quotation. |
| latitude, longitude | latitude, longitude | Optional paired private coordinates. |

Set `customer_id` from the authenticated user, `requirements_confirmed_at` to submission time, `currency_code` to INR and `status` explicitly to OPEN. Generate `id` as serviceRequestId. No draft or edit endpoint. Submitted requirements are immutable, including after confirmation. Changed requirements require a new service request.

Use Asia/Kolkata for all calendar calculations. For each local date intersecting the half-open overall period, intersect that period with the date's half-open daily window. Interpret 24:00 as the next midnight and preserve it in the daily time column and DTO. Reject an empty intersection on any such date with 400 on endAt. A midnight end excludes the following date. The example has two work intervals, 08:00–17:00 on each date, and a single continuous reservation including the night. Never skip dates or substitute a different daily window.

### POST /bookings

```json
{"serviceRequestId":"41","workerId":"72"}
```

Both fields are required. Resolve the customer's own confirmed OPEN request and the selected `worker_profiles.id`. Reject a group request or fulfilled request. Recheck the start, skill, worker eligibility and availability under locks. Create `bookings.service_request_id` with status REQUESTED, and `booking_workers.booking_id` and `worker_id` with response PENDING and assignment INVITED. Set invited_at and audit times, leave response, reservation, start and cancellation fields null. Set request status to BOOKING_IN_PROGRESS. Return 201 with the booking detail. The invitation holds no reservation.

The frontend submits the two POSTs as one user flow, retaining serviceRequestId before the second call. A failed booking transaction leaves the OPEN request available. Retry only POST /bookings with the same ID and an eligible worker. After rejection or cancellation, retry a reopened request only after rechecking the booking dates, worker eligibility, daily coverage, time off and reservation conflicts under locks. Require a future start and a valid work interval on every local date. Create new booking and assignment IDs. Preserve every prior attempt and its partial-work history, including start times, quotations, completion reports, disputes and events. A duplicate active attempt returns 409, even with a different worker. After a lost booking response, inspect history by serviceRequestId before retrying. Reconcile other uncertain writes with detail before repeating them.

**Known MVP limitation.** The approved schema has no idempotency key. A lost service-request response before the ID is received cannot be reconciled via booking history. The draft `GET /service-requests/mine` is outside these eleven routes. Do not automatically replay the first POST. A deliberate fresh submission can leave an unused OPEN request. Duplicate protection is per request ID, not across similar descriptions. No automatic expiry, request deletion or abandoned-request cleanup is specified.

### GET /bookings/mine

Customers see their own attempts. Workers see attempts containing their assignment, including declined and cancelled invitations. Filter by ownership before counting. Accept only `page` and `pageSize` with the [pagination contract](#pagination). Sort by `bookings.created_at DESC, bookings.id DESC` using numeric IDs. Use one read-only REPEATABLE READ snapshot for count and page. Return 200.

```json
{
  "items":[{
    "bookingId":"51","serviceRequestId":"41","status":"REQUESTED",
    "createdAt":"2030-05-30T10:01:00+05:30","skillId":"31",
    "startAt":"2030-06-03T08:00:00+05:30","endAt":"2030-06-04T17:00:00+05:30",
    "assignmentId":"61","workerId":"72","responseStatus":"PENDING","assignmentStatus":"INVITED"
  }],
  "pagination":{"page":1,"pageSize":20,"totalItems":1,"totalPages":1}
}
```

### GET /bookings/{bookingId} and mutation responses

Return 200 for detail and the same complete detail shape for every successful booking mutation, with the status code below. Read a consistent snapshot. For mutations build the result in the write transaction and send it only after commit. Example immediately after booking creation.

```json
{
  "bookingId":"51","status":"REQUESTED","createdAt":"2030-05-30T10:01:00+05:30","cancelledAt":null,
  "serviceRequest":{
    "serviceRequestId":"41","skillId":"31","workType":"HOME_SERVICE","workersRequired":1,
    "description":"Repair the kitchen pipe","startAt":"2030-06-03T08:00:00+05:30",
    "endAt":"2030-06-04T17:00:00+05:30","dailyStartTime":"08:00","dailyEndTime":"17:00",
    "budgetAmount":900.00,"currencyCode":"INR","address":"12 River Road, Pune",
    "latitude":null,"longitude":null,"customerPhone":"+919876543210"
  },
  "assignments":[{
    "assignmentId":"61","workerId":"72","workerName":"Example Worker",
    "responseStatus":"PENDING","assignmentStatus":"INVITED",
    "invitedAt":"2030-05-30T10:01:00+05:30","respondedAt":null,"startedAt":null,
    "reservedPeriod":null,"cancelledAt":null,"cancelledByRole":null,"cancellationReason":null,
    "quotations":[],"completion":null
  }],
  "events":[
    {"eventId":"81","assignmentId":null,"actorRole":"CUSTOMER","eventType":"BOOKING_CREATED","previousStatus":null,"newStatus":"REQUESTED","note":null,"occurredAt":"2030-05-30T10:01:00+05:30"},
    {"eventId":"82","assignmentId":"61","actorRole":"CUSTOMER","eventType":"INVITED","previousStatus":null,"newStatus":"INVITED","note":null,"occurredAt":"2030-05-30T10:01:00+05:30"}
  ]
}
```

The booking fields map to `bookings` (bookingId = id). The nested request uses the creation mapping and excludes mutable request status and confirmation time. History flattens the indicated fields from the same sources. Assignment fields map to `booking_workers` (assignmentId = id), workerName joins the assigned user's full_name. Derive cancelledByRole from cancelled_by_user_id. Map a non-null reserved_period to the following object, including retained historical ranges.

```json
{"startAt":"2030-06-03T08:00:00+05:30","endAt":"2030-06-04T17:00:00+05:30"}
```

Order assignments by id, quotations by id and events by occurred_at then id, all ascending. Events map to `booking_events`, with eventId = id, assignmentId = booking_worker_id and actorRole from actor_user_id. Never expose actor IDs. The customer sees their own booking and the assigned worker sees only their own assignment and associated events. Reject foreign IDs, mismatched parent/child IDs and unrelated quotations with 404. Never require continued public discoverability to read history.

Return the exact address, supplied coordinates and customerPhone (customer's current `users.phone_e164`) only to the owning customer and the worker on their own CONFIRMED, IN_PROGRESS, COMPLETION_PENDING or COMPLETED assignment. For an INVITED or CANCELLED assignment return null for all four fields to the worker, including after rejection or cancellation of a confirmed assignment. No safe approximate job location exists in the schema. Never derive one from an address or expose a worker's phone. Free text is user-authored. Warn users against including private information. Withhold the entire description from invited, rejected and cancelled workers because it may contain an address or phone. Apply the same redaction to free-text notes, details and cancellation reasons for those workers. Return null for redacted fields. Never expose time-off reasons, unrelated profiles or contact records.

### Assignment actions and cancellation

In this table `A` means `/bookings/{bookingId}/assignments/{assignmentId}`. Each row is a POST. The JSON column gives the entire body. All keys shown are required except optional details and completionNotes. Examples with alternatives are separate bodies.

| Path | Caller | JSON | Success |
|---|---|---|---|
| A/respond | Assigned worker | `{"decision":"ACCEPT"}` or `{"decision":"REJECT","reason":"Unavailable"}` | 200 |
| A/quotations | Assigned worker | `{"amount":850.00,"details":"Labour and parts","replacesQuotationId":null}` | 201 |
| /quotations/{quotationId}/respond | Customer | `{"decision":"APPROVE"}` or `{"decision":"REJECT"}` | 200 |
| A/start | Assigned worker | `{}` | 200 |
| A/complete | Assigned worker | `{"completionNotes":"Pipe repaired"}` or `{}` | 200 |
| A/completion/respond | Customer | `{"decision":"CONFIRM","reportEventId":"90"}` or `{"decision":"DISPUTE","reportEventId":"90","reason":"Leak remains"}` | 200 |
| /bookings/{bookingId}/cancel | Customer or assigned worker subject to the state rules | `{"reason":"Work no longer needed"}` | 200 |

Rejection of an invitation, cancellation and dispute require a trimmed reason of 1–1000 characters. A reason is forbidden for other decisions. Optional details and completionNotes are trimmed strings of at most 2000 characters, with blank normalized to null. The quotation predecessor key is required, null for the first proposal only. The reportEventId is the string ID of the latest assignment COMPLETION_REPORTED event. Require a match to guard against a delayed confirmation approving a later report after a dispute.

### State and persistence

The service derives aggregate and assignment states together. The response is the invitation decision and remains ACCEPTED after confirmation, even if later cancelled. The table gives the resulting values, with the source aggregate state required in each row.

| Action | From | Booking | Response | Assignment |
|---|---|---|---|---|
| Invite | New | REQUESTED | PENDING | INVITED |
| Accept | REQUESTED | ACCEPTED | ACCEPTED | CONFIRMED |
| Reject | REQUESTED | REJECTED | REJECTED | CANCELLED |
| Start | ACCEPTED | IN_PROGRESS | ACCEPTED | IN_PROGRESS |
| Report | IN_PROGRESS | COMPLETION_PENDING | ACCEPTED | COMPLETION_PENDING |
| Confirm | COMPLETION_PENDING | COMPLETED | ACCEPTED | COMPLETED |
| Dispute | COMPLETION_PENDING | IN_PROGRESS | ACCEPTED | IN_PROGRESS |
| Customer cancels | REQUESTED | CANCELLED | PENDING | CANCELLED |
| Cancel after acceptance | ACCEPTED or IN_PROGRESS | CANCELLED | ACCEPTED | CANCELLED |

Require the corresponding source assignment and response states as well. Terminal attempts cannot mutate. Reject direct cancellation during COMPLETION_PENDING. The invited worker uses REJECT rather than cancel. Accept and reject set responded_at. Acceptance rechecks eligibility and availability and sets reserved_period to exactly `[start_at,end_at)`. Rejection and cancellation each return the service request to OPEN in the same transaction. Rejection sets assignment cancellation metadata but leaves bookings.cancelled_at null. For cancellation set both cancelled_at fields. In both cases set assignment cancelled_by_user_id to the caller and cancellation_reason to the trimmed reason. Retain existing started_at, response and reservation snapshots. CANCELLED assignments fall outside the exclusion predicate. Never null a previously accepted reservation to release it.

Start requires an APPROVED quotation. Set started_at once to the server instant of Start Job. Never reset it on dispute. Require a current approved quote and no pending proposal before reporting. Use the server instant of Complete as the worker's reported actual finish. No client backdating, inferred end time, automatic extension or automatic completion. If actual work falls outside the reserved interval, the recorded times expose that difference. Formal rescheduling and overtime conflict resolution remain future work.

### Quotation history

Each array element maps to `quotations` by booking_worker_id, with quotationId = id. Example of a pending revision.

```json
{"quotationId":"102","amount":850.00,"currencyCode":"INR","details":"Labour and parts","status":"PROPOSED","paymentStatus":"NOT_REPORTED","replacesQuotationId":"101","createdAt":"2030-06-03T09:00:00+05:30","approvedAt":null}
```

Allow a first proposal only in ACCEPTED. Allow revisions in ACCEPTED and IN_PROGRESS. Require the immediate predecessor to be the latest quotation on that assignment, even when that quote was rejected. This keeps a single chain under the unique replacement index. A rejected first quote can therefore be retried. Reject a second outstanding proposal. There is no worker withdrawal action. The customer must respond to the outstanding proposal before another proposal or completion. Cancellation closes a pending proposal as WITHDRAWN and keeps any approved quote as history.

Only the owning customer can approve or reject a current PROPOSED quote in ACCEPTED or IN_PROGRESS. Rejection sets REJECTED, leaving approved_at null. The prior approved amount remains valid throughout proposal and rejection. On approval find the currently APPROVED row independently of the immediate predecessor. Set it to SUPERSEDED first, preserving approved_at, then set the proposed row to APPROVED and stamp approved_at in the same transaction. For example, if B replaces approved A and is rejected, C replaces B. Approving C supersedes A and leaves B rejected. Never edit quoted terms or links. Enforce the partial unique index for one approved quotation. Keep payment_status NOT_REPORTED on every row. No payment action or gateway.

### Completion history

The assignment's completion is null until the first report. Map the following fields to `job_completions` by booking_worker_id, with completionId = id. Example after a report.

```json
{"completionId":"111","workerReportedAt":"2030-06-04T16:50:00+05:30","customerConfirmedAt":null,"confirmationStatus":"REPORTED","completionNotes":"Pipe repaired"}
```

Insert once on report. After DISPUTED update that same row with the new worker_reported_at and notes (null if omitted), set REPORTED and clear customer_confirmed_at. Retain id and created_at. Confirm only the current report, set CONFIRMED and customer_confirmed_at, complete the assignment and booking and set the request to FULFILLED. Dispute sets DISPUTED with null customer_confirmed_at and resumes IN_PROGRESS. Preserve the report until the next report, including if subsequently cancelled. Never delete or reopen a confirmed completion. The append-only events retain earlier reports and disputes.

### Event mapping

Insert in the same transaction with actor_user_id from the principal and occurred_at from the action instant. Use null assignment ID for aggregate events. For assignment transitions previousStatus and newStatus are assignment states. For aggregate events use booking states. Creation has null previousStatus. Except where specified, note is null.

- Creation appends BOOKING_CREATED then INVITED as shown. A decision appends assignment RESPONDED (INVITED to CONFIRMED or CANCELLED) then aggregate ASSIGNMENT_CONFIRMED or REJECTED. Include the rejection reason in both rejection events.
- For start, report, confirmation and dispute append the assignment event followed by the aggregate event, using respectively STARTED, COMPLETION_REPORTED, COMPLETION_CONFIRMED and REJECTED. The reverse transition from COMPLETION_PENDING to IN_PROGRESS distinguishes a dispute from invitation rejection. Put the report notes or dispute reason on the assignment event. Its timestamp records the report or dispute time.
- For each quotation change append assignment QUOTE_CHANGED with both statuses equal to the current assignment state and note exactly `quotationId=<id>;status=<status>` using the new quotation status. Record supersession before approval and withdrawal before cancellation.
- Cancellation appends assignment then aggregate CANCELLED with the reason on both. Never update or delete events.

### Errors and status codes

All routes return 400 for invalid input, 401 for failed authentication, 403 for inactive accounts or incorrect roles and 500 INTERNAL_ERROR (An unexpected error occurred.) for unexpected failures. Use the existing envelope. POST /service-requests returns 201 or these common errors. GET /bookings/mine returns 200 or common errors. GET detail adds 404. POST /bookings and every action add 404 and 409 to their success and common statuses. Use empty details outside 400.

```json
{"error":{"code":"VALIDATION_ERROR","message":"Invalid request.","details":[{"field":"reason","code":"REQUIRED"}]}}
```

```json
{"error":{"code":"BOOKING_CONFLICT","message":"Worker has an overlapping reservation.","details":[]}}
```

| HTTP | Code | Message | Condition |
|---|---|---|---|
| 404 | SERVICE_REQUEST_NOT_FOUND | Service request not found. | Missing or foreign serviceRequestId |
| 404 | WORKER_NOT_FOUND | Worker profile not found. | Selected worker missing or outside public discovery |
| 404 | BOOKING_NOT_FOUND | Booking not found. | Missing or inaccessible booking |
| 404 | ASSIGNMENT_NOT_FOUND | Assignment not found. | Missing, foreign or mismatched assignment |
| 404 | QUOTATION_NOT_FOUND | Quotation not found. | Missing or inaccessible quotation or predecessor |
| 404 | REPORT_NOT_FOUND | Completion report not found. | Report event missing or outside the assignment |
| 409 | ACTIVE_BOOKING_EXISTS | Service request already has an active booking. | Active attempt or unique-index conflict |
| 409 | REQUEST_NOT_BOOKABLE | Service request cannot be booked. | Unconfirmed, closed, group or elapsed request |
| 409 | WORKER_INELIGIBLE | Worker is no longer eligible for this job. | Eligibility check fails after ownership or discovery |
| 409 | WORKER_UNAVAILABLE | Worker is unavailable for the requested hours. | Missing coverage or overlapping time off |
| 409 | BOOKING_CONFLICT | Worker has an overlapping reservation. | Overlap or exclusion violation |
| 409 | INVALID_BOOKING_STATE | Action is invalid for the current booking state. | Invalid transition, terminal or repeated action |
| 409 | QUOTATION_REQUIRED | An approved quotation is required. | Start or report without an approved quote |
| 409 | QUOTATION_PENDING | A quotation awaits a decision. | Another proposal or completion blocked |
| 409 | QUOTATION_CONFLICT | Quotation is no longer current. | Stale predecessor or decision, or quotation uniqueness conflict |
| 409 | STALE_REPORT | Completion report is no longer current. | Earlier report on this assignment |

Check parent ownership before child IDs. For an owned booking, a worker attempting to cancel REQUESTED receives 403 FORBIDDEN. Check active attempt before request bookability, state before action-specific guards, then eligibility, daily availability and reservation overlap in order. A null predecessor on a revision or a non-null predecessor on an initial proposal is 400 on replacesQuotationId. An accessible quotation from another assignment is 404. For a stale report while another report awaits confirmation return STALE_REPORT. Do not leak identifiers in errors.

### V4 transaction and availability plan

Plan Flyway V4 for exactly `service_requests`, `bookings`, `booking_workers`, `quotations`, `job_completions` and `booking_events` in dependency order. Retain the [approved columns, checks, foreign keys, indexes and triggers](DATABASE_SCHEMA.md#required-cross-table-integrity-triggers-and-transactions), including finite bounds, numeric checks, composite event ownership, the partial unique replacement index and the existing btree_gist extension. Use database identity IDs. Maintain created_at and updated_at wherever defined. Do not add a one-assignment uniqueness constraint or restrict the table to workers_required = 1. Enforce the individual limit in the service. Keep group fulfillment and partial outcomes separate.

Use one READ COMMITTED transaction per write. Resolve candidate IDs without locking, then acquire FOR UPDATE locks for all participating rows in this global order, ascending numeric ID within each table:

1. users (customer and worker account, including the actor)
2. worker_profiles
3. service_requests
4. bookings
5. booking_workers
6. quotations (all existing rows for the assignment)
7. job_completions if present

For catalog validation, acquire category then skill locks by ascending ID immediately after the profile stage and before requests, as in V1 profile saves. For service request creation lock the customer and catalog before insertion. Skip absent or irrelevant rows. Use the parent locks to serialize insertion of new attempts, assignments, quotes and completions. Recheck all links, caller status, role, ownership, state and relevant eligibility after locking. If the candidate set changed, roll back and resolve again in a new transaction. Never acquire an earlier lock after a later one. Keep locks through deferred checks and commit. Derive the actor from the verified subject, never a body ID. On any failure roll back all writes and events before mapping the error, including deferred constraint failures.

For creation and acceptance require a confirmed individual request with start_at strictly later than the action time, an active customer, and a worker satisfying current discovery rules with the exact requested active skill and category. On acceptance recheck the invitation against the same requirements. A failed acceptance leaves the invitation pending. The worker can reject it or the customer can cancel it. Subsequent actions require current actor authorization and assignment ownership. Later changes to skill, verification or discovery eligibility do not invalidate previously accepted work.

Check each daily interval for complete coverage by the union of active weekday shifts, including adjacent shifts. Reject any overlapping time off. For the entire overall span check overlap with the worker's reserved_period for CONFIRMED, IN_PROGRESS, COMPLETION_PENDING and COMPLETED assignments. Exclude the current invitation. Adjacent ranges are valid. Use `booking_workers_active_reservation_excl` as the final concurrency guard. Pending invitations may overlap. Only one can be accepted for overlapping periods.

Implement the following V4 safeguards alongside the service checks.

- `bookings_validate_transition` enforces the aggregate state machine, request eligibility, immutable terminal history and consistency with assignment facts. Use `ux_bookings_one_active_attempt_per_request` as the final duplicate guard. Protect confirmed request details and reservation snapshots from later changes.
- `booking_workers_validate_confirmation` checks the final acceptance state, worker eligibility, frozen range, coverage, time off and worker count. The request is BOOKING_IN_PROGRESS at confirmation. Use the already locked request and profile. A deferred trigger must not acquire locks out of order.
- `worker_time_off_validate_conflicts` rejects inserts and changes overlapping committed daily work. A deferred schedule constraint trigger checks the final union after inserts, updates and deletes, including replacement of the entire week. Check CONFIRMED, IN_PROGRESS and COMPLETION_PENDING assignments. Overnight gaps outside daily work can contain time off even though they remain reserved against other bookings. Completed work does not constrain future availability edits.
- V3 availability writes already lock the owner and profile. Keep that order and check commitments under the same profile lock before writing. Read commitments without locking other users. Acceptance and availability changes serialize on that profile. Return 400 VALIDATION_ERROR with INVALID_VALUE on slots for lost coverage and 409 TIME_OFF_CONFLICT for conflicting time off, using existing availability envelopes. Deletion of time off releases a block.
- Enforce quotation chain integrity and immutable terms, and `ux_quotations_one_approved_per_assignment`. Use `job_completions_validate_state` to enforce the current report and confirmation transitions and protect confirmed history. Check final cross-table consistency at commit where intermediate writes differ. Enforce `booking_events_enforce_append_only` and required cancellation events. No review, complaint or verification triggers in V4.

### Confirmed individual booking policies

- Use OPEN → BOOKING_IN_PROGRESS → FULFILLED. On rejection or cancellation return the individual request to OPEN for a new attempt with unchanged requirements and a future start. Only the customer may cancel REQUESTED. Either participant may cancel ACCEPTED or IN_PROGRESS. A worker attempting to cancel REQUESTED receives 403 FORBIDDEN.
- Direct invitations use discovery, skill and availability checks. Coordinates remain optional. Leave service-area filtering to matching because neither profile nor request requires coordinates and the request has no structured area. The worker can decline an unsuitable invitation.
- Record actual server times when Start and Complete are pressed, including outside reserved hours. A late report remains possible. Require a future start on creation and acceptance only. Actual timestamps never extend the reserved period or override another confirmed booking. Keep every reservation and its conflict checks independent of actual work times.

### Recovery limits

The eleven routes have the following recovery limits. A recoverable first POST would require a separately approved lookup or idempotency design. A pending proposal needs a customer decision or valid cancellation. A pending completion needs customer confirmation or dispute. There is no timeout, unilateral withdrawal or admin override in this scope. If a participant becomes inactive, the other participant can use only the actions their role and the current state allow. A pending completion can therefore remain unresolved.
