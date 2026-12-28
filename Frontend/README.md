# WorkMitra frontend

The React frontend uses the Spring Boot API for authentication, the skills
catalog, public worker discovery, and worker profile editing. AI matching,
bookings, scheduling, and admin actions use sample data that resets on reload.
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

Run `npm test` for authentication, worker API, profile validation, and demo matching tests and `npm run build` for a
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

Both owner requests use the existing auth session. HTTP 401 and inactive
account errors clear the session. An ordinary permission denial retains it.
The editor shows field errors and keeps the draft when a save fails.

Bookings for live profiles are unavailable. The AI Match demo can open a
sample booking form using fictional workers. Demo requests do not contact
anyone or affect live profiles. Demo scheduling and admin controls operate
on sample data.

## Verification status (28 December 2026)

- All 27 automated tests passed.
- Production build succeeded.
- Manual worker registration, profile editing, persistence,
  discovery, filtering, privacy and validation verified.
- Backend connection failure and recovery verified.
- Authentication and role-based access previously verified.
- Manual session expiry, catalog deactivation and admin
  login verification remain pending.

## Source guide

- `src/main.jsx` starts React. `src/App.jsx` owns navigation, dialogs, and shared demo state.
- `src/pages/` contains home, worker discovery, AI matching, bookings, and the worker and admin dashboards.
- `src/components/` contains reusable layout, worker, modal, and UI components.
- `src/data/demoData.js` provides sample records. `src/utils/matching.js` implements demo interpretation, filtering, and ranking.
- `src/styles/` contains shared styles. Pages and components also have colocated styles.
