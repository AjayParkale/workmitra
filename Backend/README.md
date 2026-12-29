# WorkMitra backend

The Java 21 and Spring Boot backend connects to PostgreSQL and runs Flyway at
startup. It supports customer and worker registration, login, and current-account
lookup, the service catalog, worker profiles and discovery, and worker availability, and individual bookings. See the
[authentication API contract](../docs/API_CONTRACT.md#authentication-decisions) and
[worker API contract](../docs/API_CONTRACT.md#worker-profile-and-discovery).

## Run the application

From `Backend/`, use Java 21, Maven 3.6.3 or newer, and PostgreSQL. Use
`workmitra_db` as the permanent application database. Configure a database user
with permission to create tables and indexes, and set these environment variables.

| Variable | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/workmitra_db` |
| `DB_USERNAME` | Your application database user |
| `DB_PASSWORD` | Your application database password |
| `JWT_SECRET` | Base64-encoded signing key with at least 32 random bytes after decoding |
| `CORS_ALLOWED_ORIGINS` | Optional comma-separated origins. Defaults to `http://localhost:5173`. |

The current application fallback URL points to `workmitra`, so set `DB_URL`
explicitly to select `workmitra_db`. Supply credentials through your local
environment and keep them out of Git.

Generate a signing key once for your environment. Keep it in your local secret
store and reuse it on restart if existing tokens should stay valid. Startup fails
if the key is missing, invalid Base64, or too short.

```sh
export JWT_SECRET="$(openssl rand -base64 32)"
mvn spring-boot:run
```

### PostgreSQL prerequisite for Flyway V3 and V4

Install the PostgreSQL `btree_gist` extension files on the server. Enable the
extension once in each database, including `workmitra_test`. A database
administrator can preinstall it in a trusted schema, for example with
`CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;`.

If the extension is absent, V3 attempts installation in `public`. This requires
a PostgreSQL version supporting trusted installation, `CREATE` on the database
and permission to create objects in `public`. When those privileges are
unavailable, arrange preinstallation and grant the migration role `USAGE` on
the extension schema. Use a schema where only trusted roles can create objects.
See [btree_gist](https://www.postgresql.org/docs/current/btree-gist.html) and
[CREATE EXTENSION](https://www.postgresql.org/docs/current/sql-createextension.html).

V3 looks up the installed schema in `pg_extension` and temporarily adds it
after the Flyway target schema while creating the GiST exclusion constraint.
It restores the original search path. The extension stays outside disposable
test schemas and survives their cleanup.
V4 uses the same schema lookup and restores the original search path after
creating the reservation exclusion constraint.

## Try the authentication API

Use disposable demo accounts. Both registration routes and login return
`accessToken`, `tokenType`, and `expiresIn`. The JWT expires in 60 minutes.

```sh
curl -sS http://localhost:8080/api/v1/auth/register/customer \
  -H 'Content-Type: application/json' \
  -d '{"fullName":"Example Customer","email":"customer@example.test","phone":"9876543210","password":"example-only-passphrase"}'

curl -sS http://localhost:8080/api/v1/auth/register/worker \
  -H 'Content-Type: application/json' \
  -d '{"fullName":"Example Worker","email":"worker@example.test","phone":"+91 9876543211","password":"example-only-passphrase","city":"Pune","area":"Kothrud"}'

access_token="$(curl -fsS http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"worker@example.test","password":"example-only-passphrase"}' | jq -er '.accessToken')"

curl -sS http://localhost:8080/api/v1/users/me \
  -H "Authorization: Bearer ${access_token}"

unset access_token
```

Logout clears the client token.

## Worker profiles and discovery

Flyway V2 seeds Home Services and Agriculture with eight starter skills.
PostgreSQL generates the IDs. The migration preserves existing catalog rows
and activity flags. If an existing category uses a seed name with a different
slug or a seed slug with a different name, Flyway stops and reports the
conflicting slug for review.

| Method | Path | Access |
|---|---|---|
| GET | `/api/v1/skills` | Public |
| GET | `/api/v1/workers` | Public |
| GET | `/api/v1/workers/{workerId}` | Public |
| GET | `/api/v1/workers/me` | Active worker |
| PUT | `/api/v1/workers/me` | Active worker |

Both lists default to 20 results per page and accept a page size up to 100.
Read the catalog for category and skill IDs. Use `workerId` for public detail
links and the bearer token from worker signup or login for either owner route.

```sh
curl -fsS 'http://localhost:8080/api/v1/skills?page=1&pageSize=20'
curl -fsS 'http://localhost:8080/api/v1/workers?city=Pune&q=plumbing'

curl -fsS http://localhost:8080/api/v1/workers/me \
  -H "Authorization: Bearer ${access_token}"
```

A profile save replaces the editable fields and the skill selection. Use the
[PUT request shape](../docs/API_CONTRACT.md#put-apiv1workersme) and supply every
editable key. Keep contact and exact location details out of the public bio.
Public discovery requires an active worker account and at least one active
skill in an active category. A rejected profile or a profile with an empty
skill selection is private. The owner response lists inactive linked skills
so the worker can remove or replace them. Public profiles show `rating: null`.

## Worker availability

Flyway V3 adds `worker_schedules` and `worker_time_off`. The five
[availability endpoints](../docs/API_CONTRACT.md#worker-availability)
require an active worker's bearer token. They use `Cache-Control: no-store`
and return database IDs as strings. CORS allows DELETE. Public worker
responses omit availability and reasons.

| Method | Path | Success |
|---|---|---|
| GET | `/api/v1/workers/me/schedules` | 200 |
| PUT | `/api/v1/workers/me/schedules` | 200 |
| GET | `/api/v1/workers/me/time-off` | 200 |
| POST | `/api/v1/workers/me/time-off` | 201 |
| DELETE | `/api/v1/workers/me/time-off/{timeOffId}` | 204 |

Schedule replacement preserves unchanged rows and deletes removed shifts
before inserting additions. Integer minutes preserve `24:00`. The GiST
constraint prevents active overlaps. Time-off writes check for overlaps
under owner locks and return `409 TIME_OFF_CONFLICT` for duplicates or
partial overlaps. Time-off responses use `+05:30`.

Reads use read-only REPEATABLE READ. Time-off paging uses the same snapshot
and transaction timestamp for the count and results. Writes use READ COMMITTED
and lock the user, recheck account status and role, then lock the worker
profile before reading or changing availability.

## Booking and quotation migration (Task 05B-1)

Flyway V4 defines `service_requests`, `bookings`, `booking_workers`,
`quotations`, `job_completions` and `booking_events`. See the [V4 transaction plan](../docs/API_CONTRACT.md#v4-transaction-and-availability-plan).

The partial unique index limits each request to one active attempt. GiST
protects the entire half-open reservation, including overnight gaps. Daily
coverage and time-off checks use Asia/Kolkata work intervals. The deferred
`worker_schedules_booking_coverage` trigger checks the final union of active
shifts at commit, so a replacement can delete old shifts before inserting
new ones. Completed assignments retain reservations but no longer restrict
availability edits. Cancelled assignments preserve their historical range.

Use READ COMMITTED. Writers must acquire locks in the documented order,
ascending by ID within each table. Prelock users and profiles, then catalog,
requests, bookings, assignments, quotations and completions as applicable.
The availability and assignment triggers also lock the worker profile.
Deferred checks read the final state without acquiring earlier locks.
Direct multi-row SQL writers must follow the same prelocking protocol.

Triggers freeze confirmed requirements and reservations, validate state
transitions, preserve quotation history and enforce a single approved
quote. Completion disputes reuse the same row and retain report and
dispute events. The service must append events in the same transaction.
Only group outcomes can use the wider schema's cancellation path from
COMPLETION_PENDING. V4 keeps payment status at NOT_REPORTED.

## Individual booking APIs (Task 05B-2)

All eleven [booking routes](../docs/API_CONTRACT.md#individual-bookings-quotations-and-completion)
use authenticated active accounts and `Cache-Control: no-store`. Paths below
are relative to `/api/v1`. A denotes `/bookings/{bookingId}/assignments/{assignmentId}`.

| Method | Path | Caller | Success |
|---|---|---|---|
| POST | /service-requests | Customer | 201 |
| POST | /bookings | Customer | 201 |
| GET | /bookings/mine | Customer or worker | 200 |
| GET | /bookings/{bookingId} | Owner or assigned worker | 200 |
| POST | A/respond | Assigned worker | 200 |
| POST | A/quotations | Assigned worker | 201 |
| POST | /quotations/{quotationId}/respond | Owner | 200 |
| POST | A/start | Assigned worker | 200 |
| POST | A/complete | Assigned worker | 200 |
| POST | A/completion/respond | Owner | 200 |
| POST | /bookings/{bookingId}/cancel | Owner or eligible assigned worker | 200 |

Keep the service request ID for booking retries. Rejection and cancellation
reopen the request and preserve the old attempt. Creation and acceptance
check eligibility, daily coverage, time off and reservations under locks.
The service uses V4's coverage function, integer minutes for 24:00 and
database action times. Read-only history and detail use REPEATABLE READ.
The response hides private fields from invited and cancelled workers.

Start requires an approved quote. Approval supersedes the old approved
price before approving its replacement. A dispute resumes work and a new
report updates the existing completion row. Use the latest assignment
report event ID for confirmation or dispute.

Availability writes check committed work under the profile lock. The API
maps named PostgreSQL conflicts, including deferred commit failures, to
400 on slots or 409 TIME_OFF_CONFLICT. Unexpected failures return 500.

## Run the backend tests

Configure `TEST_DB_URL=jdbc:postgresql://localhost:5432/workmitra_test` and set
`TEST_DB_USERNAME` and `TEST_DB_PASSWORD` for a user allowed to create and drop
schemas in the separate test database. Run `mvn test` and `mvn package` from
`Backend/`. Both commands run the test suite. Integration tests require the
explicit test settings, accept only `workmitra_test`, and remove their disposable
schemas after the run. The API integration tests use a signing key from test
resources. The V1 migration tests target version 1. The V2 migration tests
cover a fresh catalog, V1 upgrades, and category conflicts. V3 tests cover
fresh installation, V2 upgrades, extension visibility and constraints.
The V3 migration suite stays pinned to version 3. `BookingMigrationTest`
targets V4 with 12 tests for fresh installation, V3 upgrade, SQL integrity,
schedule replacement and concurrent writes. Use `mvn -Dtest=BookingMigrationTest test`
with the configured disposable database.

### Task 05B-1 verification (complete)

All 72 backend tests passed with zero failures, errors or skips. Flyway
successfully applied V4 to `workmitra_db`. All four migrations succeeded
and all 13 application tables were verified.

### Task 05B-2 verification (complete)

All 87 backend tests passed with zero failures, errors or skips, including
all seven `BookingIntegrationTest` cases against `workmitra_test`.

Manual verification passed for all 11 Task 05B-2 endpoints.

- The customer created a service request and invited a worker. The worker
  accepted and submitted a quotation. The customer approved it, the worker
  started the job and reported completion, and the customer confirmed it.
  Booking history and detail showed the completed job.
- Only the owner and assigned worker could access the booking. The worker
  could see the customer's address, coordinates, phone and description after
  acceptance. These fields were hidden during invitation and after cancellation
  or rejection.
- After quotation approval, the worker could start early. The backend recorded
  the actual start time and preserved the reserved period.
- Time off overlapping committed work returned `409 TIME_OFF_CONFLICT`.
- Cancellation and worker rejection each reopened the service request. A retry
  with the same request ID created a new booking and preserved prior attempts.

Task 05C frontend integration is pending.

### Previous verification — Task 04B (29 December 2026)

All 60 backend automated tests passed with 0 failures, 0 errors and 0 skipped.
Maven reported `BUILD SUCCESS`. The `btree_gist` extension is enabled in
`workmitra_db` and `workmitra_test`. Flyway V3 applied successfully to
`workmitra_db`, bringing the application database to 7 of 16 approved tables.
The backend exposes 14 API endpoints.

Manual checks confirmed the following results.

- Weekly schedule GET and PUT each returned 200. Schedule persistence was verified in PostgreSQL. An overlapping schedule returned 400.
- Time-off POST returned 201 and GET returned 200. The Asia/Kolkata offset (`+05:30`) and pagination were verified.
- Overlapping time off returned `409 TIME_OFF_CONFLICT`. Time-off deletion was verified in PostgreSQL.

The following commands compile the backend and run the tests that require no
PostgreSQL connection.

```sh
mvn -o test-compile
mvn -o -Dtest=WorkerRouteSecurityTest,ProfileUpdateReaderTest,JwtSecretStartupTest,TestDatabaseSafetyTest,AvailabilityRequestsTest,BookingRequestsTest,BookingConstraintTest test
```

Future write services must maintain `updated_at`, lowercase emails, and ensure
worker profiles belong to worker accounts.
