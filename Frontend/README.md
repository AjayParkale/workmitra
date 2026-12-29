# WorkMitra frontend

The React frontend uses the Spring Boot API for authentication, the skills
catalog, public worker discovery, worker profile editing, and worker availability. AI matching,
bookings, and admin actions use sample data that resets on reload.
See [project progress](../PROGRESS.md).

## Run locally

From `Frontend/`, with Node.js and npm installed, run:

```sh
npm install
npm run dev
```

Open the address Vite prints, usually `http://localhost:5173`.
Start the API using the [backend README](../Backend/README.md). The default API
base URL is `http://localhost:8080/api/v1`. To override it, set
`VITE_API_BASE_URL` in the environment or in `Frontend/.env.local` and restart
Vite. For a different frontend origin, include it in the backend
`CORS_ALLOWED_ORIGINS` setting.

Run `npm test` for authentication, worker API, profile validation, availability, and demo matching tests and `npm run build` for a
production build.

## Authentication and sessions

The MVP stores only the bearer token in `sessionStorage`. A reload rechecks
`/users/me` before showing protected pages. Retry a failed connection from
the session prompt. The token expires automatically after 60 minutes, and
logout clears it from the current tab. Sessions normally end when the tab
closes. Logout cannot revoke a token copied before expiry.

JavaScript running on the frontend origin can read `sessionStorage`, so an
XSS vulnerability could expose the token. Avoid logging or sharing tokens,
use HTTPS outside local development, and rely on backend authorization for
protected data. The JWT payload is read locally only to schedule expiry.

## Worker discovery and profile editing

Find Workers uses the live catalog and server-side filters. Public profiles
show advertised services, city and area, and any stated rate. A worker can
log in, open the worker dashboard, and edit their profile and skill selection.
An empty selection hides the profile from public discovery. Remove or replace
inactive skills before saving. The bio is public, so keep contact and exact
location details out of it.

Profile and availability requests use the existing auth session. HTTP 401 and inactive
account errors clear the session. An ordinary permission denial retains it.
The editor shows field errors and keeps the draft when a save fails.

Bookings for live profiles are unavailable. The AI Match demo can open a
sample booking form using fictional workers. Demo requests do not contact
anyone or affect live profiles. Admin controls use sample data.

## Manage Availability

Open Manage Availability below Upcoming Jobs. The Weekly hours and Time off
tabs preserve drafts when you switch between them. In Weekly hours, select
Mon–Sat, All days or Clear all to replace the draft. Enabling a day adds
09:00–18:00. Copy replaces the other enabled days’ shifts with that day’s
schedule. Save Schedule replaces the entire week. Failed saves keep the draft.

Add multiple shifts per day, including adjacent slots. Split overnight work
using the 24:00 toggle and a new shift starting at 00:00 the next day.

Time off overrides weekly hours. Choose a custom range or a full day from
midnight to the following midnight. Both editors use India Standard Time
(+05:30) regardless of browser timezone. Reasons are private and optional,
with a limit of 500 Unicode code points after trimming. The list shows
current and upcoming periods in pages of 20. Delete a period with confirmation
and add a replacement to change it.

The dashboard uses all five [availability endpoints](../docs/API_CONTRACT.md#worker-availability).
Failed loads offer retry. Logout and account changes clear the editors.

## Verification status (29 December 2026)

- Tasks 04C and 04D are complete. All 40 frontend tests passed, including 13
  availability tests. The production build and `git diff --check` passed.
  The previously verified backend suite passed 60/60.
- Manual availability checks confirmed preset persistence, multiple shifts,
  overlap rejection, adjacent slots, day toggles, copying and 24:00 endings.
- Full-day time off worked across year-end. Overlaps were rejected and
  deletion succeeded. Backend recovery, worker data isolation, responsive
  layout and draft preservation were verified.
- Manual worker registration, profile editing, persistence,
  discovery, filtering, privacy and validation verified.
- Backend connection failure and recovery verified.
- Authentication and role-based access previously verified.

Pending manual checks include the final dashboard spacing and card alignment,
session expiry, catalog deactivation and admin login.

## Source guide

- `src/main.jsx` starts React. `src/App.jsx` owns navigation, dialogs, and shared demo state.
- `src/pages/` contains home, worker discovery, AI matching, bookings, and the worker and admin dashboards.
- `src/components/` contains reusable layout, worker, modal, and UI components.
- `src/data/demoData.js` provides sample records. `src/utils/matching.js` implements demo interpretation, filtering, and ranking.
- `src/styles/` contains shared styles. Pages and components also have colocated styles.
