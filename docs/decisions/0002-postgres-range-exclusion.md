# 0002 - Enforce non-overlapping reservations in PostgreSQL

- Status: accepted
- Date: 2026-12-03

## Context

Two requests can try to reserve the same resource for overlapping periods at the
same time. A check that reads first and writes second leaves a race: both requests
can pass the read before either writes.

## Options

1. **Application-level check** - simple, but requires a transaction with a
   serializable isolation level or a lock, and still depends on every writer using
   the same code path.
2. **Advisory lock per resource** - works inside PostgreSQL, but requires all
   writers to take the lock and adds a custom protocol to the repository.
3. **Database exclusion constraint** - the database rejects an overlapping insert
   atomically, regardless of which application or script writes the row.

## Decision

Store `starts_at` and `ends_at` as `timestamptz` columns and add:

```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE reservations
    ADD CONSTRAINT reservations_no_overlap
    EXCLUDE USING gist (
        resource_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    )
    WHERE (status = 'ACTIVE');
```

`btree_gist` supplies the equality operator for the text resource id. The range is
half-open, so reservations that only touch at a boundary do not conflict. Cancelled
reservations are excluded from the constraint.

## Consequences

- Overlap prevention is atomic and works even if another process inserts directly
  into the table.
- The repository receives SQLSTATE `23P01` on a conflict. The HTTP layer is
  responsible for mapping that to `409 time_conflict`.
- The migration needs the `btree_gist` extension, which the Postgres image includes.
- Integration tests need a real PostgreSQL instance, which is why Testcontainers is
  part of the test setup.
- The schema is PostgreSQL-specific. Moving to another database would require a
  different concurrency mechanism.
