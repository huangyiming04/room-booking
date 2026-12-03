CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE reservations (
    id uuid PRIMARY KEY,
    resource_id text NOT NULL CHECK (length(btrim(resource_id)) > 0),
    owner text NOT NULL CHECK (length(btrim(owner)) > 0),
    purpose text NOT NULL CHECK (length(btrim(purpose)) > 0),
    period tstzrange NOT NULL,
    status text NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT reservations_status_check CHECK (status IN ('ACTIVE', 'CANCELLED')),
    CONSTRAINT reservations_period_check CHECK (NOT isempty(period) AND lower_inc(period) AND NOT upper_inc(period)),
    CONSTRAINT reservations_no_overlap EXCLUDE USING gist (resource_id WITH =, period WITH &&) WHERE (status = 'ACTIVE')
);
