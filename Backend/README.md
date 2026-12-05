# WorkMitra backend

The Java 21 and Spring Boot backend connects to PostgreSQL and runs Flyway at
startup. It supports customer and worker registration, login, and current-account
lookup. See the [authentication API contract](../docs/API_CONTRACT.md#authentication-decisions).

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

## Run the backend tests

Configure `TEST_DB_URL=jdbc:postgresql://localhost:5432/workmitra_test` and set
`TEST_DB_USERNAME` and `TEST_DB_PASSWORD` for a user allowed to create and drop
schemas in the separate test database. Run `mvn test` and `mvn package` from
`Backend/`. Both commands run the test suite. Integration tests require the
explicit test settings, reject `workmitra_db`, and remove their disposable
schemas after the run. The auth tests use a signing key from test resources.

Future write services must maintain `updated_at`, lowercase emails, and ensure
worker profiles belong to worker accounts. Scheduling must explicitly use
`Asia/Kolkata`, which is also configured for JSON serialization.
