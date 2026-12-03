# Command-line client

The CLI implements `add`, `show`, `list` and `cancel` against the reservation
HTTP contract. `create` and `get` remain compatibility aliases for `add` and
`show`. Each command supports `--help`. `health` is a public diagnostic command. Help works offline.

## Build and configuration

Use JDK 25 and the committed Gradle wrapper:

```bash
./gradlew :cli:build :cli:installDist
export ROOM_BOOKING_URL=http://localhost:8080
export ROOM_BOOKING_TOKEN=dev-token
cli/build/install/room-booking/bin/room-booking health
```

PowerShell:

```powershell
.\gradlew.bat :cli:build :cli:installDist
$env:ROOM_BOOKING_URL = 'http://localhost:8080'
$env:ROOM_BOOKING_TOKEN = 'dev-token'
$cli = '.\cli\build\install\room-booking\bin\room-booking.bat'
& $cli health
$LASTEXITCODE
```

Precedence is `--base-url`, `ROOM_BOOKING_URL`, the legacy
`ROOM_BOOKING_BASE_URL`, then the default
`http://localhost:8080`. `--token` overrides `ROOM_BOOKING_TOKEN`. Reservation
commands require a nonblank token. Health does not require one. Base URLs must be
absolute HTTP(S) URLs without credentials, query strings or fragments.

Use the installed launcher when checking exit codes. Running through
`:cli:run` wraps a failing client process in a Gradle failure and does not preserve
the CLI's exit code as the Gradle process exit code.

## Commands

The examples below use PowerShell and the `$cli` variable above. Choose a future
date when running creation against the real service.

```powershell
& $cli --help
& $cli add --resource-id room-a --owner alice --purpose 'Sprint planning' --starts-at '2026-12-10T09:00:00Z' --ends-at '2026-12-10T10:00:00Z'
```

Copy the returned UUID into `$id`, then run:

```powershell
$id = '6f0f0f0f-1111-2222-3333-444455556666' # replace with the returned UUID
& $cli show --id $id
& $cli list --resource-id room-a --date 2026-12-10 --limit 2 --offset 0
& $cli list --resource-id room-a --date 2026-12-10 --limit 2 --offset 2
& $cli cancel --id $id
& $cli show --id $id
```

| Command | HTTP request | Confirmed success |
| ------- | ------------ | ----------------- |
| `add` | `POST /reservations` | 201 and a valid reservation body |
| `show` | `GET /reservations/{id}` | 200 and a valid reservation body |
| `list` | `GET /reservations?resourceId=...&date=...&limit=...&offset=...` | 200 and a valid page |
| `cancel` | `DELETE /reservations/{id}` | 204 |
| `health` | `GET /health` | 200 with `status: ok` |

Timestamps require an explicit offset and are sent as UTC instants. Day filters
use UTC calendar dates. `limit` defaults to 20 and accepts 1 through 100; `offset`
defaults to 0 and accepts nonnegative 32-bit integers. Fetch another page by
increasing `offset`. UUIDs, dates, ranges, required values, field lengths, duplicate
options and unknown options are checked before making a request. Time-dependent
business rules remain authoritative on the server.

Successful reservation rows use ` | `-separated fields in this order: id,
resourceId, owner, status, startsAt, endsAt, purpose. List output ends with
`limit: N | offset: N | count: N`. An empty successful page prints
`No reservations.` and the metadata. Page metadata must match the request. All
rows are validated before any list output is printed. Within each cell,
backslash, pipe, tab, CR and LF are escaped as `\\`, `\|`, `\t`, `\r` and
`\n`, respectively, so content cannot create extra rows or delimiters.

## Exit codes

| Exit | Category | Trigger |
| ---- | -------- | ------- |
| 0 | Success | Valid success response or offline help |
| 1 | Usage error | Local argument or configuration error |
| 2 | Service rejected the request | HTTP 4xx or 5xx, including 400/401/404/409/422 |
| 3 | Service unreachable | Connection, DNS, transport or timeout failure |
| 4 | Response contract mismatch | Malformed success payload, unexpected 2xx/3xx, invalid page or domain data |

HTTP status determines the category, even when an error body is not JSON.
Structured errors print the server error code, status, message and field details
to stderr. Raw error pages and stack traces are not printed. Server diagnostic
text redacts the configured token and replaces control characters. Success data
goes to stdout; failures leave stdout empty.

```powershell
& $cli show --id $id
$code = $LASTEXITCODE
if ($code -eq 2) { Write-Host 'Inspect the service error and correct the request.' }
if ($code -eq 3) { Write-Host 'Check connectivity and query before retrying a write.' }
```

## Unavailable service and uncertain writes

Connection establishment is bounded to 2 seconds; request and socket timeouts
are 5 seconds. The CLI does not follow redirects or automatically retry failed
mutations. A connection or timeout failure exits 3 with a diagnostic naming the
target base URL and the failure cause
(connection failure, DNS resolution failure or timeout).
It does not return cached data or claim that a reservation was created/cancelled.
A timed-out write may already have reached the server: use `show` or `list` to
check its outcome before retrying. JVM startup is additional to the HTTP timeout.

## Verification and integration boundary

```bash
./gradlew :cli:build :cli:installDist
python cli/verify_cli.py
```

The JVM tests cover parsing, HTTP requests/responses and error handling using
Ktor testApplication stubs and deterministic transport-failure engines. The
standard-library Python script starts fresh Java
processes from the installed distribution and checks 21 scenarios, including the
actual process exit status, connection refusal and the default request timeout.
It writes commands, stdout, stderr, request records and distribution JAR SHA256
hashes to ignored `out/verification/cli-process-results.json`. CI runs the
process checks and uploads that evidence alongside the Gradle reports.

These fixtures validate the client contract, not PostgreSQL persistence. At the
development baseline `d314ff1`, list and cancellation on the group service still
return 501; the CLI reports exit 2. Once those server changes land, repeat the
add/show/list/cancel flow against the running service and verify pagination,
idempotent cancellation, cancellation history, conflict and database persistence.
