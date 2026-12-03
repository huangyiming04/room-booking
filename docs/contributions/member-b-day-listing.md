# Member B: day listing and performance evidence

| Field | Value |
| ----- | ----- |
| Author | hutingyu-nuist |
| Work date | 2026-12-03 |
| Branch | `feat/day-listing` |
| Main synchronized before start | `6b12b81` |

## Scope

`GET /reservations` for one resource and one UTC day, with pagination, plus the
performance evidence for that query. Files touched:

- `service/src/main/kotlin/roombooking/service/ListReservationsRoute.kt`
- `service/src/main/kotlin/roombooking/service/persistence/JdbcReservationDayQuery.kt`
- `service/src/test/kotlin/roombooking/service/ContractTest.kt` (replaces the 501 placeholder)
- `service/src/test/kotlin/roombooking/service/persistence/JdbcReservationDayQueryTest.kt`
- `service/verify_day_query_performance.sql`
- the status sentences in `README.md` and `docs/api.md`

## Decisions

**Overlap, not containment.** The window is `[dayT00:00:00Z, nextDayT00:00:00Z)` and the
predicate is `starts_at < nextDay AND ends_at > day`. A booking that starts the previous
day and ends inside the window therefore appears, while a booking that starts exactly at
the next day's midnight does not, because the upper bound is exclusive.

**The database does the paging.** `LIMIT`/`OFFSET` run in SQL after
`ORDER BY starts_at ASC, id ASC`, so the route never materialises a whole day. The route
applies the defaults (`limit` 20, `offset` 0) and echoes the effective values in the
envelope.

**No V2 migration was needed.** `V1__create_reservations.sql` already creates
`reservations_resource_starts_at_idx` on `(resource_id, starts_at)`, so the conditional
migration step in the task does not apply. The index was verified with `EXPLAIN ANALYZE`
instead of added, as recorded in `PROJECT_LOG.md`.

**Cancelled rows are filtered in SQL.** `status = 'ACTIVE'` is part of the predicate, so
the route cannot leak a cancelled reservation even though `GET /reservations/{id}` still
returns it.

## Verification

Contract tests use the `testApplication` stub and assert that the route forwards the
resource, the day and the paging values, that it returns `200` with the echoed `limit`
and `offset`, and that an offset past the total yields `200` with an empty `items`
array. The database tests cover the four frozen edge cases (next-day boundary, previous
day overlap, equal starts ordered by id, cancelled excluded) plus `limit`/`offset`
paging, and they use one resource id per test so the shared container cannot leak rows
between them.

The performance evidence comes from `service/verify_day_query_performance.sql`:
10 000 seeded rows, the day query with the index dropped, then again after recreating
the index exactly as `V1` defines it. Both plans and timings are in `PROJECT_LOG.md`.
