# WorkMitra — Database Design (Reviewed Draft v2)

**Status:** Conceptual overview of the approved 16-table structure. `DATABASE_SCHEMA.md` defines the authoritative column and constraint details.  
**Scope:** Original project proposal + finalized React prototype + WorkMitra requirements and business rules.  
**Stack:** PostgreSQL / Spring Boot; IDs use BIGINT as specified in `DATABASE_SCHEMA.md`.

## Important terminology

- **Service request:** What a customer/farmer needs, including location, skills, number of workers, dates, and description.
- **Booking:** The customer’s attempt to arrange the requested work.
- **Booking worker / assignment:** An invited or assigned individual worker. One booking may have multiple assignments.
- **Job completion:** A completion record for one assigned worker, reported by the worker and confirmed by the customer.
- **Completed jobs:** A **query/result** of customer-confirmed completed assignments. Do **not** create a second, duplicate `completed_jobs` table.

## Approved tables (16)

The fields below are **essential examples**, not every SQL column. Add `created_at` / `updated_at` where useful.

### A. Accounts and worker discovery

| # | Table | Essential data / purpose |
|---|---|---|
| 1 | `users` | `id`, `full_name`, `email` (case-insensitively unique), `phone_e164` (required and unique), `password_hash`, `role` (`CUSTOMER`,`WORKER`,`ADMIN`), `account_status`, timestamps. Farmers use `CUSTOMER` role. |
| 2 | `worker_profiles` | `id`, `user_id` (unique FK), `bio`, `experience_years` **self-reported**, `rate_amount`, `rate_unit` (hour/day/job), `city`, `area`, `latitude`, `longitude`, `service_radius_km`, `verification_status`. |
| 3 | `service_categories` | `id`, `name`, `slug` — top-level groups such as Home Services and Agriculture. |
| 4 | `skills` | `id`, `category_id`, `name`, `is_active` — plumbing, electrical, harvesting, sowing, etc. |
| 5 | `worker_skills` | `worker_id`, `skill_id`; composite unique key. Supports multiple skills per worker. |
| 6 | `worker_schedules` | `id`, `worker_id`, `day_of_week`, `start_time`, `end_time`, `is_active` — regular weekly hours. |
| 7 | `worker_time_off` | `id`, `worker_id`, `start_at`, `end_at`, `reason` (optional) — holidays, unavailable dates, unexpected time off. |

### B. Requests, bookings, work history

| # | Table | Essential data / purpose |
|---|---|---|
| 8 | `service_requests` | `id`, `customer_id`, `description` (original customer text), `skill_id`, `work_type`, `workers_required` (default 1), `start_at`, `end_at`, `budget` (optional), `address`, `latitude`, `longitude`, `requirements_confirmed_at`, `status`. Stores customer-confirmed requirements after AI/manual review. |
| 9 | `bookings` | `id`, `service_request_id`, `status`, `created_at`, `cancelled_at` (optional). One request may have booking attempts; do not permit two simultaneously active bookings for the same request in v1. |
| 10 | `booking_workers` | `id`, `booking_id`, `worker_id`, `response_status`, `assignment_status`, `invited_at`, `responded_at`, `started_at`, `cancelled_at`, `cancelled_by_user_id`, `cancellation_reason`. One row per invited/assigned worker. |
| 11 | `quotations` | `id`, `booking_worker_id`, `amount`, `currency` (INR), `details`, `status`, `replaces_quotation_id` (nullable), `created_at`, `approved_at`. Preserve revisions; never silently overwrite an approved price. |
| 12 | `job_completions` | `id`, `booking_worker_id` (unique), `worker_reported_at`, `customer_confirmed_at`, `confirmation_status`, `completion_notes`. Optional proof references can be added later. **One completion record per worker assignment.** |
| 13 | `booking_events` | `id`, `booking_id`, `booking_worker_id` (nullable), `actor_user_id`, `event_type`, `previous_status`, `new_status`, `note`, `occurred_at`. Keeps a timeline for acceptance, cancellations, completion and disputes. |

### C. Reviews, verification and support

| # | Table | Essential data / purpose |
|---|---|---|
| 14 | `reviews` | `id`, `booking_worker_id` (unique), `rating` (integer 1–5), `comment`, `created_at`. Only after customer-confirmed completion; customer identity is available through the booking relationship. |
| 15 | `verification_requests` | `id`, `worker_id`, `status`, `submitted_at`, `reviewed_by_user_id`, `reviewed_at`, `review_notes`. Avoid marking a worker verified solely from self-reported details. |
| 16 | `complaints` | `id`, `booking_id`, `booking_worker_id` (optional), `opened_by_user_id`, `description`, `status`, `resolution`, `resolved_by_user_id`, timestamps. |

## How completed jobs actually work

Example: A farmer requests **5 harvesting workers** for two days.

1. Create **one** `service_requests` row with `workers_required = 5`.
2. Create a `bookings` row linked to the service request.
3. Invite workers through `booking_workers` (possibly more than five across time because some reject).
4. Track `response_status` separately for each worker. Only **five accepted/eligible active assignments** fill five positions; rejected/cancelled invitations remain in history.
5. Each worker who finishes reports completion; create/update their **own** `job_completions` row.
6. Customer confirms each worker's completion. Only confirmed assignments count toward that worker's **platform-completed jobs** and can be reviewed.
7. Do not mark the **whole group booking** complete before its required work/assignments are resolved.

Queries, not duplicate tables:

- **Worker completed-job count:** Count `booking_workers` joined to `job_completions` where `customer_confirmed_at IS NOT NULL` and confirmation is `CONFIRMED`.
- **Worker work history:** Join `booking_workers` → `bookings` → `service_requests` → `job_completions`.
- **Customer service history:** Join customer `service_requests` to bookings, assignments, and completion records.
- **Worker rating:** Average legitimate ratings in `reviews`; if none, show **Unrated / New**, never zero stars.
- **Worker reliability:** Calculate from confirmed jobs, accepted assignments, no-shows and cancellations using rules documented in `BUSINESS_RULES.md`; define exact formula later.

## Key relationships

```mermaid
erDiagram
  users ||--o| worker_profiles : owns
  service_categories ||--o{ skills : groups
  worker_profiles ||--o{ worker_skills : has
  skills ||--o{ worker_skills : chosen_by
  worker_profiles ||--o{ worker_schedules : schedules
  worker_profiles ||--o{ worker_time_off : time_off
  users ||--o{ service_requests : creates
  skills ||--o{ service_requests : required_by
  service_requests ||--o{ bookings : leads_to
  bookings ||--o{ booking_workers : invites
  worker_profiles ||--o{ booking_workers : assigned_to
  booking_workers ||--o{ quotations : receives
  booking_workers ||--o| job_completions : completed_with
  booking_workers ||--o| reviews : reviewed_with
  bookings ||--o{ booking_events : logs
  worker_profiles ||--o{ verification_requests : requests
  bookings ||--o{ complaints : may_have
```

## Data rules (before writing SQL)

- Use foreign keys on all relationships and appropriate indexes on foreign keys, worker availability, active status, and requested skills.
- `workers_required >= 1`, `experience_years >= 0`, ratings within **1–5**, amounts nonnegative, and end time after start time.
- `email` is case-insensitively unique. `phone_e164`, `worker_profiles.user_id`, and the `(worker_id, skill_id)` pair are unique.
- **One review per confirmed completed assignment**; enforce both with DB uniqueness and Spring Boot authorization/state checks.
- New workers have no rating (`NULL`/no row), not a synthetic 0-star review.
- Accepted worker assignments must be checked transactionally against overlaps, time off, and worker schedule before confirmation. Use database constraints where practical.
- An assignment is not complete just because the worker clicks “done”; customer confirmation is a separate step.
- Record who cancelled, when, and why, without automatically treating every cancellation as misconduct.
- Never store plaintext passwords, JWT secrets, API keys, or raw identity-document images in ordinary tables. If verification documents are implemented later, store protected file references separately.
- Public worker cards display approximate area, not private home address or exact customer job coordinates.
- The first version records payments/quotations only as user-reported information; no verified online payment or commission system.

## Optional tables — **not** required for the first version

- `notifications` — if we later need stored in-app alerts (initially dashboard polling can show requests).
- `worker_documents` — if verification includes secure document uploads.
- `worker_portfolio` — if workers showcase example projects/photos.
- `ai_interpretation_logs` — if storing AI parsing attempts becomes useful; minimize personal data and respect privacy.
- `payment_transactions` — **only** if actual payment processing is added later.
- `refresh_tokens` — only if we choose stateful refresh-token/session management for authentication.

## Implementation order

1. **Foundation (Flyway V1 applied).** `users`, `worker_profiles`, `service_categories`, `skills`, and `worker_skills`.
2. **Authentication (next).** Use the foundation tables and resolve the [authentication decisions](API_CONTRACT.md#authentication-decisions).
3. **Worker availability.** Add `worker_schedules` and `worker_time_off`.
4. **Jobs.** Add `service_requests`, `bookings`, `booking_workers`, `quotations`, and `booking_events`.
5. **Completion and trust.** Add `job_completions`, `reviews`, `verification_requests`, and `complaints`.
6. **AI and ranking.** Derive scores from confirmed fields in the approved tables.

Scheduling uses `Asia/Kolkata`. Multi-day assignments reserve the entire booking
period while availability is checked against each local day’s working hours.
If remaining work cannot be fulfilled, the booking closes as `CANCELLED` with
a partial-completion reason; individual confirmed completions and reviews remain
in history. See `DATABASE_SCHEMA.md` for the complete rules.
