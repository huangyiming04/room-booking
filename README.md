# Room Booking

A multi-module Kotlin service for booking shared resources by time slot, with an
HTTP API, a PostgreSQL schema and a command-line client.

## Status

All four reservation endpoints are implemented end to end:

- `GET /health` is public.
- `POST /reservations`, `GET /reservations`, `GET /reservations/{id}` and
  `DELETE /reservations/{id}` are served by the same application.
- Cancellation is idempotent, keeps the row for history and returns `204`; an unknown
  id returns `404`.
- The PostgreSQL schema, Flyway migration, JDBC repository and the composition root
  are in place. Startup runs the migrations and injects the repository into routing.
- The API contract, error envelope, contract tests and CI are in place.

## Current tasks

Member A owns the CLI commands, exit codes and service-unavailability handling.
See [`docs/cli.md`](docs/cli.md) for usage and
[`docs/contributions/member-a-cli.md`](docs/contributions/member-a-cli.md) for the
implementation report and handoff.

The first-day server tasks are complete. Cancellation is documented in
[`docs/contributions/member-c-cancel.md`](docs/contributions/member-c-cancel.md);
day listing and its performance evidence are in
[`docs/contributions/member-b-day-listing.md`](docs/contributions/member-b-day-listing.md).

## Quick start

Requirements:

- JDK 25.
- Docker with Compose for the local database and the integration tests. The tests
  start their own PostgreSQL container with Testcontainers, so `docker compose up` is
  not needed for them, but a running Docker engine is. Without it the integration
  tests are skipped, service line coverage drops from 83.73% to 55.02%, and
  `./gradlew jacocoTestCoverageVerification` fails against the 0.57 floor. CI always
  runs the tests.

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

The reservation endpoints require `Authorization: Bearer dev-token`. Creating,
reading, listing and cancelling reservations work end to end.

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

The service reads its database settings from `application.conf`. Each value can be
overridden with `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` and
`DATABASE_POOL_SIZE`. The defaults match `.env.example`. The service does not read
`.env` itself; export the matching variables if you change the credentials there.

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
| Unit / client HTTP | Domain rules, time ranges, CLI parsing, Ktor stub request/response handling and failure mapping | No | `domain/src/test`, `cli/src/test` |
| Contract | Health, auth, 201/204/400/401/404/409/422/500 bodies, validation details and response serialization | No | `service/src/test/.../ContractTest.kt`, `ReservationResponseTest.kt` |
| Integration | Flyway, exclusion constraint, JDBC repository and the POST/GET/DELETE HTTP flows against real PostgreSQL | Yes | `service/src/test/.../persistence`, `ReservationFlowIntegrationTest.kt` |

Useful commands:

```bash
./gradlew test
./gradlew :domain:test :cli:test
./gradlew :service:test --tests "roombooking.service.ContractTest"
./gradlew :service:test --tests "roombooking.service.persistence.*"
```

Without Docker, the integration tests print a skip message and are skipped, but the
build still fails at the `:service` coverage floor (see [Coverage](#coverage)). CI runs
on `ubuntu-latest`, which provides Docker, so the integration tests are not skipped
there.

### Coverage

The coverage floors are line-coverage ratchets. Never lower them; raise them when
coverage improves on both configurations.

Measurements were taken on 2026-12-05 from `main` with
`.\gradlew.bat clean build --no-build-cache`, reading the `LINE` counters in
`build/reports/jacoco/test/jacocoTestReport.xml`. "With Docker" means the Docker
engine was reachable, so the Testcontainers integration tests ran. "Without Docker"
means the engine was stopped, so those tests were skipped. Coverage in `:domain` and
`:cli` does not depend on Docker.

| Module | With Docker | Without Docker | Floor |
| ------ | ----------- | -------------- | ----- |
| `:domain` | 57.30% | 57.30% | 0.56 |
| `:service` | 83.73% | 55.02% | 0.57 |
| `:cli` | 93.28% | 93.28% | 0.44 |

With Docker, `jacocoTestCoverageVerification` passes for every module. Without
Docker, `:domain` and `:cli` still pass, but `:service` measures 55.02% against the
0.57 floor, so the task fails. The floors are unchanged: the service floor cannot be
raised while the no-Docker measurement remains below it.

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

The service runs Flyway migrations during startup and then serves requests with the
injected repository. If the database is unreachable, startup fails instead of
starting in a partially usable state.

## CLI

The CLI implements `add`, `show`, `list` and `cancel`, plus public `health` and
offline help. Build the installed launcher to preserve its process exit codes:

```bash
./gradlew :cli:installDist
cli/build/install/room-booking/bin/room-booking health
cli/build/install/room-booking/bin/room-booking list --resource-id room-a --date 2026-12-10 --token dev-token
```

| Variable | Meaning |
| -------- | ------- |
| `ROOM_BOOKING_URL` | Service base URL, default `http://localhost:8080` |
| `ROOM_BOOKING_TOKEN` | Bearer token |

On Windows use `cli\build\install\room-booking\bin\room-booking.bat` and inspect
`$LASTEXITCODE` immediately afterward. Exit codes are 0 success, 1 usage error, 2 service rejection (HTTP 4xx/5xx),
3 unreachable/timeout and 4 response contract mismatch. Every reservation command
supports `--help`; `create`/`get` remain aliases for `add`/`show`.
See [`docs/cli.md`](docs/cli.md) for all commands, timeouts and retry guidance.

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

## Releasing

Cut a release from a commit that is already on `main` and has a green `CI` run.
The tag is annotated, not lightweight:

```bash
git checkout main
git pull --ff-only
git tag -a v0.1.0 -m "First release: create, read, list and cancel reservations"
git push origin v0.1.0
```

Pushing a tag that starts with `v` triggers `.github/workflows/release.yml`. The
workflow builds the executable jar with `:service:buildFatJar`, verifies that
`service/build/libs/service-all.jar` exists, and publishes a GitHub Release titled
after the tag with that jar attached.

The notes are generated by GitHub, not written by hand: the workflow calls
`gh release create --generate-notes`, which builds them from the merged pull
requests and commits since the previous tag.

The release job does not re-run the test suite. It relies on the tagged commit
having already passed `CI` on `main`, which covers the unit, contract and
PostgreSQL integration tests, ktlint, the coverage floors, the CLI exit-code check
and the packaged-server smoke test. Tagging a commit that never passed `CI` would
publish an unverified jar.

## Collaboration

Track team tasks, assignees, and status on the
[Room Booking project board](https://github.com/users/huangyiming04/projects/4).

- Branch names use `feat/`, `fix/`, `test/`, `docs/`, `refactor/`, `chore/` or
  `ci/` prefixes and short hyphenated descriptions.
- Commits follow Conventional Commits and contain one logical change.
- Every pull request needs at least one approval from another team member. The
  author never merges their own pull request.
- CI must be green before merging. Merge pull requests with a merge commit
  (Create a merge commit) so each pull request stays a visible unit on `main`.
- Use the pull request template and the task issue template.
- Architectural decisions live in [`docs/decisions`](docs/decisions). Add a new ADR
  instead of rewriting an accepted one.
- `.github/CODEOWNERS` assigns at least two owners to every path, so a pull
  request is never approved only by its author.

See [`BRANCHING.md`](BRANCHING.md) for the full rules.

## Use of AI coding assistants

Parts of the implementation, tests and documentation were drafted with AI coding
assistants. They were used as a writing tool inside constraints set before the
work started, not as a source of design:

- The API contract (`docs/api.md`, `contract/openapi.yaml`) and the error envelope
  were fixed first; generated code had to satisfy them, not the other way round.
- Architecture and schema choices are recorded as ADRs in `docs/decisions`: Ktor,
  the PostgreSQL range exclusion constraint, the three-module split. Each was
  argued and accepted before implementation.
- No generated change was merged on trust. Every pull request passed the build,
  unit, contract and PostgreSQL integration tests, ktlint and the coverage floor,
  and was approved by a member other than its author before merging.
- Documentation and tests were checked against real command output. The
  demonstration runs the packaged binary against a real schema, not mocks.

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
