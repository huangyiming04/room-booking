# 0003 - Split the codebase into domain, service and cli

- Status: accepted
- Date: 2026-12-03

## Context

Three people work in parallel. Some code is pure business rules, some is HTTP and
database wiring, and some is a client. Without boundaries, framework types and
database details leak into the rules, and each change can break unrelated code.

## Options

1. **One module** - least build overhead, but every dependency is available
   everywhere and boundaries exist only by convention.
2. **Two modules (domain and application)** - protects the domain, but the CLI then
   depends on the whole server module and pulls in server libraries.
3. **Three modules (domain, service, cli)** - one module per deployable concern and
   a shared domain with no framework dependencies.

## Decision

Use three Gradle modules:

- `:domain` contains `Resource`, `Reservation`, `TimeRange`, validation rules and
  error types. It depends on the Kotlin standard library and the JDK only.
- `:service` contains Ktor, routing, authentication, persistence and migrations. It
  depends on `:domain`.
- `:cli` contains argument parsing, an HTTP client and response mapping. It depends
  on `:domain`.

Dependencies point one way: `service` and `cli` depend on `domain`, never the
reverse, and `cli` does not depend on `service`.

## Consequences

- Domain tests are fast and cannot accidentally start a server or a database.
- The CLI can reuse the domain model without pulling in Ktor server or JDBC.
- A change to the HTTP layer cannot change the domain without an explicit edit.
- The build has three modules and a shared convention setup, which is a small cost
  compared with the isolation it buys.
