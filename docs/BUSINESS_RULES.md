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
- The [individual booking contract](API_CONTRACT.md#individual-bookings-quotations-and-completion) covers both home and agricultural work with one worker. The customer confirms requirements first and invites one worker in a separate transaction. A failed invitation can reuse the request ID. Keep all attempts and permit only one active attempt per request.
- Check dates, active skill, worker eligibility, daily coverage, time off and reservation conflicts under locks on every invitation, including retries, and again on acceptance. Distance filtering belongs to matching. Reserve the continuous period including overnight gaps. Freeze confirmed requirements. Changes need a new request.
- A REQUESTED booking has a PENDING response and an INVITED assignment. Acceptance gives ACCEPTED, ACCEPTED and CONFIRMED respectively. Rejection gives REJECTED, REJECTED and CANCELLED. The response remains the original decision after later changes.
- Start Job requires an approved quotation and records the actual start. Work progresses through IN_PROGRESS and COMPLETION_PENDING. The worker reports the actual finish. Customer confirmation completes the assignment and booking. A dispute resumes IN_PROGRESS. A later report updates the same completion row and preserves the earlier timeline.
- The customer may cancel REQUESTED. The invited worker must reject instead. Either party may cancel from ACCEPTED or IN_PROGRESS. No direct cancellation from COMPLETION_PENDING. Require trimmed reasons of 1–1000 characters for rejection and cancellation. Record the actor, time and reason. Release cancelled reservations while retaining their history. Keep terminal bookings and partial-work history intact. Start and Complete record server times even outside reserved hours. These times never extend a reservation or override another confirmed booking.
- Only the customer and the worker on their own confirmed or later non-cancelled assignment may see the exact job location and customer phone. No worker phone or private time-off details appear in booking data.
- Individual requests move from OPEN to BOOKING_IN_PROGRESS to FULFILLED. Rejection or cancellation returns the request to OPEN. A retry creates a new attempt after full validation. See the [confirmed policies](API_CONTRACT.md#confirmed-individual-booking-policies).
- A group farm job tracks the response/status of **each** worker and displays how many confirmed vs. requested slots remain.
- A proposal may be revised in ACCEPTED or IN_PROGRESS. The previous approved quote stays valid until the customer approves a replacement. Supersede it before approving the new quote in one transaction. Keep the original approval time and a linear revision history, including rejected proposals.
- A rejected or cancelled request remains in history for accountability.
- A customer can review a worker only after that worker's completed booking has been confirmed, and only once per completed worker assignment.

## Failure handling
- AI ambiguity: ask customer to correct the extracted details; AI unavailable: manual category and requirements form.
- No matches: display a clear result and allow location/date changes rather than returning fake recommendations.
- Worker cancellations/no-shows and complaint outcomes should be tracked, but should not automatically imply wrongdoing.
- Worker/customer off-platform communication cannot be completely stopped; use transparent booking records, verification and useful on-platform workflows to encourage retention.

## Payment policy for first version
The customer pays the worker directly. Task 05A records the agreed INR quotation with payment_status always NOT_REPORTED. Payment reporting and processing are outside this contract.
