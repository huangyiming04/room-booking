# Cancellation: idempotent DELETE with history retained

| Field | Value |
| ----- | ----- |
| Author | huangyiming04 |
| Work date | 2026-12-03 |
| Branch | `feat/cancel-reservation` |
| Main synchronized before start | `bd0f40a` |

## Scope

`DELETE /reservations/{id}` for the room booking service, implemented across the
route, the JDBC cancellation helper and all test layers. Files touched:

- `service/src/main/kotlin/roombooking/service/CancelReservationRoute.kt`
- `service/src/main/kotlin/roombooking/service/persistence/JdbcReservationCancellation.kt`
- `service/src/main/kotlin/roombooking/service/Errors.kt` (removed the unused 501 helper)
- `service/src/test/kotlin/roombooking/service/ContractTest.kt`
- `service/src/test/kotlin/roombooking/service/FakeReservationRepository.kt`
- `service/src/test/kotlin/roombooking/service/ReservationFlowIntegrationTest.kt`
- `service/src/test/kotlin/roombooking/service/persistence/JdbcReservationCancellationTest.kt`
- `contract/openapi.yaml`, `docs/api.md`, `README.md`
- `PROJECT_LOG.md` and this note

## Decisions

**One UPDATE without a status predicate.** The statement is
`UPDATE reservations SET status = 'CANCELLED' WHERE id = ?`. The return value of
`executeUpdate()` answers one question: did an id match? An unknown id therefore
becomes `404`, and a second cancellation of the same id still matches and becomes
`204` again. Adding `AND status = 'ACTIVE'` would make the repeat report zero rows
and break the idempotency the contract requires. PostgreSQL counts a matched row even
when the new value equals the old one.

**Records are updated, not deleted.** `GET /reservations/{id}` keeps returning the
object with `status: CANCELLED`; the day listing already filters
`status = 'ACTIVE'`, so no extra query change was needed.

**Cancelling an already started reservation is allowed.** The frozen contract does
not constrain cancellation by start time, so no new rule was added. Such a request
returns `204` like any other.

**Success has no body.** The route answers `204` without looking up or serializing the
reservation. Malformed ids keep the existing `400 validation_failed` response, an
unknown id returns the standard `404 not_found` envelope, and SQL failures use the
shared repository-failure mapping.

**The 501 contract responses were removed.** All four reservation operations are
implemented, so `contract/openapi.yaml` no longer advertises `501` for POST, list,
get or delete, and `docs/api.md` no longer lists the `501` status or
`not_implemented` code. The unused helper was deleted from `Errors.kt`.

## Verification

`./gradlew clean build` passed on JDK 25 with Docker running. All 118 tests passed
with no failures, errors or skips: 15 domain, 55 CLI, 26 contract and serialization,
and 22 PostgreSQL integration tests. The cancellation-specific coverage is four
contract cases and nine new database or HTTP cases, including the key rebooking test
that proves the exclusion constraint is released.

Docker was initially unavailable, which skipped the integration tests and dropped
service line coverage to 0.54, below the 0.57 floor. Starting Docker Desktop and
rerunning `:service:test` executed every integration test; coverage rose to 82.73%
(412 of 498 lines) and the floor passed. The floor was not lowered or recalculated.
