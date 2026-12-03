# Architecture Decision Records

Short records of decisions that are expensive to reverse. Each record states the
context, the options considered, the decision and its consequences. Add a new
record instead of rewriting an accepted one when a decision changes.

## Template

Copy the block below into `NNNN-short-title.md`, using the next free number.

```markdown
# NNNN - Title

- Status: proposed | accepted | superseded by NNNN
- Date: YYYY-MM-DD

## Context

What problem are we solving? What constraints matter?

## Options

1. Option A - trade-offs.
2. Option B - trade-offs.
3. Option C - trade-offs.

## Decision

What we chose and why.

## Consequences

What becomes easier, what becomes harder, and what follow-up work this creates.
```

## Records

- [0001 - Use Ktor for the HTTP service](0001-ktor.md)
- [0002 - Enforce non-overlapping reservations in PostgreSQL](0002-postgres-range-exclusion.md)
- [0003 - Split the codebase into domain, service and cli](0003-three-modules.md)
