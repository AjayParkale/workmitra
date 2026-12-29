CREATE TABLE service_requests (
    id bigint generated always as identity,
    customer_id bigint NOT NULL,
    description text NOT NULL,
    skill_id bigint NOT NULL,
    work_type text NOT NULL,
    workers_required smallint NOT NULL DEFAULT 1,
    start_at timestamptz NOT NULL CHECK (isfinite(start_at)),
    end_at timestamptz NOT NULL CHECK (isfinite(end_at)),
    daily_start_time time NOT NULL,
    daily_end_time time NOT NULL,
    budget_amount numeric(12,2) CHECK (budget_amount <> 'NaN'::numeric),
    currency_code char(3) NOT NULL DEFAULT 'INR' CHECK (currency_code = 'INR'),
    address text NOT NULL,
    latitude numeric(9,6) CHECK (latitude <> 'NaN'::numeric),
    longitude numeric(9,6) CHECK (longitude <> 'NaN'::numeric),
    requirements_confirmed_at timestamptz CHECK (isfinite(requirements_confirmed_at)),
    status text NOT NULL DEFAULT 'DRAFT',
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at)),
    CHECK (char_length(btrim(description)) BETWEEN 10 AND 4000),
    CHECK (char_length(btrim(address)) BETWEEN 5 AND 500),
    CHECK (work_type IN ('HOME_SERVICE','AGRICULTURAL')),
    CHECK (workers_required BETWEEN 1 AND 100),
    CHECK (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180),
    CHECK (daily_start_time < daily_end_time AND extract(second FROM daily_start_time) = 0
        AND extract(second FROM daily_end_time) = 0),
    CHECK (extract(second FROM start_at) = 0 AND extract(second FROM end_at) = 0),
    CHECK ((start_at AT TIME ZONE 'Asia/Kolkata')::time < daily_end_time
        AND ((end_at AT TIME ZONE 'Asia/Kolkata')::time > daily_start_time
          OR (end_at AT TIME ZONE 'Asia/Kolkata')::time = '00:00')),
    CHECK (status = 'DRAFT' OR requirements_confirmed_at IS NOT NULL)
);

ALTER TABLE service_requests
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT service_requests_customer_fkey FOREIGN KEY (customer_id) REFERENCES users(id),
  ADD CONSTRAINT service_requests_skill_fkey FOREIGN KEY (skill_id) REFERENCES skills(id),
  ADD CONSTRAINT service_requests_period_ck CHECK (end_at > start_at),
  ADD CONSTRAINT service_requests_budget_ck CHECK (budget_amount IS NULL OR budget_amount >= 0),
  ADD CONSTRAINT service_requests_coordinates_ck CHECK (
    (latitude IS NULL AND longitude IS NULL) OR (latitude IS NOT NULL AND longitude IS NOT NULL)
  ),
  ADD CONSTRAINT service_requests_status_ck CHECK (
    status IN ('DRAFT','OPEN','BOOKING_IN_PROGRESS','FULFILLED','CANCELLED')
  );
CREATE INDEX ix_service_requests_customer_created ON service_requests (customer_id, created_at DESC);
CREATE INDEX ix_service_requests_open_skill_time ON service_requests (skill_id, start_at)
  WHERE status IN ('OPEN','BOOKING_IN_PROGRESS');

CREATE TABLE bookings (
    id bigint generated always as identity,
    service_request_id bigint NOT NULL,
    status text NOT NULL DEFAULT 'REQUESTED',
    cancelled_at timestamptz CHECK (isfinite(cancelled_at)),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);

ALTER TABLE bookings
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT bookings_request_fkey FOREIGN KEY (service_request_id) REFERENCES service_requests(id),
  ADD CONSTRAINT bookings_status_ck CHECK (
    status IN ('REQUESTED','ACCEPTED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED','CANCELLED','REJECTED')
  ),
  ADD CONSTRAINT bookings_cancelled_at_ck CHECK (
    (status = 'CANCELLED' AND cancelled_at IS NOT NULL) OR
    (status <> 'CANCELLED' AND cancelled_at IS NULL)
  );
CREATE UNIQUE INDEX ux_bookings_one_active_attempt_per_request
  ON bookings (service_request_id)
  WHERE status IN ('REQUESTED','ACCEPTED','IN_PROGRESS','COMPLETION_PENDING');
CREATE INDEX ix_bookings_status_created ON bookings (status, created_at DESC);

CREATE TABLE booking_workers (
    id bigint generated always as identity,
    booking_id bigint NOT NULL,
    worker_id bigint NOT NULL,
    response_status text NOT NULL DEFAULT 'PENDING',
    assignment_status text NOT NULL DEFAULT 'INVITED',
    reserved_period tstzrange,
    invited_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(invited_at)),
    responded_at timestamptz CHECK (isfinite(responded_at)),
    started_at timestamptz CHECK (isfinite(started_at)),
    cancelled_at timestamptz CHECK (isfinite(cancelled_at)),
    cancelled_by_user_id bigint,
    cancellation_reason text,
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at)),
    CHECK (char_length(cancellation_reason) <= 1000)
);

ALTER TABLE booking_workers
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT booking_workers_booking_fkey FOREIGN KEY (booking_id) REFERENCES bookings(id),
  ADD CONSTRAINT booking_workers_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
  ADD CONSTRAINT booking_workers_cancelled_by_fkey
    FOREIGN KEY (cancelled_by_user_id) REFERENCES users(id),
  ADD CONSTRAINT booking_workers_booking_worker_key UNIQUE (booking_id, worker_id),
  ADD CONSTRAINT booking_workers_id_booking_key UNIQUE (id, booking_id),
  ADD CONSTRAINT booking_workers_response_ck CHECK (response_status IN ('PENDING','ACCEPTED','REJECTED')),
  ADD CONSTRAINT booking_workers_assignment_ck CHECK (
    assignment_status IN ('INVITED','CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED','CANCELLED')
  ),
  ADD CONSTRAINT booking_workers_period_ck CHECK (
    reserved_period IS NULL OR (
      NOT isempty(reserved_period) AND NOT lower_inf(reserved_period) AND NOT upper_inf(reserved_period)
      AND isfinite(lower(reserved_period)) AND isfinite(upper(reserved_period))
      AND lower_inc(reserved_period) AND NOT upper_inc(reserved_period)
    )
  ),
  ADD CONSTRAINT booking_workers_response_assignment_ck CHECK (
    (assignment_status = 'INVITED' AND response_status = 'PENDING' AND responded_at IS NULL AND reserved_period IS NULL) OR
    (assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED')
      AND response_status = 'ACCEPTED' AND responded_at IS NOT NULL AND reserved_period IS NOT NULL) OR
    (assignment_status = 'CANCELLED' AND (
      (response_status = 'PENDING' AND responded_at IS NULL AND reserved_period IS NULL) OR
      (response_status = 'REJECTED' AND responded_at IS NOT NULL AND reserved_period IS NULL) OR
      (response_status = 'ACCEPTED' AND responded_at IS NOT NULL AND reserved_period IS NOT NULL)
    ))
  ),
  ADD CONSTRAINT booking_workers_started_ck CHECK (
    (assignment_status IN ('IN_PROGRESS','COMPLETION_PENDING','COMPLETED') AND started_at IS NOT NULL)
    OR (assignment_status NOT IN ('IN_PROGRESS','COMPLETION_PENDING','COMPLETED'))
  ),
  ADD CONSTRAINT booking_workers_cancellation_ck CHECK (
    (assignment_status = 'CANCELLED' AND cancelled_at IS NOT NULL
      AND cancelled_by_user_id IS NOT NULL AND cancellation_reason IS NOT NULL
      AND char_length(btrim(cancellation_reason)) BETWEEN 1 AND 1000)
    OR (assignment_status <> 'CANCELLED' AND cancelled_at IS NULL
      AND cancelled_by_user_id IS NULL AND cancellation_reason IS NULL)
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
    ALTER TABLE booking_workers
      ADD CONSTRAINT booking_workers_active_reservation_excl EXCLUDE USING gist (
        worker_id WITH =,
        reserved_period WITH &&
      ) WHERE (assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED'));
    PERFORM pg_catalog.set_config('search_path', original_path, true);
END;
$$;

CREATE INDEX ix_booking_workers_booking_status ON booking_workers (booking_id, assignment_status);
CREATE INDEX ix_booking_workers_worker_status ON booking_workers (worker_id, assignment_status);

CREATE TABLE quotations (
    id bigint generated always as identity,
    booking_worker_id bigint NOT NULL,
    amount numeric(12,2) NOT NULL CHECK (amount <> 'NaN'::numeric),
    currency_code char(3) NOT NULL DEFAULT 'INR' CHECK (currency_code = 'INR'),
    details text CHECK (char_length(details) <= 2000),
    status text NOT NULL DEFAULT 'PROPOSED',
    payment_status text NOT NULL DEFAULT 'NOT_REPORTED',
    replaces_quotation_id bigint,
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    approved_at timestamptz CHECK (isfinite(approved_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);

ALTER TABLE quotations
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT quotations_booking_worker_fkey FOREIGN KEY (booking_worker_id) REFERENCES booking_workers(id),
  ADD CONSTRAINT quotations_replaces_fkey FOREIGN KEY (replaces_quotation_id) REFERENCES quotations(id),
  ADD CONSTRAINT quotations_amount_ck CHECK (amount >= 0),
  ADD CONSTRAINT quotations_status_ck CHECK (status IN ('PROPOSED','APPROVED','REJECTED','WITHDRAWN','SUPERSEDED')),
  ADD CONSTRAINT quotations_payment_ck CHECK (payment_status IN ('NOT_REPORTED','PENDING','PAID')),
  ADD CONSTRAINT quotations_approved_at_ck CHECK (
    (status = 'APPROVED' AND approved_at IS NOT NULL) OR
    (status = 'SUPERSEDED') OR
    (status IN ('PROPOSED','REJECTED','WITHDRAWN') AND approved_at IS NULL)
  ),
  ADD CONSTRAINT quotations_not_self_replacement_ck CHECK (replaces_quotation_id IS NULL OR replaces_quotation_id <> id);
CREATE UNIQUE INDEX ux_quotations_one_approved_per_assignment
  ON quotations (booking_worker_id) WHERE status = 'APPROVED';
CREATE INDEX ix_quotations_assignment_created ON quotations (booking_worker_id, created_at DESC);
CREATE UNIQUE INDEX ux_quotations_one_replacement ON quotations (replaces_quotation_id)
  WHERE replaces_quotation_id IS NOT NULL;

CREATE TABLE job_completions (
    id bigint generated always as identity,
    booking_worker_id bigint NOT NULL,
    worker_reported_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(worker_reported_at)),
    customer_confirmed_at timestamptz CHECK (isfinite(customer_confirmed_at)),
    confirmation_status text NOT NULL DEFAULT 'REPORTED',
    completion_notes text CHECK (char_length(completion_notes) <= 2000),
    created_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(created_at)),
    updated_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(updated_at))
);

ALTER TABLE job_completions
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT job_completions_assignment_fkey FOREIGN KEY (booking_worker_id) REFERENCES booking_workers(id),
  ADD CONSTRAINT job_completions_assignment_key UNIQUE (booking_worker_id),
  ADD CONSTRAINT job_completions_status_ck CHECK (confirmation_status IN ('REPORTED','CONFIRMED','DISPUTED','REJECTED')),
  ADD CONSTRAINT job_completions_confirmation_ck CHECK (
    (confirmation_status = 'CONFIRMED' AND customer_confirmed_at IS NOT NULL)
    OR (confirmation_status <> 'CONFIRMED' AND customer_confirmed_at IS NULL)
  );
CREATE INDEX ix_job_completions_confirmed ON job_completions (customer_confirmed_at)
  WHERE confirmation_status = 'CONFIRMED';

CREATE TABLE booking_events (
    id bigint generated always as identity,
    booking_id bigint NOT NULL,
    booking_worker_id bigint,
    actor_user_id bigint,
    event_type text NOT NULL,
    previous_status text,
    new_status text,
    note text CHECK (char_length(note) <= 2000),
    occurred_at timestamptz NOT NULL DEFAULT now() CHECK (isfinite(occurred_at))
);

ALTER TABLE booking_events
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT booking_events_booking_fkey FOREIGN KEY (booking_id) REFERENCES bookings(id),
  ADD CONSTRAINT booking_events_assignment_booking_fkey
    FOREIGN KEY (booking_worker_id, booking_id) REFERENCES booking_workers(id, booking_id),
  ADD CONSTRAINT booking_events_actor_fkey FOREIGN KEY (actor_user_id) REFERENCES users(id),
  ADD CONSTRAINT booking_events_type_ck CHECK (event_type IN (
    'BOOKING_CREATED','INVITED','RESPONDED','ASSIGNMENT_CONFIRMED','STARTED',
    'COMPLETION_REPORTED','COMPLETION_CONFIRMED','CANCELLED','REJECTED','QUOTE_CHANGED','COMPLAINT_OPENED'
  ));
CREATE INDEX ix_booking_events_booking_time ON booking_events (booking_id, occurred_at DESC);
CREATE INDEX ix_booking_events_assignment_time ON booking_events (booking_worker_id, occurred_at DESC)
  WHERE booking_worker_id IS NOT NULL;

-- The service prelocks users, profiles, catalog, requests, bookings, assignments,
-- quotations and completions in that order. Direct SQL must also serialize
-- competing availability and reservation writes before the final checks.
CREATE FUNCTION require_booking_isolation() RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF current_setting('transaction_isolation') <> 'read committed' THEN
        RAISE EXCEPTION 'Booking and availability writes require READ COMMITTED' USING ERRCODE = '25001';
    END IF;
END;
$$;

CREATE FUNCTION lock_booking_profile() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    previous_worker bigint;
    next_worker bigint;
BEGIN
    PERFORM require_booking_isolation();
    IF TG_OP <> 'INSERT' THEN previous_worker := OLD.worker_id; END IF;
    IF TG_OP <> 'DELETE' THEN next_worker := NEW.worker_id; END IF;
    PERFORM id FROM worker_profiles WHERE id IN (previous_worker, next_worker)
        ORDER BY id FOR UPDATE;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER schedules_lock_profile BEFORE INSERT OR UPDATE OR DELETE ON worker_schedules
FOR EACH ROW EXECUTE FUNCTION lock_booking_profile();
CREATE TRIGGER time_off_lock_profile BEFORE INSERT OR UPDATE OR DELETE ON worker_time_off
FOR EACH ROW EXECUTE FUNCTION lock_booking_profile();
CREATE TRIGGER assignments_lock_profile BEFORE INSERT OR UPDATE ON booking_workers
FOR EACH ROW EXECUTE FUNCTION lock_booking_profile();

-- A midnight end excludes the following date. PostgreSQL time preserves 24:00.
CREATE FUNCTION booking_work_intervals(request service_requests)
RETURNS TABLE(weekday integer, work_period tstzrange)
LANGUAGE sql STABLE SET search_path FROM CURRENT AS $$
    SELECT extract(isodow FROM day_date)::integer,
           tstzrange(greatest(request.start_at, (day_date + request.daily_start_time) AT TIME ZONE 'Asia/Kolkata'),
                     least(request.end_at, (day_date + request.daily_end_time) AT TIME ZONE 'Asia/Kolkata'), '[)')
    FROM generate_series(0, ((request.end_at - interval '1 microsecond') AT TIME ZONE 'Asia/Kolkata')::date
                          - (request.start_at AT TIME ZONE 'Asia/Kolkata')::date) AS days(offset_days)
    CROSS JOIN LATERAL (SELECT (request.start_at AT TIME ZONE 'Asia/Kolkata')::date + offset_days AS day_date) d
$$;

CREATE FUNCTION check_booking_coverage(profile_id bigint, request service_requests)
RETURNS void LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF EXISTS (
        SELECT FROM booking_work_intervals(request) w
        WHERE NOT EXISTS (
            SELECT FROM worker_schedules s
            WHERE s.worker_id = profile_id AND s.is_active AND s.day_of_week = w.weekday
            HAVING range_agg(int4range((extract(epoch FROM s.start_time)/60)::integer,
                                       (extract(epoch FROM s.end_time)/60)::integer, '[)'))
                @> int4range((extract(epoch FROM (lower(w.work_period) AT TIME ZONE 'Asia/Kolkata')::time)/60)::integer,
                             CASE WHEN (upper(w.work_period) AT TIME ZONE 'Asia/Kolkata')::time = '00:00'
                                  THEN 1440 ELSE (extract(epoch FROM (upper(w.work_period) AT TIME ZONE 'Asia/Kolkata')::time)/60)::integer END, '[)')
        )
    ) THEN
        RAISE EXCEPTION 'Schedule does not cover the booking' USING ERRCODE = '23514',
            CONSTRAINT = 'worker_schedules_booking_coverage';
    END IF;
    IF EXISTS (
        SELECT FROM booking_work_intervals(request) w JOIN worker_time_off t
          ON t.worker_id = profile_id AND tstzrange(t.start_at,t.end_at,'[)') && w.work_period
    ) THEN
        RAISE EXCEPTION 'Time off conflicts with booking' USING ERRCODE = '23514',
            CONSTRAINT = 'worker_time_off_validate_conflicts';
    END IF;
END;
$$;

CREATE FUNCTION validate_committed_availability() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    previous_worker bigint;
    next_worker bigint;
    commitment record;
BEGIN
    IF TG_OP <> 'INSERT' THEN previous_worker := OLD.worker_id; END IF;
    IF TG_OP <> 'DELETE' THEN next_worker := NEW.worker_id; END IF;
    FOR commitment IN
        SELECT a.worker_id, r AS request FROM booking_workers a
        JOIN bookings b ON b.id = a.booking_id
        JOIN service_requests r ON r.id = b.service_request_id
        WHERE a.worker_id IN (previous_worker, next_worker)
          AND a.assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING')
    LOOP
        PERFORM check_booking_coverage(commitment.worker_id, commitment.request);
    END LOOP;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER worker_schedules_booking_coverage
AFTER INSERT OR UPDATE OR DELETE ON worker_schedules
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_committed_availability();

CREATE CONSTRAINT TRIGGER worker_time_off_validate_conflicts
AFTER INSERT OR UPDATE ON worker_time_off
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_committed_availability();

CREATE FUNCTION guard_service_request() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    PERFORM require_booking_isolation();
    IF TG_OP = 'UPDATE' THEN
        IF OLD.status IN ('FULFILLED','CANCELLED') OR
           (OLD.status <> 'DRAFT' AND (to_jsonb(NEW) - 'status' - 'updated_at')
                                  IS DISTINCT FROM (to_jsonb(OLD) - 'status' - 'updated_at')) THEN
            RAISE EXCEPTION 'Request requirements are frozen' USING ERRCODE = '23514';
        END IF;
        IF NEW.status <> OLD.status AND NOT (
            (OLD.status = 'DRAFT' AND NEW.status = 'OPEN') OR
            (OLD.status = 'OPEN' AND NEW.status = 'BOOKING_IN_PROGRESS') OR
            (OLD.status = 'BOOKING_IN_PROGRESS' AND NEW.status IN ('OPEN','FULFILLED','CANCELLED'))
        ) THEN
            RAISE EXCEPTION 'Invalid request transition' USING ERRCODE = '23514';
        END IF;
    END IF;
    IF NOT EXISTS (SELECT FROM users WHERE id = NEW.customer_id AND role = 'CUSTOMER')
       OR (NEW.workers_required > 1 AND NEW.work_type <> 'AGRICULTURAL') THEN
        RAISE EXCEPTION 'Invalid customer or worker count' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER service_requests_freeze BEFORE INSERT OR UPDATE ON service_requests
FOR EACH ROW EXECUTE FUNCTION guard_service_request();

CREATE FUNCTION guard_booking() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    request service_requests;
BEGIN
    PERFORM require_booking_isolation();
    IF TG_OP = 'INSERT' THEN
        SELECT * INTO request FROM service_requests WHERE id = NEW.service_request_id FOR UPDATE;
        IF NEW.status <> 'REQUESTED' OR request.status NOT IN ('OPEN','BOOKING_IN_PROGRESS')
           OR request.start_at <= clock_timestamp() THEN
            RAISE EXCEPTION 'Request is not bookable' USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.service_request_id <> OLD.service_request_id OR NEW.created_at <> OLD.created_at
       OR NOT (
          (OLD.status = 'REQUESTED' AND NEW.status IN ('ACCEPTED','REJECTED','CANCELLED')) OR
          (OLD.status = 'ACCEPTED' AND NEW.status IN ('IN_PROGRESS','CANCELLED')) OR
          (OLD.status = 'IN_PROGRESS' AND NEW.status IN ('COMPLETION_PENDING','CANCELLED')) OR
          (OLD.status = 'COMPLETION_PENDING' AND NEW.status IN ('IN_PROGRESS','COMPLETED')) OR
          (OLD.status = 'COMPLETION_PENDING' AND NEW.status = 'CANCELLED' AND
            (SELECT workers_required FROM service_requests WHERE id = NEW.service_request_id) > 1)
       ) THEN
        RAISE EXCEPTION 'Invalid booking transition' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER bookings_guard BEFORE INSERT OR UPDATE ON bookings
FOR EACH ROW EXECUTE FUNCTION guard_booking();

CREATE FUNCTION guard_assignment() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.assignment_status <> 'INVITED' OR NEW.started_at IS NOT NULL THEN
            RAISE EXCEPTION 'Assignment must start as an invitation' USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.worker_id <> OLD.worker_id OR NEW.booking_id <> OLD.booking_id
        OR NEW.invited_at <> OLD.invited_at OR NEW.created_at <> OLD.created_at
        OR (OLD.response_status <> 'PENDING' AND
            (NEW.response_status,NEW.responded_at,NEW.reserved_period)
                IS DISTINCT FROM (OLD.response_status,OLD.responded_at,OLD.reserved_period))
        OR (NEW.started_at IS DISTINCT FROM OLD.started_at AND NOT
            (OLD.assignment_status = 'CONFIRMED' AND NEW.assignment_status = 'IN_PROGRESS'))
        OR NOT (
            (OLD.assignment_status = 'INVITED' AND NEW.assignment_status = 'CONFIRMED') OR
            (OLD.assignment_status = 'INVITED' AND NEW.assignment_status = 'CANCELLED'
                AND NEW.response_status IN ('PENDING','REJECTED')) OR
            (OLD.assignment_status = 'CONFIRMED' AND NEW.assignment_status IN ('IN_PROGRESS','CANCELLED')) OR
            (OLD.assignment_status = 'IN_PROGRESS' AND NEW.assignment_status IN ('COMPLETION_PENDING','CANCELLED')) OR
            (OLD.assignment_status = 'COMPLETION_PENDING' AND NEW.assignment_status IN ('IN_PROGRESS','COMPLETED')) OR
            (OLD.assignment_status = 'COMPLETION_PENDING' AND NEW.assignment_status = 'CANCELLED'
                AND (SELECT r.workers_required FROM bookings b JOIN service_requests r ON r.id = b.service_request_id
                     WHERE b.id = NEW.booking_id) > 1)
        ) THEN
        RAISE EXCEPTION 'Invalid assignment transition or reservation change' USING ERRCODE = '23514';
    END IF;
    -- The service already holds parent locks. Serialize direct assignment
    -- writes for the same booking before counting confirmed workers.
    PERFORM id FROM bookings WHERE id = NEW.booking_id FOR UPDATE;
    IF NEW.assignment_status IN ('INVITED','CONFIRMED') AND NOT EXISTS (
        SELECT FROM bookings b JOIN service_requests r ON r.id = b.service_request_id
        WHERE b.id = NEW.booking_id AND b.status IN ('REQUESTED','ACCEPTED')
          AND r.start_at > clock_timestamp()
          AND (NEW.assignment_status = 'INVITED' OR NEW.reserved_period = tstzrange(r.start_at,r.end_at,'[)'))
    ) THEN
        RAISE EXCEPTION 'Invalid invitation or reservation' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.assignment_status = 'IN_PROGRESS' AND OLD.assignment_status = 'CONFIRMED'
       AND NOT EXISTS (SELECT FROM quotations WHERE booking_worker_id = NEW.id AND status = 'APPROVED') THEN
        RAISE EXCEPTION 'An approved quotation is required' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER assignments_validate_transition BEFORE INSERT OR UPDATE ON booking_workers
FOR EACH ROW EXECUTE FUNCTION guard_assignment();

-- Validate the final transaction state. These checks acquire no earlier locks.
CREATE FUNCTION validate_booking_state() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    booking bookings;
    request service_requests;
    assignment booking_workers;
    confirmed_count integer;
    derived_status text;
BEGIN
    IF TG_TABLE_NAME = 'service_requests' THEN
        SELECT * INTO request FROM service_requests WHERE id = NEW.id;
        IF (request.status = 'BOOKING_IN_PROGRESS') <> EXISTS (
            SELECT FROM bookings WHERE service_request_id = request.id
              AND status IN ('REQUESTED','ACCEPTED','IN_PROGRESS','COMPLETION_PENDING')
        ) OR (request.status = 'FULFILLED') <> EXISTS (
            SELECT FROM bookings WHERE service_request_id = request.id AND status = 'COMPLETED'
        ) THEN
            RAISE EXCEPTION 'Request and booking disagree' USING ERRCODE = '23514';
        END IF;
        RETURN NULL;
    END IF;
    IF TG_TABLE_NAME = 'bookings' THEN
        SELECT * INTO booking FROM bookings WHERE id = NEW.id;
    ELSE
        SELECT * INTO assignment FROM booking_workers WHERE id = NEW.id;
        SELECT * INTO booking FROM bookings WHERE id = assignment.booking_id;
    END IF;
    SELECT * INTO request FROM service_requests WHERE id = booking.service_request_id;
    IF (booking.status = 'COMPLETED' AND request.status <> 'FULFILLED')
       OR (booking.status NOT IN ('COMPLETED','REJECTED','CANCELLED')
           AND request.status <> 'BOOKING_IN_PROGRESS') THEN
        RAISE EXCEPTION 'Booking and request disagree' USING ERRCODE = '23514';
    END IF;
    SELECT count(*) FILTER (WHERE assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED')),
           CASE
               WHEN bool_and(assignment_status = 'CANCELLED') AND bool_and(response_status = 'REJECTED') THEN 'REJECTED'
               WHEN bool_and(assignment_status = 'CANCELLED') THEN 'CANCELLED'
               WHEN count(*) FILTER (WHERE assignment_status = 'COMPLETED') = request.workers_required THEN 'COMPLETED'
               WHEN bool_or(assignment_status = 'IN_PROGRESS') THEN 'IN_PROGRESS'
               WHEN bool_or(assignment_status = 'COMPLETION_PENDING') THEN 'COMPLETION_PENDING'
               WHEN bool_or(assignment_status = 'CONFIRMED') THEN 'ACCEPTED'
               WHEN bool_or(assignment_status = 'INVITED') THEN 'REQUESTED'
           END
    INTO confirmed_count, derived_status FROM booking_workers WHERE booking_id = booking.id;
    IF confirmed_count > request.workers_required OR
       (booking.status = 'ACCEPTED' AND NOT EXISTS (
           SELECT FROM booking_workers WHERE booking_id = booking.id AND assignment_status = 'CONFIRMED'
       )) OR
       (booking.status = 'IN_PROGRESS' AND NOT EXISTS (
           SELECT FROM booking_workers WHERE booking_id = booking.id AND assignment_status = 'IN_PROGRESS'
       )) OR
       (booking.status = 'COMPLETION_PENDING' AND NOT EXISTS (
           SELECT FROM booking_workers WHERE booking_id = booking.id AND assignment_status = 'COMPLETION_PENDING'
       )) OR
       (booking.status = 'REQUESTED' AND confirmed_count > 0) OR
       (booking.status = 'REJECTED' AND derived_status IS DISTINCT FROM 'REJECTED') OR
       (booking.status IN ('REJECTED','CANCELLED') AND EXISTS (
           SELECT FROM booking_workers WHERE booking_id = booking.id
             AND assignment_status NOT IN ('CANCELLED','COMPLETED')
       )) OR
       (booking.status = 'COMPLETED' AND EXISTS (
           SELECT FROM booking_workers WHERE booking_id = booking.id
             AND assignment_status NOT IN ('COMPLETED','CANCELLED')
       )) OR
       (request.workers_required = 1 AND derived_status IS DISTINCT FROM booking.status) OR
       (booking.status = 'COMPLETED' AND derived_status IS DISTINCT FROM 'COMPLETED') THEN
        RAISE EXCEPTION 'Booking and assignments disagree' USING ERRCODE = '23514';
    END IF;
    IF booking.status = 'CANCELLED' AND NOT EXISTS (
        SELECT FROM booking_events e WHERE e.booking_id = booking.id AND e.booking_worker_id IS NULL
          AND e.event_type = 'CANCELLED' AND e.actor_user_id IS NOT NULL
          AND char_length(btrim(e.note)) BETWEEN 1 AND 1000
          AND EXISTS (SELECT FROM booking_workers a WHERE a.booking_id = booking.id
                      AND a.cancelled_by_user_id = e.actor_user_id AND a.cancellation_reason = e.note)
    ) THEN
        RAISE EXCEPTION 'Cancellation requires an actor and reason' USING ERRCODE = '23514';
    END IF;
    IF TG_TABLE_NAME = 'booking_workers' THEN
        IF NEW.assignment_status IN ('INVITED','CONFIRMED') THEN
            IF NOT EXISTS (
                SELECT FROM worker_profiles p
                JOIN users u ON u.id = p.user_id
                JOIN worker_skills ws ON ws.worker_id = p.id AND ws.skill_id = request.skill_id
                JOIN skills s ON s.id = ws.skill_id JOIN service_categories cat ON cat.id = s.category_id
                JOIN users c ON c.id = request.customer_id
                WHERE p.id = assignment.worker_id AND c.account_status = 'ACTIVE'
                  AND u.role = 'WORKER' AND u.account_status = 'ACTIVE'
                  AND p.verification_status <> 'REJECTED' AND s.is_active AND cat.is_active
            ) THEN
                RAISE EXCEPTION 'Worker or customer is ineligible' USING ERRCODE = '23514';
            END IF;
            PERFORM check_booking_coverage(assignment.worker_id, request);
            IF NEW.assignment_status = 'INVITED' AND EXISTS (
                SELECT FROM booking_workers other WHERE other.worker_id = assignment.worker_id
                  AND other.id <> assignment.id AND other.assignment_status IN
                    ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED')
                  AND other.reserved_period && tstzrange(request.start_at,request.end_at,'[)')
            ) THEN
                RAISE EXCEPTION 'Invitation conflicts with reservation' USING ERRCODE = '23P01';
            END IF;
        END IF;
        IF assignment.assignment_status = 'CANCELLED' AND request.workers_required = 1 AND NOT EXISTS (
            SELECT FROM users actor JOIN worker_profiles p ON p.id = assignment.worker_id
            WHERE actor.id = assignment.cancelled_by_user_id AND (
                (actor.id = request.customer_id AND assignment.response_status <> 'REJECTED')
                OR (actor.id = p.user_id AND assignment.response_status <> 'PENDING')
            )
        ) THEN
            RAISE EXCEPTION 'Invalid cancellation actor' USING ERRCODE = '23514';
        END IF;
        IF assignment.assignment_status = 'CANCELLED' AND EXISTS (
            SELECT FROM quotations WHERE booking_worker_id = assignment.id AND status = 'PROPOSED'
        ) THEN
            RAISE EXCEPTION 'Withdraw the pending quotation before cancellation' USING ERRCODE = '23514';
        END IF;
        IF assignment.assignment_status IN ('COMPLETION_PENDING','COMPLETED') AND NOT EXISTS (
            SELECT FROM job_completions WHERE booking_worker_id = assignment.id
              AND confirmation_status = CASE WHEN assignment.assignment_status = 'COMPLETED'
                                              THEN 'CONFIRMED' ELSE 'REPORTED' END
        ) THEN
            RAISE EXCEPTION 'Missing completion record' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER service_requests_validate_state AFTER INSERT OR UPDATE ON service_requests
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_booking_state();
CREATE CONSTRAINT TRIGGER bookings_validate_transition AFTER INSERT OR UPDATE ON bookings
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_booking_state();
CREATE CONSTRAINT TRIGGER booking_workers_validate_confirmation AFTER INSERT OR UPDATE ON booking_workers
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_booking_state();

CREATE FUNCTION guard_quotation() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    assignment_state text;
    predecessor quotations;
BEGIN
    PERFORM require_booking_isolation();
    SELECT assignment_status INTO assignment_state FROM booking_workers
        WHERE id = NEW.booking_worker_id FOR UPDATE;
    IF NEW.payment_status <> 'NOT_REPORTED' THEN
        RAISE EXCEPTION 'Payment reporting is outside V4' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'PROPOSED' OR assignment_state NOT IN ('CONFIRMED','IN_PROGRESS')
           OR EXISTS (SELECT FROM quotations WHERE booking_worker_id = NEW.booking_worker_id AND status = 'PROPOSED') THEN
            RAISE EXCEPTION 'Cannot propose quotation' USING ERRCODE = '23514';
        END IF;
        IF NEW.replaces_quotation_id IS NULL THEN
            IF assignment_state <> 'CONFIRMED' OR EXISTS (
                SELECT FROM quotations WHERE booking_worker_id = NEW.booking_worker_id
            ) THEN
                RAISE EXCEPTION 'Expected a quotation predecessor' USING ERRCODE = '23514';
            END IF;
        ELSE
            -- An existing predecessor and immutable links prevent cycles. The
            -- unique replacement index prevents two successors of one row.
            SELECT * INTO predecessor FROM quotations WHERE id = NEW.replaces_quotation_id;
            IF NOT FOUND OR predecessor.booking_worker_id <> NEW.booking_worker_id
               OR predecessor.status NOT IN ('APPROVED','REJECTED') THEN
                RAISE EXCEPTION 'Invalid quotation predecessor' USING ERRCODE = '23514';
            END IF;
        END IF;
    ELSIF (to_jsonb(NEW) - 'status' - 'approved_at' - 'updated_at')
              IS DISTINCT FROM (to_jsonb(OLD) - 'status' - 'approved_at' - 'updated_at')
       OR (OLD.approved_at IS NOT NULL AND NEW.approved_at IS DISTINCT FROM OLD.approved_at)
       OR NOT (
           (OLD.status = 'PROPOSED' AND NEW.status = 'WITHDRAWN' AND assignment_state IN ('CONFIRMED','IN_PROGRESS','CANCELLED'))
           OR (assignment_state IN ('CONFIRMED','IN_PROGRESS') AND
              ((OLD.status = 'PROPOSED' AND NEW.status IN ('APPROVED','REJECTED'))
               OR (OLD.status = 'APPROVED' AND NEW.status = 'SUPERSEDED')))
       ) THEN
        RAISE EXCEPTION 'Invalid quotation change' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER quotations_validate_revision BEFORE INSERT OR UPDATE ON quotations
FOR EACH ROW EXECUTE FUNCTION guard_quotation();

CREATE FUNCTION check_quotation_approval() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF NEW.status = 'SUPERSEDED' AND NOT EXISTS (
        SELECT FROM quotations WHERE booking_worker_id = NEW.booking_worker_id AND status = 'APPROVED'
    ) THEN
        RAISE EXCEPTION 'Supersession requires approval in the same transaction' USING ERRCODE = '23514';
    END IF;
    IF NEW.status = 'WITHDRAWN' AND NOT EXISTS (
        SELECT FROM booking_workers WHERE id = NEW.booking_worker_id AND assignment_status = 'CANCELLED'
    ) THEN
        RAISE EXCEPTION 'Withdrawal requires cancellation' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER quotations_validate_approval AFTER UPDATE ON quotations
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_quotation_approval();

CREATE FUNCTION guard_completion() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    assignment_state text;
BEGIN
    PERFORM require_booking_isolation();
    SELECT assignment_status INTO assignment_state FROM booking_workers
        WHERE id = NEW.booking_worker_id FOR UPDATE;
    IF assignment_state <> 'COMPLETION_PENDING' AND
       NOT (NEW.confirmation_status = 'CONFIRMED' AND assignment_state = 'COMPLETED')
       AND NOT (NEW.confirmation_status = 'DISPUTED' AND assignment_state = 'IN_PROGRESS') THEN
        RAISE EXCEPTION 'Assignment must await completion' USING ERRCODE = '23514';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.confirmation_status <> 'REPORTED' THEN
            RAISE EXCEPTION 'Completion must begin with a report' USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.booking_worker_id <> OLD.booking_worker_id OR NEW.created_at <> OLD.created_at
       OR NOT (
           (OLD.confirmation_status = 'REPORTED' AND NEW.confirmation_status IN ('CONFIRMED','DISPUTED')
            AND NEW.worker_reported_at = OLD.worker_reported_at
            AND NEW.completion_notes IS NOT DISTINCT FROM OLD.completion_notes)
           OR (OLD.confirmation_status = 'DISPUTED' AND NEW.confirmation_status = 'REPORTED'
               AND NEW.worker_reported_at > OLD.worker_reported_at)
       ) THEN
        RAISE EXCEPTION 'Invalid completion transition' USING ERRCODE = '23514';
    END IF;
    IF NEW.confirmation_status = 'REPORTED' AND (
        NOT EXISTS (SELECT FROM quotations WHERE booking_worker_id = NEW.booking_worker_id AND status = 'APPROVED')
        OR EXISTS (SELECT FROM quotations WHERE booking_worker_id = NEW.booking_worker_id AND status = 'PROPOSED')
    ) THEN
        RAISE EXCEPTION 'Completion requires settled quotation' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER completions_guard BEFORE INSERT OR UPDATE ON job_completions
FOR EACH ROW EXECUTE FUNCTION guard_completion();

CREATE FUNCTION check_completion_state() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF NEW.confirmation_status IN ('REPORTED','DISPUTED') AND NOT EXISTS (
        SELECT FROM booking_events e WHERE e.booking_worker_id = NEW.booking_worker_id
          AND ((NEW.confirmation_status = 'REPORTED' AND e.event_type = 'COMPLETION_REPORTED'
                AND e.occurred_at = NEW.worker_reported_at AND e.note IS NOT DISTINCT FROM NEW.completion_notes)
            OR (NEW.confirmation_status = 'DISPUTED' AND e.event_type = 'REJECTED'
                AND e.previous_status = 'COMPLETION_PENDING' AND e.new_status = 'IN_PROGRESS'
                AND e.occurred_at >= NEW.worker_reported_at))
    ) THEN
        RAISE EXCEPTION 'Missing completion history event' USING ERRCODE = '23514';
    END IF;
    IF NOT EXISTS (
        SELECT FROM job_completions c JOIN booking_workers a ON a.id = c.booking_worker_id
        WHERE c.id = NEW.id AND (
            (c.confirmation_status = 'REPORTED' AND a.assignment_status = 'COMPLETION_PENDING')
            OR (c.confirmation_status = 'CONFIRMED' AND a.assignment_status = 'COMPLETED')
            OR (c.confirmation_status = 'DISPUTED' AND a.assignment_status IN ('IN_PROGRESS','CANCELLED'))
        )
    ) THEN
        RAISE EXCEPTION 'Completion and assignment disagree' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER job_completions_validate_state AFTER INSERT OR UPDATE ON job_completions
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_completion_state();

CREATE FUNCTION prevent_history_removal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Booking history is retained' USING ERRCODE = '23514';
END;
$$;
CREATE TRIGGER booking_events_enforce_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON booking_events
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();
CREATE TRIGGER bookings_retain_history BEFORE DELETE OR TRUNCATE ON bookings
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();
CREATE TRIGGER assignments_retain_history BEFORE DELETE OR TRUNCATE ON booking_workers
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();
CREATE TRIGGER quotations_retain_history BEFORE DELETE OR TRUNCATE ON quotations
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();
CREATE TRIGGER completions_retain_history BEFORE DELETE OR TRUNCATE ON job_completions
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();

-- TRUNCATE bypasses row triggers. Use transactional DELETE for replacements.
CREATE TRIGGER schedules_prevent_truncate BEFORE TRUNCATE ON worker_schedules
FOR EACH STATEMENT EXECUTE FUNCTION prevent_history_removal();
