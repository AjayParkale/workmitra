# WorkMitra PostgreSQL database schema

**Status:** The 16-table structure is approved. The scheduling and partial-completion
policies below are confirmed. Task 05A confirms the individual booking workflow. This document defines the
target schema. See the [data model](DATA_MODEL.md#implementation-order) for the
applied V1 tables and the order of future migrations.

The design uses `bigint generated always as identity` keys, `timestamptz` for
all instants, `text` for strings, and `numeric(12,2)` for money. PostgreSQL
`CHECK` constraints are deliberately used instead of enum types so a status
change is an ordinary, reviewable migration rather than a database-type
replacement.

## Scope and database prerequisites

There are exactly these 16 tables:

1. `users`
2. `worker_profiles`
3. `service_categories`
4. `skills`
5. `worker_skills`
6. `worker_schedules`
7. `worker_time_off`
8. `service_requests`
9. `bookings`
10. `booking_workers`
11. `quotations`
12. `job_completions`
13. `booking_events`
14. `reviews`
15. `verification_requests`
16. `complaints`

Enable the following PostgreSQL extension before applying the migrations that
create the two exclusion constraints.

```sql
CREATE EXTENSION IF NOT EXISTS btree_gist;
```

All foreign keys use `ON DELETE RESTRICT` unless explicitly stated otherwise.
WorkMitra retains booking, review, verification, and complaint history; users
and workers are deactivated rather than deleted. All `updated_at` values are
maintained by a single database trigger (or the service in the same write
transaction) and are never supplied by a client.

`currency_code` is intentionally constrained to `INR` for the academic
version. Moving to multi-currency later requires a reviewed migration, not a
silent widening of payment behavior.

## Tables

Every rule in the column tables is a required database constraint unless it is
explicitly identified as service validation. The SQL snippets show relationship,
index, and selected compound constraints; they are not complete `CREATE TABLE`
statements. Implement every listed scalar rule as a `CHECK` as well as the
shown constraints. For nullable pairs use explicit `IS NOT NULL` tests: a
PostgreSQL `CHECK` accepts UNKNOWN. Reject `NaN` explicitly on every `numeric`
column (`column <> 'NaN'::numeric`), including nullable amounts and coordinates;
use `(column IS NULL OR (column <> 'NaN'::numeric AND ...))` for nullable
values. PostgreSQL coerces `numeric(12,2)` to its scale before a check, so
reject excess decimal places in the API before binding if rounding is unwanted.
Check latitude and longitude ranges independently and require both or neither
on both location tables. Use `CHECK (rate_amount IS NULL AND rate_unit IS NULL
OR rate_amount IS NOT NULL AND rate_unit IS NOT NULL AND rate_amount > 0 AND
rate_unit IN ('HOUR','DAY','JOB'))` in place of the nullable pair check below.
Text length checks on nullable text intentionally permit NULL. All instants and
range bounds must additionally be finite (`isfinite`); exclude explicit
timestamp infinity as well as unbounded ranges. API validation supplies email
syntax validation and rejects whitespace-only email; the database enforces
length and case-insensitive uniqueness. For exact phone validation use the
character-class expression shown in `users`, independent of string escaping.
For the range, check `isfinite(lower(reserved_period)) AND
isfinite(upper(reserved_period))` in addition to the existing bound checks.

### 1. `users`

Account and authentication identity. Farmers are customers; there is no
separate farmer table.

| Column | PostgreSQL type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `full_name` | `text` | not null | `char_length(btrim(full_name)) BETWEEN 2 AND 120` |
| `email` | `text` | not null | `char_length(email) <= 254`; stored lowercase by the write layer |
| `phone_e164` | `text` | not null | `phone_e164 ~ '^[+][1-9][0-9]{7,14}$'` |
| `password_hash` | `text` | not null | `char_length(password_hash) >= 20` |
| `role` | `text` | not null | `CHECK (role IN ('CUSTOMER','WORKER','ADMIN'))` |
| `account_status` | `text` | not null, default `'ACTIVE'` | `CHECK (account_status IN ('ACTIVE','SUSPENDED','DEACTIVATED'))` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

Constraints and indexes:

```sql
ALTER TABLE users ADD CONSTRAINT users_pkey PRIMARY KEY (id);
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE UNIQUE INDEX ux_users_phone_e164 ON users (phone_e164);
```

The API permits public registration only for `CUSTOMER` and `WORKER`; the
database does not make public-registration policy decisions.

### 2. `worker_profiles`

One optional worker profile for one worker account. `verification_status` is
the current public verification state; `verification_requests` is the immutable
application/review history, so these are not interchangeable columns.

| Column | PostgreSQL type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `user_id` | `bigint` | not null | FK to `users(id)`; unique |
| `bio` | `text` | null | `char_length(bio) <= 2000` |
| `experience_years` | `smallint` | not null, default `0` | self-reported; `BETWEEN 0 AND 80` |
| `rate_amount` | `numeric(12,2)` | null | positive when present |
| `rate_unit` | `text` | null | `HOUR`, `DAY`, or `JOB` when present |
| `currency_code` | `char(3)` | not null, default `'INR'` | `currency_code = 'INR'` |
| `city` | `text` | not null | `char_length(btrim(city)) BETWEEN 1 AND 120` |
| `area` | `text` | not null | approximate public service area; `char_length(btrim(area)) BETWEEN 1 AND 160` |
| `latitude` | `numeric(9,6)` | null | `BETWEEN -90 AND 90` |
| `longitude` | `numeric(9,6)` | null | `BETWEEN -180 AND 180` |
| `service_radius_km` | `numeric(6,2)` | not null, default `10.00` | `> 0 AND <= 200` |
| `verification_status` | `text` | not null, default `'UNVERIFIED'` | `UNVERIFIED`, `PENDING`, `VERIFIED`, `REJECTED` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE worker_profiles
  ADD CONSTRAINT worker_profiles_pkey PRIMARY KEY (id),
  ADD CONSTRAINT worker_profiles_user_fkey FOREIGN KEY (user_id) REFERENCES users(id),
  ADD CONSTRAINT worker_profiles_user_key UNIQUE (user_id),
  ADD CONSTRAINT worker_profiles_rate_pair_ck CHECK (
    (rate_amount IS NULL AND rate_unit IS NULL) OR
    (rate_amount IS NOT NULL AND rate_unit IS NOT NULL AND rate_amount > 0 AND rate_unit IN ('HOUR','DAY','JOB'))
  ),
  ADD CONSTRAINT worker_profiles_verification_ck CHECK (
    verification_status IN ('UNVERIFIED','PENDING','VERIFIED','REJECTED')
  );
CREATE INDEX ix_worker_profiles_discovery
  ON worker_profiles (city, area, verification_status)
  WHERE verification_status IN ('UNVERIFIED','PENDING','VERIFIED');
```

The service/trigger that creates a profile must assert `users.role = 'WORKER'`.

### 3. `service_categories`

Top-level discovery groups, such as Home Services and Agriculture.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `name` | `text` | not null | `char_length(btrim(name)) BETWEEN 2 AND 80` |
| `slug` | `text` | not null | lowercase URL key; `slug ~ '^[a-z0-9]+(?:-[a-z0-9]+)*$'` |
| `is_active` | `boolean` | not null, default `true` | |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE service_categories ADD PRIMARY KEY (id), ADD UNIQUE (slug);
CREATE UNIQUE INDEX ux_service_categories_name_lower ON service_categories (lower(name));
```

### 4. `skills`

The single skill required by a request and the skills workers advertise.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `category_id` | `bigint` | not null | FK to `service_categories(id)` |
| `name` | `text` | not null | `char_length(btrim(name)) BETWEEN 2 AND 100` |
| `is_active` | `boolean` | not null, default `true` | |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE skills
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT skills_category_fkey FOREIGN KEY (category_id) REFERENCES service_categories(id);
CREATE UNIQUE INDEX ux_skills_category_name_lower ON skills (category_id, lower(name));
CREATE INDEX ix_skills_active_category ON skills (category_id, id) WHERE is_active;
```

### 5. `worker_skills`

Normalized many-to-many worker skill claims.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `worker_id` | `bigint` | not null | FK to `worker_profiles(id)` |
| `skill_id` | `bigint` | not null | FK to `skills(id)` |
| `created_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE worker_skills
  ADD CONSTRAINT worker_skills_pkey PRIMARY KEY (worker_id, skill_id),
  ADD CONSTRAINT worker_skills_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
  ADD CONSTRAINT worker_skills_skill_fkey FOREIGN KEY (skill_id) REFERENCES skills(id);
CREATE INDEX ix_worker_skills_skill_worker ON worker_skills (skill_id, worker_id);
```

### 6. `worker_schedules`

Regular weekly availability in `Asia/Kolkata` local time. Times have minute
precision: require `extract(second from start_time) = 0` and likewise for
`end_time`. Use `00:00` through `24:00` with `end_time > start_time`;
overnight availability is split at midnight. Minute precision makes the
integer range exclusion below exact, without rounding seconds.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `worker_id` | `bigint` | not null | FK to `worker_profiles(id)` |
| `day_of_week` | `smallint` | not null | ISO day, `1` (Monday) through `7` (Sunday) |
| `start_time` | `time` | not null | |
| `end_time` | `time` | not null | must be later than `start_time` |
| `is_active` | `boolean` | not null, default `true` | |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE worker_schedules
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT worker_schedules_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
  ADD CONSTRAINT worker_schedules_day_ck CHECK (day_of_week BETWEEN 1 AND 7),
  ADD CONSTRAINT worker_schedules_time_ck CHECK (end_time > start_time),
  ADD CONSTRAINT worker_schedules_active_window_excl EXCLUDE USING gist (
    worker_id WITH =,
    day_of_week WITH =,
    int4range(
      (extract(epoch FROM start_time) / 60)::integer,
      (extract(epoch FROM end_time) / 60)::integer,
      '[)'
    ) WITH &&
  ) WHERE (is_active);
CREATE INDEX ix_worker_schedules_worker_day ON worker_schedules (worker_id, day_of_week) WHERE is_active;
```

### 7. `worker_time_off`

Specific periods in which a worker is unavailable.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `worker_id` | `bigint` | not null | FK to `worker_profiles(id)` |
| `start_at` | `timestamptz` | not null | |
| `end_at` | `timestamptz` | not null | must be later than `start_at` |
| `reason` | `text` | null | `char_length(reason) <= 500` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE worker_time_off
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT worker_time_off_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
  ADD CONSTRAINT worker_time_off_period_ck CHECK (end_at > start_at),
  ADD CONSTRAINT worker_time_off_worker_period_key UNIQUE (worker_id, start_at, end_at);
CREATE INDEX ix_worker_time_off_worker_period ON worker_time_off (worker_id, start_at, end_at);
```

### 8. `service_requests`

Customer-confirmed work requirements. This is the only authoritative customer
job location and requested time window; do not copy address or coordinates into
booking rows.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `customer_id` | `bigint` | not null | FK to `users(id)` |
| `description` | `text` | not null | original/customer-confirmed text; `char_length(btrim(description)) BETWEEN 10 AND 4000` |
| `skill_id` | `bigint` | not null | FK to `skills(id)` |
| `work_type` | `text` | not null | `HOME_SERVICE` or `AGRICULTURAL` |
| `workers_required` | `smallint` | not null, default `1` | `BETWEEN 1 AND 100` |
| `start_at` | `timestamptz` | not null | |
| `end_at` | `timestamptz` | not null | later than `start_at` |
| `daily_start_time` | `time` | not null | local time, minute precision, before `daily_end_time` |
| `daily_end_time` | `time` | not null | local time, minute precision, at most `24:00` |
| `budget_amount` | `numeric(12,2)` | null | non-negative when supplied |
| `currency_code` | `char(3)` | not null, default `'INR'` | `currency_code = 'INR'` |
| `address` | `text` | not null | private job address; `char_length(btrim(address)) BETWEEN 5 AND 500` |
| `latitude` | `numeric(9,6)` | null | `BETWEEN -90 AND 90` |
| `longitude` | `numeric(9,6)` | null | `BETWEEN -180 AND 180` |
| `requirements_confirmed_at` | `timestamptz` | null | confirmation after AI/manual review |
| `status` | `text` | not null, default `'DRAFT'` | `DRAFT`, `OPEN`, `BOOKING_IN_PROGRESS`, `FULFILLED`, `CANCELLED` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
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
```

The requested period is a continuous calendar span, with work each local date
intersecting `[start_at,end_at)`, during the intersection of that date's
`[daily_start_time,daily_end_time)` and the overall period. Reject a request
if any intersecting date has an empty work interval. For example, two days
08:00–17:00 have two daily work intervals; overnight is not working time.
Validate `daily_start_time < daily_end_time`, minute precision and finite
timestamps with database checks. Dates and daily times are interpreted in
`Asia/Kolkata`; a future multi-zone design requires a reviewed zone model.
The entire overall interval remains reserved for each accepted worker, including
overnight gaps: this conservative rule preserves the existing exclusion
constraint, but prevents accepting an otherwise non-overlapping night job.
Freeze the overall period and daily times once an assignment is confirmed;
changes require cancellation and a new attempt. This prevents the snapshot
from diverging.

The service validates that `customer_id` has role `CUSTOMER`, that an `OPEN`
request has `requirements_confirmed_at`, and that only `AGRICULTURAL` requests
may require more than one worker. Those are cross-row/workflow rules, not safe
static checks.

### 9. `bookings`

A booking attempt for one service request. It is the aggregate record for its
individual `booking_workers` rows; it contains neither duplicated worker count
nor duplicated time/location fields.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `service_request_id` | `bigint` | not null | FK to `service_requests(id)` |
| `status` | `text` | not null, default `'REQUESTED'` | seven booking states defined below |
| `cancelled_at` | `timestamptz` | null | required exactly when status is `CANCELLED` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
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
```

`booking_events` is the canonical record of who cancelled a whole booking and
why; this avoids duplicating cancellation actor/reason columns in `bookings`.

### 10. `booking_workers`

One invitation/assignment per worker per booking. It separately preserves an
invitation response and the work-assignment lifecycle. `reserved_period` is an
intentional commitment snapshot: it is the one minimal assignment-level copy
of the requested period required for a PostgreSQL exclusion constraint. It is
not a second source for address, price, or job requirements.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_id` | `bigint` | not null | FK to `bookings(id)` |
| `worker_id` | `bigint` | not null | FK to `worker_profiles(id)` |
| `response_status` | `text` | not null, default `'PENDING'` | `PENDING`, `ACCEPTED`, `REJECTED` |
| `assignment_status` | `text` | not null, default `'INVITED'` | assignment states below |
| `reserved_period` | `tstzrange` | null | `[)` commitment range once accepted |
| `invited_at` | `timestamptz` | not null, default `now()` | |
| `responded_at` | `timestamptz` | null | required after accept/reject |
| `started_at` | `timestamptz` | null | required at/after `IN_PROGRESS` |
| `cancelled_at` | `timestamptz` | null | required only when cancelled |
| `cancelled_by_user_id` | `bigint` | null | FK to `users(id)`; required only when cancelled |
| `cancellation_reason` | `text` | null | required only when cancelled; maximum 1000 characters |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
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
      AND lower_inc(reserved_period) AND NOT upper_inc(reserved_period)
    )
  ),
  ADD CONSTRAINT booking_workers_response_assignment_ck CHECK (
    (assignment_status = 'INVITED' AND response_status = 'PENDING' AND responded_at IS NULL) OR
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

ALTER TABLE booking_workers
  ADD CONSTRAINT booking_workers_active_reservation_excl EXCLUDE USING gist (
    worker_id WITH =,
    reserved_period WITH &&
  ) WHERE (assignment_status IN ('CONFIRMED','IN_PROGRESS','COMPLETION_PENDING','COMPLETED'));

CREATE INDEX ix_booking_workers_booking_status ON booking_workers (booking_id, assignment_status);
CREATE INDEX ix_booking_workers_worker_status ON booking_workers (worker_id, assignment_status);
```

The unique `(booking_id, worker_id)` prevents reinviting a worker in the same
attempt. A replacement booking attempt creates a new history row, rather than
overwriting a rejection or cancellation. Completed assignments retain their
reservation in the exclusion constraint, so early confirmation cannot release
the remaining reserved period. Cancellation releases it; any partial work is
recorded separately in the event history.

### 11. `quotations`

Versioned quotations for one assignment. A quoted or approved amount belongs to
the individual worker, which is essential for group agricultural work.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_worker_id` | `bigint` | not null | FK to `booking_workers(id)` |
| `amount` | `numeric(12,2)` | not null | `>= 0` |
| `currency_code` | `char(3)` | not null, default `'INR'` | `currency_code = 'INR'` |
| `details` | `text` | null | `char_length(details) <= 2000` |
| `status` | `text` | not null, default `'PROPOSED'` | `PROPOSED`, `APPROVED`, `REJECTED`, `WITHDRAWN`, `SUPERSEDED` |
| `payment_status` | `text` | not null, default `'NOT_REPORTED'` | customer/worker reported only; `NOT_REPORTED`, `PENDING`, `PAID` |
| `replaces_quotation_id` | `bigint` | null | self FK to `quotations(id)` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `approved_at` | `timestamptz` | null | required for `APPROVED`; preserved on a formerly approved `SUPERSEDED` quote |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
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
```

A trigger must require a replacement quote to belong to the same assignment,
reject cycles and branching revisions, and protect approved amount, currency,
details and `approved_at` from later edits. Add a partial unique index on
`replaces_quotation_id` where it is not null. Creating a proposed revision does
not displace the approved quote. On customer approval of the revision, lock the
assignment and both quotes, supersede the prior approved quote while retaining
its `approved_at`, then approve the revision in the same transaction. An
unapproved superseded quote has a null `approved_at`. `PAID` is an unverified
report, never payment processing.

### 12. `job_completions`

One worker-reported completion record per assignment. A customer-confirmed row,
not a booking status alone, is the source for completed-job counts.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_worker_id` | `bigint` | not null | unique FK to `booking_workers(id)` |
| `worker_reported_at` | `timestamptz` | not null, default `now()` | |
| `customer_confirmed_at` | `timestamptz` | null | required only for `CONFIRMED` |
| `confirmation_status` | `text` | not null, default `'REPORTED'` | `REPORTED`, `CONFIRMED`, `DISPUTED`, `REJECTED` |
| `completion_notes` | `text` | null | `char_length(completion_notes) <= 2000` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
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
```

### 13. `booking_events`

Append-only audit timeline. `booking_worker_id` is null for aggregate booking
events and non-null for one assignment event. The composite FK prevents an
event from naming an assignment belonging to another booking.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_id` | `bigint` | not null | FK to `bookings(id)` |
| `booking_worker_id` | `bigint` | null | paired composite FK to `booking_workers` |
| `actor_user_id` | `bigint` | null | FK to `users(id)`; null only for system actions |
| `event_type` | `text` | not null | controlled event list below |
| `previous_status` | `text` | null | prior booking or assignment state |
| `new_status` | `text` | null | new booking or assignment state |
| `note` | `text` | null | `char_length(note) <= 2000` |
| `occurred_at` | `timestamptz` | not null, default `now()` | |

```sql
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
```

### 14. `reviews`

One customer review of one customer-confirmed assignment. No aggregate rating
column is stored on a worker profile.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_worker_id` | `bigint` | not null | unique FK to `booking_workers(id)` |
| `rating` | `smallint` | not null | integer from 1 through 5 |
| `comment` | `text` | null | `char_length(comment) <= 2000` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE reviews
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT reviews_assignment_fkey FOREIGN KEY (booking_worker_id) REFERENCES booking_workers(id),
  ADD CONSTRAINT reviews_assignment_key UNIQUE (booking_worker_id),
  ADD CONSTRAINT reviews_rating_ck CHECK (rating BETWEEN 1 AND 5);
CREATE INDEX ix_reviews_assignment ON reviews (booking_worker_id);
```

The review eligibility trigger below is required. Worker rating is calculated
as `avg(reviews.rating)` for legitimate rows. If the aggregate has no rows, it
is `NULL` and the UI/API presents **Unrated / New**; it must never be coerced
to zero.

### 15. `verification_requests`

Worker requests for administrative verification; protected document references
are intentionally out of scope.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `worker_id` | `bigint` | not null | FK to `worker_profiles(id)` |
| `status` | `text` | not null, default `'SUBMITTED'` | `SUBMITTED`, `APPROVED`, `REJECTED`, `WITHDRAWN` |
| `submitted_at` | `timestamptz` | not null, default `now()` | |
| `reviewed_by_user_id` | `bigint` | null | FK to `users(id)`; admin only |
| `reviewed_at` | `timestamptz` | null | required for decision |
| `review_notes` | `text` | null | `char_length(review_notes) <= 2000` |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE verification_requests
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT verification_requests_worker_fkey FOREIGN KEY (worker_id) REFERENCES worker_profiles(id),
  ADD CONSTRAINT verification_requests_reviewer_fkey FOREIGN KEY (reviewed_by_user_id) REFERENCES users(id),
  ADD CONSTRAINT verification_requests_status_ck CHECK (status IN ('SUBMITTED','APPROVED','REJECTED','WITHDRAWN')),
  ADD CONSTRAINT verification_requests_review_ck CHECK (
    (status IN ('APPROVED','REJECTED') AND reviewed_by_user_id IS NOT NULL AND reviewed_at IS NOT NULL)
    OR (status IN ('SUBMITTED','WITHDRAWN') AND reviewed_by_user_id IS NULL AND reviewed_at IS NULL)
  );
CREATE UNIQUE INDEX ux_verification_requests_one_submitted_per_worker
  ON verification_requests (worker_id) WHERE status = 'SUBMITTED';
CREATE INDEX ix_verification_requests_admin_queue ON verification_requests (submitted_at)
  WHERE status = 'SUBMITTED';
```

The review transaction checks that the reviewer is an `ADMIN` and synchronizes
`worker_profiles.verification_status` to `VERIFIED` or `REJECTED`. Submission
sets it to `PENDING`; withdrawal resets it to `UNVERIFIED` unless a prior
approved request remains the effective verification decision.

### 16. `complaints`

An accountability record about a booking or, optionally, one assigned worker.

| Column | Type | Null/default | Rules |
|---|---|---|---|
| `id` | `bigint generated always as identity` | PK | |
| `booking_id` | `bigint` | not null | FK to `bookings(id)` |
| `booking_worker_id` | `bigint` | null | paired composite FK to `booking_workers` |
| `opened_by_user_id` | `bigint` | not null | FK to `users(id)` |
| `description` | `text` | not null | `char_length(btrim(description)) BETWEEN 10 AND 4000` |
| `status` | `text` | not null, default `'OPEN'` | `OPEN`, `UNDER_REVIEW`, `RESOLVED`, `DISMISSED`, `WITHDRAWN` |
| `resolution` | `text` | null | required only when resolved/dismissed; max 4000 characters |
| `resolved_by_user_id` | `bigint` | null | FK to `users(id)`; admin only for resolution/dismissal |
| `resolved_at` | `timestamptz` | null | required only when resolved/dismissed |
| `created_at` | `timestamptz` | not null, default `now()` | |
| `updated_at` | `timestamptz` | not null, default `now()` | |

```sql
ALTER TABLE complaints
  ADD PRIMARY KEY (id),
  ADD CONSTRAINT complaints_booking_fkey FOREIGN KEY (booking_id) REFERENCES bookings(id),
  ADD CONSTRAINT complaints_assignment_booking_fkey
    FOREIGN KEY (booking_worker_id, booking_id) REFERENCES booking_workers(id, booking_id),
  ADD CONSTRAINT complaints_opened_by_fkey FOREIGN KEY (opened_by_user_id) REFERENCES users(id),
  ADD CONSTRAINT complaints_resolved_by_fkey FOREIGN KEY (resolved_by_user_id) REFERENCES users(id),
  ADD CONSTRAINT complaints_status_ck CHECK (status IN ('OPEN','UNDER_REVIEW','RESOLVED','DISMISSED','WITHDRAWN')),
  ADD CONSTRAINT complaints_resolution_ck CHECK (
    (status IN ('RESOLVED','DISMISSED') AND resolution IS NOT NULL
      AND char_length(btrim(resolution)) BETWEEN 1 AND 4000
      AND resolved_by_user_id IS NOT NULL AND resolved_at IS NOT NULL)
    OR (status IN ('OPEN','UNDER_REVIEW','WITHDRAWN') AND resolution IS NULL
      AND resolved_by_user_id IS NULL AND resolved_at IS NULL)
  );
CREATE INDEX ix_complaints_admin_queue ON complaints (status, created_at) WHERE status IN ('OPEN','UNDER_REVIEW');
CREATE INDEX ix_complaints_booking ON complaints (booking_id, created_at DESC);
CREATE INDEX ix_complaints_assignment ON complaints (booking_worker_id) WHERE booking_worker_id IS NOT NULL;
```

## Booking state machine

These are the final booking aggregate states required by the business rules.
Only the backend service changes them, in a transaction which locks the
booking, its service request, and affected assignment rows.

| From | Valid transition | Meaning / guard |
|---|---|---|
| `REQUESTED` | `ACCEPTED`, `REJECTED`, `CANCELLED` | `ACCEPTED` needs at least one `CONFIRMED` assignment; `REJECTED` needs no possible confirmed assignments and all invitations resolved/rejected. |
| `ACCEPTED` | `IN_PROGRESS`, `CANCELLED` | A group booking may remain `ACCEPTED` while remaining slots are being invited; no worker count is duplicated on the booking. |
| `IN_PROGRESS` | `COMPLETION_PENDING`, `CANCELLED` | At least one confirmed assignment has started. |
| `COMPLETION_PENDING` | `COMPLETED`, `IN_PROGRESS`, `CANCELLED` | Completion reports await confirmation; return to `IN_PROGRESS` only after a report is rejected/disputed and work resumes. |
| `COMPLETED` | none | Exactly the requested number of assignments have customer-confirmed completions and no non-cancelled assignment remains incomplete; the request becomes `FULFILLED`. |
| `REJECTED` | `REQUESTED` only through a **new booking row** | A rejected attempt is historical; retry means a new attempt. |
| `CANCELLED` | `REQUESTED` only through a **new booking row** | A cancelled attempt is historical; retry means a new attempt. |

The last two rows mean no update transition is made on the existing row. They
describe the permitted customer workflow, not an SQL state update.

For individual bookings, Task 05A excludes direct cancellation from
`COMPLETION_PENDING` even though the wider schema supports group outcomes.
The customer confirms or disputes the report first. A dispute resumes work.
Record the dispute with a `REJECTED` event from `COMPLETION_PENDING` to
`IN_PROGRESS`. Keep earlier reports in events when updating the unique
completion row. See the [individual transition rules](API_CONTRACT.md#state-and-persistence).

Assignment transitions are independent and per worker:

```text
INVITED --worker rejects--> CANCELLED (response_status = REJECTED)
INVITED --transactional worker acceptance--> CONFIRMED
CONFIRMED --> IN_PROGRESS --> COMPLETION_PENDING --> COMPLETED
CONFIRMED / IN_PROGRESS / COMPLETION_PENDING --> CANCELLED
COMPLETION_PENDING --customer rejects or disputes report--> IN_PROGRESS
```

On a valid acceptance, the same transaction sets `response_status = 'ACCEPTED'`,
`responded_at`, `assignment_status = 'CONFIRMED'`, and `reserved_period` to the
request's `[start_at, end_at)` period. Booking state is then recalculated from
assignment facts, never accepted from a client-provided status.

## Required cross-table integrity triggers and transactions

Static constraints cannot safely query other rows. The following named,
transactional safeguards are required when the associated tables and services
are introduced. They use the approved tables.

1. **`booking_workers_validate_confirmation`** — a deferred constraint trigger
   on insert/update of `booking_workers`. When an assignment becomes
   `CONFIRMED`, it locks the service request (`FOR UPDATE`) and verifies all of:
   the request is bookable (in `BOOKING_IN_PROGRESS` for the active attempt); `reserved_period` equals that request's
   `[start_at,end_at)` range; the worker owns the requested active skill; their
   account is active; each daily work interval is covered by the union of
   active schedule intervals for its local weekday; no daily work interval
   overlaps `worker_time_off`; and the count of active confirmed,
   in-progress, completion-pending, or completed assignments does not exceed
   `workers_required`. The exclusion constraint then atomically prevents a
   worker's overlapping commitment even when two different bookings accept
   concurrently.
2. **`worker_time_off_validate_conflicts`** — rejects time off overlapping a
   daily working interval of an active assignment. Acceptance, time-off writes
   and schedule changes must first lock the same `worker_profiles` row `FOR
   UPDATE`, then recheck availability under `READ COMMITTED`; this serializes
   competing writes. Reject schedule changes that remove coverage of committed
   daily work. Check the final schedule union with a deferred constraint
   trigger so replacing a week can remove and reinsert shifts atomically.
   Follow the [V4 lock order](API_CONTRACT.md#v4-transaction-and-availability-plan).
3. **`job_completions_validate_state`** — rejects a completion report unless
   its assignment is `COMPLETION_PENDING`. Confirmation advances the assignment
   to `COMPLETED` and recalculates the aggregate booking state. Spring Security
   verifies that the caller is the customer owning the request.
4. **`reviews_validate_eligibility`** — rejects insert/update unless the
   assignment has a `CONFIRMED` job completion. Spring Security verifies that
   the caller is the customer owning the request. The unique key provides the second,
   concurrency-safe one-review guarantee. Lock the completion row when checking;
   disallow reverting or deleting a confirmed completion and prevent moving a
   completion to another assignment, so subsequent writes cannot invalidate a
   review or erase confirmed history.
5. **`verification_requests_validate_reviewer`** and
   **`complaints_validate_resolution`** — respectively require an admin
   reviewer/resolver and keep the worker verification projection synchronized.
6. **`booking_events_enforce_append_only`** — rejects update/delete. Each
   booking cancellation must create a `CANCELLED` event with actor and reason;
   application roles/ownership are also enforced by Spring Boot.
7. **`bookings_validate_transition`** — locks relevant rows, permits only the
   state-machine transitions above, derives group state from assignment rows,
   and prevents a new attempt for a `FULFILLED` request.

Spring Security will authenticate callers using the mechanism finalized in
the [API contract](API_CONTRACT.md#authentication-decisions). The service checks
role and ownership for every action, including
confirming completion, posting a review, approving a quote, and opening or
resolving a complaint. Actor IDs are populated from that trusted principal,
never from client input. Database checks of a referenced user's role validate
stored data only; they cannot establish who made the call. The application
database role must not permit untrusted users to execute arbitrary SQL. No RLS
or session principal propagation is assumed.

The backend must use a single transaction for acceptance, cancellation,
completion confirmation, and quotation approval. A database constraint is the
last line of defense; service authorization still determines whether the
current principal may perform the action.

## Completed jobs, ratings, and group fulfillment

A completed job is a query, not another table:

```sql
SELECT bw.worker_id, count(*) AS completed_job_count
FROM booking_workers bw
JOIN job_completions jc ON jc.booking_worker_id = bw.id
WHERE jc.confirmation_status = 'CONFIRMED'
  AND jc.customer_confirmed_at IS NOT NULL
GROUP BY bw.worker_id;
```

For a five-worker harvest, one request and booking have five independently
confirmed `booking_workers` rows. Rejections and cancellations remain in the
same history but never fill a slot. Ranking obtains a rating with
`avg(reviews.rating)`, which is null for a qualified new worker; it must retain
that null while applying the documented cold-start fairness policy.

**Confirmed partial-outcome policy:** a booking remains active while additional
workers can be invited or outstanding work can be resolved. Individual
confirmed completions immediately count and become reviewable, independently
of aggregate status. Only the requested number of confirmed completions permits
`COMPLETED` / `FULFILLED`. If the remaining requirement cannot be fulfilled, close the aggregate booking
as `CANCELLED` with an event recording the partial-completion reason and shortfall;
cancel remaining nonterminal assignments, preserving completed assignments,
confirmed completions and reviews. The request becomes `CANCELLED`, not
`FULFILLED`. A fresh request is needed for remaining work; existing completed
assignments cannot be counted again. This avoids an indefinitely pending
booking and does not claim the full requirement was fulfilled.

## ER diagram

```mermaid
erDiagram
  users ||--o| worker_profiles : owns
  service_categories ||--o{ skills : contains
  worker_profiles ||--o{ worker_skills : advertises
  skills ||--o{ worker_skills : claimed_by
  worker_profiles ||--o{ worker_schedules : has
  worker_profiles ||--o{ worker_time_off : blocks
  users ||--o{ service_requests : creates
  skills ||--o{ service_requests : required_for
  service_requests ||--o{ bookings : attempted_as
  bookings ||--o{ booking_workers : invites
  worker_profiles ||--o{ booking_workers : receives
  users o|--o{ booking_workers : cancels
  booking_workers ||--o{ quotations : quotes
  quotations o|--o| quotations : replaces
  booking_workers ||--o| job_completions : reports
  bookings ||--o{ booking_events : records
  booking_workers o|--o{ booking_events : scopes
  users o|--o{ booking_events : acts
  booking_workers ||--o| reviews : receives
  worker_profiles ||--o{ verification_requests : submits
  users o|--o{ verification_requests : reviews
  bookings ||--o{ complaints : has
  booking_workers o|--o{ complaints : concerns
  users ||--o{ complaints : opens
  users o|--o{ complaints : resolves
```

## Review findings and confirmed decisions

Composite FKs on `booking_events` and `complaints`
close a common integrity gap where an assignment could otherwise be attached to
the wrong booking. The partial unique index and exclusion constraint protect
both duplicate active attempts and concurrent worker double-booking.

For Task 05A, the following rules apply to the approved schema.

1. **Service requests:** Individual requests use `OPEN` → `BOOKING_IN_PROGRESS` → `FULFILLED`. Rejection or cancellation returns the request to `OPEN`. Recheck dates, worker eligibility and availability before creating a new attempt. Preserve all prior bookings and partial-work history. The group partial-outcome policy above remains separate.
2. **Worker count:** Both work types support one worker. Task 05A enforces that limit in the service. The schema retains support for future agricultural group work.
3. **Payment reporting:** Task 05A uses only `NOT_REPORTED`. Any future user-reported payment status requires a separate decision.
4. **Individual assignments:** Only the customer cancels `REQUESTED`. Either party may cancel `ACCEPTED` or `IN_PROGRESS`. Record actual server times on Start and Complete even outside the reserved hours. These timestamps never change `reserved_period` or override another confirmed booking. Direct invitations check skill and availability. Distance filtering belongs to matching.

See the [confirmed individual policies](API_CONTRACT.md#confirmed-individual-booking-policies).
