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
