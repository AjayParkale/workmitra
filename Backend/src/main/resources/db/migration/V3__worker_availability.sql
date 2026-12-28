-- Keep the database-wide extension outside disposable Flyway schemas.
-- A database administrator can preinstall it in a trusted schema.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_extension WHERE extname = 'btree_gist') THEN
        CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
    END IF;
END;
$$;

CREATE TABLE worker_schedules (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    worker_id bigint NOT NULL,
    day_of_week smallint NOT NULL,
    start_time time NOT NULL,
    end_time time NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at)),
    CONSTRAINT worker_schedules_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
    CONSTRAINT worker_schedules_day_ck CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT worker_schedules_time_ck CHECK (end_time > start_time),
    CONSTRAINT worker_schedules_minute_ck CHECK (
        extract(second FROM start_time) = 0 AND extract(second FROM end_time) = 0
    )
);

-- Flyway may set search_path to only the target schema. Make the extension's
-- default GiST operator classes visible for this constraint, then restore it.
DO $$
DECLARE
    original_path text := current_setting('search_path');
    extension_schema name;
BEGIN
    SELECT n.nspname INTO STRICT extension_schema
    FROM pg_catalog.pg_extension e
    JOIN pg_catalog.pg_namespace n ON n.oid = e.extnamespace
    WHERE e.extname = 'btree_gist';

    PERFORM pg_catalog.set_config('search_path',
        pg_catalog.format('%I, %I', current_schema(), extension_schema), true);
    ALTER TABLE worker_schedules
        ADD CONSTRAINT worker_schedules_active_window_excl EXCLUDE USING gist (
            worker_id WITH =,
            day_of_week WITH =,
            int4range(
                (extract(epoch FROM start_time) / 60)::integer,
                (extract(epoch FROM end_time) / 60)::integer,
                '[)'
            ) WITH &&
        ) WHERE (is_active);
    PERFORM pg_catalog.set_config('search_path', original_path, true);
END;
$$;

CREATE INDEX ix_worker_schedules_worker_day ON worker_schedules (worker_id, day_of_week) WHERE is_active;

CREATE TABLE worker_time_off (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    worker_id bigint NOT NULL,
    start_at timestamptz NOT NULL CHECK (isfinite(start_at)),
    end_at timestamptz NOT NULL CHECK (isfinite(end_at)),
    reason text CHECK (reason IS NULL OR char_length(reason) <= 500),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at)),
    CONSTRAINT worker_time_off_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
    CONSTRAINT worker_time_off_period_ck CHECK (end_at > start_at),
    CONSTRAINT worker_time_off_worker_period_key UNIQUE (worker_id, start_at, end_at)
);

CREATE INDEX ix_worker_time_off_worker_period ON worker_time_off (worker_id, start_at, end_at);
