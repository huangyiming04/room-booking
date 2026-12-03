-- Day listing performance evidence for task #2.
--
-- Run against a scratch database (never shared data) after the Flyway migrations:
--
--   createdb roombooking_perf
--   psql -d roombooking_perf -f service/verify_day_query_performance.sql
--
-- The index on (resource_id, starts_at) already exists in V1, so "before" is measured
-- by dropping that index and "after" by recreating exactly the same definition. The
-- numbers belong in PROJECT_LOG.md; this file is the reproducible method.

\set ON_ERROR_STOP on

-- 1. Seed roughly ten thousand rows: 50 resources, one-hour slots, no overlaps so the
--    exclusion constraint stays satisfied. 10 000 / 50 = 200 slots per resource, which
--    is about 8.3 days of bookings.
INSERT INTO reservations (id, resource_id, owner, purpose, starts_at, ends_at, created_at)
SELECT
    gen_random_uuid(),
    'room-' || (g % 50),
    'loadtest',
    'performance seed',
    timestamptz '2026-12-01 00:00:00+00' + ((g / 50) || ' hours')::interval,
    timestamptz '2026-12-01 00:00:00+00' + ((g / 50) || ' hours')::interval + interval '1 hour',
    now()
FROM generate_series(0, 9999) AS g;

ANALYZE reservations;

SELECT count(*) AS seeded_rows FROM reservations;

-- 2. Before: the same query without the index.
DROP INDEX IF EXISTS reservations_resource_starts_at_idx;
ANALYZE reservations;

EXPLAIN (ANALYZE, BUFFERS)
SELECT id, resource_id, owner, purpose, starts_at, ends_at, status, created_at
FROM reservations
WHERE resource_id = 'room-7'
  AND starts_at < timestamptz '2026-12-03 00:00:00+00'
  AND ends_at > timestamptz '2026-12-02 00:00:00+00'
  AND status = 'ACTIVE'
ORDER BY starts_at ASC, id ASC
LIMIT 20 OFFSET 0;

-- 3. After: recreate the index with the definition V1 already ships.
CREATE INDEX reservations_resource_starts_at_idx ON reservations (resource_id, starts_at);
ANALYZE reservations;

EXPLAIN (ANALYZE, BUFFERS)
SELECT id, resource_id, owner, purpose, starts_at, ends_at, status, created_at
FROM reservations
WHERE resource_id = 'room-7'
  AND starts_at < timestamptz '2026-12-03 00:00:00+00'
  AND ends_at > timestamptz '2026-12-02 00:00:00+00'
  AND status = 'ACTIVE'
ORDER BY starts_at ASC, id ASC
LIMIT 20 OFFSET 0;
