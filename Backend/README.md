# WorkMitra backend

The Java 21 and Spring Boot foundation connects to PostgreSQL and runs Flyway at
startup. See [project progress](../PROGRESS.md) for the verified migration and test
status and the next milestone.

## Run the application

From `Backend/`, use Java 21, Maven 3.6.3 or newer, and PostgreSQL. Use
`workmitra_db` as the permanent application database. Configure a database user
with permission to create tables and indexes, and set these environment variables.

| Variable | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/workmitra_db` |
| `DB_USERNAME` | Your application database user |
| `DB_PASSWORD` | Your application database password |

The current application fallback URL points to `workmitra`, so set `DB_URL`
explicitly to select `workmitra_db`. Supply credentials through your local
environment and keep them out of Git.

```sh
mvn spring-boot:run
```

## Run the migration tests

Configure `TEST_DB_URL=jdbc:postgresql://localhost:5432/workmitra_test` and set
`TEST_DB_USERNAME` and `TEST_DB_PASSWORD` for a user allowed to create and drop
schemas in the separate test database. Run `mvn test` from `Backend/`. Tests
require these values and use a uniquely named PostgreSQL schema that they remove
after the run.

Future write services must maintain `updated_at`, lowercase emails, and ensure
worker profiles belong to worker accounts. Scheduling must explicitly use
`Asia/Kolkata`, which is also configured for JSON serialization.
