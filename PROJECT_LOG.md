# Project Log

## 2026-12-03 - Repository skeleton, contract and CI

Starting point for the team repository. This entry records the choices that shape
the rest of the project.

### Decisions

**Ktor with Netty instead of Spring Boot.**
The service is a small HTTP API. Ktor keeps the runtime and the test setup light,
works with coroutines end to end, and ships a test host that starts the application
without a real port. Spring Boot would add a larger dependency surface and slower
startup for no benefit at this size.

**PostgreSQL with `tstzrange` and a GiST exclusion constraint.**
Overlap detection is a data integrity rule, not just an application check. Storing
the period as a range and adding `EXCLUDE USING gist (resource_id WITH =, period WITH &&)
WHERE (status = 'ACTIVE')` lets the database reject conflicting writes atomically.
This avoids the read-then-write race that a service-level check alone would leave
open. `btree_gist` provides the equality operator for the text resource id. The
constraint matches the contract: intervals are half-open, cancelled reservations do
not block a slot, and a write that conflicts fails with a unique database error.

**Three modules: `:domain`, `:service`, `:cli`.**
The domain model, time range semantics and validation rules have no framework
dependencies, so they compile and test quickly and cannot accidentally depend on
Ktor or JDBC. The service owns transport, authentication and persistence. The CLI
reuses the domain model for parsed responses and keeps its own HTTP client. This
keeps the dependency direction one-way: `service` and `cli` depend on `domain`,
never the reverse.

**kotlinx.serialization.**
It integrates directly with Ktor content negotiation, needs no reflection and keeps
DTOs explicit. The domain model stays free of serialization annotations; HTTP DTOs
live at the edges.

**Gradle Kotlin DSL with a version catalog and dependency locking.**
One catalog (`gradle/libs.versions.toml`) is the single place for versions. Lock
files make the resolved dependency graph reproducible. The wrapper is committed so
every machine and CI use the same Gradle version.

**JDK 25 toolchain.**
The toolchain pins compilation and test execution to Java 25 regardless of the
machine default. CI installs Temurin 25.

**JaCoCo with a 0.0 minimum.**
Coverage is collected and reported from the start, but the gate is a placeholder so
the skeleton can land before the feature code exists. The minimum is raised once
the service layer has tests.

**Testcontainers integration test conditional on Docker.**
The migration test proves that Flyway applies the schema and that the exclusion
constraint rejects overlaps. It is skipped with an explicit message when Docker is
not available, so `./gradlew build` never depends on a database or a container
runtime. CI runs it because the runner provides Docker.

**Static bearer token.**
D1 needs one authenticated caller, not a user store. The token comes from
`API_TOKEN`; comparison uses a constant-time check. The contract defines `401`
separately so a real identity provider can replace it later without changing the
error shape.

### Verification

`./gradlew build` passes on JDK 25: compilation, unit tests, ktlint and JaCoCo
verification. The reservation endpoints intentionally return `501 not_implemented`
until the persistence layer lands. The migration test is skipped on machines
without Docker and runs when Docker is present.

### Open items

- Implement the PostgreSQL reservation repository and wire the four reservation
  handlers.
- Add service-level tests for creation, conflict and cancellation.
- Raise the JaCoCo minimum after the service tests exist.
- Decide whether resources need their own table and endpoints.
- Add structured request logging and request ids.

## 2026-12-03 - Collaboration baseline before feature work

The first skeleton proved that the build and the contract exist. This entry adds
what three people need before they split: a one-command database, a migration that
enforces the conflict rule, contract tests, review templates and a release path.

### Decisions

**Land the migration and the exclusion constraint now.**
Overlap prevention is the core invariant of the product. If the three feature
streams started before the schema and the constraint existed, each one could
invent its own conflict check and the repository would end up with different
behaviour. The constraint is also the only part of the system that cannot be
added later without touching production data, so it belongs in the first
migration.

**Store `starts_at` and `ends_at` instead of a stored range column.**
The contract talks about start and end timestamps, and JDBC mapping is simpler
with two columns. The range exists only inside the exclusion constraint, where
`tstzrange(starts_at, ends_at, '[)')` expresses the half-open interval without
duplicating data. The domain `TimeRange` stays the single representation in
Kotlin.

**Implement `create` and `findById` in JDBC, leave `cancel` and
`findByResourceAndDay` as declared TODOs.**
The first two prove that the schema and the mapping agree. The other two are
small queries but belong to the feature work that will also decide their
behaviour, so they stay explicit TODOs instead of guessed implementations or
in-memory fakes.

**Write the contract tests before the handlers.**
The tests for 400, 401, 404 and 501 turn `docs/api.md` into executable checks.
When the handlers arrive, a passing test suite shows that the error envelope and
the status codes did not drift. They also let the three streams work against a
stable interface instead of negotiating response shapes in review.

**Run the database with Compose and a committed `.env.example`.**
A single `./gradlew :service:flywayMigrate` starts PostgreSQL, waits for its
health check and applies the migrations. Nobody needs to install PostgreSQL or
remember psql commands. The volume keeps data between runs, and the `.env` file
stays out of Git.

**Set coverage floors from the measured values.**
The floors are domain 0.56, service 0.47 and cli 0.44, each rounded down from the
local measurement. They are ratchets: feature branches may raise them, never
lower them. The service measurement excludes the Docker-only integration tests,
so CI coverage is higher and the floor remains safe.

**Add the release workflow now.**
Tagging is cheap to automate and expensive to improvise later. The workflow
builds the executable jar with the Ktor Gradle plugin and creates a GitHub
Release with generated notes.

### Verification

`./gradlew clean build` passes on JDK 25. The current test split is 27 unit
tests, 10 contract tests and 5 integration tests. Local Docker was not running,
so the integration tests printed a skip message and were reported as skipped;
CI runs them on a Docker-capable runner. The executable jar was started locally
and answered `GET /health` and a validation error with the expected bodies.

### Open items

- Implement `cancel` and `findByResourceAndDay` in the JDBC repository.
- Wire the repository into the service and implement the four reservation
  handlers.
- Map SQLSTATE `23P01` to `409 time_conflict` in the service layer.
- Apply the semantic domain rules (start in the past, maximum duration) in the
  create handler and return `422`.
- Raise the coverage floors as the service tests grow.
- Add CODEOWNERS when the repository owner handles are decided.

## 2026-12-03 - Shared trunk: create and get vertical slice

The collaboration baseline left the service disconnected from the database. This
entry closes the shared trunk so the remaining work can split into two independent
feature tasks.

### Decisions

**Wire the composition root at startup.**
`Application.module()` now reads the database settings, creates the Hikari pool,
runs Flyway, injects the repository into routing and closes the pool when the
application stops. A second `module(repository, apiToken, clock)` overload accepts a
repository and clock so contract tests never touch a database, while the HTTP flow
integration test exercises the production composition root against PostgreSQL.

**Introduce the response DTOs before the list feature.**
`ReservationResponse` and `ReservationPageResponse` mirror the contract exactly, and
`Instant.toString()` provides UTC values with the `Z` designator. A serialization
test asserts every field and the page envelope, so the list task only has to supply
rows, not invent response shapes.

**Implement create and get end to end.**
`POST /reservations` runs contract validation, domain rules and repository create,
then returns `201` with `Location` and the reservation body. SQLSTATE `23P01` maps to
`409 time_conflict`; other SQL errors log server-side and return a generic `500`.
`GET /reservations/{id}` returns `200` or `404`. Domain semantic violations such as
a past start or a duration above eight hours return `422`, separate from the `400`
parameter errors.

**Split the remaining work by file ownership.**
`cancel` and `findByResourceAndDay` now live in separate helper classes and separate
route files. `JdbcReservationRepository` and `ReservationRoutes` already delegate to
them, so the two remaining tasks can proceed without editing shared files.

### Verification

`./gradlew clean build --rerun-tasks` passes with 54 tests: 27 unit, 20 contract and
serialization, 7 integration. Docker was still unavailable locally, so all 7
integration tests were skipped with explicit messages; the migration SQL and the
production composition root have not yet run against a real PostgreSQL locally. CI
runs them on a Docker-capable runner. Measured line coverage is 56.82% for domain,
57.40% for service and 44.69% for cli; the service floor rose from 0.47 to 0.57.

### Open items

- Task A: cancellation route and JDBC implementation.
- Task B: day listing route and JDBC query.
- Raise the coverage floors when the remaining tests land.
- Add CODEOWNERS when the owner handles are decided.

## 2026-12-03 - Member B: day listing and performance evidence

Author: hutingyu-nuist.
Branch: `feat/day-listing`, based on `6b12b81`.

### Scope and decisions

`GET /reservations` now lists active reservations for one resource and one UTC day.
The window is `[dayT00:00:00Z, nextDayT00:00:00Z)` and the SQL predicate is
`starts_at < nextDay AND ends_at > day`, so a booking that begins the previous day still
appears while one that begins exactly at the next day's midnight does not. Ordering is
`starts_at ASC, id ASC` and the database applies `LIMIT`/`OFFSET` after the sort, so the
route never materialises a whole day. The route applies and echoes the effective
`limit` (default 20) and `offset` (default 0). Cancelled rows are filtered in SQL.

### Performance evidence

Method: `service/verify_day_query_performance.sql`, run once against a containerised
PostgreSQL 17 with 10 000 seeded rows (50 resources, one-hour slots, no overlaps). The
query under test is the production query for `room-7` on the UTC day 2026-12-02 with
`LIMIT 20`. "Before" drops `reservations_resource_starts_at_idx`; "after" recreates it
exactly as `V1__create_reservations.sql` defines it.

Without the index:

| Metric | Value |
| ------ | ----- |
| Plan | `Bitmap Heap Scan` driven by `Bitmap Index Scan on reservations_no_overlap` |
| Buffers | 149 shared hits |
| Planning time | 0.261 ms |
| Execution time | 0.211 ms |

With the index:

| Metric | Value |
| ------ | ----- |
| Plan | `Index Scan using reservations_resource_starts_at_idx`, then `Incremental Sort` |
| Buffers | 32 shared hits + 2 reads |
| Planning time | 0.228 ms |
| Execution time | 0.063 ms |

Interpretation: at this size the query does not fall back to a sequential scan, because
the exclusion constraint already provides a GiST index on `resource_id`. The btree index
still cuts execution time by about 3.3x and buffer accesses by about 4.4x: it covers
`(resource_id, starts_at)` in one structure, so the planner can skip the bitmap heap
scan and the full sort. The effect is an ordering-and-I/O win, not a scan-type win.

Change made as a result: none to the schema. `V1` already ships the index, so the
conditional `V2` migration in the task does not apply; the measurement confirmed the
existing definition is the one the planner picks.

### Verification

`./gradlew build` passes with 42 service tests, all integration tests executing against
PostgreSQL through Testcontainers. The contract tests assert the paging passthrough and
that an offset past the total returns `200` with an empty `items` array. The day-query
tests cover the next-day boundary, the previous-day overlap, the cancelled exclusion,
`limit`/`offset` paging and the `id` tie-break; the tie-break test lifts the exclusion
constraint inside its own container, because two active reservations for one resource
cannot otherwise share a start.

### Open items

- The end-to-end "cancelled reservation disappears from the day listing" path still
  needs issue #3 to land; the query-level filter is already tested.
- Raised service coverage floor is unchanged; revisit once cancellation lands.
