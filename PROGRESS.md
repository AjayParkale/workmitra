# WorkMitra progress

## Completed

- Finalized the approved React frontend design with demo worker, booking, and matching flows.
- Verified the Spring Boot connection to PostgreSQL. The permanent application database is `workmitra_db`. Integration tests use the separate `workmitra_test` database.
- Applied Flyway V1 to create 5 of the 16 approved application tables. The [data model](docs/DATA_MODEL.md#implementation-order) lists the tables by phase.
- All 3 backend migration tests passed on `workmitra_test`, with zero failures, errors, or skips. The saved Maven Surefire report records the result.
- Finalized the [authentication API contract](docs/API_CONTRACT.md#authentication-decisions) for both registration routes, login, and current-account lookup.
- Implemented the four backend authentication endpoints against Flyway V1, including BCrypt, stateless JWT, and database-backed account status and role checks. Added tests for validation, transaction rollback, duplicate registration, and authorization.
- The three JWT startup validation tests and the test database safety check passed.
- Full backend suite verified: 20/20 tests passed, zero failures or skips.
- Maven package: BUILD SUCCESS.
- All 6 manual authentication API tests passed.
- Task 02B — Backend Authentication completed.
- Connected React registration, login, and current-account lookup to the backend. Added role-gated dashboards, session restoration with retry, automatic JWT expiry, logout, and client validation. Worker search, AI matching, and booking workflows still use demo data.
- Frontend `npm test` and `npm run build` passed. Authentication coverage includes 13 tests for validation, API behavior, and the session lifecycle.
- Task 02C — Frontend authentication integration completed.
- All 13 frontend authentication tests passed.
- Frontend production build passed.
- All 8 manual authentication testing categories passed.
- Registration, login, JWT sessions, logout, and role-based access verified.
- Authentication milestone completed.
- Finalized the [Worker Profile and Discovery API contract](docs/API_CONTRACT.md#worker-profile-and-discovery) for the catalog, public directory and detail, and private worker profile.
- Implemented Task 03B with a data-only Flyway V2 catalog seed and five Spring JDBC APIs for the catalog, discovery, and worker-owned profiles. Added integration coverage for V1 upgrades, privacy, validation, and concurrent saves and deactivation. BFull backend test suite verified: 42/42 tests passed, with zero failures, errors, or skipped tests. Task 03B completed.

- Implemented Task 03C. React now uses the live catalog, worker search, public profiles, and authenticated profile editing. Demo booking, AI, scheduling, and admin actions use sample data. All 27 frontend tests passed and the production build succeeded. Task 03C completed.
## Worker Profile and Discovery Verification

- [x] PostgreSQL V2 migration and worker API integration tests.
- [x] Worker registration, profile editing and persistence.
- [x] Public discovery, filters and profile privacy.
- [x] Profile validation and empty skill selection.
- [x] Backend connection failure and recovery.
- [ ] Manual session expiry and catalog deactivation verification.
- [ ] Verify admin login using a provisioned admin account.
- [x] Task 04A — Worker Availability API Contract complete. Finalized the [five owner endpoints](docs/API_CONTRACT.md#worker-availability) and [availability rules](docs/BUSINESS_RULES.md#worker-availability). Verified the examples and checked compatibility with V1 ownership and the approved scheduling tables.

## Task 04B — Worker Availability Backend

- [x] Implemented Flyway V3 and the five [owner endpoints](docs/API_CONTRACT.md#worker-availability) with transactional schedule replacement, time-off conflict checks, owner authorization, no-store caching and DELETE CORS.
- [x] Task 04B implementation and automated testing complete. All 60 backend tests passed with 0 failures, 0 errors and 0 skipped. Maven reported `BUILD SUCCESS`.
- [x] Enabled `btree_gist` in both `workmitra_db` and `workmitra_test`. Flyway V3 applied successfully to `workmitra_db`. The application database now has 7 of 16 approved tables and the backend exposes 14 API endpoints.

### Confirmed manual verification

- [x] Weekly schedule GET and PUT each returned 200. PostgreSQL retained the saved schedule. An overlapping schedule returned 400.
- [x] Time-off POST returned 201 and GET returned 200. Verified the Asia/Kolkata offset (`+05:30`) and pagination.
- [x] Overlapping time off returned `409 TIME_OFF_CONFLICT`. Verified time-off deletion in PostgreSQL.

## Task 04C — Frontend Worker Availability Integration

- [x] Connected the worker dashboard to all five authenticated availability endpoints. Replaced the demo toggle with weekly schedule editing and paginated time off. Booking, AI matching and admin actions remain demos.
- [x] Added whole-week replacement, adjacent shifts, midnight endings, custom and full-day time off in India Standard Time, optional reasons, conflict messages and confirmed deletion.
- [x] Added retries, draft preservation, duplicate submission guards and stale request cancellation. Private data clears on logout or account change.
- [x] Ran `npm test` and `npm run build` in Frontend. All 37 tests passed (27 existing and 10 new) and the production build succeeded. All 10 availability tests also passed with `TZ=America/Los_Angeles`.
- [x] Added Weekly hours and Time off tabs, compact day rows, presets, day toggles and copying between enabled days. Task 04C complete.

## Task 04D — Worker Availability Verification

- [x] Set 32px spacing below the welcome section. The profile card and statistics share a grid row on desktop. Manage Availability follows Upcoming Jobs.
- [x] Frontend `npm test` passed all 40 tests, including 13 availability tests, with zero failures or skips. `npm run build` and `git diff --check` passed.
- [x] Previously verified backend suite passed 60/60 in Task 04B.

### Confirmed manual results

- [x] Weekly presets applied to the draft and saved schedules persisted after reload.
- [x] Multiple shifts per day and adjacent slots worked. Overlapping shifts were rejected.
- [x] Day toggles and copying shifts to enabled days worked. Midnight endings retained `24:00`.
- [x] Full-day time off ended at midnight the next day, including the transition from December 31 to January 1.
- [x] Overlapping time off was rejected and confirmed deletion removed the period.
- [x] The dashboard showed backend failures and recovered after retry. Each worker saw only their own availability.
- [x] The responsive layout worked and unsaved drafts survived tab switches.

**Task 04D and the Worker Availability milestone are complete.**

### Remaining manual checks

- [ ] Verify the final spacing and card alignment in a browser after the layout adjustment.
- [ ] Verify session expiry, catalog deactivation and login with a provisioned admin account.

## Task 05A — Individual Booking, Quotation and Job Completion API Contract

- [x] Documented [eleven routes](docs/API_CONTRACT.md#individual-bookings-quotations-and-completion), strict JSON, privacy, history, errors and state transitions. Checked against the approved schema and V1–V3 backend.
- [x] Planned V4 for the six approved tables, ordered locks, availability safeguards and reservation exclusion. The individual limit is a service rule so group bookings remain possible.
- [x] Validated 37 fenced JSON examples and 12 inline booking examples. Checked booking ID types, offsets and money precision.
- [x] Confirmed the [individual booking policies](docs/API_CONTRACT.md#confirmed-individual-booking-policies). Reopened requests require fresh date, eligibility and availability checks. Preserve all prior attempts and partial work. Either party can cancel after acceptance. Distance filtering belongs to matching. Actual start and completion times never extend a reservation or override another booking.
- [x] Task 05A complete. The contract is final and V4 remains planned.

**Known MVP limitation:** If the first POST succeeds but its response is lost, the client cannot recover the serviceRequestId through these routes. Once the ID is known, retry booking creation alone.

## Task 05B-1 — Booking and Quotation Database Migration

- [x] Added the six-table V4 migration, including reservation exclusion, active-attempt uniqueness, frozen requirements, quotation revisions, completion transitions and append-only events.
- [x] Added profile locking and deferred availability checks for committed work. The schedule trigger validates the final union after DELETE-before-INSERT replacement. Individual cancellation from COMPLETION_PENDING is barred under Task 05A. The wider schema allows group outcomes.
- [x] Added 12 disposable-schema tests for installation, V3 upgrade, retained data, constraints, triggers and concurrent transactions. The existing availability migration suite already targets V3.
- [x] All 72 backend tests passed with zero failures, errors or skips.
- [x] V4 applied successfully to `workmitra_db`. All four Flyway migrations succeeded and all 13 application tables were verified.
- [x] Task 05B-1 complete.

## Task 05B-2 — Individual Booking, Quotation and Job Completion APIs

- [x] Implemented all eleven [routes](docs/API_CONTRACT.md#individual-bookings-quotations-and-completion) with strict validation, role checks, private responses, snapshot history and ordered write locks.
- [x] Added retry, rejection, cancellation, quotation revisions, completion disputes and event history. Recheck availability at invitation and acceptance. Map named availability conflicts to HTTP 400 or 409, including deferred failures.
- [x] All 87 backend tests passed with zero failures, errors or skips, including all seven `BookingIntegrationTest` cases on `workmitra_test`.
- [x] Manually verified all 11 endpoints. The full lifecycle covered service request creation, booking, worker acceptance, quotation submission and approval, job start, completion reporting and customer confirmation. History and detail showed the completed booking.
- [x] Verified booking privacy and early start. The worker gained access to private customer details after acceptance. Starting early recorded the actual start time and preserved the reservation.
- [x] Verified that overlapping time off returned `409 TIME_OFF_CONFLICT`. Cancellation and worker rejection reopened the request. Retrying with the same request ID preserved earlier attempts in history.
- [x] Task 05B-2 complete.

## Task 05C — Frontend Individual Booking, Quotation and Job Completion Integration

- [x] Connected all eleven booking endpoints. Customers can invite one worker, view paginated history, decide quotations and confirm or dispute completion. Workers can respond, quote, revise, start and report completion. Both dashboards enforce the cancellation states.
- [x] Added IST scheduling with 24:00 rollover, immutable requirements, request ID reuse, cross-page recovery checks, assignment-specific report decisions and session isolation. Worker counts use all pages. AI Match and Admin remain demos.
- [x] Frontend `npm test` passed five files. `node --test --test-isolation=none src/utils/*.test.js` passed 59/59 cases (40 existing and 19 new). All 32 booking and availability cases passed with `TZ=America/Los_Angeles`. Production build and `git diff --check` passed.
- [x] Manual browser tests passed for the full individual booking lifecycle, privacy, quotation revisions, completion disputes and confirmation, retries and cancellation.
- [x] Task 05C implementation complete.

The request ID is held in memory. A lost first response cannot be recovered through these endpoints. A deliberate fresh request can leave an unused open request.

### Pending manual edge-case checks

- [ ] Verify recovery after lost service-request and invitation responses.
- [ ] Check availability conflicts and stale completion reports.
- [ ] Check duplicate submissions and late responses during logout or account changes.
- [ ] Verify responsive booking layouts on mobile devices.

## Upcoming

- [ ] Implement the remaining approved tables gradually through new Flyway migrations as their features are built. See the [roadmap](docs/ROADMAP.md) for bookings, quotations, Gemini matching, group jobs, reviews and admin workflows.
