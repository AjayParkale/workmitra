# WorkMitra Backend Development Plan

See [project progress](../PROGRESS.md) for completion status. Add the remaining
approved tables through Flyway migrations as their features are implemented.

## Milestone 0 - Project and backend foundation (complete)

Repository guidance, approved data model, Spring Boot, PostgreSQL connectivity,
and the initial Flyway migration.

## Milestone 1 - Authentication (next)

- Resolve the [authentication decisions](API_CONTRACT.md#authentication-decisions).
- Implement customer and worker registration, login, current-account lookup, and role checks.
- Use tests for passwords, invalid input, access control, and errors.
- **Done when:** React registration/login works with persisted accounts.

## Milestone 2 - Worker profiles and discovery
- Skills, worker profiles, verification state, availability, basic search/filter.
- **Done when:** a registered worker appears in appropriate customer searches.

## Milestone 3 - Bookings and quotations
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
