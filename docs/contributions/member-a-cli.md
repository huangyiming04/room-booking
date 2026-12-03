# Member A: CLI and failure handling

| Field | Value |
| ----- | ----- |
| Author | Kai Junhan (开俊涵) |
| Student ID | 202583930010 |
| Class | Software Engineering 01 |
| Work date | 2026-12-03 |
| Branch | `feat/cli-commands-and-exit-codes` |
| Development baseline | `d314ff1` |

## Scope

Member A owns the four reservation commands, error-to-exit-code mapping and
service-unavailability behavior. This contribution extends the existing Kotlin
CLI within the group's Ktor project. Day-query SQL, performance/index experiments,
cancellation persistence and release automation belong to the other work streams.

## Problem and implementation

The baseline CLI provided command parsing and request DTOs but returned the same
exit code for an HTTP conflict and a network failure. The public health command
also required a token. Baseline verification passed 14 CLI tests; fresh-process
checks confirmed that unauthenticated health exited 2 and HTTP 409 exited 1.

The implementation retains the frozen HTTP contract and adds a stable result
mapping: 0 success, 1 unexpected/protocol failure, 2 usage/validation, 3
authentication, 4 not found, 5 conflict, 6 server failure and 7 unavailable service.
HTTP status determines the result even if a gateway returns a non-JSON error page.
The CLI prints field-level validation details to stderr and confirms success only
after receiving the expected status and a valid response.

`CommandParser` validates configuration, UUIDs, timestamp order, dates, pagination,
field lengths and option names before HTTP client construction. `ApiClient` sends
authenticated JSON requests, encodes query parameters and applies a 2-second
connection timeout and 5-second request/socket timeouts. Health permits an absent
token. Offline help constructs no client.

`Cli` separates success output from error diagnostics, validates complete list
pages before printing, and exposes pagination metadata. Redirects are disabled;
server diagnostics redact the configured token and remove control characters.
Transport failures report an unconfirmed outcome and exit 7. Mutations are not
retried automatically because a timed-out request may already have been applied.

## Verification evidence

Verification was performed on Windows using a project-local JDK 25.0.2 and the
committed Gradle wrapper. No machine-specific JDK path or dependency was added to
the project build configuration.

| Check | Observed result |
| ----- | --------------- |
| Baseline CLI tests | 14 passed |
| Updated CLI tests | 47 passed; 0 failed, 0 errors, 0 skipped |
| CLI line coverage | 330 / 349 = 94.56% |
| CLI branch coverage | 150 / 169 = 88.76% |
| ktlint and existing CLI coverage gate | Passed |
| Packaged JVM process checks | 21 passed |
| Full multi-module build | Passed; 84 tests passed and 7 PostgreSQL integration tests skipped |

Commands:

```text
gradlew.bat :cli:ktlintFormat
gradlew.bat :cli:build :cli:installDist
python cli/verify_cli.py
gradlew.bat build
```

The HTTP tests verify all four methods, request bodies, bearer authentication,
UTC conversion, escaped query parameters, page metadata, empty pages, repeated
204 responses, validation details and status mappings. Negative cases include
malformed response JSON, an unexpected success status, mismatched page metadata,
invalid later rows, redirects, refused connections and delayed writes. The timeout
test observes exactly one mutation request.

The process check uses the installed distribution and new Java processes rather
than calling `Cli.run` alone. It records actual stdout, stderr, exit statuses,
timings, requests and distribution SHA256 values in
`out/verification/cli-process-results.json`. JVM test and coverage reports are in
`cli/build/reports/`; raw local build logs are in `out/verification/`.
The full build also passed the domain and service lint/coverage gates. Docker was
unavailable for the PostgreSQL tests; these seven skips are not persistence
verification.

## Integration status and handoff

Client success paths are verified against loopback HTTP fixtures. They do not
prove the group's PostgreSQL behavior. At baseline `d314ff1`, the actual service
list and cancellation routes return 501, which the client exposes as exit 6.
Full list/cancel integration awaits the other members' service changes.

Member B should preserve the page fields `items`, `limit`, `offset` and ordering
defined by the contract. Member C should return 204 for both first and repeated
cancellation, and 404 for an unknown id. After their changes land, run the four
commands against the service, inspect the persisted results, and record the
integrated evidence separately.

## Demonstration sequence

1. Build the installed launcher and show offline help.
2. Call public health without a token, then configure the reservation token.
3. Create a future reservation and copy its returned id into the get command.
4. List its UTC day with two page offsets after the day-query implementation lands.
5. Cancel twice and get the record again after cancellation implementation lands.
6. Demonstrate invalid UUID (exit 2), rejected authentication (3), missing id (4),
   overlapping time slot (5), and unavailable service (7). Capture `$LASTEXITCODE`
   immediately after each launcher invocation.
7. Run the reproducible fixture checks for server failures and uncertain writes;
   identify these as client fixtures during the demonstration.

The runnable command reference and recovery guidance are in
[`docs/cli.md`](../cli.md). Review and merge require another team member under
`BRANCHING.md`. No tag or release is part of this contribution.
