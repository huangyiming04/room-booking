# Member A: CLI and failure handling

| Field | Value |
| ----- | ----- |
| Author | Kai Junhan (开俊涵) |
| Student ID | 202583930010 |
| Class | Software Engineering 01 |
| Work date | 2026-12-03 |
| Branch | `feat/cli-commands-and-exit-codes` |
| Main synchronized before revision | `6b12b81` |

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
mapping required by Issue #1: 0 success, 1 usage error, 2 service rejection,
3 unreachable/timeout and 4 response contract mismatch. `add`, `list`, `show` and
`cancel` each support help. Configuration reads `--base-url`, `ROOM_BOOKING_URL`,
then the legacy `ROOM_BOOKING_BASE_URL` before the default URL.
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
Transport failures name the target URL and cause, report an unconfirmed outcome
and exit 3. Mutations are not
retried automatically because a timed-out request may already have been applied.

## Verification evidence

Verification was performed on Windows using a project-local JDK 25.0.2 and the
committed Gradle wrapper. No machine-specific JDK path or dependency was added to
the project build configuration.

| Check | Observed result |
| ----- | --------------- |
| Baseline CLI tests | 14 passed |
| Updated CLI tests | 55 passed; 0 failed, 0 errors, 0 skipped |
| CLI line coverage | 347 / 372 = 93.28% |
| CLI branch coverage | 152 / 179 = 84.92% |
| ktlint and existing CLI coverage gate | Passed |
| Packaged JVM process checks | 21 passed |
| Full multi-module clean build | Passed; 92 passing test results and 7 PostgreSQL integration tests skipped |

Commands:

```text
gradlew.bat :cli:ktlintFormat
gradlew.bat :cli:build :cli:installDist
python cli/verify_cli.py
gradlew.bat clean build :cli:installDist
```

The HTTP tests verify all four methods, request bodies, bearer authentication,
UTC conversion, escaped query parameters, page metadata, empty pages, repeated
204 responses, validation details and status mappings. Negative cases include
malformed response JSON, an unexpected success status, mismatched page metadata,
invalid later rows, redirects and deterministic connection/DNS/timeout failures.
No port binding or sleep is used by the JVM HTTP tests. The process-level check
separately observes exactly one mutation request on the real default timeout.

The process check uses the installed distribution and new Java processes rather
than calling `Cli.run` alone. It records actual stdout, stderr, exit statuses,
timings, requests and distribution SHA256 values in
`out/verification/cli-process-results.json`. JVM test and coverage reports are in
`cli/build/reports/`; revision build logs and metrics are in
`out/verification/review-fix/`. CI also runs the packaged-process check and uploads
its JSON evidence. The test dependency catalog and CLI lock file include the
Ktor test host and MockEngine at the existing Ktor version.
The full build also passed the domain and service lint/coverage gates. Docker was
unavailable for the PostgreSQL tests; these seven skips are not persistence
verification.

## Integration status and handoff

Client success paths are verified against in-process Ktor testApplication stubs.
The separate packaged-process check uses a loopback fixture. These checks do not
prove the group's PostgreSQL behavior. At synchronized main `6b12b81`, the service
list and cancellation routes return 501, which the client exposes as exit 2.
Full list/cancel integration awaits the other members' service changes.

Member B should preserve the page fields `items`, `limit`, `offset` and ordering
defined by the contract. Member C should return 204 for both first and repeated
cancellation, and 404 for an unknown id. After their changes land, run the four
commands against the service, inspect the persisted results, and record the
integrated evidence separately.

## Demonstration sequence

1. Build the installed launcher and show offline help.
2. Call public health without a token, then configure the reservation token.
3. Create a future reservation and copy its returned id into the show command.
4. List its UTC day with two page offsets after the day-query implementation lands.
5. Cancel twice and get the record again after cancellation implementation lands.
6. Demonstrate invalid UUID (exit 1), service rejection such as authentication,
   missing id or conflict (exit 2), unavailable service (3), and a malformed
   response using the client fixture (4). Capture `$LASTEXITCODE`
   immediately after each launcher invocation.
7. Run the reproducible fixture checks for server failures and uncertain writes;
   identify these as client fixtures during the demonstration.

The runnable command reference and recovery guidance are in
[`docs/cli.md`](../cli.md). Review and merge require another team member under
`BRANCHING.md`. No tag or release is part of this contribution.
