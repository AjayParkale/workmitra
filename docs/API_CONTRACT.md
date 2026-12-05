# REST API Contract - Draft

This draft lists planned endpoints. Finalize URLs, authorization, request and response JSON, errors, and pagination before implementing each feature.

All endpoints use `/api/v1` and return JSON (except any future file uploads).

| Feature | Method and planned endpoint | User |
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

**PROPOSED for the next milestone.** Finalize the four auth and account endpoints above before wiring the approved React forms. Public signup is limited to customers (including farmers) and workers. Admin accounts are provisioned securely.

| Topic | Current behavior or constraint | Decision to confirm |
|---|---|---|
| Phone collection | React signup collects name, email, and password. V1 requires a unique, non-null `users.phone_e164` for every account, and the draft signup DTOs are undefined. | Confirm phone collection at public signup and admin provisioning under V1. Specify accepted input, normalization to E.164, duplicate handling, and whether ownership verification is in scope. A change to requiredness would need an approved follow-up migration. |
| Phone disclosure | The work-request modal promises privacy until booking acceptance. The draft API has no phone disclosure rule. | Define which booking participants may see whose number and after which individual assignment status. Specify exposure in account, public worker, and booking DTOs. |
| Login and role | The demo displays Customer/Farmer and Worker choices even at login and navigates using that choice. The draft API has role-specific signup routes and one login route. | Confirm the login identifier and payload. Derive role from the persisted account and define admin sign-in and handling for suspended and deactivated accounts. |
| Worker signup | The demo collects no city or area. Both fields are required when creating a `worker_profiles` row. | Decide whether signup creates a profile and collects location, or profile creation belongs to worker onboarding. |
| Passwords, sessions, and errors | The demo uses an eight-character browser minimum. V1 constrains the stored hash. Architecture proposes JWT, and the API draft has no session or error contract. | Define server-side password rules and hashing, confirm the session mechanism and expiry, logout and refresh behavior, and specify validation and credential error responses. |
