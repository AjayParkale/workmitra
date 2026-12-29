# WorkMitra Backend Development Plan

See [project progress](../PROGRESS.md) for completion status. Add the remaining
approved tables through Flyway migrations as their features are implemented.

## Milestone 0 - Project and backend foundation (complete)

Repository guidance, approved data model, Spring Boot, PostgreSQL connectivity,
and the initial Flyway migration.

## Milestone 1 - Authentication (complete)

React registration and login work with persisted accounts. The backend verifies
current accounts and enforces role checks. See the [authentication contract](API_CONTRACT.md#authentication-decisions).

## Milestone 2 - Worker profiles and discovery (complete)

- Implement the finalized [worker API contract](API_CONTRACT.md#worker-profile-and-discovery) on V1 tables and seed the initial catalog with a data-only V2 migration.
- Connect the approved React profile and directory views to the catalog, profile, and paginated search APIs.
- **Done when:** a worker can edit their profile and choose skills, eligible profiles appear once per search regardless of matching skill count, and public DTOs keep private fields out. Verify exclusion, precision, and rollback behavior.

### Worker Availability milestone (complete)

Tasks 04A–04D finalized the availability contract, added the V3 schedule and
time-off tables, connected the five owner endpoints to the dashboard and
verified worker availability. See the [verification results](../PROGRESS.md#task-04d--worker-availability-verification).

## Milestone 3 - Bookings and quotations

**Next task — Task 05A — Booking and Quotation Design**

- Include weekly hours and time off in booking conflict checks before enabling real booking acceptance.
- Individual request/accept/reject/completion, conflict prevention, history, quotation approval.
- **Done when:** both roles can complete an end-to-end booking flow.

## Milestone 4 - Gemini + intelligent matching
- Natural-language extraction with manual correction and fallback.
- Eligible-worker filtering, explainable scoring, newbie fairness, approximate distance.
- **Done when:** tests cover AI errors, new workers and unsuitable workers.

## Milestone 5 - Farm teams, reviews, admin
- Multiple worker responses/partial fulfillment, review constraints, verification, complaints.
- **Done when:** farm booking with 5 requested workers can complete with individually tracked acceptances.

## Milestone 6 - Final quality and delivery
- Integration tests, security checks, performance sanity tests, deployment and demo instructions.
- **Done when:** app works from a clean setup and a reviewer can repeat the full demo.

## Working rule
Build and test one milestone before moving forward. Keep a short change log and record decisions as they are made; avoid unnecessary cosmetic changes.
