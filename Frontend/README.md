# WorkMitra frontend

The React frontend uses the Spring Boot API for registration, login, and account
verification. Worker search, AI matching, bookings, and dashboard actions still
use demo data. Changes to demo data reset on reload. See [project progress](../PROGRESS.md).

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

Run `npm test` for authentication and matching tests and `npm run build` for a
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

## Source guide

- `src/main.jsx` starts React. `src/App.jsx` owns navigation, dialogs, and shared demo state.
- `src/pages/` contains home, worker discovery, AI matching, bookings, and the worker and admin dashboards.
- `src/components/` contains reusable layout, worker, modal, and UI components.
- `src/data/demoData.js` provides sample records. `src/utils/matching.js` implements demo interpretation, filtering, and ranking.
- `src/styles/` contains shared styles. Pages and components also have colocated styles.
