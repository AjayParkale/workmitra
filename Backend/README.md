# WorkMitra backend

The Java 21 and Spring Boot backend connects to PostgreSQL and runs Flyway at
startup. It supports customer and worker registration, login, and current-account
lookup, the service catalog, and worker profiles and discovery. See the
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

## Run the backend tests

Configure `TEST_DB_URL=jdbc:postgresql://localhost:5432/workmitra_test` and set
`TEST_DB_USERNAME` and `TEST_DB_PASSWORD` for a user allowed to create and drop
schemas in the separate test database. Run `mvn test` and `mvn package` from
`Backend/`. Both commands run the test suite. Integration tests require the
explicit test settings, reject `workmitra_db`, and remove their disposable
schemas after the run. The API integration tests use a signing key from test
resources. The V1 migration tests target version 1. The V2 migration tests
cover a fresh catalog, V1 upgrades, and category conflicts.

### Latest test results (28 December 2026)
- Full backend test suite: 42 tests passed.
- Failures: 0, Errors: 0, Skipped: 0.
- V1 and V2 migrations, authentication, worker APIs,
  validation, security and concurrent updates verified.

The following commands compile the backend and run the tests that require no
PostgreSQL connection.

```sh
mvn -o test-compile
mvn -o -Dtest=WorkerRouteSecurityTest,ProfileUpdateReaderTest,JwtSecretStartupTest,TestDatabaseSafetyTest test
```

Future write services must maintain `updated_at`, lowercase emails, and ensure
worker profiles belong to worker accounts. Scheduling must explicitly use
`Asia/Kolkata`, which is also configured for JSON serialization.
