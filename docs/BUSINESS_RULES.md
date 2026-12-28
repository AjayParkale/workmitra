# Business Rules - WorkMitra

These rules guide implementation. Explicitly proposed workflow details still
require confirmation before the related features are built.

## Identity and trust
- Public registration is limited to customer and worker roles. Admin accounts are provisioned securely.
- Worker verification is a separate status from having an account; do not display an unverified worker as verified.
- Self-reported experience is not the same as platform-confirmed performance.

## Worker availability

- Weekly shifts follow Asia/Kolkata local time, Monday (1) through Sunday (7). A worker may split a day into multiple shifts. Split overnight work at midnight, ending the first shift at 24:00 and starting the next at 00:00.
- Use half-open intervals for shifts and time off. Adjacent periods may touch. Reject overlapping shifts on the same weekday and overlapping time off for the same worker. Time off overrides working hours, including when it starts before the current time and ends later.
- Saving a schedule replaces the entire week. An empty week makes the worker unavailable for booking. Existing discovery eligibility still applies. Public discovery and worker profiles omit schedules and time off. Reasons always remain private.
- Only the authenticated active worker can manage their own availability. Edit time off by deleting the period and creating a replacement. Each operation commits independently.
- Future booking confirmation must check each local day's work against the union of active shifts and exclude time off. Protect committed work from changes that remove coverage or introduce conflicting time off. See the [availability contract](API_CONTRACT.md#worker-availability) and [transaction rules](DATABASE_SCHEMA.md#required-cross-table-integrity-triggers-and-transactions).

## Matching fairness
- Only eligible workers with relevant skill, service area, and availability are candidates.
- `rating = null` or `no reviews yet` means **unrated**. It must never be treated as a one-star or zero-star review.
- Ranking can include skill fit, availability, travel distance, estimated price, verified completed jobs, and reliability.
- Give qualified new workers some exposure when appropriate; never fabricate positive reviews or guarantee a booking.
- Show simple reasons for a match. AI output must never override backend eligibility checks.

## Booking workflow
- Proposed statuses: `REQUESTED`, `ACCEPTED`, `IN_PROGRESS`, `COMPLETION_PENDING`, `COMPLETED`, `CANCELLED`, `REJECTED` (exact transitions to be finalized before implementation).
- Worker acceptance and booking conflict checks must run transactionally to avoid double-booking under concurrent requests.
- A group farm job tracks the response/status of **each** worker and displays how many confirmed vs. requested slots remain.
- Quote revisions require customer approval; keep the accepted amount and its history.
- A rejected or cancelled request remains in history for accountability.
- A customer can review a worker only after that worker's completed booking has been confirmed, and only once per completed worker assignment.

## Failure handling
- AI ambiguity: ask customer to correct the extracted details; AI unavailable: manual category and requirements form.
- No matches: display a clear result and allow location/date changes rather than returning fake recommendations.
- Worker cancellations/no-shows and complaint outcomes should be tracked, but should not automatically imply wrongdoing.
- Worker/customer off-platform communication cannot be completely stopped; use transparent booking records, verification and useful on-platform workflows to encourage retention.

## Payment policy for first version
Customer pays worker directly. Store agreed quotation and optional user-reported payment status for demonstration only; do not claim to verify or process a transaction.
