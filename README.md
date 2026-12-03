# Room Booking

A multi-module Kotlin service for booking shared resources by time slot, with an
HTTP API, a PostgreSQL schema and a command-line client.

## Status

The repository is prepared for parallel business implementation:

- `GET /health` is implemented.
- Reservation requests are parsed and validated. Valid requests still return
  `501 not_implemented` until the service handlers are written.
- The PostgreSQL schema, Flyway migration and a JDBC repository for `create` and
  `findById` exist. `cancel` and `findByResourceAndDay` are declared and still need
  implementations.
- The API contract, error envelope, contract tests and CI are in place.

## Quick start

Requirements:

- JDK 25.
- Docker with Compose for the local database and the integration tests. The build
  itself does not need Docker.

```bash
cp .env.example .env
./gradlew :service:flywayMigrate
API_TOKEN=dev-token ./gradlew :service:run
```

On PowerShell:

```powershell
Copy-Item .env.example .env
.\gradlew.bat :service:flywayMigrate
$env:API_TOKEN = "dev-token"
.\gradlew.bat :service:run
```

In another terminal:

```bash
curl http://localhost:8080/health
```

The reservation endpoints require `Authorization: Bearer dev-token` and currently
return `501` after validation.

## Technology

| Area | Choice |
| ---- | ------ |
| Language | Kotlin 2.4.21 on JDK 25 |
| Build | Gradle 9.7.1, Kotlin DSL, version catalog, dependency locking |
| HTTP server | Ktor 3.6.2 with Netty, Ktor Gradle plugin for the executable jar |
| Serialization | kotlinx.serialization 1.13.0 |
| Storage | PostgreSQL 17, Flyway 13.13.0, HikariCP 7.1.0, JDBC |
| Tests | JUnit 5.14.5, Ktor test host, Testcontainers 1.21.4 |
| Static analysis | ktlint 1.8.0 |
| Coverage | JaCoCo 0.8.16 with per-module floors |

## Modules

| Module | Purpose |
| ------ | ------- |
| `:domain` | Framework-free model: `Resource`, `Reservation`, `TimeRange`, validation rules and error types. |
| `:service` | Ktor application, routing, authentication, error mapping, persistence and Flyway migrations. |
| `:cli` | HTTP client that talks to the service and reuses the domain model for output. |

## Local database

`docker-compose.yml` starts PostgreSQL 17 on the fixed port `5432` with a named
volume, so data survives a container restart. Credentials are read from `.env`;
`.env.example` is the committed template and `.env` is ignored by Git.

```bash
cp .env.example .env
./gradlew :service:flywayMigrate
```

`flywayMigrate` starts the container, waits for its health check, and applies the
migrations with Flyway. The task reads the same `.env` file and passes the
credentials to the migration process.

Other database commands:

```bash
./gradlew :service:dbUp          # start PostgreSQL and wait until healthy
./gradlew :service:dbDown        # stop the container, keep the volume
docker compose down -v           # stop and delete the data volume
```

The service itself reads `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD`
from the process environment, not from `.env`. The defaults match `.env.example`.
If you change the credentials in `.env`, export the matching `DATABASE_*` variables
before running the service.

The migration creates the `reservations` table with `starts_at` and `ends_at`
columns, a check that the end is after the start, and a GiST exclusion constraint
that rejects overlapping active reservations for the same resource. The constraint
needs the `btree_gist` extension, which the migration creates.

## Build and test

```bash
./gradlew clean build
```

On Windows, use `.\gradlew.bat clean build`. The `build` task compiles every
module, runs the tests, runs ktlint, generates JaCoCo reports and checks the
coverage floors.

### Test layers

| Layer | What it covers | Needs Docker | Where |
| ----- | -------------- | ------------ | ----- |
| Unit | Domain rules, time ranges, CLI parsing and DTO mapping | No | `domain/src/test`, `cli/src/test` |
| Contract | Health, authentication, 400/401/404/501 bodies and validation details through `testApplication` | No | `service/src/test/.../ContractTest.kt` |
| Integration | Flyway migration, exclusion constraint and the JDBC repository against real PostgreSQL | Yes | `service/src/test/.../persistence` |

Useful commands:

```bash
./gradlew test
./gradlew :domain:test :cli:test
./gradlew :service:test --tests "roombooking.service.ContractTest"
./gradlew :service:test --tests "roombooking.service.persistence.*"
```

Without Docker, the integration tests print a skip message and the rest of the
build passes. CI runs on `ubuntu-latest`, which provides Docker, so the integration
tests are not skipped there.

### Coverage

The coverage floors are line-coverage ratchets. They were measured on 2026-12-03
and rounded down; raise them when coverage improves, never lower them.

| Module | Measured line coverage | Floor |
| ------ | ---------------------- | ----- |
| `:domain` | 56.82% | 0.56 |
| `:service` | 47.01% | 0.47 |
| `:cli` | 44.69% | 0.44 |

The service measurement was taken without the integration tests, because Docker
was not running locally. CI executes those tests and produces higher coverage, so
the floor is safe on both machines.

Reports:

- Tests: `build/reports/tests/test/index.html` in each module.
- ktlint: `build/reports/ktlint/` in each module.
- Coverage: `build/reports/jacoco/test/html/index.html` in each module.

## Run the service

```bash
API_TOKEN=dev-token ./gradlew :service:run
```

On PowerShell:

```powershell
$env:API_TOKEN = "dev-token"
.\gradlew.bat :service:run
```

| Variable | Meaning |
| -------- | ------- |
| `API_TOKEN` | Static bearer token accepted by the reservation endpoints |
| `PORT` | HTTP port, default 8080 |
| `DATABASE_URL` | JDBC URL, default `jdbc:postgresql://localhost:5432/roombooking` |
| `DATABASE_USER` | Database user, default `roombooking` |
| `DATABASE_PASSWORD` | Database password, default `roombooking` |
| `DATABASE_POOL_SIZE` | Connection pool size, default 10 |

The service does not connect to the database while starting in the current
skeleton; the repository and handlers will use it once they are wired.

## CLI

The CLI reads the base URL and token from options or environment variables.

```bash
./gradlew :cli:run --args="health --token dev-token"
./gradlew :cli:run --args="list --resource-id room-a --date 2026-12-03 --token dev-token"
```

| Variable | Meaning |
| -------- | ------- |
| `ROOM_BOOKING_BASE_URL` | Service base URL, default `http://localhost:8080` |
| `ROOM_BOOKING_TOKEN` | Bearer token |

Run `./gradlew :cli:run` without arguments to print the usage text.

## API contract

- Human-readable contract: [`docs/api.md`](docs/api.md)
- OpenAPI 3.1 description: [`contract/openapi.yaml`](contract/openapi.yaml)

Both files describe the same endpoints, error shape, status codes and time
semantics. Update them together.

## Continuous integration

`.github/workflows/ci.yml` runs for every pull request and every push to `main`:

- installs JDK 25 and Gradle,
- runs `./gradlew build`, which includes unit, contract and integration tests,
  ktlint and JaCoCo report generation,
- runs `./gradlew jacocoTestCoverageVerification` explicitly,
- uploads test, ktlint, coverage and test-result reports even when the build fails.

A failing test, lint violation or coverage floor turns the check red. The
integration tests run because `ubuntu-latest` includes Docker.

## Release

Pushing a tag that starts with `v` triggers `.github/workflows/release.yml`:

```bash
git tag v0.1.0
git push origin v0.1.0
```

The workflow builds the executable jar with `:service:buildFatJar`, verifies that
`service/build/libs/service-all.jar` exists, and creates a GitHub Release with
generated release notes and the jar attached.

## Collaboration

- Branch names use `feat/`, `fix/`, `test/`, `docs/`, `refactor/`, `chore/` or
  `ci/` prefixes and short hyphenated descriptions.
- Commits follow Conventional Commits and contain one logical change.
- Every pull request needs at least one approval from another team member. The
  author never merges their own pull request.
- CI must be green before merging. Squash merge into `main`.
- Use the pull request template and the task issue template.
- Architectural decisions live in [`docs/decisions`](docs/decisions). Add a new ADR
  instead of rewriting an accepted one.
- CODEOWNERS is intentionally not added yet because the owner handles are still
  being decided; add it once they are.

See [`BRANCHING.md`](BRANCHING.md) for the full rules.

## Layout

```
.
|-- docker-compose.yml
|-- .env.example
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
|-- docs/
|   |-- api.md
|   `-- decisions/
|-- .github/
|   |-- workflows/
|   |-- pull_request_template.md
|   `-- ISSUE_TEMPLATE/
|-- BRANCHING.md
`-- PROJECT_LOG.md
```
