# Room Booking

A multi-module Kotlin service for booking shared resources by time slot. The
repository currently contains the build skeleton, the frozen HTTP contract, the
database migration and CI. Business logic for creating and listing reservations is
not implemented yet.

## Status

- `GET /health` works.
- `POST /reservations`, `GET /reservations`, `GET /reservations/{id}` and
  `DELETE /reservations/{id}` are registered and respond `501 not_implemented`.
- The domain model and validation rules exist and are covered by unit tests.
- The PostgreSQL schema is ready; the repository implementation is still a TODO.

## Technology

| Area | Choice |
| ---- | ------ |
| Language | Kotlin 2.4.21 on JDK 25 |
| Build | Gradle 9.7.1, Kotlin DSL, version catalog, dependency locking |
| HTTP server | Ktor 3.6.2 with Netty |
| Serialization | kotlinx.serialization 1.13.0 |
| Storage | PostgreSQL, Flyway 13.13.0, HikariCP 7.1.0 |
| Tests | JUnit 5.14.5, Ktor test host, Testcontainers 1.21.4 |
| Static analysis | ktlint 1.8.0 |
| Coverage | JaCoCo 0.8.16, minimum ratio 0.0 as a placeholder |

## Modules

| Module | Purpose |
| ------ | ------- |
| `:domain` | Framework-free model: `Resource`, `Reservation`, `TimeRange`, validation rules and error types. |
| `:service` | Ktor application, routing, authentication, error mapping, persistence interfaces and Flyway migrations. |
| `:cli` | HTTP client that talks to the service and reuses the domain model for output. |

## Requirements

- JDK 25. The build uses a Java toolchain, so a matching JDK must be available.
- Docker is optional. Only the PostgreSQL migration test needs it.

The build never connects to a database or another external service.

## Build and test

```bash
./gradlew build
```

On Windows, use `.\gradlew.bat build`. The `build` task compiles every module, runs
unit tests, runs ktlint and executes the JaCoCo verification task.

Useful reports:

- Tests: `build/reports/tests/test/index.html` in each module.
- ktlint: `build/reports/ktlint/` in each module.
- Coverage: `build/reports/jacoco/test/html/index.html` in each module.

To run only the checks:

```bash
./gradlew check
```

The PostgreSQL migration test starts a `postgres:17-alpine` container through
Testcontainers. When Docker is unavailable the test is skipped with an explicit
message in the test output; the rest of the build still passes.

Dependency versions live in `gradle/libs.versions.toml`. Lock files are committed.
After changing a dependency, regenerate the locks and commit them:

```bash
./gradlew build --write-locks
```

## Run the service

The server reads its configuration from `service/src/main/resources/application.conf`
and the environment.

```bash
API_TOKEN=dev-token ./gradlew :service:run
```

On PowerShell:

```powershell
$env:API_TOKEN = "dev-token"
.\gradlew.bat :service:run
```

Health check:

```bash
curl http://localhost:8080/health
```

The service listens on port 8080 by default. Set `PORT` to change it. The
`API_TOKEN` value is the static bearer token required by every reservation
endpoint.

## CLI

The CLI reads the base URL and token from options or environment variables.

```bash
./gradlew :cli:run --args="health --token dev-token"
./gradlew :cli:run --args="list --resource-id room-a --date 2026-12-03 --token dev-token"
```

Environment variables:

| Variable | Used by | Meaning |
| -------- | ------- | ------- |
| `ROOM_BOOKING_BASE_URL` | CLI | Service base URL, default `http://localhost:8080` |
| `ROOM_BOOKING_TOKEN` | CLI | Bearer token |
| `API_TOKEN` | Service | Accepted bearer token |
| `PORT` | Service | HTTP port, default 8080 |
| `DATABASE_URL` | Service, migrate task | JDBC URL, default `jdbc:postgresql://localhost:5432/roombooking` |
| `DATABASE_USER` | Service, migrate task | Database user, default `roombooking` |
| `DATABASE_PASSWORD` | Service, migrate task | Database password, default `roombooking` |
| `DATABASE_POOL_SIZE` | Service | Connection pool size, default 10 |

Run `./gradlew :cli:run` without arguments to print the usage text.

## Database

Create a role and database once:

```sql
CREATE ROLE roombooking LOGIN PASSWORD 'roombooking';
CREATE DATABASE roombooking OWNER roombooking;
```

Apply the migrations:

```bash
DATABASE_URL=jdbc:postgresql://localhost:5432/roombooking \
DATABASE_USER=roombooking \
DATABASE_PASSWORD=roombooking \
./gradlew :service:migrate
```

The migration creates the `reservations` table with a `tstzrange` period column and
a GiST exclusion constraint that rejects overlapping active reservations for the
same resource. Cancelled reservations do not participate in the constraint.

## API contract

- Human-readable contract: [`docs/api.md`](docs/api.md)
- OpenAPI 3.1 description: [`contract/openapi.yaml`](contract/openapi.yaml)

Both files describe the same endpoints, error shape, status codes and time
semantics. Update them together.

## Continuous integration

`.github/workflows/ci.yml` runs `./gradlew build` on JDK 25 for every pull request
and every push to `main`. Test, ktlint and coverage reports are uploaded as build
artifacts, also when the build fails. A failing test, lint violation or coverage
rule turns the check red.

## Layout

```
.
|-- build.gradle.kts
|-- settings.gradle.kts
|-- gradle/
|   |-- libs.versions.toml
|   `-- wrapper/
|-- domain/
|-- service/
|   |-- src/main/resources/db/migration/
|   `-- src/test/
|-- cli/
|-- contract/openapi.yaml
|-- docs/api.md
|-- .github/workflows/ci.yml
|-- BRANCHING.md
`-- PROJECT_LOG.md
```

## Contributing

Read [`BRANCHING.md`](BRANCHING.md) before opening a pull request.
