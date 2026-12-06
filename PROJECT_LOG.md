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

## 2026-12-03 - Member A: CLI commands, exit codes and unavailable service

Author: `Kai-Junhan`.
Branch: `feat/cli-commands-and-exit-codes`, based on `d314ff1`.

### Scope and decisions

The current member allocation assigns CLI work to A, day querying and performance
evidence to B, and cancellation plus release verification to C. This supersedes
the earlier cancellation task label in this log. Member A's change touches the CLI
and its documentation; the service implementation and frozen API are unchanged.

The existing four reservation commands now use stable exit codes: success 0,
unexpected/protocol failure 1, usage/validation 2, authentication 3, missing record
4, conflict 5, server failure 6, unavailable service 7. Public health no longer
requires a token, and help runs offline. Request/socket timeouts are 5 seconds;
connection timeout is 2 seconds. No mutation is automatically retried. A timeout
reports an unconfirmed outcome and asks the caller to query before retrying.

Input validation runs before HTTP. Expected response statuses and complete list
pages are checked before success output. HTTP status controls error classification
even for non-JSON gateway errors. Error details go to stderr with token redaction
and control-character removal. No dependency or shared build changes were needed.

### Verification

- Baseline: 14 CLI tests passed; fresh processes confirmed health without a token
  exited 2 and HTTP 409 exited 1.
- `gradlew.bat :cli:build :cli:installDist`: passed with 47 CLI tests, no failures,
  errors or skips; ktlint and the existing coverage floor passed.
- CLI coverage: 330/349 lines (94.56%) and 150/169 branches (88.76%).
- `python cli/verify_cli.py`: 21 fresh-JVM scenarios passed against a loopback HTTP
  fixture, including all four commands, status mapping, connection refusal and the
  default timeout with exactly one POST request.
- `gradlew.bat build`: passed across all modules; 91 tests discovered, 84 passed,
  7 PostgreSQL integration tests skipped because Docker was unavailable.

Verification used JDK 25.0.2 stored under ignored `out/tools`, without changing the
machine's Java settings. Local Gradle invocations used a temporary Gradle home and
`-Dorg.gradle.jvmargs=-Xmx2g -Dfile.encoding=COMPAT` for the Windows workspace path.
Evidence is in ignored `out/verification/`: `baseline-build.log`,
`baseline-process.json`, `cli-build.log`, `cli-process-results.json`,
`cli-metrics.json` and `full-build.log`. The process evidence includes the tested
distribution JAR SHA256 values.

### Handoff

The English command reference is `docs/cli.md`; the report chapter and demo
sequence are `docs/contributions/member-a-cli.md`. List and cancellation success
paths currently use client fixtures because the corresponding baseline server
routes still return 501. Run integrated persistence and command checks after B/C
land their changes. Another member must review and merge under `BRANCHING.md`;
release tags remain in C's scope.

## 2026-12-03 - Align Member A CLI with Issue #1 and review

The initial client contribution used command names and exit codes inherited from
the skeleton instead of the task issue. This revision follows Issue #1 and the
review on PR #5. Latest main `6b12b81` was merged into the existing feature branch
before editing, preserving the open PR and its review history.

### Changes

- Primary commands are `add`, `list`, `show`, `cancel`, each with offline help.
  `create` and `get` remain compatibility aliases.
- Exit codes are exactly 0 success, 1 usage, 2 service rejection, 3 unavailable
  or timed out, and 4 response contract mismatch. HTTP 4xx/5xx are rejections;
  unexpected success statuses, redirects, malformed success bodies and invalid
  page/domain data return 4 without success output.
- URL precedence is `--base-url`, `ROOM_BOOKING_URL`, legacy
  `ROOM_BOOKING_BASE_URL`, then `http://localhost:8080`.
- Unavailable diagnostics include the target URL and cause. Timeouts still leave
  write outcomes unconfirmed and never automatically retry mutations.
- Table cells escape backslash, pipe, tab, CR and LF, preserving one output row
  per reservation even when a purpose contains `a|b` followed by a newline.
- JVM HTTP tests now use an in-process Ktor TestApplication stub without opening
  ports. MockEngine deterministically injects refusal, DNS and timeout failures;
  no sleep is used in those tests. Test-only dependencies use the existing Ktor
  version and the CLI dependency lock was regenerated.
- CI now builds the installed CLI, runs `cli/verify_cli.py` and uploads its JSON
  results. The script clears both primary and legacy URL environment variables.
- README, command reference and report chapter now describe the task contract.

### Verification

`gradlew.bat clean build :cli:installDist` passed on the project-local JDK 25.0.2.
All module lint and existing coverage gates passed. CLI: 55 tests, zero failures,
errors or skips; coverage 347/372 lines (93.28%) and 152/179 branches (84.92%).
Across modules there are 99 test results: 92 passing and 7 PostgreSQL integration
skips; unchanged domain/service tasks reused Gradle cache results. PostgreSQL
behavior is still pending real integration after the other service changes.

`python cli/verify_cli.py` passed 21 fresh-JVM checks using the updated command
names and 0-4 exit codes, including the default request timeout and one POST.
Raw revision logs, original source archive/SHA256, metrics and recovery check are
kept in ignored `out/verification/review-fix/`. The primary process JSON includes
the installed distribution JAR SHA256 values.

The preceding log entry is historical evidence of the first implementation;
its 0-7 exit mapping is superseded by this revision. PR #5 requires another
member's approval and merge; no review approval or integrated B/C success is
claimed by these local checks.

## 2026-12-03 - Contribution-note publication conventions

Author: `Kai-Junhan`.

The follow-up review of PR #5 confirmed that the CLI behavior matches Issue #1.
It requested two content changes: contribution records use the GitHub handle
without personal or course identifiers, and the query-encoding fixture uses
`room & café` so the sample remains non-ASCII within the English repository.
Both the input and expected decoded resource id were updated together, preserving
the URL-encoding assertion. `BRANCHING.md` now explicitly records the contribution
note convention for the other work streams.

`gradlew.bat :cli:check` passed: 55 tests, no failures or skips, ktlint and the
existing coverage gate passed. A tracked-file scan found no remaining Chinese
text or the removed identifiers. Runtime sources and HTTP behavior are unchanged.
Local backup, hashes, review records and test output are kept under ignored
`out/verification/content-review-fix/`; restoring the original files into a separate
copy was verified by SHA256. PR approval and merge remain another member's action.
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

`./gradlew build` passes with 36 service tests, all integration tests executing against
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

## 2026-12-03 - Cancellation: idempotent DELETE without deleting history

Author: `huangyiming04`.
Branch: `feat/cancel-reservation`, based on `bd0f40a`.

### Scope and decisions

`DELETE /reservations/{id}` now cancels a reservation through
`JdbcReservationCancellation` and `CancelReservationRoute`. The row is updated, never
deleted, so `GET /reservations/{id}` still returns it with `status: CANCELLED` while
the day listing hides it through its existing `status = 'ACTIVE'` predicate.

**One UPDATE without a status predicate.** The SQL is
`UPDATE reservations SET status = 'CANCELLED' WHERE id = ?`. The route must
distinguish an unknown id (`404`) from a repeated cancellation (`204`), and
`executeUpdate()` reports whether a row matched. Filtering on `status = 'ACTIVE'`
would make the second call match nothing and turn idempotency into `404`, which the
contract forbids. PostgreSQL counts a matched row even when the assigned value is
unchanged, so the same statement satisfies both requirements.

**Cancelling after the start is allowed.** The frozen contract says nothing about the
reservation's starting time, so this change adds no rule. A reservation whose interval
has begun can be cancelled and returns `204`. A new rejection would be a contract
change and is out of scope.

**The route renders nothing on success.** `204` has no body by contract; the route
does not look up or serialize the reservation. Invalid UUIDs keep the existing
`400 validation_failed` path, unknown ids return `404`, and repository SQL failures
follow the shared mapping through `respondRepositoryFailure`.

**Contract artefacts drop `501`.** All four reservation operations are implemented, so
the stale `501 NotImplemented` responses were removed from `contract/openapi.yaml` and
the `501` rows from `docs/api.md`. The now-unused `notImplementedResponse` helper was
deleted as well. Historical log entries keep their original wording.

### Verification

`./gradlew clean build` passes on JDK 25 with Docker running: 118 tests, no failures,
errors or skips. The split is 15 domain tests, 55 CLI tests, 26 contract and
serialization tests, and 22 PostgreSQL integration tests. The new cancellation cases
cover 204 with an empty body, a repeated 204, unknown 404, missing token 401, a row
retained as `CANCELLED`, repeated cancellation at the database layer, an unknown id,
the exclusion constraint released for rebooking, absence from the day listing, and the
HTTP cancel/rebook/list flows.

ktlint passes and service line coverage is 82.73% (412 of 498 lines) against the 0.57
floor, so no floor change was needed. Docker was not running at first, so the
integration tests skipped and service coverage fell to 0.54, below the floor; starting
Docker and rerunning `:service:test` executed all 22 integration tests and the floor
passed.

### Open items

- CI runs the same integration suite on `ubuntu-latest`; confirm the pull request check
  is green before merge.
- Release tagging remains outside this task, as Issue #3 defines it.

## 2026-12-03 - Service startup: one Ktor module entry point, smoke-tested in CI

### Symptom

`java -jar service/build/libs/service-all.jar` and `./gradlew :service:run` both failed
before serving any request:

```
Exception in thread "main" java.lang.IllegalArgumentException: Failed to inject parameter
`repository: roombooking.service.persistence.ReservationRepository` in module function
`fun io.ktor.server.application.Application.module(ReservationRepository, kotlin.String, java.time.Clock): kotlin.Unit`
Caused by: java.lang.IllegalArgumentException: No module injector configured
```

### Root cause

`Application.kt` declared two functions named `module`: the no-argument composition root
and a test-facing overload taking a repository, a token and a clock. `application.conf`
names `roombooking.service.ApplicationKt.module`, and Ktor resolves a module by name and
reflection. With two overloads it selected the parameterized one, then had no injector
for `ReservationRepository`, so startup aborted.

### Why the tests missed it

Every Ktor test calls the function directly through
`testApplication { application { module(...) } }`. Kotlin's compile-time overload
resolution picks the intended function, so the contract and integration suites never
exercised the reflective path Ktor uses when it loads `application.conf`. The packaged
jar and `:service:run` were the only places that path ran, and CI built the jar but
never started it.

### Fix

The test-facing overload is now `moduleWithDependencies`, and `ContractTest` calls it.
The no-argument `module()` is the only function named `module`, so `application.conf`
needs no change and Ktor has nothing to disambiguate. The dependency-injection seam for
tests is preserved and the routing behavior is unchanged.

### New CI gate

`.github/workflows/ci.yml` now starts a `postgres:17-alpine` service container (database,
user and password `roombooking`, health-checked with `pg_isready`) and, after the build,
coverage and CLI verification steps, runs `Smoke test the packaged server`. The step
builds the fat jar, starts it with `API_TOKEN`, `DATABASE_URL`, `DATABASE_USER` and
`DATABASE_PASSWORD`, polls `GET /health` once a second for up to 60 seconds, requires
status 200, and always stops the process through an EXIT trap. On timeout it prints the
server log and fails the job.

### Verification

Against the Compose PostgreSQL 17 container on `localhost:5432`:

```
$ java -jar service/build/libs/service-all.jar
... Successfully applied 1 migration to schema "public", now at version v1
... Application started in 1.107 seconds.
... Responding at http://127.0.0.1:8080
$ curl http://localhost:8080/health
HTTP 200
{"status":"ok"}
```

`./gradlew :service:run` also answered `GET /health` with `200` and
`{"status":"ok"}`. The full `./gradlew build` stays green, including the contract tests
and the PostgreSQL integration tests.

## 2026-12-03 - First release: v0.1.0

### Result

Annotated tag `v0.1.0` points at `fefa64d`, the merge commit of pull request #8. That
commit's `CI` run (47109382606) passed on `main`, including the packaged-server smoke
test, so no local rerun was needed before tagging.

The `Release` workflow (47109924558) passed on its first attempt and published
https://github.com/huangyiming04/room-booking/releases/tag/v0.1.0 with the asset
`service-all.jar` (36,183,802 bytes, non-zero). The generated notes list the merged
pull requests #4 through #8.

### Decisions

**Annotated tag on the merge commit.** The tag carries a message and the commit it
releases. It was created only after `CI` had built and started the artefact, so the
published jar is the one that answered `GET /health` with `200`.

**The release job does not rerun the tests.** It builds the fat jar, checks that it
exists, and publishes it. The tagged commit already passed `CI`, including the
packaged-server smoke test against PostgreSQL; repeating the suite in the release job
would only delay publication.

**Notes stay generated.** `gh release create --generate-notes` derives the notes from
the pull requests and commits since the previous tag, so the change history remains
the single source. The process is documented in the README "Releasing" section.

### Open items

- The release job still verifies only that the jar file exists; it does not start it.
  The packaged-server check runs in `CI` for `main`, so a tag may only point at a
  commit with a green `CI` run.

## 2026-12-05 - Corrected coverage measurements

### Result

`README.md` stated two incompatible service coverage figures: about 0.54 without the
integration tests and 57.40% in the coverage table. Both were replaced with values
measured on `main`, read from the `LINE` counters in each module's
`build/reports/jacoco/test/jacocoTestReport.xml` after
`.\gradlew.bat clean build --no-build-cache`:

| Module | With Docker | Without Docker | Floor |
| ------ | ----------- | -------------- | ----- |
| `:domain` | 57.30% | 57.30% | 0.56 |
| `:service` | 83.73% | 55.02% | 0.57 |
| `:cli` | 93.28% | 93.28% | 0.44 |

With the Docker engine running, the build and `jacocoTestCoverageVerification` both
exited 0. With it stopped, the Testcontainers tests were skipped, `:service` dropped
to 55.02%, and both commands exited 1 against the 0.57 floor. The table's old
`:domain` figure of 56.82% was also stale; the measured value is 57.30%.

### Decisions

**Floors stay unchanged.** The service floor remains at 0.57 because the no-Docker
configuration already fails it at 55.02%. Raising the floor would leave that
configuration further below the limit, so it stays until the skipped tests no longer
carry so much of the service measurement.
