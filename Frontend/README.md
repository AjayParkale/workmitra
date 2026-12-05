# WorkMitra frontend

The approved React, Vite, and CSS frontend is finalized with simulated data.
Sample workers, bookings, requests, and verification data power the demo.
Changes to demo bookings, worker responses, and verification reset on reload.
Matching uses local keyword logic. The login and signup form only simulates
navigation by role.

Authentication is the next integration milestone. Follow the
[project progress](../PROGRESS.md) and keep the approved UI design and component
structure. Gemini API credentials belong on the backend.

## Run locally

From `Frontend/`, with Node.js and npm installed, run:

```sh
npm install
npm run dev
```

Open the address Vite prints, usually `http://localhost:5173`.
Run `npm test` for the demo matching tests and `npm run build` for a production
build.

## Source guide

- `src/main.jsx` starts React. `src/App.jsx` owns navigation, dialogs, and shared demo state.
- `src/pages/` contains home, worker discovery, AI matching, bookings, and the worker and admin dashboards.
- `src/components/` contains reusable layout, worker, modal, and UI components.
- `src/data/demoData.js` provides sample records. `src/utils/matching.js` implements demo interpretation, filtering, and ranking.
- `src/styles/` contains shared styles. Pages and components also have colocated styles.
