# Business Rules - WorkMitra

These rules guide implementation. Explicitly proposed workflow details still
require confirmation before the related features are built.

## Identity and trust
- Public registration is limited to customer and worker roles. Admin accounts are provisioned securely.
- Worker verification is a separate status from having an account; do not display an unverified worker as verified.
- Self-reported experience is not the same as platform-confirmed performance.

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
