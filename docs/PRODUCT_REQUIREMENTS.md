# Product Requirements - WorkMitra

These requirements describe the intended product. See [project progress](../PROGRESS.md) for implementation status.

## Purpose
Help service seekers (including farmers) find suitable local workers. Workers can demonstrate skills, receive requests, and build a reputation. Admins oversee verification and complaints.

## Roles
- **Customer/Farmer:** register, describe a job, review interpreted requirements, browse matches, request workers, approve quotations, track work, confirm completion, rate/review.
- **Worker:** register, maintain skills/area/rates/availability, request verification, accept/reject work, provide quotes, track assigned work.
- **Admin:** review verification requests, manage accounts, bookings, and complaints. Admin accounts are not created by public registration.

## Primary flow
Customer submits job -> Gemini extracts category/skill/count/duration -> customer reviews/corrects -> backend filters and ranks workers -> customer invites/selects workers -> individual accept/reject -> quotation/approval when needed -> service completed -> customer confirmation -> review and reputation update.

## First working release
1. Customer/worker registration and sign-in.
2. Worker profile and skill management.
3. Manual worker search without AI.
4. Simple one-worker booking and status management.
5. Connect the existing React views to these APIs.

## Final-year milestone
6. Gemini extraction with customer confirmation and manual fallback.
7. Explainable matching with cold-start fairness and location filtering.
8. Multi-worker agricultural requests with partial fulfillment.
9. Worker verification, reviews, complaints, and key reliability protections.
10. End-to-end tests and a working demo deployment.

## Out of scope initially
Mobile app, production payment gateway, real-time GPS tracking, a large-scale messaging platform, complex subscription/commission collection.

## Success criteria
An evaluator can sign in as a customer, describe or select a service, view eligible workers, create a booking, sign in as the worker to respond, complete and confirm the booking, and see the record and rating update. Admin can verify a worker. All critical steps persist after page reload.
