# WorkMitra — Clean React Frontend

This folder contains the **readable React.js + Vite version** of our Smart Local Worker Finder frontend.

It has the same intended screens and demo interactions as our earlier frontend prototype, but the code is organized into **small components with meaningful names**.

## 1. Run the project

You need Node.js and npm installed. Open this folder in VS Code, open the terminal, and run:

```bash
npm install
npm run dev
```

Open the address shown in your terminal (usually `http://localhost:5173`).

To run the existing demo logic tests:

```bash
npm test
```

## 2. Where should you start reading?

Read these files **in this order**:

1. `src/main.jsx` — where React starts.
2. `src/App.jsx` — which page is open and how shared data changes.
3. `src/pages/Home.jsx` — how the homepage is built from sections.
4. `src/pages/Workers.jsx` — how the worker search page works.
5. `src/components/workers/WorkerCard.jsx` — how a single worker card is displayed.
6. `src/utils/matching.js` — how the *demo* worker filtering and ranking works.

**You do not have to read every file at once.** Read one screen, then only the components that screen imports.

## 3. Folder guide

```text
src/
├── main.jsx                      React starts here
├── App.jsx                       Navigation, shared demo state, dialog selection
│
├── pages/                        Each main screen
│   ├── Home.jsx                  Homepage
│   ├── Workers.jsx               Find workers and filter results
│   ├── AIMatch.jsx               Enter work description / sample AI analysis
│   ├── Bookings.jsx              Customer work request history
│   ├── WorkerDashboard.jsx       Worker availability and incoming requests
│   └── AdminDashboard.jsx        Worker profile verification
│
├── components/                   Reusable pieces of screens
│   ├── layout/
│   │   ├── SiteHeader.jsx        Logo and menu
│   │   └── SiteFooter.jsx        Footer
│   ├── workers/
│   │   ├── WorkerCard.jsx        One worker result card
│   │   ├── WorkerFilters.jsx     Search filter sidebar
│   │   └── WorkerBadges.jsx      Ratings and verification labels
│   ├── modals/
│   │   ├── WorkerProfileModal.jsx Worker details popup
│   │   ├── WorkRequestModal.jsx  New work request form
│   │   └── AuthModal.jsx         Login / signup demo form
│   └── ui/
│       ├── Modal.jsx             Shared popup layout
│       └── KpiCard.jsx           Dashboard statistics card
│
├── data/
│   └── demoData.js               Fake workers, bookings and requests
│
├── utils/
│   ├── matching.js               Demo AI keyword analysis and worker matching
│   └── matching.test.js          Logic tests
│
└── styles/
    ├── index.css                 Imports the styles in their correct order
    ├── base.css                  Fonts, buttons and basic shared styles
    ├── layout.css                Navigation and footer
    ├── home.css                  Homepage
    ├── workers.css               Worker search page
    ├── ai.css                    AI matching page
    ├── dashboards.css            Worker / admin / booking screens
    ├── dialogs.css               Popups
    ├── responsive.css            Mobile and tablet layout
    └── overrides.css             Small named styles reused by components
```

## 4. The basic React idea

**Example:** When a person searches for a worker:

1. `Workers.jsx` keeps the selected search filters in React state.
2. It calls `filterAndRankWorkers()` from `utils/matching.js`.
3. React passes each result to `WorkerCard.jsx`.
4. Clicking **View profile** calls a function in `App.jsx`.
5. `App.jsx` opens `WorkerProfileModal.jsx` for that worker.

That's how one user action moves through our components. You can study the booking and AI flows the same way.

## 5. Very important: prototype versus final project

This is still a **frontend demonstration**, not a working marketplace.

- Worker profiles, bookings, statistics and verification requests are **sample data**.
- The AI example uses **simple keywords**, not real Gemini AI.
- The login form doesn't create accounts.
- Bookings, worker replies and admin actions are only stored in React memory; they reset on refresh.
- No payments, real locations, or backend authentication are connected.

When we start the backend, these functions will use Spring Boot REST APIs. Gemini API credentials will stay on the backend, **never inside React**.

## 6. Tips for editing with an AI coding agent

Ask the agent to modify **the smallest relevant file**. For example:

> In `src/components/workers/WorkerCard.jsx`, improve the worker card layout. Do not change the search algorithm, navigation, or backend contracts. Preserve current functionality and CSS structure.

This makes changes easier to understand and test.
