CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE reservations (
    id uuid PRIMARY KEY,
    resource_id text NOT NULL CHECK (length(btrim(resource_id)) > 0),
    owner text NOT NULL CHECK (length(btrim(owner)) > 0),
    purpose text NOT NULL CHECK (length(btrim(purpose)) > 0),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    status text NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT reservations_status_check CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT reservations_period_check CHECK (ends_at > starts_at),
    CONSTRAINT reservations_no_overlap EXCLUDE USING gist (
        resource_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    ) WHERE (status = 'ACTIVE')
);

CREATE INDEX reservations_resource_starts_at_idx ON reservations (resource_id, starts_at);
